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

package com.tencent.devops.project.dao

import com.tencent.devops.project.pojo.orgsync.ProjectOrgPatrolRegistry
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.Record
import org.jooq.Table
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository

@Repository
class ProjectOrgPatrolRegistryDao {

    fun createIfAbsent(
        dslContext: DSLContext,
        projectOrgPatrolRegistry: ProjectOrgPatrolRegistry
    ): Int {
        return dslContext.insertInto(
            TABLE,
            PROJECT_ID,
            BG_NAME,
            BUSINESS_LINE_NAME,
            CENTER_NAME,
            DEPT_NAME,
            SUGGESTED_BG_NAME,
            SUGGESTED_BUSINESS_LINE_NAME,
            SUGGESTED_CENTER_NAME,
            SUGGESTED_DEPT_NAME,
            CREATE_TIME,
            FIRST_NOTIFIED_AT
        ).values(
            projectOrgPatrolRegistry.projectId,
            projectOrgPatrolRegistry.bgName,
            projectOrgPatrolRegistry.businessLineName,
            projectOrgPatrolRegistry.centerName,
            projectOrgPatrolRegistry.deptName,
            projectOrgPatrolRegistry.suggestedBgName,
            projectOrgPatrolRegistry.suggestedBusinessLineName,
            projectOrgPatrolRegistry.suggestedCenterName,
            projectOrgPatrolRegistry.suggestedDeptName,
            projectOrgPatrolRegistry.createTime,
            projectOrgPatrolRegistry.firstNotifiedAt
        ).onDuplicateKeyIgnore().execute()
    }

    fun listAll(dslContext: DSLContext): List<ProjectOrgPatrolRegistry> {
        return dslContext.selectFrom(TABLE)
            .orderBy(ID.asc())
            .fetch()
            .map { it.toRegistry() }
    }

    fun listDue(dslContext: DSLContext, deadline: Long): List<ProjectOrgPatrolRegistry> {
        return dslContext.selectFrom(TABLE)
            .where(FIRST_NOTIFIED_AT.isNotNull)
            .and(FIRST_NOTIFIED_AT.lessOrEqual(deadline))
            .orderBy(ID.asc())
            .fetch()
            .map { it.toRegistry() }
    }

    fun markFirstNotified(dslContext: DSLContext, projectId: String, notifiedAt: Long): Int {
        return dslContext.update(TABLE)
            .set(FIRST_NOTIFIED_AT, notifiedAt)
            .where(PROJECT_ID.eq(projectId))
            .and(FIRST_NOTIFIED_AT.isNull)
            .execute()
    }

    fun deleteByProjectId(dslContext: DSLContext, projectId: String): Int {
        return dslContext.deleteFrom(TABLE)
            .where(PROJECT_ID.eq(projectId))
            .execute()
    }

    private fun Record.toRegistry(): ProjectOrgPatrolRegistry {
        return ProjectOrgPatrolRegistry(
            projectId = get(PROJECT_ID),
            bgName = get(BG_NAME),
            businessLineName = get(BUSINESS_LINE_NAME),
            centerName = get(CENTER_NAME),
            deptName = get(DEPT_NAME),
            suggestedBgName = get(SUGGESTED_BG_NAME),
            suggestedBusinessLineName = get(SUGGESTED_BUSINESS_LINE_NAME),
            suggestedCenterName = get(SUGGESTED_CENTER_NAME),
            suggestedDeptName = get(SUGGESTED_DEPT_NAME),
            createTime = get(CREATE_TIME),
            firstNotifiedAt = get(FIRST_NOTIFIED_AT)
        )
    }

    companion object {
        private val TABLE: Table<Record> = DSL.table("T_PROJECT_ORG_PATROL_REGISTRY")
        private val ID: Field<Long> = DSL.field(DSL.name("ID"), Long::class.java)
        private val PROJECT_ID: Field<String> = DSL.field(DSL.name("PROJECT_ID"), String::class.java)
        private val BG_NAME: Field<String> = DSL.field(DSL.name("BG_NAME"), String::class.java)
        private val BUSINESS_LINE_NAME: Field<String> =
            DSL.field(DSL.name("BUSINESS_LINE_NAME"), String::class.java)
        private val CENTER_NAME: Field<String> = DSL.field(DSL.name("CENTER_NAME"), String::class.java)
        private val DEPT_NAME: Field<String> = DSL.field(DSL.name("DEPT_NAME"), String::class.java)
        private val SUGGESTED_BG_NAME: Field<String> =
            DSL.field(DSL.name("SUGGESTED_BG_NAME"), String::class.java)
        private val SUGGESTED_BUSINESS_LINE_NAME: Field<String> =
            DSL.field(DSL.name("SUGGESTED_BUSINESS_LINE_NAME"), String::class.java)
        private val SUGGESTED_CENTER_NAME: Field<String> =
            DSL.field(DSL.name("SUGGESTED_CENTER_NAME"), String::class.java)
        private val SUGGESTED_DEPT_NAME: Field<String> =
            DSL.field(DSL.name("SUGGESTED_DEPT_NAME"), String::class.java)
        private val CREATE_TIME: Field<Long> = DSL.field(DSL.name("CREATE_TIME"), Long::class.java)
        private val FIRST_NOTIFIED_AT: Field<Long> =
            DSL.field(DSL.name("FIRST_NOTIFIED_AT"), Long::class.java)
    }
}
