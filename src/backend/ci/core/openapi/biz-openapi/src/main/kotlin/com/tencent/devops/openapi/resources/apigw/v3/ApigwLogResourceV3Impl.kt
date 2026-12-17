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

package com.tencent.devops.openapi.resources.apigw.v3

import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.log.pojo.QueryLogLineNum
import com.tencent.devops.common.log.pojo.QueryLogStatus
import com.tencent.devops.common.log.pojo.QueryLogs
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.log.api.ServiceLogResource
import com.tencent.devops.openapi.api.apigw.v3.ApigwLogResourceV3
import com.tencent.devops.openapi.utils.ApigwLogDownloadUtil
import com.tencent.devops.openapi.utils.ApigwLogDownloadUtil.LogDownloadRequest
import jakarta.ws.rs.core.Response
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired

@RestResource
class ApigwLogResourceV3Impl @Autowired constructor(
    private val client: Client
) : ApigwLogResourceV3 {

    override fun getInitLogs(
        appCode: String?,
        apigwType: String?,
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        debug: Boolean?,
        elementId: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?,
        archiveFlag: Boolean?
    ): Result<QueryLogs> {
        logger.info(
            "OPENAPI_LOG_V3|$userId|get init logs|$projectId|$pipelineId|$buildId|$debug|$elementId|$containerHashId" +
                "|$executeCount"
        )
        return client.get(ServiceLogResource::class).getInitLogs(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            tag = elementId,
            containerHashId = containerHashId,
            executeCount = executeCount,
            debug = debug,
            jobId = jobId,
            stepId = stepId,
            archiveFlag = archiveFlag
        )
    }

    override fun getMoreLogs(
        appCode: String?,
        apigwType: String?,
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        debug: Boolean?,
        num: Int?,
        fromStart: Boolean?,
        start: Long,
        end: Long,
        tag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?,
        archiveFlag: Boolean?
    ): Result<QueryLogs> {
        logger.info(
            "OPENAPI_LOG_V3|$userId|get more logs|$projectId|$pipelineId|$buildId|$debug|$num|$fromStart" +
                "|$start|$end|$tag|$containerHashId|$executeCount"
        )
        return client.get(ServiceLogResource::class).getMoreLogs(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            debug = debug,
            num = num ?: 100,
            fromStart = fromStart,
            start = start,
            end = end,
            tag = tag,
            containerHashId = containerHashId,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            archiveFlag = archiveFlag
        )
    }

    override fun getAfterLogs(
        appCode: String?,
        apigwType: String?,
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        start: Long,
        debug: Boolean?,
        tag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?,
        archiveFlag: Boolean?
    ): Result<QueryLogs> {
        logger.info(
            "OPENAPI_LOG_V3|$userId|get after logs|$projectId|$pipelineId|$buildId|$start|$debug|$tag" +
                "|$containerHashId|$executeCount"
        )
        return client.get(ServiceLogResource::class).getAfterLogs(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            start = start,
            debug = debug,
            tag = tag,
            containerHashId = containerHashId,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            archiveFlag = archiveFlag
        )
    }

    override fun downloadLogs(
        appCode: String?,
        apigwType: String?,
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        tag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?,
        archiveFlag: Boolean?
    ): Response {
        logger.info("OPENAPI_LOG_V3|$userId|download logs|$projectId|$pipelineId|$buildId|" +
            "$tag|$containerHashId|$executeCount")
        return ApigwLogDownloadUtil.downloadLogs(
            client = client,
            request = LogDownloadRequest(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                tag = tag,
                containerHashId = containerHashId,
                executeCount = executeCount,
                jobId = jobId,
                stepId = stepId,
                archiveFlag = archiveFlag
            )
        )
    }

    override fun getLogMode(
        appCode: String?,
        apigwType: String?,
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int?,
        tag: String?,
        stepId: String?,
        archiveFlag: Boolean?
    ): Result<QueryLogStatus> {
        logger.info("OPENAPI_LOG_V3|$userId|get log mode|$projectId|$pipelineId|$buildId|$tag|$executeCount")
        return client.get(ServiceLogResource::class).getLogMode(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            tag = tag,
            executeCount = executeCount,
            stepId = stepId,
            archiveFlag = archiveFlag
        )
    }

    override fun getLogLastLineNum(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        archiveFlag: Boolean?
    ): Result<QueryLogLineNum> {
        logger.info("OPENAPI_LOG_V3|$userId|get log last line num|$projectId|$pipelineId|$buildId")
        return client.get(ServiceLogResource::class).getLogLastLineNum(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            archiveFlag = archiveFlag
        )
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ApigwLogResourceV3Impl::class.java)
    }
}
