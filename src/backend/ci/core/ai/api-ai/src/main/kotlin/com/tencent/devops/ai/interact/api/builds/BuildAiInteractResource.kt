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

package com.tencent.devops.ai.interact.api.builds

import com.tencent.devops.ai.interact.constant.AiInteractConstants.HEADER_LAST_EVENT_ID
import com.tencent.devops.ai.interact.constant.AiInteractConstants.HEADER_NODE_TASK_ID
import com.tencent.devops.ai.interact.pojo.AiInteractEventReportReq
import com.tencent.devops.ai.interact.pojo.AiInteractEventReportResp
import com.tencent.devops.ai.interact.pojo.AiInteractHeartbeatResp
import com.tencent.devops.ai.interact.pojo.AiInteractRemoteTokenResp
import com.tencent.devops.ai.interact.pojo.AiInteractSessionRegisterReq
import com.tencent.devops.ai.interact.pojo.AiInteractSessionRegisterResp
import com.tencent.devops.common.api.auth.AUTH_HEADER_BUILD_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_CI_TASK_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_EXECUTE_COUNT
import com.tencent.devops.common.api.auth.AUTH_HEADER_PROJECT_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_VM_SEQ_ID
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
 * 本地构建机交互式 AI 插件接口（/ai/api/build/interact/v1/...）。
 *
 * 复用网关 /auth/build 构建机 .sdk.json 鉴权，并同时兼容 Node SDK (X-DEVOPS-TASK-ID)
 * 与 Java SDK (X-DEVOPS-CI-TASK-ID) 任务头。
 */
@Tag(name = "BUILD_AI_INTERACT", description = "构建机-交互式AI插件通道(v1)")
@Path("/build/interact/v1")
@Consumes(MediaType.APPLICATION_JSON)
interface BuildAiInteractResource {

    @Operation(summary = "注册或复用交互会话")
    @POST
    @Path("/sessions")
    @Produces(MediaType.APPLICATION_JSON)
    fun registerSession(
        @Parameter(description = "项目ID", required = true)
        @HeaderParam(AUTH_HEADER_PROJECT_ID)
        projectId: String,
        @Parameter(description = "构建ID", required = true)
        @HeaderParam(AUTH_HEADER_BUILD_ID)
        buildId: String,
        @Parameter(description = "构建容器序号", required = false)
        @HeaderParam(AUTH_HEADER_VM_SEQ_ID)
        vmSeqId: String?,
        @Parameter(description = "任务ID（Java SDK）", required = false)
        @HeaderParam(AUTH_HEADER_DEVOPS_CI_TASK_ID)
        ciTaskId: String?,
        @Parameter(description = "任务ID（Node SDK）", required = false)
        @HeaderParam(HEADER_NODE_TASK_ID)
        nodeTaskId: String?,
        @Parameter(description = "步骤执行次数", required = false)
        @HeaderParam(AUTH_HEADER_DEVOPS_EXECUTE_COUNT)
        executeCount: Int?,
        @Parameter(description = "会话注册参数", required = true)
        request: AiInteractSessionRegisterReq
    ): Result<AiInteractSessionRegisterResp>

    @Operation(summary = "心跳续租与协议版本握手")
    @POST
    @Path("/sessions/{sessionId}/heartbeat")
    @Produces(MediaType.APPLICATION_JSON)
    fun heartbeat(
        @Parameter(description = "构建ID", required = true)
        @HeaderParam(AUTH_HEADER_BUILD_ID)
        buildId: String,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String
    ): Result<AiInteractHeartbeatResp>

    @Operation(summary = "上报过程事件、工具轨迹、卡片或终态")
    @POST
    @Path("/sessions/{sessionId}/events")
    @Produces(MediaType.APPLICATION_JSON)
    fun reportEvent(
        @Parameter(description = "构建ID", required = true)
        @HeaderParam(AUTH_HEADER_BUILD_ID)
        buildId: String,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String,
        @Parameter(description = "事件上报体", required = true)
        request: AiInteractEventReportReq
    ): Result<AiInteractEventReportResp>

    @Operation(summary = "建立下行指令 SSE 流（支持 Last-Event-ID 断线补发）")
    @GET
    @Path("/sessions/{sessionId}/stream")
    @Produces("text/event-stream")
    fun streamCommands(
        @Parameter(description = "构建ID", required = true)
        @HeaderParam(AUTH_HEADER_BUILD_ID)
        buildId: String,
        @Parameter(description = "会话ID", required = true)
        @PathParam("sessionId")
        sessionId: String,
        @Parameter(description = "断线重连已消费最后事件序号", required = false)
        @HeaderParam(HEADER_LAST_EVENT_ID)
        lastEventId: String?
    ): ChunkedOutput<String>

    @Operation(summary = "为当前构建步骤签发远程 Agent 短期 sessionToken")
    @POST
    @Path("/remote-tokens")
    @Produces(MediaType.APPLICATION_JSON)
    fun issueRemoteToken(
        @Parameter(description = "项目ID", required = true)
        @HeaderParam(AUTH_HEADER_PROJECT_ID)
        projectId: String,
        @Parameter(description = "构建ID", required = true)
        @HeaderParam(AUTH_HEADER_BUILD_ID)
        buildId: String,
        @Parameter(description = "构建容器序号", required = false)
        @HeaderParam(AUTH_HEADER_VM_SEQ_ID)
        vmSeqId: String?,
        @Parameter(description = "任务ID（Java SDK）", required = false)
        @HeaderParam(AUTH_HEADER_DEVOPS_CI_TASK_ID)
        ciTaskId: String?,
        @Parameter(description = "任务ID（Node SDK）", required = false)
        @HeaderParam(HEADER_NODE_TASK_ID)
        nodeTaskId: String?,
        @Parameter(description = "步骤执行次数", required = false)
        @HeaderParam(AUTH_HEADER_DEVOPS_EXECUTE_COUNT)
        executeCount: Int?,
        @Parameter(description = "会话注册参数", required = true)
        request: AiInteractSessionRegisterReq
    ): Result<AiInteractRemoteTokenResp>
}
