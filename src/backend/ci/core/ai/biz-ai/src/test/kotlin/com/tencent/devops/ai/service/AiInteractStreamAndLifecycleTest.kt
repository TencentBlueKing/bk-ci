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

import com.tencent.devops.ai.constant.AiInteractCardStatus
import com.tencent.devops.ai.constant.AiInteractCardType
import com.tencent.devops.ai.constant.AiInteractDirection
import com.tencent.devops.ai.constant.AiInteractEventType
import com.tencent.devops.ai.constant.AiInteractRiskLevel
import com.tencent.devops.ai.constant.AiInteractSessionStatus
import com.tencent.devops.ai.dao.AiInteractCardDao
import com.tencent.devops.ai.dao.AiInteractEventDao
import com.tencent.devops.ai.dao.AiInteractSessionDao
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.model.ai.tables.TAiInteractCard
import com.tencent.devops.model.ai.tables.TAiInteractEvent
import com.tencent.devops.model.ai.tables.TAiInteractSession
import com.tencent.devops.model.ai.tables.records.TAiInteractCardRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractEventRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractSessionRecord
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.glassfish.jersey.server.ChunkedOutput
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.data.redis.core.StringRedisTemplate
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicLong

class AiInteractStreamAndLifecycleTest {

    private val dslContext = mockk<DSLContext>(relaxed = true)
    private val sessionDao = mockk<AiInteractSessionDao>(relaxed = true)
    private val cardDao = mockk<AiInteractCardDao>(relaxed = true)
    private val eventDao = mockk<AiInteractEventDao>(relaxed = true)
    private val realDsl = DSL.using(SQLDialect.MYSQL)

    @Test
    fun `should replay missing events by DB cursor even if Redis PubSub fails and close on terminal`() {
        val pubSubTemplate = mockk<StringRedisTemplate>()
        every { pubSubTemplate.convertAndSend(any(), any<String>()) } throws RuntimeException("redis down")

        val hub = AiInteractStreamHub(dslContext, sessionDao, eventDao, pubSubTemplate, forTest = true)
        val writtenFrames = mutableListOf<String>()
        val output = mockk<ChunkedOutput<String>>(relaxed = true)
        every { output.isClosed } returns false
        every { output.write(any()) } answers {
            writtenFrames.add(firstArg())
        }

        val subscriber = AiInteractStreamHub.StreamSubscriber(
            id = "sub-1",
            sessionId = "s-1",
            directionFilter = AiInteractDirection.DOWN,
            output = output,
            lastSentSeq = AtomicLong(3L)
        )

        val seq4 = eventRecord("s-1", 4L, AiInteractEventType.ROUND_COMPLETED, """{"roundNo":1}""")
        every {
            eventDao.listAfterSeq(dslContext, "s-1", 3L, AiInteractDirection.DOWN, any())
        } returns realDsl.newResult(TAiInteractEvent.T_AI_INTERACT_EVENT).apply { add(seq4) }
        every { sessionDao.getById(dslContext, "s-1") } returns sessionRecord("s-1", AiInteractSessionStatus.RUNNING)

        // 模拟 Redis 故障时调用 publishNotify 不抛异常
        hub.publishNotify("s-1", 4L)

        // DB 游标兜底拉取 seq=4（跳过 seq<=3）
        val closedFirst = hub.drainAndCheckTerminal(subscriber)
        assertFalse(closedFirst)
        assertEquals(4L, subscriber.lastSentSeq.get())
        assertEquals(1, writtenFrames.size)
        assertTrue(writtenFrames.first().contains("id: 4\nevent: round_completed\n"))

        // 会话进入终态后，补拉完成即优雅关闭 SSE
        every {
            eventDao.listAfterSeq(dslContext, "s-1", 4L, AiInteractDirection.DOWN, any())
        } returns realDsl.newResult(TAiInteractEvent.T_AI_INTERACT_EVENT)
        every { sessionDao.getById(dslContext, "s-1") } returns sessionRecord("s-1", AiInteractSessionStatus.SUCCEEDED)

        val closedSecond = hub.drainAndCheckTerminal(subscriber)
        assertTrue(closedSecond)
        assertTrue(subscriber.closed.get())
        hub.shutdown()
    }

