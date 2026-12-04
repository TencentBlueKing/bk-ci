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

package com.tencent.devops.environment.dao

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.environment.constant.T_NODE_NODE_ID
import com.tencent.devops.environment.pojo.NodeFetchReq
import com.tencent.devops.environment.pojo.enums.NodeOperatorStatus
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.utils.AgentStatusUtils
import com.tencent.devops.model.environment.tables.TEnvironmentThirdpartyAgent
import com.tencent.devops.model.environment.tables.TNode
import com.tencent.devops.model.environment.tables.TNodeTags
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.OrderField
import org.jooq.Record
import org.jooq.Record1
import org.jooq.Result
import org.jooq.SelectConditionStep
import org.jooq.TableField
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.LocalDateTime

@Suppress("ALL")
@Repository
class NodeDao {
    fun updateDevopsAgentVersionByNodeId(dslContext: DSLContext, nodeId: Long, agentVersion: String) {
        with(TNode.T_NODE) {
            dslContext.update(this)
                .set(AGENT_VERSION, agentVersion)
                .where(NODE_ID.eq(nodeId))
                .execute()
        }
    }

    fun updateProjectId(
        dslContext: DSLContext,
        sourceProjectId: String,
        targetProjectId: String,
        nodeId: Long
    ): Int {
        return with(TNode.T_NODE) {
            dslContext.update(this)
                .set(PROJECT_ID, targetProjectId)
                .where(PROJECT_ID.eq(sourceProjectId))
                .and(NODE_ID.eq(nodeId))
                .execute()
        }
    }

    fun get(dslContext: DSLContext, projectId: String, nodeId: Long): TNodeRecord? {
        with(TNode.T_NODE) {
            return dslContext.selectFrom(this)
                .where(NODE_ID.eq(nodeId))
                .and(PROJECT_ID.eq(projectId))
                .fetchOne()
        }
    }

    fun listNodesWithPageLimitAndSearchCondition(
        dslContext: DSLContext,
        projectId: String,
        limit: Int?,
        offset: Int?,
        nodeIp: String?,
        displayName: String?,
        createdUser: String?,
        lastModifiedUser: String?,
        keywords: String?,
        nodeType: NodeType?,
        nodeStatus: NodeStatus?,
        agentVersion: String?,
        osName: String?,
        latestBuildPipelineId: String?,
        latestBuildTimeStart: Long?,
        latestBuildTimeEnd: Long?,
        sortType: String?,
        collation: String?,
        tagValueIds: Set<Long>?,
        operatorStatus: NodeOperatorStatus? = null,
        nodeIpList: Set<String>? = null,
        nodeIds: List<Long>? = null,
        parallelTaskCount: String? = null,
        dockerParallelTaskCount: String? = null
    ): List<TNodeRecord> {
        return with(TNode.T_NODE) {
            val dsl = dslContext.select(*TNode.T_NODE.fields()).from(this)
            if (!tagValueIds.isNullOrEmpty()) {
                dsl.leftJoin(TNodeTags.T_NODE_TAGS).on(NODE_ID.eq(TNodeTags.T_NODE_TAGS.NODE_ID))
            }
            val query = dsl.where(PROJECT_ID.eq(projectId))
            conditions(
                keywords = keywords,
                query = query,
                nodeIp = nodeIp,
                displayName = displayName,
                createdUser = createdUser,
                lastModifiedUser = lastModifiedUser,
                nodeType = nodeType,
                nodeStatus = nodeStatus,
                agentVersion = agentVersion,
                osName = osName,
                latestBuildPipelineId = latestBuildPipelineId,
                latestBuildTimeStart = latestBuildTimeStart,
                latestBuildTimeEnd = latestBuildTimeEnd,
                sortType = sortType,
                collation = collation,
                tagValueIds = tagValueIds,
                // 指定节点范围（如按创作流节点类型过滤），为空时不限制
                nodeIds = nodeIds,
                operatorStatus = operatorStatus,
                nodeIpList = nodeIpList,
                projectId = projectId,
                parallelTaskCount = parallelTaskCount,
                dockerParallelTaskCount = dockerParallelTaskCount
            )
            if (limit != null) {
                query.limit(limit).offset(offset ?: 0).fetchInto(this)
            } else {
                query.fetchInto(this)
            }
        }
    }

