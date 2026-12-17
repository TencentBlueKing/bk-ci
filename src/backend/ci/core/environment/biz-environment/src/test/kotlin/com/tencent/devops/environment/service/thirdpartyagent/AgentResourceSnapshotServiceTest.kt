package com.tencent.devops.environment.service.thirdpartyagent

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.SecurityUtil
import com.tencent.devops.environment.dao.thirdpartyagent.AgentResourceSnapshotDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.service.NodeSpecService
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.jooq.exception.DataAccessException
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AgentResourceSnapshotServiceTest {
    @Test
    fun `optional database outage does not fail primary telemetry`() {
        val agentDao = mockk<ThirdPartyAgentDao>()
        every { agentDao.getAgentByProject(any(), any(), any()) } throws DataAccessException("test outage")
        val registry = SimpleMeterRegistry()
        val service = AgentResourceSnapshotService(
            mockk(), AgentResourceSnapshotDao(), agentDao, mockk(), registry, mockk(relaxed = true)
        )
        assertDoesNotThrow { service.report("test", HashUtil.encodeLongId(1), "secret", "{}") }
        // 失败必须计数，否则连续失败让资源余量策略静默失效时监控发现不了
        val counter = registry.find("environment_agent_resource_snapshot_report_failed_total")
            .tag("reason", "save_failed")
            .counter()
        assertEquals(1.0, counter?.count())
    }

    @Test
    fun `blank credentials are ignored without querying`() {
        val agentDao = mockk<ThirdPartyAgentDao>()
        val service = AgentResourceSnapshotService(
            mockk(), AgentResourceSnapshotDao(), agentDao, mockk(), SimpleMeterRegistry(), mockk(relaxed = true)
        )
        assertDoesNotThrow { service.report("test", "agent", "", "{}") }
        assertDoesNotThrow { service.report("", "agent", "secret", "{}") }
        verify(exactly = 0) { agentDao.getAgentByProject(any(), any(), any()) }
    }

    @Test
    fun `report persists parsed host spec via nodeSpecService`() {
        val agentDao = mockk<ThirdPartyAgentDao>()
        val snapshotDao = mockk<AgentResourceSnapshotDao>()
        val nodeSpecService = mockk<NodeSpecService>(relaxed = true)
        val agent = TEnvironmentThirdpartyAgentRecord().apply {
            id = 7L
            nodeId = 99L
            projectId = "p1"
            status = AgentStatus.IMPORT_OK.status
            secretKey = SecurityUtil.encrypt("secret")
            agentInstallPath = "/data/agent"
        }
        every { agentDao.getAgentByProject(any(), 7L, "p1") } returns agent
        every { snapshotDao.save(any(), "p1", 7L, any()) } just Runs
        val nowSec = System.currentTimeMillis() / 1000
        val payload = """{"metrics":[
            {"name":"system","timestamp":$nowSec,"fields":{"n_cpus":16},"tags":{}},
            {"name":"mem","timestamp":$nowSec,"fields":{"total":17179869184,"available":8589934592},"tags":{}}
        ]}"""
        val service = AgentResourceSnapshotService(
            mockk(), snapshotDao, agentDao, mockk(), SimpleMeterRegistry(), nodeSpecService
        )
        service.report("p1", HashUtil.encodeLongId(7L), "secret", payload)
        verify(exactly = 1) {
            nodeSpecService.saveIfChanged(
                projectId = "p1",
                nodeId = 99L,
                agentId = 7L,
                spec = match { it.ncpus == 16 && it.memTotalDisplay == "16.0 GB" }
            )
        }
    }
}
