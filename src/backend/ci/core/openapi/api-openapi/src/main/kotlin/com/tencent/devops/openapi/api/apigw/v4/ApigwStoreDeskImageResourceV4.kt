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
import com.tencent.devops.store.pojo.common.version.StoreShowVersionInfo
import com.tencent.devops.store.pojo.image.request.ImageBaseInfoUpdateRequest
import com.tencent.devops.store.pojo.image.request.MarketImageRelRequest
import com.tencent.devops.store.pojo.image.request.MarketImageUpdateRequest
import com.tencent.devops.store.pojo.image.request.OfflineMarketImageReq
import com.tencent.devops.store.pojo.image.response.ImageDetail
import com.tencent.devops.store.pojo.image.response.MyImage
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

@Tag(name = "OPENAPI_STORE_DESK_IMAGE_V4", description = "OPENAPI-研发商店工作台-镜像")
@Path("/{apigwType:apigw-user|apigw-app|apigw}/v4/store/desk/images")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Suppress("ALL")
@BkApigwApi(version = "v4")
interface ApigwStoreDeskImageResourceV4 {

    @Operation(
        summary = "工作台-我的镜像列表",
        tags = ["v4_user_store_desk_image_list", "v4_app_store_desk_image_list"]
    )
    @GET
    @Path("/")
    @IgnoreProjectId(ignore = true)
    fun listMyImages(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像名称", required = false)
        @QueryParam("imageName")
        imageName: String?,
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int?,
        @Parameter(description = "每页数量", required = false)
        @QueryParam("pageSize")
        pageSize: Int?
    ): Result<Page<MyImage>>

    @Operation(
        summary = "工作台-镜像详情",
        tags = ["v4_user_store_desk_image_get", "v4_app_store_desk_image_get"]
    )
    @GET
    @Path("/{imageCode}")
    @IgnoreProjectId(ignore = true)
    fun getImageDetail(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像代码", required = true)
        @PathParam("imageCode")
        imageCode: String
    ): Result<ImageDetail>

    @Operation(
        summary = "工作台-镜像版本列表",
        tags = ["v4_user_store_desk_image_versions", "v4_app_store_desk_image_versions"]
    )
    @GET
    @Path("/{imageCode}/versions")
    @IgnoreProjectId(ignore = true)
    fun listImageVersions(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像代码", required = true)
        @PathParam("imageCode")
        imageCode: String,
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int?,
        @Parameter(description = "每页数量", required = false)
        @QueryParam("pageSize")
        pageSize: Int?
    ): Result<Page<ImageDetail>>

    @Operation(
        summary = "工作台-关联镜像到研发商店",
        tags = ["v4_user_store_desk_image_relate", "v4_app_store_desk_image_relate"]
    )
    @POST
    @Path("/{imageCode}/relate")
    @IgnoreProjectId(ignore = true)
    fun relateImage(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像代码", required = true)
        @PathParam("imageCode")
        imageCode: String,
        @Parameter(description = "关联请求报文", required = true)
        marketImageRelRequest: MarketImageRelRequest
    ): Result<String>

    @Operation(
        summary = "工作台-上架/升级镜像",
        tags = ["v4_user_store_desk_image_release", "v4_app_store_desk_image_release"]
    )
    @PUT
    @Path("/release")
    @IgnoreProjectId(ignore = true)
    fun releaseImage(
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
        marketImageUpdateRequest: MarketImageUpdateRequest
    ): Result<String?>

    @Operation(
        summary = "工作台-镜像发布进度",
        tags = ["v4_user_store_desk_image_process", "v4_app_store_desk_image_process"]
    )
    @GET
    @Path("/ids/{imageId}/process")
    @IgnoreProjectId(ignore = true)
    fun getImageProcess(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像版本ID", required = true)
        @PathParam("imageId")
        imageId: String
    ): Result<StoreProcessInfo>

    @Operation(
        summary = "工作台-取消镜像发布",
        tags = ["v4_user_store_desk_image_cancel", "v4_app_store_desk_image_cancel"]
    )
    @PUT
    @Path("/ids/{imageId}/cancel")
    @IgnoreProjectId(ignore = true)
    fun cancelImageRelease(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像版本ID", required = true)
        @PathParam("imageId")
        imageId: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-镜像重新验证",
        tags = ["v4_user_store_desk_image_recheck", "v4_app_store_desk_image_recheck"]
    )
    @PUT
    @Path("/ids/{imageId}/recheck")
    @IgnoreProjectId(ignore = true)
    fun recheckImage(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像版本ID", required = true)
        @PathParam("imageId")
        imageId: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-镜像测试通过",
        tags = ["v4_user_store_desk_image_pass_test", "v4_app_store_desk_image_pass_test"]
    )
    @PUT
    @Path("/ids/{imageId}/test/pass")
    @IgnoreProjectId(ignore = true)
    fun passImageTest(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像版本ID", required = true)
        @PathParam("imageId")
        imageId: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-下架镜像",
        tags = ["v4_user_store_desk_image_offline", "v4_app_store_desk_image_offline"]
    )
    @PUT
    @Path("/{imageCode}/offline")
    @IgnoreProjectId(ignore = true)
    fun offlineImage(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像代码", required = true)
        @PathParam("imageCode")
        imageCode: String,
        @Parameter(description = "下架请求报文", required = true)
        offlineMarketImageReq: OfflineMarketImageReq
    ): Result<Boolean>

    @Operation(
        summary = "工作台-删除镜像",
        tags = ["v4_user_store_desk_image_delete", "v4_app_store_desk_image_delete"]
    )
    @DELETE
    @Path("/{imageCode}")
    @IgnoreProjectId(ignore = true)
    fun deleteImage(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像代码", required = true)
        @PathParam("imageCode")
        imageCode: String
    ): Result<Boolean>

    @Operation(
        summary = "工作台-修改镜像基本信息",
        tags = ["v4_user_store_desk_image_base_info", "v4_app_store_desk_image_base_info"]
    )
    @PUT
    @Path("/{imageCode}/base/info")
    @IgnoreProjectId(ignore = true)
    fun updateImageBaseInfo(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像代码", required = true)
        @PathParam("imageCode")
        imageCode: String,
        @Parameter(description = "基本信息，只传要改的字段", required = true)
        imageBaseInfoUpdateRequest: ImageBaseInfoUpdateRequest
    ): Result<Boolean>

    @Operation(
        summary = "工作台-镜像新版本号建议",
        tags = ["v4_user_store_desk_image_version_suggest", "v4_app_store_desk_image_version_suggest"]
    )
    @GET
    @Path("/{imageCode}/version/suggest")
    @IgnoreProjectId(ignore = true)
    fun getImageShowVersionInfo(
        @Parameter(description = "appCode", required = true)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "镜像代码", required = true)
        @PathParam("imageCode")
        imageCode: String
    ): Result<StoreShowVersionInfo>
}
