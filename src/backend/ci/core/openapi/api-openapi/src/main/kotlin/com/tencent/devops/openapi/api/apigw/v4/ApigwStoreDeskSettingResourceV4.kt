/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 THL A29 Limited, a Tencent company.  All rights reserved.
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

package com.tencent.devops.openapi.api.apigw.v4

import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_APP_CODE
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.log.pojo.QueryLogs
import com.tencent.devops.openapi.BkApigwApi
import com.tencent.devops.openapi.IgnoreProjectId
import com.tencent.devops.store.pojo.common.approval.StoreApproveInfo
import com.tencent.devops.store.pojo.common.approval.StoreApproveRequest
import com.tencent.devops.store.pojo.common.enums.ApproveStatusEnum
import com.tencent.devops.store.pojo.common.enums.ApproveTypeEnum
import com.tencent.devops.store.pojo.common.enums.StoreTypeEnum
import com.tencent.devops.store.pojo.common.member.StoreMemberItem
import com.tencent.devops.store.pojo.common.member.StoreMemberReq
import com.tencent.devops.store.pojo.common.sensitive.SensitiveConfReq
import com.tencent.devops.store.pojo.common.sensitive.SensitiveConfResp
import com.tencent.devops.store.pojo.common.visible.StoreVisibleDeptReq
import com.tencent.devops.store.pojo.common.visible.StoreVisibleDeptResp
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.DELETE
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.PUT
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType

@Tag(name = "OPENAPI_STORE_DESK_SETTING_V4", description = "OPENAPI-研发商店工作台-成员、可见范围与授权")
@Path("/{apigwType:apigw-user|apigw-app|apigw}/v4/store/desk/settings")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Suppress("ALL")
@BkApigwApi(version = "v4")
interface ApigwStoreDeskSettingResourceV4 {

    @Operation(
        summary = "工作台-成员列表",
        tags = ["v4_user_store_desk_member_list", "v4_app_store_desk_member_list"]
    )
    @GET
    @Path("/types/{storeType}/codes/{storeCode}/members")
    @IgnoreProjectId(ignore = true)
    fun listMembers(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: StoreTypeEnum,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String
    ): Result<List<StoreMemberItem?>>

