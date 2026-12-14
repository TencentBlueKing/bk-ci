package com.tencent.devops.environment.service

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.environment.constant.EnvironmentMessageCode
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.EnvNodeDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.EnvAddNodesData
import com.tencent.devops.environment.pojo.envOperate.EnvOperateOrigin
import com.tencent.devops.model.environment.tables.TEnvironmentThirdpartyAgent
import com.tencent.devops.model.environment.tables.records.TEnvRecord
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** 创作环境添加节点失败时，国际化参数包含环境名、系统和不匹配节点列表，且不会写入数据库。 */
class EnvNodeOsValidationTest {
    private val context: DSLContext = mockk()
    private val envs: EnvDao = mockk()
    private val envNodes: EnvNodeDao = mockk()
    private val nodes: NodeDao = mockk()
    private val agents: ThirdPartyAgentDao = mockk()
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
        thirdPartyAgentDao = agents,
        slaveGatewayService = mockk(),
        environmentPermissionService = permissions,
        envShareProjectDao = mockk(),
        envTagNodeEnableDao = mockk(),
        nodeService = mockk(),
        client = mockk(),
        authProjectApi = mockk(),
        pipelineAuthServiceCode = mockk(),
        createEnvService = mockk(),
        envOperateLogService = mockk()
    )

    @ParameterizedTest
    @ValueSource(ints = [1, 2])
    fun `OS mismatch reports all three parameters and excludes compatible nodes`(mismatchedCount: Int) {
        val nodeIds = (1L..mismatchedCount + 1L).toList()
        val environment = TEnvRecord().apply {
            envId = 10L
            envName = "Windows 创作环境"
            projectId = "project"
            envType = "CREATE"
            envNodeType = "NODE"
            os = "WINDOWS"
        }
        every { permissions.checkEnvPermission("user", "project", 10L, AuthPermission.EDIT) } returns true
        every { envs.get(context, "project", 10L) } returns environment
        every { nodes.listByIds(context, "project", nodeIds) } returns nodeIds.map {
            TNodeRecord().apply { nodeId = it; nodeType = "CREATE" }
        }
        every {
            permissions.listNodeByPermission(
                "user", "project", AuthPermission.VIEW, AuthResourceType.CREATIVE_STREAM_NODE
            )
        } returns nodeIds.toSet()
        every { envNodes.list(context, "project", listOf(10L)) } returns emptyList()
        val records = DSL.using(SQLDialect.MYSQL)
            .newResult(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT)
        records.addAll(nodeIds.map {
            TEnvironmentThirdpartyAgentRecord().apply {
                nodeId = it
                ip = "127.0.0.$it"
                os = if (it == 1L) "WINDOWS" else "LINUX"
            }
        })
        every { agents.getAgentsByNodeIds(context, nodeIds.toSet(), "project") } returns records

        val error = assertThrows(ErrorCodeException::class.java) {
            service.addEnvNodesNew(
                userId = "user",
                projectId = "project",
                envHashId = HashUtil.encodeLongId(10L),
                data = EnvAddNodesData(nodeIds.map { HashUtil.encodeLongId(it) }, null),
                envOperateOrigin = EnvOperateOrigin.WEB
            )
        }

        assertEquals(EnvironmentMessageCode.ERROR_ENV_ADD_NODE_OS_ERROR, error.errorCode)
        assertEquals(
            listOf(environment.envName, "WINDOWS", nodeIds.drop(1).joinToString(",") { "127.0.0.$it" }),
            error.params?.toList()
        )
        verify { context wasNot Called }
    }
}
