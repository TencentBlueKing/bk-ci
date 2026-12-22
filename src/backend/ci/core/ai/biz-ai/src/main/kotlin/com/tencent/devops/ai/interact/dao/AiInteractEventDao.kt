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

import com.tencent.devops.ai.interact.constant.AiInteractDirection
import com.tencent.devops.model.ai.tables.TAiInteractEvent
import com.tencent.devops.model.ai.tables.records.TAiInteractEventRecord
import org.jooq.DSLContext
import org.jooq.Result
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

/**
 * 交互式 AI 事件流与下行指令日志 DAO，对应 T_AI_INTERACT_EVENT 表。
 */
@Repository
class AiInteractEventDao {

    fun append(
        dslContext: DSLContext,
        sessionId: String,
        seq: Long,
        direction: AiInteractDirection,
        eventType: String,
        payloadJson: String,
        operator: String? = null
    ): Int {
        with(TAiInteractEvent.T_AI_INTERACT_EVENT) {
            return dslContext.insertInto(
                this,
                SESSION_ID,
                SEQ,
                DIRECTION,
                EVENT_TYPE,
                PAYLOAD_JSON,
                OPERATOR,
                CREATED_TIME
            ).values(
                sessionId,
                seq,
                direction.name,
                eventType,
                payloadJson,
                operator,
                LocalDateTime.now()
            ).execute()
        }
    }

    fun maxSeq(dslContext: DSLContext, sessionId: String): Long {
        with(TAiInteractEvent.T_AI_INTERACT_EVENT) {
            return dslContext.select(DSL.max(SEQ))
                .from(this)
                .where(SESSION_ID.eq(sessionId))
                .fetchOne(0, Long::class.java) ?: 0L
        }
    }

    fun listAfterSeq(
        dslContext: DSLContext,
        sessionId: String,
        afterSeq: Long,
        direction: AiInteractDirection? = null,
        limit: Int = 500
    ): Result<TAiInteractEventRecord> {
        with(TAiInteractEvent.T_AI_INTERACT_EVENT) {
            var condition = SESSION_ID.eq(sessionId).and(SEQ.gt(afterSeq))
            if (direction != null) {
                condition = condition.and(DIRECTION.eq(direction.name))
            }
            return dslContext.selectFrom(this)
                .where(condition)
                .orderBy(SEQ.asc())
                .limit(limit)
                .fetch()
        }
    }

    fun listBySession(
        dslContext: DSLContext,
        sessionId: String,
        limit: Int = 1000
    ): Result<TAiInteractEventRecord> {
        with(TAiInteractEvent.T_AI_INTERACT_EVENT) {
            return dslContext.selectFrom(this)
                .where(SESSION_ID.eq(sessionId))
                .orderBy(SEQ.asc())
                .limit(limit)
                .fetch()
        }
    }
}
