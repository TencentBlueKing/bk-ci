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

package com.tencent.devops.process.trigger.scm

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.api.util.Watcher
import com.tencent.devops.common.api.util.timestampmilli
import com.tencent.devops.common.event.dispatcher.SampleEventDispatcher
import com.tencent.devops.common.pipeline.container.TriggerContainer
import com.tencent.devops.common.pipeline.enums.StartType
import com.tencent.devops.common.pipeline.enums.VersionStatus
import com.tencent.devops.common.pipeline.pojo.BuildParameters
import com.tencent.devops.common.pipeline.pojo.element.trigger.WebHookTriggerElement
import com.tencent.devops.common.pipeline.utils.PIPELINE_PAC_REPO_HASH_ID
import com.tencent.devops.common.redis.concurrent.SimpleRateLimiter
import com.tencent.devops.common.service.utils.LogUtils
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.TRIGGER_CONDITION_NOT_MATCH
import com.tencent.devops.process.api.service.ServiceWebhookBuildResource
import com.tencent.devops.process.constant.MeasureConstant
import com.tencent.devops.process.constant.PacMessageCode
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.engine.compatibility.BuildParametersCompatibilityTransformer
import com.tencent.devops.process.engine.pojo.PipelineInfo
import com.tencent.devops.process.engine.service.PipelineRepositoryService
import com.tencent.devops.process.pojo.pipeline.PipelineResourceVersion
import com.tencent.devops.process.pojo.pipeline.PipelineYamlVersion
import com.tencent.devops.process.pojo.trigger.PipelineTriggerFailedMatchElement
import com.tencent.devops.process.pojo.trigger.PipelineTriggerReason
import com.tencent.devops.process.pojo.trigger.ScmWebhookEventBody
import com.tencent.devops.process.pojo.trigger.ScmWebhookEventDelta
import com.tencent.devops.process.pojo.webhook.WebhookStartPipelineRequest
import com.tencent.devops.process.service.pipeline.PipelineYamlVersionResolver
import com.tencent.devops.process.trigger.CreateStreamTriggerSupportService
import com.tencent.devops.process.trigger.PipelineTriggerEventService
import com.tencent.devops.process.trigger.PipelineTriggerMeasureService
import com.tencent.devops.process.trigger.TriggerProcessClient
import com.tencent.devops.process.trigger.enums.MatchStatus
import com.tencent.devops.process.trigger.event.PipelineYamlFileEvent
import com.tencent.devops.process.trigger.event.ScmWebhookTriggerEvent
import com.tencent.devops.process.trigger.pojo.WebhookTriggerResult
import com.tencent.devops.process.trigger.scm.listener.WebhookTriggerContext
import com.tencent.devops.process.trigger.scm.listener.WebhookTriggerManager
import com.tencent.devops.repository.pojo.Repository
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import io.micrometer.core.instrument.Tags
import jakarta.ws.rs.core.Response
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.time.LocalDateTime

