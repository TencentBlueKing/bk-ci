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

package com.tencent.devops.project.pojo.orgsync

import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "项目组织失效登记")
data class ProjectOrgPatrolRegistry(
    @get:Schema(title = "项目ID")
    val projectId: String,
    @get:Schema(title = "当前组织：BG 名")
    val bgName: String?,
    @get:Schema(title = "当前组织：业务线名")
    val businessLineName: String?,
    @get:Schema(title = "当前组织：中心名")
    val centerName: String?,
    @get:Schema(title = "当前组织：部门名")
    val deptName: String?,
    @get:Schema(title = "建议组织：BG 名")
    val suggestedBgName: String?,
    @get:Schema(title = "建议组织：业务线名")
    val suggestedBusinessLineName: String?,
    @get:Schema(title = "建议组织：中心名")
    val suggestedCenterName: String?,
    @get:Schema(title = "建议组织：部门名")
    val suggestedDeptName: String?,
    @get:Schema(title = "登记创建时间，Unix 毫秒时间戳")
    val createTime: Long,
    @get:Schema(title = "首次提醒发送成功（通知服务受理）时间，Unix 毫秒时间戳")
    val firstNotifiedAt: Long?
)
