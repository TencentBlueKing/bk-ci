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
import com.tencent.devops.openapi.BkApigwApi
import com.tencent.devops.openapi.IgnoreProjectId
import com.tencent.devops.store.pojo.common.InstallStoreReq
import com.tencent.devops.store.pojo.common.MyStoreComponent
import com.tencent.devops.store.pojo.common.StoreBaseInfoUpdateRequest
import com.tencent.devops.store.pojo.common.StoreReleaseInfoUpdateRequest
import com.tencent.devops.store.pojo.common.UnInstallReq
import com.tencent.devops.store.pojo.common.enums.StoreTypeEnum
import com.tencent.devops.store.pojo.common.publication.StoreCreateRequest
import com.tencent.devops.store.pojo.common.publication.StoreCreateResponse
import com.tencent.devops.store.pojo.common.publication.StoreOfflineRequest
import com.tencent.devops.store.pojo.common.publication.StoreProcessInfo
import com.tencent.devops.store.pojo.common.publication.StoreUpdateRequest
import com.tencent.devops.store.pojo.common.publication.StoreUpdateResponse
import com.tencent.devops.store.pojo.common.test.StoreTestItem
import com.tencent.devops.store.pojo.common.test.StoreTestRequest
import com.tencent.devops.store.pojo.common.version.StoreComponentVersionItem
import com.tencent.devops.store.pojo.common.version.StoreShowVersionInfo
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

@Tag(name = "OPENAPI_STORE_DESK_COMPONENT_V4", description = "OPENAPI-研发商店工作台-通用组件发布")
@Path("/{apigwType:apigw-user|apigw-app|apigw}/v4/store/desk/components")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Suppress("ALL")
@BkApigwApi(version = "v4")
interface ApigwStoreDeskComponentResourceV4 {

    @Operation(
        summary = "工作台-我的组件列表",
        tags = ["v4_user_store_desk_component_list", "v4_app_store_desk_component_list"]
    )
    @GET
    @Path("/types/{storeType}")
    @IgnoreProjectId(ignore = true)
    fun listMyComponents(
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
        @Parameter(description = "组件名称", required = false)
        @QueryParam("name")
        name: String?,
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int = 1,
        @Parameter(description = "每页数量", required = false)
        @QueryParam("pageSize")
        pageSize: Int = 10
    ): Result<Page<MyStoreComponent>?>

    @Operation(
        summary = "工作台-组件版本列表",
        tags = ["v4_user_store_desk_component_versions", "v4_app_store_desk_component_versions"]
    )
    @GET
    @Path("/types/{storeType}/codes/{storeCode}/versions")
    @IgnoreProjectId(ignore = true)
    fun listComponentVersions(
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
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int = 1,
        @Parameter(description = "每页数量", required = false)
        @QueryParam("pageSize")
        pageSize: Int = 10,
        @Parameter(description = "是否只查可用版本", required = false)
        @QueryParam("availableFlag")
        availableFlag: Boolean? = null
    ): Result<Page<StoreComponentVersionItem>>

