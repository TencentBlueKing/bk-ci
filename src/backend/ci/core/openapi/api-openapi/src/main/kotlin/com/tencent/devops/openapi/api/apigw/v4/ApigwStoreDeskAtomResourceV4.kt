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
import com.tencent.devops.store.pojo.atom.AtomBaseInfoUpdateRequest
import com.tencent.devops.store.pojo.atom.AtomOfflineReq
import com.tencent.devops.store.pojo.atom.AtomVersion
import com.tencent.devops.store.pojo.atom.AtomVersionListItem
import com.tencent.devops.store.pojo.atom.MarketAtomUpdateRequest
import com.tencent.devops.store.pojo.common.publication.StoreProcessInfo
import com.tencent.devops.store.pojo.common.version.StoreShowVersionInfo
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.DELETE
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.PUT
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType

@Tag(name = "OPENAPI_STORE_DESK_ATOM_V4", description = "OPENAPI-研发商店工作台-插件")
@Path("/{apigwType:apigw-user|apigw-app|apigw}/v4/store/desk/atoms")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Suppress("ALL")
@BkApigwApi(version = "v4")
interface ApigwStoreDeskAtomResourceV4 {

    @Operation(
        summary = "工作台-根据版本ID查插件详情",
        tags = ["v4_user_store_desk_atom_get", "v4_app_store_desk_atom_get"]
    )
    @GET
    @Path("/ids/{atomId}")
    @IgnoreProjectId(ignore = true)
    fun getAtomById(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件版本ID", required = true)
        @PathParam("atomId")
        atomId: String
    ): Result<AtomVersion?>

    @Operation(
        summary = "工作台-插件版本列表",
        tags = ["v4_user_store_desk_atom_versions", "v4_app_store_desk_atom_versions"]
    )
    @GET
    @Path("/{atomCode}/versions")
    @IgnoreProjectId(ignore = true)
    fun listAtomVersions(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件代码", required = true)
        @PathParam("atomCode")
        atomCode: String,
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int = 1,
        @Parameter(description = "每页数量", required = false)
        @QueryParam("pageSize")
        pageSize: Int = 10
    ): Result<Page<AtomVersionListItem>>

    @Operation(
        summary = "工作台-正式发布/升级插件",
        tags = ["v4_user_store_desk_atom_release", "v4_app_store_desk_atom_release"]
    )
    @PUT
    @Path("/release")
    fun releaseAtom(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件调试项目代码", required = true)
        @QueryParam("projectCode")
        projectCode: String,
        @Parameter(description = "升级插件请求报文", required = true)
        marketAtomUpdateRequest: MarketAtomUpdateRequest
    ): Result<String?>

    @Operation(
        summary = "工作台-插件发布进度",
        tags = ["v4_user_store_desk_atom_process", "v4_app_store_desk_atom_process"]
    )
    @GET
    @Path("/ids/{atomId}/process")
    @IgnoreProjectId(ignore = true)
    fun getAtomProcess(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件版本ID", required = true)
        @PathParam("atomId")
        atomId: String
    ): Result<StoreProcessInfo>

    @Operation(
        summary = "工作台-取消插件发布",
        tags = ["v4_user_store_desk_atom_cancel", "v4_app_store_desk_atom_cancel"]
    )
    @PUT
    @Path("/ids/{atomId}/cancel")
    @IgnoreProjectId(ignore = true)
    fun cancelAtomRelease(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件版本ID", required = true)
        @PathParam("atomId")
        atomId: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-插件测试通过",
        tags = ["v4_user_store_desk_atom_pass_test", "v4_app_store_desk_atom_pass_test"]
    )
    @PUT
    @Path("/ids/{atomId}/test/pass")
    @IgnoreProjectId(ignore = true)
    fun passAtomTest(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件版本ID", required = true)
        @PathParam("atomId")
        atomId: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-结束插件分支版本测试",
        tags = ["v4_user_store_desk_atom_end_test", "v4_app_store_desk_atom_end_test"]
    )
    @PUT
    @Path("/ids/{atomId}/test/end")
    @IgnoreProjectId(ignore = true)
    fun endAtomBranchTest(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件版本ID", required = true)
        @PathParam("atomId")
        atomId: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-检查插件能否新增大版本",
        tags = ["v4_user_store_desk_atom_check_main_version", "v4_app_store_desk_atom_check_main_version"]
    )
    @GET
    @Path("/{atomCode}/main/version/check")
    @IgnoreProjectId(ignore = true)
    fun checkAtomCanAddMainVersion(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件代码", required = true)
        @PathParam("atomCode")
        atomCode: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-下架插件",
        tags = ["v4_user_store_desk_atom_offline", "v4_app_store_desk_atom_offline"]
    )
    @PUT
    @Path("/{atomCode}/offline")
    @IgnoreProjectId(ignore = true)
    fun offlineAtom(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件代码", required = true)
        @PathParam("atomCode")
        atomCode: String,
        @Parameter(description = "下架请求报文", required = true)
        atomOfflineReq: AtomOfflineReq
    ): Result<Boolean>

    @Operation(
        summary = "工作台-删除插件",
        tags = ["v4_user_store_desk_atom_delete", "v4_app_store_desk_atom_delete"]
    )
    @DELETE
    @Path("/{atomCode}")
    @IgnoreProjectId(ignore = true)
    fun deleteAtom(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件代码", required = true)
        @PathParam("atomCode")
        atomCode: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-修改插件基本信息",
        tags = ["v4_user_store_desk_atom_base_info", "v4_app_store_desk_atom_base_info"]
    )
    @PUT
    @Path("/{atomCode}/base/info")
    @IgnoreProjectId(ignore = true)
    fun updateAtomBaseInfo(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件代码", required = true)
        @PathParam("atomCode")
        atomCode: String,
        @Parameter(description = "基本信息，只传要改的字段", required = true)
        atomBaseInfoUpdateRequest: AtomBaseInfoUpdateRequest
    ): Result<Boolean>

    @Operation(
        summary = "工作台-插件新版本号建议",
        tags = ["v4_user_store_desk_atom_version_suggest", "v4_app_store_desk_atom_version_suggest"]
    )
    @GET
    @Path("/{atomCode}/version/suggest")
    @IgnoreProjectId(ignore = true)
    fun getAtomShowVersionInfo(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "插件代码", required = true)
        @PathParam("atomCode")
        atomCode: String
    ): Result<StoreShowVersionInfo>
}
