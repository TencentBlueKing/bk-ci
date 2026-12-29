package com.tencent.devops.dispatch

import com.tencent.devops.common.api.pojo.Error
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.dispatch.sdk.service.DispatchService
import com.tencent.devops.common.dispatch.sdk.service.JobQuotaService
import com.tencent.devops.common.event.dispatcher.SampleEventDispatcher
import com.tencent.devops.common.event.pojo.pipeline.PipelineBuildStatusBroadCastEvent
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentDockerInfoDispatch
import com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentEnvDispatchType
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.dispatch.dao.DockerStartupDao
import com.tencent.devops.dispatch.dao.TPAQueueDao
import com.tencent.devops.dispatch.dao.ThirdPartyAgentBuildDao
import com.tencent.devops.dispatch.exception.StaleDockerAssignment
import com.tencent.devops.dispatch.pojo.AgentStartMonitor
import com.tencent.devops.dispatch.pojo.DockerWorkerRequest
import com.tencent.devops.dispatch.pojo.TPAMonitorEvent
import com.tencent.devops.dispatch.pojo.enums.PipelineTaskStatus
import com.tencent.devops.dispatch.pojo.ThirdPartyAgentDispatchData
import com.tencent.devops.dispatch.pojo.ThirdPartyAgentDispatchDataSqlJson
import com.tencent.devops.dispatch.pojo.ThirdPartyAgentSqlQueueType
import com.tencent.devops.dispatch.pojo.thirdpartyagent.DockerWorkerIdentity
import com.tencent.devops.dispatch.pojo.thirdpartyagent.ThirdPartyBuildWithStatus
import com.tencent.devops.dispatch.service.DockerStartupService
import com.tencent.devops.dispatch.service.DockerStartupTimeoutService
import com.tencent.devops.dispatch.service.ThirdPartyAgentMonitorService
import com.tencent.devops.dispatch.service.ThirdPartyAgentService
import com.tencent.devops.dispatch.service.AgentReassignmentService
import com.tencent.devops.dispatch.service.ThirdPartyDispatchService
import com.tencent.devops.dispatch.utils.TPACommonUtil
import com.tencent.devops.environment.api.thirdpartyagent.ServiceThirdPartyAgentResource
import com.tencent.devops.environment.pojo.thirdpartyagent.ThirdPartyAgent
import com.tencent.devops.model.dispatch.tables.TDispatchDockerStartup.T_DISPATCH_DOCKER_STARTUP as STARTUP
import com.tencent.devops.model.dispatch.tables.TDispatchThirdpartyAgentBuild.T_DISPATCH_THIRDPARTY_AGENT_BUILD as BUILD
import com.tencent.devops.process.api.service.ServiceBuildResource
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import java.time.LocalDateTime
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.cloud.stream.function.StreamBridge
import org.springframework.messaging.Message
import org.springframework.jdbc.datasource.DriverManagerDataSource

// 指向独立测试库，使用项目 DDL 和与 jOOQ 生成相同的 mysqlUser/mysqlPasswd。
@EnabledIfEnvironmentVariable(named = "BKCI_TEST_DISPATCH_MYSQL", matches = ".+")
class DockerStartupMySqlTest {
    private val dsl = DSL.using(
        DriverManagerDataSource(
            System.getenv("BKCI_TEST_DISPATCH_MYSQL"), System.getenv("mysqlUser"), System.getenv("mysqlPasswd")
        ),
        SQLDialect.MYSQL
    )
    private val job = dockerJob()
    private val dao = ThirdPartyAgentBuildDao()
    private val queueDao = TPAQueueDao()
    private val dispatch = mockk<DispatchService>(relaxed = true)
    private val common = mockk<TPACommonUtil>(relaxed = true)
    private val bridge = mockk<StreamBridge>()
    private val selector = mockk<ThirdPartyDispatchService>()
    private val events = mutableListOf<TPAMonitorEvent>()
    private val process = mockk<ServiceBuildResource>()
    private val client = mockk<Client>()
    private val quota = mockk<JobQuotaService>(relaxed = true)
    private val retry = AgentReassignmentService(dsl, DockerStartupDao(), dispatch, client, bridge, common, quota)
    private val timeouts = DockerStartupTimeoutService(mockk<RedisOperation> {
        val settings = mutableMapOf<String, String>()
        every { hset(any(), any(), any()) } answers { settings[secondArg()] = thirdArg() }
        every { hget(any(), any()) } answers { settings[secondArg<String>()] }
    })
    private val service = DockerStartupService(
        dsl, DockerStartupDao(), dao, retry, dispatch, mockk(relaxed = true), client, mockk(), timeouts
    )

