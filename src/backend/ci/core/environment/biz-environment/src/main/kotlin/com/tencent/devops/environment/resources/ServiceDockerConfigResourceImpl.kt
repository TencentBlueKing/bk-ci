package com.tencent.devops.environment.resources

import com.tencent.devops.common.api.exception.InvalidParamException
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.environment.api.ServiceDockerConfigResource
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.pojo.AgentDockerConfig
import com.tencent.devops.environment.service.DockerConfigService
import com.tencent.devops.model.environment.tables.TEnv
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired

@RestResource
class ServiceDockerConfigResourceImpl @Autowired constructor(
    private val context: DSLContext,
    private val agentDao: ThirdPartyAgentDao,
    private val service: DockerConfigService
) : ServiceDockerConfigResource {
    override fun get(agentId: String, envId: Long?): Result<AgentDockerConfig> {
        val agent = agentDao.getAgent(context, HashUtil.decodeIdToLong(agentId))
            ?: throw InvalidParamException("Agent not found")
        val nodeId = agent.nodeId
        val config = if (nodeId == null || !agent.os.equals("LINUX", true)) {
            AgentDockerConfig()
        } else {
            val projectId = envId?.let {
                with(TEnv.T_ENV) {
                    context.select(PROJECT_ID).from(this).where(ENV_ID.eq(it)).fetchOne(PROJECT_ID)
                }
            } ?: agent.projectId
            service.forAgents(projectId, listOf(nodeId), envId)[nodeId] ?: AgentDockerConfig()
        }
        return Result(config)
    }
}
