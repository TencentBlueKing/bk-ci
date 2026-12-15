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
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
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

package com.tencent.devops.ai.service

import com.tencent.devops.ai.dao.AiProjectDao
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.jooq.Configuration
import org.jooq.DSLContext
import org.jooq.TransactionalRunnable
import org.jooq.impl.DSL
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class AiProjectServiceTest {

    private val dslContext = mockk<DSLContext>(relaxed = true)
    private val txDslContext = mockk<DSLContext>(relaxed = true)
    private val aiProjectDao = mockk<AiProjectDao>(relaxed = true)

    private lateinit var service: AiProjectService

    @BeforeEach
    fun setUp() {
        mockkStatic(DSL::class)
        val configuration = mockk<Configuration>(relaxed = true)
        every { dslContext.transaction(any<TransactionalRunnable>()) } answers {
            firstArg<TransactionalRunnable>().run(configuration)
        }
        every { DSL.using(configuration) } returns txDslContext
        service = AiProjectService(dslContext, aiProjectDao)
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(DSL::class)
    }

    @Test
    fun `should list enabled projects from dao`() {
        every { aiProjectDao.listEnabledProjectIds(dslContext) } returns listOf("proj-a", "proj-b")

        assertEquals(listOf("proj-a", "proj-b"), service.getProjectList("user1"))
        assertEquals(listOf("proj-a", "proj-b"), service.getProjectListForOp())
    }

    @Test
    fun `should update project list in transaction`() {
        service.updateProjectList(listOf(" proj-a ", "", "proj-b", "proj-a"))

        verify(exactly = 1) { aiProjectDao.disableNotIn(txDslContext, listOf("proj-a", "proj-b")) }
        verify(exactly = 1) { aiProjectDao.batchUpsertEnabled(txDslContext, listOf("proj-a", "proj-b")) }
    }

    @Test
    fun `should batch add projects with deduplication`() {
        service.batchAddProjects(listOf("proj-a", " ", "proj-a", "proj-b"))

        verify(exactly = 1) { aiProjectDao.batchUpsertEnabled(txDslContext, listOf("proj-a", "proj-b")) }
    }

    @Test
    fun `should add and remove single project`() {
        service.addProject(" proj-a ")
        service.removeProject(" proj-a ")

        verify(exactly = 1) { aiProjectDao.upsertEnabled(dslContext, "proj-a") }
        verify(exactly = 1) { aiProjectDao.disable(dslContext, "proj-a") }
    }

    @Test
    fun `should touch last active time with throttle window`() {
        val now = LocalDateTime.of(2026, 12, 3, 10, 30, 0)

        service.touchLastActiveTime("proj-a", now)

        verify(exactly = 1) {
            aiProjectDao.touchLastActiveTime(
                dslContext = dslContext,
                projectId = "proj-a",
                activeTime = now,
                minUpdateBefore = now.minusMinutes(AiProjectService.ACTIVE_TIME_THROTTLE_MINUTES)
            )
        }
    }

    @Test
    fun `should swallow exception when touching last active time fails`() {
        val now = LocalDateTime.of(2026, 12, 3, 10, 30, 0)
        every {
            aiProjectDao.touchLastActiveTime(any(), any(), any(), any())
        } throws RuntimeException("db timeout")

        service.touchLastActiveTime("proj-a", now)

        verify(exactly = 1) {
            aiProjectDao.touchLastActiveTime(dslContext, "proj-a", now, now.minusMinutes(5))
        }
    }
}
