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

package com.tencent.devops.environment.utils

import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.model.environment.tables.records.TNodeRecord

object AgentStatusUtils {

    /**
     * 有蓝盾 Agent 的节点类型：第三方构建机、创作流节点
     */
    val AGENT_NODE_TYPES = setOf(NodeType.THIRDPARTY.name, NodeType.CREATE.name)

    /**
     * 创作流节点已释放/已销毁（含销毁中）对应的节点状态，这些状态下没有可调度的 Agent
     */
    val CREATE_NODE_RELEASED_STATUS = setOf(
        NodeStatus.STOPPED.name,
        NodeStatus.DELETING.name,
        NodeStatus.DELETED.name
    )

    fun getAgentStatus(nodeRecord: TNodeRecord) =
        if (nodeRecord.nodeType == NodeType.THIRDPARTY.name || nodeRecord.nodeType == NodeType.CREATE.name) {
            NodeStatus.valueOf(nodeRecord.nodeStatus) == NodeStatus.NORMAL
        } else {
            nodeRecord.agentStatus ?: false
        }

    fun isAgentNode(nodeType: String?) = nodeType in AGENT_NODE_TYPES

    /**
     * 创作流节点是否已释放/已销毁
     */
    fun isCreateNodeReleased(nodeType: String?, nodeStatus: String?) =
        nodeType == NodeType.CREATE.name && nodeStatus in CREATE_NODE_RELEASED_STATUS
}
