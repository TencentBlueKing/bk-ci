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

import com.tencent.devops.common.api.exception.TaskExecuteException
import com.tencent.devops.common.api.pojo.ErrorCode
import com.tencent.devops.common.api.pojo.ErrorType
import com.tencent.devops.common.api.util.MessageUtil
import com.tencent.devops.common.pipeline.enums.CharsetType
import com.tencent.devops.worker.common.WORKSPACE_ENV
import com.tencent.devops.worker.common.constants.WorkerMessageCode
import com.tencent.devops.worker.common.env.AgentEnv
import com.tencent.devops.worker.common.task.script.ScriptEnvUtils
import org.slf4j.LoggerFactory
import java.io.File
import java.io.FileInputStream
import java.nio.channels.FileLock
import java.nio.charset.Charset

/**
 * 环境变量替换开启后的 bat 实现。
 * 不改 [BatScriptUtil]，避免影响仍使用旧过滤逻辑的存量流水线。
 * 运行时变量通过进程环境传入，避免在 bat 文本里转义而改写引号、& 和换行。
 * setEnv 只用 cmd，不调用 PowerShell。值用 `cmd /u /c set 变量名` 转储成 UTF-16，不 echo，也不 `set "%~1=%~2"`。
 * 两参数字面量先落入 `BK_ARG2`，命令行只出现变量名。
 * `call :setEnv KEY @VAR` 先把参数抄进环境变量再取首字符；`%~2:~0,1%` 对函数参数无效。
 * 含 `"` 的字面量仍会打断 `set "BK_ARG2=%~2"`，这种值用 `@VAR` 或 `call :setEnvFromFile`。
 * 含 CR/LF、`%`、`"` 的值只写入结果文件。单行且不含这些字符才回写当前 cmd。
 * `format_multiple_lines` 仍调用 PowerShell，与 setEnv 不是一条路径。
 */
@Suppress("ALL")
object EnvReplaceBatScriptUtil {

    private val retryTimes = object : ThreadLocal<Int>() {
        override fun initialValue(): Int {
            return 0
        }
    }

    fun retryTimes(): Int = retryTimes.get()
    fun retryClean() = retryTimes.remove()

    private val setEnvSub = buildSetEnvSub(resultPlaceholder = "##resultFile##")

    private val setGateValueSub = buildSetEnvSub(resultPlaceholder = "##gateValueFile##")

    private val setEnvFromFileSub = ":setEnvFromFile\r\n" +
        "    setlocal DisableDelayedExpansion\r\n" +
        "    set \"BK_ENV_FILE=##resultFile##\"\r\n" +
        "    set \"BK_SRC_FILE=%~2\"\r\n" +
        "    call :bkEnvCommit \"%BK_ENV_FILE%\" \"%~1\" __file__\r\n" +
        "    goto :bkEnvPostCommit\r\n"

    private val setGateValueFromFileSub = ":setGateValueFromFile\r\n" +
        "    setlocal DisableDelayedExpansion\r\n" +
        "    set \"BK_ENV_FILE=##gateValueFile##\"\r\n" +
        "    set \"BK_SRC_FILE=%~2\"\r\n" +
        "    call :bkEnvCommit \"%BK_ENV_FILE%\" \"%~1\" __file__\r\n" +
        "    goto :bkEnvPostCommit\r\n"