    @Test
    fun `should expire timed out cards, reap dead leases and advance reminder stages`() {
        val service = mockk<AiInteractService>(relaxed = true)
        val notifier = mockk<AiInteractNotifier>(relaxed = true)
        val redisOp = mockk<RedisOperation>(relaxed = true)
        val attachmentService = mockk<AiInteractAttachmentService>(relaxed = true)
        val scheduler = AiInteractLifecycleScheduler(
            dslContext = dslContext,
            sessionDao = sessionDao,
            cardDao = cardDao,
            aiInteractService = service,
            notifier = notifier,
            redisOperation = redisOp,
            attachmentService = attachmentService
        )
        val now = LocalDateTime.now()

        // 1. 单轮超时卡片回收 + TIMEOUT_FAILED 口子触发
        val expiredSession = sessionRecord("s-exp", AiInteractSessionStatus.WAITING)
        val expiredCard = cardRecord("s-exp", 1, now.minusMinutes(60), now.minusSeconds(5), notifyStage = 3)
        every { cardDao.listExpiredPending(dslContext, now, any()) } returns
            realDsl.newResult(TAiInteractCard.T_AI_INTERACT_CARD).apply { add(expiredCard) }
        every { sessionDao.getById(dslContext, "s-exp") } returns expiredSession
        every {
            service.terminateSession(
                session = expiredSession,
                targetStatus = AiInteractSessionStatus.FAILED,
                cardStatus = AiInteractCardStatus.EXPIRED,
                eventType = AiInteractEventType.TIMEOUT,
                reason = any(),
                operator = null
            )
        } returns true
        every { service.buildDecisionUrl(any(), any(), any(), any(), any(), any()) } returns "https://test/url"

        assertEquals(1, scheduler.scanExpiredCards(now))
        verify(exactly = 1) {
            notifier.notify(expiredSession, 1, any(), AiInteractNotifyStage.TIMEOUT_FAILED, "https://test/url")
        }

        // 2. 心跳租约过期回收
        val deadSession = sessionRecord("s-dead", AiInteractSessionStatus.RUNNING)
        every { sessionDao.listLeaseExpired(dslContext, now, any()) } returns
            realDsl.newResult(TAiInteractSession.T_AI_INTERACT_SESSION).apply { add(deadSession) }
        every {
            service.terminateSession(
                session = deadSession,
                targetStatus = AiInteractSessionStatus.LEASE_EXPIRED,
                cardStatus = AiInteractCardStatus.EXPIRED,
                eventType = AiInteractEventType.LEASE_EXPIRED,
                reason = any(),
                operator = null,
                requireLeaseExpiredBefore = now
            )
        } returns true

        assertEquals(1, scheduler.scanExpiredLeases(now))

        // 3. 剩余 25% 临期提醒推进水位 1 -> 2
        val warnSession = sessionRecord("s-warn", AiInteractSessionStatus.WAITING)
        val warnCard = cardRecord("s-warn", 1, now.minusMinutes(45), now.plusMinutes(15), notifyStage = 1)
        every { cardDao.listPendingForNotify(dslContext, any()) } returns
            realDsl.newResult(TAiInteractCard.T_AI_INTERACT_CARD).apply { add(warnCard) }
        every { cardDao.advanceNotifyStage(dslContext, "s-warn", 1, 1, 2) } returns 1
        every { sessionDao.getById(dslContext, "s-warn") } returns warnSession

        assertEquals(1, scheduler.scanReminderStages(now))
        verify(exactly = 1) {
            notifier.notify(warnSession, 1, any(), AiInteractNotifyStage.REMAINING_30_PCT, "https://test/url")
        }
    }

    private fun eventRecord(
        sessionId: String,
        seq: Long,
        eventType: String,
        payloadJson: String
    ): TAiInteractEventRecord {
        return TAiInteractEventRecord().apply {
            this.sessionId = sessionId
            this.seq = seq
            this.direction = AiInteractDirection.DOWN.name
            this.eventType = eventType
            this.payloadJson = payloadJson
            this.createdTime = LocalDateTime.now()
        }
    }

    private fun sessionRecord(
        sessionId: String,
        status: AiInteractSessionStatus
    ): TAiInteractSessionRecord {
        val now = LocalDateTime.now()
        return TAiInteractSessionRecord().apply {
            this.sessionId = sessionId
            this.projectId = "proj-test"
            this.pipelineId = "p-1"
            this.buildId = "b-1"
            this.vmSeqId = "1"
            this.taskId = "e-1"
            this.taskName = "CodeBuddy"
            this.executeCount = 1
            this.agentMode = "LOCAL"
            this.presentationMode = "FORM"
            this.status = status.name
            this.currentRound = 0
            this.maxRounds = 10
            this.waitTimeoutSec = 3600
            this.leaseSec = 90
            this.leaseExpiresAt = now.plusSeconds(90)
            this.notifyChannels = "WEWORK"
            this.creator = "greyson"
            this.createdTime = now
            this.updatedTime = now
        }
    }

    private fun cardRecord(
        sessionId: String,
        roundNo: Int,
        createdTime: LocalDateTime,
        expireAt: LocalDateTime,
        notifyStage: Int
    ): TAiInteractCardRecord {
        return TAiInteractCardRecord().apply {
            this.id = "id-$sessionId"
            this.sessionId = sessionId
            this.cardKey = "card-r$roundNo-1"
            this.roundNo = roundNo
            this.cardType = AiInteractCardType.CONFIRM.name
            this.riskLevel = AiInteractRiskLevel.LOW.name
            this.title = "确认部署"
            this.schemaJson = "{}"
            this.status = AiInteractCardStatus.PENDING.name
            this.createdTime = createdTime
            this.expireAt = expireAt
            this.notifyStage = notifyStage
            this.updatedTime = createdTime
        }
    }
}