    @Operation(
        summary = "工作台-添加成员",
        tags = ["v4_user_store_desk_member_add", "v4_app_store_desk_member_add"]
    )
    @POST
    @Path("/members")
    @IgnoreProjectId(ignore = true)
    fun addMember(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "添加成员请求报文", required = true)
        storeMemberReq: StoreMemberReq
    ): Result<Boolean>

    @Operation(
        summary = "工作台-删除成员",
        tags = ["v4_user_store_desk_member_delete", "v4_app_store_desk_member_delete"]
    )
    @DELETE
    @Path("/types/{storeType}/codes/{storeCode}/members/{memberId}")
    @IgnoreProjectId(ignore = true)
    fun deleteMember(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: StoreTypeEnum,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String,
        @Parameter(description = "成员记录ID（成员列表中的 id）", required = true)
        @PathParam("memberId")
        memberId: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-修改成员的调试项目",
        tags = ["v4_user_store_desk_member_test_project", "v4_app_store_desk_member_test_project"]
    )
    @PUT
    @Path("/types/{storeType}/codes/{storeCode}/members/test/project")
    fun changeMemberTestProject(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: StoreTypeEnum,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String,
        @Parameter(description = "成员", required = true)
        @QueryParam("storeMember")
        storeMember: String,
        @Parameter(description = "新的调试项目代码", required = true)
        @QueryParam("projectCode")
        projectCode: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-查看组件可见范围",
        tags = ["v4_user_store_desk_visible_get", "v4_app_store_desk_visible_get"]
    )
    @GET
    @Path("/types/{storeType}/codes/{storeCode}/visibilities")
    @IgnoreProjectId(ignore = true)
    fun getVisibleDept(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: String,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String,
        @Parameter(description = "部门状态，多个用逗号分隔", required = false)
        @QueryParam("deptStatusInfos")
        deptStatusInfos: String? = null
    ): Result<StoreVisibleDeptResp?>

    @Operation(
        summary = "工作台-添加组件可见范围",
        tags = ["v4_user_store_desk_visible_add", "v4_app_store_desk_visible_add"]
    )
    @POST
    @Path("/visibilities")
    @IgnoreProjectId(ignore = true)
    fun addVisibleDept(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "可见范围请求报文", required = true)
        storeVisibleDeptReq: StoreVisibleDeptReq
    ): Result<Boolean>

    @Operation(
        summary = "工作台-删除组件可见范围",
        tags = ["v4_user_store_desk_visible_delete", "v4_app_store_desk_visible_delete"]
    )
    @DELETE
    @Path("/types/{storeType}/codes/{storeCode}/visibilities")
    @IgnoreProjectId(ignore = true)
    fun deleteVisibleDept(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: String,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String,
        @Parameter(description = "部门ID，多个用逗号分隔", required = true)
        @QueryParam("deptIds")
        deptIds: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-将代码库授权人改为当前用户",
        tags = ["v4_user_store_desk_repository_authorizer", "v4_app_store_desk_repository_authorizer"]
    )
    @PUT
    @Path("/types/{storeType}/codes/{storeCode}/repository/authorizer")
    @IgnoreProjectId(ignore = true)
    fun updateRepositoryAuthorizer(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: StoreTypeEnum,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-私有配置列表（值已脱敏）",
        tags = ["v4_user_store_desk_sensitive_list", "v4_app_store_desk_sensitive_list"]
    )
    @GET
    @Path("/types/{storeType}/codes/{storeCode}/sensitive/confs")
    @IgnoreProjectId(ignore = true)
    fun listSensitiveConf(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: StoreTypeEnum,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String,
        @Parameter(description = "字段类型，多个用逗号分隔", required = false)
        @QueryParam("types")
        types: String?
    ): Result<List<SensitiveConfResp>?>

    @Operation(
        summary = "工作台-新增私有配置",
        tags = ["v4_user_store_desk_sensitive_add", "v4_app_store_desk_sensitive_add"]
    )
    @POST
    @Path("/types/{storeType}/codes/{storeCode}/sensitive/confs")
    @IgnoreProjectId(ignore = true)
    fun addSensitiveConf(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: StoreTypeEnum,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String,
        @Parameter(description = "私有配置", required = true)
        sensitiveConfReq: SensitiveConfReq
    ): Result<Boolean>

    @Operation(
        summary = "工作台-修改私有配置",
        tags = ["v4_user_store_desk_sensitive_edit", "v4_app_store_desk_sensitive_edit"]
    )
    @PUT
    @Path("/types/{storeType}/codes/{storeCode}/sensitive/confs/{fieldId}")
    @IgnoreProjectId(ignore = true)
    fun editSensitiveConf(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: StoreTypeEnum,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String,
        @Parameter(description = "配置ID", required = true)
        @PathParam("fieldId")
        fieldId: String,
        @Parameter(description = "私有配置", required = true)
        sensitiveConfReq: SensitiveConfReq
    ): Result<Boolean>

    @Operation(
        summary = "工作台-删除私有配置",
        tags = ["v4_user_store_desk_sensitive_delete", "v4_app_store_desk_sensitive_delete"]
    )
    @DELETE
    @Path("/types/{storeType}/codes/{storeCode}/sensitive/confs")
    @IgnoreProjectId(ignore = true)
    fun deleteSensitiveConf(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: StoreTypeEnum,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String,
        @Parameter(description = "配置ID，多个用逗号分隔", required = true)
        @QueryParam("ids")
        ids: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-协作申请等审批列表",
        tags = ["v4_user_store_desk_approval_list", "v4_app_store_desk_approval_list"]
    )
    @GET
    @Path("/types/{storeType}/codes/{storeCode}/approvals")
    @IgnoreProjectId(ignore = true)
    fun listApprovals(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: StoreTypeEnum,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String,
        @Parameter(description = "申请人", required = false)
        @QueryParam("applicant")
        applicant: String?,
        @Parameter(description = "审批类型", required = false)
        @QueryParam("approveType")
        approveType: ApproveTypeEnum?,
        @Parameter(description = "审批状态", required = false)
        @QueryParam("approveStatus")
        approveStatus: ApproveStatusEnum?,
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int = 1,
        @Parameter(description = "每页数量", required = false)
        @QueryParam("pageSize")
        pageSize: Int = 10
    ): Result<Page<StoreApproveInfo>?>

    @Operation(
        summary = "工作台-审批协作申请",
        tags = ["v4_user_store_desk_approval_approve", "v4_app_store_desk_approval_approve"]
    )
    @PUT
    @Path("/types/{storeType}/codes/{storeCode}/approvals/{approveId}")
    @IgnoreProjectId(ignore = true)
    fun approve(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: StoreTypeEnum,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String,
        @Parameter(description = "审批ID", required = true)
        @PathParam("approveId")
        approveId: String,
        @Parameter(description = "审批结果", required = true)
        storeApproveRequest: StoreApproveRequest
    ): Result<Boolean>

    @Operation(
        summary = "工作台-组件发布构建日志",
        tags = ["v4_user_store_desk_build_logs", "v4_app_store_desk_build_logs"]
    )
    @GET
    @Path("/types/{storeType}/projects/{projectCode}/pipelines/{pipelineId}/builds/{buildId}/logs")
    fun getBuildLogs(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: StoreTypeEnum,
        @Parameter(description = "构建所在项目", required = true)
        @PathParam("projectCode")
        projectCode: String,
        @Parameter(description = "流水线ID", required = true)
        @PathParam("pipelineId")
        pipelineId: String,
        @Parameter(description = "构建ID", required = true)
        @PathParam("buildId")
        buildId: String
    ): Result<QueryLogs?>
}
