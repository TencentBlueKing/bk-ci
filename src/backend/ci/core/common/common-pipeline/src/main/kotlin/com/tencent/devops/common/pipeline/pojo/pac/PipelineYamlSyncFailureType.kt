package com.tencent.devops.common.pipeline.pojo.pac

enum class PipelineYamlSyncFailureType {
    // 流水线YAML语法或结构错误
    YAML_PARSE_ERROR,

    // 流水线创建失败
    PIPELINE_CREATE_FAILED,

    // 流水线更新失败
    PIPELINE_UPDATE_FAILED,

    // 权限不足
    PERMISSION_DENIED
}
