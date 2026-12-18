package com.tencent.devops.process.trigger.scm

import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.process.trigger.event.ScmWebhookRequestEvent
import com.tencent.devops.scm.api.pojo.HookRequest
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.webhook.spring.manager.WebhookParserManager
import org.springframework.stereotype.Service

/**
 * 在process本地解析webhook请求
 */
@Service
class ScmWebhookParseService(
    private val scmRepositoryQueryService: ScmRepositoryQueryService,
    private val webhookParserManager: WebhookParserManager
) {

    // 兼容旧回调和历史消息，参数不完整时统一使用代码源配置，避免混用两处的值
    fun resolveScmConfig(event: ScmWebhookRequestEvent): Pair<String, ScmType>? {
        val providerCode = event.providerCode
        val scmType = event.scmType
        if (!providerCode.isNullOrBlank() && scmType != null) {
            return providerCode to scmType
        }
        return scmRepositoryQueryService.getScmConfigSummary(event.scmCode)?.let { it.providerCode to it.scmType }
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
}
