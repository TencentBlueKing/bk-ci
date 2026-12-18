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
 *
 */

package com.tencent.devops.process.trigger.scm

import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.event.dispatcher.SampleEventDispatcher
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.service.trace.TraceTag
import com.tencent.devops.common.webhook.pojo.WebhookRequest
import com.tencent.devops.common.webhook.pojo.code.github.GithubCheckRunEvent
import com.tencent.devops.process.api.service.ServiceBuildResource
import com.tencent.devops.process.engine.dao.PipelineInfoDao
import com.tencent.devops.process.trigger.event.ScmWebhookRequestEvent
import com.tencent.devops.repository.api.ServiceRepositoryWebhookResource
import com.tencent.devops.repository.pojo.RepositoryWebhookRequest
import com.tencent.devops.scm.api.enums.ScmProviderCodes
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import org.springframework.stereotype.Service
import java.time.LocalDateTime

@Service
class ScmWebhookRequestService(
    private val client: Client,
    private val scmWebhookEventFactory: ScmWebhookEventFactory,
    private val pipelineBuildWebhookMatchService: PipelineBuildWebhookMatchService,
    private val dslContext: DSLContext,
    private val grayService: WebhookGrayService,
    private val simpleDispatcher: SampleEventDispatcher,
    private val webhookGrayCompareService: WebhookGrayCompareService,
    private val pipelineInfoDao: PipelineInfoDao
) {

    companion object {
        private val logger = LoggerFactory.getLogger(ScmWebhookRequestService::class.java)
    }

    fun handleRequest(scmType: ScmType, request: WebhookRequest) {
        val event = scmWebhookEventFactory.parseEvent(scmType = scmType, request = request) ?: run {
            logger.warn("Failed to parse webhook event")
            return
        }
        if (event is GithubCheckRunEvent) {
            githubRetry(event)
            return
        }
        val matcher = scmWebhookEventFactory.createScmWebHookMatcher(scmType = scmType, event = event)
        val eventTime = LocalDateTime.now()
        val requestId = MDC.get(TraceTag.BIZID)
        val repositoryWebhookRequest = RepositoryWebhookRequest(
            requestId = requestId,
            externalId = matcher.getExternalId(),
            eventType = matcher.getEventType().name,
            triggerUser = matcher.getUsername(),
            eventMessage = matcher.getMessage()?.let {
                if (it.length >= 128) {
                    it.substring(0, 128)
                } else {
                    it
                }
            } ?: "",
            repositoryType = scmType.name,
            requestHeader = request.headers,
            requestParam = request.queryParams,
            requestBody = request.body,
            createTime = eventTime
        )
        val repoName = matcher.getRepoName()
        // 如果整个仓库都开启灰度，则全部走新逻辑
        val grayRepo = grayService.isGrayRepo(scmType.name, repoName)
        // 如果pac开启灰度,也走新逻辑,会在新逻辑中判断旧的触发会不会运行
        val pacGrayRepo = grayService.isPacGrayRepo(scmType, matcher.getExternalId())
        try {
            // 整仓灰度的请求由新逻辑保存到触发事件的原始请求体, 只开启PAC灰度的仓库, 老逻辑的流水线仍需要这份请求
            // @see com.tencent.devops.process.trigger.scm.ScmWebhookEventDispatcher.handleRequestEvent
            if (!grayRepo) {
                client.get(ServiceRepositoryWebhookResource::class).saveWebhookRequest(
                    repositoryWebhookRequest = repositoryWebhookRequest
                ).data!!
            }
        } catch (ignored: Throwable) {
            // 日志保存异常,不影响正常触发
            logger.warn("Failed to save webhook request", ignored)
        }
        if (scmType == ScmType.CODE_GIT || scmType == ScmType.CODE_TGIT) {
            if (!matcher.preMatch().isMatch) {
                logger.info("skip compare webhook|preMatch is false")
            } else {
                webhookGrayCompareService.asyncCompareWebhook(
                    scmType = scmType,
                    request = request,
                    matcher = matcher
                )
            }
        }
        if (grayRepo) {
            handleGrayRequest(
                scmType = scmType,
                repoName = repoName,
                request = request,
                eventTime = eventTime
            )
        } else {
            if (pacGrayRepo) {
                handleGrayRequest(
                    scmType = scmType,
                    repoName = repoName,
                    request = request,
                    eventTime = eventTime
                )
            }
            pipelineBuildWebhookMatchService.trigger(
                scmType = scmType,
                matcher = matcher,
                requestId = requestId,
                eventTime = eventTime
            )
        }
    }

    private fun githubRetry(event: GithubCheckRunEvent) {
        if (event.action != "rerequested") {
            logger.info("Unsupported check run action:${event.action}")
            return
        }
        if (event.checkRun.externalId == null) {
            logger.info("github check run externalId is empty")
            return
        }
        val buildInfo = event.checkRun.externalId!!.split("_")
        if (buildInfo.size < 4) {
            logger.info("the buildInfo of github check run is error")
            return
        }
        val (userId, projectId, pipelineId, buildId) = buildInfo
        val channelCode = pipelineInfoDao.getPipelineInfo(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            delete = null
        )?.channel?.let { ChannelCode.valueOf(it) } ?: ChannelCode.getRequestChannelCode()
        client.get(ServiceBuildResource::class).retry(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            channelCode = channelCode
        )
    }

    /**
     * 处理灰度请求, 历史入口已有scmType, 按类型映射providerCode, 消费侧可跳过查scm配置
     */
    private fun handleGrayRequest(
        scmType: ScmType,
        repoName: String,
        request: WebhookRequest,
        eventTime: LocalDateTime
    ) {
        val scmCode = scmType.name
        logger.info("The scm hook is gray, repoName: $repoName, scmType: $scmCode")
        val headers = request.headers
        val queryParams = mutableMapOf<String, String>()
        request.queryParams?.let {
            queryParams.putAll(request.queryParams!!)
        }
        simpleDispatcher.dispatch(
            ScmWebhookRequestEvent(
                scmCode = scmCode,
                request = WebhookRequest(
                    headers = headers,
                    queryParams = queryParams,
                    body = request.body
                ),
                providerCode = getProviderCode(scmType),
                scmType = scmType,
                eventTime = eventTime
            )
        )
    }

    /**
     * 历史代码源类型与providerCode的固定映射, 解析器按ScmProviderCodes.name匹配
     */
    private fun getProviderCode(scmType: ScmType): String? {
        return when (scmType) {
            ScmType.CODE_GIT, ScmType.CODE_TGIT -> ScmProviderCodes.TGIT.name
            ScmType.CODE_SVN -> ScmProviderCodes.TSVN.name
            ScmType.GITHUB -> ScmProviderCodes.GITHUB.name
            ScmType.CODE_GITLAB -> ScmProviderCodes.GITLAB.name
            else -> null
        }
    }
}
