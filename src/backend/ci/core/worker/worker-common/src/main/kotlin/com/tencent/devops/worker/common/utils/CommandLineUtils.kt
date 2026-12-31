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
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.pipeline.enums.CharsetType
import com.tencent.devops.common.pipeline.pojo.progress.BuildTaskProgressDetail
import com.tencent.devops.common.pipeline.pojo.progress.BuildTaskProgressDetailValidator
import com.tencent.devops.process.utils.PIPELINE_TASK_MESSAGE_STRING_LENGTH_MAX
import com.tencent.devops.worker.common.env.AgentEnv.getOS
import com.tencent.devops.worker.common.heartbeat.Heartbeat
import com.tencent.devops.worker.common.logger.LoggerService
import com.tencent.devops.worker.common.task.script.ScriptEnvUtils
import java.io.File
import java.io.IOException
import java.nio.charset.Charset
import java.util.concurrent.atomic.AtomicReference
import java.util.regex.Matcher
import java.util.regex.Pattern
import org.apache.commons.exec.CommandLine
import org.apache.commons.exec.PumpStreamHandler
import org.slf4j.LoggerFactory

@Suppress("LongParameterList")
object CommandLineUtils {

    /*OUTPUT_ERROR_CODE 正则匹配规则*/
    private val OUTPUT_ERROR_CODE = Pattern.compile("error_code=([^,:=\\s]*)")

    /*OUTPUT_ERROR_MESSAGE 正则匹配规则*/
    private val OUTPUT_ERROR_MESSAGE = Pattern.compile("error_message=(.*)")
    private val logger = LoggerFactory.getLogger(CommandLineUtils::class.java)

    private val lineParser = listOf(OauthCredentialLineParser())

    /**
     * Windows 上 System.getenv() 不区分大小写，复制成 LinkedHashMap 之后会区分。
     * 运行时的 path、temp 若直接放进去，会和系统的 Path、TEMP 同时进环境块。
     * 交给进程前收成一条：保留先出现的名字，值用后出现的。
     */
    private fun toProcessEnv(env: Map<String, String>): MutableMap<String, String> {
        return if (getOS() == OSType.WINDOWS) {
            EnvReplaceRules.collapseEnvKeys(env)
        } else {
            LinkedHashMap(env)
        }
    }

    fun execute(
        command: String,
        workspace: File?,
        print2Logger: Boolean,
        prefix: String = "",
        executeErrorMessage: String? = null,
        buildId: String? = null,
        jobId: String? = null,
        stepId: String? = null,
        charsetType: String? = null,
        taskId: String? = null,
        extraEnv: Map<String, String>? = null,
        environment: Map<String, String>? = null
    ): String {

        val result = StringBuilder()
        // 合流动后每行都进入失败摘要，但调用方只取末尾一段。定长尾部避免大构建把共享 worker 撑到 OOM。
        val failureTail = MergedOutputTail(PIPELINE_TASK_MESSAGE_STRING_LENGTH_MAX - 200)

        val cmdLine = CommandLine.parse(command)
        val executor = CommandLineExecutor()
        if (workspace != null) {
            executor.workingDirectory = workspace
        }
        val charset = when (charsetType?.let { CharsetType.valueOf(it) }) {
            CharsetType.UTF_8 -> "UTF-8"
            CharsetType.GBK -> "GBK"
            else -> Charset.defaultCharset().name()
        }

        val commandFailure = AtomicReference<Exception>()
        if (print2Logger) {
            executor.scriptCommands = scriptCommands(
                executor.workingDirectory, charset, prefix, buildId, jobId, stepId, taskId
            ) { commandFailure.compareAndSet(null, it) }
        }

        // 日志通道只负责展示和失败摘要，不能在这里重复执行脚本指令。
        // 一律 addNormalLine：##[error] 等前缀仍由 LoggerService 分级；勿再按 fd 调 addErrorLine。
        val outputStream = object : BoundedLogOutputStream(charsetName = charset) {

            override fun processLine(line: String?, level: Int) {
                if (line == null) {
                    return
                }

                val tmpLine = parseLine(prefix + line)
                if (!print2Logger) {
                    reportProgressRate(taskId, tmpLine, buildId)
                }
                failureTail.append(tmpLine)
                failureTail.append("\n")
                if (print2Logger) {
                    LoggerService.addNormalLine(tmpLine)
                } else {
                    result.append(tmpLine).append("\n")
                }
            }
        }
        executor.streamHandler = PumpStreamHandler(outputStream, null)
        try {
            val exitCode = if (environment != null) {
                executor.execute(cmdLine, toProcessEnv(environment))
            } else if (extraEnv == null) {
                executor.execute(cmdLine)
            } else {
                val merged = LinkedHashMap(System.getenv())
                merged.putAll(extraEnv)
                executor.execute(cmdLine, toProcessEnv(merged))
            }
            if (exitCode != 0) {
                throw TaskExecuteException(
                    errorCode = ErrorCode.USER_TASK_OPERATE_FAIL,
                    errorType = ErrorType.USER,
                    errorMsg = "$prefix Script command execution failed with exit code($exitCode) \n" +
                        "Error message tracking:\n" +
                        failureTail.content()
                )
            }
            // 文件写入失败不同于日志上报失败，不能把缺少输出的脚本当作成功交给下游。
            commandFailure.get()?.let { throw IOException("Failed to process script output commands", it) }
        } catch (ignored: Throwable) {
            val errorMessage = executeErrorMessage ?: "Fail to execute the command($command)"
            logger.warn(errorMessage, ignored)
            if (print2Logger) {
                LoggerService.addErrorLine("$prefix $errorMessage")
            }
            throw TaskExecuteException(
                errorType = ErrorType.USER,
                errorCode = ErrorCode.USER_SCRIPT_COMMAND_INVAILD,
                errorMsg = ignored.message ?: ""
            )
        }
        return result.toString()
    }

