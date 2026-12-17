package com.tencent.devops.environment.pojo

import io.swagger.v3.oas.annotations.media.Schema

/** Only explicit settings have a row. Absence means Docker and unlimited resources. */
@Schema(title = "节点/环境容器配置")
data class AgentDockerConfig(
    @get:Schema(title = "容器 CPU 上限，null 表示不限")
    val cpus: String? = null,
    @get:Schema(title = "容器内存上限，null 表示不限")
    val memory: String? = null,
    @get:Schema(title = "容器引擎：docker/podman")
    val containerRuntime: String = DEFAULT_CONTAINER_RUNTIME
) {
    companion object {
        const val DEFAULT_CONTAINER_RUNTIME = "docker"
    }
}
