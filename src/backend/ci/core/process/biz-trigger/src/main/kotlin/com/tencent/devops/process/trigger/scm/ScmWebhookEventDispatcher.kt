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

import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.service.trace.TraceTag
import com.tencent.devops.process.constant.PacMessageCode
import com.tencent.devops.process.pojo.trigger.PipelineTriggerEvent
import com.tencent.devops.process.pojo.trigger.ScmWebhookEventBody
import com.tencent.devops.process.pojo.trigger.ScmWebhookEventDelta
import com.tencent.devops.process.pojo.webhook.WebhookTriggerRepo
import com.tencent.devops.process.trigger.event.ScmWebhookRequestEvent
import com.tencent.devops.process.trigger.pac.PacWebhookEventSubscriber
import com.tencent.devops.process.trigger.pac.common.Constansts
import com.tencent.devops.process.trigger.scm.listener.WebhookTriggerContext
import com.tencent.devops.process.trigger.scm.listener.WebhookTriggerManager
import com.tencent.devops.repository.pojo.Repository
import com.tencent.devops.repository.pojo.webhook.WebhookDeltaStatus
import com.tencent.devops.scm.api.pojo.repository.svn.SvnScmServerRepository
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.utils.code.svn.SvnUtils
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.time.LocalDateTime

@Service
@Suppress("LongParameterList")
class ScmWebhookEventDispatcher @Autowired constructor(
    private val webhookSubscribers: List<ScmWebhookEventSubscriber>,
    private val scmWebhookParseService: ScmWebhookParseService,
    private val scmWebhookEventService: ScmWebhookEventService,
    private val scmRepositoryQueryService: ScmRepositoryQueryService,
    private val pipelineWebhookService: PipelineWebhookService,
    private val grayService: WebhookGrayService,
    private val gitWebhookUnlockDispatcher: GitWebhookUnlockDispatcher,
    private val webhookTriggerManager: WebhookTriggerManager
) {

    fun handleRequestEvent(event: ScmWebhookRequestEvent) {
        val requestId = MDC.get(TraceTag.BIZID)
        val scmCode = event.scmCode
        val request = event.request
        var webhook: Webhook? = null
        try {
            logger.info("Start to handle webhook request|$scmCode|$requestId")
            // 新hook URL带scmType和providerCode时可跳过查scm配置, 旧URL回退查summary
            val eventProviderCode = event.providerCode
            val eventScmType = event.scmType
            val (providerCode, scmType) = if (eventProviderCode != null && eventScmType != null) {
                eventProviderCode to eventScmType
            } else {
                val summary = scmWebhookParseService.getSummary(scmCode) ?: run {
                    logger.warn("scm config not found|scmCode:$scmCode")
                    return
                }
                summary.providerCode to summary.scmType
            }
            val parsedWebhook = scmWebhookParseService.parse(
                scmCode = scmCode,
                providerCode = providerCode,
                headers = request.headers,
                queryParams = request.queryParams,
                body = request.body
            ) ?: run {
                logger.warn("Unsupported webhook request|scmCode:$scmCode")
                return
            }
            webhook = parsedWebhook
            handleWebhook(
                requestId = requestId,
                event = event,
                scmType = scmType,
                webhook = parsedWebhook
            )
        } catch (ignored: Exception) {
            logger.error("Failed to handle webhook request|scmCode:$scmCode", ignored)
        } finally {
            webhook?.let { unlock(scmCode = scmCode, webhook = it) }
        }
    }

    /**
     * 重放事件, 与webhook请求使用相同的代码库处理流程
     */
    fun handleReplayEvent(
        replayTriggerEvent: PipelineTriggerEvent,
        repository: Repository,
        replayPipelineId: String?
    ) {
        val eventBody = replayTriggerEvent.eventBody as? ScmWebhookEventBody ?: run {
            logger.info("replay webhook event body is empty|${replayTriggerEvent.eventId}")
            return
        }
        val eventDelta = scmWebhookEventService.updateEventDelta(
            triggerEvent = replayTriggerEvent,
            repository = repository,
            eventBody = eventBody
        )
        fireEvent(
            eventId = replayTriggerEvent.eventId!!,
            eventTime = LocalDateTime.now(),
            repository = repository,
            webhook = ScmWebhookDeltaService.merge(webhook = eventBody.webhook, delta = eventDelta.delta),
            replayPipelineId = replayPipelineId,
            eventDelta = eventDelta
        )
    }

    private fun handleWebhook(
        requestId: String,
        event: ScmWebhookRequestEvent,
        scmType: ScmType,
        webhook: Webhook
    ) {
        val targetRepos = getTargetRepos(scmCode = event.scmCode, scmType = scmType, webhook = webhook)
        logger.info(
            "handle webhook|scmCode:${event.scmCode}|repoName:${webhook.repository().fullName}|" +
                    "eventType:${webhook.eventType}|targetRepos:$targetRepos"
        )
        if (targetRepos.isEmpty()) {
            return
        }
        val context = ScmWebhookEventContext(
            requestId = requestId,
            webhook = webhook,
            headers = event.request.headers,
            queryParams = event.request.queryParams,
            requestBody = event.request.body,
            eventTime = event.eventTime
        )
        targetRepos.forEach { targetRepo ->
            try {
                val repository = scmRepositoryQueryService.getCachedRepository(
                    projectId = targetRepo.projectId,
                    repoHashId = targetRepo.repoHashId
                ) ?: run {
                    logger.info("skip repository not found|${targetRepo.projectId}|${targetRepo.repoHashId}")
                    return@forEach
                }
                if (repository.scmCode != event.scmCode) {
                    logger.info(
                        "skip repository with different scmCode|" +
                                "${targetRepo.projectId}|${targetRepo.repoHashId}|${repository.scmCode}"
                    )
                    return@forEach
                }
                val eventDelta = scmWebhookEventService.getEventDelta(repository = repository, context = context)
                val eventId = scmWebhookEventService.saveTriggerEvent(
                    context = context,
                    repository = repository,
                    eventDelta = eventDelta
                )
                fireEvent(
                    eventId = eventId,
                    eventTime = event.eventTime,
                    repository = repository,
                    webhook = if (eventDelta.status == WebhookDeltaStatus.OK) {
                        context.getMergedWebhook()
                    } else {
                        webhook
                    },
                    eventDelta = eventDelta
                )
            } catch (ignored: Exception) {
                logger.warn(
                    "Failed to handle webhook repository|${targetRepo.projectId}|${targetRepo.repoHashId}",
                    ignored
                )
            }
        }
    }

    /**
     * 目标代码库: 开启PAC的代码库, 灰度仓库再加上有触发器关联的代码库
     *
     * PAC代码库的授权身份过期会导致PAC流水线都报错, 授权一般有效, 所以放在最前面获取增量数据
     */
    private fun getTargetRepos(
        scmCode: String,
        scmType: ScmType,
        webhook: Webhook
    ): List<WebhookTriggerRepo> {
        val serverRepo = webhook.repository()
        val targetRepos = linkedSetOf<WebhookTriggerRepo>()
        scmRepositoryQueryService.getPacRepository(externalId = serverRepo.id.toString(), scmType = scmType)?.let {
            targetRepos.add(WebhookTriggerRepo(projectId = it.projectId!!, repoHashId = it.repoHashId!!))
        }
        if (grayService.isGrayRepo(scmCode, serverRepo.fullName)) {
            targetRepos.addAll(
                pipelineWebhookService.getTriggerRepos(
                    name = serverRepo.fullName,
                    repositoryType = scmType,
                    eventType = webhook.eventType,
                    compatibilityRepoNames = getCompatibilityRepoNames(webhook)
                )
            )
        }
        return targetRepos.toList()
    }

    /**
     * svn代码库关联时可能使用的是项目名, 与仓库名不一致时需要兼容
     */
    private fun getCompatibilityRepoNames(webhook: Webhook): Set<String> {
        val serverRepo = webhook.repository() as? SvnScmServerRepository ?: return emptySet()
        val svnProjectName = try {
            SvnUtils.getSvnProjectName(serverRepo.httpUrl)
        } catch (ignored: Exception) {
            logger.warn("fail to get svn project name|${serverRepo.httpUrl}", ignored)
            return emptySet()
        }
        return if (svnProjectName != serverRepo.fullName) setOf(svnProjectName) else emptySet()
    }

    private fun unlock(scmCode: String, webhook: Webhook) {
        try {
            gitWebhookUnlockDispatcher.dispatchUnlockHookLockEvent(scmCode = scmCode, webhook = webhook)
        } catch (ignored: Exception) {
            logger.warn("Failed to unlock webhook|$scmCode|${webhook.eventType}", ignored)
        }
    }

    /**
     * 触发webhook事件
     * @param eventId 事件ID
     * @param repository 关联仓库
     * @param webhook 合并增量数据后的webhook, 代码库授权获取不到增量数据时为本地解析的webhook
     * @param eventDelta 当前代码库的增量结果
     * @param replayPipelineId 指定流水线回放
     */
    private fun fireEvent(
        eventId: Long,
        eventTime: LocalDateTime?,
        repository: Repository,
        webhook: Webhook,
        eventDelta: ScmWebhookEventDelta,
        replayPipelineId: String? = null
    ) {
        webhookSubscribers.forEach { subscriber ->
            try {
                if (skipPacSubscriber(subscriber, repository, eventId, eventDelta)) {
                    return@forEach
                }
                subscriber.onEvent(
                    eventId = eventId,
                    eventTime = eventTime,
                    repository = repository,
                    webhook = webhook,
                    replayPipelineId = replayPipelineId
                )
            } catch (ignored: Exception) {
                logger.error(
                    "Failed to fire event|${repository.projectId}|${repository.repoHashId}|${webhook.eventType}",
                    ignored
                )
            }
        }
    }

    /**
     * PAC 依赖增量数据中的变更文件和默认分支，增量获取失败时 PAC 流程直接失败
     */
    private fun skipPacSubscriber(
        subscriber: ScmWebhookEventSubscriber,
        repository: Repository,
        eventId: Long,
        eventDelta: ScmWebhookEventDelta
    ): Boolean {
        if (subscriber !is PacWebhookEventSubscriber || repository.enablePac != true) {
            return false
        }
        if (eventDelta.status == WebhookDeltaStatus.OK) {
            return false
        }
        val projectId = repository.projectId ?: return true
        logger.warn(
            "skip pac webhook subscriber, fetch webhook delta failed|$projectId|${repository.repoHashId}|" +
                    "${eventDelta.status}|${eventDelta.message}"
        )
        webhookTriggerManager.fireError(
            context = WebhookTriggerContext(
                projectId = projectId,
                pipelineId = Constansts.ciFileDirectoryName,
                eventId = eventId
            ),
            exception = ErrorCodeException(
                errorCode = PacMessageCode.ERROR_PAC_WEBHOOK_DELTA_FAILED,
                params = arrayOf(eventDelta.message ?: eventDelta.status.name)
            )
        )
        return true
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ScmWebhookEventDispatcher::class.java)
    }
}
