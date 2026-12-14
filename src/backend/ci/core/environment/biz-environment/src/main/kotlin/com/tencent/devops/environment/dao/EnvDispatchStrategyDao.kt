package com.tencent.devops.environment.dao

import com.fasterxml.jackson.core.type.TypeReference
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.environment.pojo.DispatchStrategyConfig
import com.tencent.devops.environment.pojo.LabelSelector
import com.tencent.devops.environment.pojo.ResourceRemaining
import com.tencent.devops.environment.pojo.enums.DefaultStrategyCode
import com.tencent.devops.environment.pojo.enums.NodeRule
import com.tencent.devops.environment.pojo.enums.NodeSelectStrategy
import com.tencent.devops.environment.pojo.enums.StrategyScope
import com.tencent.devops.environment.pojo.enums.StrategyType
import com.tencent.devops.model.environment.tables.TEnvDispatchStrategy
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.Record
import org.jooq.RecordMapper
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
class EnvDispatchStrategyDao {

    fun create(dslContext: DSLContext, config: DispatchStrategyConfig): Long {
        val now = LocalDateTime.now()
        with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
            return dslContext.insertInto(
                this, PROJECT_ID, ENV_ID, STRATEGY_TYPE, DEFAULT_STRATEGY_CODE,
                STRATEGY_NAME, SCOPE, NODE_RULE, LABEL_SELECTOR, ENABLED, PRIORITY,
                CREATED_USER, UPDATED_USER, CREATED_TIME, UPDATED_TIME, RESOURCE_REMAINING,
                NODE_SELECT_STRATEGY_FIELD
            ).values(
                config.projectId, config.envId, config.strategyType.name,
                config.defaultStrategyCode?.name, config.strategyName,
                config.scope.name, config.nodeRule?.name,
                config.labelSelector?.let { JsonUtil.toJson(it) },
                config.enabled, config.priority, config.createdUser, config.updatedUser, now, now,
                config.resourceRemaining?.let { JsonUtil.toJson(it) },
                config.nodeSelectStrategy.name
            ).returning(ID).fetchOne()!!.id
        }
    }

    fun batchCreate(dslContext: DSLContext, configs: List<DispatchStrategyConfig>) {
        val now = LocalDateTime.now()
        with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
            val insert = dslContext.insertInto(
                this, PROJECT_ID, ENV_ID, STRATEGY_TYPE, DEFAULT_STRATEGY_CODE,
                STRATEGY_NAME, SCOPE, NODE_RULE, LABEL_SELECTOR, ENABLED, PRIORITY,
                CREATED_USER, UPDATED_USER, CREATED_TIME, UPDATED_TIME, RESOURCE_REMAINING,
                NODE_SELECT_STRATEGY_FIELD
            )
            configs.forEach { config ->
                insert.values(
                    config.projectId, config.envId, config.strategyType.name,
                    config.defaultStrategyCode?.name, config.strategyName,
                    config.scope.name, config.nodeRule?.name,
                    config.labelSelector?.let { JsonUtil.toJson(it) },
                    config.enabled, config.priority, config.createdUser, config.updatedUser, now, now,
                    config.resourceRemaining?.let { JsonUtil.toJson(it) },
                    config.nodeSelectStrategy.name
                )
            }
            insert.execute()
        }
    }

    fun update(
        dslContext: DSLContext,
        id: Long,
        strategyName: String?,
        scope: StrategyScope?,
        nodeRule: NodeRule?,
        labelSelector: List<LabelSelector>?,
        enabled: Boolean?,
        updatedUser: String,
        resourceRemaining: ResourceRemaining? = null,
        clearResourceRemaining: Boolean = false,
        nodeSelectStrategy: NodeSelectStrategy? = null
    ) {
        with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
            val step = dslContext.update(this)
                .set(UPDATED_TIME, LocalDateTime.now())
                .set(UPDATED_USER, updatedUser)
            strategyName?.let { step.set(STRATEGY_NAME, it) }
            scope?.let { step.set(SCOPE, it.name) }
            nodeRule?.let { step.set(NODE_RULE, it.name) }
            if (labelSelector != null) {
                step.set(LABEL_SELECTOR, JsonUtil.toJson(labelSelector))
            }
            if (resourceRemaining != null || clearResourceRemaining) {
                step.set(RESOURCE_REMAINING, resourceRemaining?.let { JsonUtil.toJson(it) })
            }
            nodeSelectStrategy?.let { step.set(NODE_SELECT_STRATEGY_FIELD, it.name) }
            enabled?.let { step.set(ENABLED, it) }
            step.where(ID.eq(id)).execute()
        }
    }

    fun delete(dslContext: DSLContext, projectId: String, envId: Long, id: Long) {
        with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
            dslContext.deleteFrom(this)
                .where(ID.eq(id))
                .and(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .execute()
        }
    }

    fun batchDelete(dslContext: DSLContext, projectId: String, envId: Long, ids: Set<Long>) {
        with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
            dslContext.deleteFrom(this)
                .where(ID.`in`(ids))
                .and(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .execute()
        }
    }

    fun getById(dslContext: DSLContext, id: Long): DispatchStrategyConfig? {
        with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
            return dslContext.select(selectFields()).from(this).where(ID.eq(id)).fetchAny(strategyMapper)
        }
    }

    fun getByIds(dslContext: DSLContext, ids: Set<Long>): List<DispatchStrategyConfig> {
        with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
            return dslContext.select(selectFields()).from(this).where(ID.`in`(ids)).fetch(strategyMapper)
        }
    }

    fun listByEnv(
        dslContext: DSLContext,
        projectId: String,
        envId: Long
    ): List<DispatchStrategyConfig> {
        with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
            return dslContext.select(selectFields()).from(this)
                .where(PROJECT_ID.eq(projectId)).and(ENV_ID.eq(envId))
                .orderBy(PRIORITY.asc()).fetch(strategyMapper)
        }
    }

    fun batchUpdatePriority(dslContext: DSLContext, updates: List<Pair<Long, Int>>) {
        val now = LocalDateTime.now()
        with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
            dslContext.batched { ctx ->
                updates.forEach { (id, priority) ->
                    ctx.dsl().update(this).set(PRIORITY, priority).set(UPDATED_TIME, now)
                        .where(ID.eq(id)).execute()
                }
            }
        }
    }

    fun count(dslContext: DSLContext, projectId: String, envId: Long, enabled: Boolean?): Long {
        with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
            val dsl = dslContext.selectCount().from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
            enabled?.let { dsl.and(ENABLED.eq(enabled)) }
            return dsl.fetchOne(0, Long::class.java)!!
        }
    }

    fun checkDupName(
        dslContext: DSLContext,
        projectId: String,
        envId: Long,
        name: String,
        ignoreIds: Set<Long>?
    ): Boolean {
        with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
            val dsl = dslContext.selectCount().from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .and(STRATEGY_NAME.eq(name))
            ignoreIds?.let {
                dsl.andNot(ID.`in`(ignoreIds))
            }
            return dsl.fetchOne(0, Long::class.java)!! > 0
        }
    }

    private fun TEnvDispatchStrategy.selectFields(): List<Field<*>> {
        val base = fields().toList()
        return if (base.any { it.name.equals(NODE_SELECT_STRATEGY_COLUMN, ignoreCase = true) }) {
            base
        } else {
            base + NODE_SELECT_STRATEGY_FIELD
        }
    }

    companion object {
        private const val NODE_SELECT_STRATEGY_COLUMN = "NODE_SELECT_STRATEGY"
        internal val NODE_SELECT_STRATEGY_FIELD: Field<String> =
            DSL.field(DSL.name(NODE_SELECT_STRATEGY_COLUMN), String::class.java)
        private val strategyMapper = EnvDispatchStrategyRecordMapper()
    }
}

