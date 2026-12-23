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

package com.tencent.devops.ai.dao

import com.tencent.devops.common.db.utils.skipCheck
import com.tencent.devops.model.ai.tables.TAiProject
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

/** AI 灰度项目 DAO，对应 T_AI_PROJECT 表。 */
@Repository
class AiProjectDao {

    fun listEnabledProjectIds(dslContext: DSLContext): List<String> {
        with(TAiProject.T_AI_PROJECT) {
            return dslContext.select(PROJECT_ID)
                .from(this)
                .where(ENABLED.eq(true))
                .orderBy(ID.asc())
                .skipCheck()
                .fetch(PROJECT_ID)
        }
    }

    fun upsertEnabled(dslContext: DSLContext, projectId: String) {
        val now = LocalDateTime.now()
        with(TAiProject.T_AI_PROJECT) {
            dslContext.insertInto(
                this,
                PROJECT_ID,
                ENABLED,
                CREATED_TIME,
                UPDATED_TIME
            )
                .values(projectId, true, now, now)
                .onDuplicateKeyUpdate()
                .set(ENABLED, true)
                .set(UPDATED_TIME, now)
                .execute()
        }
    }

    fun batchUpsertEnabled(dslContext: DSLContext, projectIds: Collection<String>) {
        if (projectIds.isEmpty()) {
            return
        }
        projectIds.forEach { projectId ->
            upsertEnabled(dslContext, projectId)
        }
    }

    fun disable(dslContext: DSLContext, projectId: String): Int {
        with(TAiProject.T_AI_PROJECT) {
            return dslContext.update(this)
                .set(ENABLED, false)
                .set(UPDATED_TIME, LocalDateTime.now())
                .where(PROJECT_ID.eq(projectId))
                .and(ENABLED.eq(true))
                .execute()
        }
    }

    fun disableNotIn(dslContext: DSLContext, keepProjectIds: Collection<String>): Int {
        with(TAiProject.T_AI_PROJECT) {
            val base = dslContext.update(this)
                .set(ENABLED, false)
                .set(UPDATED_TIME, LocalDateTime.now())
                .where(ENABLED.eq(true))
            val query = if (keepProjectIds.isEmpty()) {
                base
            } else {
                base.and(PROJECT_ID.notIn(keepProjectIds))
            }
            return query.execute()
        }
    }

    fun touchLastActiveTime(
        dslContext: DSLContext,
        projectId: String,
        activeTime: LocalDateTime,
        minUpdateBefore: LocalDateTime
    ): Int {
        with(TAiProject.T_AI_PROJECT) {
            return dslContext.update(this)
                .set(LAST_ACTIVE_TIME, activeTime)
                .set(UPDATED_TIME, activeTime)
                .where(PROJECT_ID.eq(projectId))
                .and(
                    LAST_ACTIVE_TIME.isNull
                        .or(LAST_ACTIVE_TIME.lt(minUpdateBefore))
                )
                .execute()
        }
    }

    fun isEnabled(dslContext: DSLContext, projectId: String): Boolean {
        with(TAiProject.T_AI_PROJECT) {
            return dslContext.fetchExists(
                dslContext.selectOne()
                    .from(this)
                    .where(PROJECT_ID.eq(projectId))
                    .and(ENABLED.eq(true))
            )
        }
    }

    fun getLastActiveTime(dslContext: DSLContext, projectId: String): LocalDateTime? {
        with(TAiProject.T_AI_PROJECT) {
            return dslContext.select(LAST_ACTIVE_TIME)
                .from(this)
                .where(PROJECT_ID.eq(projectId))
                .fetchOne(LAST_ACTIVE_TIME)
        }
    }

    fun mapLastActiveTime(
        dslContext: DSLContext,
        projectIds: Collection<String>
    ): Map<String, LocalDateTime?> {
        if (projectIds.isEmpty()) {
            return emptyMap()
        }
        with(TAiProject.T_AI_PROJECT) {
            return dslContext.select(PROJECT_ID, LAST_ACTIVE_TIME)
                .from(this)
                .where(PROJECT_ID.`in`(projectIds))
                .fetch()
                .associate { record -> record[PROJECT_ID] to record[LAST_ACTIVE_TIME] }
        }
    }

    fun deleteByProjectId(dslContext: DSLContext, projectId: String): Int {
        with(TAiProject.T_AI_PROJECT) {
            return dslContext.deleteFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .execute()
        }
    }
}
