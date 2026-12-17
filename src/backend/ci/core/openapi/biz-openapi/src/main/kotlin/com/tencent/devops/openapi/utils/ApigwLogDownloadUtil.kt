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

import com.tencent.devops.common.api.auth.AUTH_HEADER_PROJECT_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.web.utils.CommonServiceUtils
import com.tencent.devops.log.api.ServiceLogResource
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.StreamingOutput
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.slf4j.LoggerFactory

object ApigwLogDownloadUtil {

    private val logger = LoggerFactory.getLogger(ApigwLogDownloadUtil::class.java)

    data class LogDownloadRequest(
        val userId: String,
        val projectId: String,
        val pipelineId: String,
        val buildId: String,
        val tag: String? = null,
        val containerHashId: String? = null,
        val executeCount: Int? = null,
        val subTag: String? = null,
        val jobId: String? = null,
        val stepId: String? = null,
        val archiveFlag: Boolean? = null
    )

    fun downloadLogs(
        client: Client,
        request: LogDownloadRequest
    ): Response {
        val serviceUrlPrefix = client.getServiceUrl(ServiceLogResource::class)
        return downloadLogsFromUrl(serviceUrlPrefix = serviceUrlPrefix, request = request)
    }

    internal fun downloadLogsFromUrl(
        serviceUrlPrefix: String,
        request: LogDownloadRequest
    ): Response {
        val url = buildDownloadUrl(serviceUrlPrefix = serviceUrlPrefix, request = request)
        val headers = mutableMapOf(
            AUTH_HEADER_USER_ID to request.userId,
            AUTH_HEADER_PROJECT_ID to request.projectId
        )
        val response = CommonServiceUtils.doLongGetFromService(url = url, headers = headers)
        if (!response.isSuccessful) {
            return response.use { res ->
                val contentType = res.header("Content-Type") ?: MediaType.APPLICATION_JSON
                val errorBody = res.body?.string() ?: ""
                logger.warn(
                    "OPENAPI_LOG_DOWNLOAD_FAIL|${request.userId}|${request.projectId}|" +
                        "${request.pipelineId}|${request.buildId}|status=${res.code}|body=$errorBody"
                )
                Response.status(res.code)
                    .type(contentType)
                    .entity(errorBody)
                    .build()
            }
        }
        val fileStream = StreamingOutput { output ->
            response.use { res ->
                res.body?.byteStream()?.use { input ->
                    input.copyTo(output)
                    output.flush()
                }
            }
        }
        return Response
            .ok(fileStream, MediaType.APPLICATION_OCTET_STREAM_TYPE)
            .header("content-disposition", "attachment; filename = ${request.pipelineId}-${request.buildId}-log.txt")
            .header("Cache-Control", "no-cache")
            .build()
    }

    internal fun buildDownloadUrl(
        serviceUrlPrefix: String,
        request: LogDownloadRequest
    ): String {
        val path = StringBuilder(serviceUrlPrefix.trimEnd('/'))
        path.append("/service/logs/")
        path.append(encodeSegment(request.projectId))
        path.append("/")
        path.append(encodeSegment(request.pipelineId))
        path.append("/")
        path.append(encodeSegment(request.buildId))
        path.append("/download?executeCount=${request.executeCount ?: 1}")
        appendQueryParam(path, "tag", request.tag)
        appendQueryParam(path, "containerHashId", request.containerHashId)
        appendQueryParam(path, "subTag", request.subTag)
        appendQueryParam(path, "jobId", request.jobId)
        appendQueryParam(path, "stepId", request.stepId)
        if (request.archiveFlag != null) {
            path.append("&archiveFlag=${request.archiveFlag}")
        }
        return path.toString()
    }

    private fun appendQueryParam(sb: StringBuilder, key: String, value: String?) {
        if (!value.isNullOrBlank()) {
            sb.append("&").append(key).append("=").append(encodeParam(value))
        }
    }

    private fun encodeSegment(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun encodeParam(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}
