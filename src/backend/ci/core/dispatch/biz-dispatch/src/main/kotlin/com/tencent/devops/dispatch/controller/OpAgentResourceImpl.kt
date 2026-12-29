package com.tencent.devops.dispatch.controller

import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.dispatch.api.OpAgentResource
import com.tencent.devops.dispatch.service.DockerStartupTimeoutService
import com.tencent.devops.dispatch.service.ThirdPartyDispatchService
import org.springframework.beans.factory.annotation.Autowired

@RestResource
class OpAgentResourceImpl @Autowired constructor(
    private val redisOperation: RedisOperation,
    private val timeouts: DockerStartupTimeoutService
) : OpAgentResource {
    override fun updateGrayQueue(projectId: String, operate: String, pipelineIds: Set<String>?) {
        val redisKey = ThirdPartyDispatchService.DISPATCH_QUEUE_GRAY_PROJECT_PIPELINE
        val value = redisOperation.hget(redisKey, projectId)
        if (operate == "ADD") {
            if (value == null) {
                redisOperation.hset(redisKey, projectId, pipelineIds?.joinToString(";") ?: "")
            } else {
                val pips = value.split(";").toMutableSet()
                pips.addAll(pipelineIds ?: setOf())
                redisOperation.hset(redisKey, projectId, pips.joinToString(";"))
            }
            return
        }
        if (operate == "REMOVE") {
            if (pipelineIds.isNullOrEmpty() || value == null) {
                redisOperation.hdelete(redisKey, projectId)
            } else {
                val pips = value.split(";").toMutableSet()
                pips.removeAll(pipelineIds)
                redisOperation.hset(redisKey, projectId, pips.joinToString(";"))
            }
            return
        }
    }

    override fun setDockerStartupTimeout(projectId: String, minutes: Int): Result<Boolean> {
        timeouts.update(projectId, minutes)
        return Result(true)
    }

    override fun resetDockerStartupTimeout(projectId: String): Result<Boolean> {
        timeouts.update(projectId, null)
        return Result(true)
    }
}