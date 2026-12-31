package com.tencent.devops.worker.common.utils

import com.tencent.devops.common.api.exception.TaskExecuteException
import com.tencent.devops.process.utils.PIPELINE_TASK_MESSAGE_STRING_LENGTH_MAX
import com.tencent.devops.worker.common.api.ApiFactory
import com.tencent.devops.worker.common.task.script.ScriptEnvUtils
import java.io.File
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class CommandLineUtilsTest {

    /** 各用例在 java.io.tmpdir 下写入的临时结果文件，统一清理 */
    private val resultLogFiles = listOf(
        "appendVariableToFileTest",
        "appendRemarkToFileTest",
        "appendOutputToFileTest",
        "appendOutputToFileMultiLineTest",
        "appendGateToFileTest"
    )

    @AfterEach
    fun cleanResultLogFiles() {
        val tmpDir = File(System.getProperty("java.io.tmpdir"))
        resultLogFiles.forEach { name -> File(tmpDir, name).delete() }
    }

    @Test
    fun reportProgressRateTest() {
        fun func(str: String) = CommandLineUtils.reportProgressRate("test", str)
        /*不识别*/
        Assertions.assertEquals(func("echo \"::set-progress-rate 0.3758\""), null)
        Assertions.assertEquals(func("echo '::set-progress-rate 0.3758'"), null)
        Assertions.assertEquals(func("echo ::set-progress-rate 0.3758"), null)
        Assertions.assertEquals(func("print(\"::set-progress-rate 0.3758\")"), null)
        /*windows兼容*/
        Assertions.assertEquals(func("\"::set-progress-rate 0.3758\""), 0.3758)
        /*默认*/
        Assertions.assertEquals(func("::set-progress-rate 0.3758"), 0.3758)
        /*兼容多空格*/
        Assertions.assertEquals(func("::set-progress-rate    0.3758"), 0.3758)
        Assertions.assertEquals(func(" ::set-progress-rate 0.3758"), 0.3758)
        /*非法数字*/
        Assertions.assertEquals(func("::set-progress-rate 1.1"), null)
        Assertions.assertEquals(func("::set-progress-rate abc"), null)
    }

    @Test
    fun reportProgressDetailTest() {
        fun func(str: String) = CommandLineUtils.reportProgressRate("test-json", str, "build-1")
        val fullPayload = """::set-progress-rate {"progress":{"value":0.33335,"summary":"1/3"},"subtasks":""" +
            """{"items":[{"name":"download","progress":0.5,"status":"running"}]},"timeline":""" +
            """{"items":[{"name":"prepare","startTime":"2026-05-27T07:00:00Z","duration":1000}]}}"""

        Assertions.assertEquals(func(fullPayload), 0.3334)
        Assertions.assertEquals(func("""::set-progress-rate {"progress":{"value":0.5}}"""), 0.5)
        Assertions.assertEquals(func("""::set-progress-rate {"progress":{"value":1.1}}"""), null)
        Assertions.assertEquals(func("""::set-progress-rate {"progress":{"value":0.5},"subtasks":{"items":[]}}"""), 0.5)
        Assertions.assertEquals(func("""::set-progress-rate {"progress":{"value":0.5},"timeline":{"items":[]}}"""), 0.5)
        Assertions.assertEquals(
            func(
                """::set-progress-rate {"progress":{"value":0.5},"subtasks":""" +
                    """{"items":[{"name":"a","progress":0.5,"status":"unknown"}]}}"""
            ),
            null
        )
    }

    @Test
    fun appendVariableToFileTest() {
        fun func(str: String) = CommandLineUtils.appendVariableToFile(
            str, File(System.getProperty("java.io.tmpdir")), "appendVariableToFileTest"
        )
        /*不识别*/
        Assertions.assertEquals(func("echo \"::set-variable name=RESULT::test\""), null)
        Assertions.assertEquals(func("echo '::set-variable name=RESULT::test'"), null)
        Assertions.assertEquals(func("echo ::set-variable name=RESULT::test"), null)
        Assertions.assertEquals(func("print(\"::set-variable name=RESULT::test\")"), null)
        /*多空格*/
        Assertions.assertEquals(func(" ::set-variable name=RESULT::test"), null)
        Assertions.assertEquals(func("::set-variable   name=RESULT::test"), null)
        /*windows兼容*/
        Assertions.assertEquals(func("\"::set-variable name=RESULT::test\""), "variables.RESULT=test\n")
        /*默认*/
        Assertions.assertEquals(func("::set-variable name=RESULT::test"), "variables.RESULT=test\n")
    }

    @Test
    fun appendRemarkToFileTest() {
        fun func(str: String) = CommandLineUtils.appendRemarkToFile(
            str, File(System.getProperty("java.io.tmpdir")), "appendRemarkToFileTest"
        )
        /*不识别*/
        Assertions.assertEquals(func("echo \"::set-remark 备注信息\""), null)
        Assertions.assertEquals(func("echo '::set-remark 备注信息'"), null)
        Assertions.assertEquals(func("echo ::set-remark 备注信息"), null)
        Assertions.assertEquals(func("print(\"::set-remark 备注信息\")"), null)
        /*多空格*/
        Assertions.assertEquals(func(" ::set-remark 备注信息"), null)
        /*windows兼容*/
        Assertions.assertEquals(func("\"::set-remark 备注信息\""), "BK_CI_BUILD_REMARK=备注信息\n")
        /*默认*/
        Assertions.assertEquals(func("::set-remark 备注信息"), "BK_CI_BUILD_REMARK=备注信息\n")
        Assertions.assertEquals(func("::set-remark   备注信息"), "BK_CI_BUILD_REMARK=  备注信息\n")
    }

    @Test
    fun appendOutputToFileTest() {
        val jobId = "job_xx"
        val stepId = "step_xx"
        fun func(str: String) = CommandLineUtils.appendOutputToFile(
            tmpLine = str,
            workspace = File(System.getProperty("java.io.tmpdir")),
            resultLogFile = "appendOutputToFileTest",
            jobId = jobId,
            stepId = stepId
        )
        /*不识别*/
        Assertions.assertEquals(func("echo \"::set-output name=RESULT::test\""), null)
        Assertions.assertEquals(func("echo '::set-output name=RESULT::test'"), null)
        Assertions.assertEquals(func("echo ::set-output name=RESULT::test"), null)
        Assertions.assertEquals(func("print(\"::set-output name=RESULT::test\")"), null)
        /*多空格*/
        Assertions.assertEquals(func(" ::set-output name=RESULT::test"), null)
        Assertions.assertEquals(func("::set-output    name=RESULT::test"), null)
        /*windows兼容*/
        Assertions.assertEquals(
            func("\"::set-output name=RESULT::test\""),
            "jobs.$jobId.steps.$stepId.outputs.RESULT=test\n"
        )
        /*默认*/
        Assertions.assertEquals(
            func("::set-output name=RESULT::test"),
            "jobs.$jobId.steps.$stepId.outputs.RESULT=test\n"
        )
    }

    @Test
    fun appendOutputToFileMultiLineTest() {
        val jobId = "job_xx"
        val stepId = "step_xx"
        fun func(str: String) = CommandLineUtils.appendOutputToFile(
            tmpLine = str,
            workspace = File(System.getProperty("java.io.tmpdir")),
            resultLogFile = "appendOutputToFileMultiLineTest",
            jobId = jobId,
            stepId = stepId
        )
        /*多行内容测试 - Pattern.matches 默认不匹配跨行，::set-output 多行值走 multiLine.log 独立通道*/
        Assertions.assertEquals(
            null,
            func("::set-output name=RESULT::line1\nline2\nline3")
        )

        /*值中包含 :: 的情况 - 只分割第一个 ::*/
        Assertions.assertEquals(
            "jobs.$jobId.steps.$stepId.outputs.RESULT=key1::value1\n",
            func("::set-output name=RESULT::key1::value1")
        )
    }

    @Test
    fun appendGateToFileTest() {
        fun func(str: String) = CommandLineUtils.appendGateToFile(
            str, File(System.getProperty("java.io.tmpdir")), "appendGateToFileTest"
        )
        /*不识别*/
        Assertions.assertEquals(func("echo \"::set-gate-value name=pass_rate::0.9\""), null)
        Assertions.assertEquals(func("echo '::set-gate-value name=pass_rate::0.9'"), null)
        Assertions.assertEquals(func("echo ::set-gate-value name=pass_rate::0.9"), null)
        Assertions.assertEquals(func("print(\"::set-gate-value name=pass_rate::0.9\")"), null)
        /*多空格*/
        Assertions.assertEquals(func(" ::set-gate-value name=pass_rate::0.9"), null)
        Assertions.assertEquals(func("::set-gate-value   name=pass_rate::0.9"), null)
        /*windows兼容*/
        Assertions.assertEquals(func("\"::set-gate-value name=pass_rate::0.9\""), "pass_rate=0.9\n")
        /*默认*/
        Assertions.assertEquals(func("::set-gate-value name=pass_rate::0.9"), "pass_rate=0.9\n")
    }

    @Test
    fun executePersistsCommandsExactlyOnceBeforeReturning(@TempDir workspace: File) {
        assumePosixShell()
        ApiFactory.init()
        File(workspace, "commands.sh").writeText(
            """
                echo '::set-variable name=VERSION::1'
                echo '::set-output name=image::demo' >&2
                printf '::set-gate-value name=coverage::80'
            """.trimIndent()
        )
        try {
            CommandLineUtils.execute(
                command = "/bin/sh commands.sh",
                workspace = workspace,
                print2Logger = true,
                buildId = "build",
                jobId = "job",
                stepId = "step"
            )
            Assertions.assertEquals(
                listOf("variables.VERSION=1", "jobs.job.steps.step.outputs.image=demo"),
                File(workspace, ScriptEnvUtils.getContextFile("build")).readLines()
            )
            Assertions.assertEquals(
                listOf("coverage=80"),
                File(workspace, ScriptEnvUtils.getQualityGatewayEnvFile()).readLines()
            )
        } finally {
            ExecutorUtil.removeThreadLocal()
        }
    }

    @Test
    fun failedContextWriteDoesNotHideFollowingGateOrScriptFailure(@TempDir workspace: File) {
        assumePosixShell()
        ApiFactory.init()
        try {
            // 同名目录使 context 写入必然失败，不依赖运行测试的用户权限。
            Assertions.assertTrue(File(workspace, ScriptEnvUtils.getContextFile("build")).mkdir())
            File(workspace, "commands.sh").writeText(
                """
                    echo '::set-variable name=VERSION::1'
                    echo '::set-gate-value name=coverage::80'
                    exit "${'$'}1"
                """.trimIndent()
            )
            fun run(exitCode: Int) = Assertions.assertThrows(TaskExecuteException::class.java) {
                CommandLineUtils.execute("/bin/sh commands.sh $exitCode", workspace, true, buildId = "build")
            }
            Assertions.assertTrue(run(0).errorMsg.contains("Failed to process script output commands"))
            Assertions.assertTrue(run(17).errorMsg.contains("exit code(17)"))
            Assertions.assertEquals(
                listOf("coverage=80", "coverage=80"),
                File(workspace, ScriptEnvUtils.getQualityGatewayEnvFile()).readLines()
            )
        } finally {
            ExecutorUtil.removeThreadLocal()
        }
    }

    @Test
    fun executeMergesStderrInWriteOrder() {
        assumePosixShell()
        val workspace = File(System.getProperty("java.io.tmpdir"))
        val script = File.createTempFile("log_order_", ".sh", workspace)
        script.deleteOnExit()
        script.writeText("#!/bin/sh\necho out1\necho err1 >&2\necho out2\n")

        val output = CommandLineUtils.execute(script, workspace, false)
        Assertions.assertEquals(listOf("out1", "err1", "out2"), output.lines().filter { it.isNotBlank() })
    }

    @Test
    fun executeKeepsErrorPrefixOnMergedStream() {
        assumePosixShell()
        val workspace = File(System.getProperty("java.io.tmpdir"))
        val script = File.createTempFile("log_error_flag_", ".sh", workspace)
        script.deleteOnExit()
        script.writeText("#!/bin/sh\necho out1\necho '##[error]boom' >&2\necho out2\n")

        val output = CommandLineUtils.execute(script, workspace, false)
        Assertions.assertEquals(
            listOf("out1", "##[error]boom", "out2"),
            output.lines().filter { it.isNotBlank() }
        )
    }

    @Test
    fun executeFailureMessageUsesMergedTail() {
        assumePosixShell()
        val workspace = File(System.getProperty("java.io.tmpdir"))
        val script = File.createTempFile("log_fail_", ".sh", workspace)
        script.deleteOnExit()
        script.writeText("#!/bin/sh\necho out1\necho err1 >&2\nexit 1\n")

        val exception = Assertions.assertThrows(TaskExecuteException::class.java) {
            CommandLineUtils.execute(script, workspace, false)
        }
        Assertions.assertTrue(exception.errorMsg.contains("out1"))
        Assertions.assertTrue(exception.errorMsg.contains("err1"))
        Assertions.assertTrue(exception.errorMsg.contains("exit code(1)"))
    }

    @Test
    fun executeFailureMessageDropsOutputBeyondTail() {
        assumePosixShell()
        val workspace = File(System.getProperty("java.io.tmpdir"))
        val script = File.createTempFile("log_fail_tail_", ".sh", workspace)
        script.deleteOnExit()
        script.writeText(
            "#!/bin/sh\n" +
                "echo HEAD\n" +
                "i=0\n" +
                "while [ \"\$i\" -lt 200 ]; do\n" +
                "  echo 'AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA'\n" +
                "  i=\$((i + 1))\n" +
                "done\n" +
                "echo TAILMARK\n" +
                "exit 1\n"
        )

        val exception = Assertions.assertThrows(TaskExecuteException::class.java) {
            CommandLineUtils.execute(script, workspace, false)
        }
        val tracking = exception.errorMsg.substringAfter("Error message tracking:\n")
        Assertions.assertTrue(tracking.length <= PIPELINE_TASK_MESSAGE_STRING_LENGTH_MAX - 200)
        Assertions.assertTrue(tracking.contains("TAILMARK"))
        Assertions.assertFalse(tracking.contains("HEAD"))
    }

    private fun assumePosixShell() {
        Assumptions.assumeFalse(
            System.getProperty("os.name").orEmpty().lowercase().contains("windows"),
            "合流动序依赖 POSIX shell"
        )
    }
}
