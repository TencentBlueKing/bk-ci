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
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.pojo.NodeBaseInfo
import com.tencent.devops.environment.pojo.NodeWithPermission
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.utils.AgentStatusUtils
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

/**
 * 节点列表中 Agent 相关的运行信息（并发占用/上限、CPU 核数、内存）批量组装。
 * 核数/内存与当前并发占用全部直读 T_NODE_SPEC（1:1 扩展表，零 Redis 读、零监控 HTTP 依赖）。
 * 只有第三方构建机、创作流节点才有这些信息；部署节点、已释放/已销毁的创作流节点均为空。
 */
@Service
class NodeAgentRuntimeService @Autowired constructor(
    private val dslContext: DSLContext,
    private val thirdPartyAgentDao: ThirdPartyAgentDao,
    private val nodeSpecService: NodeSpecService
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
     * 批量加载当前页节点的 Agent 运行信息（核数/内存与当前并发占用统一直读 T_NODE_SPEC）。
     * @return key 为 nodeId；不适用的节点不在结果中
     */
    fun load(
        projectId: String,
        nodeRecords: Collection<TNodeRecord>,
        preloadedAgents: Map<Long, TEnvironmentThirdpartyAgentRecord>? = null
    ): Map<Long, NodeAgentRuntime> {
        val agentNodes = nodeRecords.filter {
            AgentStatusUtils.isAgentNode(it.nodeType) &&
                !AgentStatusUtils.isCreateNodeReleased(it.nodeType, it.nodeStatus)
        }.distinctBy { it.nodeId }
        if (agentNodes.isEmpty()) {
            return emptyMap()
        }
        val agentMap = preloadedAgents ?: thirdPartyAgentDao.loadLatestAgentsByNode(
            dslContext, projectId, agentNodes.map { it.nodeId }
        )
        if (agentMap.isEmpty()) {
            return emptyMap()
        }

        val validNodeIds = agentNodes.mapNotNull { if (agentMap.containsKey(it.nodeId)) it.nodeId else null }
        val specMap = nodeSpecService.listByNodeIds(projectId, validNodeIds)

        val result = mutableMapOf<Long, NodeAgentRuntime>()
        agentNodes.forEach { node ->
            val agent = agentMap[node.nodeId] ?: return@forEach
            val spec = specMap[node.nodeId]
            // 仅正常状态的节点才有当前占用；未安装、异常、正在准备、准备失败等状态取不到
            val isNormal = node.nodeStatus == NodeStatus.NORMAL.name
            result[node.nodeId] = NodeAgentRuntime(
                busyTaskSize = if (isNormal) spec?.busyTaskSize else null,
                parallelTaskCount = agent.parallelTaskCount,
                parallelTaskCountDefault = agent.parallelTaskCount == null,
                dockerBusyTaskSize = if (isNormal) spec?.dockerBusyTaskSize else null,
                dockerParallelTaskCount = agent.dockerParallelTaskCount,
                dockerParallelTaskCountDefault = agent.dockerParallelTaskCount == null,
                ncpus = spec?.ncpus,
                memTotal = spec?.memTotalDisplay,
                memTotalBytes = spec?.memTotalBytes?.toDouble()
            )
        }
        return result
    }

    fun transferNodeSpec(
        context: DSLContext,
        sourceProjectId: String,
        targetProjectId: String,
        nodeId: Long
    ) {
        nodeSpecService.transferNodeSpec(context, sourceProjectId, targetProjectId, nodeId)
    }

    fun deleteNodeSpecs(context: DSLContext, projectId: String, nodeIds: Collection<Long>) {
        nodeSpecService.deleteByNodeIds(context, projectId, nodeIds)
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

    fun fillRuntime(node: NodeBaseInfo, runtime: NodeAgentRuntime?): NodeBaseInfo {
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

    companion object {
        /** 构建并发当前占用 */
        const val SORT_BUSY_TASK_SIZE = "busyTaskSize"

        /** Docker 构建并发当前占用 */
        const val SORT_DOCKER_BUSY_TASK_SIZE = "dockerBusyTaskSize"

        /** CPU 核数 */
        const val SORT_NCPUS = "ncpus"

        /** 内存容量 */
        const val SORT_MEM_TOTAL = "memTotal"

        val HEARTBEAT_SORT_TYPES = setOf(SORT_BUSY_TASK_SIZE, SORT_DOCKER_BUSY_TASK_SIZE)
        val SPEC_SORT_TYPES = setOf(SORT_NCPUS, SORT_MEM_TOTAL)
        val RUNTIME_SORT_TYPES = HEARTBEAT_SORT_TYPES + SPEC_SORT_TYPES
    }
}

/** 展示信息和运行数据都取节点最新的未删除 Agent，大列表分批查询。 */
internal fun ThirdPartyAgentDao.loadLatestAgentsByNode(
    context: DSLContext,
    projectId: String,
    nodeIds: List<Long>
): Map<Long, TEnvironmentThirdpartyAgentRecord> {
    val latest = mutableMapOf<Long, TEnvironmentThirdpartyAgentRecord>()
    nodeIds.chunked(AGENT_QUERY_CHUNK_SIZE).forEach { ids ->
        getAgentsByNodeIds(context, ids, projectId).forEach { agent ->
            val nodeId = agent.nodeId
            if (nodeId != null && agent.status != AgentStatus.DELETE.status) {
                val previous = latest[nodeId]
                if (previous == null || previous.id < agent.id) latest[nodeId] = agent
            }
        }
    }
    return latest
}

private const val AGENT_QUERY_CHUNK_SIZE = 500
