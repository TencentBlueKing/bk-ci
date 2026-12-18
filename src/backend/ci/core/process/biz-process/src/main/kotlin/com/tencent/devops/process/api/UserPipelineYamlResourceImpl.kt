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

package com.tencent.devops.process.api

import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.model.SQLPage
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.api.util.MessageUtil
import com.tencent.devops.common.api.util.PageUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.process.api.user.UserPipelineYamlResource
import com.tencent.devops.process.permission.PipelinePermissionService
import com.tencent.devops.process.pojo.pac.PipelineYamlConfigVo
import com.tencent.devops.process.pojo.pipeline.PipelineYamlSyncInfo
import com.tencent.devops.process.pojo.pipeline.PipelineYamlVo
import com.tencent.devops.process.trigger.pac.PipelineYamlConfigService
import com.tencent.devops.process.trigger.pac.PipelineYamlFacadeService
import com.tencent.devops.process.trigger.pac.PipelineYamlService
import com.tencent.devops.process.trigger.pac.PipelineYamlSyncService
import com.tencent.devops.repository.pojo.RepoPipelineRefVo

@RestResource
class UserPipelineYamlResourceImpl(
    private val pipelineYamlSyncService: PipelineYamlSyncService,
    private val pipelineYamlService: PipelineYamlService,
    private val pipelineYamlFacadeService: PipelineYamlFacadeService,
    private val pipelinePermissionService: PipelinePermissionService,
    private val pipelineYamlConfigService: PipelineYamlConfigService
) : UserPipelineYamlResource {

    override fun countYamlPipeline(userId: String, projectId: String, repoHashId: String): Result<Long> {
        return Result(
            pipelineYamlService.countPipelineYaml(
                projectId = projectId,
                repoHashId = repoHashId
            )
        )
    }

    override fun listYamlPipeline(
        userId: String,
        projectId: String,
        repoHashId: String,
        page: Int?,
        pageSize: Int?
    ): Result<SQLPage<RepoPipelineRefVo>> {
        val pageNotNull = page ?: 0
        val pageSizeNotNull = pageSize ?: PageUtil.DEFAULT_PAGE_SIZE
        val limit = PageUtil.convertPageSizeToSQLLimit(pageNotNull, pageSizeNotNull)
        return Result(
            pipelineYamlService.listPipelineYaml(
                projectId = projectId,
                repoHashId = repoHashId,
                limit = limit.limit,
                offset = limit.offset
            )
        )
    }

    override fun listSyncFailedYaml(
        userId: String,
        projectId: String,
        repoHashId: String
    ): Result<List<PipelineYamlSyncInfo>> {
        return Result(
            pipelineYamlSyncService.listSyncFailedYaml(
                projectId = projectId,
                repoHashId = repoHashId
            )
        )
    }

    override fun getVersionYamlInfo(
        userId: String,
        projectId: String,
        pipelineId: String,
        version: Int
    ): Result<PipelineYamlVo?> {
        val permission = AuthPermission.VIEW
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = permission,
            message = MessageUtil.getMessageByLocale(
                CommonMessageCode.USER_NOT_PERMISSIONS_OPERATE_PIPELINE,
                I18nUtil.getLanguage(userId),
                arrayOf(
                    userId,
                    projectId,
                    permission.getI18n(I18nUtil.getLanguage(userId)),
                    pipelineId
                )
            )
        )
        return Result(
            pipelineYamlFacadeService.getPipelineYamlVo(
                projectId = projectId,
                pipelineId = pipelineId,
                version = version
            )
        )
    }

    override fun getConfig(
        userId: String,
        projectId: String,
        repoHashId: String
    ): Result<PipelineYamlConfigVo> {
        return Result(
            pipelineYamlConfigService.getYamlConfigVo(
                projectId = projectId,
                repoHashId = repoHashId
            )
        )
    }
}
