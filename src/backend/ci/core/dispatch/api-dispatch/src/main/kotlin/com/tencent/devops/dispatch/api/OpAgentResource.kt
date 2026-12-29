package com.tencent.devops.dispatch.api

import com.tencent.devops.common.api.pojo.Result
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.DELETE
import jakarta.ws.rs.POST
import jakarta.ws.rs.PUT
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType

@Tag(name = "OP_AGENT", description = "agent相关")
@Path("/op/agent")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
interface OpAgentResource {

    @Operation(summary = "修改灰度排队功能的项目或者流水线")
    @POST
    @Path("/update_gray_queue")
    fun updateGrayQueue(
        @QueryParam("projectId")
        projectId: String,
        @QueryParam("operate")
        operate: String,
        pipelineIds: Set<String>?
    )

    @Operation(summary = "设置项目的第三方 Docker 启动换机超时")
    @PUT
    @Path("/docker_startup_timeout/{projectId}")
    fun setDockerStartupTimeout(
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "正整数分钟，分别用于等待 Agent 领单和等待 Worker 报到", required = true)
        @QueryParam("minutes")
        minutes: Int
    ): Result<Boolean>

    @Operation(summary = "恢复项目的第三方 Docker 启动换机默认超时")
    @DELETE
    @Path("/docker_startup_timeout/{projectId}")
    fun resetDockerStartupTimeout(@PathParam("projectId") projectId: String): Result<Boolean>
}