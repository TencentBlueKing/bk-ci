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

package com.tencent.devops.repository.resources.tapd

import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.repository.api.tapd.ServiceTapdResource
import com.tencent.devops.repository.sdk.tapd.request.StatusMapRequest
import com.tencent.devops.scm.pojo.tapd.TapdBug
import com.tencent.devops.scm.pojo.tapd.TapdStory
import com.tencent.devops.repository.sdk.tapd.service.ITapdItemService
import com.tencent.devops.repository.sdk.tapd.service.ITapdWorkflowService
import com.tencent.devops.repository.sdk.tapd.service.TapdDropdownService
import com.tencent.devops.scm.pojo.tapd.TapdBugFieldConfig
import com.tencent.devops.scm.pojo.tapd.TapdWorkspace
import org.springframework.beans.factory.annotation.Autowired

@RestResource
class ServiceTapdResourceImpl @Autowired constructor(
    private val tapdWorkflowService: ITapdWorkflowService,
    private val tapdItemService: ITapdItemService,
    private val tapdDropdownService: TapdDropdownService
) : ServiceTapdResource {

    override fun getWorkflowStatusMap(request: StatusMapRequest): Result<Map<String, String>> {
        return Result(tapdWorkflowService.getWorkflowStatusMap(request = request).data.orEmpty())
    }

    override fun getStoryInfo(workspaceId: String, storyId: String): Result<TapdStory?> {
        return Result(tapdItemService.getStoryInfo(workspaceId = workspaceId, storyId = storyId))
    }

    override fun getBugInfo(workspaceId: String, bugId: String): Result<TapdBug?> {
        return Result(tapdItemService.getBugInfo(workspaceId = workspaceId, bugId = bugId))
    }

    override fun getBugFieldsInfo(workspaceId: String): Result<TapdBugFieldConfig?> {
        return Result(tapdItemService.getBugFieldsInfo(workspaceId = workspaceId))
    }

    override fun getWorkspaceInfo(workspaceId: String): Result<TapdWorkspace?> {
        return Result(tapdItemService.getWorkspaceInfo(workspaceId = workspaceId))
    }

    override fun statusMap(
        workspaceId: String,
        eventType: String,
        refresh: Boolean?
    ): Result<Map<String, String>> {
        return Result(
            tapdDropdownService.statusMap(
                workspaceId = workspaceId,
                eventType = eventType,
                refresh = refresh == true
            )
        )
    }
}