    private fun buildSetEnvSub(resultPlaceholder: String): String {
        val isEnv = resultPlaceholder == "##resultFile##"
        val multiArgLabel = if (isEnv) "bkEnvMultiArg" else "bkGateMultiArg"
        val checkEmptyLabel = if (isEnv) "bkEnvCheckEmpty" else "bkGateCheckEmpty"
        return ":setEnv\r\n".let { head ->
            if (!isEnv) {
                head.replace(":setEnv", ":setGateValue")
            } else head
        } +
        "    setlocal DisableDelayedExpansion\r\n" +
        "    set \"BK_ENV_FILE=$resultPlaceholder\"\r\n" +
        "    set \"BK_ARG2=%~2\"\r\n" +
        "    set \"BK_FROMNAME=%BK_ARG2:~1%\"\r\n" +
        "    if not \"%~3\"==\"\" goto :$multiArgLabel\r\n" +
        "    if not defined BK_ARG2 goto :$checkEmptyLabel\r\n" +
        "    if \"%BK_ARG2:~0,1%\"==\"@\" (\r\n" +
        "        call :bkEnvCommit \"%BK_ENV_FILE%\" \"%~1\" fromenv \"%BK_FROMNAME%\"\r\n" +
        "        goto :bkEnvPostCommit\r\n" +
        "    )\r\n" +
        "    call :bkEnvCommit \"%BK_ENV_FILE%\" \"%~1\" literal BK_ARG2\r\n" +
        "    goto :bkEnvPostCommit\r\n" +
        ":$checkEmptyLabel\r\n" +
        "    if [%2]==[] goto :bkEnvPostFail\r\n" +
        "    call :bkEnvCommit \"%BK_ENV_FILE%\" \"%~1\" literal BK_ARG2\r\n" +
        "    goto :bkEnvPostCommit\r\n" +
        ":$multiArgLabel\r\n" +
        "    set \"BK_CAPTURE_KEY=%~1\"\r\n" +
        "    shift /1\r\n" +
        "    call :bkEnvCommitLiteral \"%BK_ENV_FILE%\" \"%BK_CAPTURE_KEY%\" \"%*\"\r\n" +
        "    goto :bkEnvPostCommit\r\n"
    }

