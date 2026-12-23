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

import com.tencent.devops.ai.constant.AiInteractCardStatus
import com.tencent.devops.model.ai.tables.TAiInteractCard
import com.tencent.devops.model.ai.tables.records.TAiInteractCardRecord
import org.jooq.DSLContext
import org.jooq.Result
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

/**
 * 交互式 AI 决策卡片 DAO，对应 T_AI_INTERACT_CARD 表。
 */
@Repository
class AiInteractCardDao {

    fun create(
        dslContext: DSLContext,
        id: String,
        sessionId: String,
        cardKey: String,
        roundNo: Int,
        cardType: String,
        decisionMode: String? = null,
        riskLevel: String,
        title: String,
        description: String?,
        reasoning: String? = null,
        schemaJson: String,
        expireAt: LocalDateTime
    ): Int {
        val now = LocalDateTime.now()
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.insertInto(
                this,
                ID,
                SESSION_ID,
                CARD_KEY,
                ROUND_NO,
                CARD_TYPE,
                DECISION_MODE,
                RISK_LEVEL,
                TITLE,
                DESCRIPTION,
                REASONING,
                SCHEMA_JSON,
                STATUS,
                EXPIRE_AT,
                NOTIFY_STAGE,
                CREATED_TIME,
                UPDATED_TIME
            ).values(
                id,
                sessionId,
                cardKey,
                roundNo,
                cardType,
                decisionMode,
                riskLevel,
                title,
                description,
                reasoning,
                schemaJson,
                AiInteractCardStatus.PENDING.name,
                expireAt,
                0,
                now,
                now
            ).execute()
        }
    }

    fun getBySessionAndCardKey(
        dslContext: DSLContext,
        sessionId: String,
        cardKey: String
    ): TAiInteractCardRecord? {
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.selectFrom(this)
                .where(SESSION_ID.eq(sessionId))
                .and(CARD_KEY.eq(cardKey))
                .fetchOne()
        }
    }

    fun listBySession(
        dslContext: DSLContext,
        sessionId: String
    ): Result<TAiInteractCardRecord> {
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.selectFrom(this)
                .where(SESSION_ID.eq(sessionId))
                .orderBy(ROUND_NO.asc(), CREATED_TIME.asc(), ID.asc())
                .fetch()
        }
    }

    fun listBySessionAndRound(
        dslContext: DSLContext,
        sessionId: String,
        roundNo: Int
    ): Result<TAiInteractCardRecord> {
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.selectFrom(this)
                .where(SESSION_ID.eq(sessionId))
                .and(ROUND_NO.eq(roundNo))
                .orderBy(CREATED_TIME.asc(), ID.asc())
                .fetch()
        }
    }

    fun listPendingBySessions(
        dslContext: DSLContext,
        sessionIds: Collection<String>
    ): Result<TAiInteractCardRecord> {
        if (sessionIds.isEmpty()) {
            return dslContext.newResult(TAiInteractCard.T_AI_INTERACT_CARD)
        }
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.selectFrom(this)
                .where(SESSION_ID.`in`(sessionIds))
                .and(STATUS.eq(AiInteractCardStatus.PENDING.name))
                .orderBy(ROUND_NO.asc(), CREATED_TIME.asc())
                .fetch()
        }
    }

    fun countPendingInRound(
        dslContext: DSLContext,
        sessionId: String,
        roundNo: Int
    ): Int {
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.selectCount()
                .from(this)
                .where(SESSION_ID.eq(sessionId))
                .and(ROUND_NO.eq(roundNo))
                .and(STATUS.eq(AiInteractCardStatus.PENDING.name))
                .fetchOne(0, Int::class.java) ?: 0
        }
    }

    fun countPendingBySession(
        dslContext: DSLContext,
        sessionId: String
    ): Int {
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.selectCount()
                .from(this)
                .where(SESSION_ID.eq(sessionId))
                .and(STATUS.eq(AiInteractCardStatus.PENDING.name))
                .fetchOne(0, Int::class.java) ?: 0
        }
    }

    /**
     * 原子一次生效提交：仅当卡片仍处于 PENDING 且未过截止时间时置为 RESOLVED。
     * 返回影响行数（1=成功，0=并发冲突或已过期）。
     */
    fun resolveCardAtomically(
        dslContext: DSLContext,
        cardId: String,
        operator: String,
        answerJson: String,
        now: LocalDateTime
    ): Int {
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.update(this)
                .set(STATUS, AiInteractCardStatus.RESOLVED.name)
                .set(OPERATOR, operator)
                .set(ANSWER_JSON, answerJson)
                .set(RESOLVED_TIME, now)
                .set(UPDATED_TIME, now)
                .where(ID.eq(cardId))
                .and(STATUS.eq(AiInteractCardStatus.PENDING.name))
                .and(EXPIRE_AT.gt(now))
                .execute()
        }
    }

    fun invalidatePendingBySession(
        dslContext: DSLContext,
        sessionId: String,
        targetStatus: AiInteractCardStatus
    ): Int {
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.update(this)
                .set(STATUS, targetStatus.name)
                .set(UPDATED_TIME, LocalDateTime.now())
                .where(SESSION_ID.eq(sessionId))
                .and(STATUS.eq(AiInteractCardStatus.PENDING.name))
                .execute()
        }
    }

    fun listExpiredPending(
        dslContext: DSLContext,
        now: LocalDateTime,
        limit: Int = 200
    ): Result<TAiInteractCardRecord> {
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.selectFrom(this)
                .where(STATUS.eq(AiInteractCardStatus.PENDING.name))
                .and(EXPIRE_AT.le(now))
                .orderBy(EXPIRE_AT.asc())
                .limit(limit)
                .fetch()
        }
    }

    fun listPendingForNotify(
        dslContext: DSLContext,
        limit: Int = 200
    ): Result<TAiInteractCardRecord> {
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.selectFrom(this)
                .where(STATUS.eq(AiInteractCardStatus.PENDING.name))
                .and(NOTIFY_STAGE.lt(3))
                .orderBy(EXPIRE_AT.asc())
                .limit(limit)
                .fetch()
        }
    }

    fun advanceNotifyStage(
        dslContext: DSLContext,
        sessionId: String,
        roundNo: Int,
        expectedStage: Int,
        targetStage: Int
    ): Int {
        with(TAiInteractCard.T_AI_INTERACT_CARD) {
            return dslContext.update(this)
                .set(NOTIFY_STAGE, targetStage)
                .set(UPDATED_TIME, LocalDateTime.now())
                .where(SESSION_ID.eq(sessionId))
                .and(ROUND_NO.eq(roundNo))
                .and(NOTIFY_STAGE.eq(expectedStage))
                .execute()
        }
    }
}
