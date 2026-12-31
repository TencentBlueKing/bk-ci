package com.tencent.devops.worker.common.utils

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import org.apache.commons.exec.ExecuteStreamHandler
import org.slf4j.LoggerFactory

/**
 * 脚本指令在读端同步处理，只有普通日志经过有界缓冲和 commons-exec 的泵。
 * 即使泵异常退出，读端仍需解析后续指令并排空管道，不能让子进程收到 SIGPIPE。
 */
internal class CommandOutput(
    private val streams: ExecuteStreamHandler,
    private val onError: (String) -> Unit,
    private val scriptCommands: (() -> OutputStream)?,
    private val stallMs: Long
) : InputStream() {
    private val pending = ArrayBlockingQueue<ByteArray>(MAX_CHUNKS)
    private val readers = mutableListOf<Reader>()
    private val finished = CountDownLatch(1)
    private lateinit var handler: Thread
    private val reported = AtomicBoolean()
    private var current = ByteArrayInputStream(END)

    @Volatile private var discard = false
    @Volatile private var eof = false
    @Volatile private var consumer: Thread? = null
    @Volatile private var consumed = 0L

    fun start(process: Process, inputs: List<InputStream>) {
        // 不在主线程执行第三方 handler 的启动、关闭回调。新线程继承本次任务的日志上下文。
        handler = thread(name = "worker-output-handler", isDaemon = true) {
            runCatching {
                streams.setProcessInputStream(process.outputStream)
                streams.setProcessOutputStream(this)
                streams.setProcessErrorStream(ByteArrayInputStream(END))
                streams.start()
                finished.await()
                streams.stop()
            }.onFailure {
                runCatching { process.outputStream.close() }
                abandon(it)
            }
        }
        inputs.forEach { input ->
            readers += Reader(input, process).also { it.start() }
        }
    }

    // 降级为两根管道时分别保留半行，不能把不同 fd 的片段拼成一条脚本指令。
    private inner class Reader(private val input: InputStream, private val process: Process) :
        Thread("worker-output-reader") {
        @Volatile private var readingSince = 0L
        private val commands = scriptCommands?.invoke()
        private var closed = false

        init {
            isDaemon = true
        }

        override fun run() {
            runCatching {
                try {
                    input.use { drain() }
                } finally {
                    finishCommands()
                }
            }.onFailure(::report)
        }

        // 某些管道的阻塞读无法被 interrupt 唤醒。主线程返回前刷出尾行，禁止迟到的写入污染下一步。
        private fun finishCommands() {
            if (commands == null) return
            synchronized(commands) {
                if (closed) return
                closed = true
                commands.close()
            }
        }

        private fun drain() {
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var retry = true
            while (!isInterrupted) {
                readingSince = System.nanoTime()
                val count = try {
                    input.read(buffer)
                } catch (failure: IOException) {
                    if (!retry || !process.isAlive) throw failure
                    report(failure)
                    retry = false
                    continue
                } finally {
                    readingSince = 0L
                }
                if (count < 0) return
                if (count == 0) continue
                if (commands != null) {
                    synchronized(commands) {
                        if (closed) return
                        commands.write(buffer, 0, count)
                    }
                }
                if (!discard) enqueue(buffer.copyOf(count))
            }
        }

        fun cancel() {
            interrupt()
            finishCommands()
        }

        fun awaitEnd() {
            // 只对等待管道新数据设短超时；在解析指令或等队列腾出空间时不能打断。
            val started = System.nanoTime()
            while (isAlive) {
                join(EOF_WAIT_MS)
                val since = readingSince
                if (!isAlive || since == 0L) continue
                val now = System.nanoTime()
                if (TimeUnit.NANOSECONDS.toMillis(now - since) >= EOF_WAIT_MS ||
                    TimeUnit.NANOSECONDS.toMillis(now - started) >= MAX_BACKGROUND_MS
                ) {
                    cancel()
                    join(CHECK_MS)
                    report(IOException("Output still open after process exit"))
                    return
                }
            }
        }
    }

    private fun enqueue(chunk: ByteArray) {
        if (discard || pending.offer(chunk)) return
        var previous = consumed
        var lastProgress = System.nanoTime()
        while (!discard) {
            if (consumer?.isAlive == false) break
            if (pending.offer(chunk, CHECK_MS, TimeUnit.MILLISECONDS)) return
            if (previous != consumed) {
                previous = consumed
                lastProgress = System.nanoTime()
            } else if (TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - lastProgress) >= stallMs) {
                break
            }
        }
        if (!discard) abandon(IOException("Output consumer stopped draining"))
    }

    // 只终止普通日志通道；读端的指令解析器不受影响。
    private fun abandon(cause: Throwable) {
        discard = true
        pending.clear()
        pending.offer(END)
        consumer?.interrupt()
        report(cause)
    }

    override fun read(): Int {
        if (!nextChunk()) return -1
        consumed++
        return current.read()
    }

    override fun read(bytes: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!nextChunk()) return -1
        return current.read(bytes, off, len).also { consumed += it }
    }

    private fun nextChunk(): Boolean {
        if (eof) return false
        if (current.available() == 0) {
            consumer = Thread.currentThread()
            val chunk = pending.take()
            if (chunk === END) {
                eof = true
                return false
            }
            current = ByteArrayInputStream(chunk)
        }
        return true
    }

    fun finish() {
        runCatching {
            readers.forEach { it.awaitEnd() }
            enqueue(END)
            finished.countDown()
            // 按无进展时间而非总耗时判定卡死，允许仍在消费的日志全部排空。
            do {
                val before = consumed
                handler.join(if (discard) CHECK_MS else stallMs)
            } while (!discard && handler.isAlive && consumed != before)
            if (handler.isAlive || !eof) {
                handler.interrupt()
                abandon(IOException("Output handler did not reach EOF"))
            }
        }.onFailure {
            finished.countDown()
            readers.forEach { reader -> runCatching { reader.cancel() } }
            handler.interrupt()
            abandon(it)
        }
    }

    fun report(cause: Throwable) {
        if (!reported.compareAndSet(false, true)) return
        // 提示本身也可能经过故障中的上报通道，不能在读管道或等待进程的线程上同步发送。
        runCatching {
            thread(name = "worker-output-notice", isDaemon = true) {
                logger.warn("Command log collection degraded", cause)
                runCatching { onError(NOTICE) }.onFailure { logger.warn("Failed to report output error", it) }
            }
        }
    }

    companion object {
        private const val MAX_CHUNKS = 512 // 每条命令最多缓存 4 MiB 原始字节
        // 预留 LoggerService 的上传重试和本地归档降级时间。
        const val STALL_MS = 180_000L
        private const val EOF_WAIT_MS = 3_000L
        private const val MAX_BACKGROUND_MS = 180_000L
        private const val CHECK_MS = 100L
        private val END = ByteArray(0)
        private const val NOTICE = "日志采集异常，控制台及本地日志可能缺失或乱序。请联系平台开发者。"
        private val logger = LoggerFactory.getLogger(CommandOutput::class.java)
    }
}