    /**
     * 纯 cmd 写结果文件。fromenv 用 `cmd /u /c set 名字` 转储，命令行不出现值。
     * __file__ 直接复制文件字节。结束标记用变量名后加一个 SOH，保证排在同名前缀的下一个，
     * 这样 `set PATH` 不会把 PATHEXT 算进值里。
     */
    private val commitScriptEnv = ":bkEnvCommit\r\n" +
        "    setlocal DisableDelayedExpansion\r\n" +
        "    set \"BK_RESULT_FILE=%~1\"\r\n" +
        "    set \"BK_ENV_KEY=%~2\"\r\n" +
        "    set \"BK_VALUE_MODE=%~3\"\r\n" +
        "    set \"BK_VALUE_REF=%~4\"\r\n" +
        "    set \"BK_DUMP=\"\r\n" +
        "    set \"BK_ANSI=\"\r\n" +
        "    set \"BK_HITS=\"\r\n" +
        "    set \"BK_NAME_BAD=1\"\r\n" +
        "    for /f \"delims=0123456789\" %%A in (\"%BK_ENV_KEY:~0,1%\") do set \"BK_NAME_BAD=\"\r\n" +
        "    if defined BK_NAME_BAD goto bkEnvBadName\r\n" +
        "    set \"BK_NAME_BAD=\"\r\n" +
        "    for /f \"delims=ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_\" %%A in (\"%BK_ENV_KEY%\") do set \"BK_NAME_BAD=1\"\r\n" +
        "    if defined BK_NAME_BAD goto bkEnvBadName\r\n" +
        "    if /i \"%BK_VALUE_MODE%\"==\"__file__\" goto bkEnvFile\r\n" +
        "    if /i not \"%BK_VALUE_MODE%\"==\"fromenv\" set \"BK_VALUE_REF=BK_ARG2\"\r\n" +
        "    set \"BK_NAME_BAD=1\"\r\n" +
        "    for /f \"delims=0123456789\" %%A in (\"%BK_VALUE_REF:~0,1%\") do set \"BK_NAME_BAD=\"\r\n" +
        "    if defined BK_NAME_BAD goto bkEnvBadName\r\n" +
        "    set \"BK_NAME_BAD=\"\r\n" +
        "    for /f \"delims=ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_\" %%A in (\"%BK_VALUE_REF%\") do set \"BK_NAME_BAD=1\"\r\n" +
        "    if defined BK_NAME_BAD goto bkEnvBadName\r\n" +
        "    call :bkEnvPrepareDump\r\n" +
        "    if errorlevel 1 goto bkEnvCommitFail\r\n" +
        "    set \"BK_SENTINEL=BKENVEND_%RANDOM%%RANDOM%%RANDOM%\"\r\n" +
        "    if defined %BK_VALUE_REF% goto bkEnvDumpValue\r\n" +
        "    if /i \"%BK_VALUE_MODE%\"==\"literal\" goto bkEnvEmptyValue\r\n" +
        "    goto bkEnvCommitFail\r\n" +
        ":bkEnvDumpValue\r\n" +
        "    set \"%BK_VALUE_REF%${'\u0001'}=%BK_SENTINEL%\"\r\n" +
        "    cmd /d /u /v:off /c \"set %BK_VALUE_REF%\">\"%BK_DUMP%\"\r\n" +
        "    cmd /d /v:off /c \"set %BK_VALUE_REF%\">\"%BK_ANSI%\"\r\n" +
        "    >nul findstr /i /b /c:\"%BK_VALUE_REF%=\" \"%BK_ANSI%\"\r\n" +
        "    if errorlevel 1 goto bkEnvCommitFail\r\n" +
        "    set \"BK_DO_SET=0\"\r\n" +
        "    set \"BK_SET_MODE=env\"\r\n" +
        "    >nul findstr /c:\"%%\" \"%BK_ANSI%\"\r\n" +
        "    if not errorlevel 1 goto bkEnvWriteRec\r\n" +
        "    >nul findstr /c:\"\\\"\" \"%BK_ANSI%\"\r\n" +
        "    if not errorlevel 1 goto bkEnvWriteRec\r\n" +
        "    for %%F in (\"%BK_ANSI%\") do set \"BK_ANSI_SIZE=%%~zF\"\r\n" +
        "    if %BK_ANSI_SIZE% GTR 7000 goto bkEnvWriteRec\r\n" +
        "    findstr /n /c:\"%BK_SENTINEL%\" \"%BK_ANSI%\" > \"%BK_HITS%\"\r\n" +
        "    >nul findstr /b /c:\"2:\" \"%BK_HITS%\"\r\n" +
        "    if errorlevel 1 goto bkEnvWriteRec\r\n" +
        "    set \"BK_DO_SET=1\"\r\n" +
        "    goto bkEnvWriteRec\r\n" +
        ":bkEnvEmptyValue\r\n" +
        "    set \"%BK_VALUE_REF%${'\u0001'}=%BK_SENTINEL%\"\r\n" +
        "    cmd /d /u /v:off /c \"echo %BK_VALUE_REF%=& echo %BK_VALUE_REF%${'\u0001'}=%BK_SENTINEL%\">\"%BK_DUMP%\"\r\n" +
        "    cmd /d /v:off /c \"echo %BK_VALUE_REF%=& echo %BK_VALUE_REF%${'\u0001'}=%BK_SENTINEL%\">\"%BK_ANSI%\"\r\n" +
        "    set \"BK_DO_SET=1\"\r\n" +
        "    set \"BK_SET_MODE=env\"\r\n" +
        "    goto bkEnvWriteRec\r\n" +
        ":bkEnvFile\r\n" +
        "    if not exist \"%BK_SRC_FILE%\" goto bkEnvCommitFail\r\n" +
        "    call :bkEnvPrepareDump\r\n" +
        "    if errorlevel 1 goto bkEnvCommitFail\r\n" +
        "    copy /y /b \"%BK_SRC_FILE%\" \"%BK_DUMP%\" >nul\r\n" +
        "    if errorlevel 1 goto bkEnvCommitFail\r\n" +
        "    set \"BK_DO_SET=0\"\r\n" +
        "    set \"BK_SET_MODE=file\"\r\n" +
        "    set \"BK_SENTINEL=-\"\r\n" +
        "    for %%F in (\"%BK_SRC_FILE%\") do set \"BK_FILE_SIZE=%%~zF\"\r\n" +
        "    if %BK_FILE_SIZE% GTR 7000 goto bkEnvWriteRec\r\n" +
        "    findstr /n /r \".*\" \"%BK_SRC_FILE%\" > \"%BK_HITS%\"\r\n" +
        "    >nul findstr /b /c:\"2:\" \"%BK_HITS%\"\r\n" +
        "    if not errorlevel 1 goto bkEnvWriteRec\r\n" +
        "    set \"BK_DO_SET=1\"\r\n" +
        "    goto bkEnvWriteRec\r\n" +
        ":bkEnvWriteRec\r\n" +
        "    if exist \"%BK_ANSI%\" del /q \"%BK_ANSI%\"\r\n" +
        "    if exist \"%BK_HITS%\" del /q \"%BK_HITS%\"\r\n" +
        "    >>\"%BK_RESULT_FILE%\" echo ${ScriptEnvUtils.ENV_DUMP_MARK} " +
        "%BK_ENV_KEY% %BK_ID% %BK_SET_MODE% %BK_SENTINEL%\r\n" +
        "    if errorlevel 1 goto bkEnvCommitFail\r\n" +
        "    endlocal & set \"BK_DO_SET=%BK_DO_SET%\" & set \"BK_SET_MODE=%BK_SET_MODE%\" " +
        "& set \"BK_SET_KEY=%BK_ENV_KEY%\" & set \"BK_SET_SRC=%BK_VALUE_REF%\"\r\n" +
        "    exit /b 0\r\n" +
        ":bkEnvPrepareDump\r\n" +
        "    set \"BK_DUMP_ROOT=%${ScriptEnvUtils.ENV_DUMP_DIR_ENV}%\"\r\n" +
        "    if \"%BK_DUMP_ROOT%\"==\"\" exit /b 1\r\n" +
        "    if not exist \"%BK_DUMP_ROOT%\" mkdir \"%BK_DUMP_ROOT%\"\r\n" +
        "    if not exist \"%BK_DUMP_ROOT%\" exit /b 1\r\n" +
        "    set \"BK_ID=%RANDOM%%RANDOM%%RANDOM%\"\r\n" +
        "    set \"BK_DUMP=%BK_DUMP_ROOT%\\%BK_ID%.dmp\"\r\n" +
        "    set \"BK_ANSI=%BK_DUMP_ROOT%\\%BK_ID%.ansi\"\r\n" +
        "    set \"BK_HITS=%BK_DUMP_ROOT%\\%BK_ID%.hit\"\r\n" +
        "    exit /b 0\r\n" +
        ":bkEnvBadName\r\n" +
        "    echo invalid variable name 1>&2\r\n" +
        "    endlocal & exit /b 1\r\n" +
        ":bkEnvCommitLiteral\r\n" +
        "    set \"BK_ARG2=%~3\"\r\n" +
        "    call :bkEnvCommit \"%~1\" \"%~2\" literal BK_ARG2\r\n" +
        "    exit /b\r\n" +
        ":bkEnvCommitFail\r\n" +
        "    if exist \"%BK_ANSI%\" del /q \"%BK_ANSI%\"\r\n" +
        "    if exist \"%BK_HITS%\" del /q \"%BK_HITS%\"\r\n" +
        "    if exist \"%BK_DUMP%\" del /q \"%BK_DUMP%\"\r\n" +
        "    endlocal & exit /b 1\r\n" +
        ":bkEnvPostCommit\r\n" +
        "    if errorlevel 1 goto bkEnvPostFail\r\n" +
        "    if not \"%BK_DO_SET%\"==\"1\" goto bkEnvPostSkip\r\n" +
        "    if /i \"%BK_SET_MODE%\"==\"file\" goto bkEnvPostFile\r\n" +
        "    call set \"BK_CI_SETENV_TUNNEL=%%%BK_SET_SRC%%%\"\r\n" +
        "    endlocal & set \"%BK_SET_KEY%=%BK_CI_SETENV_TUNNEL%\"\r\n" +
        "    exit /b 0\r\n" +
        ":bkEnvPostFile\r\n" +
        "    endlocal & set /p \"%BK_SET_KEY%=\"<\"%BK_SRC_FILE%\"\r\n" +
        "    exit /b 0\r\n" +
        ":bkEnvPostSkip\r\n" +
        "    endlocal & exit /b 0\r\n" +
        ":bkEnvPostFail\r\n" +
        "    endlocal & exit /b 1\r\n"

