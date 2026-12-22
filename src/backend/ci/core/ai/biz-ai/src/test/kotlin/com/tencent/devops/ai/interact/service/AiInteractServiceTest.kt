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

package com.tencent.devops.ai.interact.service

import com.tencent.devops.ai.constant.AiMessageCode
import com.tencent.devops.ai.interact.constant.AiInteractAgentMode
import com.tencent.devops.ai.interact.constant.AiInteractCardStatus
import com.tencent.devops.ai.interact.constant.AiInteractCardType
import com.tencent.devops.ai.interact.constant.AiInteractConstants
import com.tencent.devops.ai.interact.constant.AiInteractDirection
import com.tencent.devops.ai.interact.constant.AiInteractEventType
import com.tencent.devops.ai.interact.constant.AiInteractPresentationMode
import com.tencent.devops.ai.interact.constant.AiInteractRiskLevel
import com.tencent.devops.ai.interact.constant.AiInteractSessionStatus
import com.tencent.devops.ai.interact.dao.AiInteractCardDao
import com.tencent.devops.ai.interact.dao.AiInteractEventDao
import com.tencent.devops.ai.interact.dao.AiInteractSessionDao
import com.tencent.devops.ai.interact.pojo.AiInteractCardSpec
import com.tencent.devops.ai.interact.pojo.AiInteractCardSubmitReq
import com.tencent.devops.ai.interact.pojo.AiInteractEventReportReq
import com.tencent.devops.ai.interact.pojo.AiInteractSessionRegisterReq
import com.tencent.devops.auth.api.service.ServiceProjectAuthResource
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.service.config.CommonConfig
import com.tencent.devops.model.ai.tables.TAiInteractCard
import com.tencent.devops.model.ai.tables.TAiInteractSession
import com.tencent.devops.model.ai.tables.records.TAiInteractCardRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractSessionRecord
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jooq.Configuration
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.TransactionalRunnable
import org.jooq.impl.DSL
import org.jooq.impl.DefaultConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicLong

class AiInteractServiceTest {

    private val dslContext = mockk<DSLContext>(relaxed = true)
    private val sessionDao = mockk<AiInteractSessionDao>(relaxed = true)
    private val cardDao = mockk<AiInteractCardDao>(relaxed = true)
    private val eventDao = mockk<AiInteractEventDao>(relaxed = true)
    private val validator = AiInteractCardValidator()
    private val streamHub = mockk<AiInteractStreamHub>(relaxed = true)
    private val redisOperation = mockk<RedisOperation>(relaxed = true)
    private val client = mockk<Client>(relaxed = true)
    private val projectAuth = mockk<ServiceProjectAuthResource>()
    private val commonConfig = mockk<CommonConfig>(relaxed = true).apply {
        every { devopsHostGateway } returns "https://devops-test.example.com"
    }

    private lateinit var service: AiInteractService
    private val seqCounter = AtomicLong(0L)
    private val fakeTxConfig: Configuration = DefaultConfiguration().set(SQLDialect.MYSQL)
    private val realDsl = DSL.using(SQLDialect.MYSQL)

    @BeforeEach
    fun setUp() {
        seqCounter.set(0L)
        every { dslContext.transaction(any<TransactionalRunnable>()) } answers {
            firstArg<TransactionalRunnable>().run(fakeTxConfig)
        }
        every { redisOperation.increment(any(), any(), any()) } answers {
            seqCounter.incrementAndGet()
        }
        every { client.get(ServiceProjectAuthResource::class) } returns projectAuth
        every { projectAuth.isProjectMember(any(), any()) } returns Result(true)

        service = AiInteractService(
            dslContext = dslContext,
            sessionDao = sessionDao,
            cardDao = cardDao,
            eventDao = eventDao,
            cardValidator = validator,
            streamHub = streamHub,
            redisOperation = redisOperation,
            client = client,
            commonConfig = commonConfig
        )
    }

