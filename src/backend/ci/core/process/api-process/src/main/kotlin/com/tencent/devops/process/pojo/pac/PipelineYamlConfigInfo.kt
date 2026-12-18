package com.tencent.devops.process.pojo.pac

import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlConfig
import com.tencent.devops.process.pojo.trigger.PipelineTransferFailed
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "PAC代码库配置记录")
data class PipelineYamlConfigInfo(
    @get:Schema(title = "项目ID")
    val projectId: String,
    @get:Schema(title = "代码库HashId")
    val repoHashId: String,
    @get:Schema(title = "配置状态")
    val status: PipelineYamlConfigStatus,
    @get:Schema(title = "最近一次解析成功的配置")
    val config: PipelineYamlConfig,
    @get:Schema(title = "最近一次解析失败的错误")
    val errors: PipelineTransferFailed? = null
)
