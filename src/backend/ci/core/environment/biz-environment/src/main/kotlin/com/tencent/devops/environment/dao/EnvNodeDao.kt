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

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_NODE_SOURCE_MISMATCH
import com.tencent.devops.environment.dao.thirdpartyagent.AgentSourceSql
import com.tencent.devops.environment.model.EnvNode
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.model.environment.tables.TEnvNode
import com.tencent.devops.model.environment.tables.TEnvironmentThirdpartyAgent
import com.tencent.devops.model.environment.tables.TNode
import com.tencent.devops.model.environment.tables.records.TEnvNodeRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import org.jooq.DSLContext
import org.jooq.Record2
import org.jooq.impl.DSL
import org.jooq.impl.DSL.count
import org.springframework.stereotype.Repository

@Repository
class EnvNodeDao {
    /** 普通静态环境只需校验节点归属和类型，分页前不加载完整节点记录。 */
    fun listStaticMembers(
        dslContext: DSLContext,
        projectId: String,
        nodeTypesByEnv: Map<Long, NodeType>
    ): List<EnvNode> {
        if (nodeTypesByEnv.isEmpty()) return emptyList()
        val node = TNode.T_NODE
        with(TEnvNode.T_ENV_NODE) {
            val typeConditions = nodeTypesByEnv.entries.groupBy({ it.value }, { it.key }).map { (type, envIds) ->
                ENV_ID.`in`(envIds).and(node.NODE_TYPE.eq(type.name))
            }
            return dslContext.select(ENV_ID, NODE_ID, ENABLE_NODE)
                .from(this)
                // 从环境成员按主键查节点，避免 MySQL 先合并节点项目和类型索引再排序。
                .straightJoin(node).on(NODE_ID.eq(node.NODE_ID))
                .where(PROJECT_ID.eq(projectId))
                .and(node.PROJECT_ID.eq(projectId))
                .and(DSL.or(typeConditions))
                .orderBy(NODE_ID.desc())
                .fetch { EnvNode(it.value1(), it.value2(), it.value3()) }
        }
    }

