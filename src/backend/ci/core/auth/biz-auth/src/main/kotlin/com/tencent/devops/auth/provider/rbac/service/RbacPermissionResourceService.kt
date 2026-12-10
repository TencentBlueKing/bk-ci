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

package com.tencent.devops.auth.provider.rbac.service

import com.tencent.bk.sdk.iam.service.v2.V2ManagerService
import com.tencent.devops.auth.constant.AuthMessageCode
import com.tencent.devops.auth.constant.AuthMessageCode.ERROR_RESOURCE_CREATE_FAIL
import com.tencent.devops.auth.pojo.AuthResourceInfo
import com.tencent.devops.auth.pojo.vo.ProjectResourceRelationsDeleteVO
import com.tencent.devops.auth.provider.rbac.pojo.enums.AuthGroupCreateMode
import com.tencent.devops.auth.provider.rbac.pojo.event.AuthResourceGroupCreateEvent
import com.tencent.devops.auth.provider.rbac.pojo.event.AuthResourceGroupModifyEvent
import com.tencent.devops.auth.service.PermissionAuthorizationService
import com.tencent.devops.auth.service.iam.PermissionResourceGroupService
import com.tencent.devops.auth.service.iam.PermissionResourceService
import com.tencent.devops.auth.service.iam.PermissionResourceValidateService
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.Pagination
import com.tencent.devops.common.api.util.DateTimeUtil
import com.tencent.devops.common.api.util.PageUtil
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.auth.api.ResourceTypeId
import com.tencent.devops.common.auth.api.pojo.ResourceAuthorizationDTO
import com.tencent.devops.common.event.dispatcher.trace.TraceEventDispatcher
import com.tencent.devops.common.service.tenant.TenantUtils
import com.tencent.devops.common.service.trace.TraceTag
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import java.time.LocalDateTime
import java.util.concurrent.Executors

