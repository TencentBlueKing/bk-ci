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

import com.tencent.devops.ai.constant.AiInteractAttachmentStatus
import com.tencent.devops.model.ai.tables.TAiInteractAttachment
import com.tencent.devops.model.ai.tables.records.TAiInteractAttachmentRecord
import java.time.LocalDateTime
import org.jooq.DSLContext
import org.jooq.Result
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository

/**
 * 交互式 AI 附件与产物元数据 DAO，对应 T_AI_INTERACT_ATTACHMENT 表。
 */
@Repository
class AiInteractAttachmentDao {

    fun create(
        dslContext: DSLContext,
        attachmentId: String,
        sessionId: String,
        cardId: String? = null,
        eventSeq: Long? = null,
        roundNo: Int? = null,
        objectKey: String,
        fileName: String,
        kind: String,
        mimeType: String,
        fileSize: Long,
        sha256: String,
        externalUrl: String? = null,
        idempotencyKey: String? = null,
        status: AiInteractAttachmentStatus = AiInteractAttachmentStatus.STAGED,
        expireAt: LocalDateTime
    ): Int {
        val now = LocalDateTime.now()
        with(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT) {
            return dslContext.insertInto(
                this,
                ATTACHMENT_ID,
                SESSION_ID,
                CARD_ID,
                EVENT_SEQ,
                ROUND_NO,
                OBJECT_KEY,
                FILE_NAME,
                KIND,
                MIME_TYPE,
                FILE_SIZE,
                SHA256,
                EXTERNAL_URL,
                IDEMPOTENCY_KEY,
                STATUS,
                EXPIRE_AT,
                CREATED_TIME,
                UPDATED_TIME
            ).values(
                attachmentId,
                sessionId,
                cardId,
                eventSeq,
                roundNo,
                objectKey,
                fileName,
                kind,
                mimeType,
                fileSize,
                sha256,
                externalUrl,
                idempotencyKey,
                status.name,
                expireAt,
                now,
                now
            ).execute()
        }
    }

    fun getById(dslContext: DSLContext, attachmentId: String): TAiInteractAttachmentRecord? {
        with(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT) {
            return dslContext.selectFrom(this)
                .where(ATTACHMENT_ID.eq(attachmentId))
                .fetchOne()
        }
    }

    fun getBySessionAndIdempotencyKey(
        dslContext: DSLContext,
        sessionId: String,
        idempotencyKey: String
    ): TAiInteractAttachmentRecord? {
        with(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT) {
            val stagedPriority = DSL.`when`(STATUS.eq(AiInteractAttachmentStatus.STAGED.name), 0)
                .otherwise(1)
            return dslContext.selectFrom(this)
                .where(SESSION_ID.eq(sessionId))
                .and(IDEMPOTENCY_KEY.eq(idempotencyKey))
                .and(STATUS.ne(AiInteractAttachmentStatus.EXPIRED.name))
                .orderBy(stagedPriority.asc(), CREATED_TIME.desc())
                .limit(1)
                .fetchOne()
        }
    }

    fun countActiveByObjectKey(
        dslContext: DSLContext,
        sessionId: String,
        objectKey: String
    ): Int {
        with(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT) {
            return dslContext.selectCount()
                .from(this)
                .where(SESSION_ID.eq(sessionId))
                .and(OBJECT_KEY.eq(objectKey))
                .and(STATUS.ne(AiInteractAttachmentStatus.EXPIRED.name))
                .fetchOne(0, Int::class.java) ?: 0
        }
    }

    fun sumFileSizeBySession(dslContext: DSLContext, sessionId: String): Long {
        with(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT) {
            return dslContext.select(DSL.coalesce(DSL.sum(FILE_SIZE), 0L))
                .from(this)
                .where(SESSION_ID.eq(sessionId))
                .and(STATUS.ne(AiInteractAttachmentStatus.EXPIRED.name))
                .fetchOne(0, Long::class.java) ?: 0L
        }
    }

    fun bindToCard(
        dslContext: DSLContext,
        sessionId: String,
        attachmentId: String,
        cardId: String,
        roundNo: Int,
        eventSeq: Long,
        displayName: String?,
        expireAt: LocalDateTime
    ): Int {
        val now = LocalDateTime.now()
        with(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT) {
            val step = dslContext.update(this)
                .set(CARD_ID, cardId)
                .set(ROUND_NO, roundNo)
                .set(EVENT_SEQ, eventSeq)
                .set(STATUS, AiInteractAttachmentStatus.BOUND.name)
                .set(EXPIRE_AT, expireAt)
                .set(UPDATED_TIME, now)
            if (!displayName.isNullOrBlank()) {
                step.set(FILE_NAME, displayName)
            }
            return step
                .where(ATTACHMENT_ID.eq(attachmentId))
                .and(SESSION_ID.eq(sessionId))
                .and(STATUS.eq(AiInteractAttachmentStatus.STAGED.name))
                .execute()
        }
    }

    fun bindToDoneEvent(
        dslContext: DSLContext,
        sessionId: String,
        attachmentId: String,
        eventSeq: Long,
        displayName: String?,
        expireAt: LocalDateTime
    ): Int {
        val now = LocalDateTime.now()
        with(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT) {
            val step = dslContext.update(this)
                .set(EVENT_SEQ, eventSeq)
                .set(STATUS, AiInteractAttachmentStatus.BOUND.name)
                .set(EXPIRE_AT, expireAt)
                .set(UPDATED_TIME, now)
            if (!displayName.isNullOrBlank()) {
                step.set(FILE_NAME, displayName)
            }
            return step
                .where(ATTACHMENT_ID.eq(attachmentId))
                .and(SESSION_ID.eq(sessionId))
                .and(STATUS.eq(AiInteractAttachmentStatus.STAGED.name))
                .execute()
        }
    }

    fun listBoundBySession(
        dslContext: DSLContext,
        sessionId: String
    ): Result<TAiInteractAttachmentRecord> {
        with(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT) {
            return dslContext.selectFrom(this)
                .where(SESSION_ID.eq(sessionId))
                .and(STATUS.eq(AiInteractAttachmentStatus.BOUND.name))
                .orderBy(CREATED_TIME.asc(), ATTACHMENT_ID.asc())
                .fetch()
        }
    }

    fun listExpiredStaged(
        dslContext: DSLContext,
        now: LocalDateTime,
        limit: Int = 100
    ): Result<TAiInteractAttachmentRecord> {
        with(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT) {
            return dslContext.selectFrom(this)
                .where(STATUS.eq(AiInteractAttachmentStatus.STAGED.name))
                .and(EXPIRE_AT.le(now))
                .orderBy(EXPIRE_AT.asc())
                .limit(limit)
                .fetch()
        }
    }

    fun markExpired(dslContext: DSLContext, attachmentId: String): Int {
        with(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT) {
            return dslContext.update(this)
                .set(STATUS, AiInteractAttachmentStatus.EXPIRED.name)
                .set(UPDATED_TIME, LocalDateTime.now())
                .where(ATTACHMENT_ID.eq(attachmentId))
                .execute()
        }
    }
}
