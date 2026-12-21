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

import com.tencent.devops.common.api.enums.OSType
import com.tencent.devops.common.api.exception.TaskExecuteException
import com.tencent.devops.common.api.pojo.ErrorCode
import com.tencent.devops.common.api.pojo.ErrorType
import com.tencent.devops.common.api.util.MessageUtil
import com.tencent.devops.store.pojo.app.BuildEnv
import com.tencent.devops.worker.common.WORKSPACE_ENV
import com.tencent.devops.worker.common.constants.WorkerMessageCode
import com.tencent.devops.worker.common.env.AgentEnv
import com.tencent.devops.worker.common.logger.LoggerService
import com.tencent.devops.worker.common.task.script.ScriptEnvUtils
import java.io.File
import java.nio.file.Files
import org.slf4j.LoggerFactory

/**
 * 环境变量替换开启后的 shell 实现。
 * 不改 [ShellUtil]，避免影响仍使用旧过滤逻辑的存量流水线。
 */
@Suppress("ALL")
object EnvReplaceShellUtil {

    private val logger = LoggerFactory.getLogger(EnvReplaceShellUtil::class.java)

    private const val VALUE_FILE_LOG_LIMIT = 20

    /**
     * 包装脚本跟着用户 shebang 走；没有 shebang 时由 /bin/sh 执行。
     * /bin/sh 在不同系统上可能是 dash、bash 或 ksh。ksh 没有 local。
     * 编码只用 POSIX 写法，避免 bash 的 ${var//} 和 $'...'。
     * 先换百分号，再换回车和换行，结果文件仍是 \001 加上 %25、%0D、%0A。
     */
    private val encodeEnvValue = """
        bk_ci_encode_env_value() {
            bk_ci_enc_rest="${'$'}1"
            bk_ci_enc_encoded=""
            while :; do
                case "${'$'}bk_ci_enc_rest" in
                    *%*)
                        bk_ci_enc_piece=${'$'}{bk_ci_enc_rest%%\%*}
                        bk_ci_enc_encoded="${'$'}{bk_ci_enc_encoded}${'$'}{bk_ci_enc_piece}%25"
                        bk_ci_enc_rest=${'$'}{bk_ci_enc_rest#*%}
                        ;;
                    *)
                        bk_ci_enc_encoded="${'$'}{bk_ci_enc_encoded}${'$'}{bk_ci_enc_rest}"
                        break
                        ;;
                esac
            done
            bk_ci_enc_cr=${'$'}(printf '\r')
            bk_ci_enc_rest="${'$'}bk_ci_enc_encoded"
            bk_ci_enc_encoded=""
            while :; do
                case "${'$'}bk_ci_enc_rest" in
                    *"${'$'}bk_ci_enc_cr"*)
                        bk_ci_enc_piece=${'$'}{bk_ci_enc_rest%%"${'$'}bk_ci_enc_cr"*}
                        bk_ci_enc_encoded="${'$'}{bk_ci_enc_encoded}${'$'}{bk_ci_enc_piece}%0D"
                        bk_ci_enc_rest=${'$'}{bk_ci_enc_rest#*"${'$'}bk_ci_enc_cr"}
                        ;;
                    *)
                        bk_ci_enc_encoded="${'$'}{bk_ci_enc_encoded}${'$'}{bk_ci_enc_rest}"
                        break
                        ;;
                esac
            done
            bk_ci_enc_lf=${'$'}(printf '\nx')
            bk_ci_enc_lf=${'$'}{bk_ci_enc_lf%x}
            bk_ci_enc_rest="${'$'}bk_ci_enc_encoded"
            bk_ci_enc_encoded=""
            while :; do
                case "${'$'}bk_ci_enc_rest" in
                    *"${'$'}bk_ci_enc_lf"*)
                        bk_ci_enc_piece=${'$'}{bk_ci_enc_rest%%"${'$'}bk_ci_enc_lf"*}
                        bk_ci_enc_encoded="${'$'}{bk_ci_enc_encoded}${'$'}{bk_ci_enc_piece}%0A"
                        bk_ci_enc_rest=${'$'}{bk_ci_enc_rest#*"${'$'}bk_ci_enc_lf"}
                        ;;
                    *)
                        bk_ci_enc_encoded="${'$'}{bk_ci_enc_encoded}${'$'}{bk_ci_enc_rest}"
                        break
                        ;;
                esac
            done
            bk_ci_env_encoded="${'$'}bk_ci_enc_encoded"
            unset bk_ci_enc_rest bk_ci_enc_encoded bk_ci_enc_piece bk_ci_enc_cr bk_ci_enc_lf
        }
    """.trimIndent() + "\n"

