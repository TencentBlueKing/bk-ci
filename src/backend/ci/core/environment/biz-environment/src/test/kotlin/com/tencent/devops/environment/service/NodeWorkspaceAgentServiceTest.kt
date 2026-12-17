package com.tencent.devops.environment.service

import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID
import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.environment.api.ServiceNodeResource
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.pojo.NodeAgentDetail
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import com.tencent.devops.environment.resources.ServiceNodeResourceImpl
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.Path
import jakarta.ws.rs.QueryParam
import org.jooq.DSLContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class NodeWorkspaceAgentServiceTest {
    private val context: DSLContext = mockk()
    private val nodes: NodeDao = mockk()
    private val agents: ThirdPartyAgentDao = mockk()
    private val service = NodeService(
        client = mockk(),
        dslContext = context,
        dockerConfigDao = mockk(),
        nodeDao = nodes,
        envDao = mockk(),
        envNodeDao = mockk(),
        thirdPartyAgentDao = agents,
        thirdPartyAgentActionDao = mockk(),
        slaveGatewayService = mockk(),
        environmentPermissionService = mockk(),
        slaveGatewayDao = mockk(),
        nodeTagDao = mockk(),
        nodeTagService = mockk(),
        authProjectApi = mockk(),
        pipelineAuthServiceCode = mockk(),
        nodeAgentRuntimeService = mockk()
    )

    @ParameterizedTest
    @EnumSource(AgentPropsSource::class)
    fun `all sources return the same brief detail without permission or online checks`(source: AgentPropsSource) {
        val agent = agent().apply {
            status = AgentStatus.IMPORT_EXCEPTION.status
            agentProps = """{"source":"${source.name}"}"""
        }
        every { agents.getAgentByWorkspaceName(context, "project", listOf("workspace")) } returns listOf(agent)
        every { nodes.get(context, "project", 456L) } returns TNodeRecord().apply { displayName = "node" }

        assertEquals(detail(), service.getNodeAgentDetailByWorkspaceName("project", "workspace"))
        verify(exactly = 1) { agents.getAgentByWorkspaceName(context, "project", listOf("workspace")) }
        verify(exactly = 1) { nodes.get(context, "project", 456L) }
    }

    @Test
    fun `missing agent returns null without querying nodes`() {
        every { agents.getAgentByWorkspaceName(context, "project", listOf("missing")) } returns emptyList()

        assertNull(service.getNodeAgentDetailByWorkspaceName("project", "missing"))
        verify(exactly = 0) { nodes.get(any(), any(), any()) }
    }

    @Test
    fun `workspace lookup always uses the requested project`() {
        every { agents.getAgentByWorkspaceName(context, "other", listOf("workspace")) } returns emptyList()

        assertNull(service.getNodeAgentDetailByWorkspaceName("other", "workspace"))
        verify(exactly = 1) { agents.getAgentByWorkspaceName(context, "other", listOf("workspace")) }
        verify(exactly = 0) { agents.getAgentByWorkspaceName(any(), null, any()) }
        verify(exactly = 0) { nodes.get(any(), any(), any()) }
    }

    @Test
    fun `missing node in the same project returns null`() {
        every { agents.getAgentByWorkspaceName(context, "project", listOf("workspace")) } returns listOf(agent())
        every { nodes.get(context, "project", 456L) } returns null

        assertNull(service.getNodeAgentDetailByWorkspaceName("project", "workspace"))
    }

    @Test
    fun `agent without a bound node returns null`() {
        val agent = agent().apply { nodeId = null }
        every { agents.getAgentByWorkspaceName(context, "project", listOf("workspace")) } returns listOf(agent)

        assertNull(service.getNodeAgentDetailByWorkspaceName("project", "workspace"))
        verify(exactly = 0) { nodes.get(any(), any(), any()) }
    }

    @Test
    fun `core resource preserves detail and null responses`() {
        val nodeService: NodeService = mockk()
        val resource = ServiceNodeResourceImpl(nodeService, mockk(), mockk())
        every { nodeService.getNodeAgentDetailByWorkspaceName("project", "workspace") } returns detail()
        every { nodeService.getNodeAgentDetailByWorkspaceName("project", "missing") } returns null

        assertEquals(detail(), resource.getNodeAgentDetailByWorkspaceName("user", "project", "workspace").data)
        assertNull(resource.getNodeAgentDetailByWorkspaceName("user", "project", "missing").data)
    }

    @Test
    fun `core route and parameters retain the existing service contract`() {
        val api = ServiceNodeResource::class.java
        val method = api.getMethod(
            "getNodeAgentDetailByWorkspaceName", String::class.java, String::class.java, String::class.java
        )
        assertEquals("/service/node", api.getAnnotation(Path::class.java).value)
        assertEquals("/get_node_agent_detail_by_workspaceName", method.getAnnotation(Path::class.java).value)
        assertNotNull(method.getAnnotation(GET::class.java))
        assertEquals(AUTH_HEADER_USER_ID, method.parameters[0].getAnnotation(HeaderParam::class.java).value)
        assertEquals("projectId", method.parameters[1].getAnnotation(QueryParam::class.java).value)
        assertEquals("workspaceName", method.parameters[2].getAnnotation(QueryParam::class.java).value)
    }

    private fun agent() = TEnvironmentThirdpartyAgentRecord().apply {
        id = 123L
        nodeId = 456L
        projectId = "project"
        ip = "127.0.0.1"
        createWorkspaceName = "workspace"
        agentType = "CREATE"
    }

    private fun detail() = NodeAgentDetail(
        agentHashId = HashUtil.encodeLongId(123L),
        displayName = "node",
        ip = "127.0.0.1",
        workspaceName = "workspace",
        nodeId = 456L
    )
}
