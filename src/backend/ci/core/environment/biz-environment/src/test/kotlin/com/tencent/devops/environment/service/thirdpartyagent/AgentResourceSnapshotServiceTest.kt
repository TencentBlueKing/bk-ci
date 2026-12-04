package com.tencent.devops.environment.service.thirdpartyagent

import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.environment.dao.thirdpartyagent.AgentResourceSnapshotDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jooq.exception.DataAccessException
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Test

class AgentResourceSnapshotServiceTest {
    @Test
    fun `optional database outage does not fail primary telemetry`() {
        val agentDao = mockk<ThirdPartyAgentDao>()
        every { agentDao.getAgentByProject(any(), any(), any()) } throws DataAccessException("test outage")
        val service = AgentResourceSnapshotService(mockk(), AgentResourceSnapshotDao(), agentDao, mockk())
        assertDoesNotThrow { service.report("test", HashUtil.encodeLongId(1), "secret", "{}") }
    }

    @Test
    fun `blank credentials are ignored without querying`() {
        val agentDao = mockk<ThirdPartyAgentDao>()
        val service = AgentResourceSnapshotService(mockk(), AgentResourceSnapshotDao(), agentDao, mockk())
        assertDoesNotThrow { service.report("test", "agent", "", "{}") }
        assertDoesNotThrow { service.report("", "agent", "secret", "{}") }
        verify(exactly = 0) { agentDao.getAgentByProject(any(), any(), any()) }
    }
}
