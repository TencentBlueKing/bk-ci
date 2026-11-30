package com.tencent.devops.process.pojo.pac

enum class PipelineYamlConfigStatus {
    // 默认分支上不存在配置文件
    NOT_CONFIGURED,

    // 解析成功
    ACTIVE,

    // 解析失败,沿用上一次解析成功的配置,从未成功过则使用默认值
    PARSE_FAILED
}
