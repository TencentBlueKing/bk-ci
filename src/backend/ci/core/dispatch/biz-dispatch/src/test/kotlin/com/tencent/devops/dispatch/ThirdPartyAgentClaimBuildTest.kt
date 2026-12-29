package com.tencent.devops.dispatch

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.exception.RemoteServiceException
import com.tencent.devops.common.api.pojo.AgentResult
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.event.dispatcher.SampleEventDispatcher
import com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentDockerInfoDispatch
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.dispatch.dao.ThirdPartyAgentBuildDao
import com.tencent.devops.dispatch.dao.ThirdPartyAgentDockerDebugDao
import com.tencent.devops.dispatch.pojo.enums.PipelineTaskStatus
import com.tencent.devops.dispatch.pojo.thirdpartyagent.AskEnable
import com.tencent.devops.dispatch.pojo.thirdpartyagent.BuildJobType
import com.tencent.devops.dispatch.pojo.thirdpartyagent.ThirdPartyAskInfo
import com.tencent.devops.dispatch.service.DockerStartupService
import com.tencent.devops.dispatch.service.ThirdPartyAgentDockerService
import com.tencent.devops.dispatch.service.ThirdPartyAgentService
import com.tencent.devops.environment.api.thirdpartyagent.ServiceThirdPartyAgentResource
import com.tencent.devops.environment.pojo.AgentDockerConfig
import com.tencent.devops.environment.pojo.thirdpartyagent.AskHeartbeatResponse
import com.tencent.devops.environment.pojo.thirdpartyagent.ThirdPartyAgent
import com.tencent.devops.model.dispatch.tables.records.TDispatchThirdpartyAgentBuildRecord
import com.tencent.devops.model.dispatch.tables.records.TDispatchThirdpartyAgentDockerDebugRecord
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import jakarta.ws.rs.NotFoundException
import org.jooq.JSON
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.test.util.ReflectionTestUtils
import java.util.concurrent.ExecutorService

class ThirdPartyAgentClaimBuildTest {
    // 不设任何应答：领取过程中只要访问 Redis（包括加锁）就会抛异常
    private val redis = mockk<RedisOperation>()
    private val client = mockk<Client>()
    private val environment = mockk<ServiceThirdPartyAgentResource>(relaxed = true)
    private val dao = mockk<ThirdPartyAgentBuildDao>()
    private val events = mockk<SampleEventDispatcher>(relaxed = true)
    private val agent = mockk<ThirdPartyAgent>()
    private val debugDao = mockk<ThirdPartyAgentDockerDebugDao>()
    private val debug = ThirdPartyAgentDockerService(client, mockk(), redis, debugDao, dao)
    private val service = ThirdPartyAgentService(
        mockk(), mockk(), client, redis, dao, debug, mockk(), mockk(), events,
        DockerStartupService(mockk(), mockk(), dao, mockk(), mockk(), mockk(), client, mockk(), mockk())
    )
    private val ask = ThirdPartyAskInfo(AskEnable("ALL", false, false, false), mockk(), null)
    private val debugAsk = ask.copy(askEnable = AskEnable("NONE", false, true, false))

    @BeforeEach
    fun prepare() {
        every { agent.secretKey } returns "secret"
        every { agent.status } returns AgentStatus.IMPORT_OK
        every { client.get(ServiceThirdPartyAgentResource::class) } returns environment
        every { environment.getAgentById("p", "a") } returns AgentResult(AgentStatus.IMPORT_OK, agent)
        every { environment.agentTaskStarted(any(), any(), any(), any(), any()) } returns Result(true)
        val heartbeat = mockk<AskHeartbeatResponse>()
        every { heartbeat.agentStatus } returns AgentStatus.IMPORT_OK.name
        every { environment.newHeartbeat("p", "a", any(), ask.heartbeat) } returns Result(heartbeat)
    }

    @AfterEach
    fun cleanup() {
        (ReflectionTestUtils.getField(service, "askExecutor") as ExecutorService).shutdownNow()
    }

