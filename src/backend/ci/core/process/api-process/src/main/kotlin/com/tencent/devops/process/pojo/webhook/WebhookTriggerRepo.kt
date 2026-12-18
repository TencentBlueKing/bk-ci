package com.tencent.devops.process.pojo.webhook

/**
 * 有流水线触发器关联的代码库
 */
data class WebhookTriggerRepo(
    val projectId: String,
    val repoHashId: String
)
