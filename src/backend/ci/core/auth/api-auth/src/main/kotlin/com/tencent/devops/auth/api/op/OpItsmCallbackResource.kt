package com.tencent.devops.auth.api.op

import com.tencent.devops.auth.pojo.vo.ItsmCreateCallbackReplayVO
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_USER_ID
import com.tencent.devops.common.api.pojo.Result
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.DefaultValue
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType

@Tag(name = "OP_AUTH_ITSM", description = "OP-项目创建审批回调修复")
@Path("/op/auth/itsm")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
interface OpItsmCallbackResource {

    @POST
    @Path("/projects/{projectCode}/create/{sn}/replay")
    @Operation(summary = "预演或重放已通过的项目创建审批回调")
    fun replayCreateCallback(
        @Parameter(description = "操作人", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        operator: String,
        @Parameter(description = "项目英文名", required = true)
        @PathParam("projectCode")
        projectCode: String,
        @Parameter(description = "ITSM 审批单号", required = true)
        @PathParam("sn")
        sn: String,
        @Parameter(description = "是否确认执行（默认 false 仅预演）", required = false)
        @DefaultValue("false")
        @QueryParam("confirm")
        confirm: Boolean = false,
        @Parameter(description = "可选：需清理的脏分级管理员 ID（须与预演检测到的 ID 一致）", required = false)
        @QueryParam("deleteManagerId")
        deleteManagerId: Int? = null
    ): Result<ItsmCreateCallbackReplayVO>
}
