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

package com.tencent.devops.environment.api

import com.tencent.devops.common.api.auth.AUTH_HEADER_BK_TENANT_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID_DEFAULT_VALUE
import com.tencent.devops.common.api.pojo.OS
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.web.annotation.BkField
import com.tencent.devops.common.web.constant.BkStyleEnum
import com.tencent.devops.environment.pojo.EnvAddNodesData
import com.tencent.devops.environment.pojo.EnvCreateInfo
import com.tencent.devops.environment.pojo.EnvUpdateInfo
import com.tencent.devops.environment.pojo.EnvVar
import com.tencent.devops.environment.pojo.EnvWithNodeCount
import com.tencent.devops.environment.pojo.EnvWithPermission
import com.tencent.devops.environment.pojo.EnvironmentId
import com.tencent.devops.environment.pojo.NodeBaseInfo
import com.tencent.devops.environment.pojo.NodeTagAddOrDeleteTagItem
import com.tencent.devops.environment.pojo.NodeWithPermission
import com.tencent.devops.environment.pojo.SharedProjectInfo
import com.tencent.devops.environment.pojo.SharedProjectInfoWrap
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.environment.pojo.enums.EnvType
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.pojo.envOperate.EnableNodeEnvData
import com.tencent.devops.environment.pojo.envOperate.EnvOperateLog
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

@Tag(name = "USER_ENVIRONMENT", description = "用户-环境服务")
@Path("/user/environment")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
interface UserEnvironmentResource {
    @Operation(summary = "是否拥有创建环境的权限")
    @Path("/{projectId}/hasCreatePermission")
    @GET
    fun hasCreatePermission(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String
    ): Result<Boolean>

    @Operation(summary = "创建环境")
    @POST
    @Path("/{projectId}")
    fun create(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境信息", required = true)
        environment: EnvCreateInfo
    ): Result<EnvironmentId>

    @Operation(summary = "修改环境")
    @POST
    @Path("/{projectId}/{envHashId}")
    fun update(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String,
        @Parameter(description = "环境修改信息", required = true)
        environment: EnvUpdateInfo
    ): Result<Boolean>

    @Operation(summary = "获取环境列表")
    @GET
    @Path("/{projectId}")
    fun list(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境名称", required = false)
        @QueryParam("envName")
        envName: String?,
        @Parameter(description = "环境类型", required = false)
        @QueryParam("envType")
        envType: EnvType?,
        @Parameter(description = "节点", required = false)
        @QueryParam("nodeHashId")
        nodeHashId: String?,
        @Parameter(description = "是否是创作流模式", required = false)
        @QueryParam("createMode")
        createMode: Boolean?,
        @Parameter(
            description = "创作流环境类型：IEG_IMATE 数字同事（含 REMOTEDEV 个人项目数字同事） / CLOUD_DESKTOP_NODE 云桌面",
            required = false
        )
        @QueryParam("nodeSource")
        nodeSource: CreateEnvType? = null
    ): Result<List<EnvWithPermission>>

    @Operation(summary = "根据类型获取环境列表")
    @GET
    @Path("/{projectId}/types/{envType}")
    fun listByType(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境类型", required = true)
        @PathParam("envType")
        envType: EnvType
    ): Result<List<EnvWithNodeCount>>

