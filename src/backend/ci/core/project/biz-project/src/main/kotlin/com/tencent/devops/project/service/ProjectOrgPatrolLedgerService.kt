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

package com.tencent.devops.project.service

import com.tencent.devops.project.pojo.orgsync.ProjectOrgPatrolRegistry

interface ProjectOrgPatrolLedgerService {

    /**
     * 查询全部登记记录。
     */
    fun listAll(): List<ProjectOrgPatrolRegistry>

    /**
     * 查询已投放首次提醒、且到期时间不晚于 [deadline] 的登记记录。
     *
     * @param deadline 到期判定上界，毫秒时间戳
     */
    fun listDue(deadline: Long): List<ProjectOrgPatrolRegistry>

    /**
     * 查询尚未投放首次提醒、且登记时间不早于 [createdAfter] 的登记记录。
     *
     * @param createdAfter 登记时间下界，毫秒时间戳
     */
    fun listPendingNotify(createdAfter: Long): List<ProjectOrgPatrolRegistry>

    /**
     * @return true 表示本次新建成功；false 表示项目已有登记
     */
    fun createIfAbsent(registry: ProjectOrgPatrolRegistry): Boolean

    /**
     * 仅当首次提醒时间仍为空时写入。
     *
     * @param notifiedAt 投放时间，毫秒时间戳
     * @return true 表示本次写入成功
     */
    fun markFirstNotified(englishName: String, notifiedAt: Long): Boolean

    /**
     * 按项目英文名清除登记。
     *
     * @return 删除行数，0 表示该项目无登记
     */
    fun clearByEnglishName(englishName: String): Int
}
