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

package com.tencent.devops.ai.service

import com.tencent.devops.ai.dao.AiProjectDao
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.time.LocalDateTime

/**
 * AI 项目服务。
 *
 * 管理 AI 服务支持的项目列表及项目最后活跃时间，持久化存储在 T_AI_PROJECT 表中。
 */
@Service
class AiProjectService @Autowired constructor(
    private val dslContext: DSLContext,
    private val aiProjectDao: AiProjectDao
) {

    fun getProjectList(userId: String): List<String> {
        logger.info("[AiProject] Getting project list for user: {}", userId)

        val projectIds = aiProjectDao.listEnabledProjectIds(dslContext)

        logger.info(
            "[AiProject] Retrieved project list for user {}: total={}",
            userId, projectIds.size
        )

        return projectIds
    }

    fun getProjectListForOp(): List<String> {
        logger.info("[AiProject] Getting project list for op management")

        val projectIds = aiProjectDao.listEnabledProjectIds(dslContext)

        logger.info("[AiProject] Retrieved project list for op: total={}", projectIds.size)

        return projectIds
    }

    fun updateProjectList(projectIds: List<String>) {
        val normalized = normalizeProjectIds(projectIds)
        logger.info("[AiProject] Updating project list: {}", normalized)

        dslContext.transaction { configuration ->
            val ctx = DSL.using(configuration)
            aiProjectDao.disableNotIn(ctx, normalized)
            aiProjectDao.batchUpsertEnabled(ctx, normalized)
        }

        logger.info("[AiProject] Project list updated: total={}", normalized.size)
    }

    fun batchAddProjects(projectIds: List<String>) {
        val normalized = normalizeProjectIds(projectIds)
        logger.info("[AiProject] batch add project: {}", normalized)
        if (normalized.isEmpty()) {
            return
        }
        dslContext.transaction { configuration ->
            val ctx = DSL.using(configuration)
            aiProjectDao.batchUpsertEnabled(ctx, normalized)
        }
    }

    fun addProject(projectId: String) {
        val normalized = projectId.trim()
        if (normalized.isEmpty()) {
            return
        }
        logger.info("[AiProject] Adding project: {}", normalized)
        aiProjectDao.upsertEnabled(dslContext, normalized)
    }

    fun removeProject(projectId: String) {
        val normalized = projectId.trim()
        if (normalized.isEmpty()) {
            return
        }
        logger.info("[AiProject] Removing project: {}", normalized)
        aiProjectDao.disable(dslContext, normalized)
    }

    fun deleteProject(projectId: String) {
        val normalized = projectId.trim()
        if (normalized.isEmpty()) {
            return
        }
        logger.info("[AiProject] Deleting project: {}", normalized)
        aiProjectDao.deleteByProjectId(dslContext, normalized)
    }

    fun isEnabled(projectId: String): Boolean {
        val normalized = projectId.trim()
        if (normalized.isEmpty()) {
            return false
        }
        return aiProjectDao.isEnabled(dslContext, normalized)
    }

    fun getLastActiveTime(projectId: String): LocalDateTime? {
        val normalized = projectId.trim()
        if (normalized.isEmpty()) {
            return null
        }
        return aiProjectDao.getLastActiveTime(dslContext, normalized)
    }

    fun mapLastActiveTime(projectIds: Collection<String>): Map<String, LocalDateTime?> {
        val normalized = normalizeProjectIds(projectIds.toList())
        if (normalized.isEmpty()) {
            return emptyMap()
        }
        return aiProjectDao.mapLastActiveTime(dslContext, normalized)
    }

    /**
     * 刷新项目最后活跃时间。
     *
     * 通过 [ACTIVE_TIME_THROTTLE_MINUTES] 分钟窗口做条件更新节流，避免高频写库；
     * 更新失败只记日志不阻断主流程。
     */
    fun touchLastActiveTime(
        projectId: String,
        activeTime: LocalDateTime = LocalDateTime.now()
    ) {
        val normalized = projectId.trim()
        if (normalized.isEmpty()) {
            return
        }
        runCatching {
            aiProjectDao.touchLastActiveTime(
                dslContext = dslContext,
                projectId = normalized,
                activeTime = activeTime,
                minUpdateBefore = activeTime.minusMinutes(ACTIVE_TIME_THROTTLE_MINUTES)
            )
        }.onFailure { e ->
            logger.warn(
                "[AiProject] Failed to touch last active time for project {}: {}",
                normalized, e.message
            )
        }
    }

    private fun normalizeProjectIds(projectIds: List<String>): List<String> {
        return projectIds.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
    }

    companion object {
        private val logger = LoggerFactory.getLogger(
            AiProjectService::class.java
        )
        const val ACTIVE_TIME_THROTTLE_MINUTES = 5L
    }
}