    private const val RETRY_COUNT = 1
    private const val FLAG_INIT = "init"
    private const val FLAG_SCRIPT = "script"
    internal const val FLAG_FILE_ENV = "BK_CI_FLAG_FILE"

    private const val setFlag = ":ciTaskSetFlag\r\n" +
        "    setlocal DisableDelayedExpansion\r\n" +
        "    set \"file_save_dir=%$FLAG_FILE_ENV%\"\r\n" +
        "    echo %~1 >>\"%file_save_dir%\"\r\n" +
        "    endlocal\r\n" +
        "    goto:eof\r\n"

    private val formatMultipleLines = ":format_multiple_lines\r\n" +
        "    setlocal\r\n" +
        "    set \"BK_ML_KEY=%~1\"\r\n" +
        "    set \"BK_ML_FILE=%~2\"\r\n" +
        "    set \"BK_ML_OUT=##multiLineFile##\"\r\n" +
        "    powershell -NoProfile -Command ^\r\n" +
        "        \"try{\$fi=[System.IO.FileInfo]\$env:BK_ML_FILE;\" ^\r\n" +
        "        \"if(\$fi.Length -gt ${ScriptEnvUtils.MULTILINE_FILE_MAX_LENGTH})" +
        "{throw ('source file too large: '+\$fi.Length+' bytes')};\" ^\r\n" +
        "        \"\$c=[System.IO.File]::ReadAllText(\$env:BK_ML_FILE);\" ^\r\n" +
        "        \"\$c=\$c -replace '%%','%%25' -replace ([char]13),'%%0D' -replace ([char]10),'%%0A';\" ^\r\n" +
        "        \"\$line='::set-output name='+\$env:BK_ML_KEY+'::'+\$c;\" ^\r\n" +
        "        \"\$enc=New-Object System.Text.UTF8Encoding(\$false);\" ^\r\n" +
        "        \"[System.IO.File]::AppendAllText(\$env:BK_ML_OUT, \$line + [Environment]::NewLine," +
        " \$enc)}catch{[Console]::Error.WriteLine('format_multiple_lines failed: ' + \$env:BK_ML_KEY +" +
        " ' - ' + \$_.Exception.Message);exit 1}\"\r\n" +
        "    if errorlevel 1 exit 1\r\n" +
        "    endlocal\r\n" +
        "    goto:eof\r\n"

