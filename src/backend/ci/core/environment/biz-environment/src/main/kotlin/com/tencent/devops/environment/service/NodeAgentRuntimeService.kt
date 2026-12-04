/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of
 * the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.environment.service

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.pojo.NodeWithPermission
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.service.thirdpartyagent.AgentMetricService
import com.tencent.devops.environment.utils.AgentStatusUtils
import com.tencent.devops.environment.utils.ThirdPartyAgentHeartbeatUtils
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import kotlin.math.abs

/**
 * 节点列表中 Agent 相关的运行信息（并发占用/上限、CPU 核数、内存）批量组装。
 * 只有第三方构建机、创作流节点才有这些信息；部署节点、已释放/已销毁的创作流节点均为空。
 */
@Service
class NodeAgentRuntimeService @Autowired constructor(
    private val dslContext: DSLContext,
    private val thirdPartyAgentDao: ThirdPartyAgentDao,
    private val thirdPartyAgentHeartbeatUtils: ThirdPartyAgentHeartbeatUtils,
    private val agentMetricService: AgentMetricService
) {

    data class NodeAgentRuntime(
        val busyTaskSize: Int?,
        val parallelTaskCount: Int?,
        val parallelTaskCountDefault: Boolean,
        val dockerBusyTaskSize: Int?,
        val dockerParallelTaskCount: Int?,
        val dockerParallelTaskCountDefault: Boolean,
        val ncpus: Int?,
        val memTotal: String?,
        val memTotalBytes: Double?
    )

    /**
     * 批量加载节点的 Agent 运行信息
     * @param needHeartbeat 是否读取心跳（当前占用）
     * @param needHostInfo 是否查询主机信息（核数/内存）
     * @return key 为 nodeId；不适用的节点不在结果中
     */
    fun load(
        projectId: String,
        nodeRecords: Collection<TNodeRecord>,
        needHeartbeat: Boolean = true,
        needHostInfo: Boolean = true
    ): Map<Long, NodeAgentRuntime> {
        val agentNodes = nodeRecords.filter {
            AgentStatusUtils.isAgentNode(it.nodeType) &&
                !AgentStatusUtils.isCreateNodeReleased(it.nodeType, it.nodeStatus)
        }.distinctBy { it.nodeId }
        if (agentNodes.isEmpty()) {
            return emptyMap()
        }
        val agentMap = loadAgents(projectId, agentNodes.map { it.nodeId })
        if (agentMap.isEmpty()) {
            return emptyMap()
        }

        // 仅正常状态的节点才有当前占用；未安装、异常、正在准备、准备失败等状态取不到
        val heartbeats = if (needHeartbeat) {
            val normalAgentIds = agentNodes.filter { it.nodeStatus == NodeStatus.NORMAL.name }
                .mapNotNull { agentMap[it.nodeId]?.id }
            thirdPartyAgentHeartbeatUtils.getNewHeartbeats(projectId, normalAgentIds)
        } else {
            emptyMap()
        }

        val hostInfos = if (needHostInfo) {
            try {
                agentMetricService.queryHostInfos(
                    projectId = projectId,
                    agentHashIds = agentMap.values.map { HashUtil.encodeLongId(it.id) }
                )
            } catch (e: Throwable) {
                logger.warn("[$projectId]|batch query agent host info failed", e)
                emptyMap()
            }
        } else {
            emptyMap()
        }

        val result = mutableMapOf<Long, NodeAgentRuntime>()
        agentNodes.forEach { node ->
            val agent = agentMap[node.nodeId] ?: return@forEach
            val heartbeat = if (node.nodeStatus == NodeStatus.NORMAL.name) heartbeats[agent.id] else null
            val hostInfo = hostInfos[HashUtil.encodeLongId(agent.id)]
            val ncpus = hostInfo?.nCpus?.trim()?.toDoubleOrNull()?.toInt()?.takeIf { it > 0 }
            val memBytes = parseMemBytes(hostInfo?.memTotal)
            result[node.nodeId] = NodeAgentRuntime(
                busyTaskSize = heartbeat?.busyTaskSize,
                parallelTaskCount = agent.parallelTaskCount,
                parallelTaskCountDefault = agent.parallelTaskCount == null,
                dockerBusyTaskSize = heartbeat?.dockerBusyTaskSize,
                dockerParallelTaskCount = agent.dockerParallelTaskCount,
                dockerParallelTaskCountDefault = agent.dockerParallelTaskCount == null,
                ncpus = ncpus,
                memTotal = if (memBytes != null) hostInfo?.memTotal?.trim() else null,
                memTotalBytes = memBytes
            )
        }
        return result
    }

    /**
     * 运行信息搜索：当前占用、核数精确匹配；内存按展示的数字精确匹配，单位不参与
     */
    fun matchRuntimeFilter(
        runtime: NodeAgentRuntime?,
        ncpus: Int?,
        memTotal: String?,
        busyTaskSize: Int? = null,
        dockerBusyTaskSize: Int? = null
    ): Boolean {
        val hasHostFilter = ncpus != null || !memTotal.isNullOrBlank()
        val hasTaskFilter = busyTaskSize != null || dockerBusyTaskSize != null
        if (!hasHostFilter && !hasTaskFilter) {
            return true
        }
        if (runtime == null) {
            return false
        }
        if (busyTaskSize != null && runtime.busyTaskSize != busyTaskSize) {
            return false
        }
        if (dockerBusyTaskSize != null && runtime.dockerBusyTaskSize != dockerBusyTaskSize) {
            return false
        }
        if (ncpus != null && runtime.ncpus != ncpus) {
            return false
        }
        if (!memTotal.isNullOrBlank()) {
            val target = memTotal.trim().toDoubleOrNull() ?: return false
            val actual = parseMemNumber(runtime.memTotal) ?: return false
            if (abs(actual - target) > EPSILON) {
                return false
            }
        }
        return true
    }

    /**
     * 按运行信息排序，没有值的行无论升序降序都排在最后；相同值保持原有顺序
     */
    fun <T> sortByRuntime(
        items: List<T>,
        sortType: String,
        collation: String?,
        runtimeOf: (T) -> NodeAgentRuntime?
    ): List<T> {
        val (withValue, withoutValue) = items.map { it to sortValue(runtimeOf(it), sortType) }
            .partition { it.second != null }
        val sorted = if (collation == "ASC") {
            withValue.sortedBy { it.second }
        } else {
            withValue.sortedByDescending { it.second }
        }
        return sorted.map { it.first } + withoutValue.map { it.first }
    }

    fun fillRuntime(node: NodeWithPermission, runtime: NodeAgentRuntime?): NodeWithPermission {
        if (runtime == null) {
            return node
        }
        return node.copy(
            busyTaskSize = runtime.busyTaskSize,
            parallelTaskCount = runtime.parallelTaskCount,
            parallelTaskCountDefault = runtime.parallelTaskCountDefault,
            dockerBusyTaskSize = runtime.dockerBusyTaskSize,
            dockerParallelTaskCount = runtime.dockerParallelTaskCount,
            dockerParallelTaskCountDefault = runtime.dockerParallelTaskCountDefault,
            ncpus = runtime.ncpus,
            memTotal = runtime.memTotal
        )
    }

    private fun sortValue(runtime: NodeAgentRuntime?, sortType: String): Double? {
        runtime ?: return null
        return when (sortType) {
            SORT_BUSY_TASK_SIZE -> runtime.busyTaskSize?.toDouble()
            SORT_DOCKER_BUSY_TASK_SIZE -> runtime.dockerBusyTaskSize?.toDouble()
            SORT_NCPUS -> runtime.ncpus?.toDouble()
            SORT_MEM_TOTAL -> runtime.memTotalBytes
            else -> null
        }
    }

    private fun loadAgents(projectId: String, nodeIds: List<Long>): Map<Long, TEnvironmentThirdpartyAgentRecord> {
        val result = mutableMapOf<Long, TEnvironmentThirdpartyAgentRecord>()
        nodeIds.chunked(QUERY_CHUNK_SIZE).forEach { ids ->
            thirdPartyAgentDao.getAgentsByNodeIds(dslContext, ids, projectId)
                .filter { it.nodeId != null && it.status != AgentStatus.DELETE.status }
                .forEach { agent ->
                    val exist = result[agent.nodeId]
                    // 同一节点存在多条记录时取最新的一条
                    if (exist == null || exist.id < agent.id) {
                        result[agent.nodeId] = agent
                    }
                }
        }
        return result
    }

    companion object {
        private val logger = LoggerFactory.getLogger(NodeAgentRuntimeService::class.java)

        /** 构建并发当前占用 */
        const val SORT_BUSY_TASK_SIZE = "busyTaskSize"

        /** Docker 构建并发当前占用 */
        const val SORT_DOCKER_BUSY_TASK_SIZE = "dockerBusyTaskSize"

        /** CPU 核数 */
        const val SORT_NCPUS = "ncpus"

        /** 内存容量 */
        const val SORT_MEM_TOTAL = "memTotal"

        val RUNTIME_SORT_TYPES = setOf(SORT_BUSY_TASK_SIZE, SORT_DOCKER_BUSY_TASK_SIZE, SORT_NCPUS, SORT_MEM_TOTAL)
        val HOST_INFO_SORT_TYPES = setOf(SORT_NCPUS, SORT_MEM_TOTAL)

        private const val QUERY_CHUNK_SIZE = 500
        private const val EPSILON = 1e-6
        private val WHITESPACE = Regex("\\s+")
        private val UNIT_MULTIPLIER = mapOf(
            "B" to 1.0,
            "KB" to 1024.0,
            "MB" to 1024.0 * 1024,
            "GB" to 1024.0 * 1024 * 1024,
            "TB" to 1024.0 * 1024 * 1024 * 1024
        )

        /**
         * 取内存展示值中的数字部分，如 "16.0 GB" -> 16.0
         */
        fun parseMemNumber(mem: String?): Double? {
            return mem?.trim()?.split(WHITESPACE)?.firstOrNull()?.toDoubleOrNull()
        }

        /**
         * 将内存展示值（NumberUtils.byteToString 格式）换算为字节数，0 或无法解析时返回 null
         */
        fun parseMemBytes(mem: String?): Double? {
            if (mem.isNullOrBlank()) {
                return null
            }
            val parts = mem.trim().split(WHITESPACE)
            val number = parts.firstOrNull()?.toDoubleOrNull() ?: return null
            if (number <= 0) {
                return null
            }
            val multiplier = UNIT_MULTIPLIER[parts.getOrNull(1)?.uppercase()] ?: 1.0
            return number * multiplier
        }
    }
}
