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

import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Pagination
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.auth.api.pojo.ProjectConditionDTO
import com.tencent.devops.common.auth.api.pojo.SubjectScopeInfo
import com.tencent.devops.model.project.tables.records.TProjectRecord
import com.tencent.devops.project.pojo.OperationalProductVO
import com.tencent.devops.project.pojo.ProjectBaseInfo
import com.tencent.devops.project.pojo.ProjectByConditionDTO
import com.tencent.devops.project.pojo.ProjectCollation
import com.tencent.devops.project.pojo.ProjectCreateExtInfo
import com.tencent.devops.project.pojo.ProjectCreateInfo
import com.tencent.devops.project.pojo.ProjectCreateUserInfo
import com.tencent.devops.project.pojo.ProjectDiffVO
import com.tencent.devops.project.pojo.ProjectLogo
import com.tencent.devops.project.pojo.ProjectOrganizationInfo
import com.tencent.devops.project.pojo.ProjectProperties
import com.tencent.devops.project.pojo.ProjectSortType
import com.tencent.devops.project.pojo.ProjectUpdateCreatorDTO
import com.tencent.devops.project.pojo.ProjectUpdateInfo
import com.tencent.devops.project.pojo.ProjectVO
import com.tencent.devops.project.pojo.Result
import com.tencent.devops.project.pojo.enums.PluginDetailsDisplayOrder
import com.tencent.devops.project.pojo.enums.ProjectChannelCode
import com.tencent.devops.project.pojo.enums.ProjectLabel
import com.tencent.devops.project.pojo.enums.ProjectValidateType
import java.io.InputStream
import org.glassfish.jersey.media.multipart.FormDataContentDisposition

@Suppress("ALL")
interface ProjectService {

    /**
     * 校验项目名称/英文名称是否合法
     */
    fun validate(validateType: ProjectValidateType, name: String, projectId: String? = null, tenantId: String?)

    /**
     * 创建项目信息
     */
    fun create(
        userId: String,
        projectCreateInfo: ProjectCreateInfo,
        createExtInfo: ProjectCreateExtInfo,
        defaultProjectId: String? = null,
        projectChannel: ProjectChannelCode,
        accessToken: String? = null
    ): String

    fun createExtProject(
        userId: String,
        projectCode: String,
        projectCreateInfo: ProjectCreateInfo,
        needAuth: Boolean,
        needValidate: Boolean,
        channel: ProjectChannelCode
    ): ProjectVO?

    /**
     * 根据项目ID/英文ID获取项目信息对象
     * @param englishName projectCode 英文ID
     * @param needTips 前端是否需要tips弹框,目前只有项目详情页需要
     * @return ProjectVO 如果没有则为null
     */
    fun getByEnglishName(
        userId: String,
        englishName: String
    ): ProjectVO?

    /**
     * 根据项目ID/英文ID获取项目信息对象
     * @param englishName projectCode 英文ID
     * @return ProjectVO 如果没有则为null
     */
    fun show(
        userId: String,
        englishName: String
    ): ProjectVO?

    /**
     * 根据项目ID/英文ID获取项目审批中对比信息
     * @param englishName projectCode 英文ID
     * @return ProjectDiffVO 如果没有则为null
     */
    fun diff(userId: String, englishName: String): ProjectDiffVO?

    /**
     * 根据项目ID/英文ID获取项目信息对象
     * @param englishName projectCode 英文ID
     * @return ProjectVO 如果没有则为null
     */
    fun getByEnglishName(englishName: String): ProjectVO?

    /**
     * 修改项目信息 [englishName]是项目英文名，目前平台在api接口上会把他命名成projectId，实际上与t_project表中的project_id字段不同
     * 后续会统一
     */
    fun update(
        userId: String,
        englishName: String,
        projectUpdateInfo: ProjectUpdateInfo,
        needApproval: Boolean? = false
    ): Boolean

    /**
     * 更新Logo
     */
    fun updateLogo(
        userId: String,
        englishName: String, /* englishName is projectId */
        inputStream: InputStream,
        disposition: FormDataContentDisposition
    ): Result<ProjectLogo>

    /**
     * 上传Logo
     */
    fun uploadLogo(
        userId: String,
        inputStream: InputStream
    ): Result<String>

    fun updateProjectName(
        userId: String,
        projectId: String/* projectId is englishName */,
        projectName: String,
        tenantId: String?
    ): Boolean

    /**
     * 获取所有项目信息
     */
    fun list(
        userId: String,
        enabled: Boolean? = null,
        unApproved: Boolean,
        sortType: ProjectSortType? = null,
        collation: ProjectCollation? = null,
        tenantId: String? = null,
        hidden: Boolean? = null,
        accessToken: String? = null
    ): List<ProjectVO>

    fun listProjectsForApply(
        userId: String,
        projectName: String?,
        projectId: String?,
        page: Int,
        pageSize: Int,
        tenantId: String?,
        accessToken: String? = null
    ): Pagination<ProjectByConditionDTO>

