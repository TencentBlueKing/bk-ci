package com.tencent.devops.common.pipeline.pojo.pac

import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "PAC代码库配置,对应默认分支.ci/.bkci-pac.yml,未配置的字段为null")
data class PipelineYamlConfig(
    @get:Schema(title = "同步结果通知")
    val notices: List<PipelineYamlNotice>? = null,
    @get:Schema(title = "执行身份模式")
    val permissionMode: PipelineYamlPermissionMode? = null,
    @get:Schema(title = "流水线组命名")
    val groupNaming: PipelineYamlGroupNaming? = null
)
