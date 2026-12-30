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

package com.tencent.devops.scm.code.git.api

import com.tencent.devops.scm.exception.GitApiException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.lang.reflect.InvocationTargetException

class GitApiTest {

    private fun invokeHandleApiException(code: Int, body: String): GitApiException {
        val gitApi = GitApi()
        val method = GitApi::class.java.getDeclaredMethod(
            "handleApiException",
            String::class.java,
            Int::class.java,
            String::class.java
        )
        method.isAccessible = true
        val thrown = assertThrows(InvocationTargetException::class.java) {
            method.invoke(gitApi, "listBranches", code, body)
        }
        return thrown.targetException as GitApiException
    }

    @Test
    fun handleApiExceptionWithMessage() {
        val ex = invokeHandleApiException(401, """{"message":"401 Unauthorized"}""")
        assertEquals(401, ex.code)
        assertEquals("401 Unauthorized", ex.message)
    }

    @Test
    fun handleApiExceptionWithErrorDescription() {
        val ex = invokeHandleApiException(
            401,
            """{"error":"invalid_token","error_description":"Token is expired."}"""
        )
        assertEquals(401, ex.code)
        assertEquals("Token is expired.", ex.message)
    }

    @Test
    fun handleApiExceptionWithErrorOnly() {
        val ex = invokeHandleApiException(401, """{"error":"invalid_token"}""")
        assertEquals(401, ex.code)
        assertEquals("invalid_token", ex.message)
    }

    @Test
    fun handleApiExceptionWithNonJsonOrBlankBody() {
        val nonJsonEx = invokeHandleApiException(502, "Bad Gateway")
        assertEquals(502, nonJsonEx.code)
        assertEquals("Bad Gateway", nonJsonEx.message)

        val blankEx = invokeHandleApiException(500, "")
        assertEquals(500, blankEx.code)
        assertEquals("HTTP 500", blankEx.message)
    }
}
