package com.tencent.devops.environment.service.thirdpartyagent

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.SecurityUtil
import com.tencent.devops.environment.dao.AgentShareProjectDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.thirdpartyagent.AgentResourceSnapshotDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.model.EnvNode
import com.tencent.devops.environment.pojo.AgentDockerConfig
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.service.DockerConfigService
import com.tencent.devops.environment.service.EnvService
import com.tencent.devops.model.environment.tables.TEnvironmentThirdpartyAgent
import com.tencent.devops.model.environment.tables.TNode
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.test.util.ReflectionTestUtils
import java.time.LocalDateTime

class ThirdPartyAgentDockerConfigLookupTest {
    private val context = mockk<DSLContext>()
    private val agentDao = mockk<ThirdPartyAgentDao>()
    private val nodeDao = mockk<NodeDao>()
    private val shareDao = mockk<AgentShareProjectDao>()
    private val envService = mockk<EnvService>()
    private val dockerConfigService = mockk<DockerConfigService>()
    private val snapshotDao = mockk<AgentResourceSnapshotDao>()

    private val service = ThirdPartyAgentMgrService(
        dslContext = context,
        thirdPartyAgentDao = agentDao,
        thirdPartyAgentEnableProjectsDao = mockk(),
        nodeDao = nodeDao,
        dockerConfigDao = mockk(),
        envDao = mockk(),
        agentPipelineRefDao = mockk(),
        slaveGatewayService = mockk(),
        thirdPartyAgentHeartbeatUtils = mockk(),
        client = mockk(),
        objectMapper = mockk(),
        agentUrlService = mockk(relaxed = true),
        environmentPermissionService = mockk(),
        agentPropsScope = mockk(relaxed = true),
        webSocketDispatcher = mockk(),
        websocketService = mockk(),
        envShareProjectDao = mockk(),
        commonConfig = mockk(),
        agentMetricService = mockk(),
        agentShareProjectDao = shareDao,
        thirdPartyAgentActionDao = mockk(),
        thirdPartAgentService = mockk(),
        envService = envService,
        nodeSpecService = mockk(relaxed = true)
    )

    @BeforeEach
    fun setup() {
        ReflectionTestUtils.setField(service, "dockerConfigService", dockerConfigService)
        ReflectionTestUtils.setField(service, "resourceSnapshotDao", snapshotDao)
    }

    @Test
    fun `getAgent resolves node or env docker config using owning project and defaults when unconfigured`() {
        val agentHashId = HashUtil.encodeLongId(10L)
        val linuxAgent = agentRecord(id = 10L, nodeId = 100L, projectId = "owner", os = "LINUX")
        every { agentDao.getAgentByProject(context, 10L, "consumer") } returns null
        every { agentDao.getAgent(context, 10L) } returns linuxAgent
        every { shareDao.selectSharedAgentCount(context, 10L, "consumer") } returns 1
        every { dockerConfigService.forAgents("owner", listOf(100L), null) } returns emptyMap()
        every { dockerConfigService.forAgents("owner", listOf(100L), 42L) } returns mapOf(
            100L to AgentDockerConfig(cpus = "4", memory = "8g", containerRuntime = "podman")
        )

        val direct = service.getAgent("consumer", agentHashId).data!!
        assertEquals(AgentDockerConfig(), direct.dockerConfig)

        val reused = service.getAgent("consumer", agentHashId, envId = 42L).data!!
        assertEquals(AgentDockerConfig(cpus = "4", memory = "8g", containerRuntime = "podman"), reused.dockerConfig)
    }