    private fun <T : Record> TNode.conditions(
        keywords: String?,
        query: SelectConditionStep<T>,
        nodeIp: String?,
        displayName: String?,
        createdUser: String?,
        lastModifiedUser: String?,
        nodeType: NodeType?,
        nodeStatus: NodeStatus?,
        agentVersion: String?,
        osName: String?,
        latestBuildPipelineId: String?,
        latestBuildTimeStart: Long?,
        latestBuildTimeEnd: Long?,
        sortType: String?,
        collation: String?,
        tagValueIds: Set<Long>?,
        nodeIds: List<Long>? = null,
        operatorStatus: NodeOperatorStatus? = null,
        nodeIpList: Set<String>? = null,
        projectId: String? = null,
        parallelTaskCount: String? = null,
        dockerParallelTaskCount: String? = null,
        parallelAsExists: Boolean = false
    ) {
        if (!parallelTaskCount.isNullOrBlank()) {
            query.and(
                parallelTaskCountCondition(
                    projectId = projectId,
                    value = parallelTaskCount,
                    field = TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT.PARALLEL_TASK_COUNT,
                    asExists = parallelAsExists
                )
            )
        }
        if (!dockerParallelTaskCount.isNullOrBlank()) {
            query.and(
                parallelTaskCountCondition(
                    projectId = projectId,
                    value = dockerParallelTaskCount,
                    field = TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT.DOCKER_PARALLEL_TASK_COUNT,
                    asExists = parallelAsExists
                )
            )
        }
        if (!keywords.isNullOrEmpty()) {
            query.and(NODE_IP.like("%$keywords%").or(DISPLAY_NAME.like("%$keywords%")))
        }
        if (!nodeIp.isNullOrEmpty()) {
            // 支持多 IP 搜索：以英文逗号分隔多个 IP；单 IP 沿用模糊匹配以保持向后兼容，
            // 多 IP 走精确 IN 匹配（更贴合"批量精确查找"的实际使用场景，性能也更好）
            val nodeIps = nodeIp.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            when {
                nodeIps.size == 1 -> query.and(NODE_IP.like("%${nodeIps[0]}%"))
                nodeIps.size > 1 -> query.and(NODE_IP.`in`(nodeIps))
            }
        } else if (!nodeIpList.isNullOrEmpty()) {
            query.and(NODE_IP.`in`(nodeIpList))
        }
        if (!displayName.isNullOrEmpty()) {
            query.and(DISPLAY_NAME.like("%$displayName%"))
        }
        if (!createdUser.isNullOrEmpty()) {
            query.and(CREATED_USER.like("%$createdUser%"))
        }
        if (!lastModifiedUser.isNullOrEmpty()) {
            query.and(LAST_MODIFY_USER.like("%$lastModifiedUser%"))
        }
        if (nodeType != null) {
            query.and(NODE_TYPE.eq(nodeType.name))
        } else {
            /*除非特别指定，暂不显示内部NodeType类型*/
            query.and(NODE_TYPE.`in`(NodeType.coreTypesName()))
        }
        if (nodeStatus != null) {
            query.and(NODE_STATUS.eq(nodeStatus.name))
        }
        // 操作人状态过滤：等值匹配 OPERATOR_STATUS 列；列由 CMDB / CC 同步任务每周期回写
        if (operatorStatus != null) {
            query.and(OPERATOR_STATUS.eq(operatorStatus.code))
        }
        if (!agentVersion.isNullOrEmpty()) {
            query.and(AGENT_VERSION.like("%$agentVersion%"))
        }
        if (!osName.isNullOrEmpty()) {
            query.and(OS_NAME.like("%$osName%"))
        }
        if (!latestBuildPipelineId.isNullOrEmpty()) {
            query.and(LAST_BUILD_PIPELINE_ID.like("%$latestBuildPipelineId%"))
        }

        if (latestBuildTimeStart != null && latestBuildTimeStart > 0) {
            query.and(LAST_BUILD_TIME.ge(Timestamp(latestBuildTimeStart).toLocalDateTime()))
        }
        if (latestBuildTimeEnd != null && latestBuildTimeEnd > 0) {
            query.and(LAST_BUILD_TIME.le(Timestamp(latestBuildTimeEnd).toLocalDateTime()))
        }
        if (!tagValueIds.isNullOrEmpty()) {
            query.and(TNodeTags.T_NODE_TAGS.TAG_VALUE_ID.`in`(tagValueIds))
        }
        if (!nodeIds.isNullOrEmpty()) {
            query.and(NODE_ID.`in`(nodeIds))
        }
        when (sortType) {
            /*别名*/"displayName" -> query.orderBy(DISPLAY_NAME.transferOrder(collation))
            /*IP*/"nodeIp" -> query.orderBy(NODE_IP.transferOrder(collation))
            /*操作系统*/"osName" -> query.orderBy(OS_NAME.transferOrder(collation))
            /*Agent 状态*/"nodeStatus" -> query.orderBy(NODE_STATUS.transferOrder(collation))
            /*导入人*/"createdUser" -> query.orderBy(CREATED_USER.transferOrder(collation))
            /*最近修改人*/"lastModifiedUser" -> query.orderBy(LAST_MODIFY_USER.transferOrder(collation))
            /*最近修改时间*/"lastModifiedTime" -> query.orderBy(LAST_MODIFY_TIME.transferOrder(collation))
            /*用途*/"nodeType" -> query.orderBy(NODE_TYPE.transferOrder(collation))
            /*最近执行流水线*/"latestBuildPipelineId" -> query.orderBy(
            LAST_BUILD_PIPELINE_ID.transferOrder(
                collation
            )
        )
            /*最近执行时间*/"latestBuildTime" -> query.orderBy(LAST_BUILD_TIME.transferOrder(collation))
            else -> query.orderBy(LAST_MODIFY_TIME.desc())
        }
    }

