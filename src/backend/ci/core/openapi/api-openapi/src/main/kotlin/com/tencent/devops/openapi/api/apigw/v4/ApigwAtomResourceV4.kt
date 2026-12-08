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
package com.tencent.devops.openapi.api.apigw.v4

import com.tencent.devops.common.api.auth.AUTH_HEADER_BK_TENANT_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_APP_CODE
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_USER_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.web.annotation.BkField
import com.tencent.devops.common.web.constant.BkStyleEnum
import com.tencent.devops.openapi.BkApigwApi
import com.tencent.devops.store.pojo.atom.AtomPipeline
import com.tencent.devops.store.pojo.atom.AtomResp
import com.tencent.devops.store.pojo.atom.AtomRespItem
import com.tencent.devops.store.pojo.atom.AtomSelectResp
import com.tencent.devops.store.pojo.atom.AtomVersion
import com.tencent.devops.store.pojo.atom.InstallAtomReq
import com.tencent.devops.store.pojo.atom.MarketAtomResp
import com.tencent.devops.store.pojo.atom.PipelineAtom
import com.tencent.devops.store.pojo.atom.enums.AtomCategoryEnum
import com.tencent.devops.store.pojo.atom.enums.AtomTypeEnum
import com.tencent.devops.store.pojo.atom.enums.MarketAtomSortTypeEnum
import com.tencent.devops.store.pojo.common.contract.StoreComponentContractInfo
import com.tencent.devops.store.pojo.common.enums.ServiceScopeEnum
import com.tencent.devops.store.pojo.common.statistic.StoreStatistic
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.DefaultValue
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType

