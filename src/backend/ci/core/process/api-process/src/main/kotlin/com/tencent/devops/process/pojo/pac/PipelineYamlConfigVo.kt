package com.tencent.devops.process.pojo.pac

import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlNoticeType
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlPermissionMode
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlSyncFailureType
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "PAC代码库配置页")
data class PipelineYamlConfigVo(
    @get:Schema(title = "配置状态")
    val status: PipelineYamlConfigStatus,
    @get:Schema(title = "解析失败时是否按平台默认值执行,false表示沿用上一次解析成功的配置")
    val useDefault: Boolean,
    @get:Schema(title = "配置文件路径")
    val filePath: String,
    @get:Schema(title = "配置文件链接")
    val fileUrl: String?,
    @get:Schema(title = "解析失败的错误描述")
    val errors: List<String>,
    @get:Schema(title = "生效的执行身份模式")
    val permissionMode: PipelineYamlConfigItem<PipelineYamlPermissionMode>,
    @get:Schema(title = "配置文件中的同步失败通知,每种通知方式一条,未配置时为空列表")
    val failureNotices: List<PipelineYamlNoticeVo>,
    @get:Schema(title = "配置文件中的同步成功通知,每种通知方式一条,未配置时为空列表")
    val successNotices: List<PipelineYamlNoticeVo>,
    @get:Schema(title = "配置文件中的流水线组命名,未配置时为空列表")
    val groups: List<PipelineYamlGroupVo>
)

@Schema(title = "PAC生效的通知")
data class PipelineYamlNoticeVo(
    @get:Schema(title = "通知方式")
    val type: PipelineYamlNoticeType,
    @get:Schema(title = "个人消息收件人,仅企业微信个人消息有值,空列表表示不发送")
    val receivers: PipelineYamlConfigItem<List<String>>? = null,
    @get:Schema(title = "企业微信群ID,仅企业微信群消息有值,空列表表示不发送")
    val chatIds: List<String>? = null,
    @get:Schema(title = "通知内容,value为null表示平台默认模板")
    val content: PipelineYamlConfigItem<String?>,
    @get:Schema(title = "仅通知的失败类型,仅失败通知有值,空列表表示全部")
    val includeFailureTypes: PipelineYamlConfigItem<List<PipelineYamlSyncFailureType>>? = null
)

@Schema(title = "PAC目录对应的流水线组名")
data class PipelineYamlGroupVo(
    @get:Schema(title = "目录,如.ci、.ci/xxx")
    val directory: String,
    @get:Schema(title = "流水线组名")
    val name: String
)
