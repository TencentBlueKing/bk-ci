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

    /**
     * 清理已删除节点（NODE_STATUS = DELETED）的节点容器配置，一次删完不分批。
     * 只处理明确标记为已删除的节点；节点行不存在时的遗留配置不在此处理，避免把外部数据问题当成删除信号。
     */
    fun cleanDeletedNodeConfigs(context: DSLContext): Int {
        val config = TNodeDockerConfig.T_NODE_DOCKER_CONFIG
        val node = TNode.T_NODE
        return context.deleteFrom(config)
            .where(
                config.RESOURCE_ID.`in`(
                    DSL.select(node.NODE_ID).from(node)
                        .where(node.NODE_STATUS.eq(NodeStatus.DELETED.name))
                )
            )
            .execute()
    }

    /**
     * 清理已删除环境（IS_DELETED = true）的环境容器配置，一次删完不分批。
     * 只处理明确标记为已删除的环境；环境行不存在时的遗留配置不在此处理。
     */
    fun cleanDeletedEnvConfigs(context: DSLContext): Int {
        val config = TEnvDockerConfig.T_ENV_DOCKER_CONFIG
        val env = TEnv.T_ENV
        return context.deleteFrom(config)
            .where(
                config.RESOURCE_ID.`in`(
                    DSL.select(env.ENV_ID).from(env)
                        .where(env.IS_DELETED.eq(true))
                )
            )
            .execute()
    }

    companion object {
        private const val CHUNK_SIZE = 500
    }
}
