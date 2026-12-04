package com.tencent.devops.environment.service.thirdpartyagent

import com.tencent.devops.environment.client.InfluxdbClient
import com.tencent.devops.environment.model.AgentHostInfo
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AgentMetricServiceTest {
    @Test
    fun `host list delegates to batch query instead of looping single queries`() {
        val client = mockk<InfluxdbClient>()
        val ids = listOf("agentA", "agentB")
        val hosts = mapOf("agentA" to AgentHostInfo("8", "2.0 GB", "1.0 GB"))
        every { client.queryHostInfos(ids) } returns hosts
        val service = AgentMetricService(mockk(), mockk(), client)

        assertEquals(hosts, service.queryHostInfos("project", ids))
        verify(exactly = 1) { client.queryHostInfos(ids) }
        verify(exactly = 0) { client.queryHostInfo(any()) }
    }
}