    private val setEnv = """
        setEnv() {
            bk_ci_setenv_key="${'$'}1"
            bk_ci_setenv_val="${'$'}2"
            if [ -z "${'$'}bk_ci_setenv_key" ]; then
                unset bk_ci_setenv_key bk_ci_setenv_val
                return 0
            fi
            # 整串检查。名字里的换行不是合法字符，不能只看其中一行。
            case "${'$'}bk_ci_setenv_key" in
                [ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz_]*)
                    ;;
                *)
                    printf '%s\n' "[${'$'}bk_ci_setenv_key] is invalid" >&2
                    unset bk_ci_setenv_key bk_ci_setenv_val
                    return 1
                    ;;
            esac
            case "${'$'}bk_ci_setenv_key" in
                *[!ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_]*)
                    printf '%s\n' "[${'$'}bk_ci_setenv_key] is invalid" >&2
                    unset bk_ci_setenv_key bk_ci_setenv_val
                    return 1
                    ;;
            esac
            bk_ci_encode_env_value "${'$'}bk_ci_setenv_val"
            printf '%s=\001%s\n' "${'$'}bk_ci_setenv_key" "${'$'}bk_ci_env_encoded" >> ##resultFile##
            export "${'$'}bk_ci_setenv_key=${'$'}bk_ci_setenv_val"
            unset bk_ci_setenv_key bk_ci_setenv_val bk_ci_env_encoded
        }
    """.trimIndent() + "\n"

    private val setGateValue = """
        setGateValue() {
            bk_ci_setenv_key="${'$'}1"
            bk_ci_setenv_val="${'$'}2"
            if [ -z "${'$'}bk_ci_setenv_key" ]; then
                unset bk_ci_setenv_key bk_ci_setenv_val
                return 0
            fi
            case "${'$'}bk_ci_setenv_key" in
                [ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz_]*)
                    ;;
                *)
                    printf '%s\n' "[${'$'}bk_ci_setenv_key] is invalid" >&2
                    unset bk_ci_setenv_key bk_ci_setenv_val
                    return 1
                    ;;
            esac
            case "${'$'}bk_ci_setenv_key" in
                *[!ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_]*)
                    printf '%s\n' "[${'$'}bk_ci_setenv_key] is invalid" >&2
                    unset bk_ci_setenv_key bk_ci_setenv_val
                    return 1
                    ;;
            esac
            bk_ci_encode_env_value "${'$'}bk_ci_setenv_val"
            printf '%s=\001%s\n' "${'$'}bk_ci_setenv_key" "${'$'}bk_ci_env_encoded" >> ##gateValueFile##
            unset bk_ci_setenv_key bk_ci_setenv_val bk_ci_env_encoded
        }
    """.trimIndent() + "\n"

    /**
     * 多行输出函数。外层只用 POSIX 写法，这样 sh、dash、bash、zsh、ksh 都能调用。
     * 内容以 `\001` 结尾、经管道传入内层 `bash -c` 编码，
     * 内层校验尾字节后再剥离，尾字节缺失视为读取不完整。
     * 脚本体中的 `$` 以 `\$` 传入，由外层 shell 还原为字面 `$` 后交给内层 bash；
     * 管道左侧的 `"$1"` 不加转义，由外层展开为取值内容。
     * zsh 直接跑 bash 的 ${var//} 会把替换结果写错，所以这里不按 shebang 切换。
     */
    private val formatMultipleLinesPosix = """
        format_multiple_lines() {
            command -v bash >/dev/null 2>&1 || { echo "format_multiple_lines: bash not found" >&2; return 1; }
            if ! (LC_ALL=C; [ "${'$'}{#1}" -le ${ScriptEnvUtils.MULTILINE_FILE_MAX_LENGTH} ]); then
                echo "format_multiple_lines: content too large" >&2
                return 1
            fi
            printf '%s\001' "${'$'}1" | bash -c "LC_ALL=C; IFS= read -r -d '' content || true; case \"\${'$'}content\" in *\${'$'}'\001') content=\"\${'$'}{content%?}\" ;; *) echo 'format_multiple_lines: content read failed' >&2; exit 1 ;; esac; content=\"\${'$'}{content//%/%25}\"; content=\"\${'$'}{content//\${'$'}'\r'/%0D}\"; content=\"\${'$'}{content//\${'$'}'\n'/%0A}\"; printf '%s\n' \"\${'$'}content\"" >> ##multiLineFile##
        }
    """.trimIndent() + "\n"

    lateinit var buildEnvs: List<BuildEnv>