    @Test
    fun emptyDebugQueueInAskSkipsAgentConfigAndRedis() {
        every { debugDao.fetchOneQueueBuild(any(), "a") } returns null

        val response = service.ask("p", "a", "secret", debugAsk)
        assertEquals(AgentStatus.IMPORT_OK, response.agentStatus)
        assertNull(response.data?.debug)
        verify(exactly = 1) { debugDao.fetchOneQueueBuild(any(), "a") }
        verify(exactly = 0) { environment.getAgentById(any(), any(), any()) }
        verify(exactly = 0) { debugDao.claimQueueDebug(any(), any(), any()) }
        verify { redis wasNot Called }
    }

    @Test
    fun askClaimsDebugOnlyAfterAuthAndDoesNotReadTheQueueTwice() {
        every { debugDao.fetchOneQueueBuild(any(), "a") } returns debugRecord()
        every { agent.dockerConfig } returns AgentDockerConfig(containerRuntime = "podman")
        every { debugDao.claimQueueDebug(any(), 7L, "a") } returns true

        assertNull(service.ask("p", "a", "revoked", debugAsk).data?.debug)
        verify(exactly = 0) { debugDao.claimQueueDebug(any(), any(), any()) }

        val task = service.ask("p", "a", "secret", debugAsk).data?.debug
        assertEquals(7L, task?.debugId)
        assertEquals("podman", task?.containerRuntime)
        verify(exactly = 2) { debugDao.fetchOneQueueBuild(any(), "a") }
        verify(exactly = 1) { debugDao.claimQueueDebug(any(), 7L, "a") }
        verify { redis wasNot Called }
    }

    @Test
    fun lostDebugClaimReturnsEmptyWithoutReadingAnotherTask() {
        every { debugDao.fetchOneQueueBuild(any(), "a") } returns debugRecord()
        every { debugDao.claimQueueDebug(any(), 7L, "a") } returns false

        val response = debug.startDockerDebug("p", "a", "secret", lookupBeforeAuth = true)
        assertEquals(AgentStatus.IMPORT_OK, response.agentStatus)
        assertNull(response.data)
        verify(exactly = 1) { debugDao.fetchOneQueueBuild(any(), "a") }
        verify(exactly = 1) { debugDao.claimQueueDebug(any(), 7L, "a") }
        verify { redis wasNot Called }
    }

    @Test
    fun standaloneDebugChecksAgentFirstAndUsesTheSameClaim() {
        every { environment.getAgentById("p", "a") } returns AgentResult(AgentStatus.DELETE, null)
        assertEquals(AgentStatus.DELETE, debug.startDockerDebug("p", "a", "secret").agentStatus)
        verify(exactly = 0) { debugDao.fetchOneQueueBuild(any(), any()) }

        every { environment.getAgentById("p", "a") } returns AgentResult(AgentStatus.IMPORT_OK, agent)
        every { agent.dockerConfig } returns null
        every { debugDao.fetchOneQueueBuild(any(), "a") } returns debugRecord()
        every { debugDao.claimQueueDebug(any(), 7L, "a") } returns true
        val task = debug.startDockerDebug("p", "a", "secret").data
        assertEquals(7L, task?.debugId)
        assertEquals("docker", task?.containerRuntime)
        verify(exactly = 1) { debugDao.fetchOneQueueBuild(any(), "a") }
        verify(exactly = 1) { debugDao.claimQueueDebug(any(), 7L, "a") }
        verify { redis wasNot Called }
    }

    private fun debugRecord() = TDispatchThirdpartyAgentDockerDebugRecord().apply {
        id = 7L
        projectId = "p"
        agentId = "a"
        pipelineId = "pipeline"
        buildId = "b"
        vmSeqId = "1"
        workspace = "/workspace"
        userId = "u"
        status = PipelineTaskStatus.QUEUE.status
        dockerInfo = JSON.valueOf("""{"agentId":"a","secretKey":"secret","image":"image"}""")
    }