@Service
class ScmWebhookTriggerBuildService @Autowired constructor(
    private val pipelineRepositoryService: PipelineRepositoryService,
    private val webhookTriggerManager: WebhookTriggerManager,
    private val scmWebhookTriggerMatcher: ScmWebhookTriggerMatcher,
    private val pipelineYamlVersionResolver: PipelineYamlVersionResolver,
    private val pipelineTriggerEventService: PipelineTriggerEventService,
    private val pipelineTriggerMeasureService: PipelineTriggerMeasureService,
    private val triggerProcessClient: TriggerProcessClient,
    private val simpleRateLimiter: SimpleRateLimiter,
    private val sampleEventDispatcher: SampleEventDispatcher,
    private val creativeStreamTriggerSupportService: CreateStreamTriggerSupportService,
    private val buildParamCompatibilityTransformer: BuildParametersCompatibilityTransformer
) {
    @Value("\${scm.webhook.trigger.max-count:$SCM_WEBHOOK_TRIGGER_MAX_COUNT_DEFAULT}")
    private val scmWebhookTriggerMaxCount: Int = SCM_WEBHOOK_TRIGGER_MAX_COUNT_DEFAULT

    fun trigger(event: ScmWebhookTriggerEvent) {
        // 同一个项目,最大处理并发数
        val lockKey = "ScmWebhookRateLimit:${event.projectId}"
        var acquire = false
        try {
            acquire = simpleRateLimiter.acquire(
                scmWebhookTriggerMaxCount, lockKey = lockKey
            )
            if (!acquire) {
                logger.info("scm webhook trigger acquire rate limit|$lockKey")
                event.retry()
                return
            }
            with(event) {
                logger.info(
                    "start to trigger pipeline|$eventId|$projectId|$pipelineId|$version|${repository.repoHashId}"
                )
                triggerByEvent(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    version = version,
                    eventId = eventId,
                    repository = repository,
                    eventTime = eventTime
                )
            }
        } finally {
            if (acquire) {
                simpleRateLimiter.release(lockKey = lockKey)
            }
        }
    }

    /**
     * 读取触发事件中本地解析的webhook, 合并增量数据后触发流水线
     */
    fun triggerByEvent(
        projectId: String,
        pipelineId: String,
        version: Int?,
        eventId: Long,
        repository: Repository,
        eventTime: LocalDateTime?
    ): WebhookTriggerResult {
        val triggerEvent = pipelineTriggerEventService.getTriggerEventWithoutRequestBody(
            projectId = projectId, eventId = eventId
        ) ?: run {
            logger.info("trigger event not found|$eventId")
            return WebhookTriggerResult()
        }
        val eventBody = triggerEvent.eventBody as? ScmWebhookEventBody ?: run {
            logger.info("webhook event body is empty|$eventId")
            return WebhookTriggerResult()
        }
        val eventDelta = triggerEvent.eventDelta as? ScmWebhookEventDelta
        return trigger(
            projectId = projectId,
            pipelineId = pipelineId,
            version = version,
            eventId = eventId,
            repository = repository,
            webhook = ScmWebhookDeltaService.merge(webhook = eventBody.webhook, delta = eventDelta?.delta),
            eventTime = eventTime
        )
    }

    private fun ScmWebhookTriggerEvent.retry() {
        logger.info("ENGINE|$eventId|$projectId|$pipelineId|RETRY_TO_WEBHOOK_TRIGGER")
        this.delayMills = DEFAULT_DELAY
        sampleEventDispatcher.dispatch(this)
    }

    @Suppress("CyclomaticComplexMethod")
    fun trigger(
        projectId: String,
        pipelineId: String,
        version: Int?,
        eventId: Long,
        repository: Repository,
        webhook: Webhook,
        eventTime: LocalDateTime? = null,
        isYaml: Boolean = false
    ): WebhookTriggerResult {
        val context = WebhookTriggerContext(projectId = projectId, pipelineId = pipelineId, eventId = eventId)
        var status = PipelineTriggerReason.TRIGGER_SUCCESS
        val watcher = Watcher("new WebhookTrigger|$projectId|$pipelineId|$version|${repository.repoHashId}")
        try {
            watcher.start("get pipeline info")
            val pipelineInfo =
                pipelineRepositoryService.getPipelineInfo(projectId, pipelineId) ?: throw ErrorCodeException(
                    errorCode = ProcessMessageCode.ERROR_PIPELINE_NOT_EXISTS,
                    params = arrayOf(pipelineId)
                )
            context.pipelineInfo = pipelineInfo

            watcher.start("get pipeline resource version")
            val resource = pipelineRepositoryService.getPipelineResourceVersion(projectId, pipelineId, version)
                ?: throw ErrorCodeException(
                    statusCode = Response.Status.NOT_FOUND.statusCode,
                    errorCode = ProcessMessageCode.ERROR_PIPELINE_MODEL_NOT_EXISTS
                )
            val model = resource.model

            val container = model.stages[0].containers[0] as TriggerContainer
            // 解析变量，兼容代码库分支等级联参数
            val variables = pipelineRepositoryService.getTriggerParams(container).toMutableMap()
            if (repository.enablePac == true) {
                variables[PIPELINE_PAC_REPO_HASH_ID] = repository.repoHashId!!
            }
            val failedMatchElements = mutableListOf<PipelineTriggerFailedMatchElement>()
            watcher.start("match element")
            container.elements.filterIsInstance<WebHookTriggerElement>().forEach elements@{ element ->
                if (!element.elementEnabled()) {
                    return@elements
                }
                val atomResponse = scmWebhookTriggerMatcher.matches(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    repository = repository,
                    webhook = webhook,
                    variables = variables,
                    element = element,
                    eventId = eventId
                )
                when (atomResponse.matchStatus) {
                    MatchStatus.SKIP -> return@elements

                    MatchStatus.CONDITION_NOT_MATCH -> {
                        failedMatchElements.add(
                            PipelineTriggerFailedMatchElement(
                                elementId = element.id,
                                elementName = element.name,
                                elementAtomCode = element.getAtomCode(),
                                reasonMsg = atomResponse.failedReason ?: I18Variable(
                                    code = TRIGGER_CONDITION_NOT_MATCH
                                ).toJsonStr()
                            )
                        )
                    }

                    MatchStatus.SUCCESS -> {
                        watcher.start("start pipeline")
                        startPipeline(
                            context = context,
                            pipelineInfo = pipelineInfo,
                            resource = resource,
                            startParams = atomResponse.outputVars
                        )
                        return context.toTriggerResult()
                    }
                }
            }
            if (failedMatchElements.isNotEmpty()) {
                watcher.start("match failed")
                status = PipelineTriggerReason.TRIGGER_NOT_MATCH
                context.failedMatchElements = failedMatchElements
                webhookTriggerManager.fireMatchFailed(context)
            }
        } catch (ignored: Exception) {
            status = PipelineTriggerReason.TRIGGER_FAILED
            logger.error(
                "Failed to trigger by webhook|$eventId|$projectId|$pipelineId|${repository.repoHashId}",
                ignored
            )
            webhookTriggerManager.fireError(context, ignored)
        } finally {
            LogUtils.printCostTimeWE(watcher)
            eventTime?.let {
                val timeConsumingMills = System.currentTimeMillis() - it.timestampmilli()
                pipelineTriggerMeasureService.recordTaskExecutionTime(
                    name = MeasureConstant.PIPELINE_SCM_WEBHOOK_EXECUTE_TIME,
                    tags = Tags.of(MeasureConstant.TAG_SCM_WEBHOOK_TRIGGER_STATUS, status.name)
                        .and(MeasureConstant.TAG_SCM_WEBHOOK_TRIGGER_YAML, isYaml.toString())
                        .and(MeasureConstant.TAG_SCM_WEBHOOK_TRIGGER_OLD, "false")
                        .and(MeasureConstant.TAG_SCM_WEBHOOK_SCM_CODE, repository.scmCode)
                        .toList(),
                    timeConsumingMills = timeConsumingMills
                )
            }
        }
        return context.toTriggerResult()
    }

    /**
     * @param pipelineYamlVersion 调用方已解析的触发版本,为空时按事件解析
     */
    fun yamlTrigger(event: PipelineYamlFileEvent, pipelineYamlVersion: PipelineYamlVersion? = null) {
        with(event) {
            val context = WebhookTriggerContext(
                projectId = projectId,
                pipelineId = filePath,
                eventId = eventId
            )
            try {
                logger.info(
                    "[PAC_PIPELINE]|Start to trigger yaml pipeline|$eventId|$projectId|$repoHashId|" +
                        "$filePath|$ref|$blobId"
                )
                val triggerEvent = pipelineTriggerEventService.getTriggerEventWithoutRequestBody(
                    projectId = projectId, eventId = eventId
                ) ?: throw ErrorCodeException(
                    errorCode = ProcessMessageCode.ERROR_TRIGGER_EVENT_NOT_FOUND,
                    params = arrayOf(eventId.toString())
                )
                val eventBody = triggerEvent.eventBody as? ScmWebhookEventBody ?: throw ErrorCodeException(
                    errorCode = ProcessMessageCode.ERROR_TRIGGER_EVENT_BODY_NOT_FOUND,
                    params = arrayOf(eventId.toString())
                )
                val eventDelta = triggerEvent.eventDelta as? ScmWebhookEventDelta
                val triggerVersion = pipelineYamlVersion ?: pipelineYamlVersionResolver.getPipelineYamlVersion(
                    projectId = projectId,
                    repoHashId = repoHashId,
                    filePath = filePath,
                    ref = ref,
                    blobId = blobId!!,
                    defaultBranch = defaultBranch
                ) ?: throw ErrorCodeException(
                    errorCode = PacMessageCode.ERROR_NOT_FOUND_PIPELINE_VERSION_EXISTS_BY_BRANCH,
                    params = arrayOf(ref)
                )
                logger.info(
                    "[PAC_PIPELINE]|find yaml pipeline trigger version|$eventId|" +
                        "$projectId|$repoHashId|$filePath|$ref|$blobId|" +
                        "${triggerVersion.pipelineId}|${triggerVersion.version}"
                )
                trigger(
                    projectId = projectId,
                    pipelineId = triggerVersion.pipelineId,
                    version = triggerVersion.version,
                    eventId = eventId,
                    repository = repository,
                    webhook = ScmWebhookDeltaService.merge(webhook = eventBody.webhook, delta = eventDelta?.delta),
                    eventTime = eventTime,
                    isYaml = true
                )
            } catch (ignored: Exception) {
                logger.error(
                    "[PAC_PIPELINE]|Failed to trigger yaml pipeline|$eventId|" +
                        "$projectId|$repoHashId|$filePath|$ref|$blobId",
                    ignored
                )
                webhookTriggerManager.fireError(context, ignored)
            }
        }
    }

    private fun startPipeline(
        context: WebhookTriggerContext,
        pipelineInfo: PipelineInfo,
        resource: PipelineResourceVersion,
        startParams: Map<String, Any>
    ) {
        val startEpoch = System.currentTimeMillis()
        if (pipelineInfo.locked == true) {
            throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_PIPELINE_LOCK)
        }
        // 代码库触发支持仅有分支版本的情况，如果仅有草稿需要在这里拦截
        if (pipelineInfo.latestVersionStatus == VersionStatus.COMMITTING) throw ErrorCodeException(
            errorCode = ProcessMessageCode.ERROR_NO_RELEASE_PIPELINE_VERSION
        )
        val (projectId, pipelineId) = pipelineInfo.projectId to pipelineInfo.pipelineId
        val userId = pipelineRepositoryService.getPipelineOauthUser(
            projectId = projectId,
            pipelineId = pipelineId
        ) ?: pipelineInfo.lastModifyUser
        val externalWebhookStartParams = creativeStreamTriggerSupportService.externalWebhookStartParams(
            pipelineInfo = pipelineInfo,
            userId = userId
        ).mapValues { BuildParameters(key = it.key, value = it.value) }
        val buildId = triggerProcessClient.call(projectId, ServiceWebhookBuildResource::class) {
            it.webhookStartPipeline(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                // 旧版 process 的 pipelineInfo、pipelineParamMap、channelCode、resource 为必填，
                // 滚动发布期间需同时传，所有 process 升级后再只传 version 和 startParams
                request = WebhookStartPipelineRequest(
                    pipelineInfo = pipelineInfo,
                    startType = StartType.WEB_HOOK,
                    pipelineParamMap = buildParamCompatibilityTransformer.parseStartParams(
                        userId = userId,
                        projectId = projectId,
                        pipelineId = pipelineId,
                        paramProperties = resource.model.getTriggerContainer().params,
                        startParams = startParams
                    ).apply {
                        putAll(externalWebhookStartParams)
                    },
                    channelCode = pipelineInfo.channelCode,
                    resource = resource,
                    signPipelineVersion = resource.version,
                    frequencyLimit = false,
                    version = resource.version,
                    startParams = startParams
                )
            ).data
        }
        logger.info(
            "success to trigger by webhook|${context.eventId}|$projectId|$pipelineId|${resource.version}"
        )
        context.buildId = buildId
        context.startParams = startParams
        webhookTriggerManager.fireBuildSuccess(context = context)
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ScmWebhookTriggerBuildService::class.java)
        private const val SCM_WEBHOOK_TRIGGER_MAX_COUNT_DEFAULT = 100
        private const val DEFAULT_DELAY = 1000
    }
}
