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

package com.tencent.devops.process.notify

import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.api.util.MessageUtil
import com.tencent.devops.common.api.util.ShaUtils
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.event.dispatcher.pipeline.PipelineEventDispatcher
import com.tencent.devops.common.event.listener.pipeline.PipelineEventListener
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.notify.api.service.ServiceNotifyMessageTemplateResource
import com.tencent.devops.notify.pojo.SendNotifyMessageTemplateRequest
import com.tencent.devops.process.api.service.ServicePipelineResource
import com.tencent.devops.process.bean.PipelineUrlBean
import com.tencent.devops.process.constant.ProcessMessageCode.BK_BUILD_IN_REVIEW_STATUS
import com.tencent.devops.process.engine.pojo.event.PipelineBuildNotifyEvent
import com.tencent.devops.process.engine.service.PipelineRepositoryService
import com.tencent.devops.process.engine.utils.ReviewNotifyPlaceholder
import com.tencent.devops.process.pojo.PipelineNotifyTemplateEnum
import com.tencent.devops.process.service.BuildVariableService
import com.tencent.devops.process.service.PipelineContextService
import com.tencent.devops.process.service.ProjectCacheService
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

@Component
class PipelineBuildNotifyListener @Autowired constructor(
    private val client: Client,
    private val pipelineUrlBean: PipelineUrlBean,
    private val projectCacheService: ProjectCacheService,
    private val pipelineRepositoryService: PipelineRepositoryService,
    private val buildVariableService: BuildVariableService,
    private val pipelineContextService: PipelineContextService,
    pipelineEventDispatcher: PipelineEventDispatcher
) : PipelineEventListener<PipelineBuildNotifyEvent>(pipelineEventDispatcher) {

    @Value("\${esb.appSecret:#{null}}")
    private val appSecret: String? = null

    override fun run(event: PipelineBuildNotifyEvent) {
        try {
            val pipelineNotDeleted = client.get(ServicePipelineResource::class)
                .getPipelineInfo(projectId = event.projectId, pipelineId = event.pipelineId, channelCode = null).data
            if (pipelineNotDeleted == null) {
                logger.warn("NOTIFY|CHECK_PIPE|Pipeline[${event.projectId}/${event.pipelineId}] may be deleted!")
                return
            }
        } catch (ignore: Exception) {
            logger.warn("NOTIFY|CHECK_PIPE|SKIP_ERROR_CHECK", ignore)
        }
        logger.info(
            "reviewNotifyTrace|hop=process.listener|" +
                "buildId=${event.buildId}|projectId=${event.projectId}|pipelineId=${event.pipelineId}|" +
                "template=${event.notifyTemplateEnum}|notifyType=${event.notifyType}|" +
                "receivers=${event.receivers}|stageId=${event.stageId}|taskId=${event.taskId}|" +
                "hasCallback=${event.callbackData != null}|" +
                "callbackKeys=${event.callbackData?.keys}|" +
                "bodyKeys=${event.bodyParams.keys}"
        )
        val notifyTemplateEnumType = PipelineNotifyTemplateEnum.parse(event.notifyTemplateEnum)
        when {
            notifyTemplateEnumType.isReviewNotifyTemplate() ->
                handleReviewNotify(event, notifyTemplateEnumType)

            notifyTemplateEnumType ==
                PipelineNotifyTemplateEnum.PIPELINE_MANUAL_REVIEW_ATOM_REMINDER_NOTIFY_TEMPLATE -> {
                val variables = event.replacePlaceholders()
                sendNotifyRequest(event.buildNotifyRequest(variables))
            }

            else -> {
                // need to add
            }
        }
    }

    /**
     * 处理审核类通知：包含完成审核检查、生成审核 URL、发送审核通知等逻辑
     */
    private fun handleReviewNotify(
        event: PipelineBuildNotifyEvent,
        notifyTemplateEnumType: PipelineNotifyTemplateEnum
    ) {
        if (event.notifyCompleteCheck) {
            event.completeReviewNotify()
            return
        }
        // 获取流水线渠道信息，用于生成对应渠道的 URL
        val channelCode = getChannelCode(event.projectId, event.pipelineId)
        // 仅人工审核插件和 stage 审核需要跳转到审核页面，其余跳转构建详情页
        val reviewUrl = if (notifyTemplateEnumType.isReviewPageTemplate()) {
            pipelineUrlBean.genBuildReviewUrl(
                projectCode = event.projectId,
                pipelineId = event.pipelineId,
                buildId = event.buildId,
                stageSeq = event.stageSeq,
                taskId = event.taskId,
                needShortUrl = true,
                channelCode = channelCode
            )
        } else {
            pipelineUrlBean.genBuildDetailUrl(
                projectCode = event.projectId,
                pipelineId = event.pipelineId,
                buildId = event.buildId,
                position = event.position,
                stageId = event.stageId,
                needShortUrl = true,
                channelCode = channelCode
            )
        }
        event.sendReviewNotify(
            reviewUrl = reviewUrl,
            reviewAppUrl = pipelineUrlBean.genAppBuildDetailUrl(
                projectCode = event.projectId, pipelineId = event.pipelineId,
                buildId = event.buildId, channelCode = channelCode
            )
        )
    }

    /**
     * 发送审核通知，在发送前补充项目名称和审核 URL 等参数
     */
    private fun PipelineBuildNotifyEvent.sendReviewNotify(reviewUrl: String, reviewAppUrl: String) {
        try {
            val projectName = projectCacheService.getProjectName(projectId) ?: projectId
            if (titleParams["content"].isNullOrBlank()) {
                val buildNum = bodyParams["buildNum"]
                val pipelineName = bodyParams["pipelineName"]
                titleParams["content"] = MessageUtil.getMessageByLocale(
                    BK_BUILD_IN_REVIEW_STATUS,
                    I18nUtil.getDefaultLocaleLanguage(),
                    arrayOf(projectName, "$pipelineName", "$buildNum")
                )
            }
            titleParams["projectName"] = projectName
            bodyParams["reviewUrl"] = reviewUrl
            bodyParams["reviewAppUrl"] = reviewAppUrl
            bodyParams["projectName"] = projectName
            fillCardDisplayParams()
            val variables = replacePlaceholders()
            logger.info(
                "reviewNotifyTrace|hop=process.fillUrl|" +
                    "buildId=$buildId|projectId=$projectId|pipelineId=$pipelineId|" +
                    "template=$notifyTemplateEnum|reviewUrl=$reviewUrl|reviewAppUrl=$reviewAppUrl"
            )
            sendNotifyRequest(buildNotifyRequest(variables))
        } catch (ignored: Exception) {
            logger.warn("[$buildId]|[$source]|PIPELINE_SEND_NOTIFY_FAIL| receivers: $receivers error: $ignored")
        }
    }

    /**
     * 从事件对象构建通知请求。事件上的 callbackData 可能在 MQ 反序列化后丢失，
     * 用事件本体字段回填，保证 notify 侧能组装审核卡片。
     */
    private fun PipelineBuildNotifyEvent.buildNotifyRequest(
        variables: Map<String, String> = emptyMap()
    ): SendNotifyMessageTemplateRequest {
        val resolvedReceivers = resolveReceivers(variables)
        val filledCallback = fillCallbackData().toMutableMap()
        if (variables.isNotEmpty() && !filledCallback["reviewUsers"].isNullOrBlank()) {
            filledCallback["reviewUsers"] = resolvedReceivers.joinToString(",")
        }
        val template = PipelineNotifyTemplateEnum.valueOf(notifyTemplateEnum)
        val sendMarkdown = reviewMarkdownContent(template)
        return SendNotifyMessageTemplateRequest(
            templateCode = template.templateCode,
            receivers = resolvedReceivers,
            cc = resolvedReceivers.toMutableSet(),
            titleParams = titleParams,
            bodyParams = bodyParams,
            notifyType = notifyType,
            markdownContent = sendMarkdown,
            mentionReceivers = mentionReceivers,
            callbackData = filledCallback
        )
    }

    /**
     * 审核卡片只给蓝盾和创作流。其他渠道发 markdown，不挂同意/拒绝按钮，避免回调打到不支持的渠道。
     */
    private fun PipelineBuildNotifyEvent.reviewMarkdownContent(
        template: PipelineNotifyTemplateEnum
    ): Boolean? {
        if (!template.isReviewCardTemplate()) {
            return markdownContent
        }
        val channelCode = getChannelCode(projectId, pipelineId)
        val cardChannel = channelCode == ChannelCode.BS || channelCode == ChannelCode.CREATIVE_STREAM
        if (!cardChannel) {
            logger.info(
                "reviewNotifyTrace|hop=process.markdownChannel|" +
                    "buildId=$buildId|projectId=$projectId|pipelineId=$pipelineId|" +
                    "template=$notifyTemplateEnum|channel=$channelCode"
            )
            return true
        }
        return markdownContent
    }

    /**
     * 给审核卡片补充展示字段。只写空缺，不覆盖 engine 已填的 buildNum / triggerUser / reviewStage。
     */
    private fun PipelineBuildNotifyEvent.fillCardDisplayParams() {
        if (bodyParams["buildNum"].isNullOrBlank()) {
            titleParams["buildNum"]?.takeIf { it.isNotBlank() }?.let { bodyParams["buildNum"] = it }
        }
        if (bodyParams["triggerUser"].isNullOrBlank() && userId.isNotBlank()) {
            bodyParams["triggerUser"] = userId
        }
        if (bodyParams["reviewStage"].isNullOrBlank()) {
            bodyParams["reviewStage"] = if (notifyTemplateEnum.contains("STAGE")) {
                val stageName = bodyParams["stageName"].orEmpty()
                if (stageSeq != null) {
                    "[$stageSeq]${stageName.ifBlank { "Stage审核" }}"
                } else {
                    stageName.ifBlank { "Stage审核" }
                }
            } else {
                "人工审核"
            }
        }
    }

    private fun PipelineBuildNotifyEvent.fillCallbackData(): Map<String, String> {
        val cb = callbackData?.toMutableMap() ?: mutableMapOf()
        val incomingEmpty = cb["projectId"].isNullOrBlank() || cb["buildId"].isNullOrBlank()
        if (cb["projectId"].isNullOrBlank()) cb["projectId"] = projectId
        if (cb["pipelineId"].isNullOrBlank()) cb["pipelineId"] = pipelineId
        if (cb["buildId"].isNullOrBlank()) cb["buildId"] = buildId
        if (cb["stageId"].isNullOrBlank() && !stageId.isNullOrBlank()) cb["stageId"] = stageId.orEmpty()
        if (cb["elementId"].isNullOrBlank() && !taskId.isNullOrBlank()) cb["elementId"] = taskId.orEmpty()
        if (cb["reviewUsers"].isNullOrBlank()) {
            cb["reviewUsers"] = receivers.filter { it.isNotBlank() }.joinToString(",")
        }
        if (cb["hasRequiredParams"].isNullOrBlank()) {
            cb["hasRequiredParams"] = bodyParams["hasRequiredParams"] ?: "false"
        }
        if (cb["suggestRequired"].isNullOrBlank()) {
            cb["suggestRequired"] = bodyParams["suggestRequired"] ?: "false"
        }
        if (cb["reviewParams"].isNullOrBlank() && !bodyParams["reviewParams"].isNullOrBlank()) {
            cb["reviewParams"] = bodyParams["reviewParams"].orEmpty()
        }
        if (cb["reviewType"].isNullOrBlank()) {
            cb["reviewType"] = if (notifyTemplateEnum.contains("STAGE")) "STAGE" else "ATOM"
        }
        if (cb["signature"].isNullOrBlank()) {
            cb["signature"] = if (cb["reviewType"] == "STAGE") {
                ShaUtils.sha256(projectId + buildId + (cb["stageId"] ?: "") + (cb["groupId"] ?: "") + (appSecret ?: ""))
            } else {
                ShaUtils.sha256(projectId + buildId + (cb["elementId"] ?: "") + (appSecret ?: ""))
            }
        }
        logger.info(
            "reviewNotifyTrace|hop=process.fillCallback|" +
                "buildId=$buildId|projectId=$projectId|pipelineId=$pipelineId|" +
                "template=$notifyTemplateEnum|incomingEmpty=$incomingEmpty|" +
                "callback=${JsonUtil.toJson(cb, false)}"
        )
        return cb
    }

    /**
     * 用当前构建的流水线变量替换通知正文。解析失败或变量不存在时保留原文本。
     */
    private fun PipelineBuildNotifyEvent.resolveReceivers(variables: Map<String, String>): MutableSet<String> {
        return receivers.flatMap { receiver ->
            ReviewNotifyPlaceholder.parseText(receiver, variables)
                .split(",", ";", "、", "\n")
        }.map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
    }

    private fun PipelineBuildNotifyEvent.replacePlaceholders(): Map<String, String> {
        val variables = try {
            val buildVars = buildVariableService.getAllVariable(projectId, pipelineId, buildId)
            val stepContext = try {
                pipelineContextService.buildContext(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId,
                    stageId = stageId,
                    containerId = null,
                    taskId = taskId,
                    variables = buildVars
                )
            } catch (ignored: Throwable) {
                logger.warn(
                    "reviewNotifyTrace|hop=process.replaceVar|buildId=$buildId|stepContext=fail",
                    ignored
                )
                emptyMap()
            }
            buildVars + stepContext
        } catch (ignored: Throwable) {
            logger.warn(
                "reviewNotifyTrace|hop=process.replaceVar|buildId=$buildId|variables=fail",
                ignored
            )
            return emptyMap()
        }
        if (variables.isEmpty()) return emptyMap()
        ReviewNotifyPlaceholder.replace(titleParams, variables)
        ReviewNotifyPlaceholder.replace(bodyParams, variables)
        logger.info(
            "reviewNotifyTrace|hop=process.replaceVar|buildId=$buildId|projectId=$projectId|" +
                "varSize=${variables.size}"
        )
        return variables
    }

    /**
     * 发送通知请求
     */
    private fun sendNotifyRequest(request: SendNotifyMessageTemplateRequest) {
        logger.info(
            "reviewNotifyTrace|hop=process.feign|" +
                "template=${request.templateCode}|notifyType=${request.notifyType}|" +
                "receivers=${request.receivers}|markdown=${request.markdownContent}|" +
                "hasCallback=${request.callbackData != null}|" +
                "callback=${JsonUtil.toJson(request.callbackData ?: emptyMap<String, String>(), false)}|" +
                "bodyParams=${JsonUtil.toJson(request.bodyParams ?: emptyMap<String, String>(), false)}"
        )
        client.get(ServiceNotifyMessageTemplateResource::class).sendNotifyMessageByTemplate(request)
    }

    /**
     * 获取流水线的渠道信息
     */
    private fun getChannelCode(projectId: String, pipelineId: String): ChannelCode? {
        return try {
            pipelineRepositoryService.getPipelineInfo(projectId, pipelineId)?.channelCode
        } catch (ignored: Throwable) {
            logger.warn("NOTIFY|GET_CHANNEL|Failed to get channelCode for $projectId/$pipelineId", ignored)
            null
        }
    }

    /**
     * 取消审批单.
     */
    fun PipelineBuildNotifyEvent.completeReviewNotify() {
        try {
            val request = SendNotifyMessageTemplateRequest(
                templateCode = PipelineNotifyTemplateEnum.valueOf(notifyTemplateEnum).templateCode,
                receivers = receivers.toMutableSet(),
                callbackData = callbackData
            )
            client.get(ServiceNotifyMessageTemplateResource::class).completeNotifyMessageByTemplate(request)
        } catch (ignored: Exception) {
            logger.warn("[$buildId]|[$source]|PIPELINE_SEND_FINISH_NOTIFY_FAIL| receivers: $receivers error: $ignored")
        }
    }
}
