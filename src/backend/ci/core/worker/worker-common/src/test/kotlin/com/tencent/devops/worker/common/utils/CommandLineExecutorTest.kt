package com.tencent.devops.worker.common.utils

import com.tencent.devops.worker.common.task.script.ScriptEnvUtils
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.apache.commons.exec.CommandLine
import org.apache.commons.exec.LogOutputStream
import org.apache.commons.exec.PumpStreamHandler
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir

@EnabledOnOs(OS.MAC, OS.LINUX)
@Timeout(15)
class CommandLineExecutorTest {

    @TempDir
    lateinit var dir: Path

    private val notices = LinkedBlockingQueue<String>()
    private val captured = ByteArrayOutputStream()

    private fun executor(sink: OutputStream = captured) = CommandLineExecutor().apply {
        workingDirectory = dir.toFile()
        fifoDirectory = dir
        onLogError = { notices.add(it) }
        streamHandler = PumpStreamHandler(sink, null)
    }

    private fun shell(script: String) = CommandLine("/bin/sh").apply {
        addArgument("-c", false)
        addArgument(script, false)
    }

    @Test
    fun launchMergesStderrInWriteOrder() {
        val collected = StringBuilder()
        val outputStream = object : LogOutputStream() {
            override fun processLine(line: String?, level: Int) {
                if (line != null) {
                    collected.append(line).append('\n')
                }
            }
        }
        val script = """
            i=0
            while [ "${'$'}i" -lt 2000 ]; do
                echo "out${'$'}i"
                echo "err${'$'}i" >&2
                i=${'$'}((i+1))
            done
            printf tail
        """.trimIndent()
        Assertions.assertEquals(0, executor(outputStream).execute(shell(script)))
        val expected = (0 until 2000).joinToString("") { "out$it\nerr$it\n" }
        Assertions.assertEquals(expected + "tail\n", collected.toString())
        Assertions.assertTrue(dir.toFile().list().orEmpty().isEmpty())
        Assertions.assertTrue(notices.isEmpty())
    }

    @Test
    fun nonBlockingStderrDoesNotChangeTeeStdout() {
        Assumptions.assumeTrue(ProcessBuilder("/bin/sh", "-c", "command -v python3").start().waitFor() == 0)
        val command = shell(
            """
                set -e
                python3 -c '
                import os, fcntl
                fcntl.fcntl(2, fcntl.F_SETFL, fcntl.fcntl(2, fcntl.F_GETFL) | os.O_NONBLOCK)
                assert fcntl.fcntl(2, fcntl.F_GETFL) & os.O_NONBLOCK
                assert not fcntl.fcntl(1, fcntl.F_GETFL) & os.O_NONBLOCK
                '
                dd if=/dev/zero bs=65536 count=128 2>/dev/null | tee copy.log
            """.trimIndent()
        )
        Assertions.assertEquals(0, executor().execute(command))
        val copy = dir.resolve("copy.log").toFile()
        Assertions.assertEquals(8L * 1024 * 1024, copy.length())
        Assertions.assertArrayEquals(copy.readBytes(), captured.toByteArray())
        Assertions.assertTrue(notices.isEmpty())
    }

    @Test
    fun fifoUnavailableDrainsBothStreamsAndDoesNotRetryCommand() {
        val executor = executor().apply { fifoDirectory = dir.resolve("missing") }
        val command = shell("echo once >> runs; echo out; echo err >&2; exit 17")
        Assertions.assertEquals(17, executor.execute(command))
        Assertions.assertEquals(listOf("once"), dir.resolve("runs").toFile().readLines())
        Assertions.assertEquals(listOf("err", "out"), captured.toString().trim().lines().sorted())
        assertOneNotice()
    }

    @Test
    fun brokenSinkDoesNotStopDrainingOrMaskExitCode() {
        val sink = object : OutputStream() {
            override fun write(b: Int) = throw IOException("broken sink")
        }
        val command = shell("set -e; dd if=/dev/zero bs=65536 count=256 2>/dev/null; echo ok > done; exit 23")
        Assertions.assertEquals(23, executor(sink).execute(command))
        Assertions.assertEquals("ok\n", dir.resolve("done").toFile().readText())
        assertOneNotice()
    }

