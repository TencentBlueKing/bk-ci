/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of
 * the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.repository.sdk.tapd.service

import com.tencent.devops.common.api.exception.InvalidParamException
import com.tencent.devops.scm.pojo.tapd.ParticipantWorkspaceResponse
import com.tencent.devops.scm.pojo.tapd.TapdBug
import com.tencent.devops.scm.pojo.tapd.TapdBugFieldConfig
import com.tencent.devops.scm.pojo.tapd.TapdStory
import com.tencent.devops.scm.pojo.tapd.TapdStoryFieldConfig
import com.tencent.devops.scm.pojo.tapd.TapdStatusField
import com.tencent.devops.scm.pojo.tapd.TapdWorkspace
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TapdDropdownServiceTest {

    private class FakeItemService(
        private val workspaces: List<ParticipantWorkspaceResponse> = emptyList(),
        private val granted: Set<String>? = emptySet(),
        private val installed: Set<String>? = emptySet(),
        var storyField: TapdStoryFieldConfig? = null,
        private val bugField: TapdBugFieldConfig? = null
    ) : ITapdItemService {
        var grantedCalls = 0
        var installedCalls = 0
        var storyCalls = 0
        var bugCalls = 0

        override fun getStoryInfo(workspaceId: String, storyId: String): TapdStory? = null

        override fun getBugInfo(workspaceId: String, bugId: String): TapdBug? = null

        override fun getBugFieldsInfo(workspaceId: String): TapdBugFieldConfig? = null

        override fun getWorkspaceInfo(workspaceId: String): TapdWorkspace? = null

        override fun listParticipantWorkspaces(
            nick: String,
            status: String?
        ): List<ParticipantWorkspaceResponse> = workspaces

        override fun listGrantedWorkspaceIds(): Set<String>? {
            grantedCalls++
            return granted
        }

        override fun listInstalledWorkspaceIds(): Set<String>? {
            installedCalls++
            return installed
        }

        override fun getStoryFieldConfig(workspaceId: String): TapdStoryFieldConfig? {
            storyCalls++
            return storyField
        }

        override fun getBugFieldConfig(workspaceId: String, allOptions: Boolean): TapdBugFieldConfig? {
            bugCalls++
            return bugField
        }
    }

    private fun workspace(id: String, name: String) = ParticipantWorkspaceResponse(
        workspace = TapdWorkspace(id = id, name = name)
    )

    @Test
    fun `workspace options only return authorized projects`() {
        val service = TapdDropdownService(
            FakeItemService(
                workspaces = listOf(
                    workspace("20001234", "demo-project"),
                    workspace("10104091", "unauthorized-project")
                ),
                granted = setOf("20001234"),
                installed = setOf("20001234")
            )
        )
        val options = service.workspaceOptions("tester")
        assertEquals(1, options.size)
        assertEquals("20001234", options[0].id)
        assertEquals("demo-project", options[0].name)
        assertFalse(options[0].disabled)
    }

    @Test
    fun `unknown authorization returns empty workspace options`() {
        val service = TapdDropdownService(
            FakeItemService(
                workspaces = listOf(workspace("20001234", "demo-project")),
                granted = null,
                installed = setOf("20001234")
            )
        )
        assertFalse(service.authorizedWorkspaces().known)
        assertTrue(service.workspaceOptions("tester").isEmpty())
    }

    @Test
    fun `blank user id returns empty workspace options`() {
        val service = TapdDropdownService(FakeItemService())
        assertTrue(service.workspaceOptions("").isEmpty())
    }

    @Test
    fun `authorized workspaces are fetched every time`() {
        val fake = FakeItemService(
            granted = setOf("20001234"),
            installed = setOf("20001234")
        )
        val service = TapdDropdownService(fake)
        assertTrue(service.authorizedWorkspaces().known)
        assertTrue(service.authorizedWorkspaces().known)
        assertEquals(2, fake.grantedCalls)
        assertEquals(2, fake.installedCalls)
    }

    @Test
    fun `story status options use chinese values`() {
        val service = TapdDropdownService(
            FakeItemService(
                granted = setOf("20001234"),
                installed = setOf("20001234"),
                storyField = TapdStoryFieldConfig(
                    status = TapdStatusField(
                        options = mapOf("planning" to "规划中", "developing" to "实现中")
                    )
                )
            )
        )
        val options = service.statusOptions("20001234", "STORY")
        assertEquals(listOf("实现中", "规划中"), options.map { it.id })
        assertEquals(listOf("实现中", "规划中"), options.map { it.name })
    }

    @Test
    fun `bug status options use chinese values`() {
        val service = TapdDropdownService(
            FakeItemService(
                granted = setOf("20001234"),
                installed = setOf("20001234"),
                bugField = TapdBugFieldConfig(
                    status = TapdStatusField(options = mapOf("new" to "新", "closed" to "已关闭"))
                )
            )
        )
        val options = service.statusOptions("20001234", "bug")
        assertEquals(listOf("已关闭", "新"), options.map { it.id })
        assertEquals(2, service.statusMap("20001234", "BUG").size)
    }

    @Test
    fun `status map is cached per workspace and event type`() {
        val fake = FakeItemService(
            granted = setOf("20001234", "20005678"),
            installed = setOf("20001234", "20005678"),
            storyField = TapdStoryFieldConfig(
                status = TapdStatusField(options = mapOf("developing" to "实现中"))
            ),
            bugField = TapdBugFieldConfig(
                status = TapdStatusField(options = mapOf("new" to "新"))
            )
        )
        val service = TapdDropdownService(fake)
        assertEquals(1, service.statusOptions("20001234", "story").size)
        // 事件类型大小写归一后命中同一份缓存
        assertEquals(1, service.statusOptions("20001234", "STORY").size)
        assertEquals(1, service.statusMap("20001234", "STORY").size)
        assertEquals(1, fake.storyCalls)
        // 缺陷状态是独立的缓存项
        assertEquals(1, service.statusOptions("20001234", "BUG").size)
        assertEquals(1, fake.bugCalls)
        // 不同项目使用独立缓存项
        assertEquals(1, service.statusOptions("20005678", "STORY").size)
        assertEquals(2, fake.storyCalls)
    }

    @Test
    fun `refresh reloads cached status map`() {
        val fake = FakeItemService(
            granted = setOf("20001234"),
            installed = setOf("20001234"),
            storyField = TapdStoryFieldConfig(
                status = TapdStatusField(options = mapOf("planning" to "规划中"))
            )
        )
        val service = TapdDropdownService(fake)
        assertEquals(mapOf("planning" to "规划中"), service.statusMap("20001234", "STORY"))
        fake.storyField = TapdStoryFieldConfig(
            status = TapdStatusField(
                options = mapOf("planning" to "规划中", "developing" to "实现中")
            )
        )
        assertEquals(1, service.statusMap("20001234", "STORY").size)
        val refreshed = service.statusMap("20001234", "STORY", refresh = true)
        assertEquals(2, refreshed.size)
        assertEquals("实现中", refreshed["developing"])
        assertEquals(2, fake.storyCalls)
    }

    @Test
    fun `failed refresh keeps previous cached status map`() {
        val fake = FakeItemService(
            granted = setOf("20001234"),
            installed = setOf("20001234"),
            storyField = TapdStoryFieldConfig(
                status = TapdStatusField(options = mapOf("planning" to "规划中"))
            )
        )
        val service = TapdDropdownService(fake)
        assertEquals(1, service.statusMap("20001234", "STORY").size)
        fake.storyField = null
        assertThrows(IllegalStateException::class.java) {
            service.statusMap("20001234", "STORY", refresh = true)
        }
        assertEquals(mapOf("planning" to "规划中"), service.statusMap("20001234", "STORY"))
        assertEquals(2, fake.storyCalls)
    }

    @Test
    fun `failed status map is not cached`() {
        val fake = FakeItemService(
            granted = setOf("20001234"),
            installed = setOf("20001234")
        )
        val service = TapdDropdownService(fake)
        assertThrows(IllegalStateException::class.java) {
            service.statusMap("20001234", "STORY")
        }
        fake.storyField = TapdStoryFieldConfig(
            status = TapdStatusField(options = mapOf("developing" to "实现中"))
        )
        assertEquals(mapOf("developing" to "实现中"), service.statusMap("20001234", "STORY"))
        assertEquals(2, fake.storyCalls)
    }

    @Test
    fun `duplicate chinese status names are kept and logged`() {
        val service = TapdDropdownService(
            FakeItemService(
                granted = setOf("20001234"),
                installed = setOf("20001234"),
                storyField = TapdStoryFieldConfig(
                    status = TapdStatusField(
                        options = mapOf("planning" to "实现中", "developing" to "实现中")
                    )
                )
            )
        )
        val options = service.statusOptions("20001234", "STORY")
        assertEquals(2, options.size)
        assertEquals(listOf("实现中", "实现中"), options.map { it.id })
        assertEquals(mapOf("planning" to "实现中", "developing" to "实现中"), service.statusMap("20001234", "STORY"))
    }

    @Test
    fun `status options empty for unauthorized workspace`() {
        val fake = FakeItemService(
            granted = setOf("20001234"),
            installed = setOf("20001234"),
            storyField = TapdStoryFieldConfig(
                status = TapdStatusField(options = mapOf("developing" to "实现中"))
            )
        )
        val service = TapdDropdownService(fake)
        assertTrue(service.statusOptions("999", "STORY").isEmpty())
        assertEquals(0, fake.storyCalls)
    }

    @Test
    fun `status options empty when authorized workspaces unknown`() {
        val fake = FakeItemService(
            granted = null,
            installed = setOf("20001234"),
            storyField = TapdStoryFieldConfig(
                status = TapdStatusField(options = mapOf("developing" to "实现中"))
            )
        )
        val service = TapdDropdownService(fake)
        assertTrue(service.statusOptions("20001234", "STORY").isEmpty())
        assertEquals(0, fake.storyCalls)
    }

    @Test
    fun `status options empty when field config unavailable`() {
        val fake = FakeItemService(
            granted = setOf("20001234"),
            installed = setOf("20001234")
        )
        val service = TapdDropdownService(fake)
        assertTrue(service.statusOptions("20001234", "STORY").isEmpty())
        assertTrue(service.statusOptions("20001234", "STORY").isEmpty())
        assertEquals(2, fake.storyCalls)
        assertThrows(IllegalStateException::class.java) {
            service.statusMap("20001234", "STORY")
        }
        // 查询失败不写缓存，后续请求仍会重试
        assertEquals(3, fake.storyCalls)
    }

    @Test
    fun `invalid status request is rejected`() {
        val service = TapdDropdownService(FakeItemService())
        assertThrows(InvalidParamException::class.java) {
            service.statusOptions("", "STORY")
        }
        assertThrows(InvalidParamException::class.java) {
            service.statusOptions("20001234", "TASK")
        }
    }
}
