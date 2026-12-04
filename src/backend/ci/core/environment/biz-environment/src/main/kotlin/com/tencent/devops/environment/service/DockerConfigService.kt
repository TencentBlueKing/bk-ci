package com.tencent.devops.environment.service

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.PermissionForbiddenException
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.redis.RedisLock
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.environment.constant.EnvironmentMessageCode
import com.tencent.devops.environment.dao.DockerConfigDao
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.AgentDockerConfig
import com.tencent.devops.environment.pojo.BatchDockerConfigRequest
import com.tencent.devops.environment.pojo.DockerConfigRequest
import com.tencent.devops.environment.pojo.DockerConfigScope
import com.tencent.devops.environment.pojo.enums.EnvType
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.model.environment.tables.TEnv
import com.tencent.devops.model.environment.tables.TNode
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

@Service
class DockerConfigService @Autowired constructor(
    private val context: DSLContext,
    private val dao: DockerConfigDao,
    private val nodeDao: NodeDao,
    private val envDao: EnvDao,
    private val permissions: EnvironmentPermissionService,
    private val redisOperation: RedisOperation
) {
    fun forAgents(projectId: String, nodeIds: Collection<Long>, envId: Long? = null): Map<Long, AgentDockerConfig> {
        val nodes = dao.list(context, DockerConfigScope.NODE, projectId, nodeIds)
        if (envId == null) return nodes
        val env = dao.list(context, DockerConfigScope.ENV, projectId, listOf(envId))[envId] ?: AgentDockerConfig()
        // An environment without limits intentionally DOES NOT inherit the selected node's limits.
        return nodeIds.associateWith {
            env.copy(containerRuntime = nodes[it]?.containerRuntime ?: AgentDockerConfig.DEFAULT_CONTAINER_RUNTIME)
        }
    }

    fun get(userId: String, projectId: String, scope: DockerConfigScope, id: Long): AgentDockerConfig {
        checkPermission(userId, projectId, scope, id, AuthPermission.VIEW)
        return dao.list(context, scope, projectId, listOf(id))[id] ?: AgentDockerConfig()
    }

    fun save(userId: String, projectId: String, scope: DockerConfigScope, id: Long, request: DockerConfigRequest) {
        request.validate()
        checkPermission(userId, projectId, scope, id, AuthPermission.EDIT)
        context.transaction { configuration ->
            val tx = DSL.using(configuration)
            if (scope == DockerConfigScope.ENV) {
                checkEnvScope(tx, projectId, id, request)
            } else {
                checkNodeScope(lockNodes(tx, projectId, listOf(id)).firstOrNull(), id, request)
            }
            val old = dao.list(tx, scope, projectId, listOf(id))[id]
            dao.save(tx, scope, projectId, id, merge(old, request), userId)
        }
    }

    fun batch(userId: String, projectId: String, request: BatchDockerConfigRequest): Int {
        if (request.nodeIds.isEmpty() || request.nodeIds.size > MAX_BATCH_SIZE) {
            throw ErrorCodeException(
                errorCode = EnvironmentMessageCode.ERROR_DOCKER_CONFIG_BATCH_NODE_COUNT,
                params = arrayOf(MAX_BATCH_SIZE.toString())
            )
        }
        val config = request.config
        if (config.cpus == null && config.memory == null) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_DOCKER_CONFIG_BATCH_NOTHING_CHANGED)
        }
        if (config.containerRuntime != null) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_DOCKER_CONFIG_BATCH_RUNTIME_UNSUPPORTED)
        }
        config.validate()
        val ids = request.nodeIds.map(HashUtil::decodeIdToLong).toSet()
        checkBatchNodePermission(userId, projectId, ids)
        return context.transactionResult { configuration ->
            val tx = DSL.using(configuration)
            val eligible = lockNodes(tx, projectId, ids).filter { node ->
                node.nodeType == NodeType.THIRDPARTY.name && node.osName.equals(LINUX, true) &&
                    node.nodeStatus != NodeStatus.DELETED.name
            }.map { it.nodeId }
            if (eligible.isEmpty()) {
                throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_DOCKER_CONFIG_NO_LINUX_BUILD_NODE)
            }
            val olds = dao.list(tx, DockerConfigScope.NODE, projectId, eligible)
            eligible.forEach { id ->
                dao.save(tx, DockerConfigScope.NODE, projectId, id, merge(olds[id], config), userId)
            }
            eligible.size
        }
    }

    @Scheduled(initialDelay = 60000, fixedDelay = 60000)
    fun cleanDeletedResources() {
        // 多实例部署时只需一个实例执行，抢不到锁直接跳过本轮
        RedisLock(redisOperation, CLEAN_LOCK_KEY, CLEAN_LOCK_EXPIRED_SECONDS).use { lock ->
            if (!lock.tryLock()) {
                logger.info("$CLEAN_LOCK_KEY is locked, skip")
                return
            }
            val nodeCount = dao.cleanDeletedNodeConfigs(context, CLEAN_LIMIT)
            val envCount = dao.cleanDeletedEnvConfigs(context, CLEAN_LIMIT)
            if (nodeCount > 0 || envCount > 0) {
                logger.info("cleanDeletedResources|node=$nodeCount|env=$envCount")
            }
        }
    }

    private fun merge(old: AgentDockerConfig?, request: DockerConfigRequest): AgentDockerConfig {
        val base = old ?: AgentDockerConfig()
        return AgentDockerConfig(
            cpus = if (request.cpus == null) base.cpus else request.cpus?.takeIf { it.isNotBlank() },
            memory = if (request.memory == null) base.memory else request.memory?.takeIf { it.isNotBlank() },
            containerRuntime = request.containerRuntime ?: base.containerRuntime
        )
    }

    private fun checkPermission(
        userId: String,
        projectId: String,
        scope: DockerConfigScope,
        id: Long,
        permission: AuthPermission
    ) {
        if (scope == DockerConfigScope.ENV) {
            envDao.getOrNull(context, projectId, id) ?: throw ErrorCodeException(
                errorCode = EnvironmentMessageCode.ERROR_ENV_NOT_EXISTS,
                params = arrayOf(HashUtil.encodeLongId(id))
            )
            if (!permissions.checkEnvPermission(userId, projectId, id, permission)) {
                throw permissionDenied(
                    userId,
                    if (permission == AuthPermission.VIEW) {
                        EnvironmentMessageCode.ERROR_ENV_NO_VIEW_PERMISSSION
                    } else {
                        EnvironmentMessageCode.ERROR_ENV_NO_EDIT_PERMISSSION
                    }
                )
            }
            return
        }
        val node = nodeDao.get(context, projectId, id) ?: throw ErrorCodeException(
            errorCode = EnvironmentMessageCode.ERROR_NODE_NOT_EXISTS,
            params = arrayOf(HashUtil.encodeLongId(id))
        )
        if (!permissions.checkNodePermission(userId, projectId, id, permission, nodeResourceType(node.nodeType))) {
            throw permissionDenied(
                userId,
                if (permission == AuthPermission.VIEW) {
                    EnvironmentMessageCode.ERROR_NODE_NO_VIEW_PERMISSSION
                } else {
                    EnvironmentMessageCode.ERROR_NODE_NO_EDIT_PERMISSSION
                }
            )
        }
    }

    /** 批量鉴权：按资源类型各拉一次有权限的节点列表，避免逐个节点调用权限中心 */
    private fun checkBatchNodePermission(userId: String, projectId: String, ids: Set<Long>) {
        val nodes = nodeDao.listAllByIds(context, projectId, ids)
        val missing = ids - nodes.map { it.nodeId }.toSet()
        if (missing.isNotEmpty()) {
            throw ErrorCodeException(
                errorCode = EnvironmentMessageCode.ERROR_NODE_NOT_EXISTS,
                params = arrayOf(missing.joinToString(",") { HashUtil.encodeLongId(it) })
            )
        }
        val denied = nodes.groupBy { nodeResourceType(it.nodeType) }.flatMap { (resourceType, group) ->
            val allowed = permissions.listNodeByPermission(userId, projectId, AuthPermission.EDIT, resourceType)
            group.filter { it.nodeId !in allowed }
        }
        if (denied.isNotEmpty()) {
            throw ErrorCodeException(
                errorCode = EnvironmentMessageCode.ERROR_NODES_NO_EDIT_PERMISSSION,
                params = arrayOf(denied.joinToString(",") { it.displayName?.ifBlank { null } ?: it.nodeIp })
            )
        }
    }

    private fun checkEnvScope(tx: DSLContext, projectId: String, id: Long, request: DockerConfigRequest) {
        // 锁住父记录，串行化同一资源的部分字段并发修改
        val env = with(TEnv.T_ENV) {
            tx.selectFrom(this).where(ENV_ID.eq(id)).and(PROJECT_ID.eq(projectId)).forUpdate().fetchOne()
        } ?: throw ErrorCodeException(
            errorCode = EnvironmentMessageCode.ERROR_ENV_NOT_EXISTS,
            params = arrayOf(HashUtil.encodeLongId(id))
        )
        if (env.envType != EnvType.BUILD.name) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_DOCKER_CONFIG_ENV_ONLY_BUILD)
        }
        if (request.containerRuntime != null) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_DOCKER_CONFIG_ENV_RUNTIME_UNSUPPORTED)
        }
    }

    private fun checkNodeScope(node: TNodeRecord?, id: Long, request: DockerConfigRequest) {
        if (node == null) {
            throw ErrorCodeException(
                errorCode = EnvironmentMessageCode.ERROR_NODE_NOT_EXISTS,
                params = arrayOf(HashUtil.encodeLongId(id))
            )
        }
        if (node.nodeStatus == NodeStatus.DELETED.name || !node.osName.equals(LINUX, true) ||
            node.nodeType !in SUPPORTED_NODE_TYPES
        ) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_DOCKER_CONFIG_NODE_UNSUPPORTED)
        }
        if (node.nodeType == NodeType.CREATE.name && (request.cpus != null || request.memory != null)) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_DOCKER_CONFIG_CREATE_NODE_RUNTIME_ONLY)
        }
    }

    /** 按 NODE_ID 顺序加锁，避免批量与单个修改交错时死锁 */
    private fun lockNodes(tx: DSLContext, projectId: String, ids: Collection<Long>): List<TNodeRecord> =
        with(TNode.T_NODE) {
            tx.selectFrom(this).where(PROJECT_ID.eq(projectId)).and(NODE_ID.`in`(ids))
                .orderBy(NODE_ID.asc()).forUpdate().fetch()
        }

    private fun nodeResourceType(nodeType: String?) = if (nodeType == NodeType.CREATE.name) {
        AuthResourceType.CREATIVE_STREAM_NODE
    } else {
        AuthResourceType.ENVIRONMENT_ENV_NODE
    }

    private fun permissionDenied(userId: String, messageCode: String) = PermissionForbiddenException(
        message = I18nUtil.getCodeLanMessage(messageCode, language = I18nUtil.getLanguage(userId))
    )

    companion object {
        private val logger = LoggerFactory.getLogger(DockerConfigService::class.java)
        private const val LINUX = "LINUX"
        private const val MAX_BATCH_SIZE = 500
        private const val CLEAN_LIMIT = 500
        private const val CLEAN_LOCK_KEY = "environment:docker_config:clean_deleted"
        private const val CLEAN_LOCK_EXPIRED_SECONDS = 50L
        private val SUPPORTED_NODE_TYPES = setOf(NodeType.THIRDPARTY.name, NodeType.CREATE.name)
    }
}
