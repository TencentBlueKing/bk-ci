package com.tencent.devops.process.trigger.scm

import com.tencent.devops.common.client.Client
import com.tencent.devops.common.webhook.pojo.WebhookRequest
import com.tencent.devops.process.pojo.trigger.PipelineTriggerEvent
import com.tencent.devops.process.trigger.dao.PipelineTriggerEventDao
import com.tencent.devops.process.trigger.event.ReplayWebhookEvent
import com.tencent.devops.repository.api.ServiceRepositoryWebhookResource
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * 代码库触发事件异步重放，pipelineId 为空时重放事件下的全部流水线
 */
@Service
class ScmWebhookReplayService(
    private val client: Client,
    private val dslContext: DSLContext,
    private val pipelineTriggerEventDao: PipelineTriggerEventDao,
    private val grayService: WebhookGrayService,
    private val scmRepositoryQueryService: ScmRepositoryQueryService,
    private val scmWebhookEventFactory: ScmWebhookEventFactory,
    private val scmWebhookEventDispatcher: ScmWebhookEventDispatcher,
    private val pipelineBuildWebhookMatchService: PipelineBuildWebhookMatchService
) {

    fun replay(replayEvent: ReplayWebhookEvent) {
        with(replayEvent) {
            val triggerEvent = pipelineTriggerEventDao.getTriggerEventWithoutRequestBody(
                dslContext = dslContext,
                projectId = projectId,
                eventId = eventId
            ) ?: run {
                logger.info("replay trigger event not found|$eventId")
                return
            }
            val repository = triggerEvent.eventSource?.let {
                scmRepositoryQueryService.getRepository(
                    projectId = projectId,
                    repoHashId = it
                )
            } ?: return
            // 与 ScmWebhookRequestService 一致: 灰度仓库走新流程; 仅PAC开启时新流程处理yaml, 旧流程重放传统流水线
            val grayRepo = grayService.isGrayRepo(repository.scmCode, repository.projectName)
            val pacRepo = repository.enablePac == true
            if (grayRepo) {
                logger.info("The current replay event will execute the new trigger logic")
                scmWebhookEventDispatcher.handleReplayEvent(
                    replayTriggerEvent = triggerEvent,
                    repository = repository,
                    replayPipelineId = pipelineId
                )
            } else {
                if (pacRepo) {
                    logger.info("The current replay event will execute the pac trigger logic")
                    scmWebhookEventDispatcher.handleReplayEvent(
                        replayTriggerEvent = triggerEvent,
                        repository = repository,
                        replayPipelineId = pipelineId
                    )
                }
                replayOldRepo(replayEvent = replayEvent, triggerEvent = triggerEvent)
            }
        }
    }

    private fun replayOldRepo(replayEvent: ReplayWebhookEvent, triggerEvent: PipelineTriggerEvent) {
        val replayScmType = replayEvent.scmType ?: run {
            logger.warn("replay event scmType is empty|${replayEvent.eventId}")
            return
        }
        val webhookRequest = client.get(ServiceRepositoryWebhookResource::class).getWebhookRequest(
            requestId = triggerEvent.requestId
        ).data ?: run {
            logger.info("replay webhook request not found|${replayEvent.replayRequestId}")
            return
        }
        val request = WebhookRequest(
            headers = webhookRequest.requestHeader,
            body = webhookRequest.requestBody
        )
        val event = scmWebhookEventFactory.parseEvent(scmType = replayScmType, request = request) ?: run {
            logger.warn("Failed to parse webhook event")
            return
        }
        val matcher = scmWebhookEventFactory.createScmWebHookMatcher(scmType = replayScmType, event = event)
        pipelineBuildWebhookMatchService.replay(
            replayEvent = replayEvent,
            triggerEvent = triggerEvent,
            matcher = matcher
        )
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ScmWebhookReplayService::class.java)
    }
}
