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
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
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

package com.tencent.devops.scm.pojo.tapd

import com.fasterxml.jackson.annotation.JsonAlias
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.databind.PropertyNamingStrategies
import com.fasterxml.jackson.databind.annotation.JsonNaming
import io.swagger.v3.oas.annotations.media.Schema

@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "TAPD 用户参与项目外层包装")
data class ParticipantWorkspaceResponse(
    @JsonProperty("Workspace")
    val workspace: TapdWorkspace? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "TAPD 应用已授权项目响应")
data class GrantedWorkspacesResponse(
    val list: List<GrantedWorkspaceItem>? = null,
    val pager: TapdPager? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class GrantedWorkspaceItem(
    @JsonProperty("OpenOrganizationApp")
    val app: GrantedWorkspaceApp? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class GrantedWorkspaceApp(
    @JsonProperty("workspace_id")
    val workspaceId: String? = null,
    val type: String? = null,
    val created: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "TAPD 分页信息")
data class TapdPager(
    val count: Int = 0,
    val page: Int = 1,
    val limit: Int = 200
)

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "TAPD 已安装应用项目响应")
data class InstalledWorkspacesResponse(
    val total: Int = 0,
    // TAPD OpenAPI 当前返回的字段名存在拼写错误，同时兼容修正后的字段名
    @JsonProperty("worksapces")
    @JsonAlias("workspaces")
    val workspaces: List<InstalledWorkspace>? = null,
    val page: Int = 1,
    @JsonProperty("per_page")
    val perPage: Int = 200
)

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
@JsonIgnoreProperties(ignoreUnknown = true)
data class InstalledWorkspace(
    val workspaceId: String? = null,
    val appVersion: String? = null,
    val installType: String? = null,
    val installedAt: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "TAPD 状态字段定义，options 为英文状态 key 到中文状态名的映射")
data class TapdStatusField(
    val name: String? = null,
    val label: String? = null,
    val options: Map<String, String>? = null
)

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "TAPD 需求字段配置")
data class TapdStoryFieldConfig(
    val status: TapdStatusField? = null,
    val priorityLabel: TapdStatusField? = null
)

@Schema(description = "TAPD 项目下拉选项；仅返回应用已授权项目")
data class TapdWorkspaceOption(
    val id: String,
    val name: String,
    val status: String? = null,
    val disabled: Boolean = false
)

@Schema(description = "TAPD 状态下拉选项；id 与 name 均为中文状态名")
data class TapdStatusOption(
    val id: String,
    val name: String
)

@Schema(description = "TAPD 应用已授权项目集合")
data class TapdAuthorizedWorkspaces(
    val known: Boolean,
    val workspaceIds: Set<String> = emptySet()
)
