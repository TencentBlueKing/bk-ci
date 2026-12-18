package com.tencent.devops.process.yaml.pac

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.databind.JsonNode

/**
 * PAC配置文件.ci/.bkci-pac.yml的原始结构
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class PrePipelineYamlConfig(
    val version: String? = null,
    val notices: List<PrePipelineYamlNotice>? = null,
    val permission: PrePipelineYamlPermission? = null,
    @JsonProperty("group-naming")
    val groupNaming: PrePipelineYamlGroupNaming? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class PrePipelineYamlNotice(
    @JsonProperty("if")
    val ifField: String,
    // 字符串或字符串列表
    val type: JsonNode,
    val receivers: List<String>? = null,
    val content: String? = null,
    @JsonProperty("chat-id")
    val chatId: List<String>? = null,
    @JsonProperty("include-failure-types")
    val includeFailureTypes: List<String>? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class PrePipelineYamlPermission(
    val mode: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class PrePipelineYamlGroupNaming(
    @JsonProperty("root-group")
    val rootGroup: String? = null,
    @JsonProperty("sub-groups")
    val subGroups: LinkedHashMap<String, String?>? = null
)