    fun listNodesForRemoval(
        dslContext: DSLContext,
        projectId: String,
        envId: Long,
        nodeIds: Collection<Long>
    ): List<TNodeRecord> {
        if (nodeIds.isEmpty()) return emptyList()
        val node = TNode.T_NODE
        with(TEnvNode.T_ENV_NODE) {
            return dslContext.select(node.NODE_ID, node.DISPLAY_NAME, node.NODE_IP)
                .from(this)
                .join(node).on(NODE_ID.eq(node.NODE_ID))
                .where(PROJECT_ID.eq(projectId))
                .and(node.PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .and(NODE_ID.`in`(nodeIds))
                .orderBy(NODE_ID.desc())
                .fetchInto(node)
        }
    }

    fun list(dslContext: DSLContext, projectId: String, envIds: List<Long>): List<TEnvNodeRecord> {
        if (envIds.isEmpty()) {
            return emptyList()
        }
        with(TEnvNode.T_ENV_NODE) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.`in`(envIds))
                .orderBy(NODE_ID.desc())
                .fetch()
        }
    }

    fun listNodeIds(dslContext: DSLContext, projectId: String, nodeIds: List<Long>): List<TEnvNodeRecord> {
        with(TEnvNode.T_ENV_NODE) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_ID.`in`(nodeIds))
                .fetch()
        }
    }

    fun count(dslContext: DSLContext, projectId: String, envId: Long): Int {
        with(TEnvNode.T_ENV_NODE) {
            return dslContext.selectCount()
                .from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .fetchOne(0, Int::class.java)!!
        }
    }

    fun batchCount(dslContext: DSLContext, projectId: String, envIds: List<Long>): List<Record2<Long, Int>> {
        if (envIds.isEmpty()) {
            return emptyList()
        }
        with(TEnvNode.T_ENV_NODE) {
            return dslContext.select(ENV_ID, count())
                .from(this)
                .where(PROJECT_ID.eq(projectId))
                .groupBy(ENV_ID)
                .fetch()
        }
    }

    /**
     * @param envNodeSource 目标环境的 NODE_SOURCE，由调用方从已查询的环境记录中传入，为空表示不限制节点类型
     */
    fun batchStoreEnvNode(
        dslContext: DSLContext,
        nodeIds: List<Long>,
        envId: Long,
        projectId: String,
        envNodeSource: String?
    ) {
        if (nodeIds.isEmpty()) {
            return
        }
        validateNodeSource(dslContext, projectId, envNodeSource, nodeIds)
        dslContext.batch(
            nodeIds.map {
                with(TEnvNode.T_ENV_NODE) {
                    dslContext.insertInto(
                        this,
                        ENV_ID,
                        NODE_ID,
                        PROJECT_ID
                    ).values(
                        envId,
                        it,
                        projectId
                    )
                }
            }
        ).execute()
    }

    fun batchStoreEnvNode(
        dslContext: DSLContext,
        nodeIdAndEnables: Map<Long, Boolean>,
        envId: Long,
        projectId: String,
        envNodeSource: String?
    ) {
        if (nodeIdAndEnables.keys.isEmpty()) {
            return
        }
        validateNodeSource(dslContext, projectId, envNodeSource, nodeIdAndEnables.keys)
        with(TEnvNode.T_ENV_NODE) {
            val insertStep = dslContext.insertInto(
                this,
                ENV_ID,
                NODE_ID,
                PROJECT_ID,
                ENABLE_NODE
            )
            nodeIdAndEnables.forEach { (nodeId, enable) ->
                insertStep.values(
                    envId,
                    nodeId,
                    projectId,
                    enable
                )
            }
            insertStep.execute()
        }
    }

    /**
     * 创作流环境限定了节点类型（数字同事/云桌面，REMOTEDEV 归为数字同事）时，校验写入的节点来源与环境一致，两类不混放。
     * 节点来源在 SQL 中按 AGENT_PROPS 解析，规则与 AgentProps.getSourceFromRecord 一致；
     * 环境未限定节点类型（含所有非创作环境）时不查询数据库，没有 Agent 的节点视为不匹配。
     */
    private fun validateNodeSource(
        context: DSLContext,
        projectId: String,
        envNodeSource: String?,
        nodeIds: Collection<Long>
    ) {
        envNodeSource ?: return
        val nodeIdSet = nodeIds.toSet()
        val envType = CreateEnvType.parse(envNodeSource)
        val matchedNodeIds = if (envType == null) {
            emptySet()
        } else {
            with(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) {
                context.select(NODE_ID).from(this)
                    .where(PROJECT_ID.eq(projectId))
                    .and(NODE_ID.`in`(nodeIdSet))
                    .and(AgentSourceSql.inSources(envType.toAgentSources()))
                    .fetchSet(NODE_ID)
            }
        }
        val mismatchNodeIds = nodeIdSet - matchedNodeIds
        if (mismatchNodeIds.isNotEmpty()) {
            throw ErrorCodeException(
                errorCode = ERROR_ENV_NODE_SOURCE_MISMATCH,
                params = arrayOf(mismatchNodeIds.joinToString(",") { HashUtil.encodeLongId(it) }, envNodeSource)
            )
        }
    }

    fun batchDeleteEnvNode(dslContext: DSLContext, projectId: String, envId: Long, nodeIds: List<Long>) {
        if (nodeIds.isEmpty()) {
            return
        }

        with(TEnvNode.T_ENV_NODE) {
            dslContext.deleteFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .and(NODE_ID.`in`(nodeIds))
                .execute()
        }
    }

    fun deleteByNodeIds(dslContext: DSLContext, projectId: String, nodeIds: List<Long>) {
        if (nodeIds.isEmpty()) {
            return
        }
        with(TEnvNode.T_ENV_NODE) {
            dslContext.deleteFrom(this)
                .where(NODE_ID.`in`(nodeIds))
                .and(PROJECT_ID.eq(projectId))
                .execute()
        }
    }

    fun deleteByEnvId(dslContext: DSLContext, envId: Long) {
        with(TEnvNode.T_ENV_NODE) {
            dslContext.deleteFrom(this)
                .where(ENV_ID.eq(envId))
                .execute()
        }
    }

    fun disableOrEnableNode(dslContext: DSLContext, projectId: String, envId: Long, nodeId: Long, enable: Boolean) =
        with(TEnvNode.T_ENV_NODE) {
            dslContext.update(this)
                .set(ENABLE_NODE, enable)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .and(NODE_ID.eq(nodeId))
                .execute() == 1
        }

    /**
     * 查询单个静态环境下指定节点的关联记录
     */
    fun listByEnvAndNodeIds(
        dslContext: DSLContext,
        projectId: String,
        envId: Long,
        nodeIds: Collection<Long>
    ): List<TEnvNodeRecord> {
        if (nodeIds.isEmpty()) {
            return emptyList()
        }
        with(TEnvNode.T_ENV_NODE) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .and(NODE_ID.`in`(nodeIds))
                .fetch()
        }
    }

    /**
     * 批量启用/停用静态环境下的节点
     * @return 实际更新行数
     */
    fun batchDisableOrEnableNode(
        dslContext: DSLContext,
        projectId: String,
        envId: Long,
        nodeIds: Collection<Long>,
        enable: Boolean
    ): Int {
        if (nodeIds.isEmpty()) {
            return 0
        }
        return with(TEnvNode.T_ENV_NODE) {
            dslContext.update(this)
                .set(ENABLE_NODE, enable)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .and(NODE_ID.`in`(nodeIds))
                .execute()
        }
    }

    fun exists(dslContext: DSLContext, projectId: String, envId: Long, nodeId: Long): Boolean {
        // 参数校验，避免无效查询
        if (projectId.isBlank() || envId <= 0 || nodeId <= 0) {
            return false
        }

        return with(TEnvNode.T_ENV_NODE) {
            dslContext.fetchExists(
                /* table = */ this,
                /* condition = */ PROJECT_ID.eq(projectId)
                    .and(ENV_ID.eq(envId))
                    .and(NODE_ID.eq(nodeId))
            )
        }
    }
}
