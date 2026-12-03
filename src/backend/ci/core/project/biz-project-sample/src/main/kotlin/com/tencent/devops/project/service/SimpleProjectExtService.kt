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
 *
 */

package com.tencent.devops.project.service

import com.tencent.devops.artifactory.api.service.ServiceBkRepoResource
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.service.tenant.TenantUtils
import com.tencent.devops.project.pojo.ProjectCreateExtInfo
import com.tencent.devops.project.pojo.ProjectCreateInfo
import com.tencent.devops.project.service.impl.AbsProjectExtServiceImpl
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

@Service
class SimpleProjectExtService @Autowired constructor(
    private val client: Client
) : AbsProjectExtServiceImpl() {
    override fun createExtProjectInfo(
        userId: String,
        authProjectId: String,
        projectCreateInfo: ProjectCreateInfo,
        createExtInfo: ProjectCreateExtInfo,
        logoAddress: String?
    ) {
        client.get(ServiceBkRepoResource::class).createProjectResource(
            userId = userId,
            tenantId = projectCreateInfo.tenantId,
            projectId = projectCreateInfo.englishName
        )
        // 同步共享制品开关配置到 BkRepo，默认为 true
        val finalProjectId = TenantUtils.parseEnglishName(projectCreateInfo.tenantId, projectCreateInfo.englishName)
        val enableShareArtifact = projectCreateInfo.properties?.enableShareArtifact ?: true
        updateShareArtifact(userId, finalProjectId, enableShareArtifact)
    }

    override fun createOldAuthProject(
        userId: String,
        projectCreateInfo: ProjectCreateInfo
    ): String {
        return ""
    }
}
