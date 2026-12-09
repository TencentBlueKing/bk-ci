package com.tencent.devops.worker.common.utils

import com.tencent.devops.common.api.enums.OSType
import com.tencent.devops.worker.common.task.script.ScriptEnvUtils
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EnvReplaceRulesTest {

    @Test
    fun bashSingleQuoteKeepsSymbols() {
        assertEquals("'it'\\''s'", EnvReplaceRules.bashSingleQuote("it's"))
        assertEquals("'a&b\"c'", EnvReplaceRules.bashSingleQuote("a&b\"c"))
        assertEquals("'line1\nline2'", EnvReplaceRules.bashSingleQuote("line1\nline2"))
    }

    @Test
    fun shellNameSkipsContextKeysAndKeepsPlainNames() {
        assertTrue(EnvReplaceRules.acceptShellName("BK_CI_PIPELINE_ID"))
        assertFalse(EnvReplaceRules.acceptShellName("variables.foo"))
        assertFalse(EnvReplaceRules.acceptShellName("FOO-BAR"))
        assertFalse(EnvReplaceRules.acceptShellName("中文"))
    }

    @Test
    fun shellNameRejectsBashReservedNames() {
        assertFalse(EnvReplaceRules.acceptShellName("RANDOM"))
        assertFalse(EnvReplaceRules.acceptShellName("OPTIND"))
        assertFalse(EnvReplaceRules.acceptShellName("HISTCMD"))
        assertFalse(EnvReplaceRules.shellRuntimeEnv(mapOf("RANDOM" to "a[evil]0")).containsKey("RANDOM"))
    }

    @Test
    fun batNameKeepsValuesWithSymbolsAndSkipsContextKeys() {
        val env = EnvReplaceRules.batRuntimeEnv(
            mapOf(
                "GREETING" to "a&b\n\"c\"",
                "variables.foo" to "hidden",
                "job.id" to "1"
            )
        )
        assertEquals("a&b\n\"c\"", env["GREETING"])
        assertFalse(env.containsKey("variables.foo"))
        assertFalse(env.containsKey("job.id"))
    }

    @Test
    fun pipelineVariableTrueOverridesProjectSetting() {
        val previous = EnvReplaceRuntime.projectEnabled
        try {
            EnvReplaceRuntime.projectEnabled = false
            assertFalse(EnvReplaceRuntime.enabled(emptyMap()))
            assertTrue(EnvReplaceRuntime.enabled(mapOf(EnvReplaceRuntime.PIPELINE_VARIABLE to "true")))
            assertTrue(EnvReplaceRuntime.enabled(mapOf(EnvReplaceRuntime.PIPELINE_VARIABLE to "TRUE")))
            assertFalse(EnvReplaceRuntime.enabled(mapOf(EnvReplaceRuntime.PIPELINE_VARIABLE to "false")))

            EnvReplaceRuntime.projectEnabled = true
            assertTrue(EnvReplaceRuntime.enabled(emptyMap()))
            assertFalse(EnvReplaceRuntime.enabled(mapOf(EnvReplaceRuntime.PIPELINE_VARIABLE to "false")))
        } finally {
            EnvReplaceRuntime.projectEnabled = previous
        }
    }

    @Test
    fun decodeKeepsLegacyTrimAndRestoresEncodedSymbols() {
        assertEquals("hello", ScriptEnvUtils.decodeScriptEnvValue("  hello  "))
        val encoded = "\u0001it%27s%0Aline%2525"
        assertEquals("it%27s\nline%25", ScriptEnvUtils.decodeScriptEnvValue(encoded))
    }

    @Test
    fun windowsSetEnvDoesNotEchoValuesBackToCmd() {
        val workspace = File(System.getProperty("java.io.tmpdir"), "env_replace_bat_safe")
        workspace.deleteRecursively()
        workspace.mkdirs()
        val bat = EnvReplaceBatScriptUtil.getCommandFile(
            buildId = "bat_safe",
            script = "echo hi",
            runtimeVariables = mapOf("GREETING" to "a&b\n\"c\""),
            dir = workspace,
            workspace = workspace
        ).readText()
        assertFalse(bat.contains("echo !bk_val!"))
        assertFalse(bat.contains("echo !bk_key!"))
        assertFalse(bat.contains("%~1=%~2"))
        assertFalse(bat.contains("BK_ENV_VAL"))
        assertFalse(bat.contains("setlocal EnableDelayedExpansion"))
        assertFalse(bat.contains("BK_CI_LF"))
        assertTrue(bat.contains(":setEnvFromFile"))
        assertTrue(bat.contains("-FromEnvVar"))
        assertTrue(bat.contains("-ValueFile"))
        assertFalse(bat.contains("-Value \"%"))
        assertTrue(bat.contains("BK_ARG2:~0,1"))
        assertFalse(bat.contains("%~2:~0,1"))
        assertTrue(bat.contains("fromenv BK_ARG2"))
        assertTrue(bat.contains("bk_commit_env_"))
        assertTrue(bat.contains("setter.bat"))
        assertTrue(bat.contains("powershell -NoProfile -ExecutionPolicy Bypass -File"))
        assertFalse(bat.contains("set WORKSPACE="))
        assertFalse(bat.contains("set DEVOPS_BUILD_SCRIPT_FILE="))
        assertFalse(bat.contains("a&b"))
        assertTrue(bat.contains("%${EnvReplaceBatScriptUtil.FLAG_FILE_ENV}%"))
        assertFalse(bat.contains("set file_save_dir=\"$"))
        assertTrue(bat.contains(":ciTaskSetFlag\r\n    setlocal DisableDelayedExpansion"))
        assertTrue(bat.contains("echo %~1 >>\"%file_save_dir%\"\r\n    endlocal\r\n    goto:eof"))
        workspace.deleteRecursively()
    }

    @Test
    fun windowsStartupEnvKeepsSymbolsOutOfTheScript() {
        val scriptFile = File.createTempFile("startup-env", ".bat")
        scriptFile.deleteOnExit()
        val workspace = File("/data/ws/a&b")
        val env = EnvReplaceBatScriptUtil.startupEnv(
            runtimeVariables = mapOf(
                "GREETING" to "a&b\n\"c\"",
                "WORKSPACE" to "from-runtime"
            ),
            workspace = workspace,
            scriptFile = scriptFile,
            dir = workspace,
            buildId = "startup_env"
        )
        assertEquals("a&b\n\"c\"", env["GREETING"])
        assertEquals(workspace.absolutePath, env["WORKSPACE"])
        assertEquals(scriptFile.absolutePath, env["DEVOPS_BUILD_SCRIPT_FILE"])
        assertEquals(
            File(workspace, ScriptEnvUtils.getFlagFile("startup_env")).absolutePath,
            env[EnvReplaceBatScriptUtil.FLAG_FILE_ENV]
        )
    }

    @Test
    fun windowsCommitScriptKeepsMultilineInResultFileOnly() {
        val script = checkNotNull(
            EnvReplaceRulesTest::class.java.getResourceAsStream("/script/bk-commit-script-env.ps1")
        ).bufferedReader().readText()
        assertTrue(script.contains("if (${'$'}hasBreak) { exit 0 }"))
        assertTrue(script.contains(""".Replace('"', '""')"""))
        assertTrue(script.contains("DisableDelayedExpansion"))
        assertFalse(script.contains("BK_CI_ML"))
        assertFalse(script.contains("BK_ENV_VAL"))
    }

    @Test
    fun windowsEnvCollapseReplacesSystemPathAndTempInPlace() {
        val collapsed = EnvReplaceRules.collapseEnvKeys(
            linkedMapOf(
                "Path" to "C:\\Windows",
                "TEMP" to "C:\\Temp",
                "path" to "C:\\custom",
                "temp" to "D:\\tmp"
            )
        )
        assertEquals(setOf("Path", "TEMP"), collapsed.keys)
        assertEquals("C:\\custom", collapsed["Path"])
        assertEquals("D:\\tmp", collapsed["TEMP"])
        assertFalse(collapsed.containsKey("path"))
        assertFalse(collapsed.containsKey("temp"))
    }

    @Test
    fun windowsPlanKeepsSystemPathKeyWhenRuntimeUsesDifferentCase() {
        val kept = EnvReplaceRules.planPosixStartupEnv(
            runtimeVariables = mapOf("path" to "C:\\custom", "temp" to "D:\\tmp"),
            baseEnv = linkedMapOf("Path" to "C:\\Windows", "TEMP" to "C:\\Temp"),
            blockLimit = EnvReplaceRules.LINUX_EXEC_ENV_LIMIT,
            margin = 0,
            ignoreCase = true
        )
        assertEquals("C:\\custom", kept.environment["Path"])
        assertEquals("D:\\tmp", kept.environment["TEMP"])
        assertFalse(kept.environment.containsKey("path"))
        assertFalse(kept.environment.containsKey("temp"))

        val spilledTemp = "T".repeat(500)
        val spilledPath = "P".repeat(500)
        val spilled = EnvReplaceRules.planPosixStartupEnv(
            runtimeVariables = mapOf("temp" to spilledTemp, "path" to spilledPath),
            baseEnv = linkedMapOf("Path" to "C:\\Windows", "TEMP" to "C:\\Temp"),
            valueDirPath = "/v",
            blockLimit = 80,
            margin = 0,
            ignoreCase = true
        )
        assertEquals("C:\\Windows", spilled.environment["Path"])
        assertFalse(spilled.environment.containsKey("TEMP"))
        assertFalse(spilled.environment.containsKey("temp"))
        assertEquals(spilledTemp, spilled.files["temp"])
        assertEquals(spilledPath, spilled.files["path"])
    }

    @Test
    fun posixExecLimitIsTwoMibOnLinuxAndOneMibOnMac() {
        assertEquals(2 * 1024 * 1024, EnvReplaceRules.LINUX_EXEC_ENV_LIMIT)
        assertEquals(1 * 1024 * 1024, EnvReplaceRules.MAC_EXEC_ENV_LIMIT)
        assertEquals(EnvReplaceRules.LINUX_EXEC_ENV_LIMIT, EnvReplaceRules.posixExecEnvLimit(OSType.LINUX))
        assertEquals(EnvReplaceRules.MAC_EXEC_ENV_LIMIT, EnvReplaceRules.posixExecEnvLimit(OSType.MAC_OS))
        assertEquals(6L, EnvReplaceRules.posixEnvEntryBytes("A", "中"))
    }

    @Test
    fun posixPlanSpillsLargestVariableWhenExecBudgetIsFull() {
        val reserved = mapOf("WORKSPACE" to "/ws")
        val valueDir = "/tmp/values"
        val fitted = EnvReplaceRules.planPosixStartupEnv(
            runtimeVariables = mapOf("SMALL" to "s", "RANDOM" to "skip"),
            reservedEnv = reserved,
            valueDirPath = valueDir,
            blockLimit = EnvReplaceRules.LINUX_EXEC_ENV_LIMIT,
            margin = 0
        )
        assertEquals("s", fitted.environment["SMALL"])
        assertFalse(fitted.environment.containsKey("RANDOM"))
        assertTrue(fitted.files.isEmpty())
        assertFalse(fitted.environment.containsKey(EnvReplaceRules.VALUE_DIR_ENV))

        val budget = EnvReplaceRules.posixEnvBlockBytes(fitted.environment) +
            EnvReplaceRules.posixEnvEntryBytes(EnvReplaceRules.VALUE_DIR_ENV, valueDir)
        val large = "L".repeat(4000)
        val spilled = EnvReplaceRules.planPosixStartupEnv(
            runtimeVariables = mapOf("SMALL" to "s", "LARGE" to large, "RANDOM" to "skip"),
            reservedEnv = reserved,
            valueDirPath = valueDir,
            blockLimit = budget.toInt(),
            margin = 0
        )
        assertEquals("s", spilled.environment["SMALL"])
        assertEquals("/ws", spilled.environment["WORKSPACE"])
        assertFalse(spilled.environment.containsKey("LARGE"))
        assertEquals(large, spilled.files["LARGE"])
        assertEquals(valueDir, spilled.environment[EnvReplaceRules.VALUE_DIR_ENV])
        assertFalse(spilled.files.containsKey("RANDOM"))
        assertTrue(EnvReplaceRules.posixEnvBlockBytes(spilled.environment) <= budget)
    }

    @Test
    fun posixPlanRemovesSpilledInheritedValueAndKeepsBasePath() {
        val greeting = "G".repeat(2000)
        val businessPath = "P".repeat(2000)
        val plan = EnvReplaceRules.planPosixStartupEnv(
            runtimeVariables = mapOf("GREETING" to greeting, "PATH" to businessPath),
            baseEnv = mapOf("GREETING" to "old", "PATH" to "/bin", "AGENT" to "1"),
            reservedEnv = mapOf("WORKSPACE" to "/ws"),
            valueDirPath = "/v",
            blockLimit = 200,
            margin = 0
        )
        assertFalse(plan.environment.containsKey("GREETING"))
        assertEquals(greeting, plan.files["GREETING"])
        assertEquals("/bin", plan.environment["PATH"])
        assertEquals(businessPath, plan.files["PATH"])
        assertEquals("1", plan.environment["AGENT"])
        assertEquals("/ws", plan.environment["WORKSPACE"])
    }

    @Test
    fun bashQuoteRoundTrip() {
        val value = "it's \"a&b\"\nline2%"
        val script = "export GREETING=${EnvReplaceRules.bashSingleQuote(value)}\nprintf '%s' \"\$GREETING\"\n"
        val file = File.createTempFile("env-replace", ".sh")
        file.writeText(script)
        file.deleteOnExit()
        val process = ProcessBuilder("bash", file.absolutePath)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(process.waitFor(20, TimeUnit.SECONDS))
        assertEquals(0, process.exitValue(), output)
        assertEquals(value, output)
    }
}
