package com.tencent.devops.common.pipeline.pojo.pac

enum class PipelineYamlPermissionMode(val value: String) {
    // 以YAML提交人执行,权限不足时退回代码库授权人,不放权
    FALLBACK("fallback"),

    // 以YAML提交人执行,权限不足时为提交人补齐单条流水线权限
    COMMITTER("committer"),

    // 以代码库授权人执行
    AUTHORIZER("authorizer");

    companion object {
        val DEFAULT = FALLBACK

        fun parse(value: String): PipelineYamlPermissionMode? = values().find { it.value == value }
    }
}
