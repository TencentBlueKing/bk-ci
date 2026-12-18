package com.tencent.devops.process.pojo.pac

import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "PAC生效规则配置项")
data class PipelineYamlConfigItem<T>(
    @get:Schema(title = "取值")
    val value: T,
    @get:Schema(title = "来源")
    val source: PipelineYamlConfigSource
) {
    companion object {
        fun <T> ofConfigFile(value: T) =
            PipelineYamlConfigItem(value = value, source = PipelineYamlConfigSource.CONFIG_FILE)

        fun <T> ofDefault(value: T) = PipelineYamlConfigItem(value = value, source = PipelineYamlConfigSource.DEFAULT)
    }
}

enum class PipelineYamlConfigSource {
    // 来自配置文件
    CONFIG_FILE,

    // 默认值
    DEFAULT
}
