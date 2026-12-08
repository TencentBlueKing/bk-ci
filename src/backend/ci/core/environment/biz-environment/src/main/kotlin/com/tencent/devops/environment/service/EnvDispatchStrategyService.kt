package com.tencent.devops.environment.service

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.InvalidParamException
import com.tencent.devops.common.api.exception.PermissionForbiddenException
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.redis.RedisLock
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.environment.constant.EnvironmentMessageCode
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.EnvDispatchStrategyDao
import com.tencent.devops.environment.dao.NodeTagKeyDao
import com.tencent.devops.environment.pojo.DispatchEnvStrategyVO
import com.tencent.devops.environment.pojo.DispatchStrategyConfig
import com.tencent.devops.environment.pojo.EnabledStrategiesWithTags
import com.tencent.devops.environment.pojo.LabelSelector
import com.tencent.devops.environment.pojo.LabelSelectorVO
import com.tencent.devops.environment.pojo.ResourceRemaining
import com.tencent.devops.environment.pojo.enums.EnvType
import com.tencent.devops.environment.pojo.enums.NodeRule
import com.tencent.devops.environment.pojo.enums.NodeSelectStrategy
import com.tencent.devops.environment.pojo.enums.StrategyScope
import com.tencent.devops.environment.pojo.enums.StrategyType
import com.tencent.devops.environment.pojo.envOperate.EnvOperateContent
import com.tencent.devops.environment.pojo.envOperate.EnvOperateName
import com.tencent.devops.environment.pojo.envOperate.EnvOperateOrigin
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

