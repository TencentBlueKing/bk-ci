/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of
 * the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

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
 * 每条命令独享一个有界缓冲。commons-exec 的泵在下游写异常时会直接退出，若它直接读进程输出，
 * 管道写满后进程就无法结束。读取线程只搬运字节，解析、脱敏、指令和上报仍由原来的单个泵串行处理。
 */
internal class CommandOutput(
    private val streams: ExecuteStreamHandler,
    private val onError: (String) -> Unit
) : InputStream() {
    private val pending = ArrayBlockingQueue<ByteArray>(MAX_CHUNKS)
    private val readers = mutableListOf<Thread>()
    private val finished = CountDownLatch(1)
    private lateinit var handler: Thread
    private val reported = AtomicBoolean()
    private var current = ByteArrayInputStream(END)

    @Volatile private var discard = false
    @Volatile private var eof = false
    @Volatile private var consumer: Thread? = null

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
            readers += thread(name = "worker-output-reader", isDaemon = true) {
                runCatching { input.use { drain(it, process) } }.onFailure(::report)
            }
        }
    }

    private fun drain(input: InputStream, process: Process) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        try {
            while (!discard) {
                val count = input.read(buffer)
                if (count < 0) return
                if (count == 0) continue
                val chunk = buffer.copyOf(count)
                if (consumer?.isAlive == false || !pending.offer(chunk, STALL_MS, TimeUnit.MILLISECONDS)) {
                    abandon(IOException("Output consumer stopped draining"))
                }
            }
        } catch (failure: IOException) {
            if (!process.isAlive) {
                report(failure)
                return
            }
            abandon(failure)
        }
        // 消费端不可用时绕过整个处理链；读取瞬时失败也给仍在运行的进程一次继续排空的机会。
        input.copyTo(OutputStream.nullOutputStream())
    }

    // 下游死亡或持续无进展：仍须读至 EOF，不能关闭读端引发 SIGPIPE，也不能拼接残缺的脚本指令。
    private fun abandon(cause: Throwable) {
        discard = true
        pending.clear()
        pending.offer(END)
        consumer?.interrupt()
        report(cause)
    }

    override fun read(): Int {
        return if (nextChunk()) current.read() else -1
    }

    override fun read(bytes: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        return if (nextChunk()) current.read(bytes, off, len) else -1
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
        // 后台子进程可能长期持有写端，日志回调也可能阻塞。两者都不能无限延长主任务的生命周期。
        runCatching {
            readers.forEach { reader ->
                reader.join(DRAIN_MS)
                if (reader.isAlive) {
                    reader.interrupt()
                    report(IOException("Output still open after process exit"))
                }
            }
            if (!discard && !pending.offer(END, STALL_MS, TimeUnit.MILLISECONDS)) {
                abandon(IOException("Output queue stalled at process exit"))
            }
            finished.countDown()
            handler.join(if (discard) CANCEL_MS else DRAIN_MS)
            if (handler.isAlive || !eof) {
                handler.interrupt()
                abandon(IOException("Output handler did not reach EOF"))
            }
        }.onFailure {
            finished.countDown()
            readers.forEach(Thread::interrupt)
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
        private const val STALL_MS = 2_000L
        private const val DRAIN_MS = 3_000L
        private const val CANCEL_MS = 100L
        private val END = ByteArray(0)
        private const val NOTICE = "日志采集异常，控制台日志可能缺失或乱序。请联系平台开发者，并查看构建机本地原始日志。"
        private val logger = LoggerFactory.getLogger(CommandOutput::class.java)
    }
}
