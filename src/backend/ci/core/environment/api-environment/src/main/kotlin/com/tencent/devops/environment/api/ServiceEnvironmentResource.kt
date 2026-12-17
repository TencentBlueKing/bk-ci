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

import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID_DEFAULT_VALUE
import com.tencent.devops.common.api.pojo.OS
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.web.annotation.BkField
import com.tencent.devops.common.web.constant.BkStyleEnum
import com.tencent.devops.environment.pojo.EnvCreateInfo
import com.tencent.devops.environment.pojo.EnvData
import com.tencent.devops.environment.pojo.EnvWithNodeCount
import com.tencent.devops.environment.pojo.EnvWithPermission
import com.tencent.devops.environment.pojo.EnvironmentId
import com.tencent.devops.environment.pojo.NodeBaseInfo
import com.tencent.devops.environment.pojo.SharedProjectInfoWrap
import com.tencent.devops.environment.pojo.enums.EnvType
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.pojo.envOperate.EnableNodeEnvData
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.DELETE
import jakarta.ws.rs.DefaultValue
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.PUT
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType

@Tag(name = "SERVICE_ENVIRONMENT", description = "服务-环境服务")
@Path("/service/environment")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
interface ServiceEnvironmentResource {

    @Operation(summary = "获取环境列表")
    @GET
    @Path("/projects/{projectId}/list")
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
        createMode: Boolean?
    ): Result<List<EnvWithPermission>>

    @Operation(summary = "创建环境")
    @POST
    @Path("/projects/{projectId}")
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

    @Operation(summary = "创建环境并迁移节点到目标项目")
    @POST
    @Path("/projects/{projectId}/transfer_env/{targetProjectId}/{sourceEnvHashId}")
    fun createEnvAndTransferNodes(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "源项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "目标项目ID", required = true)
        @PathParam("targetProjectId")
        targetProjectId: String,
        @Parameter(description = "源环境 hashId", required = true)
        @PathParam("sourceEnvHashId")
        sourceEnvHashId: String
    ): Result<EnvironmentId>

    @Operation(summary = "创建环境并关联目标项目同名节点")
    @POST
    @Path("/projects/{projectId}/relate_env/{targetProjectId}/{sourceEnvHashId}")
    fun createEnvAndRelateSameNameNodes(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "源项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "目标项目ID", required = true)
        @PathParam("targetProjectId")
        targetProjectId: String,
        @Parameter(description = "源环境 hashId", required = true)
        @PathParam("sourceEnvHashId")
        sourceEnvHashId: String
    ): Result<EnvironmentId>

    @Operation(summary = "获取环境信息")
    @GET
    @Path("/projects/{projectId}/envs/{envHashId}")
    fun get(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String,
        @Parameter(description = "是否校验权限", required = false)
        @QueryParam("checkPermission")
        @DefaultValue("true")
        checkPermission: Boolean? = true
    ): Result<EnvWithPermission>

    @Operation(summary = "根据环境名称获取环境信息")
    @GET
    @Path("/projects/{projectId}/envs/name")
    fun getByName(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境名称", required = true)
        @QueryParam("envName")
        envName: String,
        @Parameter(description = "是否校验权限", required = false)
        @QueryParam("checkPermission")
        @DefaultValue("true")
        checkPermission: Boolean? = true
    ): Result<EnvWithPermission?>

    @Operation(summary = "删除环境")
    @DELETE
    @Path("/projects/{projectId}/envs/{envHashId}")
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

    @Operation(summary = "添加节点到环境")
    @POST
    @Path("/projects/{projectId}/envs/{envHashId}/add_nodes")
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

    @Operation(summary = "从环境删除节点")
    @POST
    @Path("/projects/{projectId}/envs/{envHashId}/delete_nodes")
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

    @Operation(summary = "获取环境（多个）的节点列表")
    @POST
    @Path("/projects/{projectId}/listNodesByEnvIds")
    fun listNodesByEnvIds(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId(s)", required = true)
        envHashIds: List<String>
    ): Result<List<NodeBaseInfo>>

    @Operation(summary = "获取环境（多个）的节点列表")
    @POST
    @Path("/projects/{projectId}/listNodesByEnvIdsNew")
    fun listNodesByEnvIdsNew(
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
        @Parameter(description = "环境 hashId(s)", required = true)
        envHashIds: List<String>
    ): Result<Page<NodeBaseInfo>>

    @Operation(summary = "获取环境下可用的一台构建机，没有可用构建机时返回空")
    @GET
    @Path("/projects/{projectId}/envs/{envHashId}/fetchFirstAgentHashId")
    fun fetchEnvFirstAgentHashId(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @PathParam("envHashId")
        envHashId: String
    ): Result<String?>

    @Operation(summary = "获取环境的节点列表")
    @GET
    @Path("/projects/{projectId}/envs/{envHashId}/listNodesNew")
    fun listNodesNew(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "IP", required = false)
        @QueryParam("nodeIp")
        nodeIp: String?,
        @Parameter(description = "别名", required = false)
        @QueryParam("displayName")
        displayName: String?,
        @Parameter(description = "创建人", required = false)
        @QueryParam("createdUser")
        createdUser: String?,
        @Parameter(description = "Agent 状态", required = false)
        @QueryParam("nodeStatus")
        nodeStatus: NodeStatus?,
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
        @Parameter(description = "构建并发上限（整数或 DEFAULT）", required = false)
        @QueryParam("parallelTaskCount")
        parallelTaskCount: String? = null,
        @Parameter(description = "Docker 构建并发上限（整数或 DEFAULT）", required = false)
        @QueryParam("dockerParallelTaskCount")
        dockerParallelTaskCount: String? = null,
        @Parameter(description = "CPU 核数", required = false)
        @QueryParam("ncpus")
        ncpus: Int? = null,
        @Parameter(description = "内存（展示数字精确匹配）", required = false)
        @QueryParam("memTotal")
        memTotal: String? = null,
        @Parameter(description = "排序字段", required = false)
        @QueryParam("sortType")
        sortType: String? = null,
        @Parameter(description = "正序ASC/倒序DESC (默认倒序)", required = false)
        @QueryParam("collation")
        collation: String? = null
    ): Result<Page<NodeBaseInfo>>

    @Operation(summary = "获取用户有权限使用的环境列表")
    @GET
    @Path("/projects/{projectId}/listUsableServerEnvs")
    fun listUsableServerEnvs(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String
    ): Result<List<EnvWithPermission>>

    @Operation(summary = "根据hashId(多个)获取环境信息(不校验权限)")
    @POST
    @Path("/projects/{projectId}/listRawByEnvHashIds")
    fun listRawByEnvHashIds(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId(s)", required = true)
        envHashIds: List<String>
    ): Result<List<EnvWithPermission>>

    @Operation(summary = "根据环境名称获取环境信息(不校验权限)")
    @POST
    @Path("/projects/{projectId}/listRawByEnvNames")
    fun listRawByEnvNames(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境名称(s)", required = true)
        envNames: List<String>
    ): Result<List<EnvWithPermission>>

    @Operation(summary = "根据OS获取第三方构建环境列表")
    @GET
    @Path("/projects/{projectId}/buildEnvs")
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

    @Operation(summary = "停用或者启用节点，请求体带 nodeHashIds/nodeNames 时为批量模式（仅构建环境）")
    @PUT
    @Path("/{projectId}/enable_node")
    fun enableNodeEnv(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @PathParam("projectId")
        projectId: String,
        @Parameter(description = "环境 hashId", required = true)
        @QueryParam("envHashId")
        envHashId: String?,
        @Parameter(description = "节点 hashId，批量模式下可不传，传了会与请求体中的节点合并", required = true)
        @QueryParam("nodeHashId")
        nodeHashId: String?,
        @Parameter(description = "环境名称", required = true)
        @QueryParam("envName")
        envName: String?,
        @Parameter(description = "节点名称，批量模式下可不传，传了会与请求体中的节点合并", required = true)
        @QueryParam("nodeName")
        nodeName: String?,
        @Parameter(description = "启动或者停用", required = true)
        @QueryParam("enableNode")
        @BkField(patternStyle = BkStyleEnum.BOOLEAN_STYLE, required = true)
        enableNode: Boolean,
        data: EnableNodeEnvData
    ): Result<Boolean>

    @Operation(summary = "根据工作空间ID,获取所有拥有这个节点的环境(创作流)")
    @GET
    @Path("/fetchAllNodeEnvListByWorkspace")
    fun fetchAllNodeEnvListByWorkspace(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @QueryParam("projectId")
        projectId: String?,
        @QueryParam("workspaceName")
        workspaceName: String,
        @QueryParam("noCheckPerm")
        noCheckPerm: Boolean
    ): Result<List<EnvData>>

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

    @Operation(summary = "校验用户对环境的权限")
    @GET
    @Path("/projects/checkEnvPermission")
    fun checkEnvPermission(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @Parameter(description = "项目ID", required = true)
        @QueryParam("projectId")
        projectId: String,
        @Parameter(description = "环境Id", required = true)
        @QueryParam("envId")
        envId: Long,
        @Parameter(description = "权限类型", required = true)
        @QueryParam("permission")
        permission: AuthPermission
    ): Result<Boolean>
}
