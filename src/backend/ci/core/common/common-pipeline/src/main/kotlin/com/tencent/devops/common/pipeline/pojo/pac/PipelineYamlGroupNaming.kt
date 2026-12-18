package com.tencent.devops.common.pipeline.pojo.pac

import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "PAC流水线组命名")
data class PipelineYamlGroupNaming(
    @get:Schema(title = "目录对应的流水线组名,按配置文件中的顺序")
    val groups: List<PipelineYamlGroup>
)

@Schema(title = "PAC目录对应的流水线组名")
data class PipelineYamlGroup(
    @get:Schema(title = "目录,如.ci、.ci/xxx")
    val directory: String,
    @get:Schema(title = "流水线组名")
    val name: String
)
