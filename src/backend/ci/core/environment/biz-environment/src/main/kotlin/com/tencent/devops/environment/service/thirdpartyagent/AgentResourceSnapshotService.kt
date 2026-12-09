package com.tencent.devops.environment.service.thirdpartyagent

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.SecurityUtil
import com.tencent.devops.common.redis.RedisLock
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.environment.dao.thirdpartyagent.AgentResourceSnapshotDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.pojo.AgentResourceSnapshot
import com.tencent.devops.environment.service.NodeSpecService
import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.MeterRegistry
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

@Service
class AgentResourceSnapshotService @Autowired constructor(
    private val context: DSLContext,
    private val dao: AgentResourceSnapshotDao,
    private val agentDao: ThirdPartyAgentDao,
    private val redisOperation: RedisOperation,
    private val meterRegistry: MeterRegistry,
    private val nodeSpecService: NodeSpecService
) {
    companion object {
        private val logger = LoggerFactory.getLogger(AgentResourceSnapshotService::class.java)
        private const val CLEAN_LIMIT = 1000
        private const val CLEAN_LOCK_KEY = "environment:agent_resource_snapshot:clean_expired"
        private const val CLEAN_LOCK_EXPIRED_SECONDS = 50L

        /**
         * 上报失败计数。快照超过 [AgentResourceSnapshot.MAX_AGE_MILLIS] 即视为不可用，
         * 连续失败会让资源余量策略静默退化为"不按此项排除节点"，因此必须能被监控发现，而不是只埋在日志里。
         */
        private const val REPORT_FAILED_METRIC = "environment_agent_resource_snapshot_report_failed_total"
    }

    /** 按失败原因分别计数：invalid_secret / save_failed */
    private val reportFailedCounters = mutableMapOf<String, Counter>()

    private fun countReportFailed(reason: String) {
        val counter = synchronized(reportFailedCounters) {
            reportFailedCounters.getOrPut(reason) {
                Counter.builder(REPORT_FAILED_METRIC)
                    .description("Agent resource snapshot report failures that degrade remaining-resource scheduling")
                    .tag("reason", reason)
                    .register(meterRegistry)
            }
        }
        counter.increment()
    }

    /**
     * 保存调度用的资源剩余快照。
     * 这是监控上报的附加步骤：任何失败（参数、鉴权、解析、存储）都只记日志并计数，不影响原有监控上报链路。
     */
    fun report(projectId: String, agentHashId: String, secret: String, data: String) {
        if (projectId.isBlank() || agentHashId.isBlank() || secret.isBlank()) return
        try {
            val agent = agentDao.getAgentByProject(context, HashUtil.decodeIdToLong(agentHashId), projectId) ?: return
            if (agent.status != AgentStatus.IMPORT_OK.status) return
            if (SecurityUtil.decrypt(agent.secretKey) != secret) {
                logger.warn("report snapshot|$projectId|$agentHashId|invalid secret key")
                countReportFailed("invalid_secret")
                return
            }
            val (snapshot, hostSpec) = AgentResourceParser.parseWithSpec(data, agent.agentInstallPath)
            dao.save(context, projectId, agent.id, snapshot)
            val nodeId = agent.nodeId
            if (hostSpec != null && nodeId != null) {
                nodeSpecService.saveIfChanged(projectId, nodeId, agent.id, hostSpec)
            }
        } catch (ignore: Exception) {
            logger.warn("report snapshot|$projectId|$agentHashId|save failed", ignore)
            countReportFailed("save_failed")
        }
    }

    @Scheduled(initialDelay = 60000, fixedDelay = 60000)
    fun cleanExpired() {
        // 多实例部署时只需一个实例执行；读取时仍按 3 分钟有效期过滤，清理延迟不影响调度结果
        RedisLock(redisOperation, CLEAN_LOCK_KEY, CLEAN_LOCK_EXPIRED_SECONDS).use { lock ->
            if (!lock.tryLock()) {
                logger.info("$CLEAN_LOCK_KEY is locked, skip")
                return
            }
            val count = dao.cleanExpired(
                context = context,
                expiredBefore = System.currentTimeMillis() - AgentResourceSnapshot.MAX_AGE_MILLIS,
                limit = CLEAN_LIMIT
            )
            if (count > 0) {
                logger.info("cleanExpired|snapshot=$count")
            }
        }
    }
}
