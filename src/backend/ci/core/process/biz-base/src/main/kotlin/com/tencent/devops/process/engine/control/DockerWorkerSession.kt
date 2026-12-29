package com.tencent.devops.process.engine.control

import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.constant.HttpStatus
import com.tencent.devops.common.api.exception.ClientException
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.dispatch.api.ServiceDispatchJobResource
import com.tencent.devops.dispatch.pojo.DockerWorkerRequest
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.engine.pojo.PipelineBuildTask
import feign.RetryableException

/** V1 Worker 报到成功才会开始心跳及领任务，报到失败时仍可能调用结束接口。 */
data class DockerWorkerSession(val vmName: String, val executeCount: Int, val attemptId: String) {
    fun confirmStart(client: Client, buildId: String, vmSeqId: String) {
        val request = DockerWorkerRequest(buildId, vmSeqId, executeCount, attemptId)
        // 确认可能已提交但响应丢失。仅让 V1 Worker 用原派发 ID 重试，明确拒绝仍按原流程处理。
        val result = try {
            client.get(ServiceDispatchJobResource::class).confirmStartup(request)
        } catch (e: RetryableException) {
            unavailable(e)
        } catch (e: ClientException) {
            unavailable(e)
        }
        if (result.isNotOk() || result.data != true) reject()
    }

    fun checkTask(task: PipelineBuildTask?, starting: Boolean = false) {
        if (task == null || task.executeCount != executeCount) reject()
        if (starting && !task.status.isFinish()) return
        if (task.status != BuildStatus.SUCCEED || task.taskParams[ATTEMPT] != attemptId) reject()
    }

    companion object {
        const val ATTEMPT = "BS_DOCKER_ATTEMPT_ID"

        // VM_NAME 由现有网关从鉴权记录填入，保留原名称里的冒号。
        fun parse(vmName: String): DockerWorkerSession? {
            if (!vmName.startsWith(DockerWorkerRequest.VM_PREFIX)) return null
            val parts = vmName.substring(1).split(':', limit = 3)
            if (parts.size != 3 || parts[0] == DockerWorkerRequest.PREFIX || parts[2].isBlank()) reject()
            val count = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: reject()
            return DockerWorkerSession(parts[2], count, parts[0])
        }

        private fun unavailable(cause: Exception): Nothing = throw ErrorCodeException(
            statusCode = HttpStatus.SERVICE_UNAVAILABLE.value,
            errorCode = CommonMessageCode.INTERNAL_DEPENDENCY_SERVICE_EXCEPTION
        ).apply { initCause(cause) }

        private fun reject(): Nothing = throw ErrorCodeException(
            errorCode = ProcessMessageCode.PIPELINE_BUILD_HAS_ENDED_CANNOT_BE_OPERATE
        )
    }
}
