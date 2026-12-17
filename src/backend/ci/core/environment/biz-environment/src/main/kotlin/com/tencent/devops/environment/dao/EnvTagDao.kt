package com.tencent.devops.environment.dao

import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.environment.pojo.NodeTag
import com.tencent.devops.environment.pojo.NodeTagAddOrDeleteTagItem
import com.tencent.devops.environment.pojo.NodeTagCanUpdateType
import com.tencent.devops.environment.pojo.NodeTagValue
import com.tencent.devops.environment.pojo.enums.EnvNodeType
import com.tencent.devops.environment.pojo.enums.EnvType
import com.tencent.devops.model.environment.tables.TEnv
import com.tencent.devops.model.environment.tables.TEnvTag
import com.tencent.devops.model.environment.tables.TNodeTagInternalKey
import com.tencent.devops.model.environment.tables.TNodeTagInternalValues
import com.tencent.devops.model.environment.tables.TNodeTagKey
import com.tencent.devops.model.environment.tables.TNodeTagValues
import com.tencent.devops.model.environment.tables.TNodeTags
import org.jooq.DSLContext
import org.springframework.stereotype.Repository

data class DynamicEnvTagRule(
    val envId: Long,
    val envHashId: String,
    val envName: String,
    val tags: Map<Long, Set<Long>>
)

@Repository
class EnvTagDao {
    fun batchStoreEnvTag(
        dslContext: DSLContext,
        tags: List<NodeTagAddOrDeleteTagItem>,
        envId: Long,
        projectId: String
    ) {
        if (tags.isEmpty()) {
            return
        }
        dslContext.batch(
            tags.map {
                with(TEnvTag.T_ENV_TAG) {
                    dslContext.insertInto(
                        this,
                        ENV_ID,
                        TAG_KEY_ID,
                        TAG_VALUE_ID,
                        PROJECT_ID
                    ).values(
                        envId,
                        it.tagKeyId,
                        it.tagValueId,
                        projectId
                    )
                }
            }
        ).execute()
    }

