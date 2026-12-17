package com.tencent.devops.environment.service

import com.tencent.devops.auth.api.service.ServicePermissionAuthResource
import com.tencent.devops.common.api.context.ChannelContext
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.client.ClientTokenService
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.environment.api.UserNodeResource
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.permission.RbacEnvironmentPermissionService
import com.tencent.devops.environment.permission.creativestream.CreativeStreamNodePermissionHandler
import com.tencent.devops.environment.pojo.NodeFetchReq
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import com.tencent.devops.environment.resources.UserNodeResourceImpl
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.QueryParam
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource

/** 验证按页面模式隔离计数，不改变原有权限及不传参数时的返回契约。 */
class NodeCountServiceTest {
    private val context: DSLContext = mockk()
    private val nodes: NodeDao = mockk()
    private val agents: ThirdPartyAgentDao = mockk()
    private val permissions: EnvironmentPermissionService = mockk()
    private val service = nodeService(permissions)
    private val ordinaryIds = setOf(1L, 2L)
    private val createIds = setOf(3L)
    private val ordinaryCounts = mapOf(NodeType.THIRDPARTY to 4, NodeType.CMDB to 2)

    @AfterEach
    fun clearChannel() {
        ChannelContext.clear()
    }

    @Test
    fun `spec filter queries directly via SQL without 2000-row in-memory cap`() {
        val source = AgentPropsSource.CLOUD_DESKTOP_NODE
        every { agents.fetchCreateNodeIdsBySource(context, "project", source) } returns setOf(2L, 3L)
        every { permitted(AuthResourceType.CREATIVE_STREAM_NODE) } returns setOf(1L, 2L)
        fun queryPage() = nodes.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = "project", limit = 1, offset = 1,
            nodeIp = null,
            displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = NodeType.CREATE, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = null, collation = null, tagValueIds = null, nodeIds = listOf(2L),
            parallelTaskCount = "4", ncpus = 8, memTotal = null
        )
        every { queryPage() } returns emptyList()
        every {
            nodes.countForAuthWithSearchCondition(
                dslContext = context, projectId = "project", nodeIp = null, displayName = null,
                createdUser = null, lastModifiedUser = null, keywords = null, nodeType = NodeType.CREATE,
                nodeStatus = null, agentVersion = null, osName = null, latestBuildPipelineId = null,
                latestBuildTimeStart = null, latestBuildTimeEnd = null, sortType = null, collation = null,
                tagValueIds = null, nodeIds = listOf(2L), operatorStatus = null, nodeIpList = null,
                parallelTaskCount = "4", dockerParallelTaskCount = null, ncpus = 8, memTotal = null
            )
        } returns 0

