package com.tencent.devops.openapi.api.apigw.v4

import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_APP_CODE
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_USER_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE
import com.tencent.devops.common.api.model.SQLPage
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.openapi.BkApigwApi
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

@Tag(name = "OPENAPI_TRIGGER_EVENT_V4", description = "OPENAPI-触发事件")
@Path("/{apigwType:apigw-user|apigw-app|apigw}/v4/projects/{projectId}")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Suppress("ALL")
@BkApigwApi(version = "v4")
interface ApigwPipelineTriggerEventResourceV4 {

    @Operation(
        summary = "获取流水线触发事件列表",
        tags = [
            "v4_app_pipeline_trigger_event_list",
            "v4_user_pipeline_trigger_event_list",
            "ai_user_pipeline_trigger_event_list"
        ]
    )
    @GET
    @Path("/{pipelineId}/pipeline_trigger_events")
    fun listPipelineTriggerEvent(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        userId: String,
        @Parameter(description = "项目ID(项目英文名)", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "流水线ID(字符串p-开头)", required = true)
        @PathParam("pipelineId")
        pipelineId: String,
        @Parameter(
            description = "事件主体,即事件描述中的ID,如commitId、MR iid、issue iid、评论ID、tag、svn revision、" +
                "TAPD需求ID;按前缀匹配",
            required = false
        )
        @QueryParam("eventSubject")
        eventSubject: String?,
        @Parameter(description = "事件ID", required = false)
        @QueryParam("eventId")
        eventId: Long?,
        @Parameter(description = "事件类型", required = false)
        @QueryParam("eventType")
        eventType: String?,
        @Parameter(description = "触发类型", required = false)
        @QueryParam("triggerType")
        triggerType: String?,
        @Parameter(description = "触发用户", required = false)
        @QueryParam("triggerUser")
        triggerUser: String?,
        @Parameter(description = "触发状态", required = false)
        @QueryParam("reason")
        reason: PipelineTriggerReason?,
        @Parameter(description = "开始时间(毫秒时间戳),未指定事件ID时必填,与结束时间跨度不超过7天", required = false)
        @QueryParam("startTime")
        startTime: Long?,
        @Parameter(description = "结束时间(毫秒时间戳),未指定事件ID时必填", required = false)
        @QueryParam("endTime")
        endTime: Long?,
        @Parameter(description = "第几页", required = false, example = "1")
        @QueryParam("page")
        page: Int?,
        @Parameter(description = "每页多少条(不传默认20,最大100)", required = false, example = "20")
        @QueryParam("pageSize")
        pageSize: Int?
    ): Result<SQLPage<PipelineTriggerEventVo>>

    @Operation(
        summary = "获取代码库触发事件列表",
        tags = [
            "v4_app_repository_trigger_event_list",
            "v4_user_repository_trigger_event_list",
            "ai_user_repository_trigger_event_list"
        ]
    )
    @GET
    @Path("/{repoHashId}/repository_trigger_events")
    fun listRepoTriggerEvent(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        userId: String,
        @Parameter(description = "项目ID(项目英文名)", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "代码库hashId", required = true)
        @PathParam("repoHashId")
        repoHashId: String,
        @Parameter(
            description = "事件主体,即事件描述中的ID,如commitId、MR iid、issue iid、评论ID、tag、svn revision;" +
                "按前缀匹配",
            required = false
        )
        @QueryParam("eventSubject")
        eventSubject: String?,
        @Parameter(description = "事件ID", required = false)
        @QueryParam("eventId")
        eventId: Long?,
        @Parameter(description = "流水线ID", required = false)
        @QueryParam("pipelineId")
        pipelineId: String?,
        @Parameter(description = "事件类型", required = false)
        @QueryParam("eventType")
        eventType: String?,
        @Parameter(description = "触发类型", required = false)
        @QueryParam("triggerType")
        triggerType: String?,
        @Parameter(description = "触发用户", required = false)
        @QueryParam("triggerUser")
        triggerUser: String?,
        @Parameter(description = "触发状态", required = false)
        @QueryParam("reason")
        reason: PipelineTriggerReason?,
        @Parameter(description = "开始时间(毫秒时间戳),未指定事件ID时必填,与结束时间跨度不超过7天", required = false)
        @QueryParam("startTime")
        startTime: Long?,
        @Parameter(description = "结束时间(毫秒时间戳),未指定事件ID时必填", required = false)
        @QueryParam("endTime")
        endTime: Long?,
        @Parameter(description = "第几页", required = false, example = "1")
        @QueryParam("page")
        page: Int?,
        @Parameter(description = "每页多少条(不传默认20,最大100)", required = false, example = "20")
        @QueryParam("pageSize")
        pageSize: Int?
    ): Result<SQLPage<RepoTriggerEventVo>>

    @Operation(
        summary = "获取触发事件的流水线触发明细",
        tags = [
            "v4_app_trigger_event_detail_list",
            "v4_user_trigger_event_detail_list",
            "ai_user_trigger_event_detail_list"
        ]
    )
    @GET
    @Path("/trigger_events/{eventId}/details")
    fun listEventDetail(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        userId: String,
        @Parameter(description = "项目ID(项目英文名)", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "事件ID", required = true)
        @PathParam("eventId")
        eventId: Long,
        @Parameter(
            description = "流水线ID,指定时校验流水线查看权限;不指定时校验代码库查看权限,仅支持代码库事件",
            required = false
        )
        @QueryParam("pipelineId")
        pipelineId: String?,
        @Parameter(description = "触发状态", required = false)
        @QueryParam("reason")
        reason: PipelineTriggerReason?,
        @Parameter(description = "第几页", required = false, example = "1")
        @QueryParam("page")
        page: Int?,
        @Parameter(description = "每页多少条(不传默认20,最大100)", required = false, example = "20")
        @QueryParam("pageSize")
        pageSize: Int?
    ): Result<SQLPage<PipelineTriggerEventVo>>
}