    private val logger = LoggerFactory.getLogger(EnvReplaceBatScriptUtil::class.java)

    /**
     * 内联多行块语法错误（确定性用户输入错误）。
     * 用于在 execute catch 中区分：语法错误直接抛出（重试无意义），
     * 其余 TaskExecuteException（如脚本执行失败）仍走 checkFlag 自动重试。
     */
    private class MultilineBlockParseException(key: String, line: Int) :
        TaskExecuteException(
            errorType = ErrorType.USER,
            errorCode = ErrorCode.USER_INPUT_INVAILD,
            errorMsg = MessageUtil.getMessageByLocale(
                messageCode = WorkerMessageCode.BK_MULTILINE_BLOCK_UNTERMINATED,
                language = AgentEnv.getLocaleLanguage(),
                params = arrayOf(key, line.toString())
            )
        )

    /**
     * 匹配内联多行块开始行：call:format_multiple_lines <KEY> "
     * 行首仅允许空白，行尾恰为单个引号（引号后无内容）
     */
    private val multilineStartRegex = Regex(
        """^\s*call\s*:\s*format_multiple_lines\s+(${ScriptEnvUtils.VAR_NAME_SEGMENT})\s+"\s*$""",
        RegexOption.IGNORE_CASE
    )

    @Suppress("ALL")
    fun execute(
        buildId: String,
        script: String,
        runtimeVariables: Map<String, String>,
        dir: File,
        prefix: String = "",
        errorMessage: String? = null,
        workspace: File = dir,
        print2Logger: Boolean = true,
        jobId: String? = null,
        stepId: String? = null,
        charsetType: String? = null,
        taskId: String? = null,
        echoOff: Boolean = true
    ): String {
        var fileLock: FileLock? = null
        try {
            val file = getCommandFile(
                buildId = buildId,
                script = script,
                runtimeVariables = runtimeVariables,
                dir = dir,
                workspace = workspace,
                charsetType = charsetType,
                echoOff = echoOff
            )

            fileLock = tryLock(file) // 拿不锁也照样执行
            return CommandLineUtils.execute(
                command = "cmd.exe /C \"${file.canonicalPath}\"",
                workspace = dir,
                print2Logger = print2Logger,
                prefix = prefix,
                executeErrorMessage = "",
                buildId = buildId,
                jobId = jobId,
                stepId = stepId,
                charsetType = charsetType,
                taskId = taskId,
                extraEnv = startupEnv(
                    runtimeVariables = runtimeVariables,
                    workspace = workspace,
                    scriptFile = file,
                    dir = dir,
                    buildId = buildId,
                    taskId = taskId
                )
            )
        } catch (ignore: Throwable) {
            // 仅内联块语法错误（确定性用户输入错误）直接抛出，不做无意义重试；
            // 其余 TaskExecuteException（如 CommandLineUtils 脚本执行失败）仍走 checkFlag 自动重试
            if (ignore is MultilineBlockParseException) {
                throw ignore
            }
            return checkFlag(
                script = script,
                buildId = buildId,
                runtimeVariables = runtimeVariables,
                dir = dir,
                prefix = prefix,
                errorMessage = errorMessage,
                workspace = workspace,
                print2Logger = print2Logger,
                jobId = jobId,
                stepId = stepId,
                charsetType = charsetType,
                taskId = taskId,
                ignore = ignore
            )
        } finally {
            fileLock?.release()
        }
    }

