package com.tencent.devops.dispatch.service

import com.tencent.devops.common.api.pojo.Zone
import com.tencent.devops.common.api.util.ApiUtil
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.dispatch.sdk.pojo.RedisBuild
import com.tencent.devops.common.dispatch.sdk.service.DispatchService
import com.tencent.devops.common.pipeline.type.agent.AgentDispatchType
import com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentDockerInfoDispatch
import com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentEnvDispatchType
import com.tencent.devops.dispatch.dao.DockerStartupDao
import com.tencent.devops.dispatch.dao.DockerStartupDao.Companion.CLOSED
import com.tencent.devops.dispatch.dao.DockerStartupDao.Companion.PENDING
import com.tencent.devops.dispatch.dao.DockerStartupDao.Companion.REASSIGNING
import com.tencent.devops.dispatch.dao.DockerStartupDao.Companion.TIMED_OUT
import com.tencent.devops.dispatch.dao.ThirdPartyAgentBuildDao
import com.tencent.devops.dispatch.exception.StaleDockerAssignment
import com.tencent.devops.dispatch.pojo.DockerWorkerRequest
import com.tencent.devops.dispatch.pojo.ThirdPartyAgentDispatchData
import com.tencent.devops.dispatch.pojo.ThirdPartyAgentDispatchDataSqlJson
import com.tencent.devops.dispatch.pojo.enums.PipelineTaskStatus
import com.tencent.devops.dispatch.pojo.thirdpartyagent.ThirdPartyBuildWithStatus
import com.tencent.devops.dispatch.utils.redis.ThirdPartyAgentBuildRedisUtils
import com.tencent.devops.environment.api.thirdpartyagent.ServiceThirdPartyAgentResource
import com.tencent.devops.model.dispatch.tables.records.TDispatchThirdpartyAgentBuildRecord
import com.tencent.devops.process.api.service.ServiceBuildResource
import java.time.LocalDateTime
import java.util.UUID
import org.jooq.DSLContext
import org.jooq.JSON
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

