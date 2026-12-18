package com.tencent.devops.process.pojo.pipeline

import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "PAC 流水线组更新请求")
data class PipelineYamlViewUpdateReq(
    @get:Schema(title = "代码库 hashId", required = true)
    val repoHashId: String,
    @get:Schema(title = "代码库别名", required = true)
    val aliasName: String
)