        val page = service.listNew(
            userId = "user", projectId = "project", page = 2, pageSize = 1, nodeIp = null, displayName = null,
            createdUser = null, lastModifiedUser = null, keywords = null, nodeType = null, nodeStatus = null,
            operatorStatus = null, agentVersion = null, osName = null, latestBuildPipelineId = null,
            latestBuildTimeStart = null, latestBuildTimeEnd = null, sortType = null, collation = null,
            createMode = null, data = NodeFetchReq(tags = null, ncpus = 8, parallelTaskCount = "4"),
            nodeSource = source, includeRuntime = true
        )
        assertEquals(0L, page.count)
        assertTrue(page.records.isEmpty())
        verify(exactly = 1) { queryPage() }
    }

    @Test
    fun `full list page -1 skips runtime loading`() {
        val runtime = mockk<NodeAgentRuntimeService>()
        val svc = NodeService(
            client = mockk(), dslContext = context, nodeDao = nodes, envDao = mockk(), envNodeDao = mockk(),
            dockerConfigDao = mockk(),
            thirdPartyAgentDao = agents, thirdPartyAgentActionDao = mockk(), slaveGatewayService = mockk(),
            environmentPermissionService = permissions, slaveGatewayDao = mockk(), nodeTagDao = mockk(),
            nodeTagService = mockk(), authProjectApi = mockk(), pipelineAuthServiceCode = mockk(),
            nodeAgentRuntimeService = runtime
        )
        val record = com.tencent.devops.model.environment.tables.records.TNodeRecord().apply {
            nodeId = 1L
            nodeType = NodeType.CMDB.name
        }
        every { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) } returns setOf(1L)
        every { nodes.listNodes(context, "project", null) } returns listOf(record)
        every {
            nodes.countForAuthWithSearchCondition(
                dslContext = context, projectId = "project", nodeIp = null, displayName = null,
                createdUser = null, lastModifiedUser = null, keywords = null, nodeType = null, nodeStatus = null,
                agentVersion = null, osName = null, latestBuildPipelineId = null, latestBuildTimeStart = null,
                latestBuildTimeEnd = null, sortType = null, collation = null, tagValueIds = null,
                nodeIds = listOf(1L), operatorStatus = null, nodeIpList = null,
                parallelTaskCount = null, dockerParallelTaskCount = null
            )
        } returns 1
        every {
            permissions.listNodePermission(
                userId = "user", projectId = "project", nodeRecordList = listOf(record),
                authPermission = AuthPermission.LIST, resourceType = AuthResourceType.ENVIRONMENT_ENV_NODE
            )
        } returns emptyList()

        svc.listNew(
            userId = "user", projectId = "project", page = -1, pageSize = 20, nodeIp = null, displayName = null,
            createdUser = null, lastModifiedUser = null, keywords = null, nodeType = null, nodeStatus = null,
            operatorStatus = null, agentVersion = null, osName = null, latestBuildPipelineId = null,
            latestBuildTimeStart = null, latestBuildTimeEnd = null, sortType = null, collation = null,
            createMode = null, data = null, nodeSource = null, includeRuntime = true
        )

        verify(exactly = 0) { runtime.load(any(), any()) }
    }

    @Test
    fun `default includeRuntime false skips runtime filter sort and loading for non-web callers`() {
        val runtime = mockk<NodeAgentRuntimeService>()
        val svc = NodeService(
            client = mockk(), dslContext = context, nodeDao = nodes, envDao = mockk(), envNodeDao = mockk(),
            dockerConfigDao = mockk(),
            thirdPartyAgentDao = agents, thirdPartyAgentActionDao = mockk(), slaveGatewayService = mockk(),
            environmentPermissionService = permissions, slaveGatewayDao = mockk(), nodeTagDao = mockk(),
            nodeTagService = mockk(), authProjectApi = mockk(), pipelineAuthServiceCode = mockk(),
            nodeAgentRuntimeService = runtime
        )
        every { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) } returns setOf(1L)
        every {
            nodes.listNodesWithPageLimitAndSearchCondition(
                dslContext = context, projectId = "project", limit = 20, offset = 0,
                nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
                nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
                latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = null, collation = "DESC", tagValueIds = null,
                operatorStatus = null, nodeIpList = null, nodeIds = null,
                parallelTaskCount = null, dockerParallelTaskCount = null,
                ncpus = null, memTotal = null
            )
        } returns emptyList()
        every {
            nodes.countForAuthWithSearchCondition(
                dslContext = context, projectId = "project", nodeIp = null, displayName = null,
                createdUser = null, lastModifiedUser = null, keywords = null, nodeType = null, nodeStatus = null,
                agentVersion = null, osName = null, latestBuildPipelineId = null, latestBuildTimeStart = null,
                latestBuildTimeEnd = null, sortType = null, collation = "DESC",
                tagValueIds = null, nodeIds = listOf(1L), operatorStatus = null, nodeIpList = null,
                parallelTaskCount = null, dockerParallelTaskCount = null,
                ncpus = null, memTotal = null
            )
        } returns 0

        val page = svc.listNew(
            userId = "user", projectId = "project", page = 1, pageSize = 20, nodeIp = null, displayName = null,
            createdUser = null, lastModifiedUser = null, keywords = null, nodeType = null, nodeStatus = null,
            operatorStatus = null, agentVersion = null, osName = null, latestBuildPipelineId = null,
            latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_NCPUS, collation = "DESC",
            createMode = null,
            data = NodeFetchReq(tags = null, ncpus = 8, memTotal = "16"),
            nodeSource = null
        )

        assertEquals(0L, page.count)
        verify(exactly = 0) { runtime.load(any(), any()) }
    }

    @Test
    fun `busy sort queries directly via SQL without Redis or candidate cap`() {
        val runtime = mockk<NodeAgentRuntimeService>()
        val svc = NodeService(
            client = mockk(), dslContext = context, nodeDao = nodes, envDao = mockk(), envNodeDao = mockk(),
            dockerConfigDao = mockk(),
            thirdPartyAgentDao = agents, thirdPartyAgentActionDao = mockk(), slaveGatewayService = mockk(),
            environmentPermissionService = permissions, slaveGatewayDao = mockk(), nodeTagDao = mockk(),
            nodeTagService = mockk(), authProjectApi = mockk(), pipelineAuthServiceCode = mockk(),
            nodeAgentRuntimeService = runtime
        )
        every { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) } returns setOf(1L, 2L)
        every {
            nodes.listNodesWithPageLimitAndSearchCondition(
                dslContext = context, projectId = "project", limit = 20, offset = 0,
                nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
                nodeType = null, nodeStatus = null, agentVersion = null, osName = null, latestBuildPipelineId = null,
                latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = NodeAgentRuntimeService.SORT_BUSY_TASK_SIZE, collation = "DESC",
                tagValueIds = null, operatorStatus = null, nodeIpList = null, nodeIds = null,
                parallelTaskCount = null, dockerParallelTaskCount = null, ncpus = null, memTotal = null
            )
        } returns emptyList()
        val page = svc.listNew(
            userId = "user", projectId = "project", page = 1, pageSize = 20, nodeIp = null, displayName = null,
            createdUser = null, lastModifiedUser = null, keywords = null, nodeType = null, nodeStatus = null,
            operatorStatus = null, agentVersion = null, osName = null, latestBuildPipelineId = null,
            latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_BUSY_TASK_SIZE, collation = "DESC",
            createMode = null, data = null, nodeSource = null, includeRuntime = true
        )

        assertEquals(0L, page.count)
        verify(exactly = 1) {
            nodes.listNodesWithPageLimitAndSearchCondition(
                dslContext = context, projectId = "project", limit = 20, offset = 0,
                nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
                nodeType = null, nodeStatus = null, agentVersion = null, osName = null, latestBuildPipelineId = null,
                latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = NodeAgentRuntimeService.SORT_BUSY_TASK_SIZE, collation = "DESC",
                tagValueIds = null, operatorStatus = null, nodeIpList = null, nodeIds = null,
                parallelTaskCount = null, dockerParallelTaskCount = null, ncpus = null, memTotal = null
            )
        }
    }

    private fun captureNodeSql(executedSqls: MutableList<String>): DSLContext {
        val mockConn = org.jooq.tools.jdbc.MockConnection { ctx ->
            executedSqls.add(ctx.sql())
            arrayOf(org.jooq.tools.jdbc.MockResult(0, org.jooq.impl.DSL.using(org.jooq.SQLDialect.MYSQL).newResult()))
        }
        return org.jooq.impl.DSL.using(
            mockConn,
            org.jooq.SQLDialect.MYSQL,
            org.jooq.conf.Settings().withRenderSchema(false)
        )
    }

    @Test
    fun `parallel filters use one agent subquery and switch to exists for candidate nodes`() {
        fun pageSql(nodeIds: List<Long>?): String {
            val statements = mutableListOf<String>()
            NodeDao().listNodesWithPageLimitAndSearchCondition(
                dslContext = captureNodeSql(statements), projectId = "p1", limit = 20, offset = 0,
                nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
                nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
                latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = null, collation = null, tagValueIds = null, nodeIds = nodeIds,
                parallelTaskCount = "DEFAULT", dockerParallelTaskCount = "0"
            )
            return statements.single().lowercase().replace("`", "")
        }

        val unrestricted = pageSql(null)
        val restricted = pageSql(listOf(1L, 2L))
        assertTrue(unrestricted.contains(" in (select t_environment_thirdparty_agent.node_id")) { unrestricted }
        assertTrue(restricted.contains("exists (select")) { restricted }
        for (sql in listOf(unrestricted, restricted)) {
            assertEquals(1, Regex("from t_environment_thirdparty_agent").findAll(sql).count()) { sql }
            assertTrue(sql.contains(".parallel_task_count is null")) { sql }
            assertTrue(sql.contains(".docker_parallel_task_count = ?")) { sql }
        }
    }

    @Test
    fun `sql for spec and busy sorts avoids CASE filesort and avoids duplicate NODE_TYPE predicate`() {
        val executedSqls = mutableListOf<String>()
        val dsl = captureNodeSql(executedSqls)
        val dao = NodeDao()

        dao.listNodesWithPageLimitAndSearchCondition(
            dslContext = dsl, projectId = "p1", limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_NCPUS, collation = "DESC", tagValueIds = null
        )
        assertTrue(executedSqls.isNotEmpty())
        val firstSql = executedSqls.first().lowercase()
        assertTrue(!firstSql.contains("case when")) { "Expected no CASE WHEN filesort, got: $firstSql" }
        assertTrue(firstSql.contains("order by `t_node_spec`.`ncpus` desc, `t_node_spec`.`node_id` desc")) {
            "Expected index-friendly order by NCPUS, got: $firstSql"
        }

        executedSqls.clear()
        dao.listNodesWithPageLimitAndSearchCondition(
            dslContext = dsl, projectId = "p1", limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_MEM_TOTAL, collation = "DESC", tagValueIds = null,
            memTotal = "16"
        )
        // memTotal 筛选 + memTotal 排序命中行必有非空 MEM_TOTAL_BYTES，直接短路不再跑无值段查询
        assertEquals(1, executedSqls.size)

        executedSqls.clear()
        dao.listNodesWithPageLimitAndSearchCondition(
            dslContext = dsl, projectId = "p1", limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_BUSY_TASK_SIZE, collation = "DESC", tagValueIds = null,
            ncpus = 8
        )
        assertTrue(executedSqls.isNotEmpty())
        val busySql = executedSqls.first().lowercase()
        assertTrue(!busySql.contains("case when")) { "Expected no CASE WHEN filesort, got: $busySql" }
        assertTrue(busySql.contains("order by `t_node_spec`.`busy_task_size` desc, `t_node_spec`.`node_id` desc")) {
            "Expected index-friendly order by BUSY_TASK_SIZE, got: $busySql"
        }
        val agentInCount = Regex("`node_type` in \\(\\?, \\?\\)").findAll(busySql).count()
        assertEquals(1, agentInCount) { "Expected single AGENT_NODE_TYPES predicate, got: $busySql" }
    }

    @Test
    fun `ordinary mode skips creative authorization and its count query even when unavailable`() {
        stubOrdinary()
        every { permitted(AuthResourceType.CREATIVE_STREAM_NODE) } throws IllegalStateException("unavailable")

        assertEquals(ordinaryCounts, service.fetchNodesCount("user", "project", false))

        verify(exactly = 1) { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) }
        verify(exactly = 0) { permitted(AuthResourceType.CREATIVE_STREAM_NODE) }
        verify(exactly = 1) { nodes.fetchProjectNodeCount(context, "project", ordinaryIds) }
        verify(exactly = 1) { nodes.fetchProjectNodeCount(any(), any(), any()) }
    }

    @Test
    fun `creative mode skips ordinary authorization and returns only creative counts`() {
        stubCreative()
        every { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) } throws IllegalStateException("unavailable")

        assertEquals(mapOf(NodeType.CREATE to 3), service.fetchNodesCount("user", "project", true))

        verify(exactly = 0) { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) }
        verify(exactly = 1) { permitted(AuthResourceType.CREATIVE_STREAM_NODE) }
        verify(exactly = 1) { nodes.fetchProjectNodeCount(context, "project", createIds) }
        verify(exactly = 1) { nodes.fetchProjectNodeCount(any(), any(), any()) }
    }

    @Test
    fun `omitted mode preserves counts from both permission domains`() {
        stubOrdinary()
        stubCreative()

        assertEquals(ordinaryCounts + (NodeType.CREATE to 3), service.fetchNodesCount("user", "project"))

        verify(exactly = 1) { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) }
        verify(exactly = 1) { permitted(AuthResourceType.CREATIVE_STREAM_NODE) }
        verify(exactly = 1) { nodes.fetchProjectNodeCount(context, "project", ordinaryIds) }
        verify(exactly = 1) { nodes.fetchProjectNodeCount(context, "project", createIds) }
    }

    @Test
    fun `ordinary mode with no permission skips all count queries and creative authorization`() {
        every { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) } returns emptySet()

        assertTrue(service.fetchNodesCount("user", "project", false).isEmpty())

        verify(exactly = 0) { permitted(AuthResourceType.CREATIVE_STREAM_NODE) }
        verify(exactly = 0) { nodes.fetchProjectNodeCount(any(), any(), any()) }
    }

    @Test
    fun `creative mode with no permission skips all count queries and ordinary authorization`() {
        every { permitted(AuthResourceType.CREATIVE_STREAM_NODE) } returns emptySet()

        assertTrue(service.fetchNodesCount("user", "project", true).isEmpty())

        verify(exactly = 0) { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) }
        verify(exactly = 0) { nodes.fetchProjectNodeCount(any(), any(), any()) }
    }

    @Test
    fun `omitted mode with no permissions preserves empty response without sql`() {
        every { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) } returns emptySet()
        every { permitted(AuthResourceType.CREATIVE_STREAM_NODE) } returns emptySet()

        assertTrue(service.fetchNodesCount("user", "project").isEmpty())

        verify(exactly = 1) { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) }
        verify(exactly = 1) { permitted(AuthResourceType.CREATIVE_STREAM_NODE) }
        verify(exactly = 0) { nodes.fetchProjectNodeCount(any(), any(), any()) }
    }

    @Test
    fun `omitted mode still counts creative nodes without ordinary permission`() {
        every { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) } returns emptySet()
        stubCreative()

        assertEquals(mapOf(NodeType.CREATE to 3), service.fetchNodesCount("user", "project"))

        verify(exactly = 1) { nodes.fetchProjectNodeCount(any(), any(), any()) }
    }

    @Test
    fun `omitted mode preserves ordinary counts without creative permission`() {
        stubOrdinary()
        every { permitted(AuthResourceType.CREATIVE_STREAM_NODE) } returns emptySet()

        assertEquals(ordinaryCounts, service.fetchNodesCount("user", "project"))

        verify(exactly = 1) { nodes.fetchProjectNodeCount(any(), any(), any()) }
    }

    @Test
    fun `ordinary mode retains selected permission failure instead of returning unauthorized counts`() {
        every { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) } throws IllegalStateException("unavailable")

        assertThrows(IllegalStateException::class.java) { service.fetchNodesCount("user", "project", false) }

        verify(exactly = 0) { nodes.fetchProjectNodeCount(any(), any(), any()) }
        verify(exactly = 0) { permitted(AuthResourceType.CREATIVE_STREAM_NODE) }
    }

    @Test
    fun `ordinary web channel with real rbac routing never invokes creative handler`() {
        ChannelContext.setChannel(ChannelCode.BS.name)
        val client: Client = mockk()
        val tokenService: ClientTokenService = mockk()
        val auth: ServicePermissionAuthResource = mockk()
        val creativeHandler: CreativeStreamNodePermissionHandler = mockk()
        val rbac = RbacEnvironmentPermissionService(client, tokenService, creativeHandler)
        every { tokenService.getSystemToken() } returns "token"
        every { client.get(ServicePermissionAuthResource::class) } returns auth
        every {
            auth.getUserResourceByPermission(
                token = "token", userId = "user", action = any(), projectCode = "project",
                resourceType = AuthResourceType.ENVIRONMENT_ENV_NODE.value
            )
        } returns Result(ordinaryIds.map { HashUtil.encodeLongId(it) })
        every { nodes.fetchProjectNodeCount(context, "project", ordinaryIds) } returns ordinaryCounts

        assertEquals(ordinaryCounts, nodeService(rbac).fetchNodesCount("user", "project", false))

        verify { creativeHandler wasNot Called }
        verify(exactly = 1) { nodes.fetchProjectNodeCount(any(), any(), any()) }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = [false, true])
    fun `resource forwards nullable mode without changing it`(createMode: Boolean?) {
        val service: NodeService = mockk()
        val resource = UserNodeResourceImpl(service, mockk())
        val result = mapOf(NodeType.CREATE to 3)
        every { service.fetchNodesCount("user", "project", createMode) } returns result

        assertEquals(result, resource.fetchNodesCount("user", "project", createMode).data)

        verify(exactly = 1) { service.fetchNodesCount("user", "project", createMode) }
    }

    @Test
    fun `legacy resource invocation uses null mode for all counts`() {
        val service: NodeService = mockk()
        val resource: UserNodeResource = UserNodeResourceImpl(service, mockk())
        val result = ordinaryCounts + (NodeType.CREATE to 3)
        every { service.fetchNodesCount("user", "project", null) } returns result

        assertEquals(result, resource.fetchNodesCount("user", "project").data)

        verify(exactly = 1) { service.fetchNodesCount("user", "project", null) }
    }

    @Test
    fun `http contract retains route and nullable optional query parameter`() {
        val method = UserNodeResource::class.java.getMethod(
            "fetchNodesCount", String::class.java, String::class.java, Boolean::class.javaObjectType
        )
        assertEquals("/{projectId}/nodesCount", method.getAnnotation(Path::class.java).value)
        assertNotNull(method.getAnnotation(GET::class.java))
        assertEquals("createMode", method.parameters[2].getAnnotation(QueryParam::class.java).value)
    }

    private fun stubOrdinary() {
        every { permitted(AuthResourceType.ENVIRONMENT_ENV_NODE) } returns ordinaryIds
        // 历史普通权限集可能包含创作节点，仍按原规则排除，不能串用权限域。
        every { nodes.fetchProjectNodeCount(context, "project", ordinaryIds) } returns
            (ordinaryCounts + (NodeType.CREATE to 99))
    }

    private fun stubCreative() {
        every { permitted(AuthResourceType.CREATIVE_STREAM_NODE) } returns createIds
        every { nodes.fetchProjectNodeCount(context, "project", createIds) } returns
            mapOf(NodeType.CREATE to 3, NodeType.THIRDPARTY to 99)
    }

    private fun permitted(type: AuthResourceType) = permissions.listNodeByPermission(
        userId = "user", projectId = "project", permission = AuthPermission.LIST, resourceType = type
    )

    private fun nodeService(permissions: EnvironmentPermissionService) = NodeService(
        client = mockk(), dslContext = context, nodeDao = nodes, envDao = mockk(), envNodeDao = mockk(),
        dockerConfigDao = mockk(),
        thirdPartyAgentDao = agents, thirdPartyAgentActionDao = mockk(), slaveGatewayService = mockk(),
        environmentPermissionService = permissions, slaveGatewayDao = mockk(), nodeTagDao = mockk(),
        nodeTagService = mockk(), authProjectApi = mockk(), pipelineAuthServiceCode = mockk(),
        nodeAgentRuntimeService = mockk(relaxed = true)
    )
}