@SuppressWarnings("LongParameterList", "TooManyFunctions")
class RbacPermissionResourceService(
    private val authResourceService: AuthResourceService,
    private val permissionGradeManagerService: PermissionGradeManagerService,
    private val permissionSubsetManagerService: PermissionSubsetManagerService,
    private val authResourceCodeConverter: AuthResourceCodeConverter,
    private val traceEventDispatcher: TraceEventDispatcher,
    private val iamV2ManagerService: V2ManagerService,
    private val permissionAuthorizationService: PermissionAuthorizationService,
    private val permissionResourceValidateService: PermissionResourceValidateService,
    private val personalProjectService: PersonalProjectService,
    private val permissionResourceGroupService: PermissionResourceGroupService
) : PermissionResourceService {

    companion object {
        private val logger = LoggerFactory.getLogger(RbacPermissionResourceService::class.java)
        private const val DELETE_PREVIEW_LIMIT = 20
        private val deleteRelationsExecutorService = Executors.newFixedThreadPool(5)
    }

    @SuppressWarnings("LongMethod")
    override fun resourceCreateRelation(
        userId: String,
        projectCode: String,
        resourceType: String,
        resourceCode: String,
        resourceName: String,
        tenantId: String?,
        async: Boolean
    ): Boolean {
        val finalProjectCode = TenantUtils.parseEnglishName(tenantId, projectCode)
        val finalResourceCode = if (resourceType == ResourceTypeId.PROJECT && TenantUtils.isMultiTenantMode()) {
            finalProjectCode
        } else {
            resourceCode
        }

        logger.info("resource create relation|$userId|$finalProjectCode|$resourceType|$resourceCode|$resourceName")
        val resource = authResourceService.getOrNull(
            projectCode = finalProjectCode,
            resourceType = resourceType,
            resourceCode = finalResourceCode
        )
        if (resource != null) {
            logger.info(
                "This resource has been registered. no need to register again" +
                        ":$finalProjectCode|$resourceType$finalResourceCode"
            )
            return true
        }
        val iamResourceCode = authResourceCodeConverter.generateIamCode(
            resourceType = resourceType,
            resourceCode = finalResourceCode
        )
        var projectName = resourceName
        val personalProject = personalProjectService.isPersonalProject(projectCode)
        if (personalProject) {
            createPersonalProjectResourceRelation(
                userId = userId,
                projectCode = projectCode,
                resourceType = resourceType,
                resourceCode = resourceCode,
                resourceName = resourceName,
                iamResourceCode = iamResourceCode
            )
            return true
        }
        val managerId = if (resourceType == AuthResourceType.PROJECT.value) {
            permissionGradeManagerService.createGradeManager(
                userId = userId,
                projectCode = finalProjectCode,
                projectName = resourceName,
                resourceType = AuthResourceType.PROJECT.value,
                resourceCode = finalResourceCode,
                resourceName = resourceName
            )
        } else {
            val projectInfo = authResourceService.get(
                projectCode = finalProjectCode,
                resourceType = AuthResourceType.PROJECT.value,
                resourceCode = finalProjectCode
            )
            projectName = projectInfo.resourceName
            permissionSubsetManagerService.createSubsetManager(
                gradeManagerId = projectInfo.relationId,
                userId = userId,
                projectCode = finalProjectCode,
                projectName = projectInfo.resourceName,
                resourceType = resourceType,
                resourceCode = finalResourceCode,
                resourceName = resourceName,
                iamResourceCode = iamResourceCode
            )
        }
        val isCreateResourceAndGroup = managerId != 0
        // 项目创建需要审批时,不需要保存资源信息,审批通过回调后，再进行创建。
        if (isCreateResourceAndGroup) {
            createLocalResource(
                userId = userId,
                projectCode = finalProjectCode,
                resourceType = resourceType,
                resourceName = resourceName,
                resourceCode = finalResourceCode,
                iamResourceCode = iamResourceCode,
                relationId = managerId.toString(),
                cleanup = {
                    val cleanupTenantId = TenantUtils.iamTenantId(finalProjectCode)
                    if (resourceType == AuthResourceType.PROJECT.value) {
                        iamV2ManagerService.deleteManagerV2(managerId.toString(), cleanupTenantId)
                    } else {
                        iamV2ManagerService.deleteSubsetManager(managerId.toString(), cleanupTenantId)
                    }
                }
            )
            createResourceDefaultGroup(
                userId = userId,
                projectCode = finalProjectCode,
                projectName = projectName,
                resourceType = resourceType,
                resourceName = resourceName,
                resourceCode = finalResourceCode,
                iamResourceCode = iamResourceCode,
                async = async,
                managerId = managerId
            )
        }
        return true
    }

    private fun createPersonalProjectResourceRelation(
        userId: String,
        projectCode: String,
        resourceType: String,
        resourceCode: String,
        resourceName: String,
        iamResourceCode: String
    ) {
        if (resourceType == AuthResourceType.PROJECT.value) {
            // 个人项目的项目级资源仍然保留分级管理员，但不继续创建默认组。
            val gradeManagerId = permissionGradeManagerService.createGradeManager(
                userId = userId,
                projectCode = projectCode,
                projectName = resourceName,
                resourceType = resourceType,
                resourceCode = resourceCode,
                resourceName = resourceName
            )
            createLocalResource(
                userId = userId,
                projectCode = projectCode,
                resourceType = resourceType,
                resourceName = resourceName,
                resourceCode = resourceCode,
                iamResourceCode = iamResourceCode,
                relationId = gradeManagerId.toString(),
                cleanup = {
                    iamV2ManagerService.deleteManagerV2(
                        gradeManagerId.toString(),
                        TenantUtils.iamTenantId(projectCode)
                    )
                }
            )
            permissionResourceGroupService.syncManagerGroup(
                projectCode = projectCode,
                managerId = gradeManagerId,
                resourceType = AuthResourceType.PROJECT.value,
                resourceCode = projectCode,
                resourceName = resourceName,
                iamResourceCode = projectCode
            )
            return
        }

        logger.info(
            "Personal projects only persist local auth resource without subset manager|" +
                    "$projectCode|$resourceType|$resourceCode"
        )
        // 个人项目的非项目级资源只保留本地 resource 记录，不注册二级管理员和用户组。
        createLocalResource(
            userId = userId,
            projectCode = projectCode,
            resourceType = resourceType,
            resourceName = resourceName,
            resourceCode = resourceCode,
            iamResourceCode = iamResourceCode,
            relationId = ""
        )
    }

    private fun createLocalResource(
        userId: String,
        projectCode: String,
        resourceType: String,
        resourceName: String,
        resourceCode: String,
        iamResourceCode: String,
        relationId: String,
        cleanup: (() -> Unit)? = null
    ) {
        try {
            authResourceService.create(
                userId = userId,
                projectCode = projectCode,
                resourceType = resourceType,
                resourceCode = resourceCode,
                resourceName = resourceName,
                iamResourceCode = iamResourceCode,
                // 流水线组需要主动开启权限管理
                enable = resourceType != AuthResourceType.PIPELINE_GROUP.value,
                relationId = relationId
            )
        } catch (ignore: Exception) {
            cleanup?.invoke()
            logger.warn("create resource failed|$userId|$projectCode|$resourceType|$resourceName", ignore)
            throw ErrorCodeException(
                errorCode = ERROR_RESOURCE_CREATE_FAIL,
                defaultMessage = "create resource failed|$userId|$projectCode|$resourceType|$resourceName"
            )
        }
    }

    private fun createResourceDefaultGroup(
        userId: String,
        projectCode: String,
        projectName: String,
        resourceType: String,
        resourceName: String,
        resourceCode: String,
        iamResourceCode: String,
        async: Boolean,
        managerId: Int
    ) {
        if (async) {
            traceEventDispatcher.dispatch(
                AuthResourceGroupCreateEvent(
                    managerId = managerId,
                    userId = userId,
                    projectCode = projectCode,
                    projectName = projectName,
                    resourceType = resourceType,
                    resourceCode = resourceCode,
                    resourceName = resourceName,
                    iamResourceCode = iamResourceCode
                )
            )
        } else {
            // 同步创建组，主要用于迁移数据；正常创建资源，走异步
            if (resourceType == AuthResourceType.PROJECT.value) {
                permissionGradeManagerService.createGradeDefaultGroup(
                    gradeManagerId = managerId,
                    userId = userId,
                    projectCode = projectCode,
                    projectName = projectName
                )
            } else {
                permissionSubsetManagerService.createSubsetManagerDefaultGroup(
                    subsetManagerId = managerId,
                    userId = userId,
                    projectCode = projectCode,
                    projectName = projectName,
                    resourceType = resourceType,
                    resourceCode = resourceCode,
                    resourceName = resourceName,
                    iamResourceCode = iamResourceCode,
                    createMode = AuthGroupCreateMode.CREATE
                )
            }
        }
    }

    override fun resourceModifyRelation(
        projectCode: String,
        resourceType: String,
        resourceCode: String,
        resourceName: String,
        enabled: Boolean?
    ): Boolean {
        logger.info("resource modify relation|$projectCode|$resourceType|$resourceCode|$resourceName")
        val resourceInfo = authResourceService.get(
            projectCode = projectCode,
            resourceType = resourceType,
            resourceCode = resourceCode
        )
        val updateAuthResource = if (resourceType == AuthResourceType.PROJECT.value) {
            permissionGradeManagerService.modifyGradeManager(
                gradeManagerId = resourceInfo.relationId,
                projectCode = projectCode,
                projectName = resourceName,
                enabled = enabled
            )
        } else {
            if (resourceInfo.relationId.isBlank()) {
                // relationId 为空表示该资源只存在本地，不需要触发 IAM 二级管理员链路。
                logger.info(
                    "resource relationId is empty, skip modify subset manager|$projectCode|$resourceType|$resourceCode"
                )
                updateLocalResourceAndAuthorization(
                    projectCode = projectCode,
                    resourceType = resourceType,
                    resourceCode = resourceCode,
                    resourceName = resourceName
                )
                return true
            }
            val projectInfo = authResourceService.get(
                projectCode = projectCode,
                resourceType = AuthResourceType.PROJECT.value,
                resourceCode = projectCode
            )
            permissionSubsetManagerService.modifySubsetManager(
                subsetManagerId = resourceInfo.relationId,
                projectCode = projectCode,
                projectName = projectInfo.resourceName,
                resourceType = resourceType,
                resourceCode = resourceCode,
                resourceName = resourceName,
                iamResourceCode = resourceInfo.iamResourceCode
            )
        }
        if (updateAuthResource) {
            updateLocalResourceAndAuthorization(
                projectCode = projectCode,
                resourceType = resourceType,
                resourceCode = resourceCode,
                resourceName = resourceName
            )
            traceEventDispatcher.dispatch(
                AuthResourceGroupModifyEvent(
                    managerId = resourceInfo.relationId.toInt(),
                    projectCode = projectCode,
                    resourceType = resourceType,
                    resourceCode = resourceCode,
                    resourceName = resourceName
                )
            )
        }
        return true
    }

    override fun resourceDeleteRelation(
        projectCode: String,
        resourceType: String,
        resourceCode: String
    ): Boolean {
        logger.info("resource delete relation|$projectCode|$resourceType|$resourceCode")
        // 项目不能删除,不需要删除分级管理员
        if (resourceType != AuthResourceType.PROJECT.value) {
            val resourceInfo = authResourceService.getOrNull(
                projectCode = projectCode,
                resourceType = resourceType,
                resourceCode = resourceCode
            )
            if (resourceInfo != null) {
                if (resourceInfo.relationId.isBlank()) {
                    // 仅本地资源删除时，直接清理本地数据即可。
                    logger.info(
                        "resource relationId is empty, skip delete subset manager|" +
                                "$projectCode|$resourceType|$resourceCode"
                    )
                } else {
                    val projectInfo = authResourceService.get(
                        projectCode = projectCode,
                        resourceType = AuthResourceType.PROJECT.value,
                        resourceCode = projectCode
                    )
                    val deleteTime = DateTimeUtil.toDateTime(LocalDateTime.now(), "yyMMddHHmmSS")
                    val deleteResourceName = "${resourceInfo.resourceName}[$deleteTime]"
                    // 权限中心删除是异步删除,当删除后,立马创建重名资源,权限中心会报资源冲突,所以需要先修改资源名称后删除
                    permissionSubsetManagerService.modifySubsetManager(
                        subsetManagerId = resourceInfo.relationId,
                        projectCode = projectCode,
                        projectName = projectInfo.resourceName,
                        resourceType = resourceType,
                        resourceCode = resourceCode,
                        resourceName = deleteResourceName,
                        iamResourceCode = resourceInfo.iamResourceCode
                    )
                    permissionSubsetManagerService.deleteSubsetManager(
                        resourceInfo.relationId,
                        TenantUtils.getTenantIdByEnglishName(projectCode)
                    )
                }
            }
        }
        authResourceService.delete(
            projectCode = projectCode,
            resourceType = resourceType,
            resourceCode = resourceCode
        )
        permissionAuthorizationService.deleteResourceAuthorization(
            projectCode = projectCode,
            resourceType = resourceType,
            resourceCode = resourceCode
        )
        return true
    }

    override fun resourceDeleteRelations(
        projectCode: String,
        resourceType: String,
        dryRun: Boolean,
        confirm: Boolean
    ): ProjectResourceRelationsDeleteVO {
        require(resourceType != AuthResourceType.PROJECT.value) {
            "project resource type does not support batch deletion"
        }
        val resourceCodes = authResourceService.listByProjectAndType(
            projectCode = projectCode,
            resourceType = resourceType
        )
        val previewResourceCodes = resourceCodes.take(DELETE_PREVIEW_LIMIT)
        val submitted = !dryRun && confirm
        val async = submitted
        val executed = false
        logger.info(
            "resource delete relations|$projectCode|$resourceType|dryRun=$dryRun|confirm=$confirm|" +
                "async=$async|submitted=$submitted|count=${resourceCodes.size}"
        )
        if (submitted) {
            val traceId = MDC.get(TraceTag.BIZID)
            deleteRelationsExecutorService.submit {
                if (!traceId.isNullOrBlank()) {
                    MDC.put(TraceTag.BIZID, traceId)
                }
                var deletedCount = 0
                resourceCodes.forEach { resourceCode ->
                    try {
                        resourceDeleteRelation(
                            projectCode = projectCode,
                            resourceType = resourceType,
                            resourceCode = resourceCode
                        )
                        deletedCount++
                    } catch (ignored: Exception) {
                        logger.warn(
                            "batch delete resource relation failed|$projectCode|$resourceType|$resourceCode",
                            ignored
                        )
                    }
                }
                logger.info(
                    "async resource delete relations finished|$projectCode|$resourceType|deletedCount=$deletedCount|" +
                        "totalCount=${resourceCodes.size}"
                )
                MDC.remove(TraceTag.BIZID)
            }
        }
        return ProjectResourceRelationsDeleteVO(
            projectCode = projectCode,
            resourceType = resourceType,
            dryRun = dryRun,
            confirm = confirm,
            async = async,
            submitted = submitted,
            executed = executed,
            totalCount = resourceCodes.size,
            deletedCount = 0,
            previewLimit = DELETE_PREVIEW_LIMIT,
            previewResourceCodes = previewResourceCodes
        )
    }

    override fun batchDeleteProjectResourceRelations(
        projectCodes: List<String>,
        resourceType: String,
        dryRun: Boolean,
        confirm: Boolean
    ): List<ProjectResourceRelationsDeleteVO> {
        return projectCodes
            .filter { it.isNotBlank() }
            .distinct()
            .map { projectCode ->
                resourceDeleteRelations(
                    projectCode = projectCode,
                    resourceType = resourceType,
                    dryRun = dryRun,
                    confirm = confirm
                )
            }
    }

    override fun resourceCancelRelation(
        userId: String,
        projectCode: String,
        resourceType: String,
        resourceCode: String
    ): Boolean {
        logger.info("resource cancel relation|$projectCode|$resourceType|$resourceCode")
        // 只有项目才可以取消
        if (resourceType == AuthResourceType.PROJECT.value) {
            permissionGradeManagerService.userCancelApplication(
                userId = userId,
                projectCode = projectCode
            )
        }
        return true
    }

    override fun isEnablePermission(
        userId: String,
        projectId: String,
        resourceType: String,
        resourceCode: String
    ): Boolean {
        // 项目不能进入[成员管理]页面,其他资源不需要校验权限，有普通成员视角查看权限页面
        if (resourceType == AuthResourceType.PROJECT.value) {
            permissionResourceValidateService.hasManagerPermission(
                userId = userId,
                projectId = projectId,
                resourceType = resourceType,
                resourceCode = resourceCode
            )
        }
        return authResourceService.get(
            projectCode = projectId,
            resourceType = resourceType,
            resourceCode = resourceCode
        ).enable
    }

    override fun enableResourcePermission(
        userId: String,
        projectId: String,
        resourceType: String,
        resourceCode: String
    ): Boolean {
        logger.info("enable resource permission|$userId|$projectId|$resourceType|$resourceCode")
        permissionResourceValidateService.hasManagerPermission(
            userId = userId,
            projectId = projectId,
            resourceType = resourceType,
            resourceCode = resourceCode
        )
        val projectInfo = authResourceService.get(
            projectCode = projectId,
            resourceType = AuthResourceType.PROJECT.value,
            resourceCode = projectId
        )
        val resourceInfo = authResourceService.get(
            projectCode = projectId,
            resourceType = resourceType,
            resourceCode = resourceCode
        )
        // 已经启用的不需要再启用
        if (resourceInfo.enable) {
            logger.info("resource has enable permission manager|$userId|$projectId|$resourceType|$resourceCode")
            return true
        }
        if (personalProjectService.isPersonalProject(projectId)) {
            // 个人项目的这类资源没有关联二级管理员，只切换本地启用态。
            logger.info(
                "resource relationId is empty, enable local resource only|" +
                        "$userId|$projectId|$resourceType|$resourceCode"
            )
            return authResourceService.enable(
                userId = userId,
                projectCode = projectId,
                resourceType = resourceType,
                resourceCode = resourceCode
            )
        }
        // 如果发现resourceInfo.relationId不为空，说明二级管理员已存在，不需要再创建
        val subsetManagerId: Int
        val createMode: AuthGroupCreateMode
        if (resourceInfo.relationId.isNotBlank()) {
            subsetManagerId = resourceInfo.relationId.toInt()
            createMode = AuthGroupCreateMode.ENABLE
        } else {
            // 重新创建二级管理员
            subsetManagerId = permissionSubsetManagerService.createSubsetManager(
                gradeManagerId = projectInfo.relationId,
                userId = userId,
                projectCode = projectId,
                projectName = projectInfo.resourceName,
                resourceType = resourceType,
                resourceCode = resourceCode,
                resourceName = resourceInfo.resourceName,
                iamResourceCode = resourceInfo.iamResourceCode
            )
            // 重建二级管理员后仍按开启权限管理建组；CREATE 只用于资源创建
            createMode = AuthGroupCreateMode.ENABLE
            // 更新资源的二级管理员关联ID
            authResourceService.updateRelationId(
                projectCode = projectId,
                resourceType = resourceType,
                resourceCode = resourceCode,
                relationId = subsetManagerId.toString()
            )
        }
        // 创建默认用户组
        permissionSubsetManagerService.createSubsetManagerDefaultGroup(
            subsetManagerId = subsetManagerId,
            userId = userId,
            projectCode = projectId,
            projectName = projectInfo.resourceName,
            resourceType = resourceType,
            resourceCode = resourceCode,
            resourceName = resourceInfo.resourceName,
            iamResourceCode = resourceInfo.iamResourceCode,
            createMode = createMode
        )
        return authResourceService.enable(
            userId = userId,
            projectCode = projectId,
            resourceType = resourceType,
            resourceCode = resourceCode
        )
    }

    override fun disableResourcePermission(
        userId: String,
        projectId: String,
        resourceType: String,
        resourceCode: String
    ): Boolean {
        logger.info("disable resource permission|$userId|$projectId|$resourceType|$resourceCode")
        permissionResourceValidateService.hasManagerPermission(
            userId = userId,
            projectId = projectId,
            resourceType = resourceType,
            resourceCode = resourceCode
        )
        if (resourceType == AuthResourceType.PROJECT.value) {
            throw ErrorCodeException(
                errorCode = AuthMessageCode.ERROR_PROJECT_PERMISSION_CLOSE_FAIL,
                defaultMessage = "project permission management cannot be turned off"
            )
        }
        val resourceInfo = authResourceService.get(
            projectCode = projectId,
            resourceType = resourceType,
            resourceCode = resourceCode
        )
        // 已禁用的项目不需要再禁用
        if (!resourceInfo.enable) {
            logger.info("resource has enable permission manager|$userId|$projectId|$resourceType|$resourceCode")
            return true
        }
        if (personalProjectService.isPersonalProject(projectId)) {
            // 仅本地资源关闭权限时，不需要删除 IAM 侧默认组。
            logger.info(
                "resource relationId is empty, disable local resource only|" +
                        "$userId|$projectId|$resourceType|$resourceCode"
            )
            authResourceService.disable(
                userId = userId,
                projectCode = projectId,
                resourceType = resourceType,
                resourceCode = resourceCode
            )
            return true
        }
        permissionSubsetManagerService.deleteSubsetManagerDefaultGroup(
            userId = userId,
            subsetManagerId = resourceInfo.relationId.toInt(),
            projectCode = projectId,
            resourceType = resourceType,
            resourceCode = resourceCode
        )
        return true
    }

    private fun updateLocalResourceAndAuthorization(
        projectCode: String,
        resourceType: String,
        resourceCode: String,
        resourceName: String
    ) {
        authResourceService.update(
            projectCode = projectCode,
            resourceType = resourceType,
            resourceCode = resourceCode,
            resourceName = resourceName
        )
        permissionAuthorizationService.modifyResourceAuthorization(
            listOf(
                ResourceAuthorizationDTO(
                    projectCode = projectCode,
                    resourceType = resourceType,
                    resourceCode = resourceCode,
                    resourceName = resourceName
                )
            )
        )
    }

    override fun listResources(
        userId: String,
        projectId: String,
        resourceType: String,
        resourceName: String?,
        page: Int,
        pageSize: Int
    ): Pagination<AuthResourceInfo> {
        val sqlLimit = PageUtil.convertPageSizeToSQLLimit(page, pageSize)
        val resourceList = authResourceService.list(
            projectCode = projectId,
            resourceType = resourceType,
            resourceName = resourceName,
            limit = sqlLimit.limit,
            offset = sqlLimit.offset
        )
        if (resourceList.isEmpty()) {
            return Pagination(false, emptyList())
        }
        return Pagination(
            hasNext = resourceList.size == pageSize,
            records = resourceList
        )
    }

    override fun getResource(
        userId: String,
        projectId: String,
        resourceType: String,
        resourceCode: String
    ): AuthResourceInfo {
        return authResourceService.get(
            projectCode = projectId,
            resourceType = resourceType,
            resourceCode = resourceCode
        )
    }

    override fun getResourceByName(
        projectCode: String,
        resourceType: String,
        resourceName: String
    ): AuthResourceInfo? {
        return authResourceService.getByResourceName(
            projectCode = projectCode,
            resourceType = resourceType,
            resourceName = resourceName
        )
    }

    override fun getResourceByCode(
        projectCode: String,
        resourceType: String,
        resourceCode: String
    ): AuthResourceInfo? {
        return authResourceService.getByResourceCode(
            projectCode = projectCode,
            resourceType = resourceType,
            resourceCode = resourceCode
        )
    }

    override fun modifyProjectEnabled(
        projectCode: String,
        enabled: Boolean
    ): Boolean {
        logger.info("modify project enabled|$projectCode|$enabled")
        val resourceInfo = authResourceService.get(
            projectCode = projectCode,
            resourceType = AuthResourceType.PROJECT.value,
            resourceCode = projectCode
        )
        return permissionGradeManagerService.modifyGradeManager(
            gradeManagerId = resourceInfo.relationId,
            projectCode = projectCode,
            projectName = resourceInfo.resourceName,
            enabled = enabled
        )
    }
}
