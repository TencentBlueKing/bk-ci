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

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Platform
import com.tencent.devops.worker.common.logger.LoggerService
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.PosixFilePermissions
import org.apache.commons.exec.CommandLine
import org.apache.commons.exec.DefaultExecutor
import org.apache.commons.exec.ExecuteStreamHandler
import org.apache.commons.exec.Executor

@Suppress("DEPRECATION")
class CommandLineExecutor : DefaultExecutor() {

    internal var onLogError: (String) -> Unit = { LoggerService.addErrorLine(it) }
    internal var fifoDirectory: Path? = null
    internal var scriptCommands: (() -> OutputStream)? = null
    internal var outputStallMs = CommandOutput.STALL_MS

    override fun execute(command: CommandLine, environment: MutableMap<String, String>?): Int {
        if (workingDirectory != null && !workingDirectory.exists()) {
            throw IOException(workingDirectory.toString() + " doesn't exist.")
        }

        return executeInternal(command, environment, workingDirectory, streamHandler)
    }

    /**
     * Unix 的 redirectErrorStream(true) 让 fd 1/2 共享文件状态，子进程对 stderr 设置
     * O_NONBLOCK 会连带使 tee 写 stdout 失败。分别打开同一 FIFO，隔离标志位，同时按内核
     * 接收的字节顺序读取。应用层尚未 flush 的输出和超长并发写不在保序范围内。
     */
    private fun startProcess(builder: ProcessBuilder, output: CommandOutput): Pair<Process, List<InputStream>> {
        if (File.separatorChar == '\\') {
            val process = builder.redirectErrorStream(true).start()
            return process to listOf(process.inputStream)
        }
        val fifo = runCatching { CommandFifo.open(fifoDirectory) }.getOrElse {
            // 无 JNA 或文件系统不支持 FIFO 时退回独立双管道，优先保证主任务，不再共享 fd。
            output.report(it)
            val process = builder.start()
            return process to listOf(process.inputStream, process.errorStream)
        }
        try {
            val target = ProcessBuilder.Redirect.appendTo(fifo.path.toFile())
            // 只有准备阶段允许降级；启动失败必须原样上抛，禁止重跑可能有副作用的命令。
            val process = builder.redirectOutput(target).redirectError(target).start()
            return process to listOf(fifo.reader)
        } catch (failure: Throwable) {
            runCatching { fifo.reader.close() }
            throw failure
        } finally {
            fifo.release(output)
        }
    }

    /**
     * Execute an internal process. If the executing thread is interrupted while waiting for the
     * child process to return the child process will be killed.
     *
     * @param command the command to execute
     * @param environment the execution environment
     * @param dir the working directory
     * @param streams process the streams (in, out, err) of the process
     * @return the exit code of the process
     * @throws IOException executing the process failed
     */
    private fun executeInternal(
        command: CommandLine,
        environment: Map<String, String>?,
        dir: File?,
        streams: ExecuteStreamHandler
    ): Int {
        val builder = ProcessBuilder(*command.toStrings()).directory(dir)
        if (environment != null) {
            builder.environment().apply {
                clear()
                putAll(environment)
            }
        }
        val output = CommandOutput(streams, onLogError, scriptCommands, outputStallMs)
        val (process, inputs) = startProcess(builder, output)
        try {
            output.start(process, inputs)
            processDestroyer?.add(process)
            watchdog?.start(process)
            val exitValue = try {
                process.waitFor()
            } catch (e: InterruptedException) {
                process.destroy()
                Executor.INVALID_EXITVALUE
            } finally {
                // see http://bugs.sun.com/view_bug.do?bug_id=6420270
                // see https://issues.apache.org/jira/browse/EXEC-46
                // Process.waitFor should clear interrupt status when throwing InterruptedException
                // but we have to do that manually
                Thread.interrupted()
            }

            watchdog?.let {
                it.stop()
                try {
                    it.checkException()
                } catch (e: IOException) {
                    throw e
                } catch (e: Exception) {
                    throw IOException(e.message, e)
                }
            }

            return exitValue
        } finally {
            // 日志收尾不参与退出码判定，不能覆盖真实的脚本失败、取消或超时。
            runCatching { output.finish() }.onFailure(output::report)
            processDestroyer?.remove(process)
        }
    }
}

private class CommandFifo private constructor(
    val path: Path,
    val reader: InputStream,
    private val anchor: AutoCloseable
) {
    fun release(output: CommandOutput) {
        // 子进程已持有两个写端，立即移除路径。释放临时写端后，最后一个真正的写端关闭才会收到 EOF。
        runCatching { anchor.close() }.onFailure(output::report)
        runCatching { Files.deleteIfExists(path) }.onFailure(output::report)
        runCatching { Files.deleteIfExists(path.parent) }.onFailure(output::report)
    }

    private interface LibC : Library {
        fun mkfifo(path: String, mode: Int): Int
    }

    companion object {
        private val libc by lazy { Native.load("c", LibC::class.java) }
        private const val OWNER_READ_WRITE = 0x180 // 0600

        fun open(parent: Path?): CommandFifo {
            // POSIX 未定义在 FIFO 上以 O_RDWR 打开的行为，只在已知支持的系统使用该握手方式。
            check(Platform.isLinux() || Platform.isMac()) { "Unsupported FIFO platform" }
            val mode = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
            val dir = if (parent == null) {
                Files.createTempDirectory("bk-output-", mode)
            } else {
                Files.createTempDirectory(parent, "bk-output-", mode)
            }
            val path = dir.resolve("stream")
            var anchor: AutoCloseable? = null
            try {
                if (libc.mkfifo(path.toAbsolutePath().toString(), OWNER_READ_WRITE) != 0) {
                    throw IOException("mkfifo failed: errno=${Native.getLastError()}")
                }
                // Linux/macOS 上先以 O_RDWR 打开，读端和 ProcessBuilder 的两个 open 均无需等待对端。
                // 不用阻塞在 open 的后台线程，启动失败也能直接回收所有句柄。
                anchor = Files.newByteChannel(path, READ, WRITE)
                return CommandFifo(path, Files.newInputStream(path), anchor)
            } catch (failure: Throwable) {
                runCatching { anchor?.close() }
                runCatching { Files.deleteIfExists(path) }
                runCatching { Files.deleteIfExists(dir) }
                throw failure
            }
        }
    }
}
