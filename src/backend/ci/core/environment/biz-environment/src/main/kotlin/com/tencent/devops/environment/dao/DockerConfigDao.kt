package com.tencent.devops.environment.dao

import com.tencent.devops.environment.pojo.AgentDockerConfig
import com.tencent.devops.environment.pojo.DockerConfigScope
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.model.environment.tables.TEnv
import com.tencent.devops.model.environment.tables.TEnvDockerConfig
import com.tencent.devops.model.environment.tables.TNode
import com.tencent.devops.model.environment.tables.TNodeDockerConfig
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
class DockerConfigDao {

    fun list(
        context: DSLContext,
        scope: DockerConfigScope,
        projectId: String,
        ids: Collection<Long>
    ): Map<Long, AgentDockerConfig> {
        if (ids.isEmpty()) return emptyMap()
        return ids.chunked(CHUNK_SIZE).flatMap { batch ->
            if (scope == DockerConfigScope.ENV) {
                with(TEnvDockerConfig.T_ENV_DOCKER_CONFIG) {
                    context.select(RESOURCE_ID, CPUS, MEMORY).from(this)
                        .where(PROJECT_ID.eq(projectId)).and(RESOURCE_ID.`in`(batch))
                        .fetch { it.value1() to AgentDockerConfig(cpus = it.value2(), memory = it.value3()) }
                }
            } else {
                with(TNodeDockerConfig.T_NODE_DOCKER_CONFIG) {
                    context.select(RESOURCE_ID, CPUS, MEMORY, CONTAINER_RUNTIME).from(this)
                        .where(PROJECT_ID.eq(projectId)).and(RESOURCE_ID.`in`(batch))
                        .fetch {
                            it.value1() to AgentDockerConfig(
                                cpus = it.value2(),
                                memory = it.value3(),
                                containerRuntime = it.value4() ?: AgentDockerConfig.DEFAULT_CONTAINER_RUNTIME
                            )
                        }
                }
            }
        }.toMap()
    }

    fun save(
        context: DSLContext,
        scope: DockerConfigScope,
        projectId: String,
        resourceId: Long,
        config: AgentDockerConfig,
        userId: String
    ) {
        val isDefault = config.cpus == null && config.memory == null &&
            config.containerRuntime == AgentDockerConfig.DEFAULT_CONTAINER_RUNTIME
        val now = LocalDateTime.now()
        if (scope == DockerConfigScope.ENV) {
            with(TEnvDockerConfig.T_ENV_DOCKER_CONFIG) {
                // 环境不保存容器引擎，CPU/内存都不限时等同于默认配置
                if (config.cpus == null && config.memory == null) {
                    context.deleteFrom(this).where(PROJECT_ID.eq(projectId)).and(RESOURCE_ID.eq(resourceId)).execute()
                    return
                }
                context.insertInto(this)
                    .set(PROJECT_ID, projectId)
                    .set(RESOURCE_ID, resourceId)
                    .set(CPUS, config.cpus)
                    .set(MEMORY, config.memory)
                    .set(UPDATED_USER, userId)
                    .set(UPDATED_TIME, now)
                    .onDuplicateKeyUpdate()
                    .set(CPUS, config.cpus)
                    .set(MEMORY, config.memory)
                    .set(UPDATED_USER, userId)
                    .set(UPDATED_TIME, now)
                    .execute()
            }
            return
        }
        with(TNodeDockerConfig.T_NODE_DOCKER_CONFIG) {
            if (isDefault) {
                context.deleteFrom(this).where(PROJECT_ID.eq(projectId)).and(RESOURCE_ID.eq(resourceId)).execute()
                return
            }
            context.insertInto(this)
                .set(PROJECT_ID, projectId)
                .set(RESOURCE_ID, resourceId)
                .set(CPUS, config.cpus)
                .set(MEMORY, config.memory)
                .set(CONTAINER_RUNTIME, config.containerRuntime)
                .set(UPDATED_USER, userId)
                .set(UPDATED_TIME, now)
                .onDuplicateKeyUpdate()
                .set(CPUS, config.cpus)
                .set(MEMORY, config.memory)
                .set(CONTAINER_RUNTIME, config.containerRuntime)
                .set(UPDATED_USER, userId)
                .set(UPDATED_TIME, now)
                .execute()
        }
    }

    fun transferNodeConfig(context: DSLContext, sourceProjectId: String, targetProjectId: String, nodeId: Long) {
        with(TNodeDockerConfig.T_NODE_DOCKER_CONFIG) {
            context.update(this).set(PROJECT_ID, targetProjectId)
                .where(PROJECT_ID.eq(sourceProjectId)).and(RESOURCE_ID.eq(nodeId))
                .execute()
        }
    }

    /** 清理节点已删除（或不存在）的节点容器配置，单次最多 [limit] 条 */
    fun cleanDeletedNodeConfigs(context: DSLContext, limit: Int): Int {
        val config = TNodeDockerConfig.T_NODE_DOCKER_CONFIG
        val node = TNode.T_NODE
        return context.deleteFrom(config)
            .whereNotExists(
                DSL.selectOne().from(node)
                    .where(node.NODE_ID.eq(config.RESOURCE_ID))
                    .and(node.PROJECT_ID.eq(config.PROJECT_ID))
                    .and(node.NODE_STATUS.ne(NodeStatus.DELETED.name))
            )
            .limit(limit)
            .execute()
    }

    /** 清理环境已删除（或不存在）的环境容器配置，单次最多 [limit] 条 */
    fun cleanDeletedEnvConfigs(context: DSLContext, limit: Int): Int {
        val config = TEnvDockerConfig.T_ENV_DOCKER_CONFIG
        val env = TEnv.T_ENV
        return context.deleteFrom(config)
            .whereNotExists(
                DSL.selectOne().from(env)
                    .where(env.ENV_ID.eq(config.RESOURCE_ID))
                    .and(env.PROJECT_ID.eq(config.PROJECT_ID))
                    .and(env.IS_DELETED.eq(false))
            )
            .limit(limit)
            .execute()
    }

    companion object {
        private const val CHUNK_SIZE = 500
    }
}
