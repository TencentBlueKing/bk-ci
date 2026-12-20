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

package com.tencent.devops.worker.common.task.script

import com.tencent.bkrepo.repository.pojo.token.TokenType
import com.tencent.devops.common.api.exception.TaskExecuteException
import com.tencent.devops.common.api.pojo.ErrorCode
import com.tencent.devops.common.api.pojo.ErrorCode.USER_SCRIPT_TASK_FAIL
import com.tencent.devops.common.api.pojo.ErrorType
import com.tencent.devops.common.api.util.MessageUtil
import com.tencent.devops.common.pipeline.dialect.PipelineDialectUtil
import com.tencent.devops.common.pipeline.pojo.element.agent.LinuxScriptElement
import com.tencent.devops.common.pipeline.pojo.element.agent.WindowsScriptElement
import com.tencent.devops.process.pojo.BuildTask
import com.tencent.devops.process.pojo.BuildVariables
import com.tencent.devops.process.utils.BuildVarOverflowUtils
import com.tencent.devops.process.utils.PIPELINE_DIALECT
import com.tencent.devops.process.utils.PIPELINE_START_USER_ID
import com.tencent.devops.process.utils.PIPELINE_TASK_MESSAGE_STRING_LENGTH_MAX
import com.tencent.devops.store.pojo.app.BuildEnv
import com.tencent.devops.worker.common.api.ApiFactory
import com.tencent.devops.worker.common.api.archive.ArchiveSDKApi
import com.tencent.devops.worker.common.api.quality.QualityGatewaySDKApi
import com.tencent.devops.worker.common.constants.WorkerMessageCode.BK_MULTILINE_OUTPUT_CONTEXT_MISSING
import com.tencent.devops.worker.common.constants.WorkerMessageCode.BK_MULTILINE_OUTPUT_KEY_INVALID
import com.tencent.devops.worker.common.constants.WorkerMessageCode.BK_MULTILINE_OUTPUT_LINE_INVALID
import com.tencent.devops.worker.common.constants.WorkerMessageCode.BK_NO_FILES_TO_ARCHIVE
import com.tencent.devops.worker.common.constants.WorkerMessageCode.BK_USER_SET_ERROR_FAILED
import com.tencent.devops.worker.common.constants.WorkerMessageCode.BK_VARIABLE_PARAM_MAX_LENGTH
import com.tencent.devops.worker.common.constants.WorkerMessageCode.SCRIPT_EXECUTION_FAIL
import com.tencent.devops.worker.common.env.AgentEnv
import com.tencent.devops.worker.common.logger.LoggerService
import com.tencent.devops.worker.common.task.ITask
import com.tencent.devops.worker.common.task.TaskDaemon.Companion.PARAM_MAX_LENGTH
import com.tencent.devops.worker.common.task.script.bat.WindowsScriptTask
import com.tencent.devops.worker.common.utils.ArchiveUtils
import com.tencent.devops.worker.common.utils.CredentialUtils
import com.tencent.devops.worker.common.utils.LargeVariableStore
import com.tencent.devops.worker.common.utils.TaskUtil
import com.tencent.devops.worker.common.utils.TemplateAcrossInfoUtil
import java.io.File
import java.net.URLDecoder
import org.slf4j.LoggerFactory

/**
 * 构建脚本任务
 */
@Suppress("LongMethod", "ComplexMethod")
open class ScriptTask : ITask() {

    private val gatewayResourceApi = ApiFactory.create(QualityGatewaySDKApi::class)
    private val archiveApi = ApiFactory.create(ArchiveSDKApi::class)

