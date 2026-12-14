package com.tencent.devops.dispatch.service

import com.fasterxml.jackson.core.type.TypeReference
import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.RemoteServiceException
import com.tencent.devops.common.api.pojo.AgentResult
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentDockerInfoDispatch
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.dispatch.dao.ThirdPartyAgentBuildDao
import com.tencent.devops.dispatch.dao.ThirdPartyAgentDockerDebugDao
import com.tencent.devops.dispatch.exception.ErrorCodeEnum
import com.tencent.devops.dispatch.pojo.enums.PipelineTaskStatus
import com.tencent.devops.dispatch.pojo.thirdpartyagent.ThirdPartyBuildDockerInfo
import com.tencent.devops.dispatch.pojo.thirdpartyagent.ThirdPartyDockerDebugDoneInfo
import com.tencent.devops.dispatch.pojo.thirdpartyagent.ThirdPartyDockerDebugInfo
import com.tencent.devops.dispatch.utils.ThirdPartyAgentDockerDebugDoLock
import com.tencent.devops.dispatch.utils.ThirdPartyAgentUtils
import com.tencent.devops.environment.api.ServiceNodeResource
import com.tencent.devops.environment.api.thirdpartyagent.ServiceThirdPartyAgentResource
import com.tencent.devops.environment.pojo.AgentDockerConfig
import com.tencent.devops.model.dispatch.tables.records.TDispatchThirdpartyAgentBuildRecord
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import jakarta.ws.rs.NotFoundException

