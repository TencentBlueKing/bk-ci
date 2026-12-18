package com.tencent.devops.auth.service.iam

import com.tencent.bk.sdk.iam.dto.manager.ManagerMember
import com.tencent.devops.auth.pojo.ResourceMemberInfo
import com.tencent.devops.auth.pojo.vo.ResourceMemberCountVO
import com.tencent.devops.common.api.model.SQLPage
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.auth.api.pojo.BkAuthGroup
import com.tencent.devops.common.auth.api.pojo.BkAuthGroupAndUserList

@Suppress("LongParameterList", "TooManyFunctions")
interface PermissionResourceMemberService {
    fun getResourceGroupMembers(
        projectCode: String,
        resourceType: String,
        resourceCode: String,
        group: BkAuthGroup?
    ): List<String>

    fun getResourceGroupAndMembers(
        projectCode: String,
        resourceType: String,
        resourceCode: String
    ): List<BkAuthGroupAndUserList>

    fun getProjectMemberCount(projectCode: String): ResourceMemberCountVO

    /**
     *之所以将简单查询接口抽成单独方法，是因为该方法只用于查询用户名称/部门名称等，
     *一方面，该方法职责比较单一；另一方面，该接口需要连表查询到授权资源表中授权人。
     *复杂查询虽然需要查询各种权限，但是不需要关联授权资源表。
     **/
    fun listProjectMembers(
        projectCode: String,
        memberType: String?,
        userName: String?,
        deptName: String?,
        departedFlag: Boolean? = false,
        page: Int,
        pageSize: Int
    ): SQLPage<ResourceMemberInfo>

    fun addDepartedFlagToMembers(records: List<ResourceMemberInfo>): List<ResourceMemberInfo>

    fun batchDeleteResourceGroupMembers(
        projectCode: String,
        iamGroupId: Int,
        members: List<String>? = emptyList(),
        departments: List<String>? = emptyList()
    ): Boolean

    fun deleteIamGroupMembers(
        groupId: Int,
        type: String,
        memberIds: List<String>,
        tenantId: String?
    ): Boolean

    fun roleCodeToIamGroupId(
        projectCode: String,
        resourceType: String,
        resourceCode: String,
        roleCode: String
    ): Int

    fun autoRenewal(
        projectCode: String,
        resourceType: String,
        resourceCode: String,
        validExpiredDay: Int
    )

    // 需审批版本
    fun renewalGroupMember(
        userId: String,
        projectCode: String,
        groupIds: List<Int>,
        expiredAt: Long
    ): Boolean

    fun renewalIamGroupMembers(
        groupId: Int,
        members: List<ManagerMember>,
        expiredAt: Long,
        tenantId: String?
    ): Boolean

    fun addGroupMember(
        projectCode: String,
        memberId: String,
        /*user or department or template*/
        memberType: String,
        /*秒级时间戳，永久期限为4102444800*/
        expiredAt: Long,
        iamGroupId: Int
    ): Boolean

    fun addIamGroupMember(
        groupId: Int,
        members: List<ManagerMember>,
        expiredAt: Long,
        tenantId: String?
    ): Boolean

    fun batchAddResourceGroupMembers(
        projectCode: String,
        iamGroupId: Int,
        expiredTime: Long,
        members: List<String>? = emptyList(),
        departments: List<String>? = emptyList()
    ): Result<Boolean>

    /**
     * 获取用户在项目下加入的用户组列表（未过期）
     * @param projectCode 项目Code
     * @param memberId 用户ID
     * @return 用户组ID列表
     */
    fun getMemberGroupsInProject(
        projectCode: String,
        memberId: String
    ): List<Int>

    fun copyResourceGroupMembers(
        sourceProjectCode: String,
        targetProjectCode: String,
        resourceType: String,
        sourceResourceCode: String,
        targetResourceCode: String
    ): Boolean
}