    init {
        mockkObject(I18nUtil)
        every { I18nUtil.getDefaultLocaleLanguage() } returns "zh_CN"
        every { I18nUtil.getCodeLanMessage(any(), any(), any(), any(), any(), any()) } answers { firstArg() }
        every { bridge.send(any<String>(), any<Any>()) } answers {
            events.add(secondArg<Message<*>>().payload as TPAMonitorEvent)
            true
        }
        every { dispatch.checkRunning(any(), any(), any(), any(), any(), any()) } returns true
        every { client.get(ServiceBuildResource::class) } returns process
        every { process.workerBuildFinish(any(), any(), any(), any(), any(), any(), any(), any()) } returns
            Result(Pair(null, false))
    }

    private val broadcasts = mockk<SampleEventDispatcher>(relaxed = true)

    private fun agents() = ThirdPartyAgentService(
        dsl, mockk(relaxed = true), client, mockk(), dao, mockk(), mockk(), common, broadcasts, service
    )

    private fun enqueue(agent: String, data: ThirdPartyAgentDispatchData) {
        val host = mockk<ThirdPartyAgent> {
            every { agentId } returns agent
            every { ip } returns "127.0.0.1"
            every { nodeId } returns HashUtil.encodeLongId(1L)
            every { dockerConfig } returns null
        }
        agents().queueBuild(host, data, envId = 42L)
    }

    private fun bind(agent: String, data: ThirdPartyAgentDispatchData = job): DockerWorkerRequest {
        enqueue(agent, data)
        val record = current()
        assertTrue(dao.claimQueueBuild(dsl, record.id, agent))
        val id = JsonUtil.to(record.dockerInfo.data(), ThirdPartyAgentDockerInfoDispatch::class.java).agentId
        return DockerWorkerRequest(job.buildId, "1", 1, id)
    }

    private fun current() = requireNotNull(dao.get(dsl, job.buildId, "1", 1))

    private fun retries() = dsl.selectFrom(STARTUP)
        .where(STARTUP.BUILD_ID.eq(job.buildId)).and(STARTUP.PHASE.eq(DockerStartupDao.REASSIGNING))
        .fetch { row ->
            ThirdPartyAgentDispatchData(
                row.projectId, "pipe", row.buildId, row.vmSeqId,
                JsonUtil.to(row.request.data(), ThirdPartyAgentDispatchDataSqlJson::class.java)
            )
        }

    private fun failure(worker: DockerWorkerRequest, code: Int = 2128055) = ThirdPartyBuildWithStatus(
        "p", job.buildId, "1", "", "pipe", false, "failed",
        Error("SYSTEM", "failed", code), 1, DockerWorkerIdentity(worker.attemptId)
    )

    @AfterEach
    fun cleanup() {
        unmockkObject(I18nUtil)
        queueDao.deleteByBuild(dsl, job.buildId, "1")
        dsl.deleteFrom(BUILD).where(BUILD.BUILD_ID.eq(job.buildId)).execute()
        dsl.deleteFrom(STARTUP).where(STARTUP.BUILD_ID.eq(job.buildId)).execute()
    }

    private fun job(docker: Boolean) = if (docker) job else job.copy(
        dispatchType = (job.dispatchType as ThirdPartyAgentEnvDispatchType).copy(dockerInfo = null)
    )

    private fun waiting(seconds: Long) {
        // UPDATED_TIME 是 DATETIME(0)，预先去掉亚秒，防止 MySQL 进位导致 180 秒变为 179 秒。
        dsl.update(BUILD).set(BUILD.UPDATED_TIME, LocalDateTime.now().withNano(0).minusSeconds(seconds))
            .where(BUILD.BUILD_ID.eq(job.buildId)).execute()
    }

    private fun monitor() = ThirdPartyAgentMonitorService(
        mockk(), client, mockk(), dsl, mockk(relaxed = true), dao, service
    )

    private fun event(agent: String) = TPAMonitorEvent(
        20000, 60, "p", "pipe", "u", job.buildId, "1", null, 1, null, agent
    )

