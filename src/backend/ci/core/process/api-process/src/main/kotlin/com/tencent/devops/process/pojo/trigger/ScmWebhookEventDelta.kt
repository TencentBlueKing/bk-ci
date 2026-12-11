package com.tencent.devops.process.pojo.trigger

import com.tencent.devops.repository.pojo.webhook.WebhookDeltaStatus
import com.tencent.devops.scm.api.pojo.webhook.WebhookDelta
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "代码库webhook事件增量数据")
data class ScmWebhookEventDelta(
    @get:Schema(description = "增量数据获取状态")
    val status: WebhookDeltaStatus,
    @get:Schema(description = "代码库授权获取的增量数据,状态为OK时才有值")
    val delta: WebhookDelta? = null,
    @get:Schema(description = "增量数据获取失败原因")
    val message: String? = null
) : TriggerEventDelta {
    companion object {
        const val classType = "scm"
    }
}