    fun execute(
        buildId: String,
        script: String,
        dir: File,
        buildEnvs: List<BuildEnv>,
        runtimeVariables: Map<String, String>,
        continueNoneZero: Boolean = false,
        prefix: String = "",
        errorMessage: String? = null,
        workspace: File = dir,
        print2Logger: Boolean = true,
        jobId: String? = null,
        stepId: String? = null,
        taskId: String? = null
    ): String {
        val wrapper = getCommandFile(
            buildId = buildId,
            script = script,
            dir = dir,
            workspace = workspace,
            buildEnvs = buildEnvs,
            runtimeVariables = runtimeVariables,
            continueNoneZero = continueNoneZero
        )
        return executeUnixCommand(
            command = wrapper.canonicalPath,
            sourceDir = dir,
            prefix = prefix,
            errorMessage = errorMessage,
            print2Logger = print2Logger,
            executeErrorMessage = "",
            jobId = jobId,
            buildId = buildId,
            stepId = stepId,
            taskId = taskId,
            environment = startupShellEnv(
                runtimeVariables = runtimeVariables,
                workspace = workspace,
                wrapperFile = wrapper,
                baseEnv = System.getenv()
            )
        )
    }

    /**
     * 子 shell 的完整环境。业务变量不写 export。
     * 总量超过 Linux 2MiB 或 macOS 1MiB 时，最大的变量改写到值文件，目录放在 [EnvReplaceRules.VALUE_DIR_ENV]。
     * 返回值要整份交给子进程，不能再叠到一份未裁剪的环境上，否则溢出的旧值还在。
     */
    internal fun startupShellEnv(
        runtimeVariables: Map<String, String>,
        workspace: File,
        wrapperFile: File,
        baseEnv: Map<String, String> = emptyMap(),
        blockLimit: Int = EnvReplaceRules.posixExecEnvLimit(AgentEnv.getOS()),
        margin: Int = EnvReplaceRules.POSIX_EXEC_ENV_MARGIN
    ): Map<String, String> {
        val valueDir = valueDir(wrapperFile)
        val plan = EnvReplaceRules.planPosixStartupEnv(
            runtimeVariables = runtimeVariables,
            baseEnv = baseEnv,
            reservedEnv = linkedMapOf(
                WORKSPACE_ENV to workspace.absolutePath,
                "DEVOPS_BUILD_SCRIPT_FILE" to wrapperFile.absolutePath
            ),
            valueDirPath = valueDir.absolutePath,
            blockLimit = blockLimit,
            margin = margin,
            ignoreCase = AgentEnv.getOS() == OSType.WINDOWS
        )
        if (plan.files.isNotEmpty()) {
            valueDir.mkdirs()
            valueDir.deleteOnExit()
            plan.files.forEach { (name, value) ->
                val out = File(valueDir, name)
                out.writeText(value, Charsets.UTF_8)
                out.deleteOnExit()
            }
            logger.info(
                "Stored ${plan.files.size} runtime variables as files under ${valueDir.absolutePath} " +
                    "because the process environment would exceed the exec limit"
            )
            warnValueFiles(valueDir.absolutePath, plan.files.keys)
        }
        return plan.environment
    }

    internal fun valueDir(scriptFile: File): File = File(scriptFile.parentFile, "${scriptFile.name}.values")

    /**
     * 溢出的变量不在进程环境里。构建日志告诉用户按文件名去 BK_CI_ENV_VALUE_DIR 读取，且不要再 export。
     */
    private fun warnValueFiles(dir: String, names: Collection<String>) {
        val shown = if (names.size <= VALUE_FILE_LOG_LIMIT) {
            names.joinToString(", ")
        } else {
            names.take(VALUE_FILE_LOG_LIMIT).joinToString(", ") + " ..."
        }
        try {
            val message = MessageUtil.getMessageByLocale(
                messageCode = WorkerMessageCode.BK_ENV_VALUE_FILE_HINT,
                language = AgentEnv.getLocaleLanguage(),
                params = arrayOf(names.size.toString(), dir, shown)
            )
            if (message.isNotBlank()) {
                LoggerService.addWarnLine(message)
            }
        } catch (ignored: Throwable) {
            logger.warn("Fail to print env value file hint", ignored)
        }
    }