class EnvDispatchStrategyRecordMapper :
    RecordMapper<Record, DispatchStrategyConfig> {
    override fun map(record: Record?): DispatchStrategyConfig? {
        return record?.let {
            with(TEnvDispatchStrategy.T_ENV_DISPATCH_STRATEGY) {
                val selectStrategy = it.get(EnvDispatchStrategyDao.NODE_SELECT_STRATEGY_FIELD)
                    ?.takeIf { value -> value.isNotBlank() }
                    ?.let { value -> NodeSelectStrategy.valueOf(value) }
                    ?: NodeSelectStrategy.DEFAULT
                DispatchStrategyConfig(
                    id = it.get(ID), projectId = it.get(PROJECT_ID), envId = it.get(ENV_ID),
                    strategyType = StrategyType.valueOf(it.get(STRATEGY_TYPE)),
                    defaultStrategyCode = it.get(DEFAULT_STRATEGY_CODE)?.let {
                        code -> DefaultStrategyCode.valueOf(code)
                    },
                    strategyName = it.get(STRATEGY_NAME),
                    scope = StrategyScope.valueOf(it.get(SCOPE)),
                    nodeRule = it.get(NODE_RULE)?.let { rule -> NodeRule.valueOf(rule) },
                    labelSelector = it.get(LABEL_SELECTOR)?.let { json ->
                        JsonUtil.to(json, object : TypeReference<List<LabelSelector>>() {})
                    },
                    enabled = it.get(ENABLED), priority = it.get(PRIORITY),
                    createdUser = it.get(CREATED_USER), updatedUser = it.get(UPDATED_USER),
                    resourceRemaining = it.get(RESOURCE_REMAINING)?.let { json ->
                        JsonUtil.to(json, ResourceRemaining::class.java)
                    },
                    nodeSelectStrategy = selectStrategy
                )
            }
        }
    }
}
