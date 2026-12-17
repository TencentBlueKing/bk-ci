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

import com.tencent.devops.common.api.util.toLocalDateTimeOrDefault
import com.tencent.devops.model.project.tables.TProjectOrgPatrolRegistry
import com.tencent.devops.model.project.tables.records.TProjectOrgPatrolRegistryRecord
import com.tencent.devops.project.pojo.orgsync.ProjectOrgPatrolRegistry
import org.jooq.DSLContext
import org.springframework.stereotype.Repository

/**
 * 项目组织失效巡检登记表（T_PROJECT_ORG_PATROL_REGISTRY）访问。
 *
 * PROJECT_ID 列存的是项目英文名（englishName）。
 */
@Repository
class ProjectOrgPatrolRegistryDao {

    /**
     * 插入一条登记，项目已存在时忽略。
     *
     * @return 1 表示新建成功，0 表示该项目已有登记
     */
    fun createIfAbsent(
        dslContext: DSLContext,
        projectOrgPatrolRegistry: ProjectOrgPatrolRegistry
    ): Int {
        with(TProjectOrgPatrolRegistry.T_PROJECT_ORG_PATROL_REGISTRY) {
            return dslContext.insertInto(
                this,
                PROJECT_ID,
                BG_NAME,
                BUSINESS_LINE_NAME,
                CENTER_NAME,
                DEPT_NAME,
                CREATE_TIME,
                FIRST_NOTIFIED_AT
            ).values(
                projectOrgPatrolRegistry.projectId,
                projectOrgPatrolRegistry.bgName,
                projectOrgPatrolRegistry.businessLineName,
                projectOrgPatrolRegistry.centerName,
                projectOrgPatrolRegistry.deptName,
                projectOrgPatrolRegistry.createTime,
                projectOrgPatrolRegistry.firstNotifiedAt
            ).onDuplicateKeyIgnore().execute()
        }
    }

    /**
     * 查询全部登记记录。
     */
    fun listAll(dslContext: DSLContext): List<ProjectOrgPatrolRegistry> {
        with(TProjectOrgPatrolRegistry.T_PROJECT_ORG_PATROL_REGISTRY) {
            return dslContext.selectFrom(this)
                .orderBy(PROJECT_ID.asc())
                .fetch()
                .map { it.toRegistry() }
        }
    }

    /**
     * 查询已投放首次提醒、且到期时间不晚于 [deadline] 的登记记录。
     *
     * @param deadline 到期判定上界，毫秒时间戳
     */
    fun listDue(dslContext: DSLContext, deadline: Long): List<ProjectOrgPatrolRegistry> {
        with(TProjectOrgPatrolRegistry.T_PROJECT_ORG_PATROL_REGISTRY) {
            return dslContext.selectFrom(this)
                .where(FIRST_NOTIFIED_AT.isNotNull)
                .and(FIRST_NOTIFIED_AT.lessOrEqual(deadline.toLocalDateTimeOrDefault()))
                .orderBy(PROJECT_ID.asc())
                .fetch()
                .map { it.toRegistry() }
        }
    }

    /**
     * 查询尚未投放首次提醒、且登记时间不早于 [createdAfter] 的登记记录。
     *
     * 时间下界用于收敛待提醒队列：长期查不到有效管理员的登记不再每轮重查。
     *
     * @param createdAfter 登记时间下界，毫秒时间戳
     */
    fun listPendingNotify(dslContext: DSLContext, createdAfter: Long): List<ProjectOrgPatrolRegistry> {
        with(TProjectOrgPatrolRegistry.T_PROJECT_ORG_PATROL_REGISTRY) {
            return dslContext.selectFrom(this)
                .where(FIRST_NOTIFIED_AT.isNull)
                .and(CREATE_TIME.greaterOrEqual(createdAfter.toLocalDateTimeOrDefault()))
                .orderBy(PROJECT_ID.asc())
                .fetch()
                .map { it.toRegistry() }
        }
    }

    /**
     * 写入首次提醒投放时间，仅当该字段仍为空时生效。
     *
     * @param notifiedAt 投放时间，毫秒时间戳
     * @return 1 表示写入成功，0 表示字段已有值或项目不存在
     */
    fun markFirstNotified(dslContext: DSLContext, projectId: String, notifiedAt: Long): Int {
        with(TProjectOrgPatrolRegistry.T_PROJECT_ORG_PATROL_REGISTRY) {
            return dslContext.update(this)
                .set(FIRST_NOTIFIED_AT, notifiedAt.toLocalDateTimeOrDefault())
                .where(PROJECT_ID.eq(projectId))
                .and(FIRST_NOTIFIED_AT.isNull)
                .execute()
        }
    }

    /**
     * 按项目英文名删除登记。
     *
     * @return 删除行数
     */
    fun deleteByProjectId(dslContext: DSLContext, projectId: String): Int {
        with(TProjectOrgPatrolRegistry.T_PROJECT_ORG_PATROL_REGISTRY) {
            return dslContext.deleteFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .execute()
        }
    }

    private fun TProjectOrgPatrolRegistryRecord.toRegistry(): ProjectOrgPatrolRegistry {
        return ProjectOrgPatrolRegistry(
            projectId = projectId,
            bgName = bgName,
            businessLineName = businessLineName,
            centerName = centerName,
            deptName = deptName,
            createTime = createTime,
            firstNotifiedAt = firstNotifiedAt
        )
    }
}
