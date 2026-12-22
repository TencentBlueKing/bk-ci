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

package com.tencent.devops.ai.interact.dao

import com.tencent.devops.ai.interact.constant.AiInteractSessionStatus
import com.tencent.devops.model.ai.tables.TAiInteractSession
import com.tencent.devops.model.ai.tables.records.TAiInteractSessionRecord
import org.jooq.DSLContext
import org.jooq.Result
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

/**
 * 交互式 AI 插件会话 DAO，对应 T_AI_INTERACT_SESSION 表。
 */
@Repository
class AiInteractSessionDao {

    fun create(
        dslContext: DSLContext,
        sessionId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        vmSeqId: String,
        taskId: String,
        taskName: String,
        executeCount: Int,
        agentMode: String,
        presentationMode: String,
        embedUrl: String?,
        maxRounds: Int,
        waitTimeoutSec: Int,
        leaseSec: Int,
        leaseExpiresAt: LocalDateTime,
        approversJson: String?,
        notifyChannels: String,
        tokenHash: String?,
        creator: String
    ): Int {
        val now = LocalDateTime.now()
        with(TAiInteractSession.T_AI_INTERACT_SESSION) {
            return dslContext.insertInto(
                this,
                SESSION_ID,
                PROJECT_ID,
                PIPELINE_ID,
                BUILD_ID,
                VM_SEQ_ID,
                TASK_ID,
                TASK_NAME,
                EXECUTE_COUNT,
                AGENT_MODE,
                PRESENTATION_MODE,
                EMBED_URL,
                STATUS,
                CURRENT_ROUND,
                MAX_ROUNDS,
                WAIT_TIMEOUT_SEC,
                LEASE_SEC,
                LEASE_EXPIRES_AT,
                APPROVERS_JSON,
                NOTIFY_CHANNELS,
                TOKEN_HASH,
                CREATOR,
                CREATED_TIME,
                UPDATED_TIME
            ).values(
                sessionId,
                projectId,
                pipelineId,
                buildId,
                vmSeqId,
                taskId,
                taskName,
                executeCount,
                agentMode,
                presentationMode,
                embedUrl,
                AiInteractSessionStatus.RUNNING.name,
                0,
                maxRounds,
                waitTimeoutSec,
                leaseSec,
                leaseExpiresAt,
                approversJson,
                notifyChannels,
                tokenHash,
                creator,
                now,
                now
            ).execute()
        }
    }

    fun getById(dslContext: DSLContext, sessionId: String): TAiInteractSessionRecord? {
        with(TAiInteractSession.T_AI_INTERACT_SESSION) {
            return dslContext.selectFrom(this)
                .where(SESSION_ID.eq(sessionId))
                .fetchOne()
        }
    }

    fun getByBuildTaskExec(
        dslContext: DSLContext,
        buildId: String,
        taskId: String,
        executeCount: Int
    ): TAiInteractSessionRecord? {
        with(TAiInteractSession.T_AI_INTERACT_SESSION) {
            return dslContext.selectFrom(this)
                .where(BUILD_ID.eq(buildId))
                .and(TASK_ID.eq(taskId))
                .and(EXECUTE_COUNT.eq(executeCount))
                .fetchOne()
        }
    }

    fun getLatestByBuildTask(
        dslContext: DSLContext,
        buildId: String,
        taskId: String
    ): TAiInteractSessionRecord? {
        with(TAiInteractSession.T_AI_INTERACT_SESSION) {
            return dslContext.selectFrom(this)
                .where(BUILD_ID.eq(buildId))
                .and(TASK_ID.eq(taskId))
                .orderBy(EXECUTE_COUNT.desc())
                .limit(1)
                .fetchOne()
        }
    }

    fun listByBuildAndStatuses(
        dslContext: DSLContext,
        buildId: String,
        statuses: Collection<String>
    ): Result<TAiInteractSessionRecord> {
        with(TAiInteractSession.T_AI_INTERACT_SESSION) {
            return dslContext.selectFrom(this)
                .where(BUILD_ID.eq(buildId))
                .and(STATUS.`in`(statuses))
                .orderBy(EXECUTE_COUNT.desc(), CREATED_TIME.desc())
                .fetch()
        }
    }

    fun listActiveByBuild(
        dslContext: DSLContext,
        buildId: String
    ): Result<TAiInteractSessionRecord> {
        return listByBuildAndStatuses(
            dslContext = dslContext,
            buildId = buildId,
            statuses = listOf(
                AiInteractSessionStatus.RUNNING.name,
                AiInteractSessionStatus.WAITING.name
            )
        )
    }

