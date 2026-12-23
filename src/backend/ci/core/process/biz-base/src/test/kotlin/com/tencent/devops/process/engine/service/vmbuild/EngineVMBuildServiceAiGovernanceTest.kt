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

package com.tencent.devops.process.engine.service.vmbuild

import com.fasterxml.jackson.core.type.TypeReference
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.pipeline.NameAndValue
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.element.ElementAiGovernance
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EngineVMBuildServiceAiGovernanceTest {

    @Test
    fun `should keep params untouched when aiGovernance is absent`() {
        val serialized = mapOf("atomCode" to "\"cursor\"")
        val result = EngineVMBuildService.injectAiGovernanceCustomEnv(
            rawParams = mapOf("atomCode" to "cursor"),
            serializedParams = serialized
        )
        assertEquals(serialized, result)
        assertNull(result[Element::customEnv.name])
    }

    @Test
    fun `should merge aiGovernance flags into customEnv and override colliding platform keys`() {
        val existingEnv = listOf(
            NameAndValue("USER_FLAG", "keep"),
            NameAndValue(EngineVMBuildService.ENV_AI_INTERACT_ENABLE, "false")
        )
        val governance = ElementAiGovernance(
            enable = true,
            autonomy = "balanced",
            confirmHighRisk = true
        )
        val result = EngineVMBuildService.injectAiGovernanceCustomEnv(
            rawParams = mapOf(Element::aiGovernance.name to governance),
            serializedParams = mapOf(
                Element::customEnv.name to JsonUtil.toJson(existingEnv, formatted = false)
            )
        )

        val merged = JsonUtil.to(
            result[Element::customEnv.name]!!,
            object : TypeReference<List<NameAndValue>>() {}
        ).associate { it.key to it.value }

        assertEquals("keep", merged["USER_FLAG"])
        assertEquals("true", merged[EngineVMBuildService.ENV_AI_INTERACT_ENABLE])
        assertEquals("balanced", merged[EngineVMBuildService.ENV_AI_AUTONOMY])
        assertEquals("true", merged[EngineVMBuildService.ENV_AI_CONFIRM_HIGH_RISK])
    }
}
