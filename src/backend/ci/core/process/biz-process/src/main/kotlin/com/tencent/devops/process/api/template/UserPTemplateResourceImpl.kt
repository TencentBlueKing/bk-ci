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

package com.tencent.devops.process.api.template

import com.tencent.bk.audit.annotations.AuditEntry
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.auth.api.ActionId
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.pojo.setting.PipelineSetting
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.process.pojo.PTemplateOrderByType
import com.tencent.devops.process.pojo.PTemplateSortType
import com.tencent.devops.process.pojo.template.CopyTemplateReq
import com.tencent.devops.process.pojo.template.HighlightType
import com.tencent.devops.process.pojo.template.OptionalTemplateList
import com.tencent.devops.process.pojo.template.SaveAsTemplateReq
import com.tencent.devops.process.pojo.template.TemplateId
import com.tencent.devops.process.pojo.template.TemplateListModel
import com.tencent.devops.process.pojo.template.TemplateModelDetail
import com.tencent.devops.process.pojo.template.TemplatePreviewDetail
import com.tencent.devops.process.pojo.template.TemplateType
import com.tencent.devops.process.pojo.template.v2.PipelineTemplateUpdateReq
import com.tencent.devops.process.service.template.TemplateCommonService
import com.tencent.devops.process.service.template.TemplateFacadeService
import com.tencent.devops.process.service.template.TemplatePACService
import com.tencent.devops.process.service.template.TemplateSettingService
import com.tencent.devops.process.service.template.v2.PipelineTemplateCompatibilityAdapter
import org.springframework.beans.factory.annotation.Autowired

/**
 * deng
 * 2019-01-08
 */
