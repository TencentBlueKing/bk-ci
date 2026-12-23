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

import com.tencent.devops.ai.constant.AiMessageCode
import com.tencent.devops.ai.constant.AiInteractAgentMode
import com.tencent.devops.ai.constant.AiInteractCardStatus
import com.tencent.devops.ai.constant.AiInteractCardType
import com.tencent.devops.ai.constant.AiInteractConstants
import com.tencent.devops.ai.constant.AiInteractDirection
import com.tencent.devops.ai.constant.AiInteractEventType
import com.tencent.devops.ai.constant.AiInteractPresentationMode
import com.tencent.devops.ai.constant.AiInteractRiskLevel
import com.tencent.devops.ai.constant.AiInteractSessionStatus
import com.tencent.devops.ai.dao.AiInteractCardDao
import com.tencent.devops.ai.dao.AiInteractEventDao
import com.tencent.devops.ai.dao.AiInteractSessionDao
import com.tencent.devops.ai.pojo.AiInteractAttachmentVO
import com.tencent.devops.ai.pojo.AiInteractCardSpec
import com.tencent.devops.ai.pojo.AiInteractCardSubmitReq
import com.tencent.devops.ai.pojo.AiInteractEventReportReq
import com.tencent.devops.ai.pojo.AiInteractSessionRegisterReq
import com.tencent.devops.ai.pojo.AiInteractSteerReq
import com.tencent.devops.ai.pojo.AiInteractStopReq
import com.tencent.devops.auth.api.service.ServiceProjectAuthResource
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.element.ElementAiGovernance
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.service.config.CommonConfig
import com.tencent.devops.model.ai.tables.TAiInteractCard
import com.tencent.devops.model.ai.tables.TAiInteractEvent
import com.tencent.devops.model.ai.tables.TAiInteractSession
import com.tencent.devops.model.ai.tables.records.TAiInteractCardRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractEventRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractSessionRecord
import com.tencent.devops.process.api.service.ServicePipelinePermissionResource
import com.tencent.devops.process.api.service.ServicePipelineTaskResource
import com.tencent.devops.process.engine.pojo.PipelineBuildTask
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import jakarta.servlet.http.HttpServletResponse
import org.jooq.Configuration
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.TransactionalCallable
import org.jooq.TransactionalRunnable
import org.jooq.impl.DSL
import org.jooq.impl.DefaultConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.time.LocalDateTime
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock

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
    private val pipelinePermission = mockk<ServicePipelinePermissionResource>()
    private val taskResource = mockk<ServicePipelineTaskResource>()
    private val commonConfig = mockk<CommonConfig>(relaxed = true).apply {
        every { devopsHostGateway } returns "https://devops-test.example.com"
    }
    private val attachmentService = mockk<AiInteractAttachmentService>(relaxed = true)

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
        every { dslContext.transactionResult(any<TransactionalCallable<Any>>()) } answers {
            firstArg<TransactionalCallable<Any>>().run(fakeTxConfig)
        }
        every { eventDao.maxSeq(any(), any()) } answers {
            seqCounter.get()
        }
        every {
            eventDao.append(any(), any(), any(), any(), any(), any(), any())
        } answers {
            val seq = arg<Long>(2)
            seqCounter.accumulateAndGet(seq, Math::max)
            1
        }
        every { client.get(ServiceProjectAuthResource::class) } returns projectAuth
        every { projectAuth.isProjectMember(any(), any()) } returns Result(true)
        every { client.get(ServicePipelinePermissionResource::class) } returns pipelinePermission
        every {
            pipelinePermission.checkPipelinePermission(any(), any(), any(), any())
        } returns Result(true)
        every { client.get(ServicePipelineTaskResource::class) } returns taskResource
        every {
            taskResource.getTaskBuildDetail(any(), any(), any(), any(), any())
        } returns Result(
            buildTaskWithGovernance(
                pipelineId = "p-1",
                taskName = "CodeBuddy",
                starter = "system",
                governance = null
            )
        )
        every { attachmentService.listBoundGrouped(any(), any()) } returns (
            emptyMap<String, List<AiInteractAttachmentVO>>() to emptyList()
        )

        service = AiInteractService(
            dslContext = dslContext,
            sessionDao = sessionDao,
            cardDao = cardDao,
            eventDao = eventDao,
            cardValidator = validator,
            streamHub = streamHub,
            redisOperation = redisOperation,
            client = client,
            commonConfig = commonConfig,
            attachmentService = attachmentService,
            notifier = mockk(relaxed = true)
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
                maxRounds = AiInteractConstants.DEFAULT_MAX_ROUNDS,
                waitTimeoutSec = AiInteractConstants.DEFAULT_WAIT_TIMEOUT_SEC,
                leaseSec = AiInteractConstants.DEFAULT_LEASE_SEC,
                leaseExpiresAt = any(),
                approversJson = null,
                notifyChannels = "WEWORK",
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
        every { sessionDao.getByIdForUpdate(any(), "s-1") } returns session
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
        every { sessionDao.getByIdForUpdate(any(), "s-1") } returns session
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
        assertEquals(AiMessageCode.INTERACT_CARD_ALREADY_RESOLVED, ex.errorCode)
    }

    @Test
    fun `should reject cards when maxRounds exceeded and reject unauthorized approver`() {
        val maxedSession = sessionRecord(sessionId = "s-max", currentRound = 3, maxRounds = 3)
        every { sessionDao.getById(any(), "s-max") } returns maxedSession
        every { sessionDao.getByIdForUpdate(any(), "s-max") } returns maxedSession

        val maxEx = assertThrows(ErrorCodeException::class.java) {
            service.reportEvent(
                sessionId = "s-max",
                expectedBuildId = "b-1",
                expectedVmSeqId = "1",
                expectedCiTaskId = "e-1",
                expectedNodeTaskId = "e-1",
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
        assertEquals(AiMessageCode.INTERACT_NO_PERMISSION, authEx.errorCode)
    }

    @Test
    fun `should close active local session immediately when build finishes`() {
        val activeSession = sessionRecord(
            sessionId = "s-build-end",
            buildId = "b-finish",
            taskId = "e-finish"
        )
        every { sessionDao.listActiveByBuild(any(), "b-finish") } returns
            realDsl.newResult(TAiInteractSession.T_AI_INTERACT_SESSION).apply { add(activeSession) }
        every { sessionDao.getByIdForUpdate(any(), "s-build-end") } returns activeSession
        every {
            sessionDao.updateStatus(any(), "s-build-end", AiInteractSessionStatus.CANCELED, any(), any())
        } returns 1

        val closed = service.handleBuildFinished("b-finish", "CANCELED")
        assertEquals(1, closed)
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
        approversJson: String? = null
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
            this.creator = "greyson"
            this.createdTime = now
            this.updatedTime = now
        }
    }

    @Test
    fun `register session should enforce authoritative Element aiGovernance over untrusted SDK params`() {
        val taskResource = mockk<ServicePipelineTaskResource>()
        every { client.get(ServicePipelineTaskResource::class) } returns taskResource
        every {
            taskResource.getTaskBuildDetail("proj1", "b-gov-1", "e-gov-1", null, 1)
        } returns Result(
            buildTaskWithGovernance(
                pipelineId = "p-from-process",
                taskName = "Cursor AI Step",
                starter = "alice",
                governance = ElementAiGovernance(
                    enable = true,
                    reviewUsers = listOf("bob, charlie"),
                    notifyChannels = listOf("WEWORK", "EMAIL"),
                    maxRounds = 4,
                    roundTimeout = 1800,
                    autonomy = "balanced",
                    confirmHighRisk = true
                )
            )
        )
        every { sessionDao.getByBuildTaskExec(dslContext, "b-gov-1", "e-gov-1", 1) } returns null

        val resp = service.registerLocalSession(
            projectId = "proj1",
            buildId = "b-gov-1",
            vmSeqId = "1",
            ciTaskId = "e-gov-1",
            nodeTaskId = null,
            executeCount = 1,
            req = AiInteractSessionRegisterReq(
                maxRounds = 99,
                waitTimeoutSec = 99999,
                approvers = emptyList(),
                notifyChannels = listOf("VOICE")
            )
        )

        assertEquals(4, resp.maxRounds)
        assertEquals(1800, resp.waitTimeoutSec)
        assertEquals("balanced", resp.autonomy)
        assertEquals(true, resp.confirmHighRisk)
        assertTrue(resp.decisionUrl.contains("p-from-process"))
        verify(exactly = 1) {
            sessionDao.create(
                dslContext = dslContext,
                sessionId = resp.sessionId,
                projectId = "proj1",
                pipelineId = "p-from-process",
                buildId = "b-gov-1",
                vmSeqId = "1",
                taskId = "e-gov-1",
                taskName = "Cursor AI Step",
                executeCount = 1,
                agentMode = AiInteractAgentMode.LOCAL.name,
                presentationMode = AiInteractPresentationMode.FORM.name,
                maxRounds = 4,
                waitTimeoutSec = 1800,
                leaseSec = AiInteractConstants.DEFAULT_LEASE_SEC,
                leaseExpiresAt = any(),
                approversJson = """["bob","charlie"]""",
                notifyChannels = "WEWORK,EMAIL",
                creator = "alice"
            )
        }
    }

    @Test
    fun `register session should reject with 403 when Element aiGovernance enable is false`() {
        val taskResource = mockk<ServicePipelineTaskResource>()
        every { client.get(ServicePipelineTaskResource::class) } returns taskResource
        every {
            taskResource.getTaskBuildDetail("proj1", "b-gov-off", "e-gov-off", null, 1)
        } returns Result(
            buildTaskWithGovernance(
                pipelineId = "p-off",
                taskName = "Cursor Off",
                starter = "alice",
                governance = ElementAiGovernance(enable = false)
            )
        )

        val ex = assertThrows(ErrorCodeException::class.java) {
            service.registerLocalSession(
                projectId = "proj1",
                buildId = "b-gov-off",
                vmSeqId = "1",
                ciTaskId = "e-gov-off",
                nodeTaskId = null,
                executeCount = 1,
                req = AiInteractSessionRegisterReq()
            )
        }
        assertEquals(AiMessageCode.INTERACT_SESSION_INVALID_STATE, ex.errorCode)
    }

    @Test
    fun `should enforce PIPELINE_VIEW on all user read SSE and attachment APIs`() {
        val session = sessionRecord(
            sessionId = "s-view",
            projectId = "proj-rbac",
            pipelineId = "p-rbac",
            buildId = "b-rbac",
            taskId = "e-rbac",
            status = AiInteractSessionStatus.WAITING
        )
        val sessions = realDsl.newResult(TAiInteractSession.T_AI_INTERACT_SESSION).apply {
            add(session)
        }
        every { sessionDao.getById(any(), "s-view") } returns session
        every { sessionDao.getLatestByBuildTask(any(), "b-rbac", "e-rbac") } returns session
        every {
            sessionDao.listByBuildAndStatuses(
                any(),
                "b-rbac",
                listOf(AiInteractSessionStatus.WAITING.name)
            )
        } returns sessions
        every {
            pipelinePermission.checkPipelinePermission(
                userId = "outsider",
                projectId = "proj-rbac",
                pipelineId = "p-rbac",
                permission = AuthPermission.VIEW
            )
        } returns Result(false)

        val response = mockk<HttpServletResponse>(relaxed = true)
        listOf<() -> Any?>(
            { service.getBuildPending("outsider", "b-rbac") },
            { service.getTaskSession("outsider", "b-rbac", "e-rbac", null) },
            { service.getSession("outsider", "s-view") },
            { service.openUiStream("outsider", "b-rbac", "e-rbac", null, null) },
            { service.previewAttachment("outsider", "s-view", "att-1") },
            { service.streamAttachmentImage("outsider", "s-view", "att-1", response) },
            { service.downloadAttachment("outsider", "s-view", "att-1", response) }
        ).forEach { call ->
            val ex = assertThrows(ErrorCodeException::class.java) { call() }
            assertEquals(AiMessageCode.INTERACT_NO_PERMISSION, ex.errorCode)
        }

        // Cache hit: 7 calls for the same (user, project, pipeline, VIEW) should issue only 1 RPC
        verify(exactly = 1) {
            pipelinePermission.checkPipelinePermission(
                userId = "outsider",
                projectId = "proj-rbac",
                pipelineId = "p-rbac",
                permission = AuthPermission.VIEW
            )
        }
    }

    @Test
    fun `should enforce PIPELINE_EXECUTE or configured approvers with PIPELINE_VIEW on write APIs`() {
        val openSession = sessionRecord(
            sessionId = "s-open",
            projectId = "proj-w",
            pipelineId = "p-w",
            status = AiInteractSessionStatus.WAITING,
            approversJson = null
        )
        val approverSession = sessionRecord(
            sessionId = "s-approver",
            projectId = "proj-w",
            pipelineId = "p-w",
            status = AiInteractSessionStatus.WAITING,
            approversJson = """["approver1"]"""
        )
        every { sessionDao.getById(any(), "s-open") } returns openSession
        every { sessionDao.getByIdForUpdate(any(), "s-open") } returns openSession
        every { sessionDao.getById(any(), "s-approver") } returns approverSession
        every { sessionDao.getByIdForUpdate(any(), "s-approver") } returns approverSession
        every {
            sessionDao.updateStatus(any(), "s-approver", AiInteractSessionStatus.CANCELED, any(), any())
        } returns 1

        // viewerOnly has VIEW but lacks EXECUTE
        every {
            pipelinePermission.checkPipelinePermission("viewerOnly", "proj-w", "p-w", AuthPermission.VIEW)
        } returns Result(true)
        every {
            pipelinePermission.checkPipelinePermission("viewerOnly", "proj-w", "p-w", AuthPermission.EXECUTE)
        } returns Result(false)

        // approver1 has VIEW but lacks EXECUTE, and IS in approvers
        every {
            pipelinePermission.checkPipelinePermission("approver1", "proj-w", "p-w", AuthPermission.VIEW)
        } returns Result(true)
        every {
            pipelinePermission.checkPipelinePermission("approver1", "proj-w", "p-w", AuthPermission.EXECUTE)
        } returns Result(false)

        // approverNoView is in approvers but lacks VIEW
        val approverNoViewSession = sessionRecord(
            sessionId = "s-approver-nv",
            projectId = "proj-w",
            pipelineId = "p-w",
            status = AiInteractSessionStatus.WAITING,
            approversJson = """["approverNoView"]"""
        )
        every { sessionDao.getById(any(), "s-approver-nv") } returns approverNoViewSession
        every {
            pipelinePermission.checkPipelinePermission("approverNoView", "proj-w", "p-w", AuthPermission.VIEW)
        } returns Result(false)

        // 1. viewerOnly rejected on openSession write APIs (missing EXECUTE)
        assertEquals(
            AiMessageCode.INTERACT_NO_PERMISSION,
            assertThrows(ErrorCodeException::class.java) {
                service.steerSession("viewerOnly", "s-open", AiInteractSteerReq("hi"))
            }.errorCode
        )
        assertEquals(
            AiMessageCode.INTERACT_NO_PERMISSION,
            assertThrows(ErrorCodeException::class.java) {
                service.stopSession("viewerOnly", "s-open", AiInteractStopReq("stop"))
            }.errorCode
        )
        assertEquals(
            AiMessageCode.INTERACT_NO_PERMISSION,
            assertThrows(ErrorCodeException::class.java) {
                service.submitCard(
                    userId = "viewerOnly",
                    sessionId = "s-open",
                    cardKey = "c-1",
                    req = AiInteractCardSubmitReq(answer = mapOf("decision" to "APPROVE"))
                )
            }.errorCode
        )
        // Session detail reflects canOperate=false for viewerOnly on openSession
        assertFalse(service.getSession("viewerOnly", "s-open").canOperate)

        // 2. approver1 with VIEW (no EXECUTE) allowed on approverSession
        val steerSeq = service.steerSession("approver1", "s-approver", AiInteractSteerReq("go"))
        assertEquals(1L, steerSeq)
        assertTrue(service.stopSession("approver1", "s-approver", AiInteractStopReq("done")))

        // 3. approverNoView rejected because PIPELINE_VIEW is still required
        assertEquals(
            AiMessageCode.INTERACT_NO_PERMISSION,
            assertThrows(ErrorCodeException::class.java) {
                service.steerSession("approverNoView", "s-approver-nv", AiInteractSteerReq("hi"))
            }.errorCode
        )
    }

    @Test
    fun `loadStepGovernanceContext should retry once and fail closed on persistent process RPC error`() {
        val taskResource = mockk<ServicePipelineTaskResource>()
        every { client.get(ServicePipelineTaskResource::class) } returns taskResource
        every {
            taskResource.getTaskBuildDetail("proj1", "b-fail", "e-fail", null, 1)
        } throws RuntimeException("process timeout")

        val ex = assertThrows(ErrorCodeException::class.java) {
            service.registerLocalSession(
                projectId = "proj1",
                buildId = "b-fail",
                vmSeqId = "1",
                ciTaskId = "e-fail",
                nodeTaskId = null,
                executeCount = 1,
                req = AiInteractSessionRegisterReq(maxRounds = 50, approvers = listOf("attacker"))
            )
        }
        assertEquals(AiMessageCode.INTERACT_SESSION_INVALID_STATE, ex.errorCode)
        assertEquals(503, ex.statusCode)
        verify(exactly = 2) {
            taskResource.getTaskBuildDetail("proj1", "b-fail", "e-fail", null, 1)
        }
        verify(exactly = 0) {
            sessionDao.create(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any()
            )
        }

        // Transient failure on attempt 1, succeeds on attempt 2 with no aiGovernance configured
        every {
            taskResource.getTaskBuildDetail("proj1", "b-retry", "e-retry", null, 1)
        } throws RuntimeException("transient glitch") andThen Result(
            buildTaskWithGovernance(
                pipelineId = "p-retry",
                taskName = "Retry Step",
                starter = "alice",
                governance = null
            )
        )
        every { sessionDao.getByBuildTaskExec(dslContext, "b-retry", "e-retry", 1) } returns null

        val resp = service.registerLocalSession(
            projectId = "proj1",
            buildId = "b-retry",
            vmSeqId = "1",
            ciTaskId = "e-retry",
            nodeTaskId = null,
            executeCount = 1,
            req = AiInteractSessionRegisterReq(maxRounds = 5)
        )
        assertFalse(resp.resumed)
        assertEquals(5, resp.maxRounds)
        verify(exactly = 2) {
            taskResource.getTaskBuildDetail("proj1", "b-retry", "e-retry", null, 1)
        }
    }

    @Test
    fun `build APIs should validate taskId and vmSeqId ownership strictly`() {
        val session = sessionRecord(
            sessionId = "s-own",
            buildId = "b-own",
            taskId = "e-own"
        )
        every { sessionDao.getById(any(), "s-own") } returns session
        every { sessionDao.getByIdForUpdate(any(), "s-own") } returns session

        // Wrong taskId -> 403 INTERACT_NO_PERMISSION
        val wrongTaskEx = assertThrows(ErrorCodeException::class.java) {
            service.heartbeat(
                sessionId = "s-own",
                expectedBuildId = "b-own",
                expectedVmSeqId = "1",
                expectedCiTaskId = "e-other",
                expectedNodeTaskId = "e-other"
            )
        }
        assertEquals(AiMessageCode.INTERACT_NO_PERMISSION, wrongTaskEx.errorCode)

        // Missing taskId -> INTERACT_TASK_ID_REQUIRED
        val missingTaskEx = assertThrows(ErrorCodeException::class.java) {
            service.openAgentStream(
                sessionId = "s-own",
                expectedBuildId = "b-own",
                expectedVmSeqId = "1",
                expectedCiTaskId = null,
                expectedNodeTaskId = null,
                lastEventId = null
            )
        }
        assertEquals(AiMessageCode.INTERACT_TASK_ID_REQUIRED, missingTaskEx.errorCode)

        // Mismatched ciTaskId vs nodeTaskId -> 403 INTERACT_NO_PERMISSION
        val mismatchHeadersEx = assertThrows(ErrorCodeException::class.java) {
            service.reportEvent(
                sessionId = "s-own",
                expectedBuildId = "b-own",
                expectedVmSeqId = "1",
                expectedCiTaskId = "e-own",
                expectedNodeTaskId = "e-spoof",
                req = AiInteractEventReportReq(eventType = AiInteractEventType.PROGRESS, message = "hi")
            )
        }
        assertEquals(AiMessageCode.INTERACT_NO_PERMISSION, mismatchHeadersEx.errorCode)

        // Wrong vmSeqId -> 403 INTERACT_NO_PERMISSION
        val wrongVmEx = assertThrows(ErrorCodeException::class.java) {
            service.uploadAttachment(
                sessionId = "s-own",
                expectedBuildId = "b-own",
                expectedVmSeqId = "2",
                expectedCiTaskId = "e-own",
                expectedNodeTaskId = "e-own",
                fileName = "a.txt",
                kind = "TEXT",
                idempotencyKey = null,
                inputStream = ByteArrayInputStream("ok".toByteArray())
            )
        }
        assertEquals(AiMessageCode.INTERACT_NO_PERMISSION, wrongVmEx.errorCode)

        // Blank vmSeqId when session has non-blank vmSeqId -> 403 INTERACT_NO_PERMISSION
        val blankVmEx = assertThrows(ErrorCodeException::class.java) {
            service.heartbeat(
                sessionId = "s-own",
                expectedBuildId = "b-own",
                expectedVmSeqId = "",
                expectedCiTaskId = "e-own",
                expectedNodeTaskId = "e-own"
            )
        }
        assertEquals(AiMessageCode.INTERACT_NO_PERMISSION, blankVmEx.errorCode)

        // Matching buildId + taskId + vmSeqId -> succeeds
        val hb = service.heartbeat(
            sessionId = "s-own",
            expectedBuildId = "b-own",
            expectedVmSeqId = "1",
            expectedCiTaskId = "e-own",
            expectedNodeTaskId = "e-own"
        )
        assertTrue(hb.ok)
    }

    @Test
    fun `handleCardsEvent CAS failure should throw and not create orphan cards or events`() {
        val session = sessionRecord(
            sessionId = "s-cards-cas",
            buildId = "b-1",
            taskId = "e-1",
            status = AiInteractSessionStatus.RUNNING
        )
        every { sessionDao.getById(any(), "s-cards-cas") } returns session
        every { sessionDao.getByIdForUpdate(any(), "s-cards-cas") } returns session
        every { cardDao.countPendingBySession(any(), "s-cards-cas") } returns 0
        every {
            sessionDao.updateStatus(
                dslContext = any(),
                sessionId = "s-cards-cas",
                targetStatus = AiInteractSessionStatus.WAITING,
                expectedStatuses = listOf(AiInteractSessionStatus.RUNNING.name)
            )
        } returns 0

        val ex = assertThrows(ErrorCodeException::class.java) {
            service.reportEvent(
                sessionId = "s-cards-cas",
                expectedBuildId = "b-1",
                expectedVmSeqId = "1",
                expectedCiTaskId = "e-1",
                expectedNodeTaskId = "e-1",
                req = AiInteractEventReportReq(
                    eventType = AiInteractEventType.CARDS,
                    cards = listOf(
                        AiInteractCardSpec(
                            cardId = "c-1",
                            cardType = AiInteractCardType.CONFIRM,
                            title = "Confirm deploy"
                        )
                    )
                )
            )
        }
        assertEquals(AiMessageCode.INTERACT_SESSION_INVALID_STATE, ex.errorCode)
        verify(exactly = 0) {
            cardDao.create(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()
            )
        }
        verify(exactly = 0) {
            eventDao.append(any(), any(), any(), any(), any(), any(), any())
        }
        verify(exactly = 0) { streamHub.publishNotify(any(), any()) }
    }

    @Test
    fun `handleDoneEvent CAS failure should not overwrite terminal session or append done event`() {
        val session = sessionRecord(
            sessionId = "s-done-cas",
            buildId = "b-1",
            taskId = "e-1",
            status = AiInteractSessionStatus.RUNNING
        )
        every { sessionDao.getById(any(), "s-done-cas") } returns session
        every { sessionDao.getByIdForUpdate(any(), "s-done-cas") } returns session
        every {
            sessionDao.updateStatus(
                dslContext = any(),
                sessionId = "s-done-cas",
                targetStatus = AiInteractSessionStatus.SUCCEEDED,
                expectedStatuses = listOf(
                    AiInteractSessionStatus.RUNNING.name,
                    AiInteractSessionStatus.WAITING.name
                ),
                summary = "late done"
            )
        } returns 0

        val ex = assertThrows(ErrorCodeException::class.java) {
            service.reportEvent(
                sessionId = "s-done-cas",
                expectedBuildId = "b-1",
                expectedVmSeqId = "1",
                expectedCiTaskId = "e-1",
                expectedNodeTaskId = "e-1",
                req = AiInteractEventReportReq(
                    eventType = AiInteractEventType.DONE,
                    status = "SUCCEEDED",
                    summary = "late done"
                )
            )
        }
        assertEquals(AiMessageCode.INTERACT_SESSION_INVALID_STATE, ex.errorCode)
        verify(exactly = 0) {
            cardDao.invalidatePendingBySession(any(), any(), any())
        }
        verify(exactly = 0) {
            eventDao.append(any(), any(), any(), any(), any(), any(), any())
        }
        verify(exactly = 0) { streamHub.publishNotify(any(), any()) }
    }

    @Test
    fun `should serialize per-session sequence allocation under row lock so commits stay in order`() {
        val session = sessionRecord(
            sessionId = "s-serial",
            buildId = "b-1",
            taskId = "e-1",
            status = AiInteractSessionStatus.RUNNING
        )
        val rowLock = ReentrantLock()
        val committedSeqs = CopyOnWriteArrayList<Long>()
        val txAEnteredLock = CountDownLatch(1)
        val txBStarted = CountDownLatch(1)

        every { dslContext.transaction(any<TransactionalRunnable>()) } answers {
            val runnable = firstArg<TransactionalRunnable>()
            try {
                runnable.run(fakeTxConfig)
            } finally {
                if (rowLock.isHeldByCurrentThread) {
                    rowLock.unlock()
                }
            }
        }
        every { sessionDao.getById(any(), "s-serial") } returns session
        every { sessionDao.getByIdForUpdate(any(), "s-serial") } answers {
            rowLock.lock()
            session
        }
        every { eventDao.maxSeq(any(), "s-serial") } answers {
            committedSeqs.maxOrNull() ?: 0L
        }
        every {
            eventDao.append(any(), "s-serial", any(), any(), any(), any(), any())
        } answers {
            val seq = arg<Long>(2)
            val eventType = arg<String>(4)
            if (eventType == AiInteractEventType.PROGRESS) {
                txAEnteredLock.countDown()
                // Hold row lock while Tx B attempts to start; simulates slow Tx A before commit
                txBStarted.await(2, TimeUnit.SECONDS)
                Thread.sleep(30)
            }
            committedSeqs.add(seq)
            1
        }

        val executor = Executors.newFixedThreadPool(2)
        try {
            val futureA = executor.submit<Long> {
                service.reportEvent(
                    sessionId = "s-serial",
                    expectedBuildId = "b-1",
                    expectedVmSeqId = "1",
                    expectedCiTaskId = "e-1",
                    expectedNodeTaskId = "e-1",
                    req = AiInteractEventReportReq(
                        eventType = AiInteractEventType.PROGRESS,
                        message = "slow-tx-a"
                    )
                ).seq
            }
            assertTrue(txAEnteredLock.await(2, TimeUnit.SECONDS))
            val futureB = executor.submit<Long> {
                txBStarted.countDown()
                service.steerSession(
                    userId = "greyson",
                    sessionId = "s-serial",
                    req = AiInteractSteerReq("fast-tx-b")
                )
            }
            val seqA = futureA.get(5, TimeUnit.SECONDS)
            val seqB = futureB.get(5, TimeUnit.SECONDS)

            assertEquals(1L, seqA)
            assertEquals(2L, seqB)
            // Commit order strictly equals seq order: no MVCC gap for SEQ > lastSentSeq poller
            assertEquals(listOf(1L, 2L), committedSeqs.toList())
        } finally {
            executor.shutdownNow()
        }

        verifyOrder {
            sessionDao.getByIdForUpdate(any(), "s-serial")
            eventDao.maxSeq(any(), "s-serial")
            eventDao.append(any(), "s-serial", 1L, any(), any(), any(), any())
        }
    }

    @Test
    fun `permission RPC failure should return 503 and not cache while genuine denial returns 403`() {
        val session = sessionRecord(
            sessionId = "s-perm-503",
            projectId = "proj-p",
            pipelineId = "p-503",
            buildId = "b-503",
            taskId = "e-503",
            status = AiInteractSessionStatus.WAITING
        )
        every { sessionDao.getById(any(), "s-perm-503") } returns session
        every { sessionDao.getLatestByBuildTask(any(), "b-503", "e-503") } returns session

        // 1. Downstream RPC throws exception -> 503, not cached; recovery on next call succeeds
        every {
            pipelinePermission.checkPipelinePermission("u-exc", "proj-p", "p-503", AuthPermission.VIEW)
        } throws RuntimeException("auth service timeout") andThen Result(true)

        val excErr = assertThrows(ErrorCodeException::class.java) {
            service.openUiStream("u-exc", "b-503", "e-503", null, null)
        }
        assertEquals(503, excErr.statusCode)

        val detailAfterRecovery = service.getSession("u-exc", "s-perm-503")
        assertEquals("s-perm-503", detailAfterRecovery.sessionId)
        verify(exactly = 2) {
            pipelinePermission.checkPipelinePermission("u-exc", "proj-p", "p-503", AuthPermission.VIEW)
        }

        // 2. Non-zero RPC error Result -> 503, not cached
        every {
            pipelinePermission.checkPipelinePermission("u-err", "proj-p", "p-503", AuthPermission.VIEW)
        } returnsMany listOf(
            Result(status = 500, message = "auth db unavailable", data = null),
            Result(true)
        )

        val rpcErr = assertThrows(ErrorCodeException::class.java) {
            service.getSession("u-err", "s-perm-503")
        }
        assertEquals(503, rpcErr.statusCode)
        assertEquals("s-perm-503", service.getSession("u-err", "s-perm-503").sessionId)
        verify(exactly = 2) {
            pipelinePermission.checkPipelinePermission("u-err", "proj-p", "p-503", AuthPermission.VIEW)
        }

        // 3. Genuine permission denial (data == false) -> 403 INTERACT_NO_PERMISSION
        every {
            pipelinePermission.checkPipelinePermission("u-deny", "proj-p", "p-503", AuthPermission.VIEW)
        } returns Result(false)

        val denyErr = assertThrows(ErrorCodeException::class.java) {
            service.getSession("u-deny", "s-perm-503")
        }
        assertEquals(403, denyErr.statusCode)
        assertEquals(AiMessageCode.INTERACT_NO_PERMISSION, denyErr.errorCode)
    }

    @Test
    fun `register session should fail closed when getTaskBuildDetail returns null or blank pipelineId`() {
        every {
            taskResource.getTaskBuildDetail("proj1", "b-missing", "e-missing", null, 1)
        } returns Result(null)

        val notFoundEx = assertThrows(ErrorCodeException::class.java) {
            service.registerLocalSession(
                projectId = "proj1",
                buildId = "b-missing",
                vmSeqId = "1",
                ciTaskId = "e-missing",
                nodeTaskId = null,
                executeCount = 1,
                req = AiInteractSessionRegisterReq(
                    pipelineId = "p-untrusted",
                    approvers = listOf("attacker")
                )
            )
        }
        assertEquals(404, notFoundEx.statusCode)
        assertEquals(AiMessageCode.INTERACT_SESSION_NOT_FOUND, notFoundEx.errorCode)

        every {
            taskResource.getTaskBuildDetail("proj1", "b-blank-pipe", "e-blank-pipe", null, 1)
        } returns Result(
            buildTaskWithGovernance(
                pipelineId = "   ",
                taskName = "No Pipeline Step",
                starter = "alice",
                governance = null
            )
        )

        val blankPipeEx = assertThrows(ErrorCodeException::class.java) {
            service.registerLocalSession(
                projectId = "proj1",
                buildId = "b-blank-pipe",
                vmSeqId = "1",
                ciTaskId = "e-blank-pipe",
                nodeTaskId = null,
                executeCount = 1,
                req = AiInteractSessionRegisterReq(
                    pipelineId = "p-untrusted",
                    approvers = listOf("attacker")
                )
            )
        }
        assertEquals(403, blankPipeEx.statusCode)
        assertEquals(AiMessageCode.INTERACT_NO_PERMISSION, blankPipeEx.errorCode)

        verify(exactly = 0) {
            sessionDao.create(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any()
            )
        }
    }

    @Test
    fun `hasPipelinePermission should fail closed on blank pipelineId without calling isProjectMember`() {
        val blankPipeSession = sessionRecord(
            sessionId = "s-blank-pipe",
            projectId = "proj-p",
            pipelineId = "   ",
            status = AiInteractSessionStatus.WAITING
        )
        every { sessionDao.getById(any(), "s-blank-pipe") } returns blankPipeSession

        val ex = assertThrows(ErrorCodeException::class.java) {
            service.getSession("projectMember", "s-blank-pipe")
        }
        assertEquals(403, ex.statusCode)
        assertEquals(AiMessageCode.INTERACT_NO_PERMISSION, ex.errorCode)
        verify(exactly = 0) { projectAuth.isProjectMember(any(), any()) }
        verify(exactly = 0) {
            pipelinePermission.checkPipelinePermission(any(), any(), any(), any())
        }
    }

    @Test
    fun `terminateSession should skip lease reap when locked lease was concurrently renewed`() {
        val now = LocalDateTime.now()
        val staleScanSession = sessionRecord(
            sessionId = "s-lease-renewed",
            status = AiInteractSessionStatus.RUNNING
        ).apply {
            leaseExpiresAt = now.minusSeconds(10)
        }
        val renewedLockedSession = sessionRecord(
            sessionId = "s-lease-renewed",
            status = AiInteractSessionStatus.RUNNING
        ).apply {
            leaseExpiresAt = now.plusSeconds(80)
        }
        every { sessionDao.getByIdForUpdate(any(), "s-lease-renewed") } returns renewedLockedSession

        val terminatedRenewed = service.terminateSession(
            session = staleScanSession,
            targetStatus = AiInteractSessionStatus.LEASE_EXPIRED,
            cardStatus = AiInteractCardStatus.EXPIRED,
            eventType = AiInteractEventType.LEASE_EXPIRED,
            reason = "Agent heartbeat lease expired (90s)",
            requireLeaseExpiredBefore = now
        )
        assertFalse(terminatedRenewed)
        verify(exactly = 0) {
            sessionDao.updateStatus(any(), "s-lease-renewed", any(), any(), any())
        }
        verify(exactly = 0) {
            cardDao.invalidatePendingBySession(any(), "s-lease-renewed", any())
        }
        verify(exactly = 0) {
            eventDao.append(any(), "s-lease-renewed", any(), any(), any(), any(), any())
        }
        verify(exactly = 0) { streamHub.publishNotify("s-lease-renewed", any()) }

        // 租约仍过期的会话应正常回收
        val stillExpiredSession = sessionRecord(
            sessionId = "s-lease-expired",
            status = AiInteractSessionStatus.RUNNING
        ).apply {
            leaseExpiresAt = now.minusSeconds(5)
        }
        every { sessionDao.getByIdForUpdate(any(), "s-lease-expired") } returns stillExpiredSession
        every {
            sessionDao.updateStatus(
                dslContext = any(),
                sessionId = "s-lease-expired",
                targetStatus = AiInteractSessionStatus.LEASE_EXPIRED,
                expectedStatuses = any(),
                summary = any()
            )
        } returns 1

        val terminatedExpired = service.terminateSession(
            session = stillExpiredSession,
            targetStatus = AiInteractSessionStatus.LEASE_EXPIRED,
            cardStatus = AiInteractCardStatus.EXPIRED,
            eventType = AiInteractEventType.LEASE_EXPIRED,
            reason = "Agent heartbeat lease expired (90s)",
            requireLeaseExpiredBefore = now
        )
        assertTrue(terminatedExpired)
        verify(exactly = 1) {
            cardDao.invalidatePendingBySession(any(), "s-lease-expired", AiInteractCardStatus.EXPIRED)
        }
        verify(exactly = 1) { streamHub.publishNotify("s-lease-expired", 1L) }
    }

    @Test
    fun `getSession should read session cards attachments and events inside one consistent transaction`() {
        val outerSession = sessionRecord(
            sessionId = "s-snap",
            status = AiInteractSessionStatus.RUNNING,
            currentRound = 0
        )
        val snapshotSession = sessionRecord(
            sessionId = "s-snap",
            status = AiInteractSessionStatus.WAITING,
            currentRound = 1
        )
        val txCard = cardRecord(
            id = "c-snap-1",
            sessionId = "s-snap",
            cardKey = "card-r1-1",
            roundNo = 1
        )
        val txEvent = TAiInteractEventRecord().apply {
            this.sessionId = "s-snap"
            this.seq = 2L
            this.direction = AiInteractDirection.UP.name
            this.eventType = AiInteractEventType.CARDS
            this.payloadJson = """{"roundNo":1}"""
            this.createdTime = LocalDateTime.now()
        }
        val usedDsls = mutableListOf<DSLContext>()
        every { sessionDao.getById(dslContext, "s-snap") } returns outerSession
        every { sessionDao.getById(neq(dslContext), "s-snap") } answers {
            usedDsls.add(firstArg())
            snapshotSession
        }
        every { attachmentService.listBoundGrouped("s-snap", neq(dslContext)) } answers {
            usedDsls.add(secondArg())
            emptyMap<String, List<AiInteractAttachmentVO>>() to emptyList()
        }
        every { cardDao.listBySession(neq(dslContext), "s-snap") } answers {
            usedDsls.add(firstArg())
            realDsl.newResult(TAiInteractCard.T_AI_INTERACT_CARD).apply { add(txCard) }
        }
        every { eventDao.listBySession(neq(dslContext), "s-snap") } answers {
            usedDsls.add(firstArg())
            realDsl.newResult(TAiInteractEvent.T_AI_INTERACT_EVENT).apply { add(txEvent) }
        }

        val detail = service.getSession("viewer", "s-snap")

        assertEquals(AiInteractSessionStatus.WAITING, detail.status)
        assertEquals(1, detail.currentRound)
        assertEquals(1, detail.cards.size)
        assertEquals(1, detail.events.size)
        assertEquals(2L, detail.events.first().seq)
        assertEquals(4, usedDsls.size)
        assertTrue(usedDsls.all { it !== dslContext })
        verify(exactly = 1) {
            dslContext.transactionResult(any<TransactionalCallable<Any>>())
        }
        verify(exactly = 0) { cardDao.listBySession(dslContext, "s-snap") }
        verify(exactly = 0) { eventDao.listBySession(dslContext, "s-snap") }
    }

    private fun buildTaskWithGovernance(
        pipelineId: String,
        taskName: String,
        starter: String,
        governance: ElementAiGovernance?
    ): PipelineBuildTask {
        val params = mutableMapOf<String, Any>()
        if (governance != null) {
            params[Element::aiGovernance.name] = governance
        }
        return PipelineBuildTask(
            projectId = "proj1",
            pipelineId = pipelineId,
            buildId = "b-1",
            stageId = "stage-1",
            containerId = "1",
            containerHashId = "c-1",
            containerType = "vmBuild",
            taskSeq = 1,
            taskId = "e-1",
            taskName = taskName,
            taskType = "marketBuild",
            taskAtom = "marketBuild",
            status = BuildStatus.RUNNING,
            taskParams = params,
            additionalOptions = null,
            executeCount = 1,
            starter = starter,
            approver = null,
            subProjectId = null,
            subBuildId = null
        )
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