    @Operation(summary = "根据OS获取第三方构建环境列表")
    @GET
    @Path("/{projectId}/buildEnvs")
    fun listBuildEnvs(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "操作系统", required = true)
        @QueryParam("os")
        os: OS
    ): Result<List<EnvWithNodeCount>>

    @Operation(summary = "获取环境信息")
    @GET
    @Path("/{projectId}/{envHashId}")
    fun get(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String
    ): Result<EnvWithPermission>

    @Operation(summary = "获取环境环境变量")
    @GET
    @Path("/{projectId}/{envHashId}/envs")
    fun getEnvEnvs(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "Env Hash ID", required = true)
        @PathParam("envHashId")
        envHashId: String,
        @Parameter(description = "环境变量名", required = false)
        @QueryParam("envName")
        envName: String?,
        @Parameter(description = "环境变量值", required = false)
        @QueryParam("envValue")
        envValue: String?,
        @Parameter(description = "是否安全变量", required = false)
        @QueryParam("source")
        source: Boolean?,
        @Parameter(description = "最后修改人", required = false)
        @QueryParam("lastUpdateUser")
        lastUpdateUser: String?
    ): Result<List<EnvVar>>

    @Operation(summary = "删除环境")
    @DELETE
    @Path("/{projectId}/{envHashId}")
    fun delete(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String
    ): Result<Boolean>

    @Operation(summary = "获取环境的节点列表")
    @POST
    @Path("/{projectId}/{envHashId}/listNodes")
    fun listNodes(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String
    ): Result<List<NodeBaseInfo>>

    @Operation(summary = "获取环境的节点列表（创作流节点只返回当前用户有 VIEW 权限的节点）")
    @GET
    @Path("/{projectId}/{envHashId}/listNodesNew")
    fun listNodesNew(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "IP", required = false)
        @QueryParam("nodeIp")
        nodeIp: String? = null,
        @Parameter(description = "别名", required = false)
        @QueryParam("displayName")
        displayName: String? = null,
        @Parameter(description = "创建人", required = false)
        @QueryParam("createdUser")
        createdUser: String? = null,
        @Parameter(description = "Agent 状态", required = false)
        @QueryParam("nodeStatus")
        nodeStatus: NodeStatus? = null,
        @Parameter(description = "第几页", required = false)
        @QueryParam("page")
        page: Int? = 1,
        @Parameter(description = "每页多少条", required = false)
        @QueryParam("pageSize")
        pageSize: Int? = 20,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String,
        @Parameter(description = "Agent 版本", required = false)
        @QueryParam("agentVersion")
        agentVersion: String? = null,
        @Parameter(description = "操作系统", required = false)
        @QueryParam("osName")
        osName: String? = null,
        @Parameter(description = "关键字", required = false)
        @QueryParam("keywords")
        keywords: String? = null,
        @Parameter(description = "最后修改人", required = false)
        @QueryParam("lastModifiedUser")
        lastModifiedUser: String? = null,
        @Parameter(
            description = "构建并发上限：整数只命中明确配置的值（0 为不限）；DEFAULT 只命中未配置（按默认 4 执行）的节点",
            required = false
        )
        @QueryParam("parallelTaskCount")
        parallelTaskCount: String? = null,
        @Parameter(
            description = "Docker 构建并发上限：整数只命中明确配置的值（0 为不限）；DEFAULT 只命中未配置（按默认 4 执行）的节点",
            required = false
        )
        @QueryParam("dockerParallelTaskCount")
        dockerParallelTaskCount: String? = null,
        @Parameter(description = "CPU 核数，精确匹配", required = false)
        @QueryParam("ncpus")
        ncpus: Int? = null,
        @Parameter(
            description = "内存，按展示的数字精确匹配，单位不参与。如 16 命中 16.0 GB，不命中 16.5 GB",
            required = false
        )
        @QueryParam("memTotal")
        memTotal: String? = null,
        @Parameter(
            description = "排序字段，支持 busyTaskSize(构建并发占用)/dockerBusyTaskSize(Docker并发占用)/" +
                "ncpus(CPU核数)/memTotal(内存) 等，无值的行始终排在最后",
            required = false
        )
        @QueryParam("sortType")
        sortType: String? = null,
        @Parameter(description = "正序ASC/倒序DESC (默认倒序)", required = false)
        @QueryParam("collation")
        collation: String? = null
    ): Result<Page<NodeBaseInfo>>

    @Operation(summary = "获取环境下可使用的节点列表（创作流节点只返回当前用户有 USE 权限的节点）")
    @GET
    @Path("/{projectId}/{envHashId}/listUseNodes")
    fun listUseNodes(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "IP", required = false)
        @QueryParam("nodeIp")
        nodeIp: String? = null,
        @Parameter(description = "别名", required = false)
        @QueryParam("displayName")
        displayName: String? = null,
        @Parameter(description = "创建人", required = false)
        @QueryParam("createdUser")
        createdUser: String? = null,
        @Parameter(description = "Agent 状态", required = false)
        @QueryParam("nodeStatus")
        nodeStatus: NodeStatus? = null,
        @Parameter(description = "第几页", required = false)
        @QueryParam("page")
        page: Int? = 1,
        @Parameter(description = "每页多少条", required = false)
        @QueryParam("pageSize")
        pageSize: Int? = 20,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String,
        @Parameter(description = "Agent 版本", required = false)
        @QueryParam("agentVersion")
        agentVersion: String? = null,
        @Parameter(description = "操作系统", required = false)
        @QueryParam("osName")
        osName: String? = null,
        @Parameter(description = "关键字", required = false)
        @QueryParam("keywords")
        keywords: String? = null,
        @Parameter(description = "最后修改人", required = false)
        @QueryParam("lastModifiedUser")
        lastModifiedUser: String? = null,
        @Parameter(
            description = "构建并发上限：整数只命中明确配置的值（0 为不限）；DEFAULT 只命中未配置（按默认 4 执行）的节点",
            required = false
        )
        @QueryParam("parallelTaskCount")
        parallelTaskCount: String? = null,
        @Parameter(
            description = "Docker 构建并发上限：整数只命中明确配置的值（0 为不限）；DEFAULT 只命中未配置（按默认 4 执行）的节点",
            required = false
        )
        @QueryParam("dockerParallelTaskCount")
        dockerParallelTaskCount: String? = null,
        @Parameter(description = "CPU 核数，精确匹配", required = false)
        @QueryParam("ncpus")
        ncpus: Int? = null,
        @Parameter(
            description = "内存，按展示的数字精确匹配，单位不参与。如 16 命中 16.0 GB，不命中 16.5 GB",
            required = false
        )
        @QueryParam("memTotal")
        memTotal: String? = null,
        @Parameter(
            description = "排序字段，支持 busyTaskSize(构建并发占用)/dockerBusyTaskSize(Docker并发占用)/" +
                "ncpus(CPU核数)/memTotal(内存) 等，无值的行始终排在最后",
            required = false
        )
        @QueryParam("sortType")
        sortType: String? = null,
        @Parameter(description = "正序ASC/倒序DESC (默认倒序)", required = false)
        @QueryParam("collation")
        collation: String? = null
    ): Result<Page<NodeBaseInfo>>

    @Operation(summary = "通过名字获取环境的节点列表")
    @GET
    @Path("/{projectId}/listNodesNew")
    fun listNodesNewByName(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "第几页", required = false)
        @QueryParam("page")
        page: Int? = 1,
        @Parameter(description = "每页多少条", required = false)
        @QueryParam("pageSize")
        pageSize: Int? = 20,
        @Parameter(description = "环境名称", required = true)
        @QueryParam("envName")
        envName: String
    ): Result<Page<NodeBaseInfo>>

    @Operation(summary = "添加节点到环境")
    @POST
    @Path("/{projectId}/{envHashId}/addNodes")
    fun addNodes(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String,
        @Parameter(description = "节点 HashId", required = true)
        nodeHashIds: List<String>
    ): Result<Boolean>

    @Operation(summary = "添加节点到环境新")
    @POST
    @Path("/{projectId}/{envHashId}/addNodesNew")
    fun addNodesNew(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String,
        data: EnvAddNodesData
    ): Result<Boolean>

    @Operation(summary = "从环境删除节点")
    @POST
    @Path("/{projectId}/{envHashId}/deleteNodes")
    fun deleteNodes(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String,
        @Parameter(description = "节点 HashId", required = true)
        nodeHashIds: List<String>
    ): Result<Boolean>

    @Operation(summary = "获取用户有权限使用的环境列表")
    @GET
    @Path("/{projectId}/listUsableServerEnvs")
    fun listUsableServerEnvs(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String
    ): Result<List<EnvWithPermission>>

    @Operation(summary = "获取用户有权限且没添加进环境共享列表的ProjectId")
    @GET
    @Path("/{projectId}/{envHashId}/list_user_project")
    fun listUserShareEnv(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "租户ID", required = false)
        @HeaderParam(AUTH_HEADER_BK_TENANT_ID)
        tenantId: String? = null,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String,
        @Parameter(description = "关键字搜索", required = false)
        @QueryParam("search")
        search: String? = null,
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int? = null,
        @Parameter(description = "步长", required = false)
        @QueryParam("pageSize")
        pageSize: Int? = null
    ): Result<Page<SharedProjectInfo>>

    @Operation(summary = "分页获取环境共享列表")
    @GET
    @Path("/{projectId}/{envHashId}/list")
    fun listShareEnv(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String,
        @Parameter(description = "项目名称", required = false)
        @QueryParam("name")
        name: String? = null,
        @Parameter(description = "操作人", required = false)
        @QueryParam("creator")
        creator: String? = null,
        @Parameter(description = "页码", required = false)
        @QueryParam("page")
        page: Int? = null,
        @Parameter(description = "步长", required = false)
        @QueryParam("pageSize")
        pageSize: Int? = null
    ): Result<Page<SharedProjectInfo>>

    @Operation(summary = "设置环境共享")
    @POST
    @Path("/{projectId}/{envHashId}/share")
    fun setShareEnv(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String,
        @Parameter(description = "共享的项目列表", required = true)
        sharedProjects: SharedProjectInfoWrap
    ): Result<Boolean>

    @Operation(summary = "按环境删除环境共享")
    @DELETE
    @Path("/{projectId}/{envHashId}/share")
    fun deleteShareEnv(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String
    ): Result<Boolean>

    @Operation(summary = "按项目删除环境共享")
    @DELETE
    @Path("/{projectId}/{envHashId}/{sharedProjectId}/sharedProject")
    fun deleteShareEnvBySharedProj(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String,
        @Parameter(description = "共享的项目id", required = true)
        @PathParam("sharedProjectId")
        sharedProjectId: String
    ): Result<Boolean>

    @Operation(summary = "停用或者启用节点，请求体带 nodeHashIds 时为批量模式（仅构建环境）")
    @PUT
    @Path("/{projectId}/{envHashId}/enableNode/{nodeHashId}")
    fun enableNodeEnv(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        @BkField(minLength = 3, maxLength = 20, required = true)
        envHashId: String,
        @Parameter(description = "节点 hashId，批量模式下会与请求体中的 nodeHashIds 合并", required = true)
        @PathParam("nodeHashId")
        @BkField(minLength = 3, maxLength = 20, required = true)
        nodeHashId: String,
        @Parameter(description = "启动或者停用", required = true)
        @QueryParam("enableNode")
        @BkField(patternStyle = BkStyleEnum.BOOLEAN_STYLE, required = true)
        enableNode: Boolean,
        // TODO: 兼容发布，前端实现后去掉可空
        @Parameter(description = "原因；带 nodeHashIds 时为批量模式，原因必填且最多200字", required = false)
        data: EnableNodeEnvData?
    ): Result<Boolean>

    @Operation(
        summary = "获取项目下环境数量",
        description = "createEnv=true 时返回 CREATE（创作环境总数）、IEG_IMATE（数字分身环境数）、" +
            "CLOUD_DESKTOP_NODE（云桌面环境数）"
    )
    @GET
    @Path("/{projectId}/envCount")
    fun getEnvCount(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "是否是创作环境", required = false)
        @QueryParam("createEnv")
        createEnv: Boolean?
    ): Result<Map<String, Int>>

    @Operation(summary = "获取环境操作记录")
    @GET
    @Path("/operateLog")
    fun fetchEnvOperateLog(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @QueryParam("projectId")
        projectId: String,
        @Parameter(description = "环境HashId", required = false)
        @QueryParam("envHashId")
        envHashId: String,
        @Parameter(description = "操作人查询", required = false)
        @QueryParam("operator")
        operator: String?,
        @Parameter(description = "第几页", required = false)
        @QueryParam("page")
        page: Int? = 1,
        @Parameter(description = "每页多少条", required = false)
        @QueryParam("pageSize")
        pageSize: Int? = 10
    ): Result<Page<EnvOperateLog>>

    @Operation(summary = "预览动态环境按标签匹配到的节点列表（不同标签名之间 AND，同一标签名下多个值 OR）")
    @POST
    @Path("/previewTagEnvNodes")
    fun previewTagEnvNodes(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @QueryParam("projectId")
        projectId: String,
        @Parameter(description = "第几页，-1 表示不分页", required = false)
        @QueryParam("page")
        page: Int? = 1,
        @Parameter(description = "每页多少条", required = false)
        @QueryParam("pageSize")
        pageSize: Int? = 20,
        @Parameter(description = "是否是创作流模式", required = false)
        @QueryParam("createMode")
        createMode: Boolean?,
        @Parameter(
            description = "创作流环境类型，仅创作流模式生效：IEG_IMATE 数字同事（含 REMOTEDEV 个人项目数字同事） / CLOUD_DESKTOP_NODE 云桌面",
            required = false
        )
        @QueryParam("nodeSource")
        nodeSource: CreateEnvType? = null,
        @Parameter(description = "环境系统，仅创作流模式生效，只返回该系统的节点", required = false)
        @QueryParam("os")
        os: OS? = null,
        @Parameter(description = "标签列表", required = true)
        tags: List<NodeTagAddOrDeleteTagItem>
    ): Result<Page<NodeWithPermission>>
}
