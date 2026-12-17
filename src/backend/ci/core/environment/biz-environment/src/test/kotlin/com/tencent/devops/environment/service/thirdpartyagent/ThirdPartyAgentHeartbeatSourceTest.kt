package com.tencent.devops.environment.service.thirdpartyagent

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.pojo.agent.AgentPropsInfo
import com.tencent.devops.common.api.pojo.agent.NewHeartbeatInfo
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.api.util.SecurityUtil
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.model.AgentProps
import com.tencent.devops.environment.pojo.enums.AgentType
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.pojo.thirdpartyagent.HeartbeatResponse
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.TransactionalCallable
import org.jooq.impl.DefaultConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullAndEmptySource
import org.junit.jupiter.params.provider.ValueSource

class ThirdPartyAgentHeartbeatSourceTest {
    private val context: DSLContext = mockk()
    private val agents: ThirdPartyAgentDao = mockk(relaxUnitFun = true)
    private val nodes: NodeDao = mockk()
    private val service = ThirdPartyAgentMgrService(
        dslContext = context,
        thirdPartyAgentDao = agents,
        thirdPartyAgentEnableProjectsDao = mockk(),
        nodeDao = nodes,
        dockerConfigDao = mockk(),
        envDao = mockk(),
        agentPipelineRefDao = mockk(),
        slaveGatewayService = mockk(),
        thirdPartyAgentHeartbeatUtils = mockk(relaxUnitFun = true),
        client = mockk(),
        objectMapper = mockk(),
        agentUrlService = mockk(),
        environmentPermissionService = mockk(),
        agentPropsScope = mockk(relaxed = true),
        webSocketDispatcher = mockk(),
        websocketService = mockk(),
        envShareProjectDao = mockk(),
        commonConfig = mockk(relaxed = true),
        agentMetricService = mockk(relaxed = true),
        agentShareProjectDao = mockk(),
        thirdPartyAgentActionDao = mockk(),
        thirdPartAgentService = mockk(),
        envService = mockk(),
        nodeSpecService = mockk(relaxed = true)
    )
    private val agent = TEnvironmentThirdpartyAgentRecord().apply {
        id = 200L
        nodeId = 100L
        projectId = "project"
        secretKey = SecurityUtil.encrypt("test-secret")
        status = AgentStatus.IMPORT_OK.status
        masterVersion = "master"
        version = "worker"
        ip = "127.0.0.1"
        hostname = "host"
        parallelTaskCount = 1
        dockerParallelTaskCount = 0
        agentInstallPath = "/agent"
        startedUser = "user"
    }
    private val node = TNodeRecord().apply {
        nodeId = 100L
        nodeHashId = HashUtil.encodeLongId(100L)
        projectId = "project"
        nodeName = "host"
        nodeStatus = "NORMAL"
        displayName = "node"
    }
    private val heartbeat = NewHeartbeatInfo.dummyHeartbeat("project", 200L).copy(
        masterVersion = "master",
        slaveVersion = "worker",
        hostName = "host",
        agentIp = "127.0.0.1",
        parallelTaskCount = 1,
        agentInstallPath = "/agent",
        startedUser = "user",
        props = AgentPropsInfo("arm64", listOf("17"), null, "os-version")
    )

    init {
        every { agents.getAgent(context, 200L) } returns agent
        every { nodes.get(context, "project", 100L) } returns node
        // 执行真实事务回调，仅 DAO 使用模拟对象，不连接数据库。
        every { context.transactionResult(any<TransactionalCallable<HeartbeatResponse>>()) } answers {
            firstArg<TransactionalCallable<HeartbeatResponse>>().run(DefaultConfiguration().set(SQLDialect.MYSQL))
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = ["BUILD", "UNKNOWN", "CREATE"])
    fun `changed heartbeat protects source only for create agents`(type: String?) {
        initializeAgent(type)

        val result = service.newHeartbeat("project", HashUtil.encodeLongId(200L), "test-secret", heartbeat)

        val isCreate = type == AgentType.CREATE.name
        val savedProps = JsonUtil.to(agent.agentProps, AgentProps::class.java)
        assertEquals("arm64", savedProps.arch)
        assertEquals(listOf("17"), savedProps.jdkVersion)
        assertEquals(mapOf("keep" to "value"), savedProps.userProps)
        assertEquals(if (isCreate) AgentPropsSource.IEG_IMATE else null, savedProps.source)
        assertEquals(isCreate, result.createMod)
        assertEquals(AgentStatus.IMPORT_OK.name, result.AgentStatus)
        assertTrue(agent.changed("AGENT_PROPS"))
        verify(exactly = 1) { agents.saveAgent(any(), agent, preserveSource = isCreate) }
        verify(exactly = 0) { nodes.saveNode(any(), any()) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["BUILD", "CREATE"])
    fun `unchanged heartbeat still does not write agent properties`(type: String) {
        initializeAgent(type)
        agent.agentProps = JsonUtil.toJson(
            JsonUtil.to(agent.agentProps, AgentProps::class.java).copy(
                arch = "arm64", jdkVersion = listOf("17"), osVersion = "os-version"
            ),
            false
        )
        agent.changed(false)

        service.newHeartbeat("project", HashUtil.encodeLongId(200L), "test-secret", heartbeat)

        verify(exactly = 0) { agents.saveAgent(any(), any(), any()) }
    }

    private fun initializeAgent(type: String?) {
        agent.agentType = type
        node.nodeType = if (type == AgentType.CREATE.name) NodeType.CREATE.name else NodeType.THIRDPARTY.name
        agent.agentProps = JsonUtil.toJson(
            AgentProps(
                arch = "x86_64",
                jdkVersion = emptyList(),
                userProps = mapOf("keep" to "value"),
                dockerInitFileInfo = null,
                exitError = null,
                osVersion = null,
                source = if (type == AgentType.CREATE.name) AgentPropsSource.IEG_IMATE else null
            ),
            false
        )
        agent.changed(false)
    }
}
