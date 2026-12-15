package com.tencent.devops.environment.service

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.OS
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthProjectApi
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.auth.code.PipelineAuthServiceCode
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.environment.constant.EnvironmentMessageCode
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.EnvNodeDao
import com.tencent.devops.environment.dao.EnvTagNodeEnableDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.model.EnvNode
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.AllCreateNodeEnv
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.pojo.envOperate.EnvOperateContent
import com.tencent.devops.environment.pojo.envOperate.EnvOperateName
import com.tencent.devops.environment.pojo.envOperate.EnvOperateOrigin
import com.tencent.devops.model.environment.tables.TEnvironmentThirdpartyAgent
import com.tencent.devops.model.environment.tables.records.TEnvNodeRecord
import com.tencent.devops.model.environment.tables.records.TEnvRecord
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import io.mockk.verifyOrder
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

/** 单环境节点分页查询：环境解析、权限、节点权限透传以及计数与筛选一致。 */
class ListEnvNodesServiceTest {
    private val context: DSLContext = mockk()
    private val envs: EnvDao = mockk()
    private val envNodes: EnvNodeDao = mockk()
    private val nodes: NodeDao = mockk()
    private val agents: ThirdPartyAgentDao = mockk()
    private val tagService: EnvTagService = mockk()
    private val tagNodeEnable: EnvTagNodeEnableDao = mockk()
    private val permissions: EnvironmentPermissionService = mockk()
    private val auth: AuthProjectApi = mockk()
    private val authCode: PipelineAuthServiceCode = mockk()
    private val nodeSpecs: NodeSpecService = mockk(relaxed = true)
    private val logs: EnvOperateLogService = mockk(relaxUnitFun = true)
    private val runtimeService = NodeAgentRuntimeService(context, agents, nodeSpecs)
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
        slaveGatewayService = mockk(relaxed = true),
        environmentPermissionService = permissions,
        envShareProjectDao = mockk(),
        envTagNodeEnableDao = tagNodeEnable,
        nodeService = mockk(),
        client = mockk(),
        authProjectApi = auth,
        pipelineAuthServiceCode = authCode,
        createEnvService = mockk(),
        envOperateLogService = logs,
        nodeAgentRuntimeService = runtimeService
    )
    private val env = TEnvRecord().apply {
        envId = 10L
        envName = "build-env"
        projectId = "project"
        envType = "BUILD"
        envNodeType = "NODE"
    }
    private val hashId = HashUtil.encodeLongId(10L)

    init {
        every { envs.getOrNull(context, "project", 10L) } returns env
        every { envs.getByEnvName(context, "project", "build-env") } returns env
        every { envs.getByEnvName(context, "project", "missing") } returns null
        every { permissions.checkEnvPermission("user", "project", 10L, AuthPermission.VIEW) } returns true
        every { envNodes.listStaticMembers(context, "project", mapOf(10L to NodeType.THIRDPARTY)) } returns
            listOf(EnvNode(10L, 101L, true), EnvNode(10L, 102L, false))
        every { tagService.batchEnvTagNode("project", emptySet()) } returns emptyMap()
        every { envNodes.list(context, "project", listOf(10L)) } returns listOf(101L, 102L).map {
            TEnvNodeRecord().apply { envId = 10L; nodeId = it; enableNode = it == 101L }
        }
        every { nodes.listByIds(context, "project", any()) } returns listOf(node(101L), node(102L))
        every {
            nodes.listNodesByIdListWithPageLimit(context, "project", "ip", null, null, NodeStatus.NORMAL, 10, 10, any())
        } returns listOf(node(102L))
        every {
            nodes.countNodesByIdList(context, "project", setOf(101L, 102L), "ip", null, null, NodeStatus.NORMAL)
        } returns 1L
        every { agents.getAgentsByNodeIds(context, listOf(102L), "project") } returns
            DSL.using(SQLDialect.MYSQL).newResult(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT)
    }

    @Test
    fun `single environment page uses filtered count and requested node permission`() {
        val page = service.listEnvNodes(
            "user", "project", hashId, null, "ip", null, null, NodeStatus.NORMAL, 2, 10, AuthPermission.USE
        )
        assertEquals(1L, page.count)
        assertEquals(2, page.page)
        assertEquals(10, page.pageSize)
        assertEquals(listOf(HashUtil.encodeLongId(102L)), page.records.map { it.nodeHashId })
        assertEquals(false, page.records.single().envEnableNode)
        verify(exactly = 1) { envs.getOrNull(context, "project", 10L) }
        verify(exactly = 1) { nodes.countNodesByIdList(any(), any(), any(), any(), any(), any(), any()) }
        verify(exactly = 0) { envNodes.list(any(), any(), any()) }
        verify(exactly = 0) { nodes.listByIds(context, "project", any()) }
        verify(exactly = 0) { tagNodeEnable.listEnvNodeEnable(any(), any(), any()) }
        verify(exactly = 0) { envs.list(any(), any(), any(), any(), any(), any(), any()) }
        verify(exactly = 0) { permissions.listNodeByPermission(any(), any(), any(), any()) }
        verify(exactly = 0) { auth.checkProjectManager(any(), any(), any()) }
        verify(exactly = 0) { nodes.countByNodeIdList(any(), any(), any()) }
    }

    @Test
    fun `short and empty first pages use the filtered size but a full page needs a count`() {
        every {
            nodes.listNodesByIdListWithPageLimit(context, "project", "ip", null, null, NodeStatus.NORMAL, 10, 0, any())
        } returnsMany listOf(listOf(node(102L)), emptyList())
        every {
            nodes.listNodesByIdListWithPageLimit(context, "project", "ip", null, null, NodeStatus.NORMAL, 1, 0, any())
        } returns listOf(node(102L))
        every {
            nodes.countNodesByIdList(context, "project", setOf(101L, 102L), "ip", null, null, NodeStatus.NORMAL)
        } returns 2L

        fun firstPage(size: Int) = service.listEnvNodes(
            "user", "project", hashId, null, "ip", null, null, NodeStatus.NORMAL, 1, size, AuthPermission.VIEW
        )
        assertEquals(1L, firstPage(10).count)
        assertEquals(0L, firstPage(10).count)
        verify(exactly = 0) { nodes.countNodesByIdList(any(), any(), any(), any(), any(), any(), any()) }
        assertEquals(2L, firstPage(1).count)
        verify(exactly = 1) { nodes.countNodesByIdList(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `removal captures member names before deleting and cleans stale links without logging them`() {
        val ids = listOf(101L, 102L, 103L)
        every { permissions.checkEnvPermission("user", "project", 10L, AuthPermission.EDIT) } returns true
        every { envNodes.listNodesForRemoval(context, "project", 10L, ids) } returns listOf(
            node(102L).apply { displayName = "builder" },
            node(101L).apply { displayName = " "; nodeIp = "127.0.0.1" }
        ) andThen emptyList()
        every { envNodes.batchDeleteEnvNode(context, "project", 10L, ids) } returns Unit
        val hashes = ids.map { HashUtil.encodeLongId(it) }
        repeat(2) { service.deleteEnvNodes("user", "project", hashId, hashes, EnvOperateOrigin.WEB) }

        verifyOrder {
            envNodes.listNodesForRemoval(context, "project", 10L, ids)
            envNodes.batchDeleteEnvNode(context, "project", 10L, ids)
            logs.batchAddOperateLog(
                "project", 10L, EnvOperateOrigin.WEB, EnvOperateName.REMOVE_NODE,
                listOf(EnvOperateContent(null, 1, "builder"), EnvOperateContent(null, 1, "127.0.0.1")), "user"
            )
            envNodes.listNodesForRemoval(context, "project", 10L, ids)
            envNodes.batchDeleteEnvNode(context, "project", 10L, ids)
        }
        verify(exactly = 1) { logs.batchAddOperateLog(any(), any(), any(), any(), any(), any()) }
        verify(exactly = 0) { nodes.listAllByIds(any(), any(), any()) }
    }

    @Test
    fun `unpaged extended search uses the filtered list size without a count query`() {
        every {
            nodes.listNodesWithPageLimitAndSearchCondition(
                dslContext = context, projectId = "project", limit = null, offset = null,
                nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
                nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
                latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = null, collation = null, tagValueIds = null, nodeIds = listOf(101L, 102L),
                parallelTaskCount = "4", includeAllNodeTypes = true, defaultOrderByNodeIdDesc = true
            )
        } returns listOf(node(102L))

        val page = service.listEnvNodes(
            "user", "project", hashId, null, null, null, null, null, -1, 20, AuthPermission.VIEW,
            parallelTaskCount = "4"
        )

        assertEquals(1L, page.count)
        assertEquals(listOf(HashUtil.encodeLongId(102L)), page.records.map { it.nodeHashId })
    }

    @Test
    fun `empty later page of extended search still counts matching nodes`() {
        every {
            nodes.listNodesWithPageLimitAndSearchCondition(
                dslContext = context, projectId = "project", limit = 20, offset = 20,
                nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
                nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
                latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = null, collation = null, tagValueIds = null, nodeIds = listOf(101L, 102L),
                parallelTaskCount = "4", includeAllNodeTypes = true, defaultOrderByNodeIdDesc = true
            )
        } returns emptyList()
        every {
            nodes.countForAuthWithSearchCondition(
                dslContext = context, projectId = "project", nodeIp = null, displayName = null, createdUser = null,
                lastModifiedUser = null, keywords = null, nodeType = null, nodeStatus = null, agentVersion = null,
                osName = null, latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = null, collation = null, tagValueIds = null, nodeIds = listOf(101L, 102L),
                parallelTaskCount = "4", includeAllNodeTypes = true
            )
        } returns 1

        val page = service.listEnvNodes(
            "user", "project", hashId, null, null, null, null, null, 2, 20, AuthPermission.VIEW,
            parallelTaskCount = "4"
        )
        assertTrue(page.records.isEmpty())
        assertEquals(1L, page.count)
    }

    @Test
    fun `environment name resolves to the same environment`() {
        val page = service.listEnvNodes(
            "user", "project", null, "build-env", "ip", null, null, NodeStatus.NORMAL, 2, 10, AuthPermission.VIEW
        )
        assertEquals(1L, page.count)
        verify(exactly = 1) { envs.getByEnvName(context, "project", "build-env") }
        verify(exactly = 0) { envs.getOrNull(any(), any(), any()) }
        verify(exactly = 0) { envs.list(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `missing or unknown environment reports a clear error`() {
        val empty = assertThrows(ErrorCodeException::class.java) {
            service.listEnvNodes("user", "project", " ", "", null, null, null, null, 1, 20, AuthPermission.VIEW)
        }
        assertEquals(EnvironmentMessageCode.ERROR_ENV_ID_NULL, empty.errorCode)
        val missing = assertThrows(ErrorCodeException::class.java) {
            service.listEnvNodes("user", "project", null, "missing", null, null, null, null, 1, 20, AuthPermission.VIEW)
        }
        assertEquals(EnvironmentMessageCode.ERROR_ENV_NOT_EXISTS, missing.errorCode)
    }

    @Test
    fun `environment view permission is required before nodes are loaded`() {
        every { permissions.checkEnvPermission("user", "project", 10L, AuthPermission.VIEW) } returns false
        val error = assertThrows(ErrorCodeException::class.java) {
            service.listEnvNodes("user", "project", hashId, null, null, null, null, null, 1, 20, AuthPermission.USE)
        }
        assertEquals(EnvironmentMessageCode.ERROR_ENV_NO_VIEW_PERMISSSION, error.errorCode)
        verify(exactly = 0) { envNodes.list(any(), any(), any()) }
        verify(exactly = 0) { envNodes.listStaticMembers(any(), any(), any()) }
    }

    @Test
    fun `built-in environment by display name requires project manager`() {
        val name = AllCreateNodeEnv.name(OS.LINUX)
        every { auth.checkProjectManager("user", authCode, "project") } returns false
        assertThrows(ErrorCodeException::class.java) {
            service.listEnvNodes("user", "project", null, name, null, null, null, null, 1, 20, AuthPermission.VIEW)
        }
        verify(exactly = 1) { auth.checkProjectManager("user", authCode, "project") }
        verify(exactly = 0) { permissions.listNodeByPermission(any(), any(), any(), any()) }
        clearMocks(auth, answers = false)
        every { auth.checkProjectManager("user", authCode, "project") } returns true
        every {
            permissions.listNodeByPermission(
                "user", "project", AuthPermission.VIEW, AuthResourceType.CREATIVE_STREAM_NODE
            )
        } returns emptySet()
        val page = service.listEnvNodes(
            "user", "project", null, name, null, null, null, null, 3, 5, AuthPermission.VIEW
        )
        assertEquals(0L, page.count)
        assertEquals(3, page.page)
        assertTrue(page.records.isEmpty())
        verify(exactly = 1) { auth.checkProjectManager("user", authCode, "project") }
        verify(exactly = 0) { envs.list(any(), any(), any(), any(), any(), any(), any()) }
        verify(exactly = 0) { agents.fetchCreateAgent(any(), any(), any(), any()) }
        verify(exactly = 0) { nodes.countNodesByIdList(any(), any(), any(), any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @EnumSource(value = AuthPermission::class, names = ["VIEW", "USE"])
    fun `creative environment reuses its record and keeps requested node permission`(permission: AuthPermission) {
        env.envType = "CREATE"
        env.os = "WINDOWS"
        env.nodeSource = "IEG_IMATE"
        every { nodes.listByIds(context, "project", any()) } returns listOf(101L, 102L).map {
            node(it).apply { nodeType = "CREATE" }
        }
        every {
            permissions.listNodeByPermission("user", "project", permission, AuthResourceType.CREATIVE_STREAM_NODE)
        } returns setOf(101L, 102L)
        every { agents.getAgentsByNodeIdsOrEmpty(context, listOf(101L, 102L), "project") } returns
            listOf(101L, 102L).map {
                TEnvironmentThirdpartyAgentRecord().apply {
                    nodeId = it
                    os = "WINDOWS"
                    agentProps = """{"source":"IEG_IMATE"}"""
                }
            }

        val page = service.listEnvNodes(
            "user", "project", hashId, null, "ip", null, null, NodeStatus.NORMAL, 2, 10, permission
        )

        assertEquals(1L, page.count)
        assertEquals(listOf(HashUtil.encodeLongId(102L)), page.records.map { it.nodeHashId })
        verify(exactly = 1) { envs.getOrNull(context, "project", 10L) }
        verify(exactly = 0) { envs.list(any(), any(), any(), any(), any(), any(), any()) }
        verify(exactly = 1) {
            permissions.listNodeByPermission("user", "project", permission, AuthResourceType.CREATIVE_STREAM_NODE)
        }
    }

    @ParameterizedTest
    @EnumSource(value = AuthPermission::class, names = ["VIEW", "USE"])
    fun `built-in environment checks manager once and still filters node permission`(permission: AuthPermission) {
        every { auth.checkProjectManager("user", authCode, "project") } returns true
        every {
            permissions.listNodeByPermission("user", "project", permission, AuthResourceType.CREATIVE_STREAM_NODE)
        } returns setOf(102L)
        every {
            agents.fetchCreateAgent(context, "project", OS.LINUX, CreateEnvType.IEG_IMATE.toAgentSources())
        } returns listOf(101L, 102L).map {
            TEnvironmentThirdpartyAgentRecord().apply { nodeId = it; os = "LINUX" }
        }
        every {
            nodes.countNodesByIdList(context, "project", setOf(102L), "ip", null, null, NodeStatus.NORMAL)
        } returns 1L

        val page = service.listEnvNodes(
            "user", "project", AllCreateNodeEnv.hashId(OS.LINUX), null,
            "ip", null, null, NodeStatus.NORMAL, 2, 10, permission
        )

        assertEquals(1L, page.count)
        assertEquals(listOf(HashUtil.encodeLongId(102L)), page.records.map { it.nodeHashId })
        assertEquals(true, page.records.single().envEnableNode)
        verify(exactly = 1) { auth.checkProjectManager("user", authCode, "project") }
        verify(exactly = 1) {
            permissions.listNodeByPermission("user", "project", permission, AuthResourceType.CREATIVE_STREAM_NODE)
        }
        verify(exactly = 1) {
            nodes.listNodesByIdListWithPageLimit(
                context, "project", "ip", null, null, NodeStatus.NORMAL, 10, 10, setOf(102L)
            )
        }
        verify(exactly = 0) { envs.list(any(), any(), any(), any(), any(), any(), any()) }
        verify(exactly = 0) { envs.getOrNull(any(), any(), any()) }
    }

    @Test
    fun `environment node list fills agent version runtime specs and supports filter and sort`() {
        val nodeRecord = node(102L).apply { agentVersion = "v4.2.0-beta.126" }
        val agentRecord = TEnvironmentThirdpartyAgentRecord().apply {
            id = 5001L
            nodeId = 102L
            status = 1
            parallelTaskCount = null
            dockerParallelTaskCount = 4
        }
        val agentResult = DSL.using(SQLDialect.MYSQL)
            .newResult(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT)
            .apply { add(agentRecord) }
        every { agents.getAgentsByNodeIds(context, listOf(102L), "project") } returns agentResult
        val specRecord = com.tencent.devops.model.environment.tables.records.TNodeSpecRecord().apply {
            projectId = "project"
            nodeId = 102L
            ncpus = 8
            memTotalDisplay = "15.4 GB"
            memTotalBytes = 16535624089L
            busyTaskSize = 1
            dockerBusyTaskSize = 0
        }
        every { nodeSpecs.listByNodeIds("project", listOf(102L)) } returns mapOf(102L to specRecord)
        every {
            nodes.listNodesWithPageLimitAndSearchCondition(
                dslContext = context,
                projectId = "project",
                limit = 20,
                offset = 0,
                nodeIp = null,
                displayName = null,
                createdUser = null,
                lastModifiedUser = null,
                keywords = null,
                nodeType = null,
                nodeStatus = null,
                agentVersion = "v4.2.0",
                osName = null,
                latestBuildPipelineId = null,
                latestBuildTimeStart = null,
                latestBuildTimeEnd = null,
                sortType = NodeAgentRuntimeService.SORT_BUSY_TASK_SIZE,
                collation = "DESC",
                tagValueIds = null,
                nodeIds = listOf(101L, 102L),
                parallelTaskCount = "DEFAULT",
                dockerParallelTaskCount = "4",
                ncpus = 8,
                memTotal = "15.4",
                includeAllNodeTypes = true,
                defaultOrderByNodeIdDesc = true
            )
        } returns listOf(nodeRecord)

        val page = service.listEnvNodes(
            userId = "user",
            projectId = "project",
            envHashId = hashId,
            envName = null,
            nodeIp = null,
            displayName = null,
            createdUser = null,
            nodeStatus = null,
            page = 1,
            pageSize = 20,
            nodePermission = AuthPermission.VIEW,
            agentVersion = "v4.2.0",
            parallelTaskCount = "DEFAULT",
            dockerParallelTaskCount = "4",
            ncpus = 8,
            memTotal = "15.4",
            sortType = NodeAgentRuntimeService.SORT_BUSY_TASK_SIZE,
            collation = "DESC"
        )
        assertEquals(1L, page.count)
        val item = page.records.single()
        assertEquals("v4.2.0-beta.126", item.agentVersion)
        assertEquals(1, item.busyTaskSize)
        assertNull(item.parallelTaskCount)
        assertEquals(true, item.parallelTaskCountDefault)
        assertEquals(0, item.dockerBusyTaskSize)
        assertEquals(4, item.dockerParallelTaskCount)
        assertEquals(false, item.dockerParallelTaskCountDefault)
        assertEquals(8, item.ncpus)
        assertEquals("15.4 GB", item.memTotal)

        // page = -1 全量查询仍保留 agentVersion，但不额外查询 T_NODE_SPEC
        clearMocks(nodeSpecs, answers = false)
        every { nodes.listByIds(context, "project", any(), any(), any(), any(), any()) } returns listOf(nodeRecord)
        val fullPage = service.listEnvNodes(
            "user", "project", hashId, null, null, null, null, null, -1, 20, AuthPermission.VIEW
        )
        assertEquals(1L, fullPage.count)
        verify(exactly = 0) { nodes.countNodesByIdList(any(), any(), any(), any(), any(), any(), any()) }
        assertEquals("v4.2.0-beta.126", fullPage.records.single().agentVersion)
        assertNull(fullPage.records.single().ncpus)
        verify(exactly = 0) { nodeSpecs.listByNodeIds(any(), any()) }
    }

    private fun node(id: Long) = TNodeRecord().apply {
        nodeId = id
        nodeType = "THIRDPARTY"
        nodeStatus = "NORMAL"
        projectId = "project"
        nodeName = "node-$id"
        nodeIp = "127.0.0.$id"
        osName = "linux"
        createdUser = "user"
        operator = "user"
        bakOperator = "user"
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun mockMessages() {
            mockkObject(I18nUtil)
            every { I18nUtil.getCodeLanMessage(any()) } answers { firstArg<String>() }
        }

        @JvmStatic
        @AfterAll
        fun restoreMessages() {
            unmockkObject(I18nUtil)
        }
    }
}
