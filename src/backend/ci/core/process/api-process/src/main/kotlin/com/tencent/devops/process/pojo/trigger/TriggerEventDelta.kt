package com.tencent.devops.process.pojo.trigger

import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo

/**
 * 触发事件增量数据
 */
@JsonTypeInfo(
    use = JsonTypeInfo.Id.NAME,
    include = JsonTypeInfo.As.PROPERTY,
    property = "@type"
)
@JsonSubTypes(
    JsonSubTypes.Type(value = ScmWebhookEventDelta::class, name = ScmWebhookEventDelta.classType)
)
interface TriggerEventDelta
