package com.tencent.devops.environment.service

import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.environment.dao.NodeTagDao
import com.tencent.devops.environment.model.NodeTags
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.NodeTag
import com.tencent.devops.environment.pojo.NodeTagCanUpdateType
import com.tencent.devops.environment.pojo.NodeTagValue
import com.tencent.devops.environment.pojo.enums.NodeType
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jooq.DSLContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** 标签节点数：创作流模式按用户 LIST 权限统计展示数量，可修改状态仍按全部节点判断。 */
class NodeTagCountPermissionTest {
    private val context: DSLContext = mockk()
    private val tagDao: NodeTagDao = mockk()
    private val permissions: EnvironmentPermissionService = mockk()
    private val service = NodeTagService(
        dslContext = context,
        redisOperation = mockk(),
        nodeTagDao = tagDao,
        nodeTagKeyDao = mockk(),
        nodeTagValueDao = mockk(),
        nodeDao = mockk(),
        thirdPartyAgentDao = mockk(),
        environmentPermissionService = permissions,
        authProjectApi = mockk(),
        pipelineAuthServiceCode = mockk()
    )

    @BeforeEach
    fun setUp() {
        // 每次调用返回新的标签对象，避免上一次计算结果残留在可变字段中
        every { tagDao.fetchTagAndNode(context, "project") } answers {
            listOf(
                NodeTag(
                    tagKeyId = 13L,
                    tagKeyName = "team",
                    tagAllowMulValue = false,
                    canUpdate = null,
                    tagValues = mutableListOf(
                        NodeTagValue(22L, "a", null, null),
                        NodeTagValue(23L, "b", null, null)
                    )
                )
            )
        }
        every { tagDao.fetchInternalTag(context) } returns emptyMap()
        // 值 22 关联节点 1、2、3；值 23 只关联用户看不到的节点 4
        every { tagDao.fetchNodeTag(context, "project", any()) } returns listOf(
            NodeTags(1L, 22L, 13L, "project"),
            NodeTags(2L, 22L, 13L, "project"),
            NodeTags(3L, 22L, 13L, "project"),
            NodeTags(4L, 23L, 13L, "project")
        )
        every {
            permissions.listNodeByPermission(
                "user", "project", AuthPermission.LIST, AuthResourceType.CREATIVE_STREAM_NODE
            )
        } returns setOf(1L, 3L)
    }

    @Test
    fun `creative mode counts only visible nodes but keeps tags in use non-editable`() {
        val tag = service.fetchTagAndNodeCount("project", true, "user").single()
        val values = tag.tagValues.associateBy { it.tagValueId }

        assertEquals(2, values.getValue(22L).nodeCount)
        assertEquals(0, values.getValue(23L).nodeCount)
        // 值 23 虽然对当前用户不可见，但仍被节点使用，不能修改或删除
        assertEquals(NodeTagCanUpdateType.FALSE, values.getValue(22L).canUpdate)
        assertEquals(NodeTagCanUpdateType.FALSE, values.getValue(23L).canUpdate)
        assertEquals(NodeTagCanUpdateType.FALSE, tag.canUpdate)
        verify(exactly = 1) { tagDao.fetchNodeTag(context, "project", listOf(NodeType.CREATE.name)) }
    }

    @Test
    fun `ordinary mode and internal calls keep the historical unfiltered counts`() {
        listOf(
            service.fetchTagAndNodeCount("project", false, "user"),
            service.fetchTagAndNodeCount("project", true, null)
        ).forEach { tags ->
            val values = tags.single().tagValues.associateBy { it.tagValueId }
            assertEquals(3, values.getValue(22L).nodeCount)
            assertEquals(1, values.getValue(23L).nodeCount)
        }
        verify(exactly = 0) { permissions.listNodeByPermission(any(), any(), any(), any()) }
    }
}