    /**
     * 按权限查询用户有权限的项目
     */
    fun listByPermission(
        userId: String,
        permission: AuthPermission,
        resourceType: AuthResourceType? = null,
        enabled: Boolean? = null
    ): List<ProjectVO>

    fun list(
        userId: String,
        productIds: String? = null,
        channelCodes: String? = null,
        sort: ProjectSortType? = null,
        page: Int? = null,
        pageSize: Int? = null,
        tenantId: String?
    ): List<ProjectVO>

    fun list(projectCodes: Set<String>, enabled: Boolean?): List<ProjectVO>

    fun listOnlyByProjectCode(projectCodes: Set<String>): List<ProjectVO>

    fun list(projectCodes: List<String>): List<ProjectVO>

    fun list(limit: Int, offset: Int): Page<ProjectVO>

    fun listByChannel(limit: Int, offset: Int, projectChannelCode: List<String>): Page<ProjectVO>

    fun getAllProject(): List<ProjectVO>

    fun listProjectsByCondition(
        projectConditionDTO: ProjectConditionDTO,
        limit: Int,
        offset: Int
    ): List<ProjectByConditionDTO>

    fun listProjectDetailsByCondition(
        projectConditionDTO: ProjectConditionDTO,
        limit: Int,
        offset: Int
    ): List<ProjectVO>

    /**
     * 获取用户已的可访问项目列表=
     */
    fun getProjectByUser(userName: String, tenantId: String?): List<ProjectVO>

    fun getNameByCode(projectCodes: String): HashMap<String, String>

    fun updateUsableStatus(
        userId: String? = null,
        englishName: String /* englishName is projectId */,
        enabled: Boolean,
        checkPermission: Boolean = true
    )

    fun searchProjectByProjectName(projectName: String, limit: Int, offset: Int, tenantId: String?): Page<ProjectVO>

    fun hasCreatePermission(userId: String): Boolean

    fun getMinId(): Long

    fun getMaxId(): Long

    fun getProjectListById(minId: Long, maxId: Long): List<ProjectBaseInfo>

    fun verifyUserProjectPermission(
        userId: String,
        projectId: String,
        permission: AuthPermission
    ): Boolean

    fun listSecrecyProject(): Set<String>?

    fun createProjectUser(projectId: String, createInfo: ProjectCreateUserInfo): Boolean

    fun relationIamProject(projectCode: String, relationId: String): Boolean

    fun getProjectByName(projectName: String, tenantId: String?): ProjectVO?

    fun updateProjectProperties(userId: String? = null, projectCode: String, properties: ProjectProperties): Boolean

    fun setEnvReplace(userId: String, projectCode: String, enabled: Boolean): Boolean

    fun setDisableWhenInactiveFlag(projectCodes: List<String>): Boolean

    fun cancelCreateProject(userId: String, projectId: String): Boolean

    fun cancelUpdateProject(userId: String, projectId: String): Boolean

    fun isRbacPermission(projectId: String): Boolean

    fun updateProjectSubjectScopes(
        projectId: String,
        subjectScopes: List<SubjectScopeInfo>
    ): Boolean

    fun updateProjectCreator(projectUpdateCreatorDtoList: List<ProjectUpdateCreatorDTO>): Boolean

    fun getOperationalProducts(): List<OperationalProductVO>

    fun getProductByProductId(productId: Int): OperationalProductVO?

    fun getOperationalProductsByBgName(bgName: String): List<OperationalProductVO>

    fun updateProjectProductId(
        englishName: String,
        productName: String? = null,
        productId: Int? = null
    )

    fun updateOrganizationByEnglishName(
        englishName: String,
        projectOrganizationInfo: ProjectOrganizationInfo
    )

    fun fixProjectOrganization(
        tProjectRecord: TProjectRecord
    ): ProjectOrganizationInfo

    fun listProjectIdsByLabel(
        label: ProjectLabel,
        page: Int? = null,
        pageSize: Int? = null
    ): Page<String>

    fun getProjectListByProductId(
        productId: Int,
        tenantId: String?
    ): List<ProjectBaseInfo>

    fun getExistedEnglishName(
        englishNameList: List<String>
    ): List<String>?

    fun remindUserOfRelatedProduct(
        userId: String,
        englishName: String
    ): Boolean

    fun updatePluginDetailsDisplay(
        englishName: String,
        pluginDetailsDisplayOrder: List<PluginDetailsDisplayOrder>
    ): Boolean

    fun getPipelineDialect(projectId: String): String

    fun listAllTenantIds(): List<String>

    fun isHidden(englishName: String): Boolean

    /**
     * 收藏或取消收藏项目
     */
    fun favor(userId: String, projectId: String, favor: Boolean): Boolean

    /**
     * 回填已有个人项目的默认收藏，可重复执行
     */
    fun migratePersonalProjectFavor(): Int

    fun updateHiddenStatus(englishName: String, hidden: Boolean)

    fun updatePipelineLimit(userId: String, englishName: String, pipelineLimit: Int): Boolean
}