    /**
     * 脚本开始前交给 cmd 进程的环境。
     * 值留在进程环境里，不写 set 行，因此不会被 cmd 解析成命令。
     * 工作区和脚本路径放在最后，覆盖同名的运行时变量。
     */
    internal fun startupEnv(
        runtimeVariables: Map<String, String>,
        workspace: File,
        scriptFile: File,
        dir: File,
        buildId: String,
        taskId: String? = null
    ): Map<String, String> {
        val env = EnvReplaceRules.batRuntimeEnv(runtimeVariables).toMutableMap()
        env[WORKSPACE_ENV] = workspace.absolutePath
        env["DEVOPS_BUILD_SCRIPT_FILE"] = scriptFile.absolutePath
        env[FLAG_FILE_ENV] = File(dir, ScriptEnvUtils.getFlagFile(buildId)).absolutePath
        env[ScriptEnvUtils.ENV_DUMP_DIR_ENV] = ScriptEnvUtils.dumpDir(buildId, taskId).absolutePath
        return env
    }

    private fun checkFlag(
        buildId: String,
        script: String,
        runtimeVariables: Map<String, String>,
        dir: File,
        prefix: String = "",
        errorMessage: String? = null,
        workspace: File = dir,
        print2Logger: Boolean = true,
        jobId: String? = null,
        stepId: String? = null,
        charsetType: String? = null,
        taskId: String? = null,
        ignore: Throwable
    ): String {
        if (!ScriptEnvUtils.readFlagFile(buildId, dir).contains(FLAG_SCRIPT) && retryTimes.get() < RETRY_COUNT) {
            logger.info(
                "AUTO Retry to execute bat script, retry times: ${retryTimes.get()}." +
                    "last error message: ${ignore.message}"
            )
            retryTimes.set(retryTimes.get() + 1)
            ScriptEnvUtils.deleteFlagFile(buildId, dir)
            return execute(
                script = script,
                buildId = buildId,
                runtimeVariables = runtimeVariables,
                dir = dir,
                prefix = prefix,
                errorMessage = errorMessage,
                workspace = workspace,
                print2Logger = print2Logger,
                jobId = jobId,
                stepId = stepId,
                charsetType = charsetType,
                taskId = taskId,
                echoOff = retryTimes.get() < RETRY_COUNT
            )
        } else {
            val errorInfo = errorMessage ?: "Fail to execute bat script $script"
            logger.warn(errorInfo, ignore)
            throw ignore
        }
    }

    private fun tryLock(file: File, shared: Boolean = true): FileLock? =
        try {
            logger.info("lock file ${file.absolutePath}")
            FileInputStream(file).channel.tryLock(0, file.length(), shared)
        } catch (ignore: Exception) { // 异常忽略，不应该让执行失败
            logger.warn("lock ${file.absolutePath} fail: ", ignore)
            null
        }

    /**
     * 预处理内联多行块语法。
     *
     * 输入：
     *   call:format_multiple_lines KEY "
     *   line 1
     *   line 2
     *   "
     *
     * 输出：
     *   call:format_multiple_lines KEY "C:\...\ml_block_<buildId>_<n>.txt"
     *
     * 内容由 Kotlin 直接写入临时文件（UTF-8），不经 cmd 解析，避免换行被当作命令分隔。
     * 该预处理为纯增量：不满足开始行特征的行一律原样透传。
     *
     * 注意：block 临时文件写入 java.io.tmpdir（与生成的 .bat 同目录），由 deleteOnExit 回收，
     * 不依赖 dir 与 workspace 的关系；retry 会覆盖同名文件，不产生累积。
     */
    private fun preprocessMultilineBlocks(
        script: String,
        buildId: String
    ): String {
        val lines = script.split("\n").map { it.removeSuffix("\r") }
        val out = StringBuilder()
        var i = 0
        var counter = 0
        while (i < lines.size) {
            val start = multilineStartRegex.find(lines[i])
            if (start == null) {
                out.append(lines[i]).append("\r\n")
                i++
                continue
            }
            val key = start.groupValues[1]
            val block = extractMultilineBlock(lines, i, key)
            val fileName = ScriptEnvUtils.getMultipleLineBlockFileName(buildId, counter++)
            val file = File(System.getProperty("java.io.tmpdir"), fileName)
            file.writeText(block.content, Charsets.UTF_8)
            file.deleteOnExit()
            out.append("call:format_multiple_lines $key \"${file.absolutePath}\"\r\n")
            i = block.nextIndex
        }
        return out.toString()
    }

