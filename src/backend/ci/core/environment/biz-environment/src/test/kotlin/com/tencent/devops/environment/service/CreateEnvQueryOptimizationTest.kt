package com.tencent.devops.environment.service

import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.client.Client
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.EnvNodeDao
import com.tencent.devops.environment.dao.EnvTagNodeEnableDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.model.EnvNode
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.model.environment.tables.TEnvTagNodeEnable
import com.tencent.devops.model.environment.tables.records.TEnvNodeRecord
import com.tencent.devops.model.environment.tables.records.TEnvRecord
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class CreateEnvQueryOptimizationTest {
    private val context: DSLContext = mockk()
    private val client: Client = mockk()
    private val envs: EnvDao = mockk()
    private val envNodes: EnvNodeDao = mockk()
    private val nodes: NodeDao = mockk()
    private val agents = spyk(ThirdPartyAgentDao())
    private val tagService: EnvTagService = mockk()
    private val tagNodeEnable: EnvTagNodeEnableDao = mockk()
    private val permissions: EnvironmentPermissionService = mockk()
    private val service = EnvService(
        dslContext = context,
        objectMapper = mockk(),
        dockerConfigDao = mockk(),
        envDao = envs,
        nodeDao = nodes,
        envNodeDao = envNodes,
        envTagDao = mockk(),
        envTagService = tagService,
        thirdPartyAgentDao = agents,
        slaveGatewayService = mockk(),
        environmentPermissionService = permissions,
        envShareProjectDao = mockk(),
        envTagNodeEnableDao = tagNodeEnable,
        nodeService = mockk(),
        client = client,
        authProjectApi = mockk(),
        pipelineAuthServiceCode = mockk(),
        createEnvService = mockk(),
        envOperateLogService = mockk()
    )

    @Test
    fun `empty environment list queries once without touching other services`() {
        every { listFilteredEnvironments() } returns emptyList()

        assertTrue(listCloudEnvironments().isEmpty())

        verify(exactly = 1) { listFilteredEnvironments() }
        verify { client wasNot Called }
    }

    @Test
    fun `environment without OS is listed as is and never repaired or reloaded`() {
        every { listFilteredEnvironments() } returns listOf(environment(10L, null), environment(20L, "WINDOWS"))
        every { permissions.listEnvByPermissions("user", "project", any()) } returns emptyMap()

        assertTrue(listCloudEnvironments().isEmpty())

        verify(exactly = 1) { listFilteredEnvironments() }
        verify { client wasNot Called }
    }

    @Test
    fun `environment without OS matches no creative node and environments are loaded once`() {
        every { envs.list(context, "project", any(), any(), any(), any(), any()) } returns
            listOf(environment(10L, null))
        every { tagNodeEnable.listEnvNodeEnable(context, "project", emptySet()) } returns
            DSL.using(SQLDialect.MYSQL).newResult(TEnvTagNodeEnable.T_ENV_TAG_NODE_ENABLE)
        every { tagService.batchEnvTagNode("project", emptySet()) } returns emptyMap()
        every { envNodes.list(context, "project", any()) } returns listOf(TEnvNodeRecord().apply {
            envId = 10L
            nodeId = 100L
            enableNode = true
        })
        every { nodes.listByIds(context, "project", any()) } returns
            listOf(TNodeRecord().apply { nodeId = 100L; nodeType = "CREATE" })
        every {
            permissions.listNodeByPermission("user", "project", any(), AuthResourceType.CREATIVE_STREAM_NODE)
        } returns setOf(100L)
        every { agents.getAgentsByNodeIdsOrEmpty(context, listOf(100L), "project") } returns listOf(
            TEnvironmentThirdpartyAgentRecord().apply {
                nodeId = 100L
                os = "WINDOWS"
                agentProps = """{"source":"CLOUD_DESKTOP_NODE"}"""
            }
        )

        assertTrue(service.fetchEnvNodes("project", 10L, "user").isEmpty())
        verify(exactly = 1) { envs.list(any(), any(), any(), any(), any(), any(), any()) }
        verify { client wasNot Called }
    }

    @ParameterizedTest
    @EnumSource(value = AuthPermission::class, names = ["VIEW", "USE"])
    fun `creative members without requested node permission return empty without an agent query`(
        permission: AuthPermission
    ) {
        mockMembers(includeBuild = false)

        assertTrue(service.fetchEnvNodes("project", 10L, "user", permission).isEmpty())

        verify(exactly = 1) {
            permissions.listNodeByPermission("user", "project", permission, AuthResourceType.CREATIVE_STREAM_NODE)
        }
        verify(exactly = 1) { agents.getAgentsByNodeIdsOrEmpty(context, emptyList(), "project") }
        verify(exactly = 0) { agents.getAgentsByNodeIds(any(), any(), any()) }
        verify { context wasNot Called }
    }

    @Test
    fun `empty creative permissions do not remove ordinary environment members`() {
        mockMembers(includeBuild = true)

        assertEquals(listOf(EnvNode(20L, 200L, true)), service.fetchEnvNodes("project", listOf(10L, 20L), "user"))
        verify(exactly = 1) { agents.getAgentsByNodeIdsOrEmpty(context, emptyList(), "project") }
        verify(exactly = 0) { agents.getAgentsByNodeIds(any(), any(), any()) }
        verify { context wasNot Called }
    }

    private fun listFilteredEnvironments() = envs.list(
        context, "project", "cloud", listOf("CREATE"), null, null, CreateEnvType.CLOUD_DESKTOP_NODE
    )

    private fun listCloudEnvironments() = service.listEnvironmentCreate(
        "user", "project", "cloud", null, null, CreateEnvType.CLOUD_DESKTOP_NODE
    )

    private fun environment(id: Long, system: String?) = TEnvRecord().apply {
        envId = id
        projectId = "project"
        envType = "CREATE"
        envNodeType = "NODE"
        os = system
        nodeSource = "CLOUD_DESKTOP_NODE"
    }

    private fun mockMembers(includeBuild: Boolean) {
        val environments = mutableListOf(environment(10L, "WINDOWS"))
        val memberships = mutableListOf(TEnvNodeRecord().apply {
            envId = 10L
            nodeId = 100L
            enableNode = true
        })
        val nodeRecords = mutableListOf(TNodeRecord().apply {
            nodeId = 100L
            nodeType = "CREATE"
        })
        if (includeBuild) {
            environments.add(environment(20L, "WINDOWS").apply { envType = "BUILD"; nodeSource = null })
            memberships.add(TEnvNodeRecord().apply { envId = 20L; nodeId = 200L; enableNode = true })
            nodeRecords.add(TNodeRecord().apply { nodeId = 200L; nodeType = "THIRDPARTY" })
        }
        every { envs.list(context, "project", any(), any(), any(), any(), any()) } returns environments
        every { tagNodeEnable.listEnvNodeEnable(context, "project", emptySet()) } returns
            DSL.using(SQLDialect.MYSQL).newResult(TEnvTagNodeEnable.T_ENV_TAG_NODE_ENABLE)
        every { tagService.batchEnvTagNode("project", emptySet()) } returns emptyMap()
        every { envNodes.list(context, "project", any()) } returns memberships
        every { nodes.listByIds(context, "project", any()) } returns nodeRecords
        every {
            permissions.listNodeByPermission("user", "project", any(), AuthResourceType.CREATIVE_STREAM_NODE)
        } returns emptySet()
    }
}