    private fun <T> Field<T>.transferOrder(collation: String?): OrderField<T> {
        return if (collation == "ASC") {
            this.asc()
        } else {
            this.desc()
        }
    }

    /**
     * 并发上限搜索：
     * - DEFAULT：只命中库里为空（未配置，调度按默认 4 执行）的节点
     * - 整数（含 0 不限）：只命中明确配置为该值的节点
     * 仅第三方构建机/创作流节点参与，已释放/已销毁的创作流节点不命中
     *
     * asExists：
     * - false（分页）：IN 子查询，MySQL 转为以 agent 表驱动的 semi-join，命中少时也不会沿排序索引扫全表
     * - true（count）：EXISTS 相关子查询，避免 semi-join 与授权节点大 IN 列表叠加时的退化（实测 1.2s → 70ms）
     */
    private fun TNode.parallelTaskCountCondition(
        projectId: String?,
        value: String,
        field: TableField<TEnvironmentThirdpartyAgentRecord, Int>,
        asExists: Boolean = false
    ): Condition {
        val agent = TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT
        val valueCondition = if (value.trim().equals(NodeFetchReq.PARALLEL_TASK_COUNT_DEFAULT, ignoreCase = true)) {
            field.isNull
        } else {
            val count = value.trim().toIntOrNull()?.takeIf { it >= 0 } ?: return DSL.falseCondition()
            field.eq(count)
        }
        var subCondition = agent.NODE_ID.isNotNull
            .and(agent.STATUS.ne(AgentStatus.DELETE.status))
            .and(valueCondition)
        if (!projectId.isNullOrBlank()) {
            subCondition = subCondition.and(agent.PROJECT_ID.eq(projectId))
        }
        return if (asExists) {
            DSL.exists(DSL.selectOne().from(agent).where(agent.NODE_ID.eq(NODE_ID)).and(subCondition))
        } else {
            NODE_ID.`in`(DSL.select(agent.NODE_ID).from(agent).where(subCondition))
        }
            .and(NODE_TYPE.`in`(AgentStatusUtils.AGENT_NODE_TYPES))
            .andNot(
                NODE_TYPE.eq(NodeType.CREATE.name)
                    .and(NODE_STATUS.`in`(AgentStatusUtils.CREATE_NODE_RELEASED_STATUS))
            )
    }

