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

import com.tencent.devops.ai.api.user.UserAiInteractResource
import com.tencent.devops.ai.pojo.AiInteractAttachmentPreviewVO
import com.tencent.devops.ai.pojo.AiInteractBuildPendingVO
import com.tencent.devops.ai.pojo.AiInteractCardSubmitReq
import com.tencent.devops.ai.pojo.AiInteractCardSubmitResp
import com.tencent.devops.ai.pojo.AiInteractSessionDetailVO
import com.tencent.devops.ai.pojo.AiInteractSteerReq
import com.tencent.devops.ai.pojo.AiInteractStopReq
import com.tencent.devops.ai.service.AiInteractService
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.web.RestResource
import jakarta.servlet.http.HttpServletResponse
import org.glassfish.jersey.server.ChunkedOutput
import org.springframework.beans.factory.annotation.Autowired

@RestResource
class UserAiInteractResourceImpl @Autowired constructor(
    private val aiInteractService: AiInteractService
) : UserAiInteractResource {

    override fun getBuildPending(
        userId: String,
        buildId: String
    ): Result<AiInteractBuildPendingVO> {
        return Result(aiInteractService.getBuildPending(userId = userId, buildId = buildId))
    }

    override fun getTaskSession(
        userId: String,
        buildId: String,
        taskId: String,
        executeCount: Int?
    ): Result<AiInteractSessionDetailVO?> {
        return Result(
            aiInteractService.getTaskSession(
                userId = userId,
                buildId = buildId,
                taskId = taskId,
                executeCount = executeCount
            )
        )
    }

    override fun getSession(
        userId: String,
        sessionId: String
    ): Result<AiInteractSessionDetailVO> {
        return Result(aiInteractService.getSession(userId = userId, sessionId = sessionId))
    }

    override fun streamUiEvents(
        userId: String,
        buildId: String,
        taskId: String,
        executeCount: Int?,
        lastEventId: String?
    ): ChunkedOutput<String> {
        return aiInteractService.openUiStream(
            userId = userId,
            buildId = buildId,
            taskId = taskId,
            executeCount = executeCount,
            lastEventId = lastEventId
        )
    }

    override fun submitCard(
        userId: String,
        sessionId: String,
        cardId: String,
        request: AiInteractCardSubmitReq
    ): Result<AiInteractCardSubmitResp> {
        return Result(
            aiInteractService.submitCard(
                userId = userId,
                sessionId = sessionId,
                cardKey = cardId,
                req = request
            )
        )
    }

    override fun steerSession(
        userId: String,
        sessionId: String,
        request: AiInteractSteerReq
    ): Result<Long> {
        return Result(
            aiInteractService.steerSession(
                userId = userId,
                sessionId = sessionId,
                req = request
            )
        )
    }

    override fun stopSession(
        userId: String,
        sessionId: String,
        request: AiInteractStopReq?
    ): Result<Boolean> {
        return Result(
            aiInteractService.stopSession(
                userId = userId,
                sessionId = sessionId,
                req = request
            )
        )
    }

    override fun previewAttachment(
        userId: String,
        sessionId: String,
        attachmentId: String
    ): Result<AiInteractAttachmentPreviewVO> {
        return Result(
            aiInteractService.previewAttachment(
                userId = userId,
                sessionId = sessionId,
                attachmentId = attachmentId
            )
        )
    }

    override fun streamAttachmentImage(
        userId: String,
        sessionId: String,
        attachmentId: String,
        response: HttpServletResponse
    ) {
        aiInteractService.streamAttachmentImage(
            userId = userId,
            sessionId = sessionId,
            attachmentId = attachmentId,
            response = response
        )
    }

    override fun downloadAttachment(
        userId: String,
        sessionId: String,
        attachmentId: String,
        response: HttpServletResponse
    ) {
        aiInteractService.downloadAttachment(
            userId = userId,
            sessionId = sessionId,
            attachmentId = attachmentId,
            response = response
        )
    }
}