@Suppress("TooManyFunctions", "ComplexCondition")
@Service
class EnvDispatchStrategyService @Autowired constructor(
    private val dslContext: DSLContext,
    private val redisOperation: RedisOperation,
    private val envDispatchStrategyDao: EnvDispatchStrategyDao,
    private val nodeTagKeyDao: NodeTagKeyDao,
    private val envDao: EnvDao,
    private val nodeTagService: NodeTagService,
    private val envOperateLogService: EnvOperateLogService
) {
    @Value("\${environment.strategy.count:10}")
    private val globalStrategyCount: Int = 10

    @Value("\${environment.strategy.labelselector.count:10}")
    private val globalStrategyLabelCount: Int = 10

    fun getOrInitStrategies(
        projectId: String,
        envId: Long,
        userId: String
    ): List<DispatchEnvStrategyVO> {
        val existing = envDispatchStrategyDao.listByEnv(dslContext, projectId, envId)
        if (existing.isNotEmpty()) {
            val tagKeyIds = mutableSetOf<Long>()
            existing.forEach { ex ->
                ex.labelSelector?.forEach { labelSelector ->
                    tagKeyIds.add(labelSelector.tagKeyId)
                }
            }
            if (tagKeyIds.isEmpty()) {
                return existing.map { DispatchEnvStrategyVO(it, null) }
            }
            val keyRecords = nodeTagKeyDao.fetchNodeKeyByIds(dslContext, projectId, tagKeyIds)
                .associate { it.id to it.keyName }
                .toMutableMap().apply { putAll(nodeTagService.getInternalKeys()) }
            return existing.map {
                DispatchEnvStrategyVO(it, it.labelSelector?.map { s ->
                    LabelSelectorVO(
                        tagKeyName = keyRecords[s.tagKeyId] ?: "",
                        tagKeyId = s.tagKeyId,
                        op = s.op,
                        values = s.values,
                    )
                })
            }
        }
        // 初始化前确认下是不是构建环境，只有构建环境有
        if (envDao.get(dslContext, projectId, envId).envType != EnvType.BUILD.name) {
            return emptyList()
        }
        val lock = strategiesUpdateLock(projectId, envId)
        // 遇见的概率及其小，第一次初始化后就没了，而且是页面，所以用户刷新下就好
        if (!lock.tryLock()) {
            return emptyList()
        }
        try {
            val defaults = DispatchStrategyConfig.buildDefaults(projectId, envId, userId)
            envDispatchStrategyDao.batchCreate(dslContext, defaults)
            return envDispatchStrategyDao.listByEnv(dslContext, projectId, envId)
                .map { DispatchEnvStrategyVO(it, null) }
        } finally {
            lock.unlock()
        }
    }

    fun getEnabledStrategies(projectId: String, envId: Long?): List<DispatchStrategyConfig> {
        if (envId == null) {
            return DispatchStrategyConfig.buildDefaults(projectId, 0, "system")
        }
        // 这里全拿出来是兼容没有开启过策略的情况
        val all = envDispatchStrategyDao.listByEnv(dslContext, projectId, envId)
        if (all.isEmpty()) {
            return DispatchStrategyConfig.buildDefaults(projectId, envId, "system")
        }
        val enabled = all.filter { it.enabled }
        if (enabled.isEmpty()) {
            // 兜底：仅为兼容"存量数据里策略已全部禁用"的环境（例如改库或历史数据）。
            // 正常路径不可达——updateStrategy 禁用、deleteStrategy 删除最后一个启用策略时都会被 enforceProtection 拦住。
            return all.filter { it.strategyType == StrategyType.DEFAULT }.map { it.copy(enabled = true) }
        }
        return enabled
    }

    fun createCustomStrategy(
        projectId: String,
        envId: Long,
        userId: String,
        strategyName: String?,
        scope: StrategyScope,
        nodeRule: NodeRule?,
        labelSelector: List<LabelSelector>?,
        envOperateOrigin: EnvOperateOrigin,
        resourceRemaining: ResourceRemaining? = null,
        nodeSelectStrategy: NodeSelectStrategy = NodeSelectStrategy.DEFAULT
    ): Long {
        resourceRemaining?.validate()
        // 初始化前确认下是不是构建环境，只有构建环境有
        if (envDao.get(dslContext, projectId, envId).envType != EnvType.BUILD.name) {
            return -1
        }
        val lock = strategiesUpdateLock(projectId, envId)
        if (!lock.tryLock()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_STRATEGY_NOW_USING)
        }
        try {
            // 校验重名
            if (!strategyName.isNullOrBlank() && envDispatchStrategyDao.checkDupName(
                    dslContext = dslContext,
                    projectId = projectId,
                    envId = envId,
                    name = strategyName,
                    ignoreIds = null
                )
            ) {
                throw InvalidParamException("strategy name $strategyName repeat")
            }
            // 校验数量限制
            val strategyCount = envDispatchStrategyDao.count(dslContext, projectId, envId, null)
            if (strategyCount > globalStrategyCount) {
                val projectCount =
                    redisOperation.get(genStrategyCountKey(projectId), true)?.toIntOrNull() ?: globalStrategyCount
                if (strategyCount > projectCount) {
                    throw PermissionForbiddenException(
                        message = I18nUtil.getCodeLanMessage(
                            EnvironmentMessageCode.ERROR_ENV_STRATEGY_COUNT_EXCEEDED,
                            params = arrayOf(envId.toString(), projectCount.toString())
                        )
                    )
                }
            }
            if ((labelSelector?.size ?: 0) > globalStrategyLabelCount) {
                val projectCount =
                    redisOperation.get(genStrategyLabelCountKey(projectId), true)?.toIntOrNull()
                        ?: globalStrategyLabelCount
                if ((labelSelector?.size ?: 0) > projectCount) {
                    throw PermissionForbiddenException(
                        message = I18nUtil.getCodeLanMessage(
                            EnvironmentMessageCode.ERROR_ENV_STRATEGY_TAG_COUNT_EXCEEDED,
                            params = arrayOf(envId.toString(), "", projectCount.toString())
                        )
                    )
                }
            }
            val existing = envDispatchStrategyDao.listByEnv(dslContext, projectId, envId)
            val maxPriority = existing.maxOfOrNull { it.priority } ?: -1
            val config = DispatchStrategyConfig(
                id = null,
                projectId = projectId,
                envId = envId,
                strategyType = StrategyType.CUSTOM,
                defaultStrategyCode = null,
                strategyName = strategyName,
                scope = scope,
                nodeRule = nodeRule,
                labelSelector = labelSelector,
                enabled = true,
                priority = maxPriority + 1,
                createdUser = userId,
                updatedUser = userId,
                resourceRemaining = resourceRemaining,
                nodeSelectStrategy = nodeSelectStrategy
            )
            val result = envDispatchStrategyDao.create(dslContext, config)
            envOperateLogService.addOperateLog(
                projectId = projectId,
                envId = envId,
                operateOrigin = envOperateOrigin,
                operateName = EnvOperateName.ADD_DISPATCH_STRATEGY,
                operateContent = EnvOperateContent(
                    content = strategyName,
                    resourceCount = 1
                ),
                operator = userId
            )
            return result
        } finally {
            lock.unlock()
        }
    }

    fun updateStrategy(
        projectId: String,
        id: Long,
        userId: String,
        strategyName: String? = null,
        scope: StrategyScope? = null,
        nodeRule: NodeRule? = null,
        labelSelector: List<LabelSelector>? = null,
        enabled: Boolean? = null,
        envOperateOrigin: EnvOperateOrigin,
        resourceRemaining: ResourceRemaining? = null,
        clearResourceRemaining: Boolean = false,
        expectedEnvId: Long? = null,
        nodeSelectStrategy: NodeSelectStrategy? = null
    ) {
        val existing = envDispatchStrategyDao.getById(dslContext, id)
            ?: throw InvalidParamException("Strategy not found: $id")
        if (existing.projectId != projectId || (expectedEnvId != null && existing.envId != expectedEnvId)) {
            throw InvalidParamException("Strategy not found: $id")
        }
        // 先校验阈值本身是否合法：阈值非法时无论策略类型都应报阈值错误（错误码统一）。
        // 阈值合法但策略不允许修改阈值时，再走下面的内置策略判断，报"不允许修改"。
        resourceRemaining?.validate()
        val isDefault = existing.strategyType == StrategyType.DEFAULT
        if (isDefault) {
            val nameChanged = strategyName != null && strategyName != existing.strategyName
            val scopeChanged = scope != null && scope != existing.scope
            val ruleChanged = nodeRule != null && nodeRule != existing.nodeRule
            val labelChanged = !labelSelector.isNullOrEmpty()
            if (nameChanged || scopeChanged || ruleChanged || labelChanged ||
                resourceRemaining != null || clearResourceRemaining
            ) {
                throw InvalidParamException("Default strategy only allows updating enabled and nodeSelectStrategy")
            }
        }
        // 校验重名
        if (!isDefault && !strategyName.isNullOrBlank() && envDispatchStrategyDao.checkDupName(
                dslContext = dslContext,
                projectId = projectId,
                envId = existing.envId,
                name = strategyName,
                ignoreIds = setOf(id)
            )
        ) {
            throw InvalidParamException("strategy name $strategyName repeat")
        }
        if (!isDefault && (labelSelector?.size ?: 0) > globalStrategyLabelCount) {
            val projectCount =
                redisOperation.get(genStrategyLabelCountKey(projectId), true)?.toIntOrNull()
                    ?: globalStrategyLabelCount
            if ((labelSelector?.size ?: 0) > projectCount) {
                throw PermissionForbiddenException(
                    message = I18nUtil.getCodeLanMessage(
                        EnvironmentMessageCode.ERROR_ENV_STRATEGY_TAG_COUNT_EXCEEDED,
                        params = arrayOf("", existing.strategyName ?: "", projectCount.toString())
                    )
                )
            }
        }
        // 不能存在全部都关闭的策略组
        if (existing.enabled && enabled == false) {
            enforceProtection(existing.projectId, existing.envId)
        }
        envDispatchStrategyDao.update(
            dslContext = dslContext,
            id = id,
            strategyName = if (isDefault) null else strategyName,
            scope = if (isDefault) null else scope,
            nodeRule = if (isDefault) null else nodeRule,
            labelSelector = if (isDefault) null else labelSelector,
            enabled = enabled,
            updatedUser = userId,
            resourceRemaining = if (isDefault) null else resourceRemaining,
            clearResourceRemaining = if (isDefault) false else clearResourceRemaining,
            nodeSelectStrategy = nodeSelectStrategy
        )
        envOperateLogService.addOperateLog(
            projectId = projectId,
            envId = existing.envId,
            operateOrigin = envOperateOrigin,
            operateName = EnvOperateName.UPDATE_DISPATCH_STRATEGY,
            operateContent = EnvOperateContent(
                content = strategyName ?: existing.strategyName,
                resourceCount = 1
            ),
            operator = userId
        )
    }

    fun deleteStrategy(
        userId: String,
        projectId: String,
        envId: Long,
        id: Long,
        envOperateOrigin: EnvOperateOrigin
    ) {
        val lock = strategiesUpdateLock(projectId, envId)
        if (!lock.tryLock()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_STRATEGY_NOW_USING)
        }
        try {
            val existing = envDispatchStrategyDao.getById(dslContext, id)
                ?: throw InvalidParamException("Strategy not found: $id")
            if (existing.projectId != projectId || existing.envId != envId) {
                throw InvalidParamException("Strategy not found: $id")
            }
            if (existing.strategyType == StrategyType.DEFAULT) {
                throw InvalidParamException("Cannot delete default strategy")
            }
            if (existing.enabled) {
                enforceProtection(projectId, envId, removingEnabledCount = 1L, action = "delete")
            }
            envDispatchStrategyDao.delete(dslContext, projectId, envId, id)
            envOperateLogService.addOperateLog(
                projectId = projectId,
                envId = existing.envId,
                operateOrigin = envOperateOrigin,
                operateName = EnvOperateName.DELETE_DISPATCH_STRATEGY,
                operateContent = EnvOperateContent(
                    content = existing.strategyName,
                    resourceCount = 1
                ),
                operator = userId
            )
        } finally {
            lock.unlock()
        }
    }

    fun batchDeleteStrategy(
        userId: String,
        projectId: String,
        envId: Long,
        ids: Set<Long>,
        envOperateOrigin: EnvOperateOrigin
    ) {
        if (ids.isEmpty()) return
        val lock = strategiesUpdateLock(projectId, envId)
        if (!lock.tryLock()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_STRATEGY_NOW_USING)
        }
        try {
            val existing = envDispatchStrategyDao.getByIds(dslContext, ids)
            if (existing.size != ids.size || existing.any { it.projectId != projectId || it.envId != envId }) {
                throw InvalidParamException("Strategy not found")
            }
            if (existing.any { it.strategyType == StrategyType.DEFAULT }) {
                throw InvalidParamException("Cannot delete default strategy")
            }
            val removingEnabledCount = existing.count { it.enabled }.toLong()
            if (removingEnabledCount > 0L) {
                enforceProtection(projectId, envId, removingEnabledCount = removingEnabledCount, action = "delete")
            }
            envDispatchStrategyDao.batchDelete(dslContext, projectId, envId, ids)
            envOperateLogService.addOperateLog(
                projectId = projectId,
                envId = envId,
                operateOrigin = envOperateOrigin,
                operateName = EnvOperateName.UPDATE_DISPATCH_STRATEGY,
                operateContent = EnvOperateContent(
                    content = JsonUtil.toJson(existing.map { it.strategyName }, false),
                    resourceCount = ids.size
                ),
                operator = userId
            )
        } finally {
            lock.unlock()
        }
    }

    fun reorderStrategies(
        userId: String,
        projectId: String,
        envId: Long,
        orderedIds: List<Long>,
        envOperateOrigin: EnvOperateOrigin
    ) {
        val lock = strategiesUpdateLock(projectId, envId)
        if (!lock.tryLock()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_STRATEGY_NOW_USING)
        }
        try {
            // 这里每次过来排序的一定要是所有id
            val all = envDispatchStrategyDao.listByEnv(dslContext, projectId, envId).map { it.id }.toSet()
            if (all != orderedIds.toSet()) {
                throw InvalidParamException("strategy Prioritization requires that all strategies be ranked")
            }
            val updates = orderedIds.mapIndexed { index, id -> Pair(id, index) }
            envDispatchStrategyDao.batchUpdatePriority(dslContext, updates)
            envOperateLogService.addOperateLog(
                projectId = projectId,
                envId = envId,
                operateOrigin = envOperateOrigin,
                operateName = EnvOperateName.UPDATE_DISPATCH_STRATEGY_ORDER,
                operateContent = EnvOperateContent(
                    content = null,
                    resourceCount = updates.size
                ),
                operator = userId
            )
        } finally {
            lock.unlock()
        }
    }

    fun getEnabledStrategiesWithTags(
        projectId: String,
        envId: Long,
        nodeIds: Set<Long>
    ): EnabledStrategiesWithTags {
        val strategies = getEnabledStrategies(projectId, envId)
        val tagKeys = mutableMapOf<Long, String>()
        val nodeTagValues = if (nodeIds.isNotEmpty() && strategies.any { !it.labelSelector.isNullOrEmpty() }) {
            val tagMap = nodeTagService.fetchNodeTags(projectId, nodeIds)
            val result = mutableMapOf<Long, Map<Long, Set<String>>>()
            tagMap.forEach { (nodeId, tags) ->
                result[nodeId] = tags.associate {
                    it.tagKeyId to it.tagValues.map { v ->
                        v.tagValueName
                    }.toSet()
                }
                tagKeys.putAll(tags.associate { it.tagKeyId to it.tagKeyName })
            }
            result
        } else {
            emptyMap()
        }
        return EnabledStrategiesWithTags(
            strategies = strategies,
            nodeTagValues = nodeTagValues,
            tagKeys = tagKeys
        )
    }

    private fun enforceProtection(
        projectId: String,
        envId: Long,
        removingEnabledCount: Long = 1L,
        action: String = "disable"
    ) {
        val enabledCount = envDispatchStrategyDao.count(dslContext, projectId, envId, true)
        if (enabledCount <= removingEnabledCount) {
            throw InvalidParamException("Cannot $action strategy when no strategy is enabled")
        }
    }

    private fun strategiesUpdateLock(projectId: String, envId: Long) = RedisLock(
        redisOperation,
        "$STRATEGY_UPDATE_LOCK_PREFIX:$projectId:$envId",
        60,
    )

    companion object {
        private const val STRATEGY_UPDATE_LOCK_PREFIX = "environment:strategy:update:"

        private fun genStrategyCountKey(projectId: String) = "environment:strategy:$projectId:count"
        private fun genStrategyLabelCountKey(projectId: String) = "environment:strategy:$projectId:labelselector:count"
    }
}