    @Test
    fun unclaimedJobMovesAtThreeMinutesAndOnlyOnce() {
        enqueue("A", job)
        val monitor = monitor()
        waiting(170)
        monitor.tryRollBackQueueMonitor(AgentStartMonitor("p", "pipe", "u", job.buildId, "1", null, 1, null))
        assertTrue(retries().isEmpty())
        waiting(180)
        assertFalse(monitor.monitor(event("A")))
        val next = retries().single()
        verify(exactly = 1) { common.logI18n(any(), "bkAgentClaimTimeout", arrayOf("A", "3"), "") }
        assertEquals(setOf("A"), next.ignoreEnvAgentIds)
        assertTrue(next.dispatchType.dockerInfo != null)
        val id = current().id
        assertFalse(dao.claimQueueBuild(dsl, id, "A"))
        enqueue("B", next)
        assertFalse(dao.claimQueueBuild(dsl, id, "A"))
        assertEquals(PipelineTaskStatus.QUEUE.status, current().status)
        monitor.tryRollBackQueueMonitor(AgentStartMonitor("p", "pipe", "u", job.buildId, "1", null, 1, null))
        assertEquals(PipelineTaskStatus.QUEUE.status, current().status)
        waiting(180)
        assertFalse(monitor.monitor(event("A")))
        assertEquals(PipelineTaskStatus.QUEUE.status, current().status)
        dsl.update(BUILD).set(BUILD.CREATED_TIME, LocalDateTime.now().minusHours(2))
            .set(BUILD.UPDATED_TIME, BUILD.UPDATED_TIME).where(BUILD.BUILD_ID.eq(job.buildId)).execute()
        assertFalse(monitor.monitor(event("B").copy(reassigned = true)))
        assertFalse(dao.claimQueueBuild(dsl, id, "B"))
        assertEquals(1, events.size)
        verify(exactly = 1) { process.workerBuildFinish("p", "pipe", job.buildId, "1", any(), 1, false, any()) }
    }

    @Test
    fun projectTimeoutCoversBothClaimMonitorsAndReplacementWorker() {
        timeouts.update("p", 5)
        enqueue("A", job)
        val monitor = monitor()
        val poll = AgentStartMonitor("p", "pipe", "u", job.buildId, "1", null, 1, null)
        waiting(240)
        monitor.tryRollBackQueueMonitor(poll)
        assertTrue(monitor.monitor(event("A")))
        assertTrue(retries().isEmpty())
        waiting(300)
        assertFalse(monitor.monitor(event("A")))
        verify(exactly = 1) { common.logI18n(any(), "bkAgentClaimTimeout", arrayOf("A", "5"), "") }
        val replacement = bind("B", retries().single())
        waiting(240)
        monitor.tryRollBackQueueMonitor(poll)
        verify(exactly = 0) { process.workerBuildFinish(any(), any(), any(), any(), any(), any(), any(), any()) }
        waiting(301)
        monitor.tryRollBackQueueMonitor(poll)
        assertFalse(service.confirm(replacement))
        assertEquals(1, events.size)
        verify(exactly = 1) { process.workerBuildFinish("p", "pipe", job.buildId, "1", any(), 1, false, any()) }
    }

    @Test
    fun workerTimeoutRefreshAffectsPendingJobsAndRejectsLateWorkers() {
        timeouts.update("p", 15)
        val worker = bind("A")
        val monitor = monitor()
        val poll = AgentStartMonitor("p", "pipe", "u", job.buildId, "1", null, 1, null)
        waiting(660)
        monitor.tryRollBackQueueMonitor(poll)
        assertTrue(retries().isEmpty())
        assertEquals(PipelineTaskStatus.RUNNING.status, current().status)
        timeouts.update("p", 3)
        waiting(170)
        monitor.tryRollBackQueueMonitor(poll)
        assertTrue(retries().isEmpty())
        waiting(181)
        monitor.tryRollBackQueueMonitor(poll)
        assertFalse(service.confirm(worker))
        assertEquals(1, retries().size)
        verify(exactly = 1) { common.logI18n(any(), "bkWorkerStartTimeout", arrayOf("A", "3"), "") }
    }

