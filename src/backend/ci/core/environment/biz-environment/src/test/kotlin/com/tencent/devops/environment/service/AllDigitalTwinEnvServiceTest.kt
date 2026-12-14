package com.tencent.devops.environment.service

import com.tencent.devops.common.api.pojo.OS
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.auth.api.AuthProjectApi
import com.tencent.devops.common.auth.code.PipelineAuthServiceCode
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.EnvNodeDao
import com.tencent.devops.environment.dao.EnvTagDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.model.AgentProps
import com.tencent.devops.environment.model.EnvNode
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.AllCreateNodeEnv
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import com.tencent.devops.model.environment.tables.records.TEnvRecord
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class AllDigitalTwinEnvServiceTest {
    private val context: DSLContext = mockk()
    private val envs: EnvDao = mockk()
    private val envNodes: EnvNodeDao = mockk()
    private val envTags: EnvTagDao = mockk()
    private val agents: ThirdPartyAgentDao = mockk()
    private val auth: AuthProjectApi = mockk()
    private val authCode: PipelineAuthServiceCode = mockk()
    private val permissions: EnvironmentPermissionService = mockk()
    private val service = EnvService(
        dslContext = context,
        objectMapper = mockk(),
        dockerConfigDao = mockk(),
        envDao = envs,
        nodeDao = mockk(),
        envNodeDao = envNodes,
        envTagDao = envTags,
        envTagService = mockk(),
        thirdPartyAgentDao = agents,
        slaveGatewayService = mockk(),
        environmentPermissionService = permissions,
        envShareProjectDao = mockk(),
        envTagNodeEnableDao = mockk(),
        nodeService = mockk(),
        client = mockk(),
        authProjectApi = auth,
        pipelineAuthServiceCode = authCode,
        createEnvService = mockk(),
        envOperateLogService = mockk()
    )

    init {
        every { auth.checkProjectManager("user", authCode, "project") } returns true
        // 默认用户对全部节点有权限，单独的用例再收窄
        every { nodePermission(any()) } returns records().mapNotNull { it.nodeId }.toSet()
        every { envs.list(context, "project", any(), any(), any(), any(), any()) } returns emptyList()
        every { envNodes.listNodeIds(context, "project", any()) } returns emptyList()
        every { envTags.fetchTagEnvByNodeId(context, "project", any()) } returns emptyList()
        every { envs.fetchEnvMembershipsByNode(context, "project", any(), any(), any(), any()) } returns emptyList()
        // 模拟 SQL 侧按系统和来源过滤，SQL 与 Kotlin 解析规则的一致性由 AgentSourceSqlMysqlTest 保证
        every { agents.fetchCreateAgent(context, "project", any(), any()) } answers {
            filterAgents(records(), thirdArg(), arg(3))
        }
    }

    @Test
    fun `list counts only digital twins and preserves IDs OS order and permissions`() {
        val result = service.listEnvironmentCreate("user", "project", null, null, null)
        assertEquals(listOf(OS.WINDOWS, OS.LINUX, OS.MACOS), result.map { it.os })
        assertEquals(listOf(-2L, -3L, -4L), result.map { AllCreateNodeEnv.hashIdToId(it.envHashId) })
        assertEquals(listOf(3, 3, 3), result.map { it.nodeCount })
        result.forEach {
            assertEquals(AllCreateNodeEnv.name(it.os!!), it.name)
            assertEquals(true, it.canUse)
            assertEquals(false, it.canDelete)
        }
    }

    @ParameterizedTest
    @EnumSource(OS::class)
    fun `single built-in environment excludes desktop and devcloud nodes`(os: OS) {
        val envId = AllCreateNodeEnv.hashIdToId(AllCreateNodeEnv.hashId(os))!!
        val expected = expectedNodes(os).map { EnvNode(envId, it, true) }
        assertEquals(expected, service.fetchEnvNodes("project", envId, "user"))
        verify(exactly = 1) { agents.fetchCreateAgent(context, "project", os, twinSources) }
        verify(exactly = 0) { envs.list(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `batch membership uses one project query and matches single environment filtering`() {
        val expected = AllCreateNodeEnv.list().flatMap { env ->
            expectedNodes(env.os).map { EnvNode(env.id, it, true) }
        }
        assertEquals(expected, service.fetchEnvNodes("project", listOf(-2L, -3L, -4L, -2L), "user"))
        verify(exactly = 1) { agents.fetchCreateAgent(context, "project", null, twinSources) }
    }

    @ParameterizedTest
    @EnumSource(OS::class)
    fun `reverse lookup includes built-in environment only for digital twins`(os: OS) {
        records().filter { it.os == os.name }.forEach { agent ->
            every { agents.getAgentByWorkspaceName(context, "project", listOf("workspace")) } returns listOf(agent)
            val result = service.fetchAllNodeEnvList("user", "project", "workspace", false)
            val expected = if (agent.nodeId in expectedNodes(os)) listOf(AllCreateNodeEnv.hashId(os)) else emptyList()
            assertEquals(expected, result.map { it.hashId }, "${os.name}: ${agent.agentProps}")
        }
    }

    @Test
    fun `reverse lookup keeps ordinary environments for desktop and devcloud nodes`() {
        val env = TEnvRecord().apply {
            envId = 50L
            envName = "普通环境"
            projectId = "project"
            envType = "CREATE"
        }
        every { envs.fetchEnvMembershipsByNode(context, "project", any(), any(), any(), any()) } returns listOf(50L)
        every { envs.list(context, "project", any(), any(), any(), any(), any()) } returns listOf(env)
        records().filter { it.agentProps?.contains("CLOUD_DESKTOP_NODE") == true ||
            it.agentProps?.contains("DEVCLOUD") == true }.forEach { agent ->
            every { agents.getAgentByWorkspaceName(context, "project", listOf("workspace")) } returns listOf(agent)
            val result = service.fetchAllNodeEnvList("user", "project", "workspace", true)
            assertEquals(listOf(HashUtil.encodeLongId(50L)), result.map { it.hashId })
        }
    }

    @Test
    fun `reverse lookup uses unified membership with node OS and source`() {
        val agent = records().first { it.agentProps?.contains("CLOUD_DESKTOP_NODE") == true }
        every { agents.getAgentByWorkspaceName(context, "project", listOf("workspace")) } returns listOf(agent)
        every { envs.fetchEnvMembershipsByNode(context, "project", any(), any(), any(), any()) } returns
            listOf(50L, 60L)
        every { permissions.listEnvByPermissions("user", "project", setOf(AuthPermission.USE)) } returns
            mapOf(AuthPermission.USE to listOf(HashUtil.encodeLongId(60L)))
        every { envs.list(context, "project", any(), any(), any(), any(), any()) } answers {
            arg<Collection<Long>?>(5).orEmpty().map { id ->
                TEnvRecord().apply { envId = id; envName = "env-$id"; projectId = "project" }
            }
        }
        val result = service.fetchAllNodeEnvList("user", "project", "workspace", false)
        assertEquals(listOf(HashUtil.encodeLongId(60L)), result.map { it.hashId })
        verify(exactly = 1) {
            envs.fetchEnvMembershipsByNode(
                context, "project", agent.nodeId, NodeType.CREATE, agent.os, AgentPropsSource.CLOUD_DESKTOP_NODE
            )
        }
        verify(exactly = 0) { envNodes.listNodeIds(any(), any(), any()) }
        verify(exactly = 0) { envTags.fetchTagEnvByNodeId(any(), any(), any()) }
    }

    @Test
    fun `reverse lookup never adds built-in environment for non-create agents`() {
        val agent = records().first().apply { agentType = "IDLE" }
        every { agents.getAgentByWorkspaceName(context, "project", listOf("workspace")) } returns listOf(agent)
        assertTrue(service.fetchAllNodeEnvList("user", "project", "workspace", true).isEmpty())
    }

    @Test
    fun `non-admin still cannot list or resolve built-in environments`() {
        every { auth.checkProjectManager("user", authCode, "project") } returns false
        assertTrue(service.listEnvironmentCreate("user", "project", null, null, null).isEmpty())
        assertTrue(service.fetchEnvNodes("project", -2L, "user").isEmpty())
        val agent = records().first()
        every { agents.getAgentByWorkspaceName(context, "project", listOf("workspace")) } returns listOf(agent)
        assertTrue(service.fetchAllNodeEnvList("user", "project", "workspace", true).isEmpty())
    }

    @Test
    fun `digital twin subtype filter lists built-in environments while cloud desktop does not`() {
        val twins = service.listEnvironmentCreate("user", "project", null, null, null, CreateEnvType.IEG_IMATE)
        assertEquals(listOf(-2L, -3L, -4L), twins.map { AllCreateNodeEnv.hashIdToId(it.envHashId) })
        assertEquals(listOf(3, 3, 3), twins.map { it.nodeCount })
        val desktops = service.listEnvironmentCreate(
            "user", "project", null, null, null, CreateEnvType.CLOUD_DESKTOP_NODE
        )
        assertTrue(desktops.isEmpty())
    }

    @Test
    fun `built-in environments follow environment name search`() {
        val linux = AllCreateNodeEnv.name(OS.LINUX)
        val matched = service.listEnvironmentCreate("user", "project", linux.uppercase(), null, null)
        assertEquals(listOf(OS.LINUX), matched.map { it.os })
        assertTrue(service.listEnvironmentCreate("user", "project", "no-such-env", null, null).isEmpty())
    }

    @Test
    fun `built-in node count only includes nodes the user can view`() {
        val visible = setOf(expectedNodes(OS.WINDOWS).first(), expectedNodes(OS.MACOS).last())
        every { nodePermission(AuthPermission.VIEW) } returns visible
        val result = service.listEnvironmentCreate("user", "project", null, null, null)
        assertEquals(listOf(1, 0, 1), result.map { it.nodeCount })
    }

    @Test
    fun `built-in members are filtered by the requested node permission`() {
        val windows = expectedNodes(OS.WINDOWS)
        every { nodePermission(AuthPermission.VIEW) } returns windows.toSet()
        every { nodePermission(AuthPermission.USE) } returns setOf(windows.first())
        assertEquals(windows, service.fetchEnvNodes("project", -2L, "user", AuthPermission.VIEW).map { it.nodeId })
        assertEquals(listOf(windows.first()), service.fetchEnvNodes("project", -2L, "user").map { it.nodeId })
        val batch = service.fetchEnvNodes("project", listOf(-2L, -3L), "user", AuthPermission.USE)
        assertEquals(listOf(windows.first()), batch.map { it.nodeId })
    }

    @Test
    fun `internal resolution without user returns no built-in nodes to avoid privilege escalation`() {
        assertTrue(service.fetchEnvNodes("project", -3L, null).isEmpty())
        assertTrue(service.fetchEnvNodes("project", listOf(-2L, -3L, -4L), null).isEmpty())
        verify(exactly = 0) { auth.checkProjectManager(any(), any(), any()) }
        verify(exactly = 0) { permissions.listNodeByPermission(any(), any(), any(), any()) }
        verify(exactly = 0) { agents.fetchCreateAgent(any(), any(), any(), any()) }
        verify(exactly = 0) { envs.list(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `built-in environment name resolves from the localized display name`() {
        AllCreateNodeEnv.list().forEach {
            assertEquals(it.id, AllCreateNodeEnv.nameToId(AllCreateNodeEnv.name(it.os)))
            assertTrue(AllCreateNodeEnv.hasName(AllCreateNodeEnv.name(it.os)))
        }
        // 兼容老的“所有创作节点环境”名称
        assertEquals(-2L, AllCreateNodeEnv.nameToId("allNodeCreateEnv"))
        assertEquals(null, AllCreateNodeEnv.nameToId("normal-env"))
    }

    @Test
    fun `permission failures still return no built-in nodes`() {
        every { auth.checkProjectManager("user", authCode, "project") } throws IllegalStateException("auth unavailable")
        assertTrue(service.fetchEnvNodes("project", -2L, "user").isEmpty())
        verify(exactly = 0) { agents.fetchCreateAgent(any(), any(), any(), any()) }
    }

    @Test
    fun `missing source is treated as digital twin regardless of OS`() {
        val missing = records().filter { it.agentProps == null }
        every { agents.fetchCreateAgent(context, "project", null, any()) } answers {
            filterAgents(missing, null, arg(3))
        }
        val result = service.fetchEnvNodes("project", listOf(-2L, -3L, -4L), "user")
        val expected = missing.map { it.nodeId }.toSet()
        assertEquals(expected, result.map { it.nodeId }.toSet())
    }

    @Test
    fun `create env count keeps total and splits digital twin and cloud desktop`() {
        every { envs.fetchCreateEnvSourceCount(context, "project") } returns
            mapOf(null to 2, "IEG_IMATE" to 3, "CLOUD_DESKTOP_NODE" to 1)
        assertEquals(
            mapOf("CREATE" to 6, "IEG_IMATE" to 3, "CLOUD_DESKTOP_NODE" to 1),
            service.getEnvCount("project", true)
        )
        every { envs.fetchCreateEnvSourceCount(context, "empty") } returns emptyMap()
        assertEquals(mapOf("IEG_IMATE" to 0, "CLOUD_DESKTOP_NODE" to 0), service.getEnvCount("empty", true))
    }

    @Test
    fun `non-create env count is unchanged`() {
        every { envs.fetchEnvTypeCount(context, "project", false) } returns mapOf("BUILD" to 2, "DEV" to 1)
        assertEquals(mapOf("BUILD" to 2, "DEV" to 1), service.getEnvCount("project", null))
        assertEquals(mapOf("BUILD" to 2, "DEV" to 1), service.getEnvCount("project", false))
        verify(exactly = 0) { envs.fetchCreateEnvSourceCount(any(), any()) }
    }

    // 统一构造 mock 的创作流节点权限查询，避免重复的长参数列表
    private fun nodePermission(permission: AuthPermission) = permissions.listNodeByPermission(
        "user", "project", permission, AuthResourceType.CREATIVE_STREAM_NODE
    )

    private val twinSources = CreateEnvType.IEG_IMATE.toAgentSources()

    private fun filterAgents(
        agents: List<TEnvironmentThirdpartyAgentRecord>,
        os: OS?,
        sources: Collection<AgentPropsSource>?
    ) = agents.filter {
        (os == null || it.os == os.name) &&
            (sources == null || AgentProps.getSourceFromRecord(it.agentProps) in sources)
    }

    private fun expectedNodes(os: OS): List<Long> {
        // 依次为 REMOTEDEV、IEG_IMATE、未设置 source（统一视为 REMOTEDEV）的节点
        val base = os.ordinal * 10L
        return listOf(base + 1, base + 3, base + 5)
    }

    private fun records(): List<TEnvironmentThirdpartyAgentRecord> = OS.values().flatMap { os ->
        val sources = AgentPropsSource.values().map { it.name } + null
        sources.mapIndexed { index, source ->
            TEnvironmentThirdpartyAgentRecord().apply {
                id = os.ordinal * 10L + index + 1
                nodeId = id
                projectId = "project"
                this.os = os.name
                agentType = "CREATE"
                agentProps = source?.let { """{"source":"$it"}""" }
            }
        }
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun mockEnvironmentNames() {
            mockkObject(I18nUtil)
            every { I18nUtil.getCodeLanMessage(any()) } answers { firstArg<String>() }
        }

        @JvmStatic
        @AfterAll
        fun restoreEnvironmentNames() {
            unmockkObject(I18nUtil)
        }
    }
}
