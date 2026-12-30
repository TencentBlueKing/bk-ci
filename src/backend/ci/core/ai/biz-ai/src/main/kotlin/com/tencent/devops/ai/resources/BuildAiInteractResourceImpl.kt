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

package com.tencent.devops.ai.resources

import com.tencent.devops.ai.api.builds.BuildAiInteractResource
import com.tencent.devops.ai.pojo.AiInteractAttachmentVO
import com.tencent.devops.ai.pojo.AiInteractEventReportReq
import com.tencent.devops.ai.pojo.AiInteractEventReportResp
import com.tencent.devops.ai.pojo.AiInteractHeartbeatResp
import com.tencent.devops.ai.pojo.AiInteractSessionRegisterReq
import com.tencent.devops.ai.pojo.AiInteractSessionRegisterResp
import com.tencent.devops.ai.service.AiInteractService
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.web.RestResource
import java.io.InputStream
import org.glassfish.jersey.media.multipart.FormDataContentDisposition
import org.glassfish.jersey.server.ChunkedOutput
import org.springframework.beans.factory.annotation.Autowired

@RestResource
class BuildAiInteractResourceImpl @Autowired constructor(
    private val aiInteractService: AiInteractService
) : BuildAiInteractResource {

    override fun registerSession(
        projectId: String,
        buildId: String,
        vmSeqId: String?,
        ciTaskId: String?,
        nodeTaskId: String?,
        executeCount: Int?,
        request: AiInteractSessionRegisterReq
    ): Result<AiInteractSessionRegisterResp> {
        return Result(
            aiInteractService.registerLocalSession(
                projectId = projectId,
                buildId = buildId,
                vmSeqId = vmSeqId,
                ciTaskId = ciTaskId,
                nodeTaskId = nodeTaskId,
                executeCount = executeCount,
                req = request
            )
        )
    }

    override fun heartbeat(
        buildId: String,
        vmSeqId: String?,
        ciTaskId: String?,
        nodeTaskId: String?,
        sessionId: String
    ): Result<AiInteractHeartbeatResp> {
        return Result(
            aiInteractService.heartbeat(
                sessionId = sessionId,
                expectedBuildId = buildId,
                expectedVmSeqId = vmSeqId,
                expectedCiTaskId = ciTaskId,
                expectedNodeTaskId = nodeTaskId
            )
        )
    }

    override fun reportEvent(
        buildId: String,
        vmSeqId: String?,
        ciTaskId: String?,
        nodeTaskId: String?,
        sessionId: String,
        request: AiInteractEventReportReq
    ): Result<AiInteractEventReportResp> {
        return Result(
            aiInteractService.reportEvent(
                sessionId = sessionId,
                expectedBuildId = buildId,
                expectedVmSeqId = vmSeqId,
                expectedCiTaskId = ciTaskId,
                expectedNodeTaskId = nodeTaskId,
                req = request
            )
        )
    }

    override fun uploadAttachment(
        buildId: String,
        vmSeqId: String?,
        ciTaskId: String?,
        nodeTaskId: String?,
        sessionId: String,
        fileName: String?,
        kind: String?,
        idempotencyKey: String?,
        inputStream: InputStream,
        disposition: FormDataContentDisposition?
    ): Result<AiInteractAttachmentVO> {
        val resolvedName = fileName?.trim()?.takeIf { it.isNotBlank() } ?: disposition?.fileName
        return Result(
            aiInteractService.uploadAttachment(
                sessionId = sessionId,
                expectedBuildId = buildId,
                expectedVmSeqId = vmSeqId,
                expectedCiTaskId = ciTaskId,
                expectedNodeTaskId = nodeTaskId,
                fileName = resolvedName,
                kind = kind,
                idempotencyKey = idempotencyKey,
                inputStream = inputStream
            )
        )
    }

    override fun streamCommands(
        buildId: String,
        vmSeqId: String?,
        ciTaskId: String?,
        nodeTaskId: String?,
        sessionId: String,
        lastEventId: String?
    ): ChunkedOutput<String> {
        return aiInteractService.openAgentStream(
            sessionId = sessionId,
            expectedBuildId = buildId,
            expectedVmSeqId = vmSeqId,
            expectedCiTaskId = ciTaskId,
            expectedNodeTaskId = nodeTaskId,
            lastEventId = lastEventId
        )
    }
}