    @Test
    fun projectTimeoutDoesNotChangeLegacyDockerRollback() {
        timeouts.update("p", 3)
        enqueue("A", job.copy(dockerStartupAllowed = false))
        assertTrue(dao.claimQueueBuild(dsl, current().id, "A"))
        val monitor = monitor()
        val poll = AgentStartMonitor("p", "pipe", "u", job.buildId, "1", null, 1, null)
        waiting(240)
        monitor.tryRollBackQueueMonitor(poll)
        assertEquals(PipelineTaskStatus.RUNNING.status, current().status)
        timeouts.update("p", 15)
        waiting(601)
        monitor.tryRollBackQueueMonitor(poll)
        assertEquals(PipelineTaskStatus.QUEUE.status, current().status)
        assertTrue(retries().isEmpty())
    }

    @Test
    fun lostAgentDoesNotStopTheClaimTimer() {
        val environment = mockk<ServiceThirdPartyAgentResource>()
        every { client.get(ServiceThirdPartyAgentResource::class) } returns environment
        every { environment.getAgentDetail("u", "p", "A") } throws IllegalStateException("offline")
        enqueue("A", job)
        waiting(170)
        assertTrue(monitor().monitor(event("A")))
        waiting(180)
        assertFalse(monitor().monitor(event("A")))
        assertEquals(1, retries().size)
        verify(exactly = 1) { environment.getAgentDetail("u", "p", "A") }
    }

    @Test
    fun aClaimWinningDuringTimeoutGetsItsOwnStartupWindow() {
        enqueue("A", job)
        waiting(181)
        val queued = current()
        assertTrue(dao.claimQueueBuild(dsl, queued.id, "A"))
        val event = AgentStartMonitor("p", "pipe", "u", job.buildId, "1", null, 1, null)
        monitor().tryRollBackQueue(event, queued)
        assertTrue(retries().isEmpty())
        assertEquals(PipelineTaskStatus.RUNNING.status, current().status)
        monitor().tryRollBackQueueMonitor(event)
        assertTrue(retries().isEmpty())
    }

    @Test
    fun physicalJobReturnedToOriginalAgentIsNotANewUnclaimedAssignment() {
        enqueue("A", job(docker = false))
        val id = current().id
        assertTrue(dao.claimQueueBuild(dsl, id, "A"))
        assertFalse(service.timeout(current()))
        dao.updateStatus(dsl, id, PipelineTaskStatus.QUEUE, null)
        waiting(181)
        monitor().tryRollBackQueueMonitor(AgentStartMonitor("p", "pipe", "u", job.buildId, "1", null, 1, null))
        assertTrue(retries().isEmpty())
        assertTrue(dao.claimQueueBuild(dsl, id, "A"))
    }

    @Test
    fun staleQueueTimeoutCannotWithdrawANewerQueueEntryOnSameAgent() {
        enqueue("A", job)
        waiting(181)
        val stale = current()
        dao.updateStatus(dsl, stale.id, PipelineTaskStatus.QUEUE, null)
        service.timeout(stale)
        assertTrue(retries().isEmpty())
        assertTrue(dao.claimQueueBuild(dsl, stale.id, "A"))
    }