    @Test
    fun `should support both Node and Java taskId headers and build environment decisionUrl`() {
        every { sessionDao.getByBuildTaskExec(any(), "b-1", "e-node", 2) } returns null

        val resp = service.registerLocalSession(
            projectId = "proj-test",
            buildId = "b-1",
            vmSeqId = "1",
            ciTaskId = null,
            nodeTaskId = "e-node",
            executeCount = 2,
            req = AiInteractSessionRegisterReq(pipelineId = "p-1", taskName = "CodeBuddy")
        )

        assertEquals(AiInteractConstants.PROTOCOL_VERSION, resp.protocolVersion)
        assertFalse(resp.resumed)
        assertEquals(
            "https://devops-test.example.com/console/pipeline/proj-test/p-1/detail/b-1/" +
                "executeDetail?taskId=e-node&executeCount=2&tab=decision",
            resp.decisionUrl
        )
        verify {
            sessionDao.create(
                dslContext = any(),
                sessionId = resp.sessionId,
                projectId = "proj-test",
                pipelineId = "p-1",
                buildId = "b-1",
                vmSeqId = "1",
                taskId = "e-node",
                taskName = "CodeBuddy",
                executeCount = 2,
                agentMode = AiInteractAgentMode.LOCAL.name,
                presentationMode = AiInteractPresentationMode.FORM.name,
                embedUrl = null,
                maxRounds = AiInteractConstants.DEFAULT_MAX_ROUNDS,
                waitTimeoutSec = AiInteractConstants.DEFAULT_WAIT_TIMEOUT_SEC,
                leaseSec = AiInteractConstants.DEFAULT_LEASE_SEC,
                leaseExpiresAt = any(),
                approversJson = null,
                notifyChannels = "WEWORK",
                tokenHash = null,
                creator = "system"
            )
        }
    }

    @Test
    fun `should isolate retries by executeCount in getBuildPending`() {
        val oldSession = sessionRecord(sessionId = "s-old", taskId = "e-1", executeCount = 1)
        val newSession = sessionRecord(sessionId = "s-new", taskId = "e-1", executeCount = 2)
        val sessions = realDsl.newResult(TAiInteractSession.T_AI_INTERACT_SESSION).apply {
            add(oldSession)
            add(newSession)
        }
        val newCard = cardRecord(id = "c-new", sessionId = "s-new", cardKey = "card-r1-1", roundNo = 1)
        val cards = realDsl.newResult(TAiInteractCard.T_AI_INTERACT_CARD).apply {
            add(newCard)
        }
        every {
            sessionDao.listByBuildAndStatuses(any(), "b-1", listOf(AiInteractSessionStatus.WAITING.name))
        } returns sessions
        every { cardDao.listPendingBySessions(any(), listOf("s-new")) } returns cards

        val pending = service.getBuildPending("greyson", "b-1")

        assertEquals(1, pending.pendingCount)
        assertEquals("s-new", pending.steps.first().sessionId)
        assertEquals(2, pending.steps.first().executeCount)
    }

    @Test
    fun `should converge multi-card round and only resume session on last card`() {
        val session = sessionRecord(sessionId = "s-1", status = AiInteractSessionStatus.WAITING)
        val card1 = cardRecord(id = "id-1", sessionId = "s-1", cardKey = "card-1", roundNo = 1)
        val card2 = cardRecord(id = "id-2", sessionId = "s-1", cardKey = "card-2", roundNo = 1)

        every { sessionDao.getById(any(), "s-1") } returns session
        every { cardDao.getBySessionAndCardKey(any(), "s-1", "card-1") } returns card1
        every { cardDao.getBySessionAndCardKey(any(), "s-1", "card-2") } returns card2
        every { cardDao.resolveCardAtomically(any(), any(), any(), any(), any()) } returns 1
        every { cardDao.countPendingInRound(any(), "s-1", 1) } returnsMany listOf(1, 0)
        every { sessionDao.completeRoundAndResume(any(), "s-1", 1) } returns 1
        every { cardDao.listBySessionAndRound(any(), "s-1", 1) } returns
            realDsl.newResult(TAiInteractCard.T_AI_INTERACT_CARD).apply {
                add(card1.apply { operator = "greyson"; answerJson = """{"decision":"APPROVE"}""" })
                add(card2.apply { operator = "greyson"; answerJson = """{"decision":"APPROVE"}""" })
            }

        val firstResp = service.submitCard(
            userId = "greyson",
            sessionId = "s-1",
            cardKey = "card-1",
            req = AiInteractCardSubmitReq(answer = mapOf("decision" to "APPROVE"))
        )
        assertFalse(firstResp.roundCompleted)
        assertEquals(AiInteractSessionStatus.WAITING, firstResp.sessionStatus)

        val secondResp = service.submitCard(
            userId = "greyson",
            sessionId = "s-1",
            cardKey = "card-2",
            req = AiInteractCardSubmitReq(answer = mapOf("decision" to "APPROVE"))
        )
        assertTrue(secondResp.roundCompleted)
        assertEquals(AiInteractSessionStatus.RUNNING, secondResp.sessionStatus)
        verify(exactly = 1) {
            eventDao.append(
                dslContext = any(),
                sessionId = "s-1",
                seq = any(),
                direction = AiInteractDirection.DOWN,
                eventType = AiInteractEventType.ROUND_COMPLETED,
                payloadJson = any(),
                operator = "greyson"
            )
        }
    }

