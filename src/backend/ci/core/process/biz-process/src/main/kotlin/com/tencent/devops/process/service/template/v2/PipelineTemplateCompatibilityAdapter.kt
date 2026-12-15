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

package com.tencent.devops.process.service.template.v2

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.util.UUIDUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.container.TriggerContainer
import com.tencent.devops.common.pipeline.enums.TemplateRefType
import com.tencent.devops.common.pipeline.enums.VersionStatus
import com.tencent.devops.common.pipeline.pojo.BuildFormProperty
import com.tencent.devops.common.pipeline.pojo.BuildNo
import com.tencent.devops.common.pipeline.pojo.TemplateInstanceField
import com.tencent.devops.common.pipeline.pojo.setting.PipelineSetting
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.engine.utils.PipelineUtils
import com.tencent.devops.process.permission.template.PipelineTemplatePermissionService
import com.tencent.devops.process.pojo.PTemplateOrderByType
import com.tencent.devops.process.pojo.PTemplateSortType
import com.tencent.devops.process.pojo.enums.TemplateSortTypeEnum
import com.tencent.devops.process.pojo.template.OptionalTemplateList
import com.tencent.devops.process.pojo.template.TemplateInstanceCreate
import com.tencent.devops.process.pojo.template.TemplateInstancePage
import com.tencent.devops.process.pojo.template.TemplateInstanceUpdate
import com.tencent.devops.process.pojo.template.TemplateListModel
import com.tencent.devops.process.pojo.template.TemplateModel
import com.tencent.devops.process.pojo.template.TemplateModelDetail
import com.tencent.devops.process.pojo.template.TemplateOperationRet
import com.tencent.devops.process.pojo.template.TemplatePipeline
import com.tencent.devops.process.pojo.template.TemplatePipelineStatus
import com.tencent.devops.process.pojo.template.TemplateType
import com.tencent.devops.process.pojo.template.TemplateVersion
import com.tencent.devops.process.pojo.template.v2.PipelineTemplateCommonCondition
import com.tencent.devops.process.pojo.template.v2.PipelineTemplateCompatibilityCreateReq
import com.tencent.devops.process.pojo.template.v2.PipelineTemplateInfoV2
import com.tencent.devops.process.pojo.template.v2.PipelineTemplateInstanceReleaseInfo
import com.tencent.devops.process.pojo.template.v2.PipelineTemplateInstancesRequest
import com.tencent.devops.process.pojo.template.v2.PipelineTemplateReleaseCreateReq
import com.tencent.devops.process.pojo.template.v2.PipelineTemplateResource
import com.tencent.devops.process.pojo.template.v2.PipelineTemplateResourceCommonCondition
import com.tencent.devops.process.service.ParamFacadeService
import com.tencent.devops.process.service.StageTagService
import com.tencent.devops.process.service.label.PipelineGroupService
import com.tencent.devops.process.service.template.TemplateCommonService
import com.tencent.devops.process.service.template.v2.version.PipelineTemplateVersionManager
import com.tencent.devops.process.util.PipelineTemplateUtil
import org.springframework.stereotype.Service

/**
 * 模板接口 V1→V2 兼容适配器。
 *
 * 将 V1 的入参/返回值类型与 V2 的类型互相转换，
 * 使调用方可以透明地从 V1 Service 切换到 V2 Service。
 *
 * 该类不会修改 V2 核心服务的任何代码。
 */
