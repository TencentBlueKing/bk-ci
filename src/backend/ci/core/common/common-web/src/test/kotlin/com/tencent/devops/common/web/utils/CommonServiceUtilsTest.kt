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

package com.tencent.devops.common.web.utils

import com.sun.net.httpserver.HttpServer
import com.tencent.devops.common.api.auth.AUTH_HEADER_PROJECT_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID
import com.tencent.devops.common.service.trace.TraceTag
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicReference
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CommonServiceUtilsTest {

    @Test
    fun doLongGetFromServiceSetsRidAndPreservesCallerHeaders() {
        val capturedUser = AtomicReference<String?>()
        val capturedProject = AtomicReference<String?>()
        val capturedRid = AtomicReference<String?>()
        val capturedToken = AtomicReference<String?>()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/service/test") { exchange ->
            capturedUser.set(exchange.requestHeaders.getFirst(AUTH_HEADER_USER_ID))
            capturedProject.set(exchange.requestHeaders.getFirst(AUTH_HEADER_PROJECT_ID))
            capturedRid.set(exchange.requestHeaders.getFirst(TraceTag.X_DEVOPS_RID))
            capturedToken.set(exchange.requestHeaders.getFirst("X-DEVOPS-TOKEN"))
            val body = "ok-stream".toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}/api/service/test"
            val headers = mutableMapOf(
                AUTH_HEADER_USER_ID to "alice",
                AUTH_HEADER_PROJECT_ID to "demo"
            )
            CommonServiceUtils.doLongGetFromService(url = url, headers = headers).use { response ->
                assertEquals(200, response.code)
                assertEquals("ok-stream", response.body?.string())
            }
            assertEquals("alice", capturedUser.get())
            assertEquals("demo", capturedProject.get())
            assertFalse(capturedRid.get().isNullOrBlank())
            assertNull(capturedToken.get())

            // 验证 JAX-RS Response 在纯单测 classpath 下可正常构造
            val jaxRsResponse = Response.ok("ok", MediaType.APPLICATION_OCTET_STREAM_TYPE).build()
            assertEquals(200, jaxRsResponse.status)
        } finally {
            server.stop(0)
        }
    }
}
