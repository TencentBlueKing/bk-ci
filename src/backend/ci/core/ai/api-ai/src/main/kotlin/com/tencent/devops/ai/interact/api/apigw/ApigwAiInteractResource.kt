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

package com.tencent.devops.ai.interact.api.apigw

import com.tencent.devops.ai.interact.constant.AiInteractConstants.HEADER_AUTHORIZATION
import com.tencent.devops.ai.interact.constant.AiInteractConstants.HEADER_LAST_EVENT_ID
import com.tencent.devops.ai.interact.pojo.AiInteractEventReportReq
import com.tencent.devops.ai.interact.pojo.AiInteractEventReportResp
import com.tencent.devops.ai.interact.pojo.AiInteractHeartbeatResp
import com.tencent.devops.ai.interact.pojo.AiInteractSessionRegisterReq
import com.tencent.devops.ai.interact.pojo.AiInteractSessionRegisterResp
import com.tencent.devops.common.api.pojo.Result
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import org.glassfish.jersey.server.ChunkedOutput

/**
 * 远程独立 AI Agent 服务接口（/ai/api/apigw/v4/interact/v1/...）。
 *
 * 使用绑定 (projectId, buildId, taskId, executeCount) 的短期 Bearer sessionToken 鉴权，
 * 步骤结束或取消时立即吊销。
 */
@Tag(name = "APIGW_AI_INTERACT", description = "对外网关-远程AI Agent交互通道(v1)")
@Path("/apigw/v4/interact/v1")
@Consumes(MediaType.APPLICATION_JSON)
interface ApigwAiInteractResource {

    @Operation(summary = "远程 Agent 注册或复用交互会话")
    @POST
    @Path("/sessions")
    @Produces(MediaType.APPLICATION_JSON)
    fun registerSession(
        @Parameter(description = "Bearer 短期会话令牌", required = true)
        @HeaderParam(HEADER_AUTHORIZATION)
        authorization: String,
        @Parameter(description = "会话注册参数", required = true)
        request: AiInteractSessionRegisterReq
    ): Result<AiInteractSessionRegisterResp>

    @Operation(summary = "远程 Agent 心跳续租")
    @POST
    @Path("/sessions/{sessionId}/heartbeat")
    @Produces(MediaType.APPLICATION_JSON)
    fun heartbeat(
        @Parameter(description = "Bearer 短期会话令牌", required = true)
        @HeaderParam(HEADER_AUTHORIZATION)
        authorization: String,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String
    ): Result<AiInteractHeartbeatResp>

    @Operation(summary = "远程 Agent 上报过程事件或卡片")
    @POST
    @Path("/sessions/{sessionId}/events")
    @Produces(MediaType.APPLICATION_JSON)
    fun reportEvent(
        @Parameter(description = "Bearer 短期会话令牌", required = true)
        @HeaderParam(HEADER_AUTHORIZATION)
        authorization: String,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String,
        @Parameter(description = "事件上报体", required = true)
        request: AiInteractEventReportReq
    ): Result<AiInteractEventReportResp>

    @Operation(summary = "远程 Agent 建立下行指令 SSE 流")
    @GET
    @Path("/sessions/{sessionId}/stream")
    @Produces("text/event-stream")
    fun streamCommands(
        @Parameter(description = "Bearer 短期会话令牌", required = true)
        @HeaderParam(HEADER_AUTHORIZATION)
        authorization: String,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String,
        @Parameter(description = "断线重连已消费最后事件序号", required = false)
        @HeaderParam(HEADER_LAST_EVENT_ID)
        lastEventId: String?
    ): ChunkedOutput<String>
}
