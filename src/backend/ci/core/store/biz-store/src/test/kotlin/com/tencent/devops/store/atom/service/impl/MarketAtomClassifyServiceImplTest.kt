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

package com.tencent.devops.store.atom.service.impl

import com.tencent.devops.model.store.tables.records.TClassifyRecord
import com.tencent.devops.store.atom.dao.AtomDao
import com.tencent.devops.store.atom.dao.MarketAtomClassifyDao
import com.tencent.devops.store.atom.dao.MarketAtomDao
import com.tencent.devops.store.common.dao.ClassifyDao
import com.tencent.devops.store.common.service.ClassifyService
import com.tencent.devops.store.pojo.atom.AtomUpdateRequest
import com.tencent.devops.store.pojo.atom.MarketAtomUpdateRequest
import com.tencent.devops.store.pojo.atom.enums.AtomCategoryEnum
import com.tencent.devops.store.pojo.atom.enums.AtomTypeEnum
import com.tencent.devops.store.pojo.atom.enums.JobTypeEnum
import com.tencent.devops.store.pojo.common.ATOM_AI_CLASSIFY_CODE
import com.tencent.devops.store.pojo.common.JobTypeConfig
import com.tencent.devops.store.pojo.common.ServiceScopeConfig
import com.tencent.devops.store.pojo.common.enums.ReleaseTypeEnum
import com.tencent.devops.store.pojo.common.enums.ServiceScopeEnum
import com.tencent.devops.store.pojo.common.enums.StoreTypeEnum
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jooq.DSLContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class MarketAtomClassifyServiceImplTest {

    private val dslContext = mockk<DSLContext>(relaxed = true)
    private val atomDao = mockk<AtomDao>(relaxed = true)
    private val marketAtomDao = mockk<MarketAtomDao>(relaxed = true)
    private val marketAtomClassifyDao = mockk<MarketAtomClassifyDao>(relaxed = true)
    private val classifyDao = mockk<ClassifyDao>(relaxed = true)
    private val classifyService = mockk<ClassifyService>(relaxed = true)

    private lateinit var service: MarketAtomClassifyServiceImpl

    @BeforeEach
    fun setUp() {
        service = MarketAtomClassifyServiceImpl().apply {
            dslContext = this@MarketAtomClassifyServiceImplTest.dslContext
            atomDao = this@MarketAtomClassifyServiceImplTest.atomDao
            marketAtomDao = this@MarketAtomClassifyServiceImplTest.marketAtomDao
            marketAtomClassifyDao = this@MarketAtomClassifyServiceImplTest.marketAtomClassifyDao
            classifyDao = this@MarketAtomClassifyServiceImplTest.classifyDao
            classifyService = this@MarketAtomClassifyServiceImplTest.classifyService
        }
    }

    @Test
    fun `hasInteractiveConfig recognizes boolean true and object enable true`() {
        assertTrue(service.hasInteractiveConfig("""{"config":{"interactive":true}}"""))
        assertTrue(
            service.hasInteractiveConfig(
                """{"config":{"interactive":{"enable":true,"defaultMaxRounds":5}}}"""
            )
        )
        assertFalse(service.hasInteractiveConfig("""{"config":{"interactive":false}}"""))
        assertFalse(service.hasInteractiveConfig("""{"config":{"interactive":{"enable":false}}}"""))
        assertFalse(service.hasInteractiveConfig("""{"input":{}}"""))
        assertFalse(service.hasInteractiveConfig(""))
        assertFalse(service.hasInteractiveConfig("not-json"))
    }

    @Test
    fun `listAiAtomCodes delegates to MarketAtomDao with aiAgent classifyCode`() {
        every {
            marketAtomDao.getAtomCodesByClassifyCode(
                dslContext = dslContext,
                classifyCode = ATOM_AI_CLASSIFY_CODE,
                serviceScope = ServiceScopeEnum.PIPELINE
            )
        } returns listOf("cursorInteract", "codebuddy")

        assertEquals(listOf("cursorInteract", "codebuddy"), service.listAiAtomCodes())
    }

    @Test
    fun `resolveMarketUpdateRequestWithAiClassify switches PIPELINE scope to aiAgent and preserves other scopes`() {
        val aiRecord = mockk<TClassifyRecord> {
            every { id } returns "bdcded38715548fa8cd548c9f4a60f23"
            every { classifyCode } returns ATOM_AI_CLASSIFY_CODE
        }
        every {
            classifyDao.getClassifyByCode(
                dslContext = dslContext,
                classifyCode = ATOM_AI_CLASSIFY_CODE,
                type = StoreTypeEnum.ATOM,
                serviceScope = ServiceScopeEnum.PIPELINE
            )
        } returns aiRecord

        val req = MarketAtomUpdateRequest(
            atomCode = "cursorInteract",
            name = "Cursor AI",
            serviceScopeConfigs = listOf(
                ServiceScopeConfig(
                    serviceScope = ServiceScopeEnum.PIPELINE,
                    classifyCode = "common",
                    jobTypeConfigs = listOf(JobTypeConfig(jobType = JobTypeEnum.AGENT, osList = listOf("LINUX")))
                ),
                ServiceScopeConfig(
                    serviceScope = ServiceScopeEnum.CREATIVE_STREAM,
                    classifyCode = "aiCapability",
                    jobTypeConfigs = listOf(JobTypeConfig(jobType = JobTypeEnum.CREATIVE_STREAM))
                )
            ),
            classifyCode = "common",
            os = arrayListOf("LINUX"),
            summary = "summary",
            description = "desc",
            logoUrl = null,
            version = "1.0.0",
            releaseType = ReleaseTypeEnum.NEW
        )

        val resolved = service.resolveMarketUpdateRequestWithAiClassify(
            context = dslContext,
            request = req,
            propsJson = """{"config":{"interactive":{"enable":true}}}"""
        )

        assertEquals(ATOM_AI_CLASSIFY_CODE, resolved.classifyCode)
        assertEquals(ATOM_AI_CLASSIFY_CODE, resolved.serviceScopeConfigs!![0].classifyCode)
        assertEquals("aiCapability", resolved.serviceScopeConfigs!![1].classifyCode)
    }

    @Test
    fun `resolveMarketUpdateRequestWithAiClassify skips lookup when not interactive`() {
        val req = MarketAtomUpdateRequest(
            atomCode = "normalAtom",
            name = "Normal",
            classifyCode = "compileBuild",
            os = arrayListOf("LINUX"),
            summary = "summary",
            description = "desc",
            logoUrl = null,
            version = "1.0.0",
            releaseType = ReleaseTypeEnum.NEW
        )

        val resolved = service.resolveMarketUpdateRequestWithAiClassify(
            context = dslContext,
            request = req,
            propsJson = """{"config":{"interactive":{"enable":false}}}"""
        )

        assertEquals("compileBuild", resolved.classifyCode)
        verify(exactly = 0) { classifyDao.getClassifyByCode(any(), any(), any(), any()) }
    }

    @Test
    fun `resolveAtomUpdateRequestWithAiClassify switches legacy classifyId and PIPELINE config to aiAgent`() {
        val aiRecord = mockk<TClassifyRecord> {
            every { id } returns "bdcded38715548fa8cd548c9f4a60f23"
            every { classifyCode } returns ATOM_AI_CLASSIFY_CODE
        }
        every {
            classifyDao.getClassifyByCode(
                dslContext = dslContext,
                classifyCode = ATOM_AI_CLASSIFY_CODE,
                type = StoreTypeEnum.ATOM,
                serviceScope = ServiceScopeEnum.PIPELINE
            )
        } returns aiRecord

        val req = AtomUpdateRequest(
            name = "Cursor AI",
            os = mutableListOf("LINUX"),
            classifyId = "e5de5b6e525e4b0abf6b1d88d2242fe7",
            docsLink = null,
            atomType = AtomTypeEnum.SELF_DEVELOPED,
            summary = "summary",
            description = "desc",
            defaultFlag = false,
            category = AtomCategoryEnum.TASK,
            weight = 0,
            props = """{"config":{"interactive":true}}""",
            data = null,
            logoUrl = null,
            iconData = null
        )

        val resolved = service.resolveAtomUpdateRequestWithAiClassify(dslContext, req)
        assertEquals("bdcded38715548fa8cd548c9f4a60f23", resolved.classifyId)
    }
}
