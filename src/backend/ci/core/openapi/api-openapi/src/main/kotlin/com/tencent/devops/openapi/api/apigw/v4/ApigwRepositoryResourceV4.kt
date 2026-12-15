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

import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_APP_CODE
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_APP_CODE_DEFAULT_VALUE
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_USER_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_USER_ID_DEFAULT_VALUE
import com.tencent.devops.common.api.enums.RepositoryType
import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.openapi.BkApigwApi
import com.tencent.devops.repository.pojo.Repository
import com.tencent.devops.repository.pojo.RepositoryId
import com.tencent.devops.repository.pojo.RepositoryInfo
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.ExampleObject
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

@Tag(name = "OPEN_API_REPOSITORY_V4", description = "OPEN-API-代码仓库资源")
@Path("/{apigwType:apigw-user|apigw-app|apigw}/v4/repositories/projects/{projectId}")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@SuppressWarnings("All")
@BkApigwApi(version = "v4")
interface ApigwRepositoryResourceV4 {

    @Operation(
        summary = "代码库列表",
        tags = ["v4_app_repository_list", "v4_user_repository_list", "ai_user_repository_list"]
    )
    @GET
    @Path("/repository_info_list")
    fun hasPermissionList(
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
        @Parameter(description = "仓库类型", required = false)
        @QueryParam("repositoryType")
        repositoryType: ScmType?,
        @Parameter(description = "代码库标识", required = false)
        @QueryParam("scmCode")
        scmCode: String?
    ): Result<Page<RepositoryInfo>>

    @Operation(
        summary = "关联代码库",
        tags = ["v4_app_repository_create", "v4_user_repository_create", "ai_user_repository_create"]
    )
    @POST
    @Path("/repository")
    fun create(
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
        @Parameter(
            description = "代码库模型", required = true, examples = [
                ExampleObject(
                    description = "user00通过OAUTH认证给项目关联 Tencent/bk-ci 的github代码库",
                    value = """
                        {
                          "@type": "github",
                          "aliasName": "Tencent/bk-ci",
                          "credentialId": "",
                          "projectName": "Tencent/bk-ci",
                          "url": "https://github.com/Tencent/bk-ci.git",
                          "authType": "OAUTH",
                          "userName": "user00"
                        }"""
                )
            ]
        )
        repository: Repository
    ): Result<RepositoryId>

    @Operation(summary = "删除代码库", tags = ["v4_user_repository_delete", "v4_app_repository_delete"])
    @DELETE
    @Path("/repository")
    fun delete(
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
        @Parameter(description = "代码库哈希ID", required = true)
        @QueryParam("repositoryHashId")
        repositoryHashId: String
    ): Result<Boolean>

    @Operation(summary = "编辑关联代码库", tags = ["v4_app_repository_edit", "v4_user_repository_edit"])
    @PUT
    @Path("/repository")
    fun edit(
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
        @Parameter(description = "代码库哈希ID", required = true)
        @QueryParam("repositoryHashId")
        repositoryHashId: String,
        @Parameter(
            description = "代码库模型", required = true, examples = [
                ExampleObject(
                    description = "如果我想通过oauth关联codeGit类型的代码库",
                    value = """
                        {
                            "@type": "codeGit",
                            "aliasName": "devops/test",
                            "credentialId": "",
                            "projectName": "devops/test",
                            "url": "https://www.xxx.com/devops/test.git",
                            "authType": "OAUTH",
                            "svnType": "ssh",
                            "userName": "devops"
                        }"""
                ),
                ExampleObject(
                    description = "如果我想关联TGIT类型的代码库，只能通过HTTP，需要使用凭据test",
                    value = """
                        {
                            "@type": "codeTGit",
                            "aliasName": "devops/test",
                            "credentialId": "test",
                            "projectName": "devops/test",
                            "url": "https://git.tencent.com/devops/test.git",
                            "authType": "HTTPS",
                            "svnType": "ssh",
                            "userName": "devops"
                        }"""
                ),
                ExampleObject(
                    description = "如果我想关联GitHub类型的代码库，只能通过Oauth",
                    value = """
                        {
                            "@type": "github",
                            "aliasName": "Tencent/bk-ci",
                            "credentialId": "",
                            "projectName": "Tencent/bk-ci",
                            "url": "https://github.com/Tencent/bk-ci.git",
                            "authType": "OAUTH",
                            "svnType": "ssh",
                            "userName": "devops"
                        }"""
                ),
                ExampleObject(
                    description = "如果我想关联P4类型的代码库，只能通过HTTP，需要使用凭据test",
                    value = """
                        {
                            "@type": "codeP4",
                            "aliasName": "devops/test",
                            "credentialId": "test",
                            "projectName": "localhost:1666",
                            "url": "localhost:1666",
                            "authType": "HTTP",
                            "svnType": "ssh",
                            "userName": "devops"
                        }"""
                )
            ]
        )
        repository: Repository
    ): Result<Boolean>

    @Operation(
        summary = "代码库详情（支持按哈希ID或别名查询）",
        tags = [
            "v4_user_repository_get_by_name",
            "v4_app_repository_get_by_name",
            "ai_user_repository_get_by_name"
        ]
    )
    @GET
    @Path("/repository")
    fun getByName(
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
        @Parameter(description = "代码库哈希ID或别名，别名可包含/", required = true)
        @QueryParam("repositoryId")
        repositoryId: String,
        @Parameter(description = "代码库请求类型，ID-哈希ID，NAME-别名", required = true)
        @QueryParam("repositoryType")
        repositoryType: RepositoryType?
    ): Result<Repository>

    @Operation(
        summary = "代码库详情（别名含/时请使用 get_by_name）",
        tags = ["v4_user_repository_get", "v4_app_repository_get"]
    )
    @GET
    @Path("/repository/{repositoryId}")
    fun get(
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
        @Parameter(
            description = "代码库哈希ID或别名。别名含/时不能使用本接口，请改用 " +
                "v4_user_repository_get_by_name / v4_app_repository_get_by_name",
            required = true
        )
        @PathParam("repositoryId")
        repositoryId: String,
        @Parameter(description = "代码库请求类型，ID-哈希ID，NAME-别名", required = true)
        @QueryParam("repositoryType")
        repositoryType: RepositoryType?
    ): Result<Repository>

    @Operation(summary = "开启PAC", tags = ["v4_app_repository_enable_pac", "v4_user_repository_enable_pac"])
    @PUT
    @Path("/{repositoryHashId}/pac/enable")
    fun enablePac(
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
        @Parameter(description = "代码库哈希ID", required = true)
        @PathParam("repositoryHashId")
        repositoryHashId: String
    ): Result<Boolean>

    @Operation(summary = "关闭PAC", tags = ["v4_app_repository_disable_pac", "v4_user_repository_disable_pac"])
    @PUT
    @Path("/{repositoryHashId}/pac/disable")
    fun disablePac(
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
        @Parameter(description = "代码库哈希ID", required = true)
        @PathParam("repositoryHashId")
        repositoryHashId: String
    ): Result<Boolean>
}
