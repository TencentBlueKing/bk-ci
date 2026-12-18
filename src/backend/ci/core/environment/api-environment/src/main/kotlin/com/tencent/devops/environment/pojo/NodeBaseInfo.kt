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

import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "NodeBaseInfo-节点信息(权限)")
data class NodeBaseInfo(
    @get:Schema(title = "环境 HashId", required = true)
    val nodeHashId: String,
    @get:Schema(title = "节点 Id", required = true)
    val nodeId: String,
    @get:Schema(title = "节点名称", required = true)
    val name: String,
    @get:Schema(title = "IP", required = true)
    val ip: String,
    @get:Schema(title = "节点状态", required = true)
    val nodeStatus: String,
    @get:Schema(title = "agent状态", required = false)
    val agentStatus: Boolean?,
    @get:Schema(title = "节点类型", required = true)
    val nodeType: String,
    @get:Schema(title = "操作系统", required = false)
    val osName: String?,
    @get:Schema(title = "创建人", required = true)
    val createdUser: String,
    @get:Schema(title = "责任人", required = false)
    val operator: String?,
    @get:Schema(title = "备份责任人", required = false)
    val bakOperator: String?,
    @get:Schema(title = "网关地域", required = false)
    val gateway: String?,
    @get:Schema(title = "显示名称", required = false)
    val displayName: String?,
    @get:Schema(title = "所属业务, 默认-1表示没有绑定业务")
    val bizId: Long? = -1,
    @get:Schema(title = "当前环境是否启用这个 node")
    val envEnableNode: Boolean?,
    @get:Schema(title = "最后更新时间")
    val lastModifyTime: Long? = null,
    @get:Schema(title = "主机名")
    val nodeName: String? = null,
    @get:Schema(title = "机型")
    val size: String? = null,
    @get:Schema(title = "第三方机器 HashId", required = true)
    val agentHashId: String?,
    @get:Schema(title = "第三方机器 Id", required = true)
    val agentId: Long?,
    @get:Schema(title = "创作环境，工作空间id", required = false)
    val createWorkspaceId: String?,
    @get:Schema(
        title = "操作人状态：NORMAL 表示操作人正常 / OPERATOR_CHANGED 表示负责人已变更（禁止使用）；可为NULL，为NULL表示未计算。" +
            "只有nodeType为CMDB的时候，此字段不为空。判断CMDB节点是否责任人变更，条件为 " +
            "nodeType==CMDB && operatorStatus==OPERATOR_CHANGED"
    )
    val operatorStatus: String? = null,
    @get:Schema(title = "agent版本", required = false)
    val agentVersion: String? = null,
    @get:Schema(
        title = "构建并发当前占用（心跳 busyTaskSize）。仅第三方构建机/创作流节点，节点非正常状态或取不到心跳时为空"
    )
    val busyTaskSize: Int? = null,
    @get:Schema(title = "构建并发上限配置：0 表示不限；为空表示未配置（见 parallelTaskCountDefault）")
    val parallelTaskCount: Int? = null,
    @get:Schema(
        title = "构建并发上限是否未配置：true 表示库里为空，调度按默认值 4 执行；为空表示该节点不适用"
    )
    val parallelTaskCountDefault: Boolean? = null,
    @get:Schema(
        title = "Docker 构建并发当前占用（心跳 dockerBusyTaskSize）。仅第三方构建机/创作流节点，节点非正常状态或取不到心跳时为空"
    )
    val dockerBusyTaskSize: Int? = null,
    @get:Schema(title = "Docker 构建并发上限配置：0 表示不限；为空表示未配置（见 dockerParallelTaskCountDefault）")
    val dockerParallelTaskCount: Int? = null,
    @get:Schema(
        title = "Docker 构建并发上限是否未配置：true 表示库里为空，调度按默认值 4 执行；为空表示该节点不适用"
    )
    val dockerParallelTaskCountDefault: Boolean? = null,
    @get:Schema(title = "CPU 核数，与节点详情主机信息一致；为 0 或取不到时为空")
    val ncpus: Int? = null,
    @get:Schema(title = "内存总量（如 16.0 GB），与节点详情主机信息一致；为 0 或取不到时为空")
    val memTotal: String? = null
)
