package com.tencent.devops.process.pojo.pipeline

import com.tencent.devops.process.pojo.pipeline.enums.PipelineYamlVersionFailureType
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "yaml资源版本失败记录")
data class PipelineYamlVersionFailure(
    @get:Schema(title = "项目ID")
    val projectId: String,
    @get:Schema(title = "代码库ID")
    val repoHashId: String,
    @get:Schema(title = "ci文件路径")
    val filePath: String,
    @get:Schema(title = "ci文件blob_id")
    val blobId: String,
    @get:Schema(title = "重命名失败时的旧文件路径,重试时据此重新执行重命名")
    val oldFilePath: String? = null,
    @get:Schema(title = "首次失败的分支/tag")
    val ref: String?,
    @get:Schema(title = "首次失败的commitId")
    val commitId: String?,
    @get:Schema(title = "失败类型")
    val errorType: PipelineYamlVersionFailureType,
    @get:Schema(title = "失败原因详情,PipelineTriggerReasonDetail json")
    val reasonDetail: String?
)
