package com.tencent.devops.common.pipeline.pojo.pac

import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "PAC同步结果通知")
data class PipelineYamlNotice(
    @get:Schema(title = "通知条件")
    val ifField: PipelineYamlNoticeIf,
    @get:Schema(title = "通知方式")
    val types: List<PipelineYamlNoticeType>,
    @get:Schema(title = "个人消息收件人,null表示使用默认值\${{pac.committer}},空列表表示不发个人消息")
    val receivers: List<String>? = null,
    @get:Schema(title = "通知内容,null表示使用平台默认模板")
    val content: String? = null,
    @get:Schema(title = "企业微信群ID")
    val chatIds: List<String>? = null,
    @get:Schema(title = "仅通知的失败类型,null或空表示全部")
    val includeFailureTypes: List<PipelineYamlSyncFailureType>? = null
)
