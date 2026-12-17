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

package com.tencent.devops.environment.dao.thirdpartyagent

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.pojo.OS
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.api.util.PageUtil
import com.tencent.devops.environment.model.AgentProps
import com.tencent.devops.environment.pojo.EnvVar
import com.tencent.devops.environment.pojo.enums.AgentType
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import com.tencent.devops.model.environment.tables.TEnvironmentThirdpartyAgent
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import org.jooq.DSLContext
import org.jooq.Result
import org.jooq.SelectConditionStep
import org.jooq.UpdateConditionStep
import org.jooq.UpdateSetMoreStep
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
@Suppress("ALL")
class ThirdPartyAgentDao {

    fun add(
        dslContext: DSLContext,
        userId: String,
        projectId: String,
        os: OS,
        secretKey: String,
        gateway: String?,
        fileGateway: String?,
        ip: String? = null,
        status: AgentStatus = AgentStatus.UN_IMPORT,
        agentType: AgentType?,
        createWorkspaceName: String?,
        agentProps: AgentProps?,
        parallelTaskCount: Int? = null,
        dockerParallelTaskCount: Int? = null
    ): Long {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.insertInto(
                this,
                PROJECT_ID,
                OS,
                STATUS,
                SECRET_KEY,
                CREATED_USER,
                CREATED_TIME,
                GATEWAY,
                FILE_GATEWAY,
                IP,
                AGENT_TYPE,
                CREATE_WORKSPACE_NAME,
                AGENT_PROPS,
                PARALLEL_TASK_COUNT,
                DOCKER_PARALLEL_TASK_COUNT
            ).values(
                projectId,
                os.name,
                status.status,
                secretKey,
                userId,
                LocalDateTime.now(),
                gateway ?: "",
                fileGateway ?: "",
                ip ?: "",
                agentType?.name ?: AgentType.BUILD.name,
                createWorkspaceName,
                agentProps?.let { JsonUtil.toJson(agentProps, false) },
                parallelTaskCount,
                dockerParallelTaskCount
            )
                .returning(ID)
                .fetchOne()!!.id
        }
    }

    fun updateGateway(dslContext: DSLContext, agentId: Long, gateway: String, fileGateway: String? = null) {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            dslContext.update(this)
                .set(GATEWAY, gateway)
                .set(FILE_GATEWAY, fileGateway ?: gateway)
                .where(ID.eq(agentId))
                .execute()
        }
    }

    fun updateAgentsGateway(
        dslContext: DSLContext,
        agentIdList: List<Long>,
        gateway: String,
        fileGateway: String? = null
    ) {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            dslContext.update(this)
                .set(GATEWAY, gateway)
                .set(FILE_GATEWAY, fileGateway ?: gateway)
                .where(ID.`in`(agentIdList))
                .execute()
        }
    }

    fun updateProjectIdByNodeId(
        dslContext: DSLContext,
        sourceProjectId: String,
        targetProjectId: String,
        nodeId: Long
    ): Int {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.update(this)
                .set(PROJECT_ID, targetProjectId)
                .where(PROJECT_ID.eq(sourceProjectId))
                .and(NODE_ID.eq(nodeId))
                .execute()
        }
    }

    fun listUnimportAgent(
        dslContext: DSLContext,
        projectId: String,
        userId: String,
        os: OS,
        agentType: AgentType?
    ): Result<TEnvironmentThirdpartyAgentRecord> {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.selectFrom(this)
                .where(STATUS.`in`(AgentStatus.UN_IMPORT.status, AgentStatus.UN_IMPORT_OK.status))
                .and(PROJECT_ID.eq(projectId))
                .and(CREATED_USER.eq(userId))
                .and(OS.eq(os.name))
            if (agentType != null) {
                dsl.and(AGENT_TYPE.eq(agentType.name))
            }
            return dsl.orderBy(CREATED_TIME.desc())
                .fetch()
        }
    }

    fun listByStatusGtId(
        dslContext: DSLContext,
        status: Set<AgentStatus>,
        startId: Long,
        limit: Int = PageUtil.MAX_PAGE_SIZE,
        agentType: AgentType?
    ): List<TEnvironmentThirdpartyAgentRecord> {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.selectFrom(this)
                .where(ID.gt(startId)).let { where ->
                    if (status.isNotEmpty()) {
                        where.and(STATUS.`in`(status.map { s -> s.status }))
                    }
                    where
                }
            if (agentType != null) {
                dsl.and(AGENT_TYPE.eq(agentType.name))
            }
            return dsl.orderBy(ID.asc())
                .limit(limit)
                .fetch()
        }
    }

    fun listByStatusAndProjectGtId(
        dslContext: DSLContext,
        status: Set<AgentStatus>,
        projects: Set<String>,
        startId: Long,
        limit: Int,
        agentType: AgentType?
    ): List<TEnvironmentThirdpartyAgentRecord> {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.selectFrom(this)
                .where(ID.gt(startId)).let { where ->
                    if (projects.isNotEmpty()) {
                        where.and(PROJECT_ID.`in`(projects))
                    }
                    if (status.isNotEmpty()) {
                        where.and(STATUS.`in`(status.map { s -> s.status }))
                    }
                    where
                }
            if (agentType != null) {
                dsl.and(AGENT_TYPE.eq(agentType.name))
            }
            return dsl.orderBy(ID.asc())
                .limit(limit)
                .fetch()
        }
    }

    fun countAgentByStatusAndOS(
        dslContext: DSLContext,
        projectId: String,
        nodeIds: Set<Long>,
        status: AgentStatus,
        os: OS,
        agentType: AgentType?
    ): Int {
        if (nodeIds.isEmpty()) {
            throw IllegalArgumentException("Node IDs cannot be empty")
        }
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.selectCount()
                .from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_ID.`in`(nodeIds))
                .and(STATUS.eq(status.status))
                .and(OS.eq(os.name))
            if (agentType != null) {
                dsl.and(AGENT_TYPE.eq(agentType.name))
            }
            return dsl.fetchOne(0, Int::class.java)!!
        }
    }

    fun delete(
        dslContext: DSLContext,
        id: Long,
        projectId: String
    ): Int {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.deleteFrom(this)
                .where(ID.eq(id))
                .and(PROJECT_ID.eq(projectId))
                .execute()
        }
    }

    fun updateStatus(
        dslContext: DSLContext,
        id: Long,
        nodeId: Long?,
        projectId: String,
        status: AgentStatus
    ): Int {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val step = dslContext.update(this)
                .set(STATUS, status.status)
            if (nodeId != null) {
                step.set(NODE_ID, nodeId)
            }
            return step.where(ID.eq(id))
                .and(PROJECT_ID.eq(projectId))
                .execute()
        }
    }

    fun updateStatus(
        dslContext: DSLContext,
        id: Long,
        nodeId: Long?,
        projectId: String,
        status: AgentStatus,
        expectStatus: AgentStatus
    ): Int {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val step = dslContext.update(this)
                .set(STATUS, status.status)
            if (nodeId != null) {
                step.set(NODE_ID, nodeId)
            }
            return step.where(ID.eq(id))
                .and(PROJECT_ID.eq(projectId))
                .and(STATUS.eq(expectStatus.status))
                .execute()
        }
    }

    fun batchUpdateStatus(
        dslContext: DSLContext,
        projectId: String,
        ids: Set<Long>,
        status: AgentStatus
    ): Int {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.update(this)
                .set(STATUS, status.status)
                .where(PROJECT_ID.eq(projectId)).let { where ->
                    if (ids.isNotEmpty()) {
                        where.and(ID.`in`(ids))
                    }
                    where
                }
                .execute()
        }
    }

    fun saveAgent(
        dslContext: DSLContext,
        agentRecode: TEnvironmentThirdpartyAgentRecord,
        preserveSource: Boolean = false
    ) {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            if (preserveSource && agentRecode.changed(AGENT_PROPS)) {
                // 心跳读记录后可能发生运维刷数，必须在写入时保留数据库中的最新来源。
                val props = DSL.field(
                    "IF(JSON_VALID({1}), JSON_SET({0}, '$.source', JSON_EXTRACT({1}, '$.source')), {0})",
                    String::class.java,
                    DSL.`val`(agentRecode.agentProps),
                    AGENT_PROPS
                )
                dslContext.update(this).set(agentRecode).set(AGENT_PROPS, props)
                    .where(ID.eq(agentRecode.id)).execute()
            } else {
                dslContext.executeUpdate(agentRecode)
            }
        }
    }

    fun getAgent(
        dslContext: DSLContext,
        id: Long
    ): TEnvironmentThirdpartyAgentRecord? {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.selectFrom(this)
                .where(ID.eq(id))
                .fetchOne()
        }
    }

    fun getAgentByProject(
        dslContext: DSLContext,
        id: Long,
        projectId: String
    ): TEnvironmentThirdpartyAgentRecord? {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.selectFrom(this)
                .where(ID.eq(id))
                .and(PROJECT_ID.eq(projectId))
                .fetchOne()
        }
    }

    fun getAgentByAgentIds(
        dslContext: DSLContext,
        ids: Set<Long>,
        projectId: String
    ): List<TEnvironmentThirdpartyAgentRecord> {
        if (ids.isEmpty()) {
            throw IllegalArgumentException("ids cannot be empty")
        }
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.selectFrom(this)
                .where(ID.`in`(ids))
                .and(PROJECT_ID.eq(projectId))
                .fetch()
        }
    }

    fun getAgentByNodeId(
        dslContext: DSLContext,
        nodeId: Long,
        projectId: String
    ): TEnvironmentThirdpartyAgentRecord? {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.selectFrom(this)
                .where(NODE_ID.eq(nodeId))
                .and(PROJECT_ID.eq(projectId))
                .fetchOne()
        }
    }

    /** 按节点批量查询 Agent；空集合直接返回，不查询数据库，原方法的非空约束保持不变。 */
    fun getAgentsByNodeIdsOrEmpty(
        dslContext: DSLContext,
        nodeIds: Collection<Long>,
        projectId: String
    ): List<TEnvironmentThirdpartyAgentRecord> {
        if (nodeIds.isEmpty()) {
            return emptyList()
        }
        return getAgentsByNodeIds(dslContext, nodeIds, projectId)
    }

    fun getAgentsByNodeIds(
        dslContext: DSLContext,
        nodeIds: Collection<Long>,
        projectId: String
    ): Result<TEnvironmentThirdpartyAgentRecord> {
        if (nodeIds.isEmpty()) {
            throw IllegalArgumentException("The node IDs must be non-empty")
        }
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.selectFrom(this)
                .where(NODE_ID.`in`(nodeIds))
                .and(PROJECT_ID.eq(projectId))
                .fetch()
        }
    }

    fun getCreateAgentsByNodeIdsWithOs(
        dslContext: DSLContext,
        projectId: String,
        nodeIds: Set<Long>
    ): Map<Long, String> {
        if (nodeIds.isEmpty()) {
            return emptyMap()
        }
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.selectFrom(this)
                .where(NODE_ID.`in`(nodeIds))
                .and(PROJECT_ID.eq(projectId))
                .and(AGENT_TYPE.eq(AgentType.CREATE.name))
                .fetch().associate { it.nodeId to it.os }
        }
    }

    fun listImportAgent(
        dslContext: DSLContext,
        projectId: String,
        nodeIds: Set<Long>,
        os: OS?,
        agentType: AgentType?
    ): List<TEnvironmentThirdpartyAgentRecord> {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId)).let {
                    if (null != os) {
                        it.and(OS.eq(os.name))
                    }
                    if (nodeIds.isNotEmpty()) {
                        it.and(NODE_ID.`in`(nodeIds))
                    } else {
                        it
                    }
                }
            if (agentType != null) {
                dsl.and(AGENT_TYPE.eq(agentType.name))
            }
            return dsl.fetch()
        }
    }

    fun countProjectAgentId(
        dslContext: DSLContext,
        projectId: String,
        agentType: AgentType?
    ): Long {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.selectCount().from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(STATUS.`in`(AgentStatus.IMPORT_OK.status, AgentStatus.IMPORT_EXCEPTION.status))
            if (agentType != null) {
                dsl.and(AGENT_TYPE.eq(agentType.name))
            }
            return dsl.fetchOne(0, Long::class.java)!!
        }
    }

    fun listProjectAgentId(
        dslContext: DSLContext,
        projectId: String,
        offset: Int,
        limit: Int,
        agentType: AgentType?
    ): Map<String, String> {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.select(ID, NODE_ID).from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(STATUS.`in`(AgentStatus.IMPORT_OK.status, AgentStatus.IMPORT_EXCEPTION.status))
            if (agentType != null) {
                dsl.and(AGENT_TYPE.eq(agentType.name))
            }
            return dsl.orderBy(ID.desc())
                .limit(offset, limit)
                .fetch().associate { HashUtil.encodeLongId(it.value1()) to HashUtil.encodeLongId(it.value2() ?: 0) }
        }
    }

    fun saveAgentEnvs(dslContext: DSLContext, agentIds: Set<Long>, envStr: String) {
        if (agentIds.isEmpty()) {
            throw IllegalArgumentException("The agent IDs must be non-empty")
        }
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            dslContext.update(this)
                .set(AGENT_ENVS, envStr)
                .where(ID.`in`(agentIds))
                .execute()
        }
    }

    fun refreshGateway(dslContext: DSLContext, oldToNewMap: Map<String, String>) {
        if (oldToNewMap.isEmpty()) {
            return
        }
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            dslContext.transaction { configuration ->
                val updates = mutableListOf<UpdateSetMoreStep<TEnvironmentThirdpartyAgentRecord>>()
                val transactionContext = DSL.using(configuration)
                transactionContext.selectFrom(this).fetch().forEach { record ->
                    oldToNewMap.forEach { (old, new) ->
                        val update = transactionContext.update(this)
                            .set(CREATED_TIME, record.createdTime)
                        var needUpdate = false
                        if (record.gateway.contains(old)) {
                            update.set(GATEWAY, record.gateway.replace(old, new))
                            needUpdate = true
                        }
                        if (record.fileGateway.contains(old)) {
                            update.set(FILE_GATEWAY, record.fileGateway.replace(old, new))
                            needUpdate = true
                        }
                        if (needUpdate) {
                            update.where(ID.eq(record.id))
                            updates.add(update)
                        }
                    }
                }
                transactionContext.batch(updates).execute()
            }
        }
    }

    fun countAgentByStatus(
        dslContext: DSLContext,
        status: Set<AgentStatus>,
        agentType: AgentType?
    ): Long {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.selectCount().from(this).let { from ->
                if (status.isNotEmpty()) {
                    from.where(STATUS.`in`(status))
                    if (agentType != null) {
                        (from as? SelectConditionStep<*>)?.and(AGENT_TYPE.eq(agentType.name))
                    }
                } else {
                    if (agentType != null) {
                        from.where(AGENT_TYPE.eq(agentType.name))
                    }
                }
                from
            }

            return dsl.fetchOne(0, Long::class.java)!!
        }
    }

    fun fetchByProjectId(
        dslContext: DSLContext,
        projectId: String,
        agentType: AgentType?
    ): List<TEnvironmentThirdpartyAgentRecord> {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.selectFrom(this).where(PROJECT_ID.eq(projectId))
            if (agentType != null) {
                dsl.and(AGENT_TYPE.eq(agentType.name))
            }
            return dsl.fetch()
        }
    }

    fun updateAgentInfo(
        dslContext: DSLContext,
        projectId: String,
        agentId: Long?,
        nodeId: Long?,
        parallelTaskCount: Int?,
        dockerParallelTaskCount: Int?,
        envs: List<EnvVar>?
    ) {
        if (agentId == null && nodeId == null) {
            return
        }
        if (parallelTaskCount == null && dockerParallelTaskCount == null && envs.isNullOrEmpty()) {
            return
        }
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.update(this)
            if (parallelTaskCount != null) {
                dsl.set(PARALLEL_TASK_COUNT, parallelTaskCount)
            }
            if (dockerParallelTaskCount != null) {
                dsl.set(DOCKER_PARALLEL_TASK_COUNT, dockerParallelTaskCount)
            }
            if (!envs.isNullOrEmpty()) {
                dsl.set(AGENT_ENVS, JsonUtil.toJson(envs, false))
            }
            if (agentId != null) {
                (dsl as UpdateSetMoreStep<*>).where(ID.eq(agentId))
            } else {
                (dsl as UpdateSetMoreStep<*>).where(NODE_ID.eq(nodeId))
            }
            (dsl as UpdateConditionStep<*>).and(PROJECT_ID.eq(projectId)).execute()
        }
    }

    fun batchUpdateParallelTaskCount(
        dslContext: DSLContext,
        projectId: String,
        ids: Set<Long>,
        parallelTaskCount: Int?,
        dockerParallelTaskCount: Int?
    ) {
        if (parallelTaskCount == null && dockerParallelTaskCount == null) {
            return
        }
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.update(this)
            if (parallelTaskCount != null) {
                dsl.set(PARALLEL_TASK_COUNT, parallelTaskCount)
            }
            if (dockerParallelTaskCount != null) {
                dsl.set(DOCKER_PARALLEL_TASK_COUNT, dockerParallelTaskCount)
            }
            (dsl as UpdateSetMoreStep<*>).where(PROJECT_ID.eq(projectId))
                .and(ID.`in`(ids)).execute()
        }
    }

    fun getAgentByWorkspaceName(
        dslContext: DSLContext,
        projectId: String?,
        workspaceNames: List<String>
    ): List<TEnvironmentThirdpartyAgentRecord> {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.selectFrom(this).where(CREATE_WORKSPACE_NAME.`in`(workspaceNames))
            projectId?.let { dsl.and(PROJECT_ID.eq(projectId)) }
            return dsl.fetch()
        }
    }

    fun fetchCreateAgent(
        dslContext: DSLContext,
        projectId: String,
        os: OS?,
        // 为空时不限来源；非空时在 SQL 中按来源过滤，规则与 AgentProps.getSourceFromRecord 一致
        sources: Collection<AgentPropsSource>? = null
    ): List<TEnvironmentThirdpartyAgentRecord> {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            val dsl = dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(AGENT_TYPE.eq(AgentType.CREATE.name))
            os?.let {
                dsl.and(OS.eq(it.name))
            }
            sources?.let {
                dsl.and(AgentSourceSql.inSources(it))
            }
            return dsl.and(STATUS.`in`(AgentStatus.IMPORT_OK.status, AgentStatus.IMPORT_EXCEPTION.status))
                .fetch()
        }
    }

    /**
     * 查询项目下指定节点类型的创作流节点 id，按 [AgentPropsSource.matchesSource] 归类匹配：
     * 传 IEG_IMATE 会同时命中 REMOTEDEV / IEG_IMATE 两种数字同事节点，传 CLOUD_DESKTOP_NODE 命中云桌面节点
     */
    fun fetchCreateNodeIdsBySource(
        dslContext: DSLContext,
        projectId: String,
        source: AgentPropsSource
    ): Set<Long> {
        val sources = source.toEnvType()?.toAgentSources() ?: setOf(source)
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.select(NODE_ID).from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(AGENT_TYPE.eq(AgentType.CREATE.name))
                .and(STATUS.`in`(AgentStatus.IMPORT_OK.status, AgentStatus.IMPORT_EXCEPTION.status))
                .and(NODE_ID.isNotNull)
                .and(AgentSourceSql.inSources(sources))
                .fetchSet(NODE_ID)
        }
    }

    /** 统计指定节点中各来源的创作流节点数量，节点集合为空时不查询数据库 */
    fun countCreateNodeBySource(
        dslContext: DSLContext,
        projectId: String,
        nodeIds: Collection<Long>
    ): Map<AgentPropsSource, Int> {
        if (nodeIds.isEmpty()) {
            return emptyMap()
        }
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.select(AgentSourceSql.source, DSL.count()).from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(AGENT_TYPE.eq(AgentType.CREATE.name))
                .and(STATUS.`in`(AgentStatus.IMPORT_OK.status, AgentStatus.IMPORT_EXCEPTION.status))
                .and(NODE_ID.`in`(nodeIds))
                .groupBy(AgentSourceSql.source)
                .fetch()
                .mapNotNull { r -> AgentPropsSource.parse(r.value1())?.let { it to r.value2() } }
                .toMap()
        }
    }

    fun countByMasterVersion(dslContext: DSLContext, version: String): Long {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.selectCount().from(this).where(MASTER_VERSION.eq(version)).fetchOne(0, Long::class.java)!!
        }
    }

    fun getNotImportCreateAgent(
        dslContext: DSLContext,
        projectId: String
    ): List<TEnvironmentThirdpartyAgentRecord> {
        with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
            return dslContext.selectFrom(this).where(PROJECT_ID.eq(projectId)).and(CREATE_WORKSPACE_NAME.isNotNull)
                .and(NODE_ID.isNull).fetch()
        }
    }
}
