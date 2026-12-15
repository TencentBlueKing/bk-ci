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

package com.tencent.devops.process.engine.dao

import com.tencent.devops.common.pipeline.container.AgentReuseMutex
import com.tencent.devops.common.pipeline.enums.BuildFormPropertyType
import com.tencent.devops.common.pipeline.pojo.BuildParameters
import com.tencent.devops.model.process.Tables.T_PIPELINE_BUILD_HISTORY
import com.tencent.devops.model.process.Tables.T_PIPELINE_BUILD_HISTORY_DEBUG
import com.tencent.devops.model.process.Tables.T_PIPELINE_BUILD_VAR
import org.jooq.DSLContext
import org.jooq.util.mysql.MySQLDSL
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Repository

@Suppress("ALL")
@Repository
class PipelineBuildVarDao @Autowired constructor() {

    fun save(
        dslContext: DSLContext,
        projectId: String,
        pipelineId: String,
        buildId: String,
        name: String,
        value: Any,
        readOnly: Boolean?
    ) {

        with(T_PIPELINE_BUILD_VAR) {
            dslContext.insertInto(
                this,
                PROJECT_ID,
                PIPELINE_ID,
                BUILD_ID,
                KEY,
                VALUE,
                READ_ONLY
            )
                .values(projectId, pipelineId, buildId, name, value.toString(), readOnly)
                .onDuplicateKeyUpdate()
                .set(PIPELINE_ID, pipelineId)
                .set(VALUE, value.toString())
                .execute()
        }
    }

    // 由调用方提供事务。内网变量表主键还包含 CREATE_TIME，重试不能依赖重复键更新。
    fun saveAgentReuseContext(
        dslContext: DSLContext,
        projectId: String,
        pipelineId: String,
        buildId: String,
        jobId: String,
        agentId: String,
        envId: Long
    ) {
        // 首次写入时两个变量都不存在，锁住同一构建的历史记录来串行化并发发布。
        val build = with(T_PIPELINE_BUILD_HISTORY) {
            dslContext.select(BUILD_ID).from(this)
                .where(BUILD_ID.eq(buildId)).and(PROJECT_ID.eq(projectId))
                .forUpdate().fetchOne()
        } ?: with(T_PIPELINE_BUILD_HISTORY_DEBUG) {
            dslContext.select(BUILD_ID).from(this)
                .where(BUILD_ID.eq(buildId)).and(PROJECT_ID.eq(projectId))
                .forUpdate().fetchOne()
        }
        checkNotNull(build) { "Build $buildId not found in project $projectId" }

        val agentKey = AgentReuseMutex.genAgentContextKey(jobId)
        val envKey = AgentReuseMutex.genEnvContextKey(jobId)
        with(T_PIPELINE_BUILD_VAR) {
            dslContext.deleteFrom(this)
                .where(BUILD_ID.eq(buildId)).and(PROJECT_ID.eq(projectId))
                .and(KEY.`in`(agentKey, envKey))
                .execute()
            dslContext.insertInto(this, PROJECT_ID, PIPELINE_ID, BUILD_ID, KEY, VALUE, READ_ONLY)
                .values(projectId, pipelineId, buildId, agentKey, agentId, true)
                .values(projectId, pipelineId, buildId, envKey, envId.toString(), true)
                .execute()
        }
    }

    fun update(
        dslContext: DSLContext,
        projectId: String,
        buildId: String,
        name: String,
        value: Any,
        valueType: String? = null,
        rewriteReadOnly: Boolean? = null
    ): Int {
        with(T_PIPELINE_BUILD_VAR) {
            val baseStep = dslContext.update(this)
            if (valueType != null) {
                baseStep.set(VAR_TYPE, valueType)
            }
            val whereStep = baseStep.set(VALUE, value.toString())
                .where(BUILD_ID.eq(buildId).and(KEY.eq(name)))
            if (rewriteReadOnly != true) {
                whereStep.and(READ_ONLY.isNull.or(READ_ONLY.eq(false)))
            }
            whereStep.and(PROJECT_ID.eq(projectId))
            return whereStep.execute()
        }
    }

    /**
     * 取这次构建里值为大变量引用串的变量，最多 [limit] 条。
     *
     * 只按主键前缀 BUILD_ID 定位本次构建的行，再在这些行上筛前缀，不会扫到别的构建。
     * 引用串不含下划线通配歧义的问题由 jOOQ 的 startsWith 转义处理。
     */
    fun getOverflowVars(
        dslContext: DSLContext,
        projectId: String,
        buildId: String,
        referencePrefix: String,
        limit: Int
    ): Map<String, String> {
        with(T_PIPELINE_BUILD_VAR) {
            return dslContext.select(KEY, VALUE)
                .from(this)
                .where(
                    BUILD_ID.eq(buildId)
                        .and(PROJECT_ID.eq(projectId))
                        .and(VALUE.startsWith(referencePrefix))
                        .and(SENSITIVE.isNull.or(SENSITIVE.eq(false)))
                )
                .orderBy(KEY)
                .limit(limit)
                .fetch()
                .associate { it[KEY] to it[VALUE] }
        }
    }

    fun getVars(
        dslContext: DSLContext,
        projectId: String,
        buildId: String,
        keys: Set<String>? = null
    ): MutableMap<String, String> {

        with(T_PIPELINE_BUILD_VAR) {
            val where = dslContext.selectFrom(this)
                .where(BUILD_ID.eq(buildId).and(PROJECT_ID.eq(projectId)))
            if (!keys.isNullOrEmpty()) {
                where.and(KEY.`in`(keys))
            }
            val result = where.fetch()
            val map = mutableMapOf<String, String>()
            result.forEach {
                map[it[KEY]] = it[VALUE]
            }
            return map
        }
    }