    @RepeatedTest(10)
    fun claimAndTimeoutAreMutuallyExclusive() {
        enqueue("A", job)
        waiting(181)
        val record = current()
        val barrier = CyclicBarrier(2)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val claim = pool.submit<Boolean> { barrier.await(); dao.claimQueueBuild(dsl, record.id, "A") }
            val expiry = pool.submit<Boolean> { barrier.await(); service.timeout(record) }
            expiry.get(10, TimeUnit.SECONDS)
            val claimed = claim.get(10, TimeUnit.SECONDS)
            assertEquals(if (claimed) 0 else 1, retries().size)
            assertEquals(claimed, current().status == PipelineTaskStatus.RUNNING.status)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun replacementKeepsEnvironmentAndRejectsAllLateRequests() {
        val old = bind("A")
        val record = current()
        assertThrows(StaleDockerAssignment::class.java) { bind("C") }
        assertTrue(service.timeout(record))
        assertTrue(service.timeout(record))
        assertFalse(service.acceptFinish(record, "A", failure(old)))
        val next = retries().single()
        assertEquals(setOf("A"), next.ignoreEnvAgentIds)
        assertEquals("shared@" + HashUtil.encodeLongId(42L), next.genEnvWithProject())
        assertEquals("", next.secretKey)
        assertEquals(job.allNodeConcurrency, next.allNodeConcurrency)
        assertThrows(StaleDockerAssignment::class.java) { bind("A", next) }
        val worker = bind("B", next)
        assertNotEquals(old.attemptId, worker.attemptId)
        assertThrows(StaleDockerAssignment::class.java) { bind("C", next) }
        assertFalse(service.confirm(old))
        assertFalse(service.acceptFinish(record, "A", failure(old)))
        assertFalse(service.acceptFinish(current(), "A", failure(old)))
        assertFalse(service.confirm(worker.copy(executeCount = 2)))
        assertTrue(service.confirm(worker))
        assertTrue(service.confirm(worker))
        assertTrue(service.timeout(current()))
        service.close(current())
        assertFalse(service.confirm(worker))
    }

    @Test
    fun startupErrorReassignsOnlyOnceAndSecondTimeoutEndsJob() {
        val worker = bind("A")
        assertFalse(service.acceptFinish(current(), "A", failure(worker)))
        val next = bind("B", retries().single())
        service.timeout(current())
        service.timeout(current())
        assertFalse(service.confirm(next))
        verify(exactly = 1) { process.workerBuildFinish("p", "pipe", job.buildId, "1", any(), 1, false, any()) }
        assertEquals(1, events.size)
    }

    @ParameterizedTest
    @ValueSource(ints = [2128050, 2128051, 2128053, 2128060])
    fun mixedErrorsOnlyReassignOnExplicitHostFailures(code: Int) {
        val worker = bind("A")
        val error = failure(worker, code).copy(message = "mkdir /tmp/build: no space left on device")
        assertFalse(service.acceptFinish(current(), "A", error))
        assertEquals(1, retries().size)
    }

    @ParameterizedTest
    @ValueSource(strings = [
        "unauthorized", "manifest unknown", "pull failed: exit status 1", "registry: permission denied"
    ])
    fun unknownOrInvalidImageDoesNotTriggerAnotherPull(reason: String) {
        val worker = bind("A")
        assertTrue(service.acceptFinish(current(), "A", failure(worker, 2128051).copy(message = reason)))
        assertTrue(retries().isEmpty())
    }

    @Test
    fun missingDockerBinaryCanReassign() {
        val error = failure(bind("A"), 2128051).copy(message = "exec: docker: executable file not found")
        assertFalse(service.acceptFinish(current(), "A", error))
        assertEquals(1, retries().size)
    }

    @Test
    fun permissionDeniedOnHostDirectoryCanReassign() {
        val error = failure(bind("A"), 2128060).copy(message = "mkdir /build/tmp: permission denied")
        assertFalse(service.acceptFinish(current(), "A", error))
        assertEquals(1, retries().size)
    }

    @Test
    fun imageCredentialErrorsAreTerminal() {
        val worker = bind("A")
        assertTrue(service.acceptFinish(current(), "A", failure(worker, 2128059)))
        assertFalse(service.confirm(worker))
        assertTrue(retries().isEmpty())
    }

    @Test
    fun deletedHostDoesNotPreventShutdownOrBroadcast() {
        val environment = mockk<ServiceThirdPartyAgentResource>()
        every { client.get(ServiceThirdPartyAgentResource::class) } returns environment
        every { environment.getAgentByIdGlobal("p", "A") } throws IllegalStateException("agent deleted")
        val worker = bind("A")
        agents().finishBuild(job.buildId, "1", false, 1, null)
        assertFalse(service.confirm(worker))
        assertEquals(PipelineTaskStatus.FAILURE.status, current().status)
        verify(exactly = 1) { broadcasts.dispatch(any<PipelineBuildStatusBroadCastEvent>()) }
    }

    @Test
    fun shutdownRacingWithReassignmentCleansTheActualHost() {
        bind("A")
        val initial = current()
        service.timeout(initial)
        val second = bind("B", retries().single())
        val closed = service.close(initial, PipelineTaskStatus.FAILURE)
        assertEquals("B", closed?.agentId)
        assertFalse(service.confirm(second))
        assertEquals(PipelineTaskStatus.FAILURE.status, current().status)
        verify(exactly = 1) { dispatch.revokeBuildAuth(second.attemptId, any()) }
    }

    @Test
    fun imageNameContainingTheMarkerDoesNotMakeAnOrdinaryJobManaged() {
        val data = job.copy(dockerStartupAllowed = false)
        val env = data.dispatchType as ThirdPartyAgentEnvDispatchType
        enqueue("A", data.copy(dispatchType = env.copy(dockerInfo = env.dockerInfo!!.copy(image = "bkci-tpa-test"))))
        assertFalse(service.timeout(current()))
        assertEquals(null, service.close(current(), PipelineTaskStatus.DONE))
        assertEquals(PipelineTaskStatus.QUEUE.status, current().status)
    }

    @Test
    fun cancellingWhileQueuedPreventsReplacement() {
        bind("A")
        service.timeout(current())
        val next = retries().single()
        service.close(current())
        assertThrows(StaleDockerAssignment::class.java) { bind("B", next) }
    }

    @Test
    fun monitorWaitsForDockerAndRecoversLostQueueWakeup() {
        val worker = bind("A")
        val monitor = ThirdPartyAgentMonitorService(mockk(), client, mockk(), dsl, mockk(), dao, service)
        val event = AgentStartMonitor("p", "pipe", "u", job.buildId, "1", null, 1, null)
        val record = current()
        record.updatedTime = LocalDateTime.now().minusMinutes(9)
        monitor.tryRollBackQueue(event, record)
        assertTrue(retries().isEmpty())
        record.updatedTime = LocalDateTime.now().minusMinutes(11)
        monitor.tryRollBackQueue(event, record)
        monitor.tryRollBackQueueMonitor(event)
        assertEquals(1, retries().size)
        assertEquals(2, events.size)
        verify(exactly = 1) { dispatch.revokeBuildAuth(worker.attemptId, any()) }
        verify {
            dispatch.registerBuildAuth(worker.attemptId, any(), match {
                it.vmName == DockerWorkerRequest.vmName(worker.attemptId, 1, "my:vm")
            })
        }
    }

    @Test
    fun failedNotificationCanBeRetriedWithoutReopeningAdmission() {
        bind("A")
        service.timeout(current())
        val worker = bind("B", retries().single())
        every {
            process.workerBuildFinish(any(), any(), any(), any(), any(), any(), any(), any())
        } throws IllegalStateException("unavailable") andThen Result(Pair(null, false))
        assertThrows(IllegalStateException::class.java) { service.timeout(current()) }
        assertFalse(service.confirm(worker))
        dsl.update(STARTUP).set(STARTUP.UPDATED_TIME, LocalDateTime.now().minusMinutes(4))
            .where(STARTUP.BUILD_ID.eq(job.buildId)).execute()
        service.timeout(current())
        service.timeout(current())
        verify(exactly = 2) { process.workerBuildFinish("p", "pipe", job.buildId, "1", any(), 1, false, any()) }
    }

    @Test
    fun lostWakeIsRecoveredWithoutGrayQueueAndDuplicateDeliveryIsHarmless() {
        val worker = bind("A")
        every { bridge.send(any<String>(), any<Any>()) } returns false andThenAnswer {
            events.add(secondArg<Message<*>>().payload as TPAMonitorEvent)
            true
        }
        service.timeout(current())
        assertFalse(service.confirm(worker))
        assertTrue(events.isEmpty())
        monitor().tryRollBackQueueMonitor(AgentStartMonitor("p", "pipe", "u", job.buildId, "1", null, 1, null))
        every { selector.reassign(any(), any()) } answers { enqueue("B", firstArg()) }
        repeat(2) { retry.retry(events.single(), selector) }
        verify(exactly = 1) { selector.reassign(any(), any()) }
        assertEquals("B", current().agentId)
        assertTrue(retries().isEmpty())
        assertTrue(queueDao.fetchProjectData(
            dsl, "p", "pipe", HashUtil.encodeLongId(42L), ThirdPartyAgentSqlQueueType.ENV
        ).none { it.data.buildId == job.buildId })
    }

    @Test
    fun busyRetryKeepsOriginalDeadlineAndIgnoresImmediateDuplicates() {
        bind("A")
        service.timeout(current())
        val first = events.single()
        every { selector.reassign(any(), any()) } throws IllegalStateException("transient failure")
        retry.retry(first, selector)
        assertEquals(2, events.size)
        val delayed = events.last()
        assertEquals(5000, delayed.delayMills)
        retry.retry(first, selector)
        verify(exactly = 1) { selector.reassign(any(), any()) }
        dsl.update(STARTUP).set(STARTUP.NEXT_TRY, DSL.currentLocalDateTime())
            .set(STARTUP.UPDATED_TIME, LocalDateTime.now().minusMinutes(11))
            .where(STARTUP.BUILD_ID.eq(job.buildId)).execute()
        retry.retry(delayed, selector)
        assertTrue(retries().isEmpty())
        verify(exactly = 1) { process.workerBuildFinish("p", "pipe", job.buildId, "1", null, 1, false, any()) }
    }

    @Test
    fun ineligibleRedeliveryCannotOverwriteAnActiveDockerAssignment() {
        val worker = bind("A")
        assertThrows(StaleDockerAssignment::class.java) {
            enqueue("B", job.copy(dockerStartupAllowed = false))
        }
        assertEquals("A", current().agentId)
        assertTrue(service.confirm(worker))
    }

    @Test
    fun cancelledJobDropsPendingReassignment() {
        bind("A")
        service.timeout(current())
        every { dispatch.checkRunning(any(), any(), any(), any(), any(), any()) } returns false
        retry.retry(events.single(), selector)
        retry.retry(events.single(), selector)
        verify(exactly = 1) { quota.removeRunningJob("p", "pipe", job.buildId, "1", 1) }
        verify(exactly = 0) { selector.reassign(any(), any()) }
        assertTrue(retries().isEmpty())
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun pausableAndNonDockerJobsNeverEnterStartupFailover(docker: Boolean) {
        val data = if (docker) job.copy(dockerStartupAllowed = false) else job(false)
        enqueue("A", data)
        waiting(181)
        monitor().tryRollBackQueueMonitor(AgentStartMonitor("p", "pipe", "u", job.buildId, "1", null, 1, null))
        assertTrue(dao.claimQueueBuild(dsl, current().id, "A"))
        assertFalse(service.timeout(current()))
        dao.updateStatus(dsl, current().id, PipelineTaskStatus.DONE, null)
        enqueue("B", data)
        assertTrue(dao.claimQueueBuild(dsl, current().id, "B"))
        assertFalse(dsl.fetchExists(STARTUP, STARTUP.BUILD_ID.eq(job.buildId)))
        verify(exactly = 0) { dispatch.registerBuildAuth(any(), any(), any()) }
        assertTrue(events.isEmpty())
    }

    @Test
    fun retryDedupeWindowLeavesMarginBeforeNextMessage() {
        bind("A")
        service.timeout(current())
        verify(exactly = 1) { common.logI18n(any(), "bkWorkerStartTimeout", arrayOf("A", "10"), "") }
        val event = events.single()
        val dao = DockerStartupDao()
        fun take() = dsl.transactionResult { cfg ->
            dao.takeRetry(DSL.using(cfg), job.buildId, "1", 1, requireNotNull(event.reassignAttemptId))
        }
        val original = dsl.select(STARTUP.UPDATED_TIME).from(STARTUP)
            .where(STARTUP.BUILD_ID.eq(job.buildId)).fetchOne(STARTUP.UPDATED_TIME)
        val row = requireNotNull(take())
        val dbTime = dsl.select(DSL.currentLocalDateTime()).fetchSingle().value1()
        assertTrue(row.nextTry <= dbTime.plusSeconds(3))
        assertTrue(row.nextTry > dbTime)
        assertTrue(take() == null)
        dsl.update(STARTUP).set(STARTUP.NEXT_TRY, row.nextTry.minusSeconds(4))
            .set(STARTUP.UPDATED_TIME, STARTUP.UPDATED_TIME).where(STARTUP.BUILD_ID.eq(job.buildId)).execute()
        assertEquals(original, requireNotNull(take()).updatedTime)
    }

    @Test
    fun closedExecutionCannotBeReopenedByRedelivery() {
        val first = bind("A")
        service.close(current(), PipelineTaskStatus.DONE)
        assertThrows(StaleDockerAssignment::class.java) { enqueue("B", job) }
        assertFalse(service.confirm(first))
        assertEquals(PipelineTaskStatus.DONE.status, current().status)
    }

    @RepeatedTest(10)
    fun concurrentStartupAndTimeoutHaveExactlyOneWinner() {
        val worker = bind("A")
        val record = current()
        val barrier = CyclicBarrier(2)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val start = pool.submit<Boolean> { barrier.await(); service.confirm(worker) }
            val timeout = pool.submit<Boolean> { barrier.await(); service.timeout(record) }
            assertTrue(timeout.get(10, TimeUnit.SECONDS))
            val admitted = start.get(10, TimeUnit.SECONDS)
            assertEquals(if (admitted) 0 else 1, retries().size)
            assertEquals(admitted, service.confirm(worker))
        } finally {
            pool.shutdownNow()
        }
    }
}
