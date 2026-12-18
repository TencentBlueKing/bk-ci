package com.tencent.devops.process.trigger.scm

import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.common.client.Client
import com.tencent.devops.process.trigger.event.ScmWebhookRequestEvent
import com.tencent.devops.repository.api.ServiceRepositoryConfigResource
import com.tencent.devops.repository.pojo.RepositoryScmConfigSummary
import com.tencent.devops.scm.api.pojo.HookRequest
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.webhook.spring.manager.WebhookParserManager
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

/**
 * 在process本地解析webhook请求
 */
@Service
class ScmWebhookParseService(
    private val client: Client,
    private val webhookParserManager: WebhookParserManager
) {

    private val summaryCache = Caffeine.newBuilder()
        .maximumSize(MAX_SIZE)
        .expireAfterWrite(5, TimeUnit.MINUTES)
        .build<String, RepositoryScmConfigSummary>()

    // 兼容旧回调和历史消息，参数不完整时统一使用代码源配置，避免混用两处的值
    fun resolveScmConfig(event: ScmWebhookRequestEvent): Pair<String, ScmType>? {
        val providerCode = event.providerCode
        val scmType = event.scmType
        if (!providerCode.isNullOrBlank() && scmType != null) {
            return providerCode to scmType
        }
        return getScmConfigSummary(event.scmCode)?.let { it.providerCode to it.scmType }
    }

    fun getScmConfigSummary(scmCode: String): RepositoryScmConfigSummary? {
        return summaryCache.getIfPresent(scmCode) ?: run {
            client.get(ServiceRepositoryConfigResource::class).getScmConfigSummary(scmCode = scmCode).data?.also {
                summaryCache.put(scmCode, it)
            }
        }
    }

    fun parse(
        providerCode: String,
        headers: Map<String, String>?,
        queryParams: Map<String, String>?,
        body: String
    ): Webhook? {
        return webhookParserManager.parse(
            providerCode = providerCode,
            request = HookRequest(headers = headers, body = body, queryParams = queryParams)
        )
    }

    companion object {
        private const val MAX_SIZE = 100L
    }
}