    @Test
    fun blockedSinkStillParsesCommandsAfterQueueFills() {
        val latch = CountDownLatch(1)
        val sink = object : OutputStream() {
            override fun write(b: Int) = latch.await()
        }
        val failures = LinkedBlockingQueue<Exception>()
        val executor = executor(sink).apply {
            outputStallMs = 200
            scriptCommands = CommandLineUtils.scriptCommands(dir.toFile(), "UTF-8", "", "build", "job", "step", null) {
                failures.add(it)
            }
        }
        try {
            val command = shell(
                """
                    set -e
                    echo '::set-variable name=first::1'
                    dd if=/dev/zero bs=65536 count=256 2>/dev/null
                    echo
                    echo '::set-variable name=VERSION::1.0.0'
                    echo '::set-output name=image::demo'
                    echo '::set-remark built'
                    echo '::set-error error_code=42,error_message=check'
                    printf '::set-gate-value name=coverage::80'
                """.trimIndent()
            )
            Assertions.assertEquals(0, executor.execute(command))
            Assertions.assertTrue(failures.isEmpty())
            val context = dir.resolve(ScriptEnvUtils.getContextFile("build")).toFile().readLines()
            Assertions.assertEquals(
                listOf(
                    "variables.first=1",
                    "variables.VERSION=1.0.0",
                    "jobs.job.steps.step.outputs.image=demo",
                    "BK_CI_BUILD_REMARK=built"
                ),
                context
            )
            Assertions.assertEquals(mapOf("42" to "check"), ScriptEnvUtils.getSetError("build", dir.toFile()))
            val gate = dir.resolve(ScriptEnvUtils.getQualityGatewayEnvFile()).toFile()
            Assertions.assertEquals("coverage=80\n", gate.readText())
            assertOneNotice()
        } finally {
            latch.countDown()
            ExecutorUtil.removeThreadLocal()
        }
    }

    @Test
    fun fallbackParsesSplitCommandsWithoutJoiningDifferentStreams() {
        val executor = executor().apply {
            fifoDirectory = dir.resolve("missing")
            scriptCommands = CommandLineUtils.scriptCommands(dir.toFile(), "UTF-8", "", null, null, null, null) {
                throw it
            }
        }
        val command = shell(
            """
                printf '::set-gate-value name=coverage::'
                echo 'diagnostic' >&2
                printf '80\n'
                printf '::set-gate-value name=tests::42' >&2
            """.trimIndent()
        )
        Assertions.assertEquals(0, executor.execute(command))
        val gate = dir.resolve(ScriptEnvUtils.getQualityGatewayEnvFile()).toFile()
        Assertions.assertEquals(listOf("coverage=80", "tests=42"), gate.readLines().sorted())
        assertOneNotice()
    }

    @Test
    fun slowButProgressingSinkDrainsAfterProcessExit() {
        val sink = object : OutputStream() {
            override fun write(b: Int) = captured.write(b)

            override fun write(b: ByteArray, off: Int, len: Int) {
                // 总耗时超过多个停滞窗口，但每个窗口都有进展。
                Thread.sleep(30)
                captured.write(b, off, len)
            }
        }
        val executor = executor(sink).apply { outputStallMs = 250 }
        val command = shell("dd if=/dev/zero bs=8192 count=16 2>/dev/null; printf tail")
        Assertions.assertEquals(0, executor.execute(command))
        Assertions.assertArrayEquals(ByteArray(8192 * 16) + "tail".toByteArray(), captured.toByteArray())
        Assertions.assertTrue(notices.isEmpty())
    }

    @Test
    fun handlerStartFailureDoesNotBreakPipeOrHideRealFailure() {
        val executor = executor()
        executor.streamHandler = object : PumpStreamHandler(captured, null) {
            override fun start() = throw IOException("handler startup failed")
        }
        val command = shell("set -e; dd if=/dev/zero bs=65536 count=128 2>/dev/null; exit 1")
        Assertions.assertEquals(1, executor.execute(command))
        assertOneNotice()
    }

    @Test
    fun inheritedWriterDoesNotKeepForegroundCommandWaitingForEof() {
        // 后台任务继承两个写端。主命令结束后不能一直等 EOF，已经写出的尾行仍需保留。
        val command = shell("sleep 20 & echo ${'$'}! > pid; printf '%s' \"${'$'}VALUE\"; exit 9")
        try {
            Assertions.assertEquals(9, executor().execute(command, mutableMapOf("VALUE" to "tail")))
            Assertions.assertEquals("tail", captured.toString())
            assertOneNotice()
        } finally {
            val pid = dir.resolve("pid").toFile().readText().trim().toLong()
            ProcessHandle.of(pid).ifPresent { it.destroy() }
        }
    }

    @Test
    fun stopFailureIsReportedWithoutFailingCommand() {
        val executor = executor()
        executor.streamHandler = object : PumpStreamHandler(captured, null) {
            override fun stop() {
                super.stop()
                throw IOException("close failed")
            }
        }
        Assertions.assertEquals(0, executor.execute(shell("echo ok")))
        Assertions.assertEquals("ok\n", captured.toString())
        assertOneNotice()
    }

    @Test
    fun launchFailureIsNotSwallowedAndReleasesFifo() {
        Assertions.assertThrows(IOException::class.java) {
            executor().execute(CommandLine(File(dir.toFile(), "nonexistent")))
        }
        Assertions.assertTrue(dir.toFile().list().orEmpty().isEmpty())
    }

    private fun assertOneNotice() {
        val notice = notices.poll(1, TimeUnit.SECONDS).orEmpty()
        Assertions.assertTrue(notice.contains("联系平台开发者") && notice.contains("可能缺失"))
        Assertions.assertTrue(notices.isEmpty())
    }
}
