package com.tencent.devops.environment.resources

import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.environment.api.UserEnvironmentResource
import com.tencent.devops.environment.pojo.NodeBaseInfo
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.service.EnvService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class UserEnvironmentNodePermissionResourceTest {
    private val envService: EnvService = mockk()
    private val resource = UserEnvironmentResourceImpl(envService, mockk(), mockk(), mockk())
    private val page = Page(1, 20, 0L, emptyList<NodeBaseInfo>())

    init {
        every {
            envService.listEnvNodes(
                userId = any(),
                projectId = any(),
                envHashId = any(),
                envName = any(),
                nodeIp = any(),
                displayName = any(),
                createdUser = any(),
                nodeStatus = any(),
                page = any(),
                pageSize = any(),
                nodePermission = any(),
                agentVersion = any(),
                osName = any(),
                keywords = any(),
                lastModifiedUser = any(),
                parallelTaskCount = any(),
                dockerParallelTaskCount = any(),
                ncpus = any(),
                memTotal = any(),
                sortType = any(),
                collation = any()
            )
        } returns page
    }

    @Test
    fun `service multi IP filter uses filtered count and preserves original node permission`() {
        val service = ServiceEnvironmentResourceImpl(envService)
        val ips = "10.0.0.1,10.0.0.2"
        listOf(null to AuthPermission.USE, "linux" to AuthPermission.VIEW).forEach { (os, permission) ->
            service.listNodesNew(
                userId = "user", projectId = "project", nodeIp = ips, displayName = null,
                createdUser = null, nodeStatus = null, page = 1, pageSize = 20, envHashId = "env",
                agentVersion = null, osName = os, keywords = null, lastModifiedUser = null,
                parallelTaskCount = null, dockerParallelTaskCount = null, ncpus = null,
                memTotal = null, sortType = null, collation = null
            )
            verify(exactly = 1) {
                envService.listEnvNodes(
                    userId = "user", projectId = "project", envHashId = "env", envName = null, nodeIp = ips,
                    displayName = null, createdUser = null, nodeStatus = null, page = 1, pageSize = 20,
                    nodePermission = permission, osName = os
                )
            }
        }
    }

    @Test
    fun `list nodes new uses view permission and list use nodes uses use permission`() {
        resource.listNodesNew(
            userId = "user",
            projectId = "project",
            nodeIp = "ip",
            displayName = "name",
            createdUser = "creator",
            nodeStatus = NodeStatus.NORMAL,
            page = 2,
            pageSize = 10,
            envHashId = "env",
            agentVersion = "v4.2",
            osName = "linux",
            keywords = "kw",
            lastModifiedUser = "editor",
            parallelTaskCount = "DEFAULT",
            dockerParallelTaskCount = "4",
            ncpus = 8,
            memTotal = "15.4",
            sortType = "busyTaskSize",
            collation = "ASC"
        )
        resource.listUseNodes(
            userId = "user",
            projectId = "project",
            nodeIp = "ip",
            displayName = "name",
            createdUser = "creator",
            nodeStatus = NodeStatus.NORMAL,
            page = 2,
            pageSize = 10,
            envHashId = "env",
            agentVersion = "v4.2",
            osName = "linux",
            keywords = "kw",
            lastModifiedUser = "editor",
            parallelTaskCount = "DEFAULT",
            dockerParallelTaskCount = "4",
            ncpus = 8,
            memTotal = "15.4",
            sortType = "busyTaskSize",
            collation = "ASC"
        )
        listOf(AuthPermission.VIEW, AuthPermission.USE).forEach { permission ->
            verify(exactly = 1) {
                envService.listEnvNodes(
                    userId = "user",
                    projectId = "project",
                    envHashId = "env",
                    envName = null,
                    nodeIp = "ip",
                    displayName = "name",
                    createdUser = "creator",
                    nodeStatus = NodeStatus.NORMAL,
                    page = 2,
                    pageSize = 10,
                    nodePermission = permission,
                    agentVersion = "v4.2",
                    osName = "linux",
                    keywords = "kw",
                    lastModifiedUser = "editor",
                    parallelTaskCount = "DEFAULT",
                    dockerParallelTaskCount = "4",
                    ncpus = 8,
                    memTotal = "15.4",
                    sortType = "busyTaskSize",
                    collation = "ASC"
                )
            }
        }
        // 单环境查询不再走批量方法
        verify(exactly = 0) {
            envService.listAllEnvNodesNew(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun `list nodes by name is a single environment view query`() {
        resource.listNodesNewByName("user", "project", 1, 20, "env-name")
        verify(exactly = 1) {
            envService.listEnvNodes(
                userId = "user",
                projectId = "project",
                envHashId = null,
                envName = "env-name",
                nodeIp = null,
                displayName = null,
                createdUser = null,
                nodeStatus = null,
                page = 1,
                pageSize = 20,
                nodePermission = AuthPermission.VIEW
            )
        }
    }

    @Test
    fun `list use nodes route mirrors list nodes new`() {
        val api = UserEnvironmentResource::class.java
        val types = api.methods.first { it.name == "listNodesNew" }.parameterTypes
        val use = api.getMethod("listUseNodes", *types)
        assertNotNull(use.getAnnotation(GET::class.java))
        assertEquals("/{projectId}/{envHashId}/listUseNodes", use.getAnnotation(Path::class.java).value)
    }
}