    override fun execute(buildTask: BuildTask, buildVariables: BuildVariables, workspace: File) {
        val taskParams = buildTask.params ?: mapOf()
        val scriptType = taskParams["scriptType"] ?: throw TaskExecuteException(
            errorMsg = "Unknown script type of build script task",
            errorType = ErrorType.USER,
            errorCode = ErrorCode.USER_INPUT_INVAILD
        )

        // #4601 如果task.json没有指定字符集选项则保持为空
        val charsetType = taskParams["charsetType"]

        val continueNoneZero = taskParams["continueNoneZero"] ?: "false"
        // 如果脚本执行失败之后可以选择归档这个问题
        val archiveFileIfExecFail = taskParams["archiveFile"]
        val enableArchiveFile = taskParams["enableArchiveFile"]?.toBooleanStrictOrNull()
        val script = URLDecoder.decode(
            taskParams["script"]
                ?: throw TaskExecuteException(
                    errorMsg = "Empty build script content",
                    errorType = ErrorType.USER,
                    errorCode = ErrorCode.USER_INPUT_INVAILD
                ),
            "UTF-8"
        ).replace("\r", "")
        logger.info("Start to execute the script task($scriptType) ($script)")
        val command = CommandFactory.create(scriptType)
        val buildId = buildVariables.buildId
        val acrossInfo by lazy { TemplateAcrossInfoUtil.getAcrossInfo(buildVariables.variables, buildTask.taskId) }
        val mergedVariables = buildVariables.variables.plus(buildTask.buildVariable ?: emptyMap())
        val dialect = PipelineDialectUtil.getPipelineDialect(mergedVariables[PIPELINE_DIALECT])
        val runtimeVariables = CredentialUtils.parseCredentialVariables(
            variables = mergedVariables,
            context = if (buildVariables.pipelineAsCodeSettings?.enable == true) buildTask.buildVariable else null,
            acrossProjectId = acrossInfo?.targetProjectId,
            dialect = dialect
        )
        val failIfVariableInvalid = runtimeVariables["BK_CI_FAIL_IF_VARIABLE_INVALID_FLAG"]
            ?.toBooleanStrictOrNull() == true
        var failIfVariableInvalidCheckFlag = true
        val projectId = buildVariables.projectId

        ScriptEnvUtils.cleanEnv(buildId, workspace, buildTask.taskId)
        ScriptEnvUtils.cleanContext(buildId, workspace)

        try {
            command.execute(
                buildId = buildId,
                jobId = buildVariables.jobId,
                stepId = buildTask.stepId,
                script = script,
                taskParam = taskParams,
                runtimeVariables = runtimeVariables.plus(
                    TaskUtil.getTaskEnvVariables(buildVariables, buildTask.taskId)
                ),
                projectId = projectId,
                dir = workspace,
                buildEnvs = takeBuildEnvs(buildTask, buildVariables),
                continueNoneZero = continueNoneZero.toBoolean(),
                errorMessage = "Fail to run the plugin",
                charsetType = charsetType,
                taskId = buildTask.taskId
            )
        } catch (ignore: Throwable) {
            logger.warn("Fail to run the script task", ignore)
            if (enableArchiveFile == true && !archiveFileIfExecFail.isNullOrBlank()) {
                LoggerService.addErrorLine(
                    MessageUtil.getMessageByLocale(
                        SCRIPT_EXECUTION_FAIL,
                        AgentEnv.getLocaleLanguage(),
                        arrayOf(archiveFileIfExecFail)
                    )
                )
                val token = archiveApi.getRepoToken(
                    userId = buildVariables.variables[PIPELINE_START_USER_ID] ?: "",
                    projectId = buildVariables.projectId,
                    repoName = "pipeline",
                    path = "/${buildVariables.pipelineId}/${buildVariables.buildId}",
                    type = TokenType.UPLOAD,
                    expireSeconds = TaskUtil.getTimeOut(buildTask).times(60)
                )
                val count = ArchiveUtils.archivePipelineFiles(
                    filePath = archiveFileIfExecFail,
                    workspace = workspace,
                    buildVariables = buildVariables,
                    token = token
                )
                if (count == 0) {
                    LoggerService.addErrorLine(
                        MessageUtil.getMessageByLocale(BK_NO_FILES_TO_ARCHIVE, AgentEnv.getLocaleLanguage())
                    )
                }
            }
            val causeErrorMsg = if (ignore is TaskExecuteException) ignore.errorMsg else ""
            val failTip = MessageUtil.getMessageByLocale(
                messageCode = "$USER_SCRIPT_TASK_FAIL",
                language = AgentEnv.getLocaleLanguage(),
                checkUrlDecoder = true
            )
            val errorMsg = buildScriptFailErrorMsg(causeErrorMsg, failTip)

            val userSetError = ScriptEnvUtils.getSetError(buildId, workspace)
            checkUserSetError(userSetError)
            throw TaskExecuteException(
                errorMsg = errorMsg,
                errorType = ErrorType.USER,
                errorCode = ErrorCode.USER_SCRIPT_TASK_FAIL
            )
        } finally {
            // 成功失败都写入全局变量
            val envs = ScriptEnvUtils.getEnv(buildId, workspace, buildTask.taskId)
            val context = ScriptEnvUtils.getContext(buildId, workspace)
            // 读取多行输出（format_multiple_lines），合并到 context
            val multiLineLines = ScriptEnvUtils.getMultipleLines(buildId, workspace)
            if (multiLineLines.isNotEmpty() &&
                (buildVariables.jobId.isNullOrBlank() || buildTask.stepId.isNullOrBlank())
            ) {
                LoggerService.addWarnLine(
                    MessageUtil.getMessageByLocale(
                        messageCode = BK_MULTILINE_OUTPUT_CONTEXT_MISSING,
                        language = AgentEnv.getLocaleLanguage()
                    )
                )
            }
            val multiLineContext = decodeMultipleLines(
                lines = multiLineLines,
                jobId = buildVariables.jobId,
                stepId = buildTask.stepId,
                onInvalidKey = { key ->
                    LoggerService.addWarnLine(
                        MessageUtil.getMessageByLocale(
                            messageCode = BK_MULTILINE_OUTPUT_KEY_INVALID,
                            language = AgentEnv.getLocaleLanguage(),
                            params = arrayOf(key)
                        )
                    )
                },
                onInvalidLine = { line ->
                    LoggerService.addWarnLine(
                        MessageUtil.getMessageByLocale(
                            messageCode = BK_MULTILINE_OUTPUT_LINE_INVALID,
                            language = AgentEnv.getLocaleLanguage(),
                            params = arrayOf(line)
                        )
                    )
                }
            )
            val envsCheck = failIfVariableInvalidCheck(failIfVariableInvalid, envs)
            val contextCheck = failIfVariableInvalidCheck(failIfVariableInvalid, context)
            val multiLineCheck = failIfVariableInvalidCheck(failIfVariableInvalid, multiLineContext)
            failIfVariableInvalidCheckFlag = envsCheck && contextCheck && multiLineCheck
            addEnv(envs)
            addEnv(context)
            addEnv(multiLineContext)

            // 增加操作系统类型的输出
            buildVariables.jobId?.let { addEnv(mapOf("jobs.$it.os" to AgentEnv.getOS().name)) }

            // 设置质量红线指标信息
            setGatewayValue(buildId, workspace, buildTask.taskId ?: "", buildTask.elementName ?: "")

            // 清理所有执行的中间输出文件
            ScriptEnvUtils.cleanWhenEnd(buildId, workspace, buildTask.taskId)
        }

        if (!failIfVariableInvalidCheckFlag) {
            throw TaskExecuteException(
                errorMsg = "[Finish task] status: false, errorType: ${ErrorType.USER.num}, " +
                    "errorCode: ${ErrorCode.USER_INPUT_INVAILD}, message: variable length is illegal.",
                errorType = ErrorType.USER,
                errorCode = ErrorCode.USER_INPUT_INVAILD
            )
        }
    }

