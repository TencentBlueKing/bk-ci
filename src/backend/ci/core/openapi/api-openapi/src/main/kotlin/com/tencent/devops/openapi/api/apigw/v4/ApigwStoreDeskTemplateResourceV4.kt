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
import com.tencent.devops.store.pojo.common.publication.StoreProcessInfo
import com.tencent.devops.store.pojo.template.MarketTemplateRelRequest
import com.tencent.devops.store.pojo.template.MarketTemplateReleaseReq
import com.tencent.devops.store.pojo.template.MarketTemplateUpdateV2Request
import com.tencent.devops.store.pojo.template.MyTemplateItemResponse
import com.tencent.devops.store.pojo.template.PublishStrategyUpdateReq
import com.tencent.devops.store.pojo.template.TemplateDetail
import com.tencent.devops.store.pojo.template.TemplateOfflineReq
import com.tencent.devops.store.pojo.template.TemplatePublishedVersionInfo
import com.tencent.devops.store.pojo.template.enums.TemplateStatusEnum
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

@Tag(name = "OPENAPI_STORE_DESK_TEMPLATE_V4", description = "OPENAPI-研发商店工作台-模板")
@Path("/{apigwType:apigw-user|apigw-app|apigw}/v4/store/desk/templates")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Suppress("ALL")
@BkApigwApi(version = "v4")
interface ApigwStoreDeskTemplateResourceV4 {

    @Operation(
        summary = "工作台-我的模板列表",
        tags = ["v4_user_store_desk_template_list", "v4_app_store_desk_template_list"]
    )
    @GET
    @Path("/")
    @IgnoreProjectId(ignore = true)
    fun listMyTemplates(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "模板名称", required = false)
        @QueryParam("templateName")
        templateName: String?,
        @Parameter(description = "所属项目名称", required = false)
        @QueryParam("projectName")
        projectName: String?,
        @Parameter(description = "模板状态", required = false)
        @QueryParam("status")
        status: TemplateStatusEnum?,
        @Parameter(description = "修改人", required = false)
        @QueryParam("modifier")
        modifier: String?,
        @Parameter(description = "描述", required = false)
        @QueryParam("description")
        description: String?,
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int = 1,
        @Parameter(description = "每页数量", required = false)
        @QueryParam("pageSize")
        pageSize: Int = 10
    ): Result<Page<MyTemplateItemResponse>>

    @Operation(
        summary = "工作台-模板详情",
        tags = ["v4_user_store_desk_template_get", "v4_app_store_desk_template_get"]
    )
    @GET
    @Path("/{templateCode}")
    @IgnoreProjectId(ignore = true)
    fun getTemplateDetail(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "模板代码", required = true)
        @PathParam("templateCode")
        templateCode: String
    ): Result<TemplateDetail?>

    @Operation(
        summary = "工作台-关联模板到研发商店",
        tags = ["v4_user_store_desk_template_relate", "v4_app_store_desk_template_relate"]
    )
    @POST
    @Path("/{templateCode}/relate")
    @IgnoreProjectId(ignore = true)
    fun relateTemplate(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "模板代码", required = true)
        @PathParam("templateCode")
        templateCode: String,
        @Parameter(description = "关联请求报文", required = true)
        marketTemplateRelRequest: MarketTemplateRelRequest
    ): Result<Boolean>

    @Operation(
        summary = "工作台-上架/升级模板",
        tags = ["v4_user_store_desk_template_release", "v4_app_store_desk_template_release"]
    )
    @PUT
    @Path("/release")
    @IgnoreProjectId(ignore = true)
    fun releaseTemplate(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "上架请求报文", required = true)
        request: MarketTemplateUpdateV2Request
    ): Result<String>

    @Operation(
        summary = "工作台-发布模板版本",
        tags = ["v4_user_store_desk_template_release_versions", "v4_app_store_desk_template_release_versions"]
    )
    @PUT
    @Path("/release/versions")
    @IgnoreProjectId(ignore = true)
    fun releaseTemplateVersions(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "发布版本请求报文", required = true)
        request: MarketTemplateReleaseReq
    ): Result<Boolean>

    @Operation(
        summary = "工作台-模板发布进度",
        tags = ["v4_user_store_desk_template_process", "v4_app_store_desk_template_process"]
    )
    @GET
    @Path("/{templateCode}/process")
    @IgnoreProjectId(ignore = true)
    fun getTemplateProcess(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "模板代码", required = true)
        @PathParam("templateCode")
        templateCode: String
    ): Result<StoreProcessInfo>

    @Operation(
        summary = "工作台-取消模板发布",
        tags = ["v4_user_store_desk_template_cancel", "v4_app_store_desk_template_cancel"]
    )
    @PUT
    @Path("/{templateCode}/cancel")
    @IgnoreProjectId(ignore = true)
    fun cancelTemplateRelease(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "模板代码", required = true)
        @PathParam("templateCode")
        templateCode: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-下架模板",
        tags = ["v4_user_store_desk_template_offline", "v4_app_store_desk_template_offline"]
    )
    @PUT
    @Path("/{templateCode}/offline")
    @IgnoreProjectId(ignore = true)
    fun offlineTemplate(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "模板代码", required = true)
        @PathParam("templateCode")
        templateCode: String,
        @Parameter(description = "下架请求报文", required = true)
        request: TemplateOfflineReq
    ): Result<Boolean>

    @Operation(
        summary = "工作台-删除模板",
        tags = ["v4_user_store_desk_template_delete", "v4_app_store_desk_template_delete"]
    )
    @DELETE
    @Path("/{templateCode}")
    @IgnoreProjectId(ignore = true)
    fun deleteTemplate(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "模板代码", required = true)
        @PathParam("templateCode")
        templateCode: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-修改模板发布策略",
        tags = ["v4_user_store_desk_template_publish_strategy", "v4_app_store_desk_template_publish_strategy"]
    )
    @PUT
    @Path("/{templateCode}/publish/strategy")
    @IgnoreProjectId(ignore = true)
    fun updateTemplatePublishStrategy(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "模板代码", required = true)
        @PathParam("templateCode")
        templateCode: String,
        @Parameter(description = "发布策略", required = true)
        strategy: PublishStrategyUpdateReq
    ): Result<Boolean>

    @Operation(
        summary = "工作台-模板上架历史",
        tags = ["v4_user_store_desk_template_history", "v4_app_store_desk_template_history"]
    )
    @GET
    @Path("/{templateCode}/published/history")
    @IgnoreProjectId(ignore = true)
    fun listTemplatePublishedHistory(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "模板代码", required = true)
        @PathParam("templateCode")
        templateCode: String,
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int = 1,
        @Parameter(description = "每页数量", required = false)
        @QueryParam("pageSize")
        pageSize: Int = 10
    ): Result<Page<TemplatePublishedVersionInfo>>
}
