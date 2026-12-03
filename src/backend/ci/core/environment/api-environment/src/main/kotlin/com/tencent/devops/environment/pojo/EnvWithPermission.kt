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

package com.tencent.devops.environment.pojo

import com.tencent.devops.common.api.pojo.OS
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.environment.pojo.enums.EnvNodeType
import com.tencent.devops.environment.pojo.enums.EnvType
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "环境信息(权限)")
data class EnvWithPermission(
    @get:Schema(title = "环境 HashId", required = true)
    val envHashId: String,
    @get:Schema(title = "环境名称", required = true)
    val name: String,
    @get:Schema(title = "环境描述", required = true)
    val desc: String,
    @get:Schema(title = "环境类型（开发环境{DEV}|测试环境{TEST}|构建环境{BUILD}|创作环境{CREATE}）", required = true)
    val envType: String,
    @get:Schema(title = "环境节点类型（节点环境{NODE}|标签环境{TAG}）", required = false)
    val envNodeType: String,
    @get:Schema(title = "环境系统", required = false)
    val os: OS?,
    @get:Schema(title = "节点数量", required = false)
    val nodeCount: Int?,
    @get:Schema(title = "节点所有的标签", required = false)
    val tags: List<NodeTag>?,
    @get:Schema(title = "环境变量", required = true)
    val envVars: List<EnvVar>?,
    @get:Schema(title = "创建人", required = true)
    val createdUser: String,
    @get:Schema(title = "创建时间", required = true)
    val createdTime: Long,
    @get:Schema(title = "更新人", required = true)
    val updatedUser: String,
    @get:Schema(title = "更新时间", required = true)
    val updatedTime: Long,
    @get:Schema(title = "是否可以编辑", required = false)
    val canEdit: Boolean?,
    @get:Schema(title = "是否可以删除", required = false)
    val canDelete: Boolean?,
    @get:Schema(title = "是否可以使用", required = false)
    val canUse: Boolean?,
    @get:Schema(title = "项目名称", required = false)
    val projectName: String?,
    @get:Schema(
        title = "创作流环境类型：IEG_IMATE 数字同事（含 REMOTEDEV 个人项目数字同事） / CLOUD_DESKTOP_NODE 云桌面，为空表示不限制（存量环境）",
        required = false
    )
    val nodeSource: CreateEnvType? = null
) {
    constructor(
        envHashId: String,
        name: String,
        envType: EnvType,
        envNodeType: EnvNodeType,
        os: OS?,
        nodeCount: Int?,
        userId: String,
        now: Long
    ) : this(
        envHashId = envHashId,
        name = name,
        desc = "",
        envType = envType.name,
        envNodeType = envNodeType.name,
        os = os,
        nodeCount = nodeCount,
        tags = null,
        envVars = null,
        createdUser = userId,
        createdTime = now,
        updatedUser = userId,
        updatedTime = now,
        canEdit = true,
        canDelete = false,
        canUse = true,
        projectName = null,
        nodeSource = null
    )
}
