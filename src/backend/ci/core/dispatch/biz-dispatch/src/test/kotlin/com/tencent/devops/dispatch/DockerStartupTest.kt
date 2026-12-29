package com.tencent.devops.dispatch

import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.pipeline.type.agent.AgentDispatchType
import com.tencent.devops.common.pipeline.type.agent.Credential
import com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentDockerInfo
import com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentEnvDispatchType
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.dispatch.controller.OpAgentResourceImpl
import com.tencent.devops.dispatch.dao.DockerStartupDao
import com.tencent.devops.dispatch.pojo.ThirdPartyAgentDispatchData
import com.tencent.devops.dispatch.pojo.enums.PipelineTaskStatus
import com.tencent.devops.dispatch.pojo.thirdpartyagent.ThirdPartyBuildWithStatus
import com.tencent.devops.dispatch.service.DockerStartupService
import com.tencent.devops.dispatch.service.DockerStartupTimeoutService
import com.tencent.devops.model.dispatch.tables.records.TDispatchThirdpartyAgentBuildRecord
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal fun dockerJob() = ThirdPartyAgentDispatchData(
    id = "sdk", secretKey = "sdk-secret", projectId = "p", pipelineId = "pipe", vmSeqId = "1",
    buildId = UUID.randomUUID().toString().replace("-", ""), pipelineName = "pn", buildNo = 1,
    taskName = "t", executeCount = 1, containerHashId = "c1", ignoreEnvAgentIds = null,
    jobId = "j2", userId = "u", stageId = "s1", os = "LINUX", channelCode = "BS", atoms = emptyMap(),
    queueTimeoutMinutes = 10, jobTimeoutMinutes = 60, allNodeConcurrency = 2, singleNodeConcurrency = 1,
    createMode = false, vmName = "my:vm", dockerStartupAllowed = true,
    dispatchType = ThirdPartyAgentEnvDispatchType(
        envName = "pool", workspace = "", envProjectId = "shared", reusedInfo = null,
        dockerInfo = ThirdPartyAgentDockerInfo("image", null, null, null, storeImage = null)
    )
)

