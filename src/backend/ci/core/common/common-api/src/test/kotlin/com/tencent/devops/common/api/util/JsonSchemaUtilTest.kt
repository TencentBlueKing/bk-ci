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

package com.tencent.devops.common.api.util

import com.github.fge.jackson.JsonLoader
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class JsonSchemaUtilTest {

    /** 缺 Guava 时的兜底解析必须与 fge 逐条一致，构建机与引擎的替换分支才不会分叉。 */
    @Test
    fun validateJsonMatchesFge() {
        val samples = listOf(
            "{\"a\":1}",
            "[{\"id\":\"value\",\"value\":\"java.options=\${JAVA_TOOL_OPTIONS}\"}]",
            "[ {\r\n  \"a\" : \"b\\\\,c\"\r\n} ]",
            "{\"a\":\"b\\,c\"}",
            "{\"a\":\"line1\nline2\"}",
            "{\"a\":\"tab\tend\"}",
            "{\"a\":1}{\"b\":2}",
            "{\"a\":1} x",
            "{'a':1}",
            "{a:1}",
            "{\"a\":1 /* c */}",
            "{\"a\":NaN}",
            "{\"a\":1,}",
            "{\"a\":1,\"a\":2}",
            "{\"a\":12345678901234567890.123}",
            "\"text\"",
            "123",
            "null",
            "",
            "   ",
            "{",
            "\${a}"
        )
        samples.forEach { json ->
            val fge = try {
                JsonLoader.fromString(json)
                true
            } catch (ignore: Throwable) {
                false
            }
            Assertions.assertEquals(fge, JsonSchemaUtil.strictValidateJson(json), "json=$json")
            Assertions.assertEquals(fge, JsonSchemaUtil.validateJson(json), "json=$json")
        }
    }
}
