package com.tencent.devops.process.api.service

import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID_DEFAULT_VALUE
import com.tencent.devops.common.api.model.SQLPage
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.process.pojo.trigger.PipelineTriggerEventVo
import com.tencent.devops.process.pojo.trigger.PipelineTriggerReason
import com.tencent.devops.process.pojo.trigger.RepoTriggerEventVo
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType

@Tag(name = "SERVICE_PIPELINE_TRIGGER_EVENT", description = "服务-流水线触发事件")
@Path("/service/trigger/event")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
interface ServicePipelineTriggerEventResource {

    @Operation(summary = "获取流水线触发事件列表")
    @GET
    @Path("/{projectId}/{pipelineId}/listPipelineTriggerEvent")
    fun listPipelineTriggerEvent(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "流水线ID", required = true)
        @PathParam("pipelineId")
        pipelineId: String,
        @Parameter(description = "事件类型", required = false)
        @QueryParam("eventType")
        eventType: String?,
        @Parameter(description = "触发类型", required = false)
        @QueryParam("triggerType")
        triggerType: String?,
        @Parameter(description = "触发用户", required = false)
        @QueryParam("triggerUser")
        triggerUser: String?,
        @Parameter(description = "事件ID", required = false)
        @QueryParam("eventId")
        eventId: Long?,
        @Parameter(description = "触发状态", required = false)
        @QueryParam("reason")
        reason: PipelineTriggerReason?,
        @Parameter(description = "开始时间", required = false)
        @QueryParam("startTime")
        startTime: Long?,
        @Parameter(description = "结束时间", required = false)
        @QueryParam("endTime")
        endTime: Long?,
        @Parameter(description = "第几页", required = false, example = "1")
        @QueryParam("page")
        page: Int?,
        @Parameter(description = "每页多少条", required = false, example = "20")
        @QueryParam("pageSize")
        pageSize: Int?,
        @Parameter(description = "事件主体,如commitId/MR iid/issue iid/评论ID/tag/TAPD需求ID", required = false)
        @QueryParam("eventSubject")
        eventSubject: String?
    ): Result<SQLPage<PipelineTriggerEventVo>>

    @Operation(summary = "获取代码库webhook事件列表")
    @GET
    @Path("/{projectId}/{repoHashId}/listRepoTriggerEvent")
    fun listRepoTriggerEvent(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "代码库hashId", required = true)
        @PathParam("repoHashId")
        repoHashId: String,
        @Parameter(description = "事件类型", required = false)
        @QueryParam("eventType")
        eventType: String?,
        @Parameter(description = "触发类型", required = false)
        @QueryParam("triggerType")
        triggerType: String?,
        @Parameter(description = "触发用户", required = false)
        @QueryParam("triggerUser")
        triggerUser: String?,
        @Parameter(description = "流水线ID", required = false)
        @QueryParam("pipelineId")
        pipelineId: String?,
        @Parameter(description = "事件ID", required = false)
        @QueryParam("eventId")
        eventId: Long?,
        @Parameter(description = "触发状态", required = false)
        @QueryParam("reason")
        reason: PipelineTriggerReason?,
        @Parameter(description = "开始时间", required = false)
        @QueryParam("startTime")
        startTime: Long?,
        @Parameter(description = "结束时间", required = false)
        @QueryParam("endTime")
        endTime: Long?,
        @Parameter(description = "第几页", required = false, example = "1")
        @QueryParam("page")
        page: Int?,
        @Parameter(description = "每页多少条", required = false, example = "20")
        @QueryParam("pageSize")
        pageSize: Int?,
        @Parameter(description = "事件主体,如commitId/MR iid/issue iid/评论ID/tag", required = false)
        @QueryParam("eventSubject")
        eventSubject: String?
    ): Result<SQLPage<RepoTriggerEventVo>>

    @Operation(summary = "获取触发事件明细")
    @GET
    @Path("/{projectId}/{eventId}/listEventDetail")
    fun listEventDetail(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "事件ID", required = true)
        @PathParam("eventId")
        eventId: Long,
        @Parameter(description = "流水线ID,指定时校验流水线查看权限,否则校验代码库查看权限", required = false)
        @QueryParam("pipelineId")
        pipelineId: String?,
        @Parameter(description = "触发状态", required = false)
        @QueryParam("reason")
        reason: PipelineTriggerReason?,
        @Parameter(description = "第几页", required = false, example = "1")
        @QueryParam("page")
        page: Int?,
        @Parameter(description = "每页多少条", required = false, example = "20")
        @QueryParam("pageSize")
        pageSize: Int?
    ): Result<SQLPage<PipelineTriggerEventVo>>
}
