package com.tencent.devops.process.trigger.scm

import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.common.client.Client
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

    fun getSummary(scmCode: String): RepositoryScmConfigSummary? {
        return summaryCache.getIfPresent(scmCode) ?: run {
            client.get(ServiceRepositoryConfigResource::class).getSummary(scmCode = scmCode).data?.also {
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