    private fun parseLine(line: String) = lineParser.fold(line) { value, parser -> parser.onParseLine(value) }

    internal fun scriptCommands(
        workspace: File?,
        charset: String,
        prefix: String,
        buildId: String?,
        jobId: String?,
        stepId: String?,
        taskId: String?,
        onFailure: (Exception) -> Unit
    ): () -> BoundedLogOutputStream {
        // 文件名依赖任务线程的 ThreadLocal，必须在创建读线程之前解析。
        val contextFile = buildId?.let { ScriptEnvUtils.getContextFile(it) }
        val errorFile = buildId?.let { ScriptEnvUtils.getSetErrorFile(it) }
        val gateFile = ScriptEnvUtils.getQualityGatewayEnvFile()
        val lock = Any()
        return {
            object : BoundedLogOutputStream(charsetName = charset) {
                override fun processLine(line: String?, level: Int) {
                    if (line == null) return
                    val text = prefix + line
                    if (!text.contains("::set-")) return
                    try {
                        val value = parseLine(text)
                        if (value.trimStart().removePrefix("\"").startsWith("::set-progress-rate")) {
                            // 进度提示不参与退出码判定，尤其不能因无效进度的告警上报失败而改变脚本结果。
                            runCatching { reportProgressRate(taskId, value, buildId, print2Logger = true) }
                                .onFailure { logger.warn("Failed to report task progress", it) }
                            return
                        }
                        synchronized(lock) {
                            appendResultToFile(workspace, contextFile, value, jobId, stepId)
                            appendSetErrorToFile(value, workspace, errorFile)
                            appendGateToFile(value, workspace, gateFile)
                        }
                    } catch (e: Exception) {
                        // 单条指令失败也要继续读，避免后续指令丢失或子进程写满管道。
                        onFailure(e)
                    }
                }
            }
        }
    }

    fun reportProgressRate(
        taskId: String?,
        tmpLine: String,
        buildId: String? = null,
        print2Logger: Boolean = false
    ): Double? {
        val pattern = Pattern.compile("^[\"]?::set-progress-rate\\s*(.*)$")
        val matcher = pattern.matcher(tmpLine.trim())
        if (matcher.find()) {
            val payload = matcher.group(1).removeSuffix("\"").trim()
            if (payload.isBlank()) {
                logIgnoredProgressPayload(
                    buildId = buildId,
                    taskId = taskId,
                    reason = BuildTaskProgressPayloadIgnoreReason.EMPTY_PAYLOAD,
                    payload = payload,
                    print2Logger = print2Logger
                )
                return null
            }
            if (BuildTaskProgressDetailValidator.isPayloadTooLarge(payload)) {
                logIgnoredProgressPayload(
                    buildId = buildId,
                    taskId = taskId,
                    reason = BuildTaskProgressPayloadIgnoreReason.PAYLOAD_TOO_LARGE,
                    payload = payload,
                    print2Logger = print2Logger
                )
                return null
            }
            return if (payload.startsWith("{")) {
                reportProgressDetail(
                    taskId = taskId,
                    buildId = buildId,
                    payload = payload,
                    print2Logger = print2Logger
                )
            } else {
                reportNumericProgressRate(
                    taskId = taskId,
                    buildId = buildId,
                    payload = payload,
                    tmpLine = tmpLine,
                    print2Logger = print2Logger
                )
            }
        }
        return null
    }