    @Test
    fun `should return 409 conflict on concurrent duplicate card submission`() {
        val session = sessionRecord(sessionId = "s-1", status = AiInteractSessionStatus.WAITING)
        val pendingCard = cardRecord(id = "id-1", sessionId = "s-1", cardKey = "card-1", roundNo = 1)
        val resolvedCard = cardRecord(
            id = "id-1",
            sessionId = "s-1",
            cardKey = "card-1",
            roundNo = 1,
            status = AiInteractCardStatus.RESOLVED,
            operator = "alice"
        )
        every { sessionDao.getById(any(), "s-1") } returns session
        every { cardDao.getBySessionAndCardKey(any(), "s-1", "card-1") } returnsMany listOf(
            pendingCard,
            resolvedCard
        )
        every { cardDao.resolveCardAtomically(any(), "id-1", "bob", any(), any()) } returns 0

        val ex = assertThrows(ErrorCodeException::class.java) {
            service.submitCard(
                userId = "bob",
                sessionId = "s-1",
                cardKey = "card-1",
                req = AiInteractCardSubmitReq(answer = mapOf("decision" to "APPROVE"))
            )
        }
        assertEquals(409, ex.statusCode)
        assertEquals(AiMessageCode.INTERACT_CARD_ALREADY_RESOLVED, ex.errorCode)
    }

    @Test
    fun `should reject cards when maxRounds exceeded and reject unauthorized approver`() {
        val maxedSession = sessionRecord(sessionId = "s-max", currentRound = 3, maxRounds = 3)
        every { sessionDao.getById(any(), "s-max") } returns maxedSession

        val maxEx = assertThrows(ErrorCodeException::class.java) {
            service.reportEvent(
                sessionId = "s-max",
                expectedBuildId = "b-1",
                req = AiInteractEventReportReq(
                    eventType = AiInteractEventType.CARDS,
                    cards = listOf(
                        AiInteractCardSpec(
                            cardId = "c-4",
                            cardType = AiInteractCardType.CONFIRM,
                            title = "第4轮"
                        )
                    )
                )
            )
        }
        assertEquals(AiMessageCode.INTERACT_MAX_ROUNDS_EXCEEDED, maxEx.errorCode)

        val restrictedSession = sessionRecord(
            sessionId = "s-auth",
            status = AiInteractSessionStatus.WAITING,
            approversJson = """["alice"]"""
        )
        every { sessionDao.getById(any(), "s-auth") } returns restrictedSession

        val authEx = assertThrows(ErrorCodeException::class.java) {
            service.submitCard(
                userId = "bob",
                sessionId = "s-auth",
                cardKey = "card-1",
                req = AiInteractCardSubmitReq(answer = mapOf("decision" to "APPROVE"))
            )
        }
        assertEquals(403, authEx.statusCode)
        assertEquals(AiMessageCode.INTERACT_NO_PERMISSION, authEx.errorCode)
    }

    @Test
    fun `should revoke remote sessionToken immediately when build finishes`() {
        val tokenStore = mutableMapOf<String, String>()
        every { redisOperation.set(any(), any(), any(), any()) } answers {
            tokenStore[firstArg()] = secondArg()
        }
        every { redisOperation.get(any(), any()) } answers {
            tokenStore[firstArg()]
        }
        every { redisOperation.delete(any<String>(), any()) } answers {
            tokenStore.remove(firstArg()) != null
        }

        val capturedTokenHash = mutableListOf<String?>()
        val capturedSessionId = mutableListOf<String>()
        every { sessionDao.getByBuildTaskExec(any(), "b-remote", "e-remote", 1) } returns null
        every {
            sessionDao.create(
                any(), capture(capturedSessionId), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), captureNullable(capturedTokenHash), any()
            )
        } returns 1

