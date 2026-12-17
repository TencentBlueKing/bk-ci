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

package com.tencent.devops.openapi.utils

import com.sun.net.httpserver.HttpServer
import com.tencent.devops.common.api.auth.AUTH_HEADER_PROJECT_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID
import com.tencent.devops.common.service.trace.TraceTag
import com.tencent.devops.openapi.utils.ApigwLogDownloadUtil.LogDownloadRequest
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.StreamingOutput
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicReference
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ApigwLogDownloadUtilTest {

    @Test
    fun buildDownloadUrlUsesDirectServicePathAndEncodesParams() {
        val url = ApigwLogDownloadUtil.buildDownloadUrl(
            serviceUrlPrefix = "http://127.0.0.1:8080/api/",
            request = LogDownloadRequest(
                userId = "tester",
                projectId = "demo-proj",
                pipelineId = "p-123",
                buildId = "b-456",
                tag = "e-1",
                containerHashId = "c-1",
                executeCount = null,
                subTag = "sub tag&1",
                jobId = " ",
                stepId = "step-1",
                archiveFlag = true
            )
        )
        assertEquals(
            "http://127.0.0.1:8080/api/service/logs/demo-proj/p-123/b-456/download" +
                "?executeCount=1&tag=e-1&containerHashId=c-1&subTag=sub+tag%261&stepId=step-1&archiveFlag=true",
            url
        )
    }

    @Test
    fun downloadLogsStreamsBodyAndPassesServiceHeaders() {
        val capturedPath = AtomicReference<String>()
        val capturedUser = AtomicReference<String?>()
        val capturedProject = AtomicReference<String?>()
        val capturedRid = AtomicReference<String?>()
        val capturedGatewayToken = AtomicReference<String?>()
        val expectedContent = "line1\nline2\n"

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/service/logs/") { exchange ->
            capturedPath.set(exchange.requestURI.rawPath + "?" + exchange.requestURI.rawQuery)
            capturedUser.set(exchange.requestHeaders.getFirst(AUTH_HEADER_USER_ID))
            capturedProject.set(exchange.requestHeaders.getFirst(AUTH_HEADER_PROJECT_ID))
            capturedRid.set(exchange.requestHeaders.getFirst(TraceTag.X_DEVOPS_RID))
            capturedGatewayToken.set(exchange.requestHeaders.getFirst("X-DEVOPS-TOKEN"))
            val bytes = expectedContent.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", MediaType.APPLICATION_OCTET_STREAM)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}/api"
            val response = ApigwLogDownloadUtil.downloadLogsFromUrl(
                serviceUrlPrefix = baseUrl,
                request = LogDownloadRequest(
                    userId = "alice",
                    projectId = "demo",
                    pipelineId = "p-001",
                    buildId = "b-002",
                    executeCount = 2
                )
            )
            assertEquals(200, response.status)
            assertEquals(MediaType.APPLICATION_OCTET_STREAM_TYPE, response.mediaType)
            assertEquals(
                "attachment; filename = p-001-b-002-log.txt",
                response.getHeaderString("content-disposition")
            )
            assertTrue(response.entity is StreamingOutput)

            val out = ByteArrayOutputStream()
            (response.entity as StreamingOutput).write(out)
            assertEquals(expectedContent, out.toString(StandardCharsets.UTF_8))

            assertEquals("/api/service/logs/demo/p-001/b-002/download?executeCount=2", capturedPath.get())
            assertEquals("alice", capturedUser.get())
            assertEquals("demo", capturedProject.get())
            assertNotNull(capturedRid.get())
            assertFalse(capturedRid.get().isNullOrBlank())
            assertNull(capturedGatewayToken.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun downloadLogsPropagatesErrorStatusWithoutWrappingAsAttachment() {
        val errorJson = """{"status":403,"message":"no permission"}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/service/logs/") { exchange ->
            val bytes = errorJson.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", MediaType.APPLICATION_JSON)
            exchange.sendResponseHeaders(403, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}/api"
            val response = ApigwLogDownloadUtil.downloadLogsFromUrl(
                serviceUrlPrefix = baseUrl,
                request = LogDownloadRequest(
                    userId = "alice",
                    projectId = "demo",
                    pipelineId = "p-001",
                    buildId = "b-002"
                )
            )
            assertEquals(403, response.status)
            assertNull(response.getHeaderString("content-disposition"))
            assertEquals(errorJson, response.entity)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun doGetFromServiceSetsRidAndPreservesCallerHeaders() {
        val capturedUser = AtomicReference<String?>()
        val capturedRid = AtomicReference<String?>()
        val capturedGatewayToken = AtomicReference<String?>()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/service/test") { exchange ->
            capturedUser.set(exchange.requestHeaders.getFirst(AUTH_HEADER_USER_ID))
            capturedRid.set(exchange.requestHeaders.getFirst(TraceTag.X_DEVOPS_RID))
            capturedGatewayToken.set(exchange.requestHeaders.getFirst("X-DEVOPS-TOKEN"))
            val body = "ok".toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}/api/service/test"
            val headers = mutableMapOf(AUTH_HEADER_USER_ID to "alice")
            ApigwServiceHttpUtil.doGetFromService(url = url, headers = headers).use { response ->
                assertEquals(200, response.code)
                assertEquals("ok", response.body?.string())
            }
            assertEquals("alice", capturedUser.get())
            assertNotNull(capturedRid.get())
            assertFalse(capturedRid.get().isNullOrBlank())
            assertNull(capturedGatewayToken.get())
        } finally {
            server.stop(0)
        }
    }
}
