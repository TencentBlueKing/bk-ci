package com.tencent.devops.process.trigger.scm

import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.process.pojo.trigger.PipelineTriggerEvent
import com.tencent.devops.process.pojo.trigger.ScmWebhookEventBody
import com.tencent.devops.process.pojo.trigger.ScmWebhookEventDelta
import com.tencent.devops.process.trigger.PipelineTriggerEventService
import com.tencent.devops.process.trigger.scm.handler.ScmHookHandlerManager
import com.tencent.devops.repository.pojo.Repository
import com.tencent.devops.repository.pojo.credential.AuthRepository
import com.tencent.devops.repository.pojo.credential.IAuthCred
import com.tencent.devops.repository.pojo.webhook.WebhookDeltaResult
import com.tencent.devops.repository.pojo.webhook.WebhookDeltaStatus
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.api.pojo.webhook.WebhookDelta
import com.tencent.devops.scm.api.pojo.webhook.WebhookDeltaRequest
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime

/**
 * 代码库webhook事件处理, 获取代码库的增量数据并保存触发事件
 *
 * 事件体保存本地解析的webhook, 增量数据单独保存到EVENT_DELTA, 触发流水线时再合并
 */
@Service
class ScmWebhookEventService(
    private val scmWebhookDeltaService: ScmWebhookDeltaService,
    private val pipelineTriggerEventService: PipelineTriggerEventService,
    private val scmHookHandlerManager: ScmHookHandlerManager
) {

    /**
     * 使用已保存事件中本地解析的webhook重新获取增量数据, 并覆盖事件的增量数据
     *
     * 重放时事件体和原始请求体已保存, 只需要更新增量数据
     */
    fun updateEventDelta(
        triggerEvent: PipelineTriggerEvent,
        repository: Repository,
        eventBody: ScmWebhookEventBody
    ): ScmWebhookEventDelta {
        val context = ScmWebhookEventContext(
            requestId = triggerEvent.requestId,
            webhook = eventBody.webhook,
            headers = eventBody.headers,
            queryParams = eventBody.queryParams,
            eventTime = LocalDateTime.now()
        )
        val eventDelta = getEventDelta(repository = repository, context = context)
        pipelineTriggerEventService.updateEventDelta(
            projectId = repository.projectId!!,
            eventId = triggerEvent.eventId!!,
            eventDelta = eventDelta
        )
        return eventDelta
    }

    /**
     * 同一事件只用一个授权完整获取增量数据, 其他授权只校验能否访问代码库, 相同授权的结果复用
     */
    fun getEventDelta(repository: Repository, context: ScmWebhookEventContext): ScmWebhookEventDelta {
        val projectId = repository.projectId!!
        val repoHashId = repository.repoHashId!!
        val auth = AuthRepository(repository).auth
        val result = context.authResults[auth] ?: run {
            val deltaResult = if (context.fetched) {
                scmWebhookDeltaService.verify(
                    projectId = projectId,
                    repoHashId = repoHashId,
                    request = context.deltaRequest
                )
            } else {
                scmWebhookDeltaService.fetchDelta(
                    projectId = projectId,
                    repoHashId = repoHashId,
                    request = context.deltaRequest
                ).also {
                    if (it.status == WebhookDeltaStatus.OK) {
                        context.fetched = true
                        context.delta = it.delta
                    }
                }
            }
            if (deltaResult.status.cacheable()) {
                context.authResults[auth] = deltaResult
            }
            deltaResult
        }
        val status = result.status
        logger.info("webhook delta status|$projectId|$repoHashId|$status|${result.message}")
        return ScmWebhookEventDelta(
            status = status,
            delta = if (status == WebhookDeltaStatus.OK) context.delta else null,
            message = result.message
        )
    }

    /**
     * 保存触发事件, 同一请求已保存过时更新事件体和增量数据
     */
    fun saveTriggerEvent(
        context: ScmWebhookEventContext,
        repository: Repository,
        eventDelta: ScmWebhookEventDelta
    ): Long {
        val projectId = repository.projectId!!
        val repoHashId = repository.repoHashId!!
        val webhook = context.webhook
        val eventBody = ScmWebhookEventBody(
            headers = context.headers,
            queryParams = context.queryParams,
            webhook = webhook
        )
        val existEventId = pipelineTriggerEventService.getEventIdOrNull(
            projectId = projectId,
            requestId = context.requestId,
            eventSource = repoHashId
        )
        if (existEventId != null) {
            pipelineTriggerEventService.updateEventBody(
                projectId = projectId,
                eventId = existEventId,
                eventBody = eventBody,
                requestBody = context.requestBody,
                eventDelta = eventDelta
            )
            return existEventId
        }
        val newEventId = pipelineTriggerEventService.getEventId()
        val triggerEvent = PipelineTriggerEvent(
            projectId = projectId,
            eventId = newEventId,
            triggerType = repository.getScmType().name,
            eventSource = repoHashId,
            eventType = webhook.eventType,
            triggerUser = webhook.userName,
            eventDesc = scmHookHandlerManager.getEventDesc(webhook).toJsonStr(),
            requestId = context.requestId,
            createTime = context.eventTime ?: LocalDateTime.now(),
            eventBody = eventBody,
            eventSubject = scmHookHandlerManager.getEventSubject(webhook),
            requestBody = context.requestBody,
            eventDelta = eventDelta
        )
        pipelineTriggerEventService.saveTriggerEvent(triggerEvent = triggerEvent)
        return newEventId
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ScmWebhookEventService::class.java)
    }
}

/**
 * 单次webhook事件的处理上下文, 只获取一次增量数据, 授权校验结果按授权身份缓存, 临时故障不缓存
 */
class ScmWebhookEventContext(
    val requestId: String,
    val webhook: Webhook,
    val headers: Map<String, String>?,
    val queryParams: Map<String, String>?,
    val requestBody: String? = null,
    val eventTime: LocalDateTime?
) {
    val deltaRequest = WebhookDeltaRequest.from(webhook)
    var fetched = false
    var delta: WebhookDelta? = null
    val authResults = mutableMapOf<IAuthCred, WebhookDeltaResult>()
    private var mergedWebhook: Webhook? = null

    /**
     * 获取合并增量数据后的webhook, 同一请求的代码库共用一份增量数据, 只合并一次
     *
     * 合并会修改入参, 在拷贝上合并, 原始webhook用于保存触发事件和没有权限的代码库
     */
    fun getMergedWebhook(): Webhook {
        val currentDelta = delta ?: return webhook
        return mergedWebhook ?: ScmWebhookDeltaService.merge(
            webhook = JsonUtil.to(JsonUtil.toJson(webhook, false), Webhook::class.java),
            delta = currentDelta
        ).also { mergedWebhook = it }
    }
}
