package com.tencent.devops.environment.pojo

import com.tencent.devops.common.api.exception.InvalidParamException
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_DOCKER_CONFIG_CPU_INVALID
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_DOCKER_CONFIG_MEMORY_INVALID
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_DOCKER_CONFIG_MEMORY_TOO_SMALL
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_DOCKER_CONFIG_RUNTIME_INVALID
import java.math.BigDecimal

enum class DockerConfigScope { ENV, NODE }

/** null: keep, blank: unlimited. In particular, a batch never clears an omitted field. */
data class DockerConfigRequest(
    val cpus: String? = null,
    val memory: String? = null,
    val containerRuntime: String? = null
) {
    fun validate() {
        if (!cpus.isNullOrEmpty()) {
            if (cpus.length > 64 || !cpus.matches(CPU_REGEX) || cpus.toBigDecimal() <= BigDecimal.ZERO) {
                throw invalid("CPU limit must be a number greater than 0", ERROR_DOCKER_CONFIG_CPU_INVALID)
            }
        }
        if (!memory.isNullOrEmpty()) {
            if (memory.length > 64 || !memory.matches(MEMORY_REGEX)) {
                throw invalid(
                    "Memory limit supports m and g, for example 512m or 4g", ERROR_DOCKER_CONFIG_MEMORY_INVALID
                )
            }
            if (memory.endsWith("m") && memory.dropLast(1).toBigDecimal() < MIN_MEMORY_MB) {
                throw invalid("Memory limit cannot be lower than 6m", ERROR_DOCKER_CONFIG_MEMORY_TOO_SMALL)
            }
        }
        if (containerRuntime != null && containerRuntime !in CONTAINER_RUNTIMES) {
            throw invalid("Container runtime must be docker or podman", ERROR_DOCKER_CONFIG_RUNTIME_INVALID)
        }
    }

    companion object {
        private val CPU_REGEX = Regex("[0-9]+(\\.[0-9]+)?")
        private val MEMORY_REGEX = Regex("[1-9][0-9]*[mg]")
        private val MIN_MEMORY_MB = BigDecimal(6)
        val CONTAINER_RUNTIMES = setOf("docker", "podman")

        private fun invalid(message: String, errorCode: String) =
            InvalidParamException(message = message, errorCode = errorCode, params = null)
    }
}

data class BatchDockerConfigRequest(val nodeIds: Set<String>, val config: DockerConfigRequest)
