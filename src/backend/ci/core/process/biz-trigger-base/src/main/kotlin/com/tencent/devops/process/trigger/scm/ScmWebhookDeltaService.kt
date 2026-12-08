package com.tencent.devops.process.trigger.scm

import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.client.Client
import com.tencent.devops.repository.api.ServiceRepositoryWebhookResource
import com.tencent.devops.repository.pojo.webhook.WebhookDeltaResult
import com.tencent.devops.repository.pojo.webhook.WebhookDeltaStatus
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.api.pojo.webhook.WebhookDelta
import com.tencent.devops.scm.api.pojo.webhook.WebhookDeltaRequest
import com.tencent.devops.scm.api.util.WebhookDeltaMerger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * webhook增量数据服务
 */
@Service
class ScmWebhookDeltaService(
    private val client: Client
) {

    /**
     * 使用代码库授权获取增量数据, 调用异常按临时故障处理
     */
    fun fetchDelta(projectId: String, repoHashId: String, request: WebhookDeltaRequest): WebhookDeltaResult {
        return try {
            client.get(ServiceRepositoryWebhookResource::class).webhookDelta(
                projectId = projectId,
                repoHashId = repoHashId,
                request = request
            ).data ?: WebhookDeltaResult(status = WebhookDeltaStatus.FETCH_FAILED)
        } catch (ignored: Exception) {
            logger.warn("fail to fetch webhook delta|$projectId|$repoHashId", ignored)
            WebhookDeltaResult(status = WebhookDeltaStatus.FETCH_FAILED, message = ignored.message)
        }
    }

    /**
     * 校验代码库授权能否访问代码库, 调用异常按临时故障处理
     */
    fun verify(projectId: String, repoHashId: String, request: WebhookDeltaRequest): WebhookDeltaStatus {
        return try {
            client.get(ServiceRepositoryWebhookResource::class).webhookVerify(
                projectId = projectId,
                repoHashId = repoHashId,
                request = request
            ).data ?: WebhookDeltaStatus.FETCH_FAILED
        } catch (ignored: Exception) {
            logger.warn("fail to verify webhook access|$projectId|$repoHashId", ignored)
            WebhookDeltaStatus.FETCH_FAILED
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ScmWebhookDeltaService::class.java)

        /**
         * 合并增量数据, WebhookDeltaMerger会修改入参, 先深拷贝避免修改原始webhook
         *
         * 历史事件的webhook已合并增量且EVENT_DELTA为空, 直接返回原webhook
         */
        fun merge(webhook: Webhook, delta: WebhookDelta?): Webhook {
            if (delta == null) {
                return webhook
            }
            val copy = JsonUtil.to(JsonUtil.toJson(webhook, false), Webhook::class.java)
            return WebhookDeltaMerger.merge(copy, delta)
        }
    }
}