    fun listLeaseExpired(
        dslContext: DSLContext,
        now: LocalDateTime,
        limit: Int = 100
    ): Result<TAiInteractSessionRecord> {
        with(TAiInteractSession.T_AI_INTERACT_SESSION) {
            return dslContext.selectFrom(this)
                .where(
                    STATUS.`in`(
                        AiInteractSessionStatus.RUNNING.name,
                        AiInteractSessionStatus.WAITING.name
                    )
                )
                .and(LEASE_EXPIRES_AT.lt(now))
                .orderBy(LEASE_EXPIRES_AT.asc())
                .limit(limit)
                .fetch()
        }
    }

    fun renewLease(
        dslContext: DSLContext,
        sessionId: String,
        leaseExpiresAt: LocalDateTime
    ): Int {
        with(TAiInteractSession.T_AI_INTERACT_SESSION) {
            return dslContext.update(this)
                .set(LEASE_EXPIRES_AT, leaseExpiresAt)
                .set(UPDATED_TIME, LocalDateTime.now())
                .where(SESSION_ID.eq(sessionId))
                .and(
                    STATUS.`in`(
                        AiInteractSessionStatus.RUNNING.name,
                        AiInteractSessionStatus.WAITING.name
                    )
                )
                .execute()
        }
    }

    fun updateMetadataOnResume(
        dslContext: DSLContext,
        sessionId: String,
        presentationMode: String,
        embedUrl: String?,
        leaseSec: Int,
        leaseExpiresAt: LocalDateTime,
        approversJson: String?,
        notifyChannels: String,
        tokenHash: String?
    ): Int {
        with(TAiInteractSession.T_AI_INTERACT_SESSION) {
            val step = dslContext.update(this)
                .set(PRESENTATION_MODE, presentationMode)
                .set(EMBED_URL, embedUrl)
                .set(LEASE_SEC, leaseSec)
                .set(LEASE_EXPIRES_AT, leaseExpiresAt)
                .set(APPROVERS_JSON, approversJson)
                .set(NOTIFY_CHANNELS, notifyChannels)
                .set(UPDATED_TIME, LocalDateTime.now())
            if (tokenHash != null) {
                step.set(TOKEN_HASH, tokenHash)
            }
            return step.where(SESSION_ID.eq(sessionId)).execute()
        }
    }

    fun updateTokenHash(
        dslContext: DSLContext,
        sessionId: String,
        tokenHash: String?
    ): Int {
        with(TAiInteractSession.T_AI_INTERACT_SESSION) {
            return dslContext.update(this)
                .set(TOKEN_HASH, tokenHash)
                .set(UPDATED_TIME, LocalDateTime.now())
                .where(SESSION_ID.eq(sessionId))
                .execute()
        }
    }

    fun updateStatus(
        dslContext: DSLContext,
        sessionId: String,
        targetStatus: AiInteractSessionStatus,
        expectedStatuses: Collection<String>? = null,
        summary: String? = null,
        clearToken: Boolean = false
    ): Int {
        with(TAiInteractSession.T_AI_INTERACT_SESSION) {
            val step = dslContext.update(this)
                .set(STATUS, targetStatus.name)
                .set(UPDATED_TIME, LocalDateTime.now())
            if (summary != null) {
                step.set(SUMMARY, summary)
            }
            if (clearToken) {
                step.setNull(TOKEN_HASH)
            }
            val condition = if (expectedStatuses.isNullOrEmpty()) {
                SESSION_ID.eq(sessionId)
            } else {
                SESSION_ID.eq(sessionId).and(STATUS.`in`(expectedStatuses))
            }
            return step.where(condition).execute()
        }
    }

    fun completeRoundAndResume(
        dslContext: DSLContext,
        sessionId: String,
        completedRoundNo: Int
    ): Int {
        with(TAiInteractSession.T_AI_INTERACT_SESSION) {
            return dslContext.update(this)
                .set(CURRENT_ROUND, completedRoundNo)
                .set(STATUS, AiInteractSessionStatus.RUNNING.name)
                .set(UPDATED_TIME, LocalDateTime.now())
                .where(SESSION_ID.eq(sessionId))
                .and(STATUS.eq(AiInteractSessionStatus.WAITING.name))
                .execute()
        }
    }
}