@Service
@Suppress("LongParameterList")
class PipelineTemplateCompatibilityAdapter(
    private val pipelineTemplateFacadeService: PipelineTemplateFacadeService,
    private val pipelineTemplateInstanceService: PipelineTemplateInstanceService,
    private val pipelineTemplateVersionManager: PipelineTemplateVersionManager,
    private val pipelineTemplateResourceService: PipelineTemplateResourceService,
    private val pipelineTemplateInfoService: PipelineTemplateInfoService,
    private val pipelineTemplatePermissionService: PipelineTemplatePermissionService,
    private val pipelineTemplateRelatedService: PipelineTemplateRelatedService,
    private val pipelineGroupService: PipelineGroupService,
    private val redisOperation: RedisOperation,
    private val templateCommonService: TemplateCommonService,
    private val stageTagService: StageTagService,
    private val paramService: ParamFacadeService,
    private val pipelineTemplateSettingService: PipelineTemplateSettingService
) {

    /**
     * 获取模板详情，返回 V1 兼容的 [TemplateModelDetail]。
     * 组合 V2 的 getTemplateDetails + getTemplateVersions 构建。
     */
    fun getTemplate(
        projectId: String,
        userId: String,
        templateId: String,
        version: Long?,
        versionName: String?
    ): TemplateModelDetail {
        val templateInfo = pipelineTemplateInfoService.get(
            projectId = projectId,
            templateId = templateId
        )

        // 获取模板详情（V2）
        val resolvedVersion = resolveVersion(
            projectId = projectId,
            templateId = templateId,
            version = version,
            versionName = versionName
        )
        val details = pipelineTemplateFacadeService.getTemplateDetails(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            version = resolvedVersion
        )

        // 获取正式版本、分支版本列表 & currentVersion / latestVersion
        val versions = buildVersionList(
            projectId = projectId,
            templateId = templateId,
            status = VersionStatus.RELEASED
        )
        val branchVersions = buildVersionList(
            projectId = projectId,
            templateId = templateId,
            status = VersionStatus.BRANCH
        )
        val resource = details.resource
        val currentVersion = toTemplateVersion(resource)
        val latestResource = pipelineTemplateResourceService.getLatestReleasedResource(
            projectId = projectId, templateId = templateId
        )
        val latestVersion = if (latestResource != null) {
            toTemplateVersion(latestResource)
        } else {
            currentVersion
        }

        // 获取 model & labels
        val model = details.resource.model as Model
        val groups = pipelineGroupService.getGroups(
            userId = userId,
            projectId = projectId,
            pipelineId = templateId
        )
        val labels = ArrayList<String>()
        groups.forEach { labels.addAll(it.labels) }
        model.labels = labels

        val fillModel = fillOptionsParam(
            userId = userId,
            projectId = projectId,
            model = model
        )
        // 从 model 解析 params / templateParams
        PipelineTemplateUtil.splitParamsForV1Compatibility(fillModel)
        val triggerContainer = fillModel.getTriggerContainer()
        val params = triggerContainer.params
        val templateParams = triggerContainer.templateParams

        // 权限检查
        val hasPermission = pipelineTemplatePermissionService.checkPipelineTemplatePermission(
            userId = userId,
            projectId = projectId,
            permission = AuthPermission.EDIT,
            templateId = templateId
        )

        return TemplateModelDetail(
            versions = versions,
            currentVersion = currentVersion,
            latestVersion = latestVersion,
            templateName = templateInfo.name,
            description = templateInfo.desc ?: "",
            creator = templateInfo.creator,
            template = fillModel,
            templateType = templateInfo.mode.name,
            logoUrl = templateInfo.logoUrl ?: "",
            hasPermission = hasPermission,
            params = params,
            templateParams = templateParams,
            branchVersions = branchVersions
        )
    }

    /**
     * 模板管理获取模板列表，返回 V1 兼容的 [TemplateListModel]。
     */
    fun listTemplate(
        userId: String,
        projectId: String,
        templateType: TemplateType?,
        storeFlag: Boolean?,
        orderBy: PTemplateOrderByType?,
        sort: PTemplateSortType?,
        page: Int,
        pageSize: Int
    ): TemplateListModel {
        val commonCondition = PipelineTemplateCommonCondition(
            projectId = projectId,
            mode = templateType,
            storeFlag = storeFlag,
            orderBy = orderBy,
            sort = sort,
            page = page,
            pageSize = pageSize
        )
        val sqlPage = pipelineTemplateFacadeService.listTemplateInfos(
            userId = userId,
            commonCondition = commonCondition
        )

        // 获取权限信息
        val hasPermission = pipelineTemplatePermissionService.checkPipelineTemplatePermission(
            userId = userId,
            projectId = projectId,
            permission = AuthPermission.MANAGE
        )
        val hasCreatePermission = pipelineTemplatePermissionService.checkPipelineTemplatePermission(
            userId = userId,
            projectId = projectId,
            permission = AuthPermission.CREATE
        )
        val enablePermManage = pipelineTemplatePermissionService.enableTemplatePermissionManage(projectId)

        // 批量查询哪些模板有待升级的实例
        val templateIds = sqlPage.records.map { it.id }.toSet()
        val upgradeTemplateIds = pipelineTemplateRelatedService
            .listTemplateIdsWithInstance2Upgrade(
                projectId = projectId,
                templateIds = templateIds
            )

        // 转换 PipelineTemplateListResponse → TemplateModel
        val models = sqlPage.records.map { resp ->
            TemplateModel(
                name = resp.name,
                templateId = resp.id,
                version = resp.releasedVersion,
                versionName = resp.releasedVersionName ?: "",
                templateType = resp.mode.name,
                templateTypeDesc = TemplateType.getTemplateTypeDesc(
                    resp.mode.name
                ),
                logoUrl = resp.logoUrl ?: "",
                storeFlag = resp.storeFlag,
                associateCodes = emptyList(),
                associatePipelines = emptyList(),
                hasInstance2Upgrade =
                    resp.id in upgradeTemplateIds,
                hasPermission = resp.canEdit ?: hasPermission,
                canView = resp.canView,
                canEdit = resp.canEdit,
                canDelete = resp.canDelete,
                creator = resp.creator,
                updateTime = resp.updateTime ?: 0L
            )
        }

        return TemplateListModel(
            projectId = projectId,
            hasPermission = hasPermission,
            models = models,
            count = sqlPage.count.toInt(),
            hasCreatePermission = hasCreatePermission,
            enableTemplatePermissionManage = enablePermManage
        )
    }

    /**
     * 创建流水线时获取全部模板列表，V2 直接透传。
     */
    fun listAllTemplates(
        userId: String,
        projectId: String
    ): OptionalTemplateList {
        return pipelineTemplateFacadeService.listAllTemplates(
            userId = userId,
            projectId = projectId
        )
    }

    /**
     * 创建模板，返回 templateId。
     */
    fun createTemplate(
        userId: String,
        projectId: String,
        template: Model
    ): String {
        checkTemplateMigrateStatus(projectId)
        val templateId = UUIDUtil.generate()
        pipelineTemplatePermissionService.checkPipelineTemplatePermissionWithMessage(
            userId = userId,
            projectId = projectId,
            permission = AuthPermission.CREATE
        )
        val setting = templateCommonService.getDefaultSetting(
            projectId = projectId,
            templateId = templateId,
            templateName = template.name,
            creator = userId
        )
        val request = PipelineTemplateReleaseCreateReq(
            model = template,
            setting = setting
        )
        val result = pipelineTemplateVersionManager.deployTemplate(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            request = request
        )
        return result.templateId
    }

    /**
     * 更新模板，返回最新版本号。
     *
     * @param setting 模板设置。为空时沿用模板当前生效设置，避免只改编排时把
     * 标签、并发、构建号等基础配置重置为默认值。
     */
    fun updateTemplate(
        userId: String,
        projectId: String,
        templateId: String,
        versionName: String,
        template: Model,
        setting: PipelineSetting? = null
    ): Long {
        return doUpdateTemplate(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            versionName = versionName,
            template = template,
            setting = setting,
            descOverride = null
        )
    }

    /**
     * 只更新模板设置，编排沿用当前生效版本。
     *
     * @return 新生成的模板版本号
     */
    fun updateTemplateSetting(
        userId: String,
        projectId: String,
        templateId: String,
        versionName: String,
        setting: PipelineSetting
    ): Long {
        val latestResource = pipelineTemplateResourceService.getLatestReleasedResource(
            projectId = projectId,
            templateId = templateId
        ) ?: throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_TEMPLATE_NOT_EXISTS)
        val model = latestResource.model as? Model
            ?: throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_TEMPLATE_TYPE_INVALID)
        return doUpdateTemplate(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            versionName = versionName,
            template = model,
            setting = setting,
            // 只改设置时以传入设置的描述为准，避免编排里的旧描述覆盖新描述
            descOverride = setting.desc
        )
    }

    private fun doUpdateTemplate(
        userId: String,
        projectId: String,
        templateId: String,
        versionName: String,
        template: Model,
        setting: PipelineSetting?,
        descOverride: String?
    ): Long {
        checkTemplateMigrateStatus(projectId)
        pipelineTemplatePermissionService.checkPipelineTemplatePermissionWithMessage(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            permission = AuthPermission.EDIT
        )
        val templateInfo = pipelineTemplateInfoService.get(
            projectId = projectId,
            templateId = templateId
        )
        val request = PipelineTemplateCompatibilityCreateReq(
            model = template,
            setting = resolveUpdateSetting(
                userId = userId,
                projectId = projectId,
                templateId = templateId,
                templateInfo = templateInfo,
                setting = setting,
                descOverride = descOverride,
                templateDesc = template.desc
            ),
            v1VersionName = versionName,
            category = templateInfo.category,
            logoUrl = templateInfo.logoUrl
        )
        val result = pipelineTemplateVersionManager.deployTemplate(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            request = request
        )
        return result.version
    }

    /**
     * 解析更新模板时使用的设置。
     *
     * 1. 显式传入 setting：以传入值为准，仅强制回填后端维护字段。
     * 2. 未传 setting：沿用模板当前生效设置，避免基础配置被重置。
     * 3. 模板尚无生效设置：退化为默认设置。
     *
     * @param descOverride 只更新设置时传入的描述，优先于编排描述
     * @param templateDesc 编排里的描述
     */
    private fun resolveUpdateSetting(
        userId: String,
        projectId: String,
        templateId: String,
        templateInfo: PipelineTemplateInfoV2,
        setting: PipelineSetting?,
        descOverride: String?,
        templateDesc: String?
    ): PipelineSetting {
        val currentSetting = loadCurrentSetting(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            settingVersion = templateInfo.releasedSettingVersion
        )
        val baseSetting = setting ?: currentSetting ?: templateCommonService.getDefaultSetting(
            projectId = projectId,
            templateId = templateId,
            templateName = templateInfo.name,
            creator = userId
        )
        val desc = descOverride?.takeIf { it.isNotBlank() }
            ?: templateDesc?.takeIf { it.isNotBlank() }
            ?: setting?.desc?.takeIf { it.isNotBlank() }
            ?: currentSetting?.desc
        return baseSetting.copy(
            projectId = projectId,
            pipelineId = templateId,
            pipelineName = templateInfo.name,
            desc = desc ?: baseSetting.desc,
            creator = baseSetting.creator ?: userId,
            updater = userId
        )
    }

    /**
     * 读取模板当前生效设置。
     *
     * info 表与资源表的配置版本号在历史数据中可能不一致，这里按 info -> 资源表顺序兜底，
     * 都取不到时返回 null，由调用方退化为默认设置。
     */
    private fun loadCurrentSetting(
        userId: String,
        projectId: String,
        templateId: String,
        settingVersion: Int
    ): PipelineSetting? {
        pipelineTemplateSettingService.getWithLabelsOrNull(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            settingVersion = settingVersion
        )?.let { return it }
        val latestSettingVersion = pipelineTemplateResourceService
            .getLatestReleasedResource(projectId = projectId, templateId = templateId)
            ?.settingVersion ?: return null
        if (latestSettingVersion == settingVersion) return null
        return pipelineTemplateSettingService.getWithLabelsOrNull(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            settingVersion = latestSettingVersion
        )
    }

    /**
     * 删除模板，V2 直接透传。
     */
    fun deleteTemplate(
        userId: String,
        projectId: String,
        templateId: String
    ): Boolean {
        checkTemplateMigrateStatus(projectId)
        pipelineTemplatePermissionService.checkPipelineTemplatePermissionWithMessage(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            permission = AuthPermission.DELETE
        )
        return pipelineTemplateFacadeService.deleteTemplate(
            userId = userId,
            projectId = projectId,
            templateId = templateId
        )
    }

    /**
     * 删除模板版本，V2 返回 Unit，包装为 Boolean。
     */
    fun deleteVersion(
        userId: String,
        projectId: String,
        templateId: String,
        version: Long
    ): Boolean {
        checkTemplateMigrateStatus(projectId)
        pipelineTemplatePermissionService.checkPipelineTemplatePermissionWithMessage(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            permission = AuthPermission.DELETE
        )
        // 约束模式兼容: 老版本用户传入的可能是源模板版本号,需要转换
        val resolvedVersion = resolveConstraintVersion(
            projectId = projectId,
            templateId = templateId,
            version = version
        )
        pipelineTemplateVersionManager.deleteVersion(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            version = resolvedVersion
        )
        return true
    }

    /**
     * 批量创建模板实例（同步），返回 [TemplateOperationRet]。
     */
    fun createTemplateInstances(
        userId: String,
        projectId: String,
        templateId: String,
        version: Long,
        useTemplateSettings: Boolean,
        instances: List<TemplateInstanceCreate>
    ): TemplateOperationRet {
        // 约束模式兼容: 老版本用户传入的可能是源模板版本号,需要转换
        val resolvedVersion = resolveConstraintVersion(
            projectId = projectId,
            templateId = templateId,
            version = version
        )
        val request = buildInstancesRequest(
            projectId = projectId,
            templateId = templateId,
            version = resolvedVersion,
            useTemplateSettings = useTemplateSettings,
            instances = instances.map {
                InstanceAdaptInfo(
                    pipelineId = "",
                    pipelineName = it.pipelineName,
                    buildNo = it.buildNo,
                    param = it.param
                )
            }
        )
        return pipelineTemplateInstanceService.createTemplateInstances(
            projectId = projectId,
            userId = userId,
            templateId = templateId,
            version = resolvedVersion,
            request = request
        )
    }

    /**
     * 批量更新模板实例（同步，按 versionName），返回 [TemplateOperationRet]。
     */
    fun updateTemplateInstances(
        userId: String,
        projectId: String,
        templateId: String,
        version: Long? = null,
        versionName: String? = null,
        useTemplateSettings: Boolean,
        instances: List<TemplateInstanceUpdate>
    ): TemplateOperationRet {
        val version = resolveVersion(
            projectId = projectId,
            templateId = templateId,
            version = version,
            versionName = versionName
        ) ?: pipelineTemplateResourceService.getLatestReleasedResource(
            projectId = projectId,
            templateId = templateId
        )!!.version
        val request = buildInstancesRequest(
            projectId = projectId,
            templateId = templateId,
            version = version,
            useTemplateSettings = useTemplateSettings,
            instances = instances.map {
                InstanceAdaptInfo(
                    pipelineId = it.pipelineId,
                    pipelineName = it.pipelineName,
                    buildNo = it.buildNo,
                    param = it.param,
                    resetBuildNo = it.resetBuildNo
                )
            }
        )
        return pipelineTemplateInstanceService.updateTemplateInstances(
            projectId = projectId,
            userId = userId,
            templateId = templateId,
            version = version,
            request = request
        )
    }

    /**
     * 查询模板实例列表，返回 V1 兼容的 [TemplateInstancePage]。
     */
    fun listTemplateInstances(
        userId: String,
        projectId: String,
        templateId: String,
        page: Int,
        pageSize: Int,
        searchKey: String?,
        sortType: TemplateSortTypeEnum?,
        desc: Boolean?
    ): TemplateInstancePage {
        val sqlPage = pipelineTemplateInstanceService.listTemplateInstances(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            pipelineName = searchKey,
            updater = null,
            status = null,
            templateVersion = null,
            repoHashId = null,
            page = page,
            pageSize = pageSize,
            sortType = sortType,
            sortDesc = desc ?: true
        )

        val latestResource = pipelineTemplateResourceService.getLatestReleasedResource(
            projectId = projectId, templateId = templateId
        )
        val latestVersion = if (latestResource != null) {
            toTemplateVersion(latestResource)
        } else {
            TemplateVersion(
                version = 0,
                versionName = "",
                updateTime = 0,
                createTime = 0,
                creator = ""
            )
        }

        // 转换 PipelineTemplateRelatedResp → TemplatePipeline
        val instances = sqlPage.records.map { resp ->
            TemplatePipeline(
                templateId = resp.templateId,
                versionName = resp.fromTemplateVersionName,
                version = resp.fromTemplateVersion,
                pipelineId = resp.pipelineId,
                pipelineName = resp.pipelineName,
                updateTime = resp.updateTime,
                hasPermission = resp.canEdit,
                status = resp.status
                    ?: TemplatePipelineStatus.UPDATED,
                instanceErrorInfo = resp.instanceErrorInfo
            )
        }

        // 与 V1 保持一致：查询是否有创建模板实例的权限
        val hasCreateTemplateInstancePerm = pipelineTemplatePermissionService.hasCreateTemplateInstancePermission(
            userId = userId,
            projectId = projectId
        )

        return TemplateInstancePage(
            projectId = projectId,
            templateId = templateId,
            instances = instances,
            latestVersion = latestVersion,
            count = sqlPage.count.toInt(),
            page = page,
            pageSize = pageSize,
            hasCreateTemplateInstancePerm = hasCreateTemplateInstancePerm
        )
    }

    // ====================== 私有辅助方法 ======================

    /**
     * 将 [PipelineTemplateResource] 转换为 [TemplateVersion]。
     */
    private fun toTemplateVersion(resource: PipelineTemplateResource): TemplateVersion {
        return TemplateVersion(
            version = resource.version,
            versionName = resource.versionName ?: "",
            updateTime = resource.updateTime ?: 0L,
            createTime = resource.createdTime ?: 0L,
            creator = resource.creator,
            status = resource.status
        )
    }

    /**
     * 按状态构建 getTemplate 的版本列表。
     * 查询分支版本时，DAO 会自动排除 INACTIVE 分支。
     */
    internal fun buildVersionList(
        projectId: String,
        templateId: String,
        status: VersionStatus
    ): List<TemplateVersion> {
        val page = pipelineTemplateFacadeService.getTemplateVersions(
            projectId = projectId,
            templateId = templateId,
            commonCondition = PipelineTemplateResourceCommonCondition(
                projectId = projectId,
                templateId = templateId,
                status = status
            )
        )
        return page.records.map { record ->
            TemplateVersion(
                version = record.version.toLong(),
                versionName = record.versionName,
                createTime = record.createTime,
                updateTime = record.updateTime ?: record.createTime,
                creator = record.creator,
                status = record.status ?: status
            )
        }
    }

    /**
     * 根据 version 或 versionName 解析出实际的版本号。
     *
     * 对于约束模式(CONSTRAINT)的模板，老版本用户传入的 version 可能是源模板(父模板)的版本号,
     * 需要通过 srcTemplateVersion 映射到当前模板的实际版本号。
     */
    private fun resolveVersion(
        projectId: String,
        templateId: String,
        version: Long?,
        versionName: String?
    ): Long? {
        if (version != null) {
            return resolveConstraintVersion(
                projectId = projectId,
                templateId = templateId,
                version = version
            )
        }
        if (!versionName.isNullOrBlank()) {
            val released = pipelineTemplateResourceService.getOrNull(
                PipelineTemplateResourceCommonCondition(
                    projectId = projectId,
                    templateId = templateId,
                    version = version,
                    versionName = versionName,
                    status = VersionStatus.RELEASED
                )
            )
            if (released != null) {
                return released.version
            }
            val branch = pipelineTemplateResourceService.get(
                PipelineTemplateResourceCommonCondition(
                    projectId = projectId,
                    templateId = templateId,
                    version = version,
                    versionName = versionName,
                    status = VersionStatus.BRANCH
                )
            )
            return branch.version
        }
        return null
    }

    /**
     * 约束模式(CONSTRAINT)的版本号兼容转换。
     *
     * 历史原因: 老版本约束模式模板不记录自身版本号,引用的是源模板(父模板)的版本号。
     * 新版本约束模式有了自己独立的版本号,同时通过 srcTemplateVersion 字段记录源模板版本号。
     *
     * 当用户传入的 version 可能是源模板(父模板)的版本号时,对于 CONSTRAINT 类型的模板,
     * 需要先尝试按当前模板自身的 version 查找,再尝试按 srcTemplateVersion 查找,以兼容老版本用户的调用。
     */
    private fun resolveConstraintVersion(
        projectId: String,
        templateId: String,
        version: Long
    ): Long {
        val templateInfo = pipelineTemplateInfoService.get(
            projectId = projectId,
            templateId = templateId
        )
        // 非约束模式直接返回原版本号
        if (templateInfo.mode != TemplateType.CONSTRAINT) {
            return version
        }
        // 约束模式: 先尝试按当前模板自身的 version 查找,如果能找到说明传入的就是新版本号
        val directResource = pipelineTemplateResourceService.getOrNull(
            projectId = projectId,
            templateId = templateId,
            version = version
        )
        if (directResource != null) {
            return version
        }
        // 当前模板的 version 中找不到,再尝试按 srcTemplateVersion 查找(兼容老版本传入的源模板版本号)
        val srcResource = pipelineTemplateResourceService.getOrNullBySrcTemplateVersion(
            projectId = projectId,
            templateId = templateId,
            srcTemplateVersion = version
        )
        return srcResource?.version ?: version
    }

    /**
     * 构建 V2 实例化请求体，自动补充 overrideTemplateField。
     */
    private fun buildInstancesRequest(
        projectId: String,
        templateId: String,
        version: Long,
        useTemplateSettings: Boolean,
        instances: List<InstanceAdaptInfo>
    ): PipelineTemplateInstancesRequest {
        val templateResource = pipelineTemplateResourceService.get(
            projectId = projectId,
            templateId = templateId,
            version = version
        )
        val model = templateResource.model as Model
        val defaultOverrideField = TemplateInstanceField.initFromTemplate(model)

        val instanceReleaseInfos = instances.map { inst ->
            PipelineTemplateInstanceReleaseInfo(
                pipelineId = inst.pipelineId,
                pipelineName = inst.pipelineName,
                buildNo = inst.buildNo,
                param = inst.param,
                triggerConfigs = null,
                overrideTemplateField = defaultOverrideField,
                resetBuildNo = inst.resetBuildNo
            )
        }

        return PipelineTemplateInstancesRequest(
            templateRefType = TemplateRefType.ID,
            templateRef = null,
            useTemplateSettings = useTemplateSettings,
            enablePac = false,
            description = null,
            targetAction = null,
            repoHashId = null,
            targetBranch = null,
            instanceReleaseInfos = instanceReleaseInfos
        )
    }

    /**
     * 实例化适配信息，统一 create 和 update 的差异。
     */
    private data class InstanceAdaptInfo(
        val pipelineId: String,
        val pipelineName: String,
        val buildNo: BuildNo?,
        val param: List<BuildFormProperty>? = null,
        val resetBuildNo: Boolean? = null
    )

    private fun checkTemplateMigrateStatus(projectId: String) {
        if (redisOperation.isMember(TEMPLATE_MIGRATE_REDIS_KEY, projectId)) {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_TEMPLATE_MIGRATING
            )
        }
    }

    /**
     * 填充 options 参数的值,比如代码库类型、git分支类型参数类型需要填充下拉的值
     */
    private fun fillOptionsParam(userId: String, projectId: String, model: Model): Model {
        val triggerContainer = model.getTriggerContainer()
        val params = paramService.filterParams(userId, projectId, null, triggerContainer.params)
        val templateParams =
            if (triggerContainer.templateParams == null || triggerContainer.templateParams!!.isEmpty()) {
                triggerContainer.templateParams
            } else {
                paramService.filterParams(userId, projectId, null, triggerContainer.templateParams!!)
            }
        val rewriteContainer = TriggerContainer(
            name = triggerContainer.name,
            elements = triggerContainer.elements,
            params = params, templateParams = templateParams,
            buildNo = triggerContainer.buildNo,
            containerId = triggerContainer.containerId,
            containerHashId = triggerContainer.containerHashId
        )
        val defaultStageTagId = stageTagService.getDefaultStageTag().data?.id
        return Model(
            name = model.name,
            desc = "",
            stages = PipelineUtils.getFixedStages(model, rewriteContainer, defaultStageTagId),
            labels = model.labels,
            instanceFromTemplate = false
        )
    }

    companion object {
        private const val TEMPLATE_MIGRATE_REDIS_KEY = "pipeline:template:migrate"
    }
}
