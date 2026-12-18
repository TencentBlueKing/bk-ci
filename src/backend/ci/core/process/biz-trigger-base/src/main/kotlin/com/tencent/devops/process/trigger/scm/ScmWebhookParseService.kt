package com.tencent.devops.process.trigger.scm

import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.common.client.Client
import com.tencent.devops.repository.api.ServiceRepositoryConfigResource
import com.tencent.devops.repository.api.ServiceRepositoryWebhookResource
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

    private data class SecretKey(val scmCode: String, val providerCode: String, val externalId: String)

    private val secretCache = Caffeine.newBuilder()
        .maximumSize(10000L)
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build<SecretKey, String>()

    fun getSummary(scmCode: String): RepositoryScmConfigSummary? {
        return summaryCache.getIfPresent(scmCode) ?: run {
            client.get(ServiceRepositoryConfigResource::class).getSummary(scmCode = scmCode).data?.also {
                summaryCache.put(scmCode, it)
            }
        }
    }

    fun parse(
        scmCode: String,
        providerCode: String,
        headers: Map<String, String>?,
        queryParams: Map<String, String>?,
        body: String
    ): Webhook? {
        val request = HookRequest(headers = headers, body = body, queryParams = queryParams)
        return webhookParserManager.parse(providerCode, request) { externalId ->
            getSecret(SecretKey(scmCode, providerCode, externalId))
        }
    }

    private fun getSecret(key: SecretKey): String? {
        return secretCache.get(key) {
            val result = client.get(ServiceRepositoryWebhookResource::class)
                .getWebhookSecret(it.scmCode, it.providerCode, it.externalId)
            check(result.isOk()) { "Failed to query webhook secret, status=${result.status}" }
            result.data
        }
    }

    companion object {
        private const val MAX_SIZE = 100L
    }
}