@Service
class DockerStartupService(
    private val dsl: DSLContext,
    private val startup: DockerStartupDao,
    private val builds: ThirdPartyAgentBuildDao,
    private val reassignment: AgentReassignmentService,
    private val dispatch: DispatchService,
    private val agentAuth: ThirdPartyAgentBuildRedisUtils,
    private val client: Client,
    private val redisOperation: RedisOperation,
    private val timeouts: DockerStartupTimeoutService
) {
    internal fun timeoutMinutes(record: TDispatchThirdpartyAgentBuildRecord): Long {
        val minutes = timeouts.getMinutes(record.projectId)
        // 未领单只会触发换机，timeout 内部校验凭据。已领单还要保护未参与换机的 Docker 原机回队时间。
        if (record.status == PipelineTaskStatus.QUEUE.status) return minutes ?: CLAIM_TIMEOUT_MINUTES
        return minutes?.takeIf { isManaged(record) } ?: WORKER_TIMEOUT_MINUTES
    }

    fun confirm(worker: DockerWorkerRequest): Boolean =
        worker.attemptId.startsWith(DockerWorkerRequest.PREFIX) && startup.confirm(dsl, worker)

    internal fun eligible(data: ThirdPartyAgentDispatchData, envId: Long?): Boolean {
        if (!data.dockerStartupAllowed) return false
        val env = data.dispatchType as? ThirdPartyAgentEnvDispatchType ?: return false
        val docker = env.dockerInfo ?: return false
        val credential = docker.credential
        return envId != null && data.executeCount != null && !env.hasReuseMutex() &&
            env.workspace.isNullOrBlank() && data.ignoreEnvAgentIds.isNullOrEmpty() &&
            credential?.user.isNullOrBlank() && credential?.password.isNullOrBlank()
    }

    fun enqueue(
        data: ThirdPartyAgentDispatchData,
        agentId: String,
        envId: Long?,
        save: (DSLContext, ThirdPartyAgentDispatchData) -> Unit
    ) {
        val retry = data.isStartupReassignment()
        if (!retry && !eligible(data, envId)) {
            save(dsl, data)
            return
        }
        val env = data.dispatchType as ThirdPartyAgentEnvDispatchType
        val id = DockerWorkerRequest.PREFIX + UUID.randomUUID()
        val request = if (retry) {
            if (envId == null || HashUtil.decodeIdToLong(env.envName) != envId ||
                agentId in data.ignoreEnvAgentIds.orEmpty()
            ) throw StaleDockerAssignment()
            null
        } else {
            // 按首次解析出的环境 ID 重排，不能因同名环境变更而跨环境。保留共享项目、并发和调度条件。
            val snapshot = data.genSqlJsonData().copy(
                id = id,
                secretKey = "",
                dispatchType = env.copy(
                    envName = HashUtil.encodeLongId(requireNotNull(envId)),
                    agentType = AgentDispatchType.ID
                ),
                ignoreEnvAgentIds = setOf(agentId)
            )
            JSON.json(JsonUtil.toJson(snapshot, false))
        }
        requireNotNull(env.dockerInfo)
        val prepared = data.copy(id = id, secretKey = ApiUtil.randomSecretKey())
        register(prepared)
        try {
            dsl.transaction { cfg ->
                val tx = DSL.using(cfg)
                if (!startup.bind(tx, data, agentId, id, request)) throw StaleDockerAssignment()
                save(tx, prepared)
            }
        } catch (e: Exception) {
            revoke(id, prepared.secretKey)
            throw e
        }
    }

    private fun register(data: ThirdPartyAgentDispatchData) {
        val count = requireNotNull(data.executeCount)
        val name = data.vmName?.takeIf { it.isNotBlank() } ?: "Dispatcher-sdk-" + data.vmSeqId
        val build = RedisBuild(
            vmName = DockerWorkerRequest.vmName(data.id, count, name),
            projectId = data.projectId,
            pipelineId = data.pipelineId,
            buildId = data.buildId,
            vmSeqId = data.vmSeqId,
            channelCode = data.channelCode,
            zone = Zone.SHENZHEN,
            atoms = data.atoms,
            executeCount = count
        )
        dispatch.registerBuildAuth(data.id, data.secretKey, build)
    }

    private fun revoke(id: String, secret: String) {
        try {
            dispatch.revokeBuildAuth(id, secret)
        } catch (e: Exception) {
            logger.warn("Failed to expire Docker credential {}", id)
        }
    }

    private fun retireAgent(record: TDispatchThirdpartyAgentBuildRecord, data: ThirdPartyAgentDispatchData) {
        try {
            val owner = (data.dispatchType as ThirdPartyAgentEnvDispatchType).envProjectId
                ?.takeIf { it.isNotBlank() } ?: record.projectId
            val agent = client.get(ServiceThirdPartyAgentResource::class)
                .getAgentById(owner, record.agentId).data ?: return
            agentAuth.deleteThirdPartyBuild(agent.secretKey, record.agentId, record.buildId, record.vmSeqId)
        } catch (e: Exception) {
            logger.warn("Failed to expire agent credentials for build={} agent={}", record.buildId, record.agentId)
        }
    }

    /** true 仅表示应继续原来的结束流程。迟到回调、重复回调和已转入换机的回调直接丢弃。 */
    fun acceptFinish(
        record: TDispatchThirdpartyAgentBuildRecord?,
        agentId: String,
        info: ThirdPartyBuildWithStatus
    ): Boolean {
        val reported = info.dockerBuildInfo?.agentId
        val credential = record?.credential()
        if (credential == null) return reported?.startsWith(DockerWorkerRequest.PREFIX) != true
        if (record.agentId != agentId || record.projectId != info.projectId ||
            record.executeCount != info.executeCount || credential.agentId != reported
        ) return false
        return resolve(record, credential, info) == Resolution.FINISH
    }

    fun timeout(record: TDispatchThirdpartyAgentBuildRecord, minutes: Long = timeoutMinutes(record)): Boolean {
        val credential = record.credential() ?: return false
        val resolution = resolve(record, credential, null, minutes)
        if (resolution == Resolution.FINISH) {
            val result = client.get(ServiceBuildResource::class).workerBuildFinish(
                projectId = record.projectId,
                pipelineId = record.pipelineId,
                buildId = record.buildId,
                vmSeqId = record.vmSeqId,
                nodeHashId = record.nodeId?.let { HashUtil.encodeLongId(it) },
                executeCount = record.executeCount,
                createMode = false,
                simpleResult = startupTimeoutResult()
            )
            if (result.isOk()) close(record)
        }
        return true
    }

    private enum class Resolution { HANDLED, FINISH }

    // 报到、超时与 Agent 退出争用同一行。事务内仅写库，提交后才投递消息或通知 Process。
    private fun resolve(
        record: TDispatchThirdpartyAgentBuildRecord,
        credential: ThirdPartyAgentDockerInfoDispatch,
        finish: ThirdPartyBuildWithStatus?,
        timeoutMinutes: Long? = null
    ): Resolution {
        val now = LocalDateTime.now()
        var retry: ThirdPartyAgentDispatchData? = null
        var reassigned = false
        val unclaimed = record.status == PipelineTaskStatus.QUEUE.status
        val resolution = dsl.transactionResult { cfg ->
            val tx = DSL.using(cfg)
            val row = startup.lock(tx, record) ?: return@transactionResult Resolution.HANDLED
            if (row.attemptId != credential.agentId || row.agentId != record.agentId || row.phase == CLOSED) {
                return@transactionResult Resolution.HANDLED
            }
            if (row.phase == TIMED_OUT) {
                // 通知 Process 失败时由下一轮监控补发。等待期间仍然拒绝报到。
                if (finish != null || row.updatedTime.plusMinutes(3).isAfter(now)) {
                    return@transactionResult Resolution.HANDLED
                }
                startup.transition(tx, row, TIMED_OUT)
                return@transactionResult Resolution.FINISH
            }
            if (row.phase == REASSIGNING) {
                if (finish == null && !unclaimed) retry = record.restore(row.request)
                return@transactionResult Resolution.HANDLED
            }
            if (finish == null && row.phase != PENDING) return@transactionResult Resolution.HANDLED
            if (unclaimed && !builds.withdrawUnclaimed(tx, record)) return@transactionResult Resolution.HANDLED
            if (record.status == PipelineTaskStatus.FAILURE.status) return@transactionResult Resolution.HANDLED
            if (row.phase == PENDING && row.request != null &&
                (finish == null || finish.success || finish.isStartupError())
            ) {
                val data = record.restore(row.request)
                startup.transition(tx, row, REASSIGNING)
                if (!unclaimed) builds.updateStatus(tx, record.id, PipelineTaskStatus.FAILURE, null)
                retry = data
                reassigned = true
                return@transactionResult Resolution.HANDLED
            }
            if (finish == null) {
                startup.transition(tx, row, TIMED_OUT)
            } else {
                startup.transition(tx, row, CLOSED)
                val status = if (finish.success) PipelineTaskStatus.DONE else PipelineTaskStatus.FAILURE
                builds.updateStatus(tx, record.id, status, null)
            }
            Resolution.FINISH
        }
        if (resolution == Resolution.FINISH || reassigned) {
            revoke(credential.agentId, credential.secretKey)
        }
        retry?.let {
            logger.info(
                "Request agent reassignment, build={} vm={} oldAgent={}",
                record.buildId, record.vmSeqId, record.agentId
            )
            try {
                reassignment.wake(it, reassigned, unclaimed, timeoutMinutes)
            } finally {
                if (reassigned) retireAgent(record, it)
            }
        }
        return resolution
    }

    // 这些混合错误码也可能表示镜像、账号或参数错误。没有明确的宿主机故障信息时保持原失败行为。
    private fun ThirdPartyBuildWithStatus.isStartupError(): Boolean {
        val code = error?.errorCode ?: return false
        if (code in STARTUP_ERRORS) return true
        if (code !in MIXED_DOCKER_ERRORS) return false
        val reason = message.orEmpty() + " " + error?.errorMessage.orEmpty()
        if (code == 2128060 && reason.contains("mkdir ", true) && reason.contains("permission denied", true)) {
            return true
        }
        return HOST_ERRORS.any { reason.contains(it, true) }
    }

    fun close(
        record: TDispatchThirdpartyAgentBuildRecord,
        status: PipelineTaskStatus? = null,
        timeInterval: Long? = null
    ): TDispatchThirdpartyAgentBuildRecord? {
        val credential = record.credential() ?: return null
        val current = dsl.transactionResult { cfg ->
            val tx = DSL.using(cfg)
            val row = startup.lock(tx, record)
            // 只有换机与关机交错时，才需要重新读取领单和鉴权信息。
            val target = if (row != null && row.attemptId != credential.agentId) {
                builds.get(tx, record.buildId, record.vmSeqId, record.executeCount) ?: record
            } else {
                record
            }
            if (row != null && row.phase != CLOSED) startup.transition(tx, row, CLOSED)
            if (status != null) builds.updateStatus(tx, target.id, status, timeInterval)
            target
        }
        val auth = if (current === record) credential else current.credential()
        if (auth != null) revoke(auth.agentId, auth.secretKey)
        return current
    }

    private fun TDispatchThirdpartyAgentBuildRecord.restore(request: JSON) = ThirdPartyAgentDispatchData(
        projectId, pipelineId, buildId, vmSeqId,
        JsonUtil.to(request.data(), ThirdPartyAgentDispatchDataSqlJson::class.java)
    )

    fun isManaged(record: TDispatchThirdpartyAgentBuildRecord) = record.credential() != null

    private fun TDispatchThirdpartyAgentBuildRecord.credential(): ThirdPartyAgentDockerInfoDispatch? {
        val json = dockerInfo?.data() ?: return null
        if (!json.contains(DockerWorkerRequest.PREFIX)) return null
        return JsonUtil.to(json, ThirdPartyAgentDockerInfoDispatch::class.java)
            .takeIf { it.agentId.startsWith(DockerWorkerRequest.PREFIX) }
    }

    @Scheduled(cron = "0 15 * * * ?")
    fun cleanup() {
        // 只回收终态记录，不能仅按年龄删除仍在运行的构建。
        // 定时任务只需每轮一个实例执行，SET NX EX 自动到期，无需脚本解锁。
        if (!redisOperation.setNxEx("dispatch:docker:startup:cleanup", "1", 300L)) return
        do {
            val deleted = startup.deleteExpired(dsl)
        } while (deleted == DockerStartupDao.CLEANUP_BATCH)
    }

    companion object {
        private const val CLAIM_TIMEOUT_MINUTES = 3L
        private const val WORKER_TIMEOUT_MINUTES = 10L
        private val logger = LoggerFactory.getLogger(DockerStartupService::class.java)

        // Agent ErrorEnum.go：初始化、Docker 客户端、临时目录、容器创建/启动/运行错误。排除拉镜像、凭据及参数错误。
        private val MIXED_DOCKER_ERRORS = setOf(2128050, 2128051, 2128053, 2128060)
        private val HOST_ERRORS = listOf(
            "cannot connect to the docker daemon", "no space left on device", "read-only file system",
            "dial unix /var/run/docker.sock: connect:", "executable file not found"
        )
        private val STARTUP_ERRORS = setOf(2128047, 2128048, 2128049, 2128052, 2128054, 2128055, 2128056, 2128058)
    }
}