    /**
     * 查询多个 env 各自拥有的标签，按 tagKey 分组
     * @return <envId, <tagKeyId, Set<tagValueId>>>
     */
    fun fetchEnvTagKeyValues(
        dslContext: DSLContext,
        projectId: String,
        envIds: Set<Long>
    ): Map<Long, Map<Long, MutableSet<Long>>> {
        val envTagKeyValues = mutableMapOf<Long, MutableMap<Long, MutableSet<Long>>>()
        if (envIds.isEmpty()) {
            return envTagKeyValues
        }
        with(TEnvTag.T_ENV_TAG) {
            dslContext.select(ENV_ID, TAG_KEY_ID, TAG_VALUE_ID).from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.`in`(envIds))
                .fetch()
                .forEach {
                    envTagKeyValues.getOrPut(it[ENV_ID]) { mutableMapOf() }
                        .getOrPut(it[TAG_KEY_ID]) { mutableSetOf() }
                        .add(it[TAG_VALUE_ID])
                }
        }
        return envTagKeyValues
    }

    /**
     * 查询指定标签值下，每个节点拥有的标签值集合（仅保留这些标签值范围内的）
     * @return <nodeId, Set<tagValueId>>
     */
    fun fetchNodeTagValues(
        dslContext: DSLContext,
        projectId: String,
        tagValueIds: Set<Long>,
        nodeIds: Set<Long>? = null
    ): Map<Long, MutableSet<Long>> {
        val nodeTagValues = mutableMapOf<Long, MutableSet<Long>>()
        if (tagValueIds.isEmpty() || (nodeIds != null && nodeIds.isEmpty())) {
            return nodeTagValues
        }
        with(TNodeTags.T_NODE_TAGS) {
            val query = dslContext.select(NODE_ID, TAG_VALUE_ID).from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(TAG_VALUE_ID.`in`(tagValueIds))
            if (nodeIds != null) {
                query.and(NODE_ID.`in`(nodeIds))
            }
            query.fetch()
                .forEach {
                    nodeTagValues.getOrPut(it[NODE_ID]) { mutableSetOf() }.add(it[TAG_VALUE_ID])
                }
        }
        return nodeTagValues
    }

    /**
     * Reads every tag rule of the project's dynamic environments. Matching must use both key and value IDs;
     * tag value IDs alone are not a valid match boundary.
     */
    fun fetchDynamicEnvTagRules(
        dslContext: DSLContext,
        projectId: String,
        envType: EnvType
    ): List<DynamicEnvTagRule> {
        val env = TEnv.T_ENV
        val envTag = TEnvTag.T_ENV_TAG
        val rows = dslContext.select(
            env.ENV_ID,
            env.ENV_HASH_ID,
            env.ENV_NAME,
            envTag.TAG_KEY_ID,
            envTag.TAG_VALUE_ID
        ).from(envTag)
            .innerJoin(env)
            .on(
                env.ENV_ID.eq(envTag.ENV_ID)
                    .and(env.PROJECT_ID.eq(envTag.PROJECT_ID))
            )
            .where(envTag.PROJECT_ID.eq(projectId))
            .and(env.PROJECT_ID.eq(projectId))
            .and(env.ENV_TYPE.eq(envType.name))
            .and(env.ENV_NODE_TYPE.eq(EnvNodeType.TAG.name))
            .and(env.IS_DELETED.eq(false))
            .fetch()

        return rows.groupBy { it[env.ENV_ID] }.map { (envId, rules) ->
            val first = rules.first()
            DynamicEnvTagRule(
                envId = envId,
                envHashId = first[env.ENV_HASH_ID] ?: HashUtil.encodeLongId(envId),
                envName = first[env.ENV_NAME],
                tags = rules.groupBy(
                    keySelector = { it[envTag.TAG_KEY_ID] },
                    valueTransform = { it[envTag.TAG_VALUE_ID] }
                ).mapValues { (_, values) -> values.toSet() }
            )
        }
    }

    fun deleteByEnvId(dslContext: DSLContext, envId: Long) {
        with(TEnvTag.T_ENV_TAG) {
            dslContext.deleteFrom(this).where(ENV_ID.eq(envId)).execute()
        }
    }

    fun batchAddEnvTags(
        dslContext: DSLContext,
        projectId: String,
        envAndValueAndKeyIds: Map<Long, Map<Long, Long>>
    ) {
        with(TEnvTag.T_ENV_TAG) {
            val records = envAndValueAndKeyIds.map { (envId, valueAndKeyIds) ->
                valueAndKeyIds.map { (valueId, keyId) ->
                    dslContext.newRecord(this).apply {
                        this.projectId = projectId
                        this.envId = envId
                        this.tagValueId = valueId
                        this.tagKeyId = keyId
                    }
                }
            }.flatten()
            dslContext.batchInsert(records).execute()
        }
    }

    /**
     * 查询环境关联的标签，包含用户标签（T_NODE_TAG_KEY/VALUES）和内置标签（T_NODE_TAG_INTERNAL_KEY/VALUES）
     */
    fun fetchEnvTag(dslContext: DSLContext, projectId: String, envId: Long): List<NodeTag> {
        val resM = linkedMapOf<Long, NodeTag>()
        with(TEnvTag.T_ENV_TAG) {
            // 用户标签
            dslContext.select(
                TNodeTagKey.T_NODE_TAG_KEY.ID.`as`("KEY_ID"),
                TNodeTagKey.T_NODE_TAG_KEY.KEY_NAME,
                TNodeTagKey.T_NODE_TAG_KEY.ALLOW_MUL_VALUES,
                TNodeTagValues.T_NODE_TAG_VALUES.ID.`as`("VALUE_ID"),
                TNodeTagValues.T_NODE_TAG_VALUES.VALUE_NAME
            ).from(this)
                .leftJoin(TNodeTagKey.T_NODE_TAG_KEY)
                .on(TAG_KEY_ID.eq(TNodeTagKey.T_NODE_TAG_KEY.ID))
                .leftJoin(TNodeTagValues.T_NODE_TAG_VALUES)
                .on(TAG_VALUE_ID.eq(TNodeTagValues.T_NODE_TAG_VALUES.ID))
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .fetch()
                .forEach { tag ->
                    appendEnvTag(
                        resM = resM,
                        keyId = (tag["KEY_ID"] as Long?) ?: return@forEach,
                        keyName = tag[TNodeTagKey.T_NODE_TAG_KEY.KEY_NAME],
                        allowMulVal = tag[TNodeTagKey.T_NODE_TAG_KEY.ALLOW_MUL_VALUES],
                        valueId = (tag["VALUE_ID"] as Long?) ?: return@forEach,
                        valueName = tag[TNodeTagValues.T_NODE_TAG_VALUES.VALUE_NAME],
                        internal = false
                    )
                }
            // 内置标签
            dslContext.select(
                TNodeTagInternalKey.T_NODE_TAG_INTERNAL_KEY.ID.`as`("KEY_ID"),
                TNodeTagInternalKey.T_NODE_TAG_INTERNAL_KEY.KEY_NAME,
                TNodeTagInternalKey.T_NODE_TAG_INTERNAL_KEY.ALLOW_MUL_VALUES,
                TNodeTagInternalValues.T_NODE_TAG_INTERNAL_VALUES.ID.`as`("VALUE_ID"),
                TNodeTagInternalValues.T_NODE_TAG_INTERNAL_VALUES.VALUE_NAME
            ).from(this)
                .leftJoin(TNodeTagInternalKey.T_NODE_TAG_INTERNAL_KEY)
                .on(TAG_KEY_ID.eq(TNodeTagInternalKey.T_NODE_TAG_INTERNAL_KEY.ID))
                .leftJoin(TNodeTagInternalValues.T_NODE_TAG_INTERNAL_VALUES)
                .on(TAG_VALUE_ID.eq(TNodeTagInternalValues.T_NODE_TAG_INTERNAL_VALUES.ID))
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_ID.eq(envId))
                .fetch()
                .forEach { tag ->
                    appendEnvTag(
                        resM = resM,
                        keyId = (tag["KEY_ID"] as Long?) ?: return@forEach,
                        keyName = tag[TNodeTagInternalKey.T_NODE_TAG_INTERNAL_KEY.KEY_NAME],
                        allowMulVal = tag[TNodeTagInternalKey.T_NODE_TAG_INTERNAL_KEY.ALLOW_MUL_VALUES],
                        valueId = (tag["VALUE_ID"] as Long?) ?: return@forEach,
                        valueName = tag[TNodeTagInternalValues.T_NODE_TAG_INTERNAL_VALUES.VALUE_NAME],
                        internal = true
                    )
                }
        }
        return resM.values.toList()
    }

    private fun appendEnvTag(
        resM: MutableMap<Long, NodeTag>,
        keyId: Long,
        keyName: String,
        allowMulVal: Boolean,
        valueId: Long,
        valueName: String,
        internal: Boolean
    ) {
        val canUpdate = if (internal) NodeTagCanUpdateType.INTERNAL else null
        val tagValue = NodeTagValue(
            tagValueId = valueId,
            tagValueName = valueName,
            nodeCount = null,
            canUpdate = canUpdate
        )
        resM[keyId]?.tagValues?.add(tagValue) ?: run {
            resM[keyId] = NodeTag(
                tagKeyId = keyId,
                tagKeyName = keyName,
                tagAllowMulValue = allowMulVal,
                canUpdate = canUpdate,
                tagValues = mutableListOf(tagValue)
            )
        }
    }

    fun fetchTagEnvByNodeId(dslContext: DSLContext, projectId: String, nodeId: Long): List<Long> {
        val tagValueIds = with(TNodeTags.T_NODE_TAGS) {
            dslContext.select(TAG_VALUE_ID).from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(NODE_ID.eq(nodeId))
                .fetchSet(TAG_VALUE_ID)
        }
        return fetchTagEnvByTagValueIds(dslContext, projectId, tagValueIds.toList())
    }

    fun fetchTagEnvByTagValueIds(dslContext: DSLContext, projectId: String, tagValueIds: List<Long>): List<Long> {
        if (tagValueIds.isEmpty()) {
            return emptyList()
        }
        val nodeTagValues = tagValueIds.toSet()
        val candidateEnvIds = with(TEnvTag.T_ENV_TAG) {
            dslContext.selectDistinct(ENV_ID).from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(TAG_VALUE_ID.`in`(nodeTagValues))
                .fetchSet(ENV_ID)
        }
        if (candidateEnvIds.isEmpty()) {
            return emptyList()
        }
        return fetchEnvTagKeyValues(dslContext, projectId, candidateEnvIds)
            .filterValues { keyValues ->
                keyValues.values.all { valuesOfKey -> valuesOfKey.any { it in nodeTagValues } }
            }
            .keys
            .toList()
    }
}
