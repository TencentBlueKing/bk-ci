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

package com.tencent.devops.ai.api.user

import com.tencent.devops.ai.constant.AiInteractConstants.HEADER_LAST_EVENT_ID
import com.tencent.devops.ai.pojo.AiInteractAttachmentPreviewVO
import com.tencent.devops.ai.pojo.AiInteractBuildPendingVO
import com.tencent.devops.ai.pojo.AiInteractCardSubmitReq
import com.tencent.devops.ai.pojo.AiInteractCardSubmitResp
import com.tencent.devops.ai.pojo.AiInteractSessionDetailVO
import com.tencent.devops.ai.pojo.AiInteractSteerReq
import com.tencent.devops.ai.pojo.AiInteractStopReq
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID_DEFAULT_VALUE
import com.tencent.devops.common.api.pojo.Result
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletResponse
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.Context
import jakarta.ws.rs.core.MediaType
import org.glassfish.jersey.server.ChunkedOutput

/**
 * 蓝盾前端用户/审批人交互接口（/ai/api/user/interact/v1/...）。
 */
@Tag(name = "USER_AI_INTERACT", description = "用户-交互式AI插件决策通道(v1)")
@Path("/user/interact/v1")
@Consumes(MediaType.APPLICATION_JSON)
interface UserAiInteractResource {

    @Operation(summary = "查询构建下所有待决策步骤摘要（供执行画布叠加待决策态）")
    @GET
    @Path("/builds/{buildId}/pending")
    @Produces(MediaType.APPLICATION_JSON)
    fun getBuildPending(
        @Parameter(description = "用户ID", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String = AUTH_HEADER_USER_ID_DEFAULT_VALUE,
        @Parameter(description = "构建ID", required = true)
        @PathParam("buildId")
        buildId: String
    ): Result<AiInteractBuildPendingVO>

    @Operation(summary = "查询指定构建步骤的交互会话快照（按 executeCount 隔离）")
    @GET
    @Path("/builds/{buildId}/tasks/{taskId}/session")
    @Produces(MediaType.APPLICATION_JSON)
    fun getTaskSession(
        @Parameter(description = "用户ID", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String = AUTH_HEADER_USER_ID_DEFAULT_VALUE,
        @Parameter(description = "构建ID", required = true)
        @PathParam("buildId")
        buildId: String,
        @Parameter(description = "任务ID", required = true)
        @PathParam("taskId")
        taskId: String,
        @Parameter(description = "步骤执行次数（不传默认取最新一次）", required = false)
        @QueryParam("executeCount")
        executeCount: Int?
    ): Result<AiInteractSessionDetailVO?>

    @Operation(summary = "按会话ID查询交互会话快照")
    @GET
    @Path("/sessions/{sessionId}")
    @Produces(MediaType.APPLICATION_JSON)
    fun getSession(
        @Parameter(description = "用户ID", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String = AUTH_HEADER_USER_ID_DEFAULT_VALUE,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String
    ): Result<AiInteractSessionDetailVO>

    @Operation(summary = "决策 Tab 实时订阅 UI 事件流 SSE")
    @GET
    @Path("/builds/{buildId}/tasks/{taskId}/ui-stream")
    @Produces("text/event-stream")
    fun streamUiEvents(
        @Parameter(description = "用户ID", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String = AUTH_HEADER_USER_ID_DEFAULT_VALUE,
        @Parameter(description = "构建ID", required = true)
        @PathParam("buildId")
        buildId: String,
        @Parameter(description = "任务ID", required = true)
        @PathParam("taskId")
        taskId: String,
        @Parameter(description = "步骤执行次数（不传默认取最新一次）", required = false)
        @QueryParam("executeCount")
        executeCount: Int?,
        @Parameter(description = "断线重连最后消费序号", required = false)
        @HeaderParam(HEADER_LAST_EVENT_ID)
        lastEventId: String?
    ): ChunkedOutput<String>

    @Operation(summary = "审批人提交单张卡片作答（原子一次生效）")
    @POST
    @Path("/sessions/{sessionId}/cards/{cardId}/submit")
    @Produces(MediaType.APPLICATION_JSON)
    fun submitCard(
        @Parameter(description = "用户ID", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String = AUTH_HEADER_USER_ID_DEFAULT_VALUE,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String,
        @Parameter(description = "卡片ID（cardKey）", required = true)
        @PathParam("cardId")
        cardId: String,
        @Parameter(description = "提交作答载荷", required = true)
        request: AiInteractCardSubmitReq
    ): Result<AiInteractCardSubmitResp>

    @Operation(summary = "运行中发送插话纠偏指令（不计入决策轮次）")
    @POST
    @Path("/sessions/{sessionId}/steer")
    @Produces(MediaType.APPLICATION_JSON)
    fun steerSession(
        @Parameter(description = "用户ID", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String = AUTH_HEADER_USER_ID_DEFAULT_VALUE,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String,
        @Parameter(description = "插话请求", required = true)
        request: AiInteractSteerReq
    ): Result<Long>

    @Operation(summary = "停止交互会话并通知 Agent 退出")
    @POST
    @Path("/sessions/{sessionId}/stop")
    @Produces(MediaType.APPLICATION_JSON)
    fun stopSession(
        @Parameter(description = "用户ID", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String = AUTH_HEADER_USER_ID_DEFAULT_VALUE,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String,
        @Parameter(description = "停止原因（可选）", required = false)
        request: AiInteractStopReq? = null
    ): Result<Boolean>

    @Operation(summary = "按需预览文本类交互附件（Markdown/文本/代码/Diff，≤256KiB）")
    @GET
    @Path("/sessions/{sessionId}/attachments/{attachmentId}/preview")
    @Produces(MediaType.APPLICATION_JSON)
    fun previewAttachment(
        @Parameter(description = "用户ID", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String = AUTH_HEADER_USER_ID_DEFAULT_VALUE,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String,
        @Parameter(description = "附件ID", required = true)
        @PathParam("attachmentId")
        attachmentId: String
    ): Result<AiInteractAttachmentPreviewVO>

    @Operation(summary = "同源流式读取图片类交互附件（仅 PNG/JPEG/WebP/GIF，附 nosniff）")
    @GET
    @Path("/sessions/{sessionId}/attachments/{attachmentId}/image")
    fun streamAttachmentImage(
        @Parameter(description = "用户ID", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String = AUTH_HEADER_USER_ID_DEFAULT_VALUE,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String,
        @Parameter(description = "附件ID", required = true)
        @PathParam("attachmentId")
        attachmentId: String,
        @Context
        response: HttpServletResponse
    )

    @Operation(summary = "同源下载交互附件（强制 Content-Disposition: attachment）")
    @GET
    @Path("/sessions/{sessionId}/attachments/{attachmentId}/download")
    fun downloadAttachment(
        @Parameter(description = "用户ID", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String = AUTH_HEADER_USER_ID_DEFAULT_VALUE,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String,
        @Parameter(description = "附件ID", required = true)
        @PathParam("attachmentId")
        attachmentId: String,
        @Context
        response: HttpServletResponse
    )
}
