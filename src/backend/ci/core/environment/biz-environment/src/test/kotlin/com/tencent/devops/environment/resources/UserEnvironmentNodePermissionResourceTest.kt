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
            envService.listEnvNodes(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns page
    }

    @Test
    fun `list nodes new uses view permission and list use nodes uses use permission`() {
        resource.listNodesNew("user", "project", "ip", "name", "creator", NodeStatus.NORMAL, 2, 10, "env")
        resource.listUseNodes("user", "project", "ip", "name", "creator", NodeStatus.NORMAL, 2, 10, "env")
        listOf(AuthPermission.VIEW, AuthPermission.USE).forEach { permission ->
            verify(exactly = 1) {
                envService.listEnvNodes(
                    "user", "project", "env", null, "ip", "name", "creator", NodeStatus.NORMAL, 2, 10, permission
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
                "user", "project", null, "env-name", null, null, null, null, 1, 20, AuthPermission.VIEW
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
