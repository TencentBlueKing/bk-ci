package com.tencent.devops.environment.service

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.environment.dao.NodeSpecDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.service.thirdpartyagent.AgentResourceParser.NodeHostSpec
import com.tencent.devops.model.environment.tables.TEnvironmentThirdpartyAgent
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import com.tencent.devops.model.environment.tables.records.TNodeSpecRecord
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class NodeAgentRuntimeServiceTest {

    private fun agentResult(vararg records: TEnvironmentThirdpartyAgentRecord) =
        DSL.using(SQLDialect.MYSQL)
            .newResult(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT)
            .apply { addAll(records) }

    @Test
    fun `large pages share the latest non-deleted agent per node and split queries`() {
        val dao = mockk<ThirdPartyAgentDao>()
        val context = mockk<DSLContext>()
        fun record(id: Long, node: Long, status: AgentStatus) = TEnvironmentThirdpartyAgentRecord().apply {
            this.id = id
            this.nodeId = node
            this.status = status.status
        }
        val latest = record(3, 1, AgentStatus.IMPORT_OK)
        val other = record(5, 501, AgentStatus.IMPORT_OK)
        every { dao.getAgentsByNodeIds(context, (1L..500L).toList(), "p") } returns agentResult(
            latest, record(1, 1, AgentStatus.IMPORT_EXCEPTION), record(4, 1, AgentStatus.DELETE)
        )
        every { dao.getAgentsByNodeIds(context, listOf(501L), "p") } returns agentResult(other)

        val result = dao.loadLatestAgentsByNode(context, "p", (1L..501L).toList())
        assertEquals(mapOf(1L to latest, 501L to other), result)
        verify(exactly = 2) { dao.getAgentsByNodeIds(context, any(), "p") }
    }

    @Test
    fun `load reads host specs and busy task counts directly from T_NODE_SPEC and hides busy for offline nodes`() {
        val agentDao = mockk<ThirdPartyAgentDao>()
        val specService = mockk<NodeSpecService>()
        val service = NodeAgentRuntimeService(mockk(), agentDao, specService)

        val onlineNode = TNodeRecord().apply {
            nodeId = 10L
            nodeType = NodeType.THIRDPARTY.name
            nodeStatus = NodeStatus.NORMAL.name
        }
        val offlineNode = TNodeRecord().apply {
            nodeId = 11L
            nodeType = NodeType.THIRDPARTY.name
            nodeStatus = NodeStatus.ABNORMAL.name
        }
        val agent10 = TEnvironmentThirdpartyAgentRecord().apply {
            id = 100L
            nodeId = 10L
            status = AgentStatus.IMPORT_OK.status
            parallelTaskCount = 4
        }
        val agent11 = TEnvironmentThirdpartyAgentRecord().apply {
            id = 101L
            nodeId = 11L
            status = AgentStatus.IMPORT_OK.status
            parallelTaskCount = 4
        }
        val spec10 = TNodeSpecRecord().apply {
            nodeId = 10L
            ncpus = 8
            memTotalBytes = 17179869184L
            memTotalNum = BigDecimal("16.0")
            memTotalDisplay = "16.0 GB"
            busyTaskSize = 3
            dockerBusyTaskSize = 1
        }
        val spec11 = TNodeSpecRecord().apply {
            nodeId = 11L
            ncpus = 16
            memTotalBytes = 34359738368L
            memTotalNum = BigDecimal("32.0")
            memTotalDisplay = "32.0 GB"
            busyTaskSize = 2
            dockerBusyTaskSize = 1
        }
        every { agentDao.getAgentsByNodeIds(any(), listOf(10L, 11L), "p1") } returns agentResult(agent10, agent11)
        every { specService.listByNodeIds("p1", listOf(10L, 11L)) } returns mapOf(10L to spec10, 11L to spec11)

        val result = service.load("p1", listOf(onlineNode, offlineNode))
        assertEquals(8, result[10L]?.ncpus)
        assertEquals("16.0 GB", result[10L]?.memTotal)
        assertEquals(3, result[10L]?.busyTaskSize)
        assertEquals(1, result[10L]?.dockerBusyTaskSize)

        // 离线节点保留静态规格，但不展示历史并发占用
        assertEquals(16, result[11L]?.ncpus)
        assertEquals("32.0 GB", result[11L]?.memTotal)
        assertNull(result[11L]?.busyTaskSize)
        assertNull(result[11L]?.dockerBusyTaskSize)
    }

    @Test
    fun `load returns null host spec and busy counts when T_NODE_SPEC is missing`() {
        val agentDao = mockk<ThirdPartyAgentDao>()
        val specService = mockk<NodeSpecService>()
        val service = NodeAgentRuntimeService(mockk(), agentDao, specService)

        val node = TNodeRecord().apply {
            nodeId = 12L
            nodeType = NodeType.THIRDPARTY.name
            nodeStatus = NodeStatus.NORMAL.name
        }
        val agent = TEnvironmentThirdpartyAgentRecord().apply {
            id = 102L
            nodeId = 12L
            status = AgentStatus.IMPORT_OK.status
        }
        every { agentDao.getAgentsByNodeIds(any(), listOf(12L), "p1") } returns agentResult(agent)
        every { specService.listByNodeIds("p1", listOf(12L)) } returns emptyMap()

        val result = service.load("p1", listOf(node))
        assertNull(result[12L]?.ncpus)
        assertNull(result[12L]?.memTotal)
        assertNull(result[12L]?.busyTaskSize)
        assertNull(result[12L]?.dockerBusyTaskSize)
    }

    @Test
    fun `NodeSpecService transfer, project switch and busy dedup cache behave cleanly`() {
        val dsl = mockk<DSLContext>()
        val tx = mockk<DSLContext>()
        val dao = mockk<NodeSpecDao>()
        val service = NodeSpecService(dsl, dao)

        val spec8c = NodeHostSpec.fromRaw(8, 16.0 * 1024 * 1024 * 1024)!!
        every { dao.upsert(dsl, any(), any(), any(), any()) } just Runs
        every { dao.upsertBusyTaskCounts(dsl, any(), any(), any(), any(), any()) } returns 1
        every { dao.transferNodeSpec(tx, "p1", "p2", 10L) } returns 1

        // 首次写入 p1 落库，第二次同规格命中缓存跳过
        service.saveIfChanged("p1", 10L, 100L, spec8c)
        service.saveIfChanged("p1", 10L, 100L, spec8c)
        verify(exactly = 1) { dao.upsert(dsl, "p1", 10L, 100L, spec8c) }

        // 并发占用：首次写库、同值跳过、forceRefresh 立即刷新、变化立即写库
        service.saveBusyIfChanged("p1", 10L, 100L, busyTaskSize = 0, dockerBusyTaskSize = 0)
        service.saveBusyIfChanged("p1", 10L, 100L, busyTaskSize = 0, dockerBusyTaskSize = 0)
        service.saveBusyIfChanged("p1", 10L, 100L, busyTaskSize = 0, dockerBusyTaskSize = 0, forceRefresh = true)
        service.saveBusyIfChanged("p1", 10L, 100L, busyTaskSize = 2, dockerBusyTaskSize = 1)
        verify(exactly = 2) { dao.upsertBusyTaskCounts(dsl, "p1", 10L, 100L, 0, 0) }
        verify(exactly = 1) { dao.upsertBusyTaskCounts(dsl, "p1", 10L, 100L, 2, 1) }

        // 转移后更新 T_NODE_SPEC.PROJECT_ID 并失效两份缓存
        service.transferNodeSpec(tx, "p1", "p2", 10L)
        verify(exactly = 1) { dao.transferNodeSpec(tx, "p1", "p2", 10L) }

        service.saveIfChanged("p2", 10L, 100L, spec8c)
        service.saveBusyIfChanged("p2", 10L, 100L, busyTaskSize = 2, dockerBusyTaskSize = 1)
        verify(exactly = 1) { dao.upsert(dsl, "p2", 10L, 100L, spec8c) }
        verify(exactly = 1) { dao.upsertBusyTaskCounts(dsl, "p2", 10L, 100L, 2, 1) }

        // 若多实例下缓存仍停留在 p2，收到 p3 仅含 CPU 的局部上报时，不沿用旧项目 p2 的内存缓存
        val cpuOnly = NodeHostSpec.fromRaw(8, null)!!
        val memOnly = NodeHostSpec.fromRaw(null, 16.0 * 1024 * 1024 * 1024)!!
        service.saveIfChanged("p3", 10L, 100L, cpuOnly)
        service.saveIfChanged("p3", 10L, 100L, memOnly)
        verify(exactly = 1) { dao.upsert(dsl, "p3", 10L, 100L, cpuOnly) }
        verify(exactly = 1) { dao.upsert(dsl, "p3", 10L, 100L, memOnly) }
    }
}