@Service
@Suppress("ComplexMethod", "NestedBlockDepth")
class ThirdPartyAgentDockerService @Autowired constructor(
    private val client: Client,
    private val dslContext: DSLContext,
    private val redisOperation: RedisOperation,
    private val thirdPartyAgentDockerDebugDao: ThirdPartyAgentDockerDebugDao,
    private val thirdPartyAgentBuildDao: ThirdPartyAgentBuildDao
) {
    fun startDockerDebug(
        projectId: String,
        agentId: String,
        secretKey: String,
        lookupBeforeAuth: Boolean = false
    ): AgentResult<ThirdPartyDockerDebugInfo?> {
        logger.debug("Start the docker debug agent($agentId) of project($projectId)")
        try {
            // 聚合 ask 由心跳返回节点状态，可提前跳过空队列；独立调试接口仍先鉴权。
            val queued = if (lookupBeforeAuth) {
                thirdPartyAgentDockerDebugDao.fetchOneQueueBuild(dslContext, agentId)
                    ?: return AgentResult(AgentStatus.IMPORT_OK, null)
            } else {
                null
            }
            val agentResult = try {
                client.get(ServiceThirdPartyAgentResource::class).getAgentById(projectId, agentId)
            } catch (e: RemoteServiceException) {
                logger.warn("Fail to get the agent($agentId) of project($projectId) because of ${e.message}")
                return AgentResult(1, e.message ?: "Fail to get the agent")
            }

            if (agentResult.agentStatus == AgentStatus.DELETE) {
                return AgentResult(AgentStatus.DELETE, null)
            }

            if (agentResult.isNotOk()) {
                logger.warn("Fail to get the third party agent($agentId) because of ${agentResult.message}")
                throw NotFoundException("Fail to get the agent")
            }

            val agent = agentResult.data ?: run {
                logger.warn("Get the null third party agent($agentId)")
                throw NotFoundException("Fail to get the agent")
            }

            if (agent.secretKey != secretKey) {
                logger.warn("Invalid secret key for agent($agentId) of project($projectId)")
                throw NotFoundException("Fail to get the agent")
            }

            if (agent.status != AgentStatus.IMPORT_OK) {
                logger.warn("The agent($agentId) is not import(${agent.status})")
                throw NotFoundException("Fail to get the agent")
            }

            logger.debug("Third party agent($agentId) start up")

            val debug = queued ?: thirdPartyAgentDockerDebugDao.fetchOneQueueBuild(dslContext, agentId)
                ?: return AgentResult(AgentStatus.IMPORT_OK, null)
            if (!thirdPartyAgentDockerDebugDao.claimQueueDebug(dslContext, debug.id, agentId)) {
                logger.debug("Docker debug(${debug.id}) of agent($agentId) was already claimed or expired")
                return AgentResult(AgentStatus.IMPORT_OK, null)
            }

            logger.info("Start the docker debug id(${debug.id}) of agent($agentId)")
            val containerRuntime = agent.dockerConfig?.containerRuntime ?: AgentDockerConfig.DEFAULT_CONTAINER_RUNTIME
            // 第三方构建机docker启动获取镜像凭据
            val dockerInfo = if (debug.dockerInfo == null) {
                logger.warn("There is no docker info debug by agent($agentId) project($projectId)")
                return AgentResult(AgentStatus.IMPORT_OK, null)
            } else {
                JsonUtil.getObjectMapper().readValue(
                    debug.dockerInfo.data(),
                    object : TypeReference<ThirdPartyAgentDockerInfoDispatch>() {}
                )
            }
            var errMsg: String? = null

            // 只有凭据ID的参与计算
            if ((
                dockerInfo.credential?.user.isNullOrBlank() &&
                    dockerInfo.credential?.password.isNullOrBlank()
                ) &&
                !(dockerInfo.credential?.credentialId.isNullOrBlank())
            ) {
                val (userName, password) = try {
                    ThirdPartyAgentUtils.getTicket(
                        client = client,
                        projectId = projectId,
                        credInfo = dockerInfo.credential!!
                    )
                } catch (e: Exception) {
                    logger.error("$projectId agent docker debug get ticket failed, debugId=${debug.id}", e)
                    errMsg = e.message
                    Pair(null, null)
                }
                dockerInfo.credential?.user = userName
                dockerInfo.credential?.password = password
            }
            val buildDockerInfo = ThirdPartyBuildDockerInfo(dockerInfo)
            buildDockerInfo.credential?.errMsg = errMsg

            return AgentResult(
                AgentStatus.IMPORT_OK,
                ThirdPartyDockerDebugInfo(
                    projectId = debug.projectId,
                    buildId = debug.buildId,
                    vmSeqId = debug.vmSeqId,
                    workspace = debug.workspace,
                    pipelineId = debug.pipelineId,
                    debugUserId = debug.userId,
                    debugId = debug.id,
                    image = buildDockerInfo.image,
                    credential = buildDockerInfo.credential,
                    options = buildDockerInfo.options,
                    containerRuntime = containerRuntime
                )
            )
        } catch (ignored: Throwable) {
            logger.warn("Fail to start debug for agent($agentId)", ignored)
            throw ignored
        }
    }

    fun startDockerDebugDone(
        projectId: String,
        agentId: String,
        secretKey: String,
        debugInfo: ThirdPartyDockerDebugDoneInfo
    ) {
        val agentResult = client.get(ServiceThirdPartyAgentResource::class).getAgentById(projectId, agentId)
        if (agentResult.isNotOk()) {
            logger.warn("Fail to get the third party agent($agentId) because of ${agentResult.message}")
            throw NotFoundException("Fail to get the agent")
        }
        if (agentResult.data == null) {
            logger.warn("Get the null third party agent($agentId)")
            throw NotFoundException("Fail to get the agent")
        }

        if (agentResult.data!!.secretKey != secretKey) {
            throw NotFoundException("Fail to get the agent")
        }

        thirdPartyAgentDockerDebugDao.finishDebug(
            dslContext = dslContext,
            id = debugInfo.debugId,
            agentId = agentId,
            success = debugInfo.success,
            debugUrl = debugInfo.debugUrl,
            errMsg = debugInfo.error?.errorMessage
        )
    }

    fun createThirdDockerDebugUrl(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String?,
        vmSeqId: String
    ): String {
        logger.info("$userId start debug third agent docker pipeline: $pipelineId build: $buildId vmSeq:$vmSeqId")
        // 根据是否传入buildId 查找agentId
        val his: TDispatchThirdpartyAgentBuildRecord? = if (buildId.isNullOrBlank()) {
            thirdPartyAgentBuildDao.getLastDockerBuild(dslContext, projectId, pipelineId, vmSeqId)
        } else {
            thirdPartyAgentBuildDao.getDockerBuild(dslContext, buildId, vmSeqId)
        }

        if (his == null || his.dockerInfo == null) {
            throw ErrorCodeException(
                errorCode = "${ErrorCodeEnum.NO_CONTAINER_IS_READY_DEBUG.errorCode}",
                defaultMessage = "Can not found debug container.",
                params = arrayOf(pipelineId)
            )
        }

        // 检查是否有节点使用权限
        val hasNodePermission = client.get(ServiceNodeResource::class).checkNodePermission(
            userId = userId,
            projectId = projectId,
            nodeId = his.nodeId,
            permission = AuthPermission.USE
        ).data
        if (hasNodePermission == null || !hasNodePermission) {
            throw ErrorCodeException(
                errorCode = "${ErrorCodeEnum.NO_NODE_PERMISSION.errorCode}",
                defaultMessage = "No node permission.",
                params = arrayOf(pipelineId)
            )
        }

        // 先查找是否有正在运行的任务防止重复创建，如果有可以直接返回
        val debug = thirdPartyAgentDockerDebugDao.getDebug(
            dslContext = dslContext,
            buildId = his.buildId,
            vmSeqId = vmSeqId,
            userId = userId,
            last = true
        )
        if (debug != null &&
            (debug.status == PipelineTaskStatus.QUEUE.status || debug.status == PipelineTaskStatus.RUNNING.status)
        ) {
            return loopWait(debug.id)
        }

        val redisLock = ThirdPartyAgentDockerDebugDoLock(redisOperation, his.buildId, vmSeqId, userId)
        val id = try {
            redisLock.lock()
            // 锁进来再次查询防止重复入
            val record = thirdPartyAgentDockerDebugDao.getDebug(
                dslContext = dslContext,
                buildId = his.buildId,
                vmSeqId = vmSeqId,
                userId = userId,
                last = true
            )
            if (record != null &&
                (record.status == PipelineTaskStatus.QUEUE.status || record.status == PipelineTaskStatus.RUNNING.status)
            ) {
                record.id
            } else {
                // 为空则重新下发登录调试任务
                thirdPartyAgentDockerDebugDao.add(
                    dslContext = dslContext,
                    projectId = projectId,
                    agentId = his.agentId,
                    pipelineId = pipelineId,
                    buildId = his.buildId,
                    vmSeqId = vmSeqId,
                    userId = userId,
                    thirdPartyAgentWorkspace = his.workspace,
                    dockerInfo = his.dockerInfo
                )
            }
        } finally {
            redisLock.unlock()
        }

        return loopWait(id)
    }

    private fun loopWait(id: Long): String {
        // 最多等待 5 分钟。到期时若回调已先提交，读取其结果，避免将已完成的调试误判为超时。
        for (attempt in 1..THIRD_DOCKER_TASK_MAX_POLLS) {
            try {
                Thread.sleep(THIRD_DOCKER_TASK_INTERVAL)
            } catch (e: InterruptedException) {
                logger.error("third agent docker wait error", e)
            }
            if (attempt == THIRD_DOCKER_TASK_MAX_POLLS) {
                val timedOut = thirdPartyAgentDockerDebugDao.timeoutDebug(
                    dslContext, id, "get debug container url timeout 5m"
                )
                if (timedOut) break
            }

            val record = thirdPartyAgentDockerDebugDao.getDoneDebugById(dslContext, id) ?: continue
            if (record.status == PipelineTaskStatus.FAILURE.status) {
                logger.error("get debug container url error id $id error ${record.errMsg}")
                throw ErrorCodeException(
                    errorCode = "${ErrorCodeEnum.DEBUG_CONTAINER_URL_ERROR.errorCode}",
                    defaultMessage = "Get debug container url error.",
                    params = arrayOf(record.errMsg)
                )
            }
            return record.debugUrl
        }
        logger.error("get debug container url timeout 5m, id=$id")
        throw ErrorCodeException(
            errorCode = "${ErrorCodeEnum.DEBUG_CONTAINER_URL_ERROR.errorCode}",
            defaultMessage = "Get debug container url error.",
            params = arrayOf("timeout 5m")
        )
    }

    fun fetchDebugStatus(
        debugId: Long
    ): String? {
        val statusInt = thirdPartyAgentDockerDebugDao.getDebugById(
            dslContext = dslContext,
            id = debugId
        )?.status ?: return null
        return PipelineTaskStatus.toStatus(statusInt).name
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ThirdPartyAgentDockerService::class.java)

        // 轮询间隔时间，单位为毫秒
        private const val THIRD_DOCKER_TASK_INTERVAL: Long = 2000
        private const val THIRD_DOCKER_TASK_MAX_POLLS = 150
    }
}
