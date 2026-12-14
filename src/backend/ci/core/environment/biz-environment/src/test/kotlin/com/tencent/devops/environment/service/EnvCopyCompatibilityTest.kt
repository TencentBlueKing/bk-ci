package com.tencent.devops.environment.service

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_COPY_TARGET_MISMATCH
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.EnvNodeDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.enums.EnvNodeType
import com.tencent.devops.environment.pojo.enums.EnvType
import com.tencent.devops.model.environment.tables.TNode
import com.tencent.devops.model.environment.tables.records.TEnvNodeRecord
import com.tencent.devops.model.environment.tables.records.TEnvRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.TransactionalRunnable
import org.jooq.impl.DSL
import org.jooq.impl.DefaultConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource

class EnvCopyCompatibilityTest {
    private val context: DSLContext = mockk()
    private val envs: EnvDao = mockk()
    private val envNodes: EnvNodeDao = mockk(relaxUnitFun = true)
    private val nodes: NodeDao = mockk()
    private val nodeService: NodeService = mockk(relaxUnitFun = true)
    private val permissions: EnvironmentPermissionService = mockk()
    private val service = EnvService(
        dslContext = context,
        objectMapper = mockk(),
        dockerConfigDao = mockk(),
        envDao = envs,
        nodeDao = nodes,
        envNodeDao = envNodes,
        envTagDao = mockk(),
        envTagService = mockk(),
        thirdPartyAgentDao = mockk(),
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
    private val source = environment(10L, "source")
    private val target = environment(20L, "target")

    init {
        every { nodeService.transferNode(any(), any(), any(), any(), any(), any()) } returns true
        every { envs.get(context, "source", 10L) } returns source
        every { envs.getByEnvName(context, "target", "env") } returns target
        // 执行真实事务回调，所有 DAO 均为模拟对象，不连接数据库。
        every { context.transaction(any<TransactionalRunnable>()) } answers {
            firstArg<TransactionalRunnable>().run(DefaultConfiguration().set(SQLDialect.MYSQL))
        }
        every { envNodes.list(context, "source", listOf(10L)) } returns listOf(
            TEnvNodeRecord().apply { envId = 10L; nodeId = 100L }
        )
        every { envNodes.list(context, "target", listOf(20L)) } returns emptyList()
        every { nodes.listByIds(context, "target", listOf(100L)) } returns emptyList()
        every { nodes.listByIds(context, "source", listOf(100L)) } returns listOf(
            TNodeRecord().apply { nodeId = 100L; nodeName = "node" }
        )
        every { nodes.getByDisplayName(context, "target", "node", null) } returns
            DSL.using(SQLDialect.MYSQL).newResult(TNode.T_NODE).apply {
                add(TNodeRecord().apply { nodeId = 200L; nodeName = "node" })
            }
    }

    @ParameterizedTest(name = "transfer={0}, {1} -> {2}")
    @MethodSource("ordinaryEnvironmentPairs")
    fun `ordinary environments reuse the same name target across all historical types`(
        transfer: Boolean,
        sourceType: EnvType,
        targetType: EnvType
    ) {
        source.envType = sourceType.name
        target.envType = targetType.name

        assertEquals(HashUtil.encodeLongId(20L), copyOrTransfer(transfer).hashId)

        verify(exactly = 1) {
            envNodes.batchStoreEnvNode(any(), listOf(if (transfer) 100L else 200L), 20L, "target", null)
        }
        verify(exactly = if (transfer) 1 else 0) {
            envNodes.batchDeleteEnvNode(any(), "source", 10L, listOf(100L))
        }
        verify(exactly = if (transfer) 1 else 0) {
            nodeService.transferNode("user", "source", "target", HashUtil.encodeLongId(100L), null, false)
        }
        verify { permissions wasNot Called }
    }

    @ParameterizedTest
    @CsvSource(
        "true, CREATE, IEG_IMATE, CREATE, CLOUD_DESKTOP_NODE",
        "false, CREATE, IEG_IMATE, CREATE, CLOUD_DESKTOP_NODE",
        "true, CREATE, CLOUD_DESKTOP_NODE, CREATE, IEG_IMATE",
        "false, CREATE, CLOUD_DESKTOP_NODE, CREATE, IEG_IMATE",
        "true, CREATE, IEG_IMATE, BUILD,",
        "false, CREATE, IEG_IMATE, BUILD,",
        "true, BUILD, , CREATE, IEG_IMATE",
        "false, BUILD, , CREATE, IEG_IMATE",
        "true, CREATE, , CREATE, IEG_IMATE",
        "false, CREATE, , CREATE, IEG_IMATE"
    )
    fun `creative environment mismatches are rejected before any nodes are moved`(
        transfer: Boolean,
        sourceType: String,
        sourceSubtype: String?,
        targetType: String,
        targetSubtype: String?
    ) {
        source.envType = sourceType
        source.nodeSource = sourceSubtype
        target.envType = targetType
        target.nodeSource = targetSubtype

        val error = assertThrows(ErrorCodeException::class.java) { copyOrTransfer(transfer) }

        assertEquals(ERROR_ENV_COPY_TARGET_MISMATCH, error.errorCode)
        verify { envNodes wasNot Called }
        verify { nodes wasNot Called }
        verify(exactly = 0) { nodeService.transferNode(any(), any(), any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @CsvSource("true, IEG_IMATE", "false, IEG_IMATE", "true, CLOUD_DESKTOP_NODE", "false, CLOUD_DESKTOP_NODE")
    fun `compatible creative environments still preserve the source constraint`(transfer: Boolean, subtype: String) {
        source.envType = EnvType.CREATE.name
        source.nodeSource = subtype
        target.envType = EnvType.CREATE.name
        target.nodeSource = subtype

        assertEquals(HashUtil.encodeLongId(20L), copyOrTransfer(transfer).hashId)

        verify(exactly = 1) {
            envNodes.batchStoreEnvNode(any(), listOf(if (transfer) 100L else 200L), 20L, "target", subtype)
        }
    }

    private fun copyOrTransfer(transfer: Boolean) = if (transfer) {
        service.createEnvAndTransferNodes("user", "source", "target", HashUtil.encodeLongId(10L))
    } else {
        service.createEnvAndRelateSameNameNodes("user", "source", "target", HashUtil.encodeLongId(10L))
    }

    private fun environment(id: Long, project: String) = TEnvRecord().apply {
        envId = id
        projectId = project
        envName = "env"
        envType = EnvType.BUILD.name
        envNodeType = EnvNodeType.NODE.name
        nodeSource = null
    }

    companion object {
        @JvmStatic
        fun ordinaryEnvironmentPairs(): List<Arguments> = listOf(true, false).flatMap { transfer ->
            EnvType.noCreateMode().flatMap { source ->
                EnvType.noCreateMode().map { target -> Arguments.of(transfer, source, target) }
            }
        }
    }
}