@RestResource
class UserPTemplateResourceImpl @Autowired constructor(
    private val templateFacadeService: TemplateFacadeService,
    private val templatePACService: TemplatePACService,
    private val templateSettingService: TemplateSettingService,
    private val templateCommonService: TemplateCommonService,
    private val pipelineTemplateCompatibilityAdapter: PipelineTemplateCompatibilityAdapter
) : UserPTemplateResource {

    @AuditEntry(actionId = ActionId.PIPELINE_TEMPLATE_CREATE)
    override fun createTemplate(userId: String, projectId: String, template: Model): Result<TemplateId> {
        return Result(
            TemplateId(
                pipelineTemplateCompatibilityAdapter.createTemplate(
                    projectId = projectId,
                    userId = userId,
                    template = template
                )
            )
        )
    }

    @AuditEntry(actionId = ActionId.PIPELINE_TEMPLATE_DELETE)
    override fun deleteTemplate(userId: String, projectId: String, templateId: String): Result<Boolean> {
        return Result(
            pipelineTemplateCompatibilityAdapter.deleteTemplate(
                projectId = projectId,
                userId = userId,
                templateId = templateId
            )
        )
    }

    @AuditEntry(actionId = ActionId.PIPELINE_TEMPLATE_DELETE)
    override fun deleteTemplate(userId: String, projectId: String, templateId: String, version: Long): Result<Boolean> {
        return Result(
            pipelineTemplateCompatibilityAdapter.deleteVersion(
                projectId = projectId,
                userId = userId,
                templateId = templateId,
                version = version
            )
        )
    }

    @AuditEntry(actionId = ActionId.PIPELINE_TEMPLATE_DELETE)
    override fun deleteTemplate(
        userId: String,
        projectId: String,
        templateId: String,
        versionName: String
    ): Result<Boolean> {
        return Result(
            templateFacadeService.deleteTemplate(
                projectId = projectId,
                userId = userId,
                templateId = templateId,
                versionName = versionName
            )
        )
    }

    @AuditEntry(actionId = ActionId.PIPELINE_TEMPLATE_EDIT)
    override fun updateTemplate(
        userId: String,
        projectId: String,
        templateId: String,
        versionName: String,
        template: Model
    ): Result<Boolean> {
        return Result(
            pipelineTemplateCompatibilityAdapter.updateTemplate(
                projectId = projectId,
                userId = userId,
                templateId = templateId,
                versionName = versionName,
                template = template
            ) > 0
        )
    }

    @AuditEntry(actionId = ActionId.PIPELINE_TEMPLATE_EDIT)
    override fun updateTemplateSettingWithVersion(
        userId: String,
        projectId: String,
        templateId: String,
        versionName: String,
        setting: PipelineSetting
    ): Result<Long> {
        return Result(
            pipelineTemplateCompatibilityAdapter.updateTemplateSetting(
                userId = userId,
                projectId = projectId,
                templateId = templateId,
                versionName = versionName,
                setting = setting
            )
        )
    }

    @AuditEntry(actionId = ActionId.PIPELINE_TEMPLATE_EDIT)
    override fun updateTemplateWithSetting(
        userId: String,
        projectId: String,
        templateId: String,
        versionName: String,
        updateReq: PipelineTemplateUpdateReq
    ): Result<Long> {
        return Result(
            pipelineTemplateCompatibilityAdapter.updateTemplate(
                userId = userId,
                projectId = projectId,
                templateId = templateId,
                versionName = versionName,
                template = updateReq.template,
                setting = updateReq.setting
            )
        )
    }

    override fun listTemplate(
        userId: String,
        projectId: String,
        templateType: TemplateType?,
        storeFlag: Boolean?,
        orderBy: PTemplateOrderByType?,
        sort: PTemplateSortType?,
        page: Int?,
        pageSize: Int?
    ): Result<TemplateListModel> {
        return Result(
            templateFacadeService.listTemplate(
                projectId = projectId,
                userId = userId,
                templateType = templateType,
                storeFlag = storeFlag,
                orderBy = orderBy,
                sort = sort,
                page = page,
                pageSize = pageSize
            )
        )
    }

    override fun listAllTemplate(
        userId: String,
        projectId: String,
        templateType: TemplateType?,
        page: Int?,
        pageSize: Int?
    ): Result<OptionalTemplateList> {
        return Result(templateFacadeService.listAllTemplate(userId, projectId, templateType, null, page, pageSize))
    }

    override fun getTemplate(
        userId: String,
        projectId: String,
        templateId: String,
        version: Long?
    ): Result<TemplateModelDetail> {
        return Result(templateFacadeService.getTemplate(projectId, userId, templateId, version))
    }

    @Suppress("ALL")
    @AuditEntry(actionId = ActionId.PIPELINE_TEMPLATE_EDIT)
    override fun updateTemplateSetting(
        userId: String,
        projectId: String,
        templateId: String,
        setting: PipelineSetting
    ): Result<Boolean> {
        return Result(templateSettingService.updateTemplateSetting(projectId, userId, templateId, setting))
    }

    override fun getTemplateSetting(
        userId: String,
        projectId: String,
        templateId: String
    ): Result<PipelineSetting> {
        return Result(templateSettingService.getTemplateSetting(projectId, userId, templateId))
    }

    @AuditEntry(actionId = ActionId.PIPELINE_TEMPLATE_EDIT)
    override fun copyTemplate(
        userId: String,
        projectId: String,
        templateId: String,
        copyTemplateReq: CopyTemplateReq
    ): Result<TemplateId> {
        return Result(TemplateId(templateFacadeService.copyTemplate(userId, projectId, templateId, copyTemplateReq)))
    }

    @AuditEntry(actionId = ActionId.PIPELINE_TEMPLATE_EDIT)
    override fun saveAsTemplate(
        userId: String,
        projectId: String,
        saveAsTemplateReq: SaveAsTemplateReq
    ): Result<TemplateId> {
        return Result(TemplateId(templateFacadeService.saveAsTemplate(userId, projectId, saveAsTemplateReq)))
    }

    override fun hasManagerPermission(userId: String, projectId: String): Result<Boolean> {
        return Result(templateCommonService.hasManagerPermission(projectId, userId))
    }

    override fun previewTemplate(
        userId: String,
        projectId: String,
        templateId: String,
        highlightType: HighlightType?
    ): Result<TemplatePreviewDetail> {
        return Result(templatePACService.previewTemplate(userId, projectId, templateId, highlightType))
    }

    override fun hasPipelineTemplatePermission(
        userId: String,
        projectId: String,
        templateId: String?,
        permission: AuthPermission
    ): Result<Boolean> {
        return Result(
            templateFacadeService.hasPipelineTemplatePermission(
                userId = userId,
                projectId = projectId,
                templateId = templateId,
                permission = permission
            )
        )
    }

    override fun enableTemplatePermissionManage(userId: String, projectId: String): Result<Boolean> {
        return Result(templateFacadeService.enableTemplatePermissionManage(projectId))
    }
}