    private fun checkUserSetError(errors: Map<String, String>) {
        var error: TaskExecuteException? = null
        errors.forEach { (key, value) ->
            if (!key.startsWith("8") ||
                key.length != 6 ||
                key.toIntOrNull() == null
            ) {
                LoggerService.addWarnLine(
                    MessageUtil.getMessageByLocale(
                        messageCode = BK_USER_SET_ERROR_FAILED,
                        language = AgentEnv.getLocaleLanguage(),
                        params = arrayOf(key)
                    )
                )
                return@forEach
            }
            error = TaskExecuteException(
                errorMsg = value,
                errorType = ErrorType.USER,
                errorCode = key.toInt()
            )
        }
        if (error != null) {
            throw error!!
        }
    }

    /**
     * 开启「变量值超长时失败」时校验脚本写出的变量，存在超限值时返回 false。
     *
     * 不支持大变量时，超过 4000 字符即失败，文案与改造前一致；
     * 支持时，不超过 256KB（UTF-8 字节）的值交给制品库，超过才失败。
     * 开关关闭、或没有超 4000 的值时直接返回，不查询制品库。
     */
    private fun failIfVariableInvalidCheck(
        failIfVariableInvalid: Boolean,
        variables: Map<String, String>
    ): Boolean {
        if (!failIfVariableInvalid) {
            return true
        }
        LargeVariableStore.ensureLargeValueLimit()
        var largeVariableSupported: Boolean? = null
        var valid = true
        variables.forEach { (key, value) ->
            if (value.length <= PARAM_MAX_LENGTH) {
                return@forEach
            }
            val supported = largeVariableSupported
                ?: LargeVariableStore.isSupported().also { largeVariableSupported = it }
            if (supported && !BuildVarOverflowUtils.exceedsLargeValueLimit(value)) {
                return@forEach
            }
            LoggerService.addErrorLine(
                MessageUtil.getMessageByLocale(
                    messageCode = BK_VARIABLE_PARAM_MAX_LENGTH,
                    language = AgentEnv.getLocaleLanguage(),
                    params = variableLengthErrorParams(supported, key, value)
                )
            )
            valid = false
        }
        return valid
    }

