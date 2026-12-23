package com.tencent.devops.worker.common.utils

import com.tencent.devops.common.api.util.MessageUtil
import com.tencent.devops.worker.common.constants.WorkerMessageCode
import com.tencent.devops.worker.common.task.script.ScriptEnvUtils
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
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
    fun startupShellEnvWritesOverflowValuesAsFiles() {
        val workspace = newWorkspace("env_replace_spill")
        val wrapper = File(workspace, "w.sh")
        mockkObject(MessageUtil)
        every {
            MessageUtil.getMessageByLocale(
                messageCode = WorkerMessageCode.BK_ENV_VALUE_FILE_HINT,
                language = any(),
                params = any()
            )
        } returns ""
        try {
            wrapper.writeText("#!/bin/bash\nprintf ok\\n")
            val valueDir = EnvReplaceShellUtil.valueDir(wrapper)
            val fitted = EnvReplaceRules.planPosixStartupEnv(
                runtimeVariables = mapOf("KEEP" to "k"),
                reservedEnv = mapOf(
                    "WORKSPACE" to workspace.absolutePath,
                    "DEVOPS_BUILD_SCRIPT_FILE" to wrapper.absolutePath
                ),
                valueDirPath = valueDir.absolutePath,
                blockLimit = EnvReplaceRules.LINUX_EXEC_ENV_LIMIT,
                margin = 0
            )
            val budget = EnvReplaceRules.posixEnvBlockBytes(fitted.environment) +
                EnvReplaceRules.posixEnvEntryBytes(EnvReplaceRules.VALUE_DIR_ENV, valueDir.absolutePath)
            val spilledValue = "v".repeat(400)
            val env = EnvReplaceShellUtil.startupShellEnv(
                runtimeVariables = mapOf("KEEP" to "k", "SPILL" to spilledValue),
                workspace = workspace,
                wrapperFile = wrapper,
                baseEnv = emptyMap(),
                blockLimit = budget.toInt(),
                margin = 0
            )
            assertEquals("k", env["KEEP"])
            assertFalse(env.containsKey("SPILL"))
            assertEquals(valueDir.absolutePath, env[EnvReplaceRules.VALUE_DIR_ENV])
            assertEquals(spilledValue, File(valueDir, "SPILL").readText(Charsets.UTF_8))
            assertFalse(wrapper.readText().contains(spilledValue))
        } finally {
            unmockkObject(MessageUtil)
            workspace.deleteRecursively()
        }
    }

    @Test
    fun setEnvWorksWhenWrapperRunsUnderSh() {
        val value = " it's a&b\nline2%\n"
        listOf(
            "setEnv OUT \"\$GREETING\"\nprintf '%s' \"\$OUT\"\n",
            "#!/bin/sh\nsetEnv OUT \"\$GREETING\"\nprintf '%s' \"\$OUT\"\n"
        ).forEachIndexed { index, script ->
            val buildId = "env_replace_setenv_sh_$index"
            val workspace = newWorkspace(buildId)
            val file = EnvReplaceShellUtil.getCommandFile(
                buildId = buildId,
                script = script,
                dir = workspace,
                buildEnvs = emptyList(),
                runtimeVariables = mapOf("GREETING" to value),
                workspace = workspace
            )
            val process = ProcessBuilder(file.absolutePath)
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
    }

    @Test
    fun setEnvWorksOnAvailableShellsWithAndWithoutShebang() {
        val value = " it's a&b\nline2%\rX\n"
        val shells = listOf("sh", "dash", "bash", "zsh", "ksh", "ksh93", "mksh", "posh", "yash")
            .mapNotNull { name ->
                listOf("/bin/$name", "/usr/bin/$name").firstOrNull { File(it).canExecute() }
            }
            .distinct()
        assertTrue(shells.any { it.endsWith("/sh") || it.endsWith("/bash") }, shells.toString())
        shells.forEach { shell ->
            listOf("", "#!$shell\n").forEachIndexed { index, shebang ->
                val buildId = "env_replace_shell_${File(shell).name}_$index"
                val workspace = newWorkspace(buildId)
                val file = EnvReplaceShellUtil.getCommandFile(
                    buildId = buildId,
                    script = shebang +
                        "setEnv OUT \"\$GREETING\"\n" +
                        "PATH=/nonexistent format_multiple_lines \"\$GREETING\" || exit 1\n" +
                        "if setGateValue CHECK value; then exit 2; fi\n" +
                        "printf '%s' \"\$OUT\"\n",
                    dir = workspace,
                    buildEnvs = emptyList(),
                    runtimeVariables = mapOf("GREETING" to value),
                    workspace = workspace
                )
                // A directory cannot be opened for append; exercise the function in conditional context.
                assertTrue(File(workspace, ScriptEnvUtils.getQualityGatewayEnvFile()).mkdir())
                val process = ProcessBuilder(file.absolutePath)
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
                assertTrue(process.waitFor(20, TimeUnit.SECONDS), shell)
                assertEquals(0, process.exitValue(), "$shell $shebang $output")
                assertTrue(output.endsWith(value), "$shell $shebang $output")
                assertEquals(value, ScriptEnvUtils.getEnv(buildId, workspace)["OUT"], "$shell $shebang")
                val multi = File(workspace, ScriptEnvUtils.getMultipleLineFile(buildId)).readText()
                assertEquals(" it's a&b%0Aline2%25%0DX%0A\n", multi, "$shell $shebang")
                workspace.deleteRecursively()
            }
        }
    }

    @Test
    fun setEnvPreservesExportFailureStatus() {
        val shells = listOf("sh", "dash", "bash", "zsh", "ksh", "ksh93", "mksh", "posh", "yash")
            .mapNotNull { name ->
                listOf("/bin/$name", "/usr/bin/$name").firstOrNull { File(it).canExecute() }
            }
            .distinct()
        assertTrue(shells.any { it.endsWith("/sh") || it.endsWith("/bash") }, shells.toString())
        (listOf("") + shells.map { "#!$it\n" }).forEachIndexed { index, shebang ->
            val buildId = "env_replace_readonly_$index"
            val workspace = newWorkspace(buildId)
            var process: Process? = null
            try {
                val file = EnvReplaceShellUtil.getCommandFile(
                    buildId = buildId,
                    script = shebang +
                        "setEnv PROBE hello || exit 39\n" +
                        "if [ \"${'$'}PROBE\" != hello ]; then exit 40; fi\n" +
                        "readonly OUT=before\n" +
                        "if setEnv OUT after; then exit 41; fi\n" +
                        "if [ \"${'$'}OUT\" != before ]; then exit 42; fi\n" +
                        "printf 'continued OUT=%s' \"${'$'}OUT\"\n",
                    dir = workspace,
                    buildEnvs = emptyList(),
                    runtimeVariables = emptyMap(),
                    workspace = workspace
                )
                process = ProcessBuilder(file.absolutePath)
                    .directory(workspace)
                    .redirectErrorStream(true)
                    .start()
                assertTrue(process.waitFor(20, TimeUnit.SECONDS), shebang)
                val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
                assertEquals(0, process.exitValue(), "$shebang $output")
                assertTrue(output.contains("continued OUT=before"), "$shebang $output")
                val result = ScriptEnvUtils.getEnv(buildId, workspace)
                assertEquals("hello", result["PROBE"], shebang)
                assertFalse(result.containsKey("OUT"), "$shebang $result")
            } finally {
                process?.destroyForcibly()
                workspace.deleteRecursively()
            }
        }
    }

    @Test
    fun setEnvDoesNotExportWhenResultFileWriteFails() {
        val buildId = "env_replace_write_fail"
        val workspace = newWorkspace(buildId)
        var process: Process? = null
        try {
            val file = EnvReplaceShellUtil.getCommandFile(
                buildId = buildId,
                script = "KEEP=before\n" +
                    "if setEnv KEEP after; then exit 51; fi\n" +
                    "if [ \"${'$'}KEEP\" != before ]; then exit 52; fi\n" +
                    "printf 'continued KEEP=%s' \"${'$'}KEEP\"\n",
                dir = workspace,
                buildEnvs = emptyList(),
                runtimeVariables = emptyMap(),
                workspace = workspace
            )
            assertTrue(File(workspace, ScriptEnvUtils.getEnvFile(buildId)).mkdir())
            process = ProcessBuilder(file.absolutePath)
                .directory(workspace)
                .redirectErrorStream(true)
                .start()
            assertTrue(process.waitFor(20, TimeUnit.SECONDS))
            val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
            assertEquals(0, process.exitValue(), output)
            assertTrue(output.contains("continued KEEP=before"), output)
        } finally {
            process?.destroyForcibly()
            workspace.deleteRecursively()
        }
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
        val process = ProcessBuilder(file.absolutePath)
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