    private fun reportNumericProgressRate(
        taskId: String?,
        buildId: String?,
        payload: String,
        tmpLine: String,
        print2Logger: Boolean
    ): Double? {
        val progressRate = payload.toDoubleOrNull()
        if (progressRate == null) {
            logIgnoredProgressPayload(
                buildId = buildId,
                taskId = taskId,
                reason = BuildTaskProgressPayloadIgnoreReason.INVALID_NUMBER,
                payload = payload,
                print2Logger = print2Logger
            )
            return null
        }
        val normalizedProgressRate = try {
            BuildTaskProgressDetailValidator.normalizeProgress(progressRate)
        } catch (ignored: IllegalArgumentException) {
            logIgnoredProgressPayload(
                buildId = buildId,
                taskId = taskId,
                reason = BuildTaskProgressPayloadIgnoreReason.INVALID_NUMBER_RANGE,
                payload = payload,
                print2Logger = print2Logger
            )
            return null
        }
        if (taskId != null) {
            Heartbeat.recordTaskProgressRate(
                taskId = taskId,
                progressRate = normalizedProgressRate
            )
        }
        logger.info("report progress rate:$tmpLine|$taskId|$normalizedProgressRate")
        return normalizedProgressRate
    }

    private fun reportProgressDetail(
        taskId: String?,
        buildId: String?,
        payload: String,
        print2Logger: Boolean
    ): Double? {
        val progressDetail = try {
            val detail = JsonUtil.to(payload, BuildTaskProgressDetail::class.java)
            BuildTaskProgressDetailValidator.normalize(detail)
        } catch (ignored: Exception) {
            logIgnoredProgressPayload(
                buildId = buildId,
                taskId = taskId,
                reason = BuildTaskProgressPayloadIgnoreReason.INVALID_JSON_OR_SCHEMA,
                payload = payload,
                print2Logger = print2Logger
            )
            return null
        }
        if (taskId != null) {
            Heartbeat.recordTaskProgressDetail(
                taskId = taskId,
                progressDetail = progressDetail
            )
        }
        logger.info("report progress detail:$buildId|$taskId|${progressDetail.progress.value}")
        return progressDetail.progress.value
    }

    private fun logIgnoredProgressPayload(
        buildId: String?,
        taskId: String?,
        reason: BuildTaskProgressPayloadIgnoreReason,
        payload: String,
        print2Logger: Boolean
    ) {
        logger.warn(
            "ignore progress payload|buildId=$buildId|taskId=$taskId|reason=${reason.name}|" +
                "payloadLength=${payload.toByteArray(Charsets.UTF_8).size}"
        )
        if (print2Logger) {
            LoggerService.addErrorLine(reason.localizedMessage())
        }
    }

    private fun appendResultToFile(
        workspace: File?,
        resultLogFile: String?,
        tmpLine: String,
        jobId: String?,
        stepId: String?
    ) {
        // 全局变量直接原key返回
        if (resultLogFile == null) {
            return
        }
        appendVariableToFile(tmpLine, workspace, resultLogFile)
        appendRemarkToFile(tmpLine, workspace, resultLogFile)
        // 上下文返回给全局时追加jobs前缀
        if (jobId.isNullOrBlank() || stepId.isNullOrBlank()) {
            return
        }
        appendOutputToFile(tmpLine, workspace, resultLogFile, jobId, stepId)
    }

    fun appendVariableToFile(
        tmpLine: String,
        workspace: File?,
        resultLogFile: String
    ): String? {
        val pattenVar = "[\"]?::set-variable\\sname=.*"
        val prefixVar = "::set-variable name="
        if (Pattern.matches(pattenVar, tmpLine)) {
            val value = tmpLine.removeSurrounding("\"").removePrefix(prefixVar)
            val keyValue = value.split("::")
            if (keyValue.size >= 2) {
                val res = "variables.${keyValue[0]}=${value.removePrefix("${keyValue[0]}::")}\n"
                File(workspace, resultLogFile).appendText(res)
                return res
            }
        }
        return null
    }

