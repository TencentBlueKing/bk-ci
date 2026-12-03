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
import com.tencent.devops.common.api.pojo.OS
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.environment.constant.EnvironmentMessageCode
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.environment.pojo.enums.EnvNodeType
import com.tencent.devops.environment.pojo.enums.EnvType
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import com.tencent.devops.model.environment.tables.TEnv
import com.tencent.devops.model.environment.tables.TEnvNode
import com.tencent.devops.model.environment.tables.TEnvTag
import com.tencent.devops.model.environment.tables.TNodeTags
import com.tencent.devops.model.environment.tables.records.TEnvRecord
import java.time.LocalDateTime
import org.jooq.DSLContext
import org.jooq.Record1
import org.jooq.Result
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository

@Repository
@Suppress("ALL")
class EnvDao {
    fun get(dslContext: DSLContext, projectId: String, envId: Long): TEnvRecord {
        return getOrNull(dslContext, projectId, envId)
            ?: throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_NOT_EXISTS)
    }

    fun getByEnvName(dslContext: DSLContext, projectId: String, envName: String): TEnvRecord? {
        with(TEnv.T_ENV) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_NAME.eq(envName))
                .and(IS_DELETED.eq(false))
                .fetchOne()
        }
    }

    fun getOrNull(dslContext: DSLContext, projectId: String, envId: Long): TEnvRecord? {
        with(TEnv.T_ENV) {
            return dslContext.selectFrom(this)
                .where(ENV_ID.eq(envId))
                .and(PROJECT_ID.eq(projectId))
                .and(IS_DELETED.eq(false))
                .fetchOne()
        }
    }

    /**
     * 查询节点所属的真实环境，仅返回当前项目中未删除且节点类型匹配的环境。
     * 以项目环境为入口，静态关联按 (ENV_ID, NODE_ID) 主键点查，动态规则按 (PROJECT_ID, ENV_ID) 读取。
     * 动态环境同键多值为 OR、不同键为 AND；节点标签按主键匹配，空规则不命中，禁用不解除归属。
     * 创作流沿用环境成员查询的 OS 和来源归类限制（未设置 OS 的环境不命中），不扫描其他节点、不引入缓存或额外索引。
     * @return 按 ENV_ID 升序的环境 ID
     */
    fun fetchEnvMembershipsByNode(
        dslContext: DSLContext,
        projectId: String,
        nodeId: Long,
        nodeType: NodeType,
        os: String?,
        nodeSource: AgentPropsSource
    ): List<Long> {
        val envTypes = EnvType.values().filter { EnvType.toNodeType(it.name) == nodeType }.map { it.name }
        if (envTypes.isEmpty()) return emptyList()
        val env = TEnv.T_ENV
        val envNode = TEnvNode.T_ENV_NODE
        val envTag = TEnvTag.T_ENV_TAG
        val nodeTag = TNodeTags.T_NODE_TAGS
        val staticMembership = DSL.exists(
            dslContext.selectOne().from(envNode)
                .where(envNode.ENV_ID.eq(env.ENV_ID))
                .and(envNode.NODE_ID.eq(nodeId))
                .and(envNode.PROJECT_ID.eq(projectId))
        )
        val dynamicMembership = DSL.exists(
            dslContext.select(envTag.ENV_ID).from(envTag)
                .leftJoin(nodeTag).on(
                    nodeTag.PROJECT_ID.eq(envTag.PROJECT_ID)
                        .and(nodeTag.NODE_ID.eq(nodeId))
                        .and(nodeTag.TAG_VALUE_ID.eq(envTag.TAG_VALUE_ID))
                        .and(nodeTag.TAG_KEY_ID.eq(envTag.TAG_KEY_ID))
                )
                .where(envTag.PROJECT_ID.eq(projectId))
                .and(envTag.ENV_ID.eq(env.ENV_ID))
                .groupBy(envTag.ENV_ID)
                .having(DSL.countDistinct(envTag.TAG_KEY_ID).eq(DSL.countDistinct(nodeTag.TAG_KEY_ID)))
        )
        val query = dslContext.select(env.ENV_ID).from(env)
            .where(env.PROJECT_ID.eq(projectId))
            .and(env.ENV_TYPE.`in`(envTypes))
            .and(env.IS_DELETED.eq(false))
            .and(
                env.ENV_NODE_TYPE.eq(EnvNodeType.NODE.name).and(staticMembership)
                    .or(env.ENV_NODE_TYPE.eq(EnvNodeType.TAG.name).and(dynamicMembership))
            )
        if (nodeType == NodeType.CREATE) {
            val envType = nodeSource.toEnvType()
            query.and(env.OS.eq(os))
                .and(
                    env.NODE_SOURCE.isNull.or(
                        envType?.let { env.NODE_SOURCE.eq(it.name) } ?: DSL.falseCondition()
                    )
                )
        }
        return query.orderBy(env.ENV_ID).fetch(env.ENV_ID)
    }

    fun create(
        dslContext: DSLContext,
        userId: String,
        projectId: String,
        envName: String,
        envDesc: String,
        envType: String,
        envNodeType: EnvNodeType,
        envVars: String,
        os: OS?,
        nodeSource: CreateEnvType? = null
    ): Long {
        // 创作环境按系统匹配节点，未设置系统的环境无法匹配任何节点，所有创建入口在此统一拦截
        if (envType == EnvType.CREATE.name && os == null) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_CREATE_ENV_OS_REQUIRED)
        }
        val now = LocalDateTime.now()
        var envId = 0L
        with(TEnv.T_ENV) {
            dslContext.transaction { configuration ->
                val transactionContext = DSL.using(configuration)
                envId = transactionContext.insertInto(
                    this,
                    PROJECT_ID,
                    ENV_NAME,
                    ENV_DESC,
                    ENV_TYPE,
                    ENV_VARS,
                    CREATED_USER,
                    UPDATED_USER,
                    CREATED_TIME,
                    UPDATED_TIME,
                    IS_DELETED,
                    ENV_NODE_TYPE,
                    OS,
                    NODE_SOURCE
                ).values(
                    projectId,
                    envName,
                    envDesc,
                    envType,
                    envVars,
                    userId,
                    userId,
                    now,
                    now,
                    false,
                    envNodeType.name,
                    os?.name,
                    nodeSource?.name
                ).returning(ENV_ID).fetchOne()!!.envId
                val hashId = HashUtil.encodeLongId(envId)
                transactionContext.update(this)
                    .set(ENV_HASH_ID, hashId)
                    .where(ENV_ID.eq(envId))
                    .execute()
            }
        }
        return envId
    }

    fun update(
        dslContext: DSLContext,
        envId: Long,
        name: String,
        desc: String,
        envType: String,
        envVars: String
    ) {
        val now = LocalDateTime.now()
        with(TEnv.T_ENV) {
            dslContext.update(this)
                .set(ENV_NAME, name)
                .set(ENV_DESC, desc)
                .set(ENV_TYPE, envType)
                .set(ENV_VARS, envVars)
                .set(UPDATED_TIME, now)
                .where(ENV_ID.eq(envId))
                .execute()
        }
    }

    fun list(
        dslContext: DSLContext,
        projectId: String,
        envName: String? = null,
        envTypeList: List<String>? = null,
        noEnvTypeList: List<String>? = null,
        envIds: Collection<Long>? = null,
        nodeSource: CreateEnvType? = null
    ): List<TEnvRecord> {
        with(TEnv.T_ENV) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(IS_DELETED.eq(false))
                // 按创作流环境节点类型过滤，存量环境（NODE_SOURCE 为空）不会被命中
                .let {
                    if (nodeSource != null) {
                        it.and(ENV_TYPE.eq(EnvType.CREATE.name)).and(NODE_SOURCE.eq(nodeSource.name))
                    } else it
                }
                .let { if (envName != null) it.and(ENV_NAME.like("%$envName%")) else it }
                .let { if (!envTypeList.isNullOrEmpty()) it.and(ENV_TYPE.`in`(envTypeList)) else it }
                .let { if (!noEnvTypeList.isNullOrEmpty()) it.and(ENV_TYPE.notIn(noEnvTypeList)) else it }
                .let { if (envIds != null) it.and(ENV_ID.`in`(envIds)) else it }
                .orderBy(ENV_ID.desc())
                .fetch()
        }
    }

    fun listEnvByProject(dslContext: DSLContext, projectId: String, limit: Int, offset: Int): List<TEnvRecord>? {
        return with(TEnv.T_ENV) {
            dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(IS_DELETED.eq(false)).limit(limit!!).offset(offset!!)
                .fetch()
        }
    }

    fun listServerEnv(dslContext: DSLContext, projectId: String): List<TEnvRecord> {
        with(TEnv.T_ENV) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(IS_DELETED.eq(false))
                .and(ENV_TYPE.`in`(EnvType.DEV.name, EnvType.TEST.name, EnvType.PROD.name))
                .orderBy(ENV_ID.desc())
                .fetch()
        }
    }

    fun listServerEnvByIds(dslContext: DSLContext, projectId: String, envIds: Collection<Long>): List<TEnvRecord> {
        with(TEnv.T_ENV) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(IS_DELETED.eq(false))
                .and(ENV_ID.`in`(envIds))
                .and(ENV_TYPE.`in`(EnvType.DEV.name, EnvType.TEST.name, EnvType.PROD.name))
                .orderBy(ENV_ID.desc())
                .fetch()
        }
    }

    fun listServerEnvByIdsAllType(dslContext: DSLContext, envIds: Collection<Long>): List<TEnvRecord> {
        with(TEnv.T_ENV) {
            return dslContext.selectFrom(this)
                .where(IS_DELETED.eq(false))
                .and(ENV_ID.`in`(envIds))
                .orderBy(ENV_ID.desc())
                .fetch()
        }
    }

    fun listServerEnvByEnvNames(dslContext: DSLContext, projectId: String, envNames: List<String>): List<TEnvRecord> {
        with(TEnv.T_ENV) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(IS_DELETED.eq(false))
                .and(ENV_NAME.`in`(envNames))
                .and(ENV_TYPE.`in`(EnvType.DEV.name, EnvType.TEST.name, EnvType.PROD.name))
                .orderBy(ENV_ID.desc())
                .fetch()
        }
    }

    fun listByType(dslContext: DSLContext, projectId: String, envType: EnvType): List<TEnvRecord> {
        with(TEnv.T_ENV) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(IS_DELETED.eq(false))
                .and(ENV_TYPE.eq(envType.name))
                .orderBy(ENV_ID.desc())
                .fetch()
        }
    }

    fun deleteEnv(dslContext: DSLContext, envId: Long) {
        with(TEnv.T_ENV) {
            dslContext.deleteFrom(this)
                .where(ENV_ID.eq(envId))
                .execute()
        }
    }

    fun isNameExist(dslContext: DSLContext, projectId: String, envId: Long?, envName: String): Boolean {
        with(TEnv.T_ENV) {
            return if (envId != null) {
                dslContext.selectCount()
                    .from(this)
                    .where(PROJECT_ID.eq(projectId))
                    .and(IS_DELETED.eq(false))
                    .and(ENV_ID.ne(envId))
                    .and(ENV_NAME.eq(envName))
                    .fetchOne(0, Long::class.java)!! > 0
            } else {
                dslContext.selectCount()
                    .from(this)
                    .where(PROJECT_ID.eq(projectId))
                    .and(IS_DELETED.eq(false))
                    .and(ENV_NAME.eq(envName))
                    .fetchOne(0, Long::class.java)!! > 0
            }
        }
    }

    fun listAllProjectId(dslContext: DSLContext): List<String> {
        with(TEnv.T_ENV) {
            return dslContext.selectDistinct(PROJECT_ID)
                .from(this)
                .fetch()
                .map { it.value1() }
        }
    }

    fun listPage(dslContext: DSLContext, offset: Int, limit: Int, projectId: String?): List<TEnvRecord> {
        with(TEnv.T_ENV) {
            return dslContext.selectFrom(this).where(PROJECT_ID.eq(projectId))
                .limit(limit).offset(offset)
                .fetch()
        }
    }

    fun countByProject(dslContext: DSLContext, projectId: String?): Int {
        with(TEnv.T_ENV) {
            return dslContext.selectCount().from(this).where(PROJECT_ID.eq(projectId))
                .fetchOne(0, Int::class.java)!!
        }
    }

    fun searchByName(
        dslContext: DSLContext,
        offset: Int,
        limit: Int,
        projectId: String?,
        envName: String
    ): List<TEnvRecord> {
        with(TEnv.T_ENV) {
            return dslContext.selectFrom(this).where(PROJECT_ID.eq(projectId).and(ENV_NAME.like("%$envName%")))
                .orderBy(CREATED_TIME.desc())
                .limit(limit).offset(offset)
                .fetch()
        }
    }

    fun countByName(dslContext: DSLContext, projectId: String?, envName: String): Int {
        with(TEnv.T_ENV) {
            return dslContext.selectCount().from(this).where(PROJECT_ID.eq(projectId).and(ENV_NAME.like("%$envName%")))
                .fetchOne(0, Int::class.java)!!
        }
    }

    fun getAllEnv(
        dslContext: DSLContext,
        limit: Int,
        offset: Int
    ): Result<Record1<Long>>? {
        with(TEnv.T_ENV) {
            return dslContext.select(ENV_ID).from(this)
                .orderBy(CREATED_TIME.desc())
                .limit(limit).offset(offset)
                .fetch()
        }
    }

    fun updateHashId(
        dslContext: DSLContext,
        id: Long,
        hashId: String
    ) {
        with(TEnv.T_ENV) {
            dslContext.update(this)
                .set(ENV_HASH_ID, hashId)
                .where(ENV_ID.eq(id))
                .and(ENV_HASH_ID.isNull)
                .execute()
        }
    }

    fun updateEnvNodeType(
        dslContext: DSLContext,
        envId: Long,
        envNodeType: EnvNodeType
    ) {
        with(TEnv.T_ENV) {
            dslContext.update(this)
                .set(ENV_NODE_TYPE, envNodeType.name)
                .where(ENV_ID.eq(envId))
                .execute()
        }
    }

    fun fetchEnvTypeCount(
        dslContext: DSLContext,
        projectId: String,
        createEnv: Boolean
    ): Map<String, Int> {
        with(TEnv.T_ENV) {
            val dsl = dslContext.select(ENV_TYPE, DSL.count(ENV_ID)).from(this).where(PROJECT_ID.eq(projectId))
            if (createEnv) {
                dsl.and(ENV_TYPE.eq(EnvType.CREATE.name))
            } else {
                dsl.and(ENV_TYPE.ne(EnvType.CREATE.name))
            }
            return dsl.groupBy(ENV_TYPE).fetch().associate {
                it.value1() to it.value2()
            }
        }
    }

    /** 按 NODE_SOURCE 分组统计创作环境数量，存量环境的 NODE_SOURCE 为空时以 null 为键返回。 */
    fun fetchCreateEnvSourceCount(dslContext: DSLContext, projectId: String): Map<String?, Int> {
        with(TEnv.T_ENV) {
            return dslContext.select(NODE_SOURCE, DSL.count(ENV_ID)).from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(ENV_TYPE.eq(EnvType.CREATE.name))
                .groupBy(NODE_SOURCE)
                .fetch()
                .associate { it.value1() to it.value2() }
        }
    }

}