    fun getVarsWithType(
        dslContext: DSLContext,
        projectId: String,
        buildId: String,
        key: String? = null
    ): List<BuildParameters> {

        with(T_PIPELINE_BUILD_VAR) {
            val where = dslContext.selectFrom(this)
                .where(BUILD_ID.eq(buildId))
                .and(PROJECT_ID.eq(projectId))
            if (key != null) {
                where.and(KEY.eq(key))
            }
            val result = where.fetch()
            val list = mutableListOf<BuildParameters>()
            result.forEach {
                if (it.varType != null) {
                    list.add(
                        BuildParameters(
                            key = it.key,
                            value = it.value,
                            valueType = BuildFormPropertyType.valueOf(it.varType),
                            readOnly = it.readOnly,
                            sensitive = it.sensitive
                        )
                    )
                } else {
                    list.add(
                        BuildParameters(
                            key = it.key,
                            value = it.value,
                            readOnly = it.readOnly,
                            sensitive = it.sensitive
                        )
                    )
                }
            }
            return list
        }
    }

    fun deleteBuildVar(
        dslContext: DSLContext,
        projectId: String,
        buildId: String,
        varName: String? = null,
        readOnly: Boolean? = null
    ): Int {
        return with(T_PIPELINE_BUILD_VAR) {
            val delete = dslContext.delete(this).where(BUILD_ID.eq(buildId).and(PROJECT_ID.eq(projectId)))
            if (!varName.isNullOrBlank()) {
                delete.and(KEY.eq(varName))
            }
            if (readOnly != null) {
                delete.and(READ_ONLY.eq(readOnly))
            }
            delete.execute()
        }
    }

    fun batchSave(
        dslContext: DSLContext,
        projectId: String,
        pipelineId: String,
        buildId: String,
        variables: List<BuildParameters>
    ) {
        with(T_PIPELINE_BUILD_VAR) {
            val maxLength = VALUE.dataType.length()
            dslContext.insertInto(
                this,
                BUILD_ID,
                KEY,
                VALUE,
                PROJECT_ID,
                PIPELINE_ID,
                VAR_TYPE,
                READ_ONLY,
                SENSITIVE
            ).also {
                variables.forEach { v ->
                    val valueString = v.value.toString()
                    if (valueString.length > maxLength) {
                        LOG.warn("$buildId|ABANDON_DATA|len[${v.key}]=${valueString.length}(max=$maxLength)")
                        return@forEach
                    }
                    it.values(
                        buildId,
                        v.key,
                        valueString,
                        projectId,
                        pipelineId,
                        v.valueType?.name ?: "STRING",
                        v.readOnly,
                        v.sensitive
                    )
                }
            }.onDuplicateKeyUpdate()
                .set(VALUE, MySQLDSL.values(VALUE))
                .set(VAR_TYPE, MySQLDSL.values(VAR_TYPE))
                .set(SENSITIVE, MySQLDSL.values(SENSITIVE))
                .execute()
        }
    }

    fun batchUpdate(
        dslContext: DSLContext,
        projectId: String,
        buildId: String,
        variables: List<BuildParameters>
    ) {
        with(T_PIPELINE_BUILD_VAR) {
            variables.forEach { v ->
                val baseStep = dslContext.update(this)
                val valueType = v.valueType
                if (valueType != null) {
                    baseStep.set(VAR_TYPE, valueType.name)
                }
                // 仅当 sensitive 不为 null 时更新
                if (v.sensitive != null) {
                    baseStep.set(SENSITIVE, v.sensitive)
                }
                baseStep.set(VALUE, v.value.toString()).where(
                    BUILD_ID.eq(buildId).and(KEY.eq(v.key)).and(
                        READ_ONLY.notEqual(true).and(PROJECT_ID.eq(projectId))
                    )
                ).execute()
            }
        }
    }

    fun deleteBuildVars(dslContext: DSLContext, projectId: String, pipelineId: String, buildId: String) {
        return with(T_PIPELINE_BUILD_VAR) {
            dslContext.delete(this).where(PROJECT_ID.eq(projectId)).and(BUILD_ID.eq(buildId))
                .and(PIPELINE_ID.eq(pipelineId)).execute()
        }
    }

    fun deletePipelineBuildVar(dslContext: DSLContext, projectId: String, pipelineId: String) {
        return with(T_PIPELINE_BUILD_VAR) {
            dslContext.delete(this).where(PROJECT_ID.eq(projectId))
                .and(PIPELINE_ID.eq(pipelineId)).execute()
        }
    }

    fun fetchVarByLikeKey(
        dslContext: DSLContext,
        projectId: String,
        buildId: String,
        readOnly: Boolean?,
        likeStr: String
    ): Set<String> {
        with(T_PIPELINE_BUILD_VAR) {
            val dsl = dslContext.selectFrom(this).where(BUILD_ID.eq(buildId)).and(PROJECT_ID.eq(projectId))
                .and(KEY.like(likeStr))
            if (readOnly != null) {
                dsl.and(READ_ONLY.eq(readOnly))
            }
            return dsl.fetch().map { it.value }.toSet()
        }
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(PipelineBuildVarDao::class.java)
    }
}
