package com.tencent.devops.environment.dao

import com.tencent.devops.model.environment.tables.TEnvTagNodeEnable
import org.jooq.DSLContext
import org.springframework.stereotype.Repository

@Repository
class EnvTagNodeEnableDao {

    fun disableOrEnableNode(
        dslContext: DSLContext,
        projectId: String,
        envId: Long,
        nodeId: Long,
        enable: Boolean
    ) = with(TEnvTagNodeEnable.T_ENV_TAG_NODE_ENABLE) {
        dslContext.insertInto(
            this,
            ENABLE_NODE,
            ENV_ID,
            NODE_ID,
            PROJECT_ID
        ).values(
            enable,
            envId,
            nodeId,
            projectId
        ).onDuplicateKeyUpdate()
            .set(ENABLE_NODE, enable)
            .execute() == 1
    }

    fun listEnvNodeEnable(
        dslContext: DSLContext,
        projectId: String,
        envIds: Set<Long>,
    ) = with(TEnvTagNodeEnable.T_ENV_TAG_NODE_ENABLE) {
        dslContext.selectFrom(this).where(PROJECT_ID.eq(projectId)).and(ENV_ID.`in`(envIds)).fetch()
    }

    /**
     * 查询单个动态环境下指定节点的启用记录，没有记录的节点默认为启用
     * @return <nodeId, enableNode>
     */
    fun listEnvNodeEnableByNodeIds(
        dslContext: DSLContext,
        projectId: String,
        envId: Long,
        nodeIds: Collection<Long>
    ): Map<Long, Boolean> {
        if (nodeIds.isEmpty()) {
            return emptyMap()
        }
        return with(TEnvTagNodeEnable.T_ENV_TAG_NODE_ENABLE) {
            dslContext.select(NODE_ID, ENABLE_NODE).from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .and(NODE_ID.`in`(nodeIds))
                .fetch()
                .associate { it.value1() to it.value2() }
        }
    }

    /**
     * 批量启用/停用动态环境下的节点（多 values + onDuplicateKeyUpdate，一条 SQL 完成）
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
        return with(TEnvTagNodeEnable.T_ENV_TAG_NODE_ENABLE) {
            val step = dslContext.insertInto(
                this,
                ENABLE_NODE,
                ENV_ID,
                NODE_ID,
                PROJECT_ID
            )
            nodeIds.forEach { nodeId ->
                step.values(enable, envId, nodeId, projectId)
            }
            step.onDuplicateKeyUpdate()
                .set(ENABLE_NODE, enable)
                .execute()
        }
    }

    fun delete(
        dslContext: DSLContext,
        projectId: String,
        envId: Long
    ) {
        with(TEnvTagNodeEnable.T_ENV_TAG_NODE_ENABLE) {
            dslContext.deleteFrom(this).where(PROJECT_ID.eq(projectId)).and(ENV_ID.eq(envId)).execute()
        }
    }
}