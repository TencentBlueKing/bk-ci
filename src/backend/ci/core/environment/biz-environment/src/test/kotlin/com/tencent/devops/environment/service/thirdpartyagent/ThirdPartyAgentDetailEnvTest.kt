package com.tencent.devops.environment.service.thirdpartyagent

import com.fasterxml.jackson.databind.JsonNode
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.client.Client
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.model.AgentHostInfo
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import com.tencent.devops.environment.utils.ThirdPartyAgentHeartbeatUtils
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord

import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jooq.DSLContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class ThirdPartyAgentDetailEnvTest {
    private val context: DSLContext = mockk()
    private val client: Client = mockk()
    private val agents: ThirdPartyAgentDao = mockk()
    private val nodes: NodeDao = mockk()
    private val envs: EnvDao = mockk()
    private val permissions: EnvironmentPermissionService = mockk()
    private val metrics: AgentMetricService = mockk()
    private val heartbeat: ThirdPartyAgentHeartbeatUtils = mockk()
    private val service = ThirdPartyAgentMgrService(
        dslContext = context,
        thirdPartyAgentDao = agents,
        thirdPartyAgentEnableProjectsDao = mockk(),
        nodeDao = nodes,
        dockerConfigDao = mockk(),
        envDao = envs,
        agentPipelineRefDao = mockk(),
        slaveGatewayService = mockk(),
        thirdPartyAgentHeartbeatUtils = heartbeat,
        client = client,
        objectMapper = mockk(),
        agentUrlService = mockk(relaxed = true),
        environmentPermissionService = permissions,
        agentPropsScope = mockk(relaxed = true),
        webSocketDispatcher = mockk(),
        websocketService = mockk(),
        envShareProjectDao = mockk(),
        commonConfig = mockk(),
        agentMetricService = metrics,
        agentShareProjectDao = mockk(),
        thirdPartyAgentActionDao = mockk(),
        thirdPartAgentService = mockk(),
        envService = mockk(),
        nodeSpecService = mockk(relaxed = true)
    )
    private val nodeHashId = HashUtil.encodeLongId(100L)
    private val agent = TEnvironmentThirdpartyAgentRecord().apply {
        id = 200
        nodeId = 100
        projectId = "project"
        agentType = "CREATE"
        os = "WINDOWS"
        detectOs = "Windows"
        hostname = "host"
        ip = "127.0.0.1"
        agentProps = null
    }
    private val node = TNodeRecord().apply {
        nodeId = 100
        projectId = "project"
        nodeType = "CREATE"
        nodeStatus = "NORMAL"
        displayName = "node"
        createdUser = "user"
    }

    init {
        every { agents.getAgentByNodeId(context, 100L, "project") } returns agent
        every { nodes.get(context, "project", 100L) } returns node
        every { permissions.checkNodePermission(any(), any(), any<Long>(), any(), any()) } returns true
        every { heartbeat.getNewHeartbeat("project", 200L) } returns null
        every { metrics.queryHostInfo("project", HashUtil.encodeLongId(200L)) } returns AgentHostInfo("1", "1", "1")
    }

    @Test
    fun `user detail returns encoded environment IDs and preserves existing fields`() {
        every {
            envs.fetchEnvMembershipsByNode(
                context, "project", 100L, NodeType.CREATE, "WINDOWS", AgentPropsSource.REMOTEDEV
            )
        } returns listOf(10L, 20L)
        val result = service.getAgentDetail("user", "project", nodeHashId)!!
        assertEquals(listOf(HashUtil.encodeLongId(10), HashUtil.encodeLongId(20)), result.envIds)
        assertEquals(nodeHashId, result.nodeId)
        assertEquals("node", result.displayName)
        assertEquals(true, result.canEdit)
        val json = JsonUtil.to(JsonUtil.toJson(result), JsonNode::class.java)
        assertEquals(2, json.path("envIds").size())
        verify { client wasNot Called }
        verify(exactly = 1) { envs.fetchEnvMembershipsByNode(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `unassociated node serializes an empty array`() {
        every { envs.fetchEnvMembershipsByNode(any(), any(), any(), any(), any(), any()) } returns emptyList()
        val result = service.getAgentDetail("user", "project", nodeHashId)!!
        assertEquals(emptyList<String>(), result.envIds)
        val json = JsonUtil.to(JsonUtil.toJson(result), JsonNode::class.java)
        assertEquals("[]", json.path("envIds").toString())
    }

    @Test
    fun `missing agent does not query membership`() {
        every { agents.getAgentByNodeId(context, 100L, "project") } returns null
        assertNull(service.getAgentDetail("user", "project", nodeHashId))
        verify(exactly = 0) { envs.fetchEnvMembershipsByNode(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `permission failure stops before membership is queried`() {
        val failure = IllegalStateException("permission unavailable")
        every { permissions.checkNodePermission(any(), any(), any<Long>(), any(), any()) } throws failure
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            service.getAgentDetail("user", "project", nodeHashId)
        })
        verify(exactly = 0) { envs.fetchEnvMembershipsByNode(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `creative detail returns membership as is without querying project scope`() {
        every { envs.fetchEnvMembershipsByNode(any(), any(), any(), any(), any(), any()) } returns listOf(20L)
        assertEquals(listOf(HashUtil.encodeLongId(20)), service.getAgentDetail("user", "project", nodeHashId)!!.envIds)
        verify { client wasNot Called }
    }

    @Test
    fun `agent ID detail keeps the existing query cost`() {
        every { agents.getAgent(context, 200L) } returns agent
        val detail = service.getAgentDetailById("user", "project", HashUtil.encodeLongId(200))!!
        assertEquals(emptyList<String>(), detail.envIds)
        verify(exactly = 0) { envs.fetchEnvMembershipsByNode(any(), any(), any(), any(), any(), any()) }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = ["BUILD", "UNKNOWN"])
    fun `non-create detail returns membership and preserves original fields`(agentType: String?) {
        agent.agentType = agentType
        node.nodeType = NodeType.THIRDPARTY.name
        every {
            envs.fetchEnvMembershipsByNode(
                context, "project", 100L, NodeType.THIRDPARTY, "WINDOWS", AgentPropsSource.REMOTEDEV
            )
        } returns listOf(10L, 20L)

        val result = service.getAgentDetail("user", "project", nodeHashId)!!

        assertEquals(listOf(HashUtil.encodeLongId(10L), HashUtil.encodeLongId(20L)), result.envIds)
        assertEquals(nodeHashId, result.nodeId)
        assertEquals("node", result.displayName)
        assertEquals(NodeType.THIRDPARTY, result.nodeType)
        assertEquals(true, result.canEdit)
        verify(exactly = 1) { envs.fetchEnvMembershipsByNode(any(), any(), any(), any(), any(), any()) }
        verify { client wasNot Called }
    }
}
