package com.tencent.devops.common.pipeline.type.agent

import com.fasterxml.jackson.annotation.JsonAlias
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonInclude
import com.tencent.devops.common.api.util.EnvUtils
import com.tencent.devops.common.pipeline.type.docker.ImageType

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
data class ThirdPartyAgentDockerInfo(
    var image: String,
    var credential: Credential?,
    var options: DockerOptions?,
    var imagePullPolicy: String?,
    // 仅仅前端展示使用，不参与后端计算
    val imageType: ImageType? = ImageType.THIRD,
    val storeImage: ThirdPartyAgentDockerInfoStoreImage?
)

fun ThirdPartyAgentDockerInfo.replaceField(variables: Map<String, String>) {
    image = EnvUtils.parseEnv(image, variables)
    if (!credential?.user.isNullOrBlank()) {
        credential?.user = EnvUtils.parseEnv(credential?.user, variables)
    }
    if (!credential?.password.isNullOrBlank()) {
        credential?.password = EnvUtils.parseEnv(credential?.password, variables)
    }
    if (!credential?.credentialId.isNullOrBlank()) {
        credential?.credentialId = EnvUtils.parseEnv(credential?.credentialId, variables)
    }
    if (options != null) {
        options?.volumes = options?.volumes?.map { v -> EnvUtils.parseEnv(v, variables) }
        options?.mounts = options?.mounts?.map { m -> EnvUtils.parseEnv(m, variables) }
        options?.gpus = if (options?.gpus == null) {
            null
        } else {
            EnvUtils.parseEnv(options?.gpus, variables)
        }
        options?.privileged = if (options?.privileged == null) {
            null
        } else {
            EnvUtils.parseEnv(options?.privileged.toString(), variables).toBoolean()
        }
        options?.network = options?.network?.map { n -> EnvUtils.parseEnv(n, variables) }
        options?.user = if (options?.user == null) {
            null
        } else {
            EnvUtils.parseEnv(options?.user, variables)
        }
        options?.cpus = if (options?.cpus == null) {
            null
        } else {
            EnvUtils.parseEnv(options?.cpus, variables)
        }
        options?.memory = if (options?.memory == null) {
            null
        } else {
            EnvUtils.parseEnv(options?.memory, variables)
        }
    }
    if (!imagePullPolicy.isNullOrBlank()) {
        imagePullPolicy = EnvUtils.parseEnv(imagePullPolicy, variables)
    }
}

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
data class Credential(
    var user: String?,
    var password: String?,
    var credentialId: String?,
    // 跨项目使用凭据相关信息
    val acrossTemplateId: String?,
    val jobId: String?,
    var credentialProjectId: String?
)

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
data class DockerOptions(
    var volumes: List<String>?,
    var mounts: List<String>?,
    var gpus: String?,
    var privileged: Boolean?,
    var network: List<String>?,
    var user: String?,
    var cpus: String?,
    var memory: String?,
    // null is the historical default. Only false is persisted by the editor.
    @get:JsonInclude(JsonInclude.Include.CUSTOM, valueFilter = MountWorkspaceDefaultFilter::class)
    @JsonAlias("mount-workspace")
    var mountWorkspace: Boolean? = null
)

class MountWorkspaceDefaultFilter {
    override fun equals(other: Any?): Boolean = other == null || other == true
    override fun hashCode(): Int = 0
}

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
data class ThirdPartyAgentDockerInfoStoreImage(
    // 仅仅前端展示使用，不参与后端计算
    var imageName: String?,
    val imageCode: String,
    val imageVersion: String?
)

// 第三方构建机docker类型，调度使用，会带有调度相关信息
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
data class ThirdPartyAgentDockerInfoDispatch(
    // docker类型构建机需要，调度
    val agentId: String,
    val secretKey: String,
    val image: String,
    val credential: Credential?,
    val options: DockerOptions?,
    val imagePullPolicy: String?,
    // 入队持久化 DOCKER_INFO 时会带上这里的默认值 docker；领取任务时会被节点配置里的真实引擎覆盖，
    // 因此库里的这个值仅作兜底，不代表实际使用的引擎，排查时以 Agent 侧领取到的配置为准
    val containerRuntime: String = "docker"
) {
    constructor(agentId: String, secretKey: String, info: ThirdPartyAgentDockerInfo) : this(
        agentId, secretKey, info.image, info.credential, info.options, info.imagePullPolicy
    )
}