    @Test
    fun claimsWithoutTouchingRedis() {
        every { dao.fetchOneQueueBuild(any(), "a", BuildJobType.ALL) } returns record(1)
        every { dao.claimQueueBuild(any(), 1, "a") } returns true

        assertEquals("b1", service.startBuild("p", "a", "secret", BuildJobType.ALL).data?.buildId)
        verify(exactly = 1) { environment.agentTaskStarted("p", "pipeline", "b1", "1", "a") }
        verify(exactly = 1) { events.dispatch(*anyVararg()) }
    }

    @Test
    fun dockerClaimCanRetryAfterConfigLookupFails() {
        val build = record(1).apply {
            dockerInfo = JSON.valueOf("""{"agentId":"a","secretKey":"secret","image":"image"}""")
        }
        every { dao.fetchOneQueueBuild(any(), "a", BuildJobType.DOCKER) } returns build
        every { environment.getAgentById("p", "a") } throws RemoteServiceException("unavailable")

        val failed = service.startBuild("p", "a", "secret", BuildJobType.DOCKER)
        assertEquals(1, failed.status)
        verify(exactly = 0) { dao.claimQueueBuild(any(), any(), any()) }
        verify(exactly = 0) { environment.agentTaskStarted(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { events.dispatch(*anyVararg()) }

        every { environment.getAgentById("p", "a") } returns AgentResult(AgentStatus.IMPORT_OK, agent)
        every { agent.dockerConfig } returns AgentDockerConfig(containerRuntime = "podman")
        every { dao.claimQueueBuild(any(), 1, "a") } returns true
        val retried = service.startBuild("p", "a", "secret", BuildJobType.DOCKER)
        assertEquals("podman", retried.data?.dockerBuildInfo?.containerRuntime)
        verify(exactly = 1) { dao.claimQueueBuild(any(), 1, "a") }
    }

    @Test
    fun queueBuildUsesEnvDockerConfigReturnedWithTheReusedAgent() {
        val capturedDocker = slot<ThirdPartyAgentDockerInfoDispatch>()
        every {
            dao.add(
                dslContext = any(), projectId = any(), agentId = any(), pipelineId = any(), buildId = any(),
                vmSeqId = any(), thirdPartyAgentWorkspace = any(), pipelineName = any(), buildNum = any(),
                taskName = any(), agentIp = any(), nodeId = any(), dockerInfo = capture(capturedDocker),
                executeCount = any(), containerHashId = any(), envId = 42L, ignoreEnvAgentIds = any(),
                jobId = any(), startUser = any(), stageId = any()
            )
        } returns 1

        val reuseAgent = ThirdPartyAgent(
            agentId = "a", projectId = "p", nodeId = com.tencent.devops.common.api.util.HashUtil.encodeLongId(1L),
            status = AgentStatus.IMPORT_OK,
            hostname = "h", os = "LINUX", ip = "127.0.0.1", secretKey = "s", createUser = "u",
            createTime = 0L, parallelTaskCount = 4, dockerParallelTaskCount = 4, masterVersion = null,
            dockerConfig = AgentDockerConfig(cpus = "2", memory = "1g")
        )
        val dispatchType = com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentIDDispatchType(
            displayName = "a",
            workspace = "",
            agentType = com.tencent.devops.common.pipeline.type.agent.AgentDispatchType.REUSE_JOB_ID,
            dockerInfo = com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentDockerInfo(
                image = "img", credential = null, options = null, imagePullPolicy = null, storeImage = null
            ),
            reusedInfo = null
        )
        val data = com.tencent.devops.dispatch.pojo.ThirdPartyAgentDispatchData(
            id = "id", secretKey = "s", projectId = "p", pipelineId = "pipe", buildId = "b1",
            vmSeqId = "1", pipelineName = "pn", buildNo = 1, taskName = "t", executeCount = 1,
            containerHashId = "c1", ignoreEnvAgentIds = null, jobId = "j2", userId = "u", stageId = "s1",
            os = "LINUX", dispatchType = dispatchType, channelCode = "BS", atoms = emptyMap(),
            queueTimeoutMinutes = 10, jobTimeoutMinutes = 10, allNodeConcurrency = null,
            singleNodeConcurrency = null, createMode = false
        )

        service.queueBuild(agent = reuseAgent, dispatchData = data, envId = 42L)

        verify(exactly = 0) { environment.getAgentById(any(), any(), any()) }
        assertEquals("2", capturedDocker.captured.options?.cpus)
        assertEquals("1g", capturedDocker.captured.options?.memory)
    }

    @Test
    fun lostClaimWaitsForTheNextAsk() {
        every { dao.fetchOneQueueBuild(any(), "a", BuildJobType.ALL) } returns record(1)
        every { dao.claimQueueBuild(any(), 1, "a") } returns false

        val result = service.startBuild("p", "a", "secret", BuildJobType.ALL)
        assertEquals(AgentStatus.IMPORT_OK, result.agentStatus)
        assertNull(result.data)
        // 每次领取最多一次查询加一次更新，抢输不重试
        verify(exactly = 1) { dao.fetchOneQueueBuild(any(), "a", BuildJobType.ALL) }
        verify(exactly = 0) { environment.agentTaskStarted(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { events.dispatch(*anyVararg()) }
    }

    @Test
    fun standaloneClaimChecksTheAgentEvenWhenTheQueueIsEmpty() {
        every { dao.fetchOneQueueBuild(any(), "a", BuildJobType.DOCKER) } returns null

        assertNull(service.startBuild("p", "a", "secret", BuildJobType.DOCKER).data)
        assertThrows(NotFoundException::class.java) { service.startBuild("p", "a", "revoked", BuildJobType.DOCKER) }
        // 独立领取接口靠返回值通知 agent 节点已删除
        every { environment.getAgentById("p", "a") } returns AgentResult(AgentStatus.DELETE, null)
        assertEquals(AgentStatus.DELETE, service.startBuild("p", "a", "secret", BuildJobType.DOCKER).agentStatus)
        // 后两次在校验 agent 时就返回，不查队列
        verify(exactly = 1) { dao.fetchOneQueueBuild(any(), "a", BuildJobType.DOCKER) }
        verify(exactly = 0) { dao.claimQueueBuild(any(), any(), any()) }
    }

    @Test
    fun askOnEmptyQueueSkipsTheAgentLookup() {
        every { dao.fetchOneQueueBuild(any(), "a", BuildJobType.ALL) } returns null

        val result = service.ask("p", "a", "secret", ask)
        assertEquals(AgentStatus.IMPORT_OK, result.agentStatus)
        assertNull(result.data?.build)
        verify(exactly = 1) { dao.fetchOneQueueBuild(any(), "a", BuildJobType.ALL) }
        verify(exactly = 0) { environment.getAgentById(any(), any(), any()) }
    }

    @Test
    fun askChecksTheAgentBeforeClaiming() {
        every { dao.fetchOneQueueBuild(any(), "a", BuildJobType.ALL) } returns record(1)
        every { dao.claimQueueBuild(any(), 1, "a") } returns true

        assertNull(service.ask("p", "a", "revoked", ask).data?.build)
        verify(exactly = 0) { dao.claimQueueBuild(any(), any(), any()) }

        assertEquals("b1", service.ask("p", "a", "secret", ask).data?.build?.buildId)
        // 先查到任务再校验 agent，校验通过直接领取查到的这条，不再重复查询
        verify(exactly = 2) { environment.getAgentById("p", "a") }
        verify(exactly = 2) { dao.fetchOneQueueBuild(any(), "a", BuildJobType.ALL) }
        verify(exactly = 1) { dao.claimQueueBuild(any(), 1, "a") }
    }

    private fun record(id: Long) = TDispatchThirdpartyAgentBuildRecord().apply {
        this.id = id
        projectId = "p"
        agentId = "a"
        pipelineId = "pipeline"
        buildId = "b$id"
        vmSeqId = "1"
        workspace = ""
        status = PipelineTaskStatus.QUEUE.status
    }
}