    @Operation(
        summary = "工作台-删除组件",
        tags = ["v4_user_store_desk_component_delete", "v4_app_store_desk_component_delete"]
    )
    @DELETE
    @Path("/types/{storeType}/codes/{storeCode}")
    @IgnoreProjectId(ignore = true)
    fun deleteComponent(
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
        storeCode: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-新增组件（通用发布流程）",
        tags = ["v4_user_store_desk_component_create", "v4_app_store_desk_component_create"]
    )
    @POST
    @Path("/")
    @IgnoreProjectId(ignore = true)
    fun createComponent(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "新增组件请求报文", required = true)
        storeCreateRequest: StoreCreateRequest
    ): Result<StoreCreateResponse?>

    @Operation(
        summary = "工作台-发布/升级组件（通用发布流程）",
        tags = ["v4_user_store_desk_component_update", "v4_app_store_desk_component_update"]
    )
    @PUT
    @Path("/")
    @IgnoreProjectId(ignore = true)
    fun updateComponent(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "更新组件请求报文", required = true)
        storeUpdateRequest: StoreUpdateRequest
    ): Result<StoreUpdateResponse?>

    @Operation(
        summary = "工作台-组件发布进度",
        tags = ["v4_user_store_desk_component_process", "v4_app_store_desk_component_process"]
    )
    @GET
    @Path("/{storeId}/process")
    @IgnoreProjectId(ignore = true)
    fun getComponentProcess(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件版本ID", required = true)
        @PathParam("storeId")
        storeId: String
    ): Result<StoreProcessInfo>

    @Operation(
        summary = "工作台-取消组件发布",
        tags = ["v4_user_store_desk_component_cancel", "v4_app_store_desk_component_cancel"]
    )
    @PUT
    @Path("/{storeId}/cancel")
    @IgnoreProjectId(ignore = true)
    fun cancelComponentRelease(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件版本ID", required = true)
        @PathParam("storeId")
        storeId: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-组件测试通过",
        tags = ["v4_user_store_desk_component_pass_test", "v4_app_store_desk_component_pass_test"]
    )
    @PUT
    @Path("/{storeId}/test/pass")
    @IgnoreProjectId(ignore = true)
    fun passComponentTest(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件版本ID", required = true)
        @PathParam("storeId")
        storeId: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-组件重新构建",
        tags = ["v4_user_store_desk_component_rebuild", "v4_app_store_desk_component_rebuild"]
    )
    @PUT
    @Path("/{storeId}/rebuild")
    @IgnoreProjectId(ignore = true)
    fun rebuildComponent(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件版本ID", required = true)
        @PathParam("storeId")
        storeId: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-组件发布流程回退到上一步",
        tags = ["v4_user_store_desk_component_back", "v4_app_store_desk_component_back"]
    )
    @PUT
    @Path("/{storeId}/back")
    @IgnoreProjectId(ignore = true)
    fun backComponentStep(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件版本ID", required = true)
        @PathParam("storeId")
        storeId: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-填写组件发布信息",
        tags = ["v4_user_store_desk_component_release_info", "v4_app_store_desk_component_release_info"]
    )
    @PUT
    @Path("/{storeId}/release/info")
    @IgnoreProjectId(ignore = true)
    fun editComponentReleaseInfo(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "组件版本ID", required = true)
        @PathParam("storeId")
        storeId: String,
        @Parameter(description = "发布信息", required = true)
        storeReleaseInfoUpdateRequest: StoreReleaseInfoUpdateRequest
    ): Result<Boolean>

    @Operation(
        summary = "工作台-下架组件",
        tags = ["v4_user_store_desk_component_offline", "v4_app_store_desk_component_offline"]
    )
    @PUT
    @Path("/offline")
    @IgnoreProjectId(ignore = true)
    fun offlineComponent(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "下架请求报文", required = true)
        storeOfflineRequest: StoreOfflineRequest
    ): Result<Boolean>

    @Operation(
        summary = "工作台-修改组件基本信息",
        tags = ["v4_user_store_desk_component_base_info", "v4_app_store_desk_component_base_info"]
    )
    @PUT
    @Path("/types/{storeType}/codes/{storeCode}/base/info")
    @IgnoreProjectId(ignore = true)
    fun updateComponentBaseInfo(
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
        @Parameter(description = "基本信息，只传要改的字段", required = true)
        storeBaseInfoUpdateRequest: StoreBaseInfoUpdateRequest
    ): Result<Boolean>

    @Operation(
        summary = "工作台-组件新版本号建议",
        tags = ["v4_user_store_desk_component_version_suggest", "v4_app_store_desk_component_version_suggest"]
    )
    @GET
    @Path("/types/{storeType}/codes/{storeCode}/version/suggest")
    @IgnoreProjectId(ignore = true)
    fun getComponentShowVersionInfo(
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
        storeCode: String
    ): Result<StoreShowVersionInfo>

    @Operation(
        summary = "工作台-查看组件测试信息",
        tags = ["v4_user_store_desk_component_test_info_get", "v4_app_store_desk_component_test_info_get"]
    )
    @GET
    @Path("/types/{storeType}/codes/{storeCode}/test/info")
    @IgnoreProjectId(ignore = true)
    fun getStoreTestInfo(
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
    ): Result<Set<StoreTestItem>>

    @Operation(
        summary = "工作台-保存组件测试信息",
        tags = ["v4_user_store_desk_component_test_info_save", "v4_app_store_desk_component_test_info_save"]
    )
    @PUT
    @Path("/types/{storeType}/codes/{storeCode}/test/info")
    @IgnoreProjectId(ignore = true)
    fun saveStoreTestInfo(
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
        @Parameter(description = "测试信息", required = true)
        storeTestRequest: StoreTestRequest
    ): Result<Boolean>

    @Operation(
        summary = "安装组件到项目（通用，任意类型）",
        tags = ["v4_user_store_desk_component_install", "v4_app_store_desk_component_install"]
    )
    @POST
    @Path("/install")
    @IgnoreProjectId(ignore = true)
    fun installComponent(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "安装请求报文", required = true)
        installStoreReq: InstallStoreReq
    ): Result<Boolean>

    @Operation(
        summary = "从项目卸载组件（通用，任意类型）",
        tags = ["v4_user_store_desk_component_uninstall", "v4_app_store_desk_component_uninstall"]
    )
    @PUT
    @Path("/projects/{projectCode}/types/{storeType}/codes/{storeCode}/uninstall")
    fun uninstallComponent(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目代码", required = true)
        @PathParam("projectCode")
        projectCode: String,
        @Parameter(description = "组件类型", required = true)
        @PathParam("storeType")
        storeType: String,
        @Parameter(description = "组件代码", required = true)
        @PathParam("storeCode")
        storeCode: String,
        @Parameter(description = "卸载原因", required = true)
        unInstallReq: UnInstallReq
    ): Result<Boolean>
}