class DockerStartupTest {
    private val key = "thirdagent.dockerStartupFailoverProjects"
    private val redis = mockk<RedisOperation>()
    private val timeouts = DockerStartupTimeoutService(redis)
    private val startup = DockerStartupService(
        mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), timeouts
    )

    @Test
    fun projectTimeoutsCacheBothConfiguredAndDefaultValues() {
        val settings = mapOf(
            "p" to " 5 ", "empty" to "", "zero" to "0", "neg" to "-1", "invalid" to "bad", "large" to "99999999999"
        )
        every { redis.hget(key, any()) } answers { settings[secondArg<String>()] }
        val record = TDispatchThirdpartyAgentBuildRecord().apply { status = PipelineTaskStatus.QUEUE.status }
        for (id in settings.keys + "unset") {
            record.projectId = id
            repeat(100) { assertEquals(if (id == "p") 5L else 3L, startup.timeoutMinutes(record)) }
            verify(exactly = 1) { redis.hget(key, id) }
        }
        confirmVerified(redis)
    }

    @Test
    fun redisReadFailureUsesDefaultWithoutCachingTheError() {
        every { redis.hget(key, "p") } throws IllegalStateException("Redis unavailable") andThen "5"
        assertEquals(null, timeouts.getMinutes("p"))
        assertEquals(5L, timeouts.getMinutes("p"))
    }

    @Test
    fun cleanupUsesOnlyAnExpiringAdmissionKey() {
        val redis = mockk<RedisOperation>()
        val dao = mockk<DockerStartupDao>()
        val service = DockerStartupService(mockk(), dao, mockk(), mockk(), mockk(), mockk(), mockk(), redis, timeouts)
        every { redis.setNxEx("dispatch:docker:startup:cleanup", "1", 300L) } returns true andThen false
        every { dao.deleteExpired(any()) } returns DockerStartupDao.CLEANUP_BATCH andThen 1
        repeat(2) { service.cleanup() }
        verify(exactly = 2) { redis.setNxEx("dispatch:docker:startup:cleanup", "1", 300L) }
        verify(exactly = 2) { dao.deleteExpired(any()) }
        confirmVerified(redis, dao)
    }

    @Test
    fun opUpdatesAndResetsOnlyTheSelectedProject() {
        val op = OpAgentResourceImpl(mockk(), timeouts)
        every { redis.hget(key, "p") } returnsMany listOf(null, "3", null)
        every { redis.hget(key, "q") } returns "7"
        every { redis.hset(key, "p", "3") } returns Unit
        every { redis.hdelete(key, "p") } returns Unit
        assertEquals(null, timeouts.getMinutes("p"))
        assertEquals(7L, timeouts.getMinutes("q"))
        assertTrue(op.setDockerStartupTimeout("p", 3).isOk())
        assertEquals(3L, timeouts.getMinutes("p"))
        assertTrue(op.resetDockerStartupTimeout("p").isOk())
        assertEquals(null, timeouts.getMinutes("p"))
        assertEquals(7L, timeouts.getMinutes("q"))
        verify(exactly = 1) { redis.hset(key, "p", "3") }
        verify(exactly = 1) { redis.hdelete(key, "p") }
        verify(exactly = 3) { redis.hget(key, "p") }
        verify(exactly = 1) { redis.hget(key, "q") }
        confirmVerified(redis)
    }

    @Test
    fun invalidRequestsAndFailedWritesLeaveLocalTimeoutUnchanged() {
        val op = OpAgentResourceImpl(mockk(), timeouts)
        assertThrows(IllegalArgumentException::class.java) { op.setDockerStartupTimeout("p", 0) }
        assertThrows(IllegalArgumentException::class.java) { op.setDockerStartupTimeout("p", -1) }
        assertThrows(IllegalArgumentException::class.java) { op.resetDockerStartupTimeout(" ") }
        confirmVerified(redis)
        every { redis.hget(key, "p") } returns "7"
        assertEquals(7L, timeouts.getMinutes("p"))
        every { redis.hset(key, "p", "5") } throws IllegalStateException("Redis unavailable")
        every { redis.hdelete(key, "p") } throws IllegalStateException("Redis unavailable")
        assertThrows(IllegalStateException::class.java) { op.setDockerStartupTimeout("p", 5) }
        assertEquals(7L, timeouts.getMinutes("p"))
        assertThrows(IllegalStateException::class.java) { op.resetDockerStartupTimeout("p") }
        assertEquals(7L, timeouts.getMinutes("p"))
        verify(exactly = 1) { redis.hget(key, "p") }
    }

    @Test
    fun allProjectsStillRequireAMovableDockerJob() {
        val data = dockerJob()
        val env = data.dispatchType as ThirdPartyAgentEnvDispatchType
        assertTrue(startup.eligible(data, 7))
        assertTrue(startup.eligible(data.copy(projectId = "other"), 7))
        assertFalse(startup.eligible(data, null))
        assertFalse(startup.eligible(data.copy(executeCount = null), 7))
        assertFalse(startup.eligible(data.copy(ignoreEnvAgentIds = setOf("A")), 7))
        assertFalse(startup.eligible(data.copy(dispatchType = env.copy(dockerInfo = null)), 7))
        assertFalse(startup.eligible(data.copy(dockerStartupAllowed = false), 7))
        assertFalse(startup.eligible(data.copy(dispatchType = env.copy(workspace = "fixed")), 7))
        val reuse = env.copy(agentType = AgentDispatchType.REUSE_JOB_ID)
        assertFalse(startup.eligible(data.copy(dispatchType = reuse), 7))
        env.dockerInfo!!.credential = Credential("user", "password", null, null, null, null)
        assertFalse(startup.eligible(data, 7))
    }

    @Test
    fun parseOnlyAttemptIdFromV1Callback() {
        val payload = """{"projectId":"p","buildId":"b","vmSeqId":"1","workspace":"",
            "executeCount":1,"success":false,"dockerBuildInfo":{"agentId":"bkci-tpa-1","secretKey":"secret"}}"""
        val info = JsonUtil.to(payload, ThirdPartyBuildWithStatus::class.java)
        assertEquals("bkci-tpa-1", info.dockerBuildInfo?.agentId)
        assertFalse(JsonUtil.toJson(info).contains("secret"))
    }
}