        val tokenResp = service.issueRemoteToken(
            projectId = "proj-test",
            buildId = "b-remote",
            vmSeqId = "1",
            ciTaskId = "e-remote",
            nodeTaskId = null,
            executeCount = 1,
            req = AiInteractSessionRegisterReq(pipelineId = "p-1")
        )
        val sid = capturedSessionId.first()
        val activeSession = sessionRecord(
            sessionId = sid,
            buildId = "b-remote",
            taskId = "e-remote",
            tokenHash = capturedTokenHash.first()
        )
        every { sessionDao.getById(any(), sid) } returns activeSession

        val verified = service.verifyRemoteToken("Bearer ${tokenResp.sessionToken}", sid)
        assertEquals(sid, verified.sessionId)

        // 构建结束清理：立即关闭会话并吊销 Token
        every { sessionDao.listActiveByBuild(any(), "b-remote") } returns
            realDsl.newResult(TAiInteractSession.T_AI_INTERACT_SESSION).apply { add(activeSession) }
        every {
            sessionDao.updateStatus(any(), sid, AiInteractSessionStatus.CANCELED, any(), any(), true)
        } returns 1

        val closed = service.handleBuildFinished("b-remote", "CANCELED")
        assertEquals(1, closed)

        val ex = assertThrows(ErrorCodeException::class.java) {
            service.verifyRemoteToken("Bearer ${tokenResp.sessionToken}", sid)
        }
        assertEquals(401, ex.statusCode)
        assertEquals(AiMessageCode.INTERACT_TOKEN_INVALID, ex.errorCode)
    }

    private fun sessionRecord(
        sessionId: String = "s-1",
        projectId: String = "proj-test",
        pipelineId: String = "p-1",
        buildId: String = "b-1",
        taskId: String = "e-1",
        executeCount: Int = 1,
        status: AiInteractSessionStatus = AiInteractSessionStatus.RUNNING,
        currentRound: Int = 0,
        maxRounds: Int = 10,
        approversJson: String? = null,
        tokenHash: String? = null
    ): TAiInteractSessionRecord {
        val now = LocalDateTime.now()
        return TAiInteractSessionRecord().apply {
            this.sessionId = sessionId
            this.projectId = projectId
            this.pipelineId = pipelineId
            this.buildId = buildId
            this.vmSeqId = "1"
            this.taskId = taskId
            this.taskName = "CodeBuddy"
            this.executeCount = executeCount
            this.agentMode = AiInteractAgentMode.LOCAL.name
            this.presentationMode = AiInteractPresentationMode.FORM.name
            this.status = status.name
            this.currentRound = currentRound
            this.maxRounds = maxRounds
            this.waitTimeoutSec = 3600
            this.leaseSec = 90
            this.leaseExpiresAt = now.plusSeconds(90)
            this.approversJson = approversJson
            this.notifyChannels = "WEWORK"
            this.tokenHash = tokenHash
            this.creator = "greyson"
            this.createdTime = now
            this.updatedTime = now
        }
    }

    private fun cardRecord(
        id: String,
        sessionId: String,
        cardKey: String,
        roundNo: Int,
        status: AiInteractCardStatus = AiInteractCardStatus.PENDING,
        operator: String? = null
    ): TAiInteractCardRecord {
        val now = LocalDateTime.now()
        return TAiInteractCardRecord().apply {
            this.id = id
            this.sessionId = sessionId
            this.cardKey = cardKey
            this.roundNo = roundNo
            this.cardType = AiInteractCardType.CONFIRM.name
            this.riskLevel = AiInteractRiskLevel.LOW.name
            this.title = "确认操作"
            this.schemaJson = """{"allowRevise":true,"requireReasonOnReject":false}"""
            this.status = status.name
            this.operator = operator
            this.expireAt = now.plusMinutes(30)
            this.notifyStage = 0
            this.createdTime = now
            this.updatedTime = now
        }
    }
}
