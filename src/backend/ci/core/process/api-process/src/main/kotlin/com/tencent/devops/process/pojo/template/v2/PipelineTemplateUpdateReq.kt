package com.tencent.devops.process.pojo.template.v2

import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.pojo.setting.PipelineSetting
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid

@Schema(title = "流水线模板更新请求体")
data class PipelineTemplateUpdateReq(
    @get:Schema(title = "模板编排", required = true)
    val template: Model,
    @get:Schema(title = "模板设置，为空时沿用模板当前生效设置", required = false)
    @field:Valid
    val setting: PipelineSetting? = null
)