    fun appendRemarkToFile(
        tmpLine: String,
        workspace: File?,
        resultLogFile: String
    ): String? {
        val pattenVar = "[\"]?::set-remark\\s.*"
        val prefixVar = "::set-remark "
        if (Pattern.matches(pattenVar, tmpLine)) {
            val value = tmpLine.removeSurrounding("\"").removePrefix(prefixVar)
            val res = "BK_CI_BUILD_REMARK=$value\n"
            File(workspace, resultLogFile).appendText(res)
            return res
        }
        return null
    }

    fun appendOutputToFile(
        tmpLine: String,
        workspace: File?,
        resultLogFile: String,
        jobId: String,
        stepId: String
    ): String? {
        val pattenOutput = "[\"]?::set-output\\sname=.*"
        val prefixOutput = "::set-output name="
        if (Pattern.matches(pattenOutput, tmpLine)) {
            val value = tmpLine.removeSurrounding("\"").removePrefix(prefixOutput)

            // 只分割第一个 ::，避免值中的 :: 被误分割
            // 注意：多行内容通过 format_multiple_lines → multiLine.log 独立通道处理，此处不做多行解码
            val firstColonIndex = value.indexOf("::")
            if (firstColonIndex >= 0) {
                val key = value.substring(0, firstColonIndex)
                val outputValue = value.substring(firstColonIndex + 2)

                val keyPrefix = "jobs.$jobId.steps.$stepId.outputs."
                val res = "$keyPrefix$key=$outputValue\n"
                File(workspace, resultLogFile).appendText(res)
                return res
            }
        }
        return null
    }

    fun appendSetErrorToFile(
        tmpLine: String,
        workspace: File?,
        resultLogFile: String?
    ): String? {
        if (resultLogFile == null) {
            return null
        }
        val pattenError = "[\"]?::set-error\\s(.*)"
        val prefixError = "::set-error "
        if (Pattern.matches(pattenError, tmpLine)) {
            val value = tmpLine.removeSurrounding("\"").removePrefix(prefixError)
            val code = getOutputMarcher(OUTPUT_ERROR_CODE.matcher(value)) ?: ""
            val message = getOutputMarcher(OUTPUT_ERROR_MESSAGE.matcher(value)) ?: ""
            val res = "$code=$message\n"
            File(workspace, resultLogFile).appendText(res)
            return res
        }
        return null
    }

    fun appendGateToFile(
        tmpLine: String,
        workspace: File?,
        resultLogFile: String
    ): String? {
        val pattenOutput = "[\"]?::set-gate-value\\sname=.*"
        val prefixOutput = "::set-gate-value name="
        if (Pattern.matches(pattenOutput, tmpLine)) {
            val value = tmpLine.removeSurrounding("\"").removePrefix(prefixOutput)
            val keyValue = value.split("::")
            if (keyValue.size >= 2) {
                val res = "${keyValue[0]}=${value.removePrefix("${keyValue[0]}::")}\n"
                File(workspace, resultLogFile).appendText(res)
                return res
            }
        }
        return null
    }

    fun execute(file: File, workspace: File?, print2Logger: Boolean, prefix: String = ""): String {
        if (!file.exists()) {
            logger.warn("The file(${file.absolutePath}) is not exist")
            throw TaskExecuteException(
                errorCode = ErrorCode.USER_RESOURCE_NOT_FOUND,
                errorType = ErrorType.USER,
                errorMsg = "The file(${file.absolutePath}) is not exist"
            )
        }
        val command = if (getOS() == OSType.WINDOWS) {
            file.name
        } else {
            execute("chmod +x ${file.name}", workspace, false)
            "./${file.name}"
        }
        logger.info("Executing command($command) in workspace($workspace)")
        return execute(command, workspace, print2Logger, prefix)
    }

    private fun getOutputMarcher(matcher: Matcher): String? {
        return with(matcher) {
            /*只返回匹配到的第一个，否则返回null*/
            if (this.find()) {
                this.group(1)
            } else null
        }
    }
}

/**
 * 只保留最近 [maxChars] 个字符。单行超过上限时只留下该行末尾。
 */
internal class MergedOutputTail(private val maxChars: Int) {
    private val buffer = StringBuilder(maxChars.coerceAtLeast(0))

    fun append(text: String) {
        if (maxChars <= 0 || text.isEmpty()) {
            return
        }
        if (text.length >= maxChars) {
            buffer.setLength(0)
            buffer.append(text, text.length - maxChars, text.length)
            return
        }
        val overflow = buffer.length + text.length - maxChars
        if (overflow > 0) {
            buffer.delete(0, overflow)
        }
        buffer.append(text)
    }

    fun content(): String = buffer.toString()
}