@Tag(name = "OPENAPI_ATOM_V4", description = "OPENAPI-插件资源")
@Path("/{apigwType:apigw-user|apigw-app|apigw}/v4/atoms")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Suppress("ALL")
@BkApigwApi(version = "v4")
interface ApigwAtomResourceV4 {
    @Operation(summary = "根据插件代码获取插件详细信息", tags = ["v4_app_atom_get", "v4_user_atom_get"])
    @GET
    @Path("/atom_info")
    fun getAtomByCode(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "插件代码", required = true)
        @QueryParam("atomCode")
        atomCode: String,
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        userId: String,
        @Parameter(description = "租户ID", required = false)
        @HeaderParam(AUTH_HEADER_BK_TENANT_ID)
        tenantId: String? = null
    ): Result<AtomVersion?>

    @Operation(summary = "根据插件代码获取插件统计信息", tags = ["v4_app_atom_statistic", "v4_user_atom_statistic"])
    @GET
    @Path("/atom_statistic")
    fun getAtomStatisticByCode(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "插件代码", required = true)
        @QueryParam("atomCode")
        atomCode: String,
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        userId: String
    ): Result<StoreStatistic>

    @Operation(
        summary = "根据插件代码获取使用的流水线详情",
        tags = ["v4_user_atom_pipeline_list", "v4_app_atom_pipeline_list"]
    )
    @GET
    @Path("/atom_pipelines")
    fun getAtomPipelinesByCode(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "插件代码", required = true)
        @QueryParam("atomCode")
        atomCode: String,
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        userId: String,
        @Parameter(description = "第几页", required = false, example = "1")
        @QueryParam("page")
        page: Int?,
        @Parameter(description = "每页条数(默认20, 最大100)", required = false, example = "20")
        @QueryParam("pageSize")
        pageSize: Int?
    ): Result<Page<AtomPipeline>>

    @Operation(summary = "安装插件到项目", tags = ["v4_user_atom_install", "v4_app_atom_install", "ai_user_atom_install"])
    @POST
    @Path("/install_atom")
    fun installAtom(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "租户ID", required = false)
        @HeaderParam(AUTH_HEADER_BK_TENANT_ID)
        tenantId: String? = null,
        @Parameter(description = "渠道类型", required = false)
        @QueryParam("channelCode")
        channelCode: ChannelCode? = ChannelCode.getRequestChannelCode(),
        @Parameter(description = "安装插件到项目请求报文体", required = true)
        installAtomReq: InstallAtomReq
    ): Result<Boolean>

    @Operation(
        summary = "查看插件的yml 2.0信息",
        tags = ["v4_user_atom_yml_v2_detail", "v4_app_atom_yml_v2_detail", "ai_user_atom_yml_v2_detail"]
    )
    @GET
    @Path("/atom_yml_v2_detail")
    fun getAtomYmlV2Info(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "插件代码", required = true)
        @QueryParam("atomCode")
        atomCode: String,
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        userId: String,
        @Parameter(description = "是否展示系统自带的yml信息", required = false)
        @QueryParam("defaultShowFlag")
        defaultShowFlag: Boolean?
    ): Result<String?>

    @Operation(summary = "根据插件代码获取插件详细信息", tags = ["v4_user_atom_detail", "ai_user_atom_detail"])
    @GET
    @Path("/atom_detail")
    fun getAtomDetail(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "插件代码", required = true)
        @QueryParam("atomCode")
        atomCode: String,
        @Parameter(description = "版本号", required = true)
        @QueryParam("version")
        version: String,
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        userId: String,
        @Parameter(description = "租户ID", required = false)
        @HeaderParam(AUTH_HEADER_BK_TENANT_ID)
        tenantId: String? = null,
        @Parameter(description = "支持的服务范围", required = false)
        @QueryParam("serviceScope")
        serviceScope: ServiceScopeEnum? = null
    ): Result<PipelineAtom?>

    @Operation(
        summary = "获取插件运行时契约，没有契约时返回空",
        tags = ["v4_user_atom_contract", "v4_app_atom_contract", "ai_user_atom_contract"]
    )
    @GET
    @Path("/atom_contract")
    fun getAtomContract(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        userId: String,
        @Parameter(description = "插件代码", required = true)
        @QueryParam("atomCode")
        atomCode: String,
        @Parameter(description = "视图类型：card（默认，精简卡片）/ full（完整契约）", required = false)
        @QueryParam("view")
        @DefaultValue("card")
        view: String?
    ): Result<StoreComponentContractInfo?>

    @Operation(
        summary = "插件选型检索：按检索词从全商店召回有运行时契约的插件，返回可用状态与不适用场景",
        tags = ["v4_user_atom_select", "v4_app_atom_select", "ai_user_atom_select"]
    )
    @GET
    @Path("/atom_select")
    fun selectAtoms(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        userId: String,
        @Parameter(description = "项目编码", required = true)
        @QueryParam("projectCode")
        projectCode: String,
        @Parameter(
            description = "检索词，逗号、顿号或空白分隔，最多 8 个，例如 COS,对象存储,上传,upload；等于插件代码或插件名时置顶",
            required = true
        )
        @QueryParam("keywords")
        keywords: String,
        @Parameter(description = "job类型：AGENT（编译环境）/ AGENT_LESS（无编译环境）", required = false)
        @QueryParam("jobType")
        jobType: String?,
        @Parameter(description = "操作系统（ALL/WINDOWS/LINUX/MACOS）", required = false)
        @QueryParam("os")
        os: String?,
        @Parameter(description = "插件所属范畴，TRIGGER：触发器类插件 TASK：任务类插件", required = false)
        @QueryParam("category")
        category: String? = AtomCategoryEnum.TASK.name,
        @Parameter(description = "返回条数，1～20，默认 10", required = false)
        @QueryParam("limit")
        limit: Int? = null
    ): Result<AtomSelectResp>

    @Operation(summary = "获取所有流水线插件信息", tags = ["v4_user_atom_search", "ai_user_atom_search"])
    @GET
    @Path("/atom_search")
    fun list(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "租户ID", required = false)
        @HeaderParam(AUTH_HEADER_BK_TENANT_ID)
        tenantId: String? = null,
        @Parameter(description = "支持的服务范围：PIPELINE / QUALITY / CREATIVE_STREAM（默认 PIPELINE）", required = false)
        @QueryParam("serviceScope")
        @DefaultValue("PIPELINE")
        serviceScope: ServiceScopeEnum? = ServiceScopeEnum.PIPELINE,
        @Parameter(description = "搜索关键字", required = false)
        @QueryParam("keyword")
        keyword: String?,
        @Parameter(description = "插件分类", required = false)
        @QueryParam("classifyCode")
        classifyCode: String?,
        @Parameter(description = "功能标签", required = false)
        @QueryParam("labelCode")
        labelCode: String?,
        @Parameter(description = "评分", required = false)
        @QueryParam("score")
        score: Int?,
        @Parameter(description = "研发来源", required = false)
        @QueryParam("rdType")
        rdType: AtomTypeEnum?,
        @Parameter(description = "yaml是否可用", required = false)
        @QueryParam("yamlFlag")
        yamlFlag: Boolean?,
        @Parameter(description = "是否推荐标识 true：推荐，false：不推荐", required = false)
        @QueryParam("recommendFlag")
        recommendFlag: Boolean?,
        @Parameter(description = "是否有红线指标", required = false)
        @QueryParam("qualityFlag")
        qualityFlag: Boolean?,
        @Parameter(description = "排序", required = false)
        @QueryParam("sortType")
        sortType: MarketAtomSortTypeEnum? = MarketAtomSortTypeEnum.CREATE_TIME,
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int?,
        @Parameter(description = "每页数量", required = false)
        @QueryParam("pageSize")
        pageSize: Int?
    ): Result<MarketAtomResp>

    @Operation(
        summary = "获取所有流水线插件信息",
        tags = ["v4_user_atom_list_all", "v4_app_atom_list_all", "ai_user_atom_list_all"]
    )
    @GET
    @Path("/atom_list")
    fun listAllPipelineAtoms(
        @Parameter(description = "appCode", required = true, example = AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_APP_CODE)
        appCode: String?,
        @Parameter(description = "apigw Type", required = true)
        @PathParam("apigwType")
        apigwType: String?,
        @Parameter(description = "userId", required = true, example = AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_DEVOPS_USER_ID)
        userId: String,
        @Parameter(description = "项目编码", required = true)
        @QueryParam("projectCode")
        projectCode: String,
        @Parameter(description = "支持的服务范围：PIPELINE / QUALITY / CREATIVE_STREAM", required = false)
        @QueryParam("serviceScope")
        serviceScope: String?,
        @Parameter(description = "job类型。流水线：AGENT（编译环境）/ AGENT_LESS（无编译环境）；创作流：CREATIVE_STREAM（创作任务）/ CLOUD_TASK（云任务）", required = false)
        @QueryParam("jobType")
        jobType: String?,
        @Parameter(description = "操作系统（ALL/WINDOWS/LINUX/MACOS）", required = false)
        @QueryParam("os")
        os: String?,
        @Parameter(description = "插件所属范畴，TRIGGER：触发器类插件 TASK：任务类插件", required = false)
        @QueryParam("category")
        category: String? = AtomCategoryEnum.TASK.name,
        @Parameter(description = "插件分类id", required = false)
        @QueryParam("classifyId")
        classifyId: String?,
        @Parameter(description = "是否推荐", required = false)
        @QueryParam("recommendFlag")
        recommendFlag: Boolean?,
        @Parameter(description = "搜索关键字", required = false)
        @QueryParam("keyword")
        keyword: String?,
        @Parameter(description = "查询项目插件标识", required = false)
        @QueryParam("queryProjectAtomFlag")
        queryProjectAtomFlag: Boolean = true,
        @Parameter(description = "是否适配操作系统标识", required = false)
        @QueryParam("fitOsFlag")
        fitOsFlag: Boolean? = true,
        @Parameter(
            description = "编译环境下是否包含可在无编译环境运行的插件。" +
                "PIPELINE+AGENT：true 同时匹配 BUILD_LESS_RUN_FLAG=true，false 排除；" +
                "CREATIVE_STREAM：true 包含同时支持 CLOUD_TASK 的插件，false 仅返回只支持 CREATIVE_STREAM 的插件；" +
                "null 不附加该条件。默认 true",
            required = false
        )
        @QueryParam("queryFitAgentBuildLessAtomFlag")
        queryFitAgentBuildLessAtomFlag: Boolean? = true,
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int = 1,
        @Parameter(description = "每页数量", required = false)
        @QueryParam("pageSize")
        @BkField(patternStyle = BkStyleEnum.PAGE_SIZE_STYLE)
        pageSize: Int = 10
    ): Result<AtomResp<AtomRespItem>?>
}
