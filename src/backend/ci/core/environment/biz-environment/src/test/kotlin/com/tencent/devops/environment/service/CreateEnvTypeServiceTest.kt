package com.tencent.devops.environment.service

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.OS
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.environment.constant.EnvironmentMessageCode
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.EnvTagDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.EnvCreateInfo
import com.tencent.devops.environment.pojo.NodeTagAddOrDeleteTagItem
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.environment.pojo.enums.EnvType
import com.tencent.devops.environment.pojo.enums.NodeSource
import com.tencent.devops.model.environment.tables.records.TEnvRecord
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.jooq.DSLContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CreateEnvTypeServiceTest {
    private val context: DSLContext = mockk()
    private val envDao: EnvDao = mockk()
    private val nodes: NodeDao = mockk()
    private val tags: EnvTagDao = mockk()
    private val agents: ThirdPartyAgentDao = mockk()
    private val permissions: EnvironmentPermissionService = mockk()
    private val nodeService: NodeService = mockk()
    private val service = EnvTagService(
        context, envDao, nodes, mockk(), tags, mockk(), agents, permissions, nodeService, mockk(), mockk(), mockk()
    )
    private val sources = listOf("REMOTEDEV", "IEG_IMATE", "CLOUD_DESKTOP_NODE", "DEVCLOUD")
    private val nodeIds = setOf(1L, 2L, 3L, 4L)
    private val records = sources.mapIndexed { index, source ->
        TEnvironmentThirdpartyAgentRecord().apply {
            nodeId = index + 1L
            os = "WINDOWS"
            agentType = "CREATE"
            agentProps = """{"source":"$source"}"""
        }
    }

    init {
        every { tags.fetchNodeTagValues(context, "project", setOf(11L)) } returns
            nodeIds.associateWith { mutableSetOf(11L) }
        every { agents.getAgentsByNodeIdsOrEmpty(context, any(), "project") } answers {
            val requested = secondArg<Collection<Long>>()
            records.filter { it.nodeId in requested }
        }
    }

    @Test
    fun `dynamic count uses one agent query per batch and matches environment types`() {
        val sources = listOf("IEG_IMATE", "CLOUD_DESKTOP_NODE", null, "REMOTEDEV", "DEVCLOUD")
        val envs = sources.mapIndexed { index, source ->
            TEnvRecord().apply {
                envId = index + 1L
                os = "WINDOWS"
                nodeSource = source
            }
        }
        every { tags.fetchEnvTagKeyValues(context, "project", any()) } returns
            envs.associate { it.envId to mapOf(1L to mutableSetOf(11L)) }
        assertEquals(mapOf(1L to 2, 2L to 1, 3L to 4, 4L to 0, 5L to 0),
            service.getCreateTagNodeCount("project", envs, nodeIds))
        assertEquals(mapOf(1L to 1, 2L to 1, 3L to 3, 4L to 0, 5L to 0),
            service.getCreateTagNodeCount("project", envs, setOf(1L, 3L, 4L)))
        verify(exactly = 1) { agents.getAgentsByNodeIdsOrEmpty(context, nodeIds, "project") }
        verify(exactly = 1) { agents.getAgentsByNodeIdsOrEmpty(context, setOf(1L, 3L, 4L), "project") }
        verify(exactly = 0) { agents.getCreateAgentsByNodeIdsWithOs(any(), any(), any()) }
        verify(exactly = 0) { agents.getAgentsByNodeIds(any(), any(), any()) }
    }

    @Test
    fun `dynamic count still excludes non-create agents missing OS and mismatched OS`() {
        records[0].agentType = "IDLE"
        records[1].os = null
        records[2].os = "LINUX"
        val envs = listOf(
            TEnvRecord().apply { envId = 1L; os = "WINDOWS"; nodeSource = "IEG_IMATE" },
            TEnvRecord().apply { envId = 2L; os = "LINUX"; nodeSource = "CLOUD_DESKTOP_NODE" },
            TEnvRecord().apply { envId = 3L; os = "WINDOWS" }
        )
        every { tags.fetchEnvTagKeyValues(context, "project", any()) } returns
            envs.associate { it.envId to mapOf(1L to mutableSetOf(11L)) }

        assertEquals(mapOf(1L to 0, 2L to 1, 3L to 1), service.getCreateTagNodeCount("project", envs, nodeIds))
        verify(exactly = 1) { agents.getAgentsByNodeIdsOrEmpty(context, nodeIds, "project") }
    }

    @Test
    fun `empty environments or permissions do not query tags or agents`() {
        assertTrue(service.getCreateTagNodeCount("project", emptyList(), nodeIds).isEmpty())
        assertTrue(service.getCreateTagNodeCount("project", listOf(TEnvRecord()), emptySet()).isEmpty())
        verify { tags wasNot Called }
        verify { agents wasNot Called }
    }

    @Test
    fun `unmatched or unauthorized tag candidates do not query agents`() {
        val envs = listOf(TEnvRecord().apply { envId = 1L; os = "WINDOWS" })
        every { tags.fetchEnvTagKeyValues(context, "project", any()) } returns
            mapOf(1L to mapOf(1L to mutableSetOf(11L)))
        assertTrue(service.getCreateTagNodeCount("project", envs, setOf(99L)).isEmpty())

        every { tags.fetchNodeTagValues(context, "project", setOf(11L)) } returns emptyMap()
        assertTrue(service.getCreateTagNodeCount("project", envs, nodeIds).isEmpty())
        verify { agents wasNot Called }
    }

    @Test
    fun `dynamic preview converts each environment type to its accepted node sources`() {
        every { permissions.checkEnvPermission("user", "project", AuthPermission.VIEW) } returns true
        every { nodes.listAllByIds(context, "project", any()) } returns nodeIds.map { id ->
            TNodeRecord().apply {
                nodeId = id
                nodeType = "CREATE"
            }
        }
        val selected = slot<List<TNodeRecord>>()
        every { nodeService.formatNodeWithPermissions("user", "project", capture(selected), any(), null) } returns
            emptyList()
        listOf(CreateEnvType.IEG_IMATE to listOf(1L, 2L), CreateEnvType.CLOUD_DESKTOP_NODE to listOf(3L)).forEach {
                (type, expected) ->
            service.previewTagEnvNodes("user", "project", 1, 20, true, type,
                tags = listOf(NodeTagAddOrDeleteTagItem(1, 11)))
            assertEquals(expected, selected.captured.map { it.nodeId })
        }
    }

    @Test
    fun `dynamic preview filters by OS in creative mode and ignores OS for ordinary nodes`() {
        records[1].os = "LINUX"
        every { permissions.checkEnvPermission("user", "project", AuthPermission.VIEW) } returns true
        every { nodes.listAllByIds(context, "project", any()) } returns nodeIds.map { id ->
            TNodeRecord().apply {
                nodeId = id
                nodeType = if (id == 4L) "THIRDPARTY" else "CREATE"
            }
        }
        val selected = slot<List<TNodeRecord>>()
        every { nodeService.formatNodeWithPermissions("user", "project", capture(selected), any(), null) } returns
            emptyList()
        val tagItems = listOf(NodeTagAddOrDeleteTagItem(1, 11))

        // 系统与节点类型同时生效
        service.previewTagEnvNodes("user", "project", 1, 20, true, CreateEnvType.IEG_IMATE, OS.WINDOWS, tagItems)
        assertEquals(listOf(1L), selected.captured.map { it.nodeId })
        // 只传系统也按系统过滤
        service.previewTagEnvNodes("user", "project", 1, 20, true, null, OS.LINUX, tagItems)
        assertEquals(listOf(2L), selected.captured.map { it.nodeId })
        verify(exactly = 2) { agents.getAgentsByNodeIdsOrEmpty(context, nodeIds, "project") }

        // 普通节点模式下 os 不生效，也不查询 Agent
        service.previewTagEnvNodes("user", "project", 1, 20, false, null, OS.LINUX, tagItems)
        assertEquals(listOf(4L), selected.captured.map { it.nodeId })
        verify(exactly = 2) { agents.getAgentsByNodeIdsOrEmpty(any(), any(), any()) }
    }

    @Test
    fun `non-creative environment still rejects creative environment subtype before creation`() {
        every { permissions.checkEnvPermission("user", "project", AuthPermission.CREATE) } returns true
        val environmentService = EnvService(
            dslContext = context,
            objectMapper = mockk(),
            dockerConfigDao = mockk(),
            envDao = envDao,
            nodeDao = nodes,
            envNodeDao = mockk(),
            envTagDao = tags,
            envTagService = service,
            thirdPartyAgentDao = agents,
            slaveGatewayService = mockk(),
            environmentPermissionService = permissions,
            envShareProjectDao = mockk(),
            envTagNodeEnableDao = mockk(),
            nodeService = nodeService,
            client = mockk(),
            authProjectApi = mockk(),
            pipelineAuthServiceCode = mockk(),
            createEnvService = mockk(),
            envOperateLogService = mockk()
        )
        CreateEnvType.values().forEach { type ->
            val info = EnvCreateInfo("env", "", EnvType.BUILD, envVars = null, source = NodeSource.EXISTING,
                nodeHashIds = null, nodeTags = null, os = OS.WINDOWS, nodeSource = type)
            val error = assertThrows(ErrorCodeException::class.java) {
                environmentService.createEnvironment("user", "project", info)
            }
            assertEquals(EnvironmentMessageCode.ERROR_ENV_NODE_SOURCE_ONLY_CREATE, error.errorCode)
        }
        verify(exactly = 0) { envDao.isNameExist(any(), any(), any(), any()) }
    }
}