    /**
     * 从 call 行之后提取内联块内容，返回内容与块结束后的下一行索引。
     * 结束行必须严格等于单个引号：无前导空白、无行尾空白，其余形态一律按普通内容处理。
     * 缺少结束引号时抛用户输入错误。
     */
    private fun extractMultilineBlock(lines: List<String>, callLineIndex: Int, key: String): MultilineBlock {
        val content = StringBuilder()
        var i = callLineIndex + 1
        while (i < lines.size) {
            val cur = lines[i]
            if (cur == "\"") {
                return MultilineBlock(content.toString(), i + 1)
            }
            // 保留原始内容（含行尾空格），统一 CRLF 拼接
            if (content.isNotEmpty()) content.append("\r\n")
            content.append(cur)
            i++
        }
        throw MultilineBlockParseException(key, callLineIndex + 1)
    }

    private data class MultilineBlock(
        val content: String,
        val nextIndex: Int
    )

    @Suppress("ALL")
    fun getCommandFile(
        buildId: String,
        script: String,
        runtimeVariables: Map<String, String>,
        dir: File,
        workspace: File = dir,
        charsetType: String? = null,
        echoOff: Boolean = true
    ): File {
        val tmpDir = System.getProperty("java.io.tmpdir")
        val file = if (tmpDir.isNullOrBlank()) {
            File.createTempFile("paas_build_script_", ".bat")
        } else {
            File(tmpDir).mkdirs()
            File.createTempFile("paas_build_script_", ".bat", File(tmpDir))
        }
        file.deleteOnExit()

        // 运行时变量、工作区和脚本路径都由进程环境传入。
        // 脚本开始前不写 set 行，避免路径或值里的 &、换行被 cmd 解析成命令。
        val command = StringBuilder()

        if (echoOff) {
            command.append("@echo off\r\n")
        }
        command.append("call:ciTaskSetFlag $FLAG_INIT\r\n")
            .append("call:taskEnvSet\r\n")
            .append("call:ciTaskSetFlag $FLAG_SCRIPT\r\n")
            .append("\r\n")

        val processed = preprocessMultilineBlocks(script, buildId)
        command.append(processed)
            .append("\r\n")
            .append("exit")
            .append("\r\n")
            .append(
                setEnvSub.replace(
                    oldValue = "##resultFile##",
                    newValue = File(dir, ScriptEnvUtils.getEnvFile(buildId)).absolutePath
                )
            )
            .append(
                setEnvFromFileSub.replace(
                    oldValue = "##resultFile##",
                    newValue = File(dir, ScriptEnvUtils.getEnvFile(buildId)).absolutePath
                )
            )
            .append(setFlag)
            .append(
                setGateValueSub.replace(
                    oldValue = "##gateValueFile##",
                    newValue = File(dir, ScriptEnvUtils.getQualityGatewayEnvFile()).canonicalPath
                )
            )
            .append(
                setGateValueFromFileSub.replace(
                    oldValue = "##gateValueFile##",
                    newValue = File(dir, ScriptEnvUtils.getQualityGatewayEnvFile()).canonicalPath
                )
            )
            .append(commitScriptEnv)
            .append(
                formatMultipleLines.replace(
                    oldValue = "##multiLineFile##",
                    newValue = File(dir, ScriptEnvUtils.getMultipleLineFile(buildId)).absolutePath
                )
            )
            /* 运行时变量由进程环境注入，这里只保留调用点，避免 bat 转义改写符号 */
            .append(":taskEnvSet\r\n")
            .append("    goto:eof\r\n")

        // #4601 没有指定编码字符集时采用获取系统的默认字符集
        val charset = when (charsetType?.let { CharsetType.valueOf(it) }) {
            CharsetType.UTF_8 -> Charsets.UTF_8
            CharsetType.GBK -> Charset.forName(CharsetType.GBK.name)
            else -> Charset.defaultCharset()
        }

        logger.info("The default charset is $charset")

        val finalCommand = command.toString()
        file.writeText(finalCommand, charset)
        logger.info("start to run windows script - ($finalCommand)")
        return file
    }
}
