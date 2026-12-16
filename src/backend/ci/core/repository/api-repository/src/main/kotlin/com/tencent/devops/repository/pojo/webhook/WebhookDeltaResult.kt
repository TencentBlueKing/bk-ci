package com.tencent.devops.repository.pojo.webhook

import com.tencent.devops.scm.api.pojo.webhook.WebhookDelta
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "webhook增量数据获取结果")
data class WebhookDeltaResult(
    @get:Schema(title = "结果状态", required = true)
    val status: WebhookDeltaStatus,
    @get:Schema(title = "增量数据,状态为OK时才有值", required = false)
    val delta: WebhookDelta? = null,
    @get:Schema(title = "失败原因", required = false)
    val message: String? = null
)