    /* internal：仅为同模块的 ShellUtilTest 可见 */
    internal fun getCommandFile(
        buildId: String,
        script: String,
        dir: File,
        buildEnvs: List<BuildEnv>,
        runtimeVariables: Map<String, String>,
        continueNoneZero: Boolean = false,
        workspace: File = dir
    ): File {
        val file = Files.createTempFile("devops_script", ".sh").toFile()
        val userScriptFile = Files.createTempFile("devops_script_user_", ".sh").toFile()
        file.deleteOnExit()
        userScriptFile.deleteOnExit()

        val command = StringBuilder()
        val bashStr = script.split("\n")[0]
        if (bashStr.startsWith("#!/")) {
            command.append(bashStr).append("\n")
        }

        // 工作区、脚本路径和运行时变量由 execute() 经进程环境传入，避免 export 触发 Bash 特殊变量语义。
        if (buildEnvs.isNotEmpty()) {
            var path = ""
            buildEnvs.forEach { buildEnv ->
                val home = File(getEnvironmentPathPrefix(), "${buildEnv.name}/${buildEnv.version}/")
                if (!home.exists()) {
                    LoggerService.addErrorLine(
                        MessageUtil.getMessageByLocale(
                            WorkerMessageCode.ENV_VARIABLE_PATH_NOT_EXIST,
                            AgentEnv.getLocaleLanguage(),
                            arrayOf(home.absolutePath)
                        )
                    )
                }
                val envFile = File(home, buildEnv.binPath)
                if (!envFile.exists()) {
                    LoggerService.addErrorLine(
                        MessageUtil.getMessageByLocale(
                            WorkerMessageCode.ENV_VARIABLE_PATH_NOT_EXIST,
                            AgentEnv.getLocaleLanguage(),
                            arrayOf(envFile.absolutePath)
                        )
                    )
                    return@forEach
                }
                // command.append("export $name=$path")
                path = if (path.isEmpty()) {
                    envFile.absolutePath
                } else {
                    "$path:${envFile.absolutePath}"
                }
                if (buildEnv.env.isNotEmpty()) {
                    buildEnv.env.forEach { (name, path) ->
                        if (!EnvReplaceRules.acceptShellName(name)) {
                            return@forEach
                        }
                        val p = File(home, path)
                        command.append("export $name=${EnvReplaceRules.bashSingleQuote(p.absolutePath)}\n")
                    }
                }
            }
            if (path.isNotEmpty()) {
                command.append("export PATH=${EnvReplaceRules.bashSingleQuote(path)}:\"\$PATH\"\n")
            }
        }

        if (!continueNoneZero) {
            command.append("set -e\n")
        } else {
            LoggerService.addNormalLine(
                MessageUtil.getMessageByLocale(
                    WorkerMessageCode.BK_COMMAND_LINE_RETURN_VALUE_NON_ZERO,
                    AgentEnv.getLocaleLanguage()
                )
            )
            command.append("set +e\n")
        }

        command.append(encodeEnvValue)
        command.append(
            setEnv.replace(
                oldValue = "##resultFile##",
                newValue = "\"${File(dir, ScriptEnvUtils.getEnvFile(buildId)).absolutePath}\""
            )
        )
        command.append(
            setGateValue.replace(
                oldValue = "##gateValueFile##",
                newValue = "\"${File(dir, ScriptEnvUtils.getQualityGatewayEnvFile()).absolutePath}\""
            )
        )
        command.append(
            formatMultipleLinesPosix.replace(
                oldValue = "##multiLineFile##",
                newValue = "\"${File(dir, ScriptEnvUtils.getMultipleLineFile(buildId)).absolutePath}\""
            )
        )
        command.append(". ${userScriptFile.absolutePath}")
        userScriptFile.writeText(script)
        file.writeText(command.toString())
        if (AgentEnv.getOS() != OSType.WINDOWS) {
            executeUnixCommand(command = "chmod +x ${file.absolutePath}", sourceDir = dir)
            executeUnixCommand(command = "chmod +x ${userScriptFile.absolutePath}", sourceDir = dir)
        }

        return file
    }

    private fun executeUnixCommand(
        command: String,
        sourceDir: File,
        prefix: String = "",
        errorMessage: String? = null,
        print2Logger: Boolean = true,
        executeErrorMessage: String? = null,
        buildId: String? = null,
        jobId: String? = null,
        stepId: String? = null,
        taskId: String? = null,
        extraEnv: Map<String, String>? = null,
        environment: Map<String, String>? = null
    ): String {
        try {
            return CommandLineUtils.execute(
                command = command,
                workspace = sourceDir,
                print2Logger = print2Logger,
                prefix = prefix,
                executeErrorMessage = executeErrorMessage,
                buildId = buildId,
                jobId = jobId,
                stepId = stepId,
                taskId = taskId,
                extraEnv = extraEnv,
                environment = environment
            )
        } catch (ignored: Throwable) {
            val errorInfo = errorMessage ?: "Fail to run the command $command"
            LoggerService.addNormalLine("$errorInfo because exit code not equal 0")
            throw throw TaskExecuteException(
                errorType = ErrorType.USER,
                errorCode = ErrorCode.USER_SCRIPT_COMMAND_INVAILD,
                errorMsg = ignored.message ?: ""
            )
        }
    }

}
