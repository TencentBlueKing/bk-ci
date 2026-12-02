package com.tencent.devops.worker.common.utils

import com.tencent.devops.worker.common.task.script.ScriptEnvUtils
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EnvReplaceShellUtilTest {

    private val tmpDir = File(System.getProperty("java.io.tmpdir"))

    private fun newWorkspace(name: String) = File(tmpDir, name).apply {
        deleteRecursively()
        mkdirs()
    }

    @Test
    fun keepsQuoteAndNewlineThatLegacyStrips() {
        val value = "it's\nline"
        val workspace = newWorkspace("env_replace_compare")
        val legacy = ShellUtil.getCommandFile(
            buildId = "legacy_env",
            script = "echo hi",
            dir = workspace,
            buildEnvs = emptyList(),
            runtimeVariables = mapOf("GREETING" to value),
            workspace = workspace
        ).readText()
        val replaced = EnvReplaceShellUtil.getCommandFile(
            buildId = "new_env",
            script = "echo hi",
            dir = workspace,
            buildEnvs = emptyList(),
            runtimeVariables = mapOf("GREETING" to value),
            workspace = workspace
        ).readText()

        assertTrue(legacy.contains("export GREETING='itsline'"))
        assertFalse(replaced.contains("export GREETING='itsline'"))
        assertFalse(replaced.contains("export GREETING="))
        workspace.deleteRecursively()
    }

    @Test
    fun wrapperDoesNotExportBashReservedOrRuntimeVariables() {
        val workspace = newWorkspace("env_replace_no_export")
        val wrapper = EnvReplaceShellUtil.getCommandFile(
            buildId = "no_export",
            script = "printf done\n",
            dir = workspace,
            buildEnvs = emptyList(),
            runtimeVariables = mapOf(
                "GREETING" to "a&b",
                "RANDOM" to "a[${'$'}(echo evil >&2)0]"
            ),
            workspace = workspace
        ).readText()
        assertFalse(wrapper.contains("export GREETING="))
        assertFalse(wrapper.contains("export RANDOM="))
        assertFalse(wrapper.contains("export WORKSPACE="))
        workspace.deleteRecursively()
    }

    @Test
    fun startupShellEnvDropsBashReservedNamesBeforeWrapperRuns() {
        val workspace = newWorkspace("env_replace_probe")
        val wrapperFile = EnvReplaceShellUtil.getCommandFile(
            buildId = "probe",
            script = "printf 'USER_SCRIPT_START\\n'",
            dir = workspace,
            buildEnvs = emptyList(),
            runtimeVariables = emptyMap(),
            workspace = workspace
        )
        val payload = "a[${'$'}(echo ASSIGNMENT_EXECUTED >&2)0]"
        val env = EnvReplaceShellUtil.startupShellEnv(
            runtimeVariables = mapOf(
                "RANDOM" to payload,
                "GREETING" to "hello"
            ),
            workspace = workspace,
            wrapperFile = wrapperFile
        )
        assertFalse(env.containsKey("RANDOM"))
        assertEquals("hello", env["GREETING"])
        val process = ProcessBuilder("bash", wrapperFile.absolutePath)
            .directory(workspace)
            .also { it.environment().putAll(env) }
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(process.waitFor(20, TimeUnit.SECONDS))
        assertEquals(0, process.exitValue(), output)
        assertFalse(output.contains("ASSIGNMENT_EXECUTED"), output)
        assertTrue(output.contains("USER_SCRIPT_START"), output)
        workspace.deleteRecursively()
    }

    @Test
    fun setEnvRoundTripKeepsSymbols() {
        val value = " it's a&b\nline2%\n"
        val buildId = "env_replace_setenv"
        val workspace = newWorkspace(buildId)
        val file = EnvReplaceShellUtil.getCommandFile(
            buildId = buildId,
            script = "setEnv OUT \"\$GREETING\"\nprintf '%s' \"\$OUT\"\n",
            dir = workspace,
            buildEnvs = emptyList(),
            runtimeVariables = mapOf("GREETING" to value),
            workspace = workspace
        )
        val process = ProcessBuilder("bash", file.absolutePath)
            .directory(workspace)
            .also {
                it.environment().putAll(
                    EnvReplaceShellUtil.startupShellEnv(
                        runtimeVariables = mapOf("GREETING" to value),
                        workspace = workspace,
                        wrapperFile = file
                    )
                )
            }
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(process.waitFor(20, TimeUnit.SECONDS))
        assertEquals(0, process.exitValue(), output)
        assertEquals(value, output)
        assertEquals(value, ScriptEnvUtils.getEnv(buildId, workspace)["OUT"])
        workspace.deleteRecursively()
    }

    @Test
    fun setEnvRejectsKeyContainingNewline() {
        val buildId = "env_replace_bad_key"
        val workspace = newWorkspace(buildId)
        val file = EnvReplaceShellUtil.getCommandFile(
            buildId = buildId,
            script = "setEnv \"\$(printf 'A\\nEVIL')\" payload || true\nprintf '%s' done\n",
            dir = workspace,
            buildEnvs = emptyList(),
            runtimeVariables = emptyMap(),
            workspace = workspace
        )
        val process = ProcessBuilder("bash", file.absolutePath)
            .directory(workspace)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(process.waitFor(20, TimeUnit.SECONDS))
        assertEquals(0, process.exitValue(), output)
        assertTrue(output.contains("done"), output)
        val env = ScriptEnvUtils.getEnv(buildId, workspace)
        assertFalse(env.containsKey("EVIL"))
        assertFalse(env.containsKey("A"))
        workspace.deleteRecursively()
    }
}