    fun countForAuthWithSearchCondition(
        dslContext: DSLContext,
        projectId: String?,
        nodeIp: String?,
        displayName: String?,
        createdUser: String?,
        lastModifiedUser: String?,
        keywords: String?,
        nodeType: NodeType?,
        nodeStatus: NodeStatus?,
        agentVersion: String?,
        osName: String?,
        latestBuildPipelineId: String?,
        latestBuildTimeStart: Long?,
        latestBuildTimeEnd: Long?,
        sortType: String?,
        collation: String?,
        tagValueIds: Set<Long>?,
        nodeIds: List<Long>? = null,
        operatorStatus: NodeOperatorStatus? = null,
        nodeIpList: Set<String>? = null,
        parallelTaskCount: String? = null,
        dockerParallelTaskCount: String? = null
    ): Int {
        with(TNode.T_NODE) {
            val dsl = dslContext.selectCount().from(TNode.T_NODE)
            if (!tagValueIds.isNullOrEmpty()) {
                dsl.leftJoin(TNodeTags.T_NODE_TAGS).on(NODE_ID.eq(TNodeTags.T_NODE_TAGS.NODE_ID))
            }
            val query = dsl.where(PROJECT_ID.eq(projectId))
            conditions(
                keywords = keywords,
                query = query,
                nodeIp = nodeIp,
                displayName = displayName,
                createdUser = createdUser,
                lastModifiedUser = lastModifiedUser,
                nodeType = nodeType,
                nodeStatus = nodeStatus,
                agentVersion = agentVersion,
                osName = osName,
                latestBuildPipelineId = latestBuildPipelineId,
                latestBuildTimeStart = latestBuildTimeStart,
                latestBuildTimeEnd = latestBuildTimeEnd,
                sortType = sortType,
                collation = collation,
                tagValueIds = tagValueIds,
                nodeIds = nodeIds,
                operatorStatus = operatorStatus,
                nodeIpList = nodeIpList,
                projectId = projectId,
                parallelTaskCount = parallelTaskCount,
                dockerParallelTaskCount = dockerParallelTaskCount,
                parallelAsExists = true
            )
            return query.fetchOne(0, Int::class.java)!!
        }
    }

    fun listNodes(dslContext: DSLContext, projectId: String, nodeType: NodeType? = null): List<TNodeRecord> {
        with(TNode.T_NODE) {
            val query = dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))

