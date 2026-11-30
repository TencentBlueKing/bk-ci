package com.tencent.devops.common.pipeline.pojo.pac

enum class PipelineYamlNoticeType(val value: String) {
    // 企业微信个人消息
    WEWORK_MESSAGE("wework-message"),

    // 企业微信群消息
    WEWORK_CHAT("wework-chat");

    companion object {
        fun parse(value: String): PipelineYamlNoticeType? = values().find { it.value == value }
    }
}
