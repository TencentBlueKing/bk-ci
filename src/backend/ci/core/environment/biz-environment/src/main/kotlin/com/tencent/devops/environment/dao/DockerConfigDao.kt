package com.tencent.devops.environment.dao

import com.tencent.devops.environment.pojo.AgentDockerConfig
import com.tencent.devops.environment.pojo.DockerConfigScope
import com.tencent.devops.model.environment.tables.TEnvDockerConfig
import com.tencent.devops.model.environment.tables.TNodeDockerConfig
import org.jooq.DSLContext
import org.jooq.util.mysql.MySQLDSL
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
        if (scope == DockerConfigScope.ENV) {
            with(TEnvDockerConfig.T_ENV_DOCKER_CONFIG) {
                // 环境不保存容器引擎，CPU/内存都不限时等同于默认配置
                if (config.cpus == null && config.memory == null) {
                    deleteEnvConfig(context, projectId, resourceId)
                    return
                }
                val now = LocalDateTime.now()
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
        saveNodes(context, projectId, mapOf(resourceId to config), userId)
    }

    /** 调用方在同一事务锁定父节点并合并旧值。默认配置不留行，其余配置按主键批量写入。 */
    fun saveNodes(context: DSLContext, projectId: String, configs: Map<Long, AgentDockerConfig>, userId: String) {
        val (defaults, updates) = configs.entries.partition { (_, config) ->
            config.cpus == null && config.memory == null &&
                config.containerRuntime == AgentDockerConfig.DEFAULT_CONTAINER_RUNTIME
        }
        deleteNodeConfigs(context, projectId, defaults.map { it.key })
        if (updates.isEmpty()) return
        val now = LocalDateTime.now()
        with(TNodeDockerConfig.T_NODE_DOCKER_CONFIG) {
            val step = context.insertInto(
                this, PROJECT_ID, RESOURCE_ID, CPUS, MEMORY, CONTAINER_RUNTIME, UPDATED_USER, UPDATED_TIME
            )
            updates.forEach { (id, config) ->
                step.values(projectId, id, config.cpus, config.memory, config.containerRuntime, userId, now)
            }
            step.onDuplicateKeyUpdate()
                .set(CPUS, MySQLDSL.values(CPUS))
                .set(MEMORY, MySQLDSL.values(MEMORY))
                .set(CONTAINER_RUNTIME, MySQLDSL.values(CONTAINER_RUNTIME))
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

    fun deleteNodeConfigs(context: DSLContext, projectId: String, nodeIds: Collection<Long>): Int {
        if (nodeIds.isEmpty()) return 0
        with(TNodeDockerConfig.T_NODE_DOCKER_CONFIG) {
            return nodeIds.chunked(CHUNK_SIZE).sumOf { ids ->
                context.deleteFrom(this).where(PROJECT_ID.eq(projectId)).and(RESOURCE_ID.`in`(ids)).execute()
            }
        }
    }

    fun deleteEnvConfig(context: DSLContext, projectId: String, envId: Long): Int {
        with(TEnvDockerConfig.T_ENV_DOCKER_CONFIG) {
            return context.deleteFrom(this).where(PROJECT_ID.eq(projectId)).and(RESOURCE_ID.eq(envId)).execute()
        }
    }

    companion object {
        private const val CHUNK_SIZE = 500
    }
}