    @Test
    fun `getAgentByDisplayName returns non-null default config and skips non-linux lookups`() {
        val dsl = DSL.using(SQLDialect.MYSQL)
        val node = TNodeRecord().apply {
            nodeId = 100L
            projectId = "p1"
            displayName = "linux-node"
        }
        val nodes = dsl.newResult(TNode.T_NODE).apply { add(node) }
        every {
            nodeDao.getByDisplayName(
                context, "p1", "linux-node", listOf(NodeType.THIRDPARTY.name, NodeType.DEVCLOUD.name)
            )
        } returns nodes
        every {
            agentDao.getAgentByNodeId(context, 100L, "p1")
        } returns agentRecord(id = 10L, nodeId = 100L, projectId = "p1", os = "LINUX")
        every { dockerConfigService.forAgents("p1", listOf(100L), null) } returns emptyMap()

        val linuxResult = service.getAgentByDisplayName("p1", "linux-node").data!!
        assertEquals(AgentDockerConfig(), linuxResult.dockerConfig)
        verify(exactly = 1) { dockerConfigService.forAgents("p1", listOf(100L), null) }

        val winHashId = HashUtil.encodeLongId(20L)
        every {
            agentDao.getAgentByProject(context, 20L, "p1")
        } returns agentRecord(id = 20L, nodeId = 200L, projectId = "p1", os = "WINDOWS")
        val winResult = service.getAgent("p1", winHashId, envId = 99L).data!!
        assertEquals(AgentDockerConfig(), winResult.dockerConfig)
        verify(exactly = 0) { dockerConfigService.forAgents("p1", listOf(200L), any()) }
    }

    @Test
    fun `getAgentByEnvId skips docker config query for non-linux env`() {
        val dsl = DSL.using(SQLDialect.MYSQL)
        val envId = 55L
        every { envService.fetchEnvNodes("p1", listOf(envId), null) } returns listOf(EnvNode(envId, 200L, true))
        val macAgents = dsl.newResult(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT).apply {
            add(agentRecord(id = 20L, nodeId = 200L, projectId = "p1", os = "MACOS"))
        }
        every { agentDao.getAgentsByNodeIds(context, setOf(200L), "p1") } returns macAgents
        every { snapshotDao.list(context, listOf(20L)) } returns emptyMap()

        val result = service.getAgentByEnvId("p1", HashUtil.encodeLongId(envId), null)
        assertEquals(1, result.size)
        assertEquals(AgentDockerConfig(), result[0].agent.dockerConfig)
        verify(exactly = 0) { dockerConfigService.forAgents(any(), any(), any()) }
    }

    @Test
    fun `env keeps diagnostic records but only loads online snapshots and active linux configs`() {
        val nodes = listOf(1L, 2L, 3L, 4L)
        val envId = 55L
        every { envService.fetchEnvNodes("p1", listOf(envId), null) } returns nodes.map { EnvNode(envId, it, true) }
        val agents = DSL.using(SQLDialect.MYSQL).newResult(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT)
        agents.add(agentRecord(11, 1, "p1", "LINUX"))
        agents.add(agentRecord(12, 2, "p1", "WINDOWS"))
        agents.add(agentRecord(13, 3, "p1", "linux").apply { status = AgentStatus.IMPORT_EXCEPTION.status })
        agents.add(agentRecord(14, 4, "p1", "LINUX").apply { status = AgentStatus.DELETE.status })
        every { agentDao.getAgentsByNodeIds(context, nodes.toSet(), "p1") } returns agents
        every { snapshotDao.list(context, listOf(11L, 12L)) } returns emptyMap()
        val config = AgentDockerConfig("2", "512m", "podman")
        every { dockerConfigService.forAgents("p1", listOf(1L, 3L), envId) } returns mapOf(1L to config)

        val result = service.getAgentByEnvId("p1", HashUtil.encodeLongId(envId), null)
        assertEquals(4, result.size)
        assertEquals(config, result.first().agent.dockerConfig)
        verify(exactly = 1) { snapshotDao.list(context, listOf(11L, 12L)) }
        verify(exactly = 1) { dockerConfigService.forAgents("p1", listOf(1L, 3L), envId) }
    }

    private fun agentRecord(id: Long, nodeId: Long, projectId: String, os: String) =
        TEnvironmentThirdpartyAgentRecord().apply {
            this.id = id
            this.nodeId = nodeId
            this.projectId = projectId
            this.os = os
            this.status = AgentStatus.IMPORT_OK.status
            this.hostname = "h"
            this.ip = "127.0.0.1"
            this.secretKey = SecurityUtil.encrypt("secret")
            this.createdUser = "u"
            this.createdTime = LocalDateTime.now()
            this.parallelTaskCount = 4
            this.dockerParallelTaskCount = 4
        }
}