    /** 不支持大变量时按字符数报错；支持时按 UTF-8 字节数报错。 */
    private fun variableLengthErrorParams(
        largeVariableSupported: Boolean,
        key: String,
        value: String
    ): Array<String> {
        if (!largeVariableSupported) {
            return arrayOf(key, PARAM_MAX_LENGTH.toString(), value.length.toString())
        }
        return arrayOf(
            key,
            BuildVarOverflowUtils.largeValueMaxBytes().toString(),
            BuildVarOverflowUtils.utf8Length(value).toString()
        )
    }

    open fun takeBuildEnvs(
        buildTask: BuildTask,
        buildVariables: BuildVariables
    ): List<BuildEnv> = buildVariables.buildEnvs

    private fun setGatewayValue(buildId: String, workspace: File, taskId: String, taskName: String) {
        try {
            val gatewayFile = File(workspace, ScriptEnvUtils.getQualityGatewayEnvFile())
            if (!gatewayFile.exists()) return
            val data = ScriptEnvUtils.readEnvFile(
                gatewayFile,
                strict = true,
                validateKey = false,
                buildId = buildId,
                taskId = taskId
            )
            val elementType = if (this is WindowsScriptTask) {
                WindowsScriptElement.classType
            } else {
                LinuxScriptElement.classType
            }
            LoggerService.addNormalLine("save gateway value($elementType): $data")
            gatewayResourceApi.saveScriptHisMetadata(elementType, taskId, taskName, data)
            gatewayFile.delete()
        } catch (ignore: Exception) {
            LoggerService.addErrorLine("save gateway value fail: ${ignore.message}")
            logger.error("setGatewayValue|${ignore.message}", ignore)
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ScriptTask::class.java)

        /**
         * 解码 format_multiple_lines 写入的多行输出内容
         * 格式: ::set-output name=KEY::VALUE (VALUE 中换行/回车/百分号经 URL 编码)
         * 变量名不合法或缺少 :: 分隔符的行通过 onInvalidKey 回调，缺少输出前缀的行通过 onInvalidLine 回调
         * （回调入参均截断至 100 字符）
         */
        fun decodeMultipleLines(
            lines: List<String>,
            jobId: String?,
            stepId: String?,
            onInvalidKey: ((String) -> Unit)? = null,
            onInvalidLine: ((String) -> Unit)? = null
        ): Map<String, String> {
            if (lines.isEmpty() || jobId.isNullOrBlank() || stepId.isNullOrBlank()) return emptyMap()
            val prefixOutput = "::set-output name="
            val result = mutableMapOf<String, String>()
            for (line in lines) {
                if (!line.startsWith(prefixOutput)) {
                    onInvalidLine?.invoke(line.take(100))
                    continue
                }
                val value = line.removePrefix(prefixOutput)
                val firstColonIndex = value.indexOf("::")
                val key = if (firstColonIndex >= 0) value.substring(0, firstColonIndex) else value
                if (firstColonIndex < 0 || key.isBlank() || !key.matches(ScriptEnvUtils.varNameRegex)) {
                    onInvalidKey?.invoke(key.take(100))
                    continue
                }
                /*
                 * 解码顺序必须与编码逆序：
                 * 编码: % → %25(先)  \n → %0A  \r → %0D(后)
                 * 解码: %0D → \r(先)  %0A → \n  %25 → %(后)
                 * %25 必须最后还原，否则 %25 后面的 "0A" 会拼出假的 %0A 导致数据损坏
                 */
                val outputValue = value.substring(firstColonIndex + 2)
                    .replace("%0D", "\r")
                    .replace("%0A", "\n")
                    .replace("%25", "%")
                result["jobs.$jobId.steps.$stepId.outputs.$key"] = outputValue
            }
            return result
        }

        private const val ERROR_TRACKING_HEADER = "Error message tracking:\n"
        private const val TRUNCATE_ELLIPSIS = "...\n"

        /**
         * 拼接脚本失败原因与固定提示（含 FAQ 链接），总长度控制在 [maxLength] 内，
         * 避免上报阶段被硬截断把尾部 HTML 链接标签腰斩。
         */
        internal fun buildScriptFailErrorMsg(
            causeErrorMsg: String,
            failTip: String,
            maxLength: Int = PIPELINE_TASK_MESSAGE_STRING_LENGTH_MAX
        ): String {
            if (causeErrorMsg.isEmpty() || causeErrorMsg.length + failTip.length <= maxLength) {
                return causeErrorMsg + failTip
            }
            val headBudget = maxLength - failTip.length
            if (headBudget <= 0) {
                return failTip
            }
            val trackingIdx = causeErrorMsg.indexOf(ERROR_TRACKING_HEADER)
            if (trackingIdx >= 0) {
                val headerEnd = trackingIdx + ERROR_TRACKING_HEADER.length
                val header = causeErrorMsg.substring(0, headerEnd)
                val tailBudget = headBudget - header.length - TRUNCATE_ELLIPSIS.length
                if (tailBudget > 0) {
                    val tail = causeErrorMsg.substring(headerEnd)
                    val rawSlice = if (tail.length > tailBudget) {
                        tail.substring(tail.length - tailBudget)
                    } else {
                        tail
                    }
                    val aligned = alignToNextLine(rawSlice)
                    return header + TRUNCATE_ELLIPSIS + aligned + failTip
                }
            }
            return causeErrorMsg.take(headBudget) + failTip
        }

        private fun alignToNextLine(slice: String): String {
            val newlineIdx = slice.indexOf('\n')
            return if (newlineIdx in 0 until slice.length - 1) {
                slice.substring(newlineIdx + 1)
            } else {
                slice
            }
        }
    }
}