            if (nodeType != null) {
                query.and(NODE_TYPE.eq(nodeType.name))
            } else {
                /*除非特别指定，暂不显示内部NodeType类型*/
                query.and(NODE_TYPE.`in`(NodeType.coreTypesName()))
            }
            return query.orderBy(NODE_ID.desc())
                .fetch()
        }
    }

    fun listThirdpartyNodes(
        dslContext: DSLContext,
        projectId: String,
        nodeIds: Collection<Long>? = null
    ): List<TNodeRecord> {
        with(TNode.T_NODE) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_TYPE.eq(NodeType.THIRDPARTY.name))
                .let { if (nodeIds != null) it.and(NODE_ID.`in`(nodeIds)) else it }
                .orderBy(NODE_ID.desc())
                .fetch()
        }
    }

    fun listServerNodes(dslContext: DSLContext, projectId: String): List<TNodeRecord> {
        with(TNode.T_NODE) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_TYPE.`in`(NodeType.CMDB.name, NodeType.OTHER.name))
                .orderBy(NODE_ID.desc())
                .fetch()
        }
    }

    fun listByIds(
        dslContext: DSLContext,
        projectId: String,
        nodeIds: Collection<Long>,
        nodeIp: String? = null,
        displayName: String? = null,
        createdUser: String? = null,
        nodeStatus: NodeStatus? = null,
        nodeType: NodeType? = null
    ): List<TNodeRecord> {
        with(TNode.T_NODE) {
            val dsl = dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_ID.`in`(nodeIds))
            if (!nodeIp.isNullOrEmpty()) {
                dsl.and(NODE_IP.like("%$nodeIp%"))
            }
            if (!displayName.isNullOrEmpty()) {
                dsl.and(DISPLAY_NAME.like("%$displayName%"))
            }
            if (!createdUser.isNullOrEmpty()) {
                dsl.and(CREATED_USER.like("%$createdUser%"))
            }
            if (nodeStatus != null) {
                dsl.and(NODE_STATUS.eq(nodeStatus.name))
            }
            if (nodeType != null) {
                dsl.and(NODE_TYPE.eq(nodeType.name))
            }
            return dsl.orderBy(NODE_ID.desc())
                .fetch()
        }
    }

    /**
     * 从候选节点中过滤出指定节点类型的节点，只返回 nodeId
     */
    fun listNodeIdsByType(
        dslContext: DSLContext,
        projectId: String,
        nodeIds: Set<Long>,
        nodeTypes: Set<String>
    ): Set<Long> {
        if (nodeIds.isEmpty() || nodeTypes.isEmpty()) {
            return emptySet()
        }
        return with(TNode.T_NODE) {
            dslContext.select(NODE_ID).from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_ID.`in`(nodeIds))
                .and(NODE_TYPE.`in`(nodeTypes))
                .fetch()
                .mapTo(mutableSetOf()) { it[NODE_ID] }
        }
    }

    /**
     * 查询节点的类型，返回 nodeId -> nodeType
     */
    fun fetchNodeWithType(dslContext: DSLContext, projectId: String, nodeIds: Set<Long>): Map<Long, String> {
        if (nodeIds.isEmpty()) {
            return emptyMap()
        }
        with(TNode.T_NODE) {
            return dslContext.select(NODE_ID, NODE_TYPE)
                .from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_ID.`in`(nodeIds))
                .fetch()
                .associate { it[NODE_ID] to it[NODE_TYPE] }
        }
    }

    fun listNodesByIdListWithPageLimit(
        dslContext: DSLContext,
        projectId: String,
        nodeIp: String?,
        displayName: String?,
        createdUser: String?,
        nodeStatus: NodeStatus?,
        limit: Int,
        offset: Int,
        nodeIds: Collection<Long>
    ): List<TNodeRecord> {
        with(TNode.T_NODE) {
            return dslContext.selectFrom(this)
                .where(nodeIdListConditions(projectId, nodeIds, nodeIp, displayName, createdUser, nodeStatus))
                .orderBy(NODE_ID.desc())
                .limit(limit).offset(offset)
                .fetch()
        }
    }

    /** 与 [listNodesByIdListWithPageLimit] 使用相同过滤条件的总数，节点集合为空时不查询数据库 */
    fun countNodesByIdList(
        dslContext: DSLContext,
        projectId: String,
        nodeIds: Collection<Long>,
        nodeIp: String?,
        displayName: String?,
        createdUser: String?,
        nodeStatus: NodeStatus?
    ): Long {
        if (nodeIds.isEmpty()) {
            return 0
        }
        return dslContext.selectCount().from(TNode.T_NODE)
            .where(nodeIdListConditions(projectId, nodeIds, nodeIp, displayName, createdUser, nodeStatus))
            .fetchOne(0, Long::class.java)!!
    }

    private fun nodeIdListConditions(
        projectId: String,
        nodeIds: Collection<Long>,
        nodeIp: String?,
        displayName: String?,
        createdUser: String?,
        nodeStatus: NodeStatus?
    ): List<Condition> {
        with(TNode.T_NODE) {
            val conditions = mutableListOf(PROJECT_ID.eq(projectId), NODE_ID.`in`(nodeIds))
            if (!nodeIp.isNullOrEmpty()) {
                conditions.add(NODE_IP.like("%$nodeIp%"))
            }
            if (!displayName.isNullOrEmpty()) {
                conditions.add(DISPLAY_NAME.like("%$displayName%"))
            }
            if (!createdUser.isNullOrEmpty()) {
                conditions.add(CREATED_USER.like("%$createdUser%"))
            }
            if (nodeStatus != null) {
                conditions.add(NODE_STATUS.eq(nodeStatus.name))
            }
            return conditions
        }
    }

    fun countNodeByStatus(dslContext: DSLContext, projectId: String, nodeIds: Set<Long>, status: NodeStatus): Int {
        with(TNode.T_NODE) {
            return dslContext.selectCount()
                .from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_ID.`in`(nodeIds))
                .and(NODE_STATUS.eq(status.name))
                .fetchOne(0, Int::class.java)!!
        }
    }

    fun listServerNodesByIds(dslContext: DSLContext, projectId: String, nodeIds: Collection<Long>): List<TNodeRecord> {
        with(TNode.T_NODE) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_ID.`in`(nodeIds))
                .and(NODE_TYPE.`in`(NodeType.CMDB.name, NodeType.OTHER.name))
                .orderBy(NODE_ID.desc())
                .fetch()
        }
    }

    fun listServerNodesByIds(dslContext: DSLContext, nodeIds: Collection<Long>): List<TNodeRecord> {
        with(TNode.T_NODE) {
            return dslContext.selectFrom(this)
                .where(NODE_ID.`in`(nodeIds))
                .orderBy(NODE_ID.desc())
                .fetch()
        }
    }

    fun listAllByIds(dslContext: DSLContext, projectId: String, nodeIds: Collection<Long>): List<TNodeRecord> {
        with(TNode.T_NODE) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_ID.`in`(nodeIds))
                .orderBy(NODE_ID.desc())
                .fetch()
        }
    }

    fun countByNodeType(
        dslContext: DSLContext,
        projectId: String,
        nodeType: NodeType
    ): Long {
        with(TNode.T_NODE) {
            return dslContext.selectCount()
                .from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_TYPE.`in`(nodeType.name))
                .fetchOne(0, Long::class.java)!!
        }
    }

    fun listByDisplayNames(
        dslContext: DSLContext,
        projectId: String,
        displayNames: Collection<String>,
        nodeType: List<String>?
    ): List<TNodeRecord> {
        if (displayNames.isEmpty()) {
            return emptyList()
        }
        with(TNode.T_NODE) {
            val condition = mutableListOf(PROJECT_ID.eq(projectId), DISPLAY_NAME.`in`(displayNames))
            if (!nodeType.isNullOrEmpty()) {
                condition.add(NODE_TYPE.`in`(nodeType))
            }
            return dslContext.selectFrom(this)
                .where(condition)
                .orderBy(NODE_ID.asc())
                .fetch()
        }
    }

    fun getByDisplayName(
        dslContext: DSLContext,
        projectId: String,
        displayName: String,
        nodeType: List<String>?
    ): Result<TNodeRecord> {
        with(TNode.T_NODE) {
            val condition = mutableListOf(PROJECT_ID.eq(projectId), DISPLAY_NAME.eq(displayName))
            if (!nodeType.isNullOrEmpty()) {
                condition.add(NODE_TYPE.`in`(nodeType))
            }
            return dslContext.selectFrom(this)
                .where(condition)
                .fetch()
        }
    }

    fun addNode(
        dslContext: DSLContext,
        projectId: String,
        ip: String,
        name: String,
        osName: String,
        status: NodeStatus,
        type: NodeType,
        userId: String,
        agentVersion: String?
    ): Long
            /** Node ID **/
    {
        var nodeId = 0L
        with(TNode.T_NODE) {
            dslContext.transaction { configuration ->
                val transactionContext = DSL.using(configuration)
                nodeId = transactionContext.insertInto(
                    this,
                    PROJECT_ID,
                    NODE_IP,
                    NODE_NAME,
                    OS_NAME,
                    NODE_STATUS,
                    NODE_TYPE,
                    CREATED_USER,
                    CREATED_TIME,
                    LAST_MODIFY_USER,
                    LAST_MODIFY_TIME,
                    AGENT_VERSION
                )
                    .values(
                        projectId,
                        ip,
                        name,
                        osName,
                        status.name,
                        type.name,
                        userId,
                        LocalDateTime.now(),
                        userId,
                        LocalDateTime.now(),
                        agentVersion
                    )
                    .returning(NODE_ID)
                    .fetchOne()!!.nodeId
                val hashId = HashUtil.encodeLongId(nodeId)
                transactionContext.update(this)
                    .set(NODE_HASH_ID, hashId)
                    .where(NODE_ID.eq(nodeId))
                    .execute()
            }
        }
        return nodeId
    }

    fun insertNodeStringIdAndDisplayName(
        dslContext: DSLContext,
        id: Long,
        nodeStringId: String,
        displayName: String,
        userId: String
    ) {
        with(TNode.T_NODE) {
            dslContext.update(this)
                .set(NODE_STRING_ID, nodeStringId)
                .set(DISPLAY_NAME, displayName)
                .set(LAST_MODIFY_USER, userId)
                .set(LAST_MODIFY_TIME, LocalDateTime.now())
                .where(NODE_ID.eq(id))
                .execute()
        }
    }

    fun updateNodeStatus(
        dslContext: DSLContext,
        ids: Set<Long>,
        status: NodeStatus
    ) {
        with(TNode.T_NODE) {
            dslContext.update(this)
                .set(NODE_STATUS, status.name)
                .where(NODE_ID.`in`(ids))
                .execute()
        }
    }

    fun batchDeleteNode(dslContext: DSLContext, projectId: String, nodeIds: List<Long>) {
        if (nodeIds.isEmpty()) {
            return
        }

        with(TNode.T_NODE) {
            dslContext.deleteFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_ID.`in`(nodeIds))
                .execute()
        }
    }

    fun listNodesByType(
        dslContext: DSLContext,
        projectId: String,
        nodeType: String,
        limit: Int? = null,
        offset: Int? = null
    ): List<TNodeRecord> {
        with(TNode.T_NODE) {
            return dslContext.selectFrom(this)
                .where(NODE_TYPE.eq(nodeType))
                .and(PROJECT_ID.eq(projectId))
                .and(NODE_STATUS.ne(NodeStatus.CREATING.name))
                .and(NODE_STATUS.ne(NodeStatus.DELETING.name))
                .and(NODE_STATUS.ne(NodeStatus.DELETED.name))
                .let { if (limit != null && offset != null) it.limit(limit).offset(offset) else it }
                .fetch()
        }
    }

    fun updateCreatedUser(
        dslContext: DSLContext,
        nodeId: Long,
        userId: String,
        operatorStatus: NodeOperatorStatus? = null
    ) {
        with(TNode.T_NODE) {
            val update = dslContext.update(this)
                .set(CREATED_USER, userId)
            if (operatorStatus != null) {
                update.set(OPERATOR_STATUS, operatorStatus.code)
            }
            update.where(NODE_ID.eq(nodeId))
                .execute()
        }
    }

    fun batchUpdateNodeCreatedUser(
        dslContext: DSLContext,
        nodeIdList: List<Long>,
        userId: String,
        operatorStatus: NodeOperatorStatus? = null
    ) {
        with(TNode.T_NODE) {
            val update = dslContext.update(this)
                .set(CREATED_USER, userId)
            if (operatorStatus != null) {
                update.set(OPERATOR_STATUS, operatorStatus.code)
            }
            update.where(NODE_ID.`in`(nodeIdList))
                .execute()
        }
    }

    fun updateDisplayName(
        dslContext: DSLContext,
        nodeId: Long,
        nodeName: String,
        userId: String,
        projectId: String
    ): Int {
        with(TNode.T_NODE) {
            return dslContext.update(this)
                .set(DISPLAY_NAME, nodeName)
                .set(LAST_MODIFY_USER, userId)
                .set(LAST_MODIFY_TIME, LocalDateTime.now())
                .where(NODE_ID.eq(nodeId))
                .and(PROJECT_ID.eq(projectId))
                .execute()
        }
    }

    fun isDisplayNameExist(dslContext: DSLContext, projectId: String, nodeId: Long?, displayName: String): Boolean {
        with(TNode.T_NODE) {
            return if (nodeId != null) {
                dslContext.selectCount()
                    .from(this)
                    .where(PROJECT_ID.eq(projectId))
                    .and(NODE_ID.ne(nodeId))
                    .and(DISPLAY_NAME.eq(displayName))
                    .fetchOne(0, Long::class.java)!! > 0
            } else {
                dslContext.selectCount()
                    .from(this)
                    .where(PROJECT_ID.eq(projectId))
                    .and(DISPLAY_NAME.eq(displayName))
                    .fetchOne(0, Long::class.java)!! > 0
            }
        }
    }

    fun listPageForAuth(dslContext: DSLContext, offset: Int, limit: Int, projectId: String?): List<TNodeRecord> {
        with(TNode.T_NODE) {
            return if (projectId.isNullOrBlank()) {
                dslContext.selectFrom(this)
                    .limit(limit).offset(offset)
                    .fetch()
            } else {
                dslContext.selectFrom(this)
                    .where(PROJECT_ID.eq(projectId))
                    .limit(limit).offset(offset)
                    .fetch()
            }
        }
    }

    fun countForAuth(dslContext: DSLContext, project: String?): Int {
        with(TNode.T_NODE) {
            return if (project.isNullOrBlank()) {
                dslContext.selectCount()
                    .from(TNode.T_NODE)
                    .fetchOne(0, Int::class.java)!!
            } else {
                dslContext.selectCount()
                    .from(TNode.T_NODE)
                    .where(PROJECT_ID.eq(project))
                    .fetchOne(0, Int::class.java)!!
            }
        }
    }

    fun countByNodeIdList(dslContext: DSLContext, projectId: String, nodeIds: Collection<Long>): Int {
        with(TNode.T_NODE) {
            return dslContext.selectCount()
                .from(TNode.T_NODE)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_ID.`in`(nodeIds))
                .fetchOne(0, Int::class.java)!!
        }
    }

    fun searchByDisplayName(
        dslContext: DSLContext,
        offset: Int,
        limit: Int,
        projectId: String?,
        displayName: String
    ): List<TNodeRecord> {
        with(TNode.T_NODE) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId).and(DISPLAY_NAME.like("%$displayName%")))
                .orderBy(CREATED_TIME.desc())
                .limit(limit).offset(offset)
                .fetch()
        }
    }

    fun countByDisplayName(dslContext: DSLContext, project: String?, displayName: String): Int {
        with(TNode.T_NODE) {
            return dslContext.selectCount()
                .from(TNode.T_NODE)
                .where(PROJECT_ID.eq(project).and(DISPLAY_NAME.like("%$displayName%")))
                .fetchOne(0, Int::class.java)!!
        }
    }

    fun saveNode(dslContext: DSLContext, nodeRecord: TNodeRecord) {
        dslContext.executeUpdate(nodeRecord)
    }

    fun updateLastBuildTime(dslContext: DSLContext, pipelineId: String, nodeId: Long, time: LocalDateTime) {
        with(TNode.T_NODE) {
            dslContext.update(this)
                .set(LAST_BUILD_TIME, time)
                .set(LAST_BUILD_PIPELINE_ID, pipelineId)
                .where(NODE_ID.eq(nodeId))
                .execute()
        }
    }

    fun updatePipelineRefCount(dslContext: DSLContext, nodeId: Long, count: Int) {
        with(TNode.T_NODE) {
            dslContext.update(this)
                .set(PIPELINE_REF_COUNT, count)
                .where(NODE_ID.eq(nodeId))
                .execute()
        }
    }

    fun getAllNode(
        dslContext: DSLContext,
        limit: Int,
        offset: Int
    ): Result<Record1<Long>>? {
        with(TNode.T_NODE) {
            return dslContext.select(NODE_ID.`as`(T_NODE_NODE_ID)).from(this)
                .orderBy(CREATED_TIME.desc())
                .limit(limit).offset(offset)
                .fetch()
        }
    }

    fun updateHashId(
        dslContext: DSLContext,
        id: Long,
        hashId: String
    ) {
        with(TNode.T_NODE) {
            dslContext.update(this)
                .set(NODE_HASH_ID, hashId)
                .where(NODE_ID.eq(id))
                .and(NODE_HASH_ID.isNull)
                .execute()
        }
    }

    fun fetchProjectNodeCount(
        dslContext: DSLContext,
        projectId: String,
        nodeIds: Collection<Long>? = null
    ): Map<NodeType, Int> {
        with(TNode.T_NODE) {
            return dslContext.select(NODE_TYPE, DSL.count().`as`("COUNT"))
                .from(this)
                .where(PROJECT_ID.eq(projectId))
                .let { if (nodeIds != null) it.and(NODE_ID.`in`(nodeIds)) else it }
                .groupBy(NODE_TYPE)
                .fetch().map { NodeType.get(it[NODE_TYPE] as String) to it["COUNT"] as Int }.toMap()
        }
    }

    fun fetchNodeProject(dslContext: DSLContext): Set<String> {
        with(TNode.T_NODE) {
            return dslContext.select(PROJECT_ID).from(this).where(NODE_TYPE.eq(NodeType.THIRDPARTY.name))
                .groupBy(PROJECT_ID).fetch().map { it[PROJECT_ID] }.toSet()
        }
    }
}
