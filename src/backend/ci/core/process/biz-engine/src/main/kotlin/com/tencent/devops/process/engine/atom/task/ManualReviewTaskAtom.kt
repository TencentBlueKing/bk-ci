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

package com.tencent.devops.process.engine.atom.task

import com.tencent.devops.auth.api.service.ServiceDeptResource
import com.tencent.devops.common.api.enums.BuildReviewType
import com.tencent.devops.common.api.util.DateTimeUtil
import com.tencent.devops.common.api.util.EnvUtils
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.api.util.MessageUtil
import com.tencent.devops.common.api.util.ShaUtils
import com.tencent.devops.common.api.util.timestamp
import com.tencent.devops.common.api.util.timestampmilli
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.event.dispatcher.pipeline.PipelineEventDispatcher
import com.tencent.devops.common.event.enums.ActionType
import com.tencent.devops.common.event.enums.PipelineBuildStatusBroadCastEventType
import com.tencent.devops.common.event.pojo.pipeline.PipelineBuildReviewBroadCastEvent
import com.tencent.devops.common.event.pojo.pipeline.PipelineBuildStatusBroadCastEvent
import com.tencent.devops.common.log.utils.BuildLogPrinter
import com.tencent.devops.common.notify.enums.NotifyType
import com.tencent.devops.common.notify.utils.NotifyUtils
import com.tencent.devops.common.pipeline.enums.BuildRecordTimeStamp
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.enums.ManualReviewAction
import com.tencent.devops.common.pipeline.pojo.element.agent.ManualReviewUserTaskElement
import com.tencent.devops.common.pipeline.pojo.time.BuildTimestampType
import com.tencent.devops.common.service.tenant.TenantUtils
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.constant.ProcessMessageCode.BK_AUDIT_RESULTS_APPROVE
import com.tencent.devops.process.constant.ProcessMessageCode.BK_AUDIT_RESULTS_REJECT
import com.tencent.devops.process.constant.ProcessMessageCode.BK_DESCRIPTION
import com.tencent.devops.process.constant.ProcessMessageCode.BK_FINAL_APPROVAL
import com.tencent.devops.process.constant.ProcessMessageCode.BK_PARAMS
import com.tencent.devops.process.constant.ProcessMessageCode.BK_PENDING_APPROVAL
import com.tencent.devops.process.constant.ProcessMessageCode.BK_REVIEWER
import com.tencent.devops.process.constant.ProcessMessageCode.BK_REVIEWERS
import com.tencent.devops.process.constant.ProcessMessageCode.BK_REVIEW_COMMENTS
import com.tencent.devops.process.engine.atom.AtomResponse
import com.tencent.devops.process.engine.atom.IAtomTask
import com.tencent.devops.process.engine.common.BS_MANUAL_ACTION
import com.tencent.devops.process.engine.common.BS_MANUAL_ACTION_PARAMS
import com.tencent.devops.process.engine.common.BS_MANUAL_ACTION_SUGGEST
import com.tencent.devops.process.engine.common.BS_MANUAL_ACTION_USERID
import com.tencent.devops.process.engine.pojo.PipelineBuildTask
import com.tencent.devops.process.engine.pojo.event.PipelineBuildNotifyEvent
import com.tencent.devops.process.engine.pojo.event.PipelineBuildReviewReminderEvent
import com.tencent.devops.process.engine.service.PipelineRuntimeService
import com.tencent.devops.process.engine.service.record.ContainerBuildRecordService
import com.tencent.devops.process.engine.service.record.TaskBuildRecordService
import com.tencent.devops.process.pojo.PipelineNotifyTemplateEnum
import com.tencent.devops.process.service.BuildVariableService
import com.tencent.devops.process.service.PipelineContextService
import com.tencent.devops.process.utils.PIPELINE_BUILD_NUM
import com.tencent.devops.process.utils.PIPELINE_NAME
import com.tencent.devops.process.utils.PIPELINE_START_USER_NAME
import com.tencent.devops.process.utils.PROJECT_NAME_CHINESE
import java.time.LocalDateTime
import java.util.Date
import java.util.concurrent.TimeUnit
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/**
 * 人工审核插件
 */
