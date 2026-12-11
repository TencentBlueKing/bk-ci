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

package com.tencent.devops.process.trigger.pac.listener

import com.tencent.devops.process.trigger.pac.pojo.YamlPipelineActionType
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "yaml流水线变更事件上下文")
data class PipelineYamlChangeContext(
    @get:Schema(title = "项目ID")
    val projectId: String,
    @get:Schema(title = "yaml文件路径")
    val filePath: String,
    @get:Schema(title = "yaml文件重命名前的路径，仅 RENAME 场景有值")
    val oldFilePath: String? = null,
    @get:Schema(title = "事件ID")
    val eventId: Long,
    @get:Schema(title = "流水线操作")
    var actionType: YamlPipelineActionType,
    @get:Schema(title = "流水线ID")
    var pipelineId: String? = null,
    @get:Schema(title = "流水线名称")
    var pipelineName: String? = null,
    @get:Schema(title = "流水线版本号名称")
    var versionName: String? = null,
    @get:Schema(title = "yaml文件无变更,因当前内容未生成版本而重新生成")
    val retry: Boolean = false
)