@Suppress("UNUSED")
@Component
class ManualReviewTaskAtom(
    private val buildLogPrinter: BuildLogPrinter,
    private val pipelineEventDispatcher: PipelineEventDispatcher,
    private val taskBuildRecordService: TaskBuildRecordService,
    private val containerBuildRecordService: ContainerBuildRecordService,
    private val pipelineVariableService: BuildVariableService,
    private val pipelineContextService: PipelineContextService,
    private val client: Client,
    private val pipelineRuntimeService: PipelineRuntimeService
) : IAtomTask<ManualReviewUserTaskElement> {

    @Value("\${esb.appSecret:#{null}}")
    private val appSecret: String? = null
    override fun getParamElement(task: PipelineBuildTask): ManualReviewUserTaskElement {
        return JsonUtil.mapTo((task.taskParams), ManualReviewUserTaskElement::class.java)
    }

    @Suppress("ComplexMethod")
    override fun execute(
        task: PipelineBuildTask,
        param: ManualReviewUserTaskElement,
        runVariables: Map<String, String>
    ): AtomResponse {

        val buildId = task.buildId
        val taskId = task.taskId
        val projectCode = task.projectId
        val pipelineId = task.pipelineId
        val variables = runVariables.toMutableMap()
        val contextMap = variables.plus(
            pipelineContextService.buildContext(
                projectId = task.projectId, pipelineId = pipelineId, buildId = buildId,
                stageId = task.stageId, containerId = task.containerId, taskId = task.taskId,
                variables = variables, model = null, executeCount = task.executeCount
            )
        )

        // 多租户处理展示名字
        val reviewerNames = if (TenantUtils.isMultiTenantMode()) {
            client.get(ServiceDeptResource::class).listUserInfos(
                memberIds = param.reviewUsers,
                tenantId = TenantUtils.getTenantIdByEnglishName(task.projectId)
            ).data?.map { it.displayName } ?: param.reviewUsers
        } else {
            param.reviewUsers
        }

        val reviewUsers = parseVariable(reviewerNames.joinToString(","), contextMap)
        val reviewDesc = parseVariable(param.desc, contextMap)
        val notifyTitle = parseVariable(param.notifyTitle, contextMap)
        val notifyGroup = parseVariable(param.notifyGroup, contextMap)

        if (reviewUsers.isBlank()) {
            logger.warn("[$buildId]|taskId=$taskId|Review user is empty")
            return AtomResponse(BuildStatus.FAILED)
        }
        // 变量替换后可能引入换行/空格，清洗后再用于通知与 chatid，避免破坏企微 markdown
        val reviewUsersList = reviewUsers.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (reviewUsersList.isEmpty()) {
            logger.warn("[$buildId]|taskId=$taskId|Review user is empty after sanitize")
            return AtomResponse(BuildStatus.FAILED)
        }
        taskBuildRecordService.updateTaskRecord(
            projectId = projectCode, pipelineId = pipelineId, buildId = buildId,
            taskId = taskId, executeCount = task.executeCount ?: 1, buildStatus = null,
            taskVar = mapOf(ManualReviewUserTaskElement::actualReviewUsers.name to reviewUsersList),
            operation = "manualReviewTaskStart#${task.taskId}",
            timestamps = mapOf(
                BuildTimestampType.TASK_REVIEW_PAUSE_WAITING to
                        BuildRecordTimeStamp(LocalDateTime.now().timestampmilli(), null)
            )
        )
        // #7983 兜底只有一个审核插件的job未刷新执行状态
        containerBuildRecordService.updateContainerRecord(
            projectId = projectCode, pipelineId = pipelineId, buildId = buildId,
            containerId = task.containerId, executeCount = task.executeCount ?: 1,
            buildStatus = BuildStatus.RUNNING, containerVar = mapOf(), timestamps = mapOf()
        )

        // 开始进入人工审核步骤，需要打印日志，并发送通知给审核人
        buildLogPrinter.addYellowLine(
            buildId = task.buildId,
            message = "============${getI18nByLocal(BK_PENDING_APPROVAL)}============",
            tag = taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
            jobId = null, stepId = task.stepId
        )
        buildLogPrinter.addLine(
            buildId = task.buildId, message = "${getI18nByLocal(BK_REVIEWERS)}：${reviewUsersList.joinToString(",")}",
            tag = taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
            jobId = null, stepId = task.stepId
        )
        buildLogPrinter.addLine(
            buildId = task.buildId, message = "${getI18nByLocal(BK_DESCRIPTION)}：$reviewDesc",
            tag = taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
            jobId = null, stepId = task.stepId
        )
        buildLogPrinter.addLine(
            buildId = buildId,
            message = getI18nByLocal(BK_PARAMS) +
                    "：${param.params.map { "{key=${it.key}, value=${it.value}}" }}",
            tag = taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
            jobId = null, stepId = task.stepId
        )

        val pipelineName = runVariables[PIPELINE_NAME] ?: pipelineId
        val projectName = runVariables[PROJECT_NAME_CHINESE] ?: projectCode
        val buildNum = runVariables[PIPELINE_BUILD_NUM] ?: "1"
        val triggerUser = reviewTriggerUser(projectCode, buildId, runVariables[PIPELINE_START_USER_NAME])
        val notifyType = NotifyUtils.checkNotifyType(param.notifyType)
        // 勾选企业微信群消息时，群通知通过 mentioned_list @审核人（receivers）
        val mentionReceivers = notifyType.contains(NotifyType.WEWORK_GROUP.name)
        pipelineEventDispatcher.dispatch(
            PipelineBuildReviewBroadCastEvent(
                source = "ManualReviewTaskAtom",
                projectId = projectCode, pipelineId = pipelineId,
                buildId = buildId, userId = task.starter,
                reviewType = buildReviewType,
                status = BuildStatus.REVIEWING.name,
                stageId = task.stageId, taskId = taskId
            ),
            PipelineBuildNotifyEvent(
                notifyTemplateEnum = PipelineNotifyTemplateEnum.PIPELINE_MANUAL_REVIEW_ATOM_NOTIFY_TEMPLATE.name,
                source = "ManualReviewTaskAtom", projectId = projectCode, pipelineId = pipelineId,
                userId = task.starter, buildId = buildId,
                receivers = reviewUsersList,
                notifyType = notifyType,
                titleParams = mutableMapOf(
                    "content" to notifyTitle
                ),
                bodyParams = mutableMapOf(
                    "buildNum" to buildNum,
                    "projectName" to projectName,
                    "pipelineName" to pipelineName,
                    "dataTime" to DateTimeUtil.formatDate(Date(), "yyyy-MM-dd HH:mm:ss"),
                    "reviewDesc" to reviewDesc,
                    "reviewers" to reviewUsersList.joinToString(","),
                    "manualReviewParam" to JsonUtil.toJson(param.params),
                    "reviewParams" to JsonUtil.toJson(param.params, false),
                    "checkParams" to param.params.isNotEmpty().toString(),
                    "hasRequiredParams" to (param.params.any { it.required == true }).toString(),
                    "suggestRequired" to (param.suggestRequired == true).toString(),
                    "triggerUser" to triggerUser,
                    "reviewStage" to "[${task.taskSeq}]${param.name.ifBlank { "人工审核" }}",
                    // 企业微信组
                    NotifyUtils.WEWORK_GROUP_KEY to notifyGroup.joinToString(separator = ",")
                ).apply {
                    // 只在用户填写了通知标题时下发。留空时 titleParams.content 会被补成默认长标题，
                    // 卡片不能把那句默认文案当成用户标题。
                    if (notifyTitle.isNotBlank()) {
                        this["notifyTitle"] = notifyTitle
                    }
                },
                position = null,
                stageId = task.stageId,
                taskId = param.id ?: task.taskId,
                callbackData = mapOf(
                    "reviewType" to "ATOM",
                    "projectId" to projectCode,
                    "pipelineId" to pipelineId,
                    "buildId" to buildId,
                    "elementId" to (param.id ?: task.taskId),
                    "reviewUsers" to reviewUsersList.joinToString(","),
                    "hasRequiredParams" to (param.params.any { it.required == true }).toString(),
                    "suggestRequired" to (param.suggestRequired == true).toString(),
                    "signature" to ShaUtils.sha256(projectCode + buildId + (param.id ?: "") + appSecret)
                ),
                markdownContent = param.markdownContent,
                mentionReceivers = mentionReceivers
            )
        )

        if (param.reminderTime != null && param.reminderTime!! > 0) {
            pipelineEventDispatcher.dispatch(
                PipelineBuildReviewReminderEvent(
                    source = "ManualReviewTaskAtom", projectId = projectCode, pipelineId = pipelineId,
                    userId = task.starter, delayMills = TimeUnit.HOURS.toMillis(param.reminderTime!!.toLong()).toInt(),
                    reviewUsers = reviewUsersList.toSet(),
                    notifyTitle = notifyTitle.ifBlank {
                        MessageUtil.getMessageByLocale(
                            ProcessMessageCode.BK_BUILD_IN_REVIEW_STATUS,
                            I18nUtil.getDefaultLocaleLanguage(),
                            arrayOf(projectName, pipelineName, buildNum)
                        )
                    },
                    notifyBody = reviewDesc,
                    weworkGroup = notifyGroup.toSet(),
                    buildId = buildId,
                    taskId = taskId,
                    executeCount = task.executeCount ?: 1
                )
            )
        }
        notifyEvent(task, BuildStatus.REVIEWING)

        return AtomResponse(BuildStatus.REVIEWING)
    }

    override fun tryFinish(
        task: PipelineBuildTask,
        param: ManualReviewUserTaskElement,
        runVariables: Map<String, String>,
        force: Boolean
    ): AtomResponse {

        val taskId = task.taskId
        val buildId = task.buildId
        val manualAction = task.getTaskParam(BS_MANUAL_ACTION)
        val taskParam = JsonUtil.toMutableMap(task.taskParams)
        logger.info("[$buildId]|TRY_FINISH|${task.taskName}|taskId=$taskId|action=$manualAction")
        if (manualAction.isBlank()) {
            return AtomResponse(BuildStatus.REVIEWING)
        }

        val manualActionUserId = task.getTaskParam(BS_MANUAL_ACTION_USERID)
        val suggestContent = beforePrint(
            task = task,
            taskParam = taskParam,
            manualActionUserId = manualActionUserId
        )

        val response = when (ManualReviewAction.valueOf(manualAction)) {
            ManualReviewAction.PROCESS -> {
                buildLogPrinter.addLine(
                    buildId = buildId, message = getI18nByLocal(BK_AUDIT_RESULTS_APPROVE),
                    tag = taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
                    jobId = null, stepId = task.stepId
                )
                buildLogPrinter.addLine(
                    buildId = buildId, message = "${getI18nByLocal(BK_PARAMS)}：${getParamList(taskParam)}",
                    tag = taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
                    jobId = null, stepId = task.stepId
                )
                pipelineEventDispatcher.dispatch(
                    PipelineBuildReviewBroadCastEvent(
                        source = "tasks(${task.taskId}) reviewed with PROCESSED",
                        projectId = task.projectId, pipelineId = task.pipelineId,
                        buildId = task.buildId, userId = manualActionUserId,
                        reviewType = buildReviewType, status = BuildStatus.REVIEW_PROCESSED.name,
                        stageId = task.stageId, taskId = task.taskId
                    )
                )
                notifyEvent(task, BuildStatus.REVIEW_PROCESSED)
                AtomResponse(BuildStatus.SUCCEED)
            }

            ManualReviewAction.ABORT -> {
                buildLogPrinter.addRedLine(
                    buildId = buildId, message = getI18nByLocal(BK_AUDIT_RESULTS_REJECT),
                    tag = taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
                    jobId = null,
                    stepId = task.stepId
                )
                pipelineEventDispatcher.dispatch(
                    PipelineBuildReviewBroadCastEvent(
                        source = "tasks(${task.taskId}) reviewed with ABORT",
                        projectId = task.projectId, pipelineId = task.pipelineId,
                        buildId = task.buildId, userId = manualActionUserId,
                        reviewType = buildReviewType, status = BuildStatus.REVIEW_ABORT.name,
                        stageId = task.stageId, taskId = task.taskId
                    )
                )
                notifyEvent(task, BuildStatus.REVIEW_ABORT)
                AtomResponse(BuildStatus.REVIEW_ABORT)
            }
        }
        val reviewUsers = parseVariable(param.reviewUsers.joinToString(","), runVariables)
        pipelineEventDispatcher.dispatch(
            // 发送审批取消通知
            PipelineBuildNotifyEvent(
                notifyCompleteCheck = true,
                notifyTemplateEnum = PipelineNotifyTemplateEnum.PIPELINE_MANUAL_REVIEW_ATOM_NOTIFY_TEMPLATE.name,
                source = "ManualReviewTaskAtomFinish", projectId = task.projectId, pipelineId = task.pipelineId,
                userId = task.starter, buildId = buildId,
                receivers = reviewUsers.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                notifyType = NotifyUtils.checkNotifyType(param.notifyType),
                titleParams = mutableMapOf(),
                bodyParams = mutableMapOf(),
                position = null,
                stageId = null,
                callbackData = mapOf(
                    "signature" to ShaUtils.sha256(task.projectId + buildId + (param.id ?: "") + appSecret)
                )
            )
        )
        postPrint(param = param, task = task, suggestContent = suggestContent)
        return response
    }

    private fun notifyEvent(task: PipelineBuildTask, status: BuildStatus) {
        with(task) {
            pipelineEventDispatcher.dispatch(
                // 人工审核插件审核
                PipelineBuildStatusBroadCastEvent(
                    source = "review task reviewed with ${status.name}",
                    projectId = projectId,
                    pipelineId = pipelineId,
                    userId = "",
                    buildId = buildId,
                    actionType = ActionType.START,
                    stageId = stageId,
                    jobId = jobId,
                    stepId = stepId,
                    taskId = taskId,
                    executeCount = executeCount,
                    buildStatus = status.name,
                    type = PipelineBuildStatusBroadCastEventType.BUILD_TASK_PAUSE,
                    labels = mapOf(
                        PipelineBuildStatusBroadCastEvent.Labels::startTime.name to
                                LocalDateTime.now().timestamp()
                    )
                )
            )
        }
    }

    private fun getParamList(taskParam: MutableMap<String, Any>) =
        try {
            JsonUtil.getObjectMapper().readValue(taskParam[BS_MANUAL_ACTION_PARAMS].toString(), List::class.java)
        } catch (ignored: Exception) {
            null
        }

    private fun postPrint(param: ManualReviewUserTaskElement, task: PipelineBuildTask, suggestContent: Any?) {
        val manualAction = task.getTaskParam(BS_MANUAL_ACTION)
        val manualActionUserId = task.getTaskParam(BS_MANUAL_ACTION_USERID)
        val reviewResultParamKey = if (param.namespace.isNullOrBlank()) {
            MANUAL_REVIEW_ATOM_RESULT
        } else {
            "${param.namespace}_$MANUAL_REVIEW_ATOM_RESULT"
        }
        val reviewerParamKey = if (param.namespace.isNullOrBlank()) {
            MANUAL_REVIEW_ATOM_REVIEWER
        } else {
            "${param.namespace}_$MANUAL_REVIEW_ATOM_REVIEWER"
        }
        val suggestParamKey = if (param.namespace.isNullOrBlank()) {
            MANUAL_REVIEW_ATOM_SUGGEST
        } else {
            "${param.namespace}_$MANUAL_REVIEW_ATOM_SUGGEST"
        }
        pipelineVariableService.setVariable(
            buildId = task.buildId, projectId = task.projectId, pipelineId = task.pipelineId,
            varName = reviewResultParamKey, varValue = manualAction
        )
        pipelineVariableService.setVariable(
            buildId = task.buildId, projectId = task.projectId, pipelineId = task.pipelineId,
            varName = reviewerParamKey, varValue = manualActionUserId
        )
        pipelineVariableService.setVariable(
            buildId = task.buildId, projectId = task.projectId, pipelineId = task.pipelineId,
            varName = suggestParamKey, varValue = suggestContent ?: ""
        )
        buildLogPrinter.addYellowLine(
            buildId = task.buildId, message = "output(except): $reviewResultParamKey=$manualAction",
            tag = task.taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
            jobId = null, stepId = task.stepId
        )
        buildLogPrinter.addYellowLine(
            buildId = task.buildId, message = "output(except): $reviewerParamKey=$manualActionUserId",
            tag = task.taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
            jobId = null, stepId = task.stepId
        )
        buildLogPrinter.addYellowLine(
            buildId = task.buildId, message = "output(except): $suggestParamKey=$suggestContent",
            tag = task.taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
            jobId = null, stepId = task.stepId
        )
    }

    /**
     * 卡片上的触发人。执行时已经带了构建变量，优先用 BK_CI_START_USER_NAME；
     * 变量缺失时读构建记录上的触发人，避免展示成权限代持人。
     */
    private fun reviewTriggerUser(projectId: String, buildId: String, variableUser: String?): String {
        val fromVariable = variableUser?.takeIf { it.isNotBlank() }
        if (fromVariable != null) {
            return fromVariable
        }
        return pipelineRuntimeService.getBuildInfo(projectId, buildId)
            ?.triggerUser
            ?.takeIf { it.isNotBlank() }
            .orEmpty()
    }

    private fun parseVariable(value: List<String>?, runVariables: Map<String, String>): List<String> {
        if (value.isNullOrEmpty()) {
            return emptyList()
        }
        return value.map { EnvUtils.parseEnv(it, runVariables) }
    }

    private fun beforePrint(
        task: PipelineBuildTask,
        taskParam: MutableMap<String, Any>,
        manualActionUserId: String
    ): Any? {
        val suggestContent = taskParam[BS_MANUAL_ACTION_SUGGEST]
        buildLogPrinter.addYellowLine(
            buildId = task.buildId, message = "============${getI18nByLocal(BK_FINAL_APPROVAL)}============",
            tag = task.taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
            jobId = null, stepId = task.stepId
        )
        buildLogPrinter.addLine(
            buildId = task.buildId, message = "${getI18nByLocal(BK_REVIEWER)}：$manualActionUserId",
            tag = task.taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
            jobId = null, stepId = task.stepId
        )
        buildLogPrinter.addLine(
            buildId = task.buildId, message = "${getI18nByLocal(BK_REVIEW_COMMENTS)}：$suggestContent",
            tag = task.taskId, containerHashId = task.containerHashId, executeCount = task.executeCount ?: 1,
            jobId = null, stepId = task.stepId
        )
        return suggestContent
    }

    private fun getI18nByLocal(messageCode: String, params: Array<String>? = null): String {
        return I18nUtil.getCodeLanMessage(
            messageCode = messageCode,
            language = I18nUtil.getDefaultLocaleLanguage(),
            params = params
        )
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ManualReviewTaskAtom::class.java)
        private val buildReviewType = BuildReviewType.TASK_REVIEW
        const val MANUAL_REVIEW_ATOM_REVIEWER = "MANUAL_REVIEWER"
        const val MANUAL_REVIEW_ATOM_SUGGEST = "MANUAL_REVIEW_SUGGEST"
        const val MANUAL_REVIEW_ATOM_RESULT = "MANUAL_REVIEW_RESULT"
    }
}
