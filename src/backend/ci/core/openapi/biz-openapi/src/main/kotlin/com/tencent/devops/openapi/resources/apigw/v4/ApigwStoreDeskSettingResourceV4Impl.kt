/*
 * Tencent is pleased to support the open source community by making BK-CI 钃濋哺鎸佺画闆嗘垚骞冲彴 available.
 *
 * Copyright (C) 2019 THL A29 Limited, a Tencent company.  All rights reserved.
 *
 * BK-CI 钃濋哺鎸佺画闆嗘垚骞冲彴 is licensed under the MIT license.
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

package com.tencent.devops.openapi.resources.apigw.v4

import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.log.pojo.QueryLogs
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.openapi.api.apigw.v4.ApigwStoreDeskSettingResourceV4
import com.tencent.devops.store.api.common.UserSensitiveConfResource
import com.tencent.devops.store.api.common.UserStoreApproveResource
import com.tencent.devops.store.api.common.UserStoreComponentManageResource
import com.tencent.devops.store.api.common.UserStoreLogResource
import com.tencent.devops.store.api.common.UserStoreMemberResource
import com.tencent.devops.store.api.common.UserStoreVisibleDeptResource
import com.tencent.devops.store.pojo.common.approval.StoreApproveInfo
import com.tencent.devops.store.pojo.common.approval.StoreApproveRequest
import com.tencent.devops.store.pojo.common.enums.ApproveStatusEnum
import com.tencent.devops.store.pojo.common.enums.ApproveTypeEnum
import com.tencent.devops.store.pojo.common.enums.StoreTypeEnum
import com.tencent.devops.store.pojo.common.member.StoreMemberItem
import com.tencent.devops.store.pojo.common.member.StoreMemberReq
import com.tencent.devops.store.pojo.common.sensitive.SensitiveConfReq
import com.tencent.devops.store.pojo.common.sensitive.SensitiveConfResp
import com.tencent.devops.store.pojo.common.visible.StoreVisibleDeptReq
import com.tencent.devops.store.pojo.common.visible.StoreVisibleDeptResp
import org.springframework.beans.factory.annotation.Autowired

@Suppress("TooManyFunctions")
@RestResource
class ApigwStoreDeskSettingResourceV4Impl @Autowired constructor(
    private val client: Client
) : ApigwStoreDeskSettingResourceV4 {

    override fun listMembers(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String
    ): Result<List<StoreMemberItem?>> {
        return client.get(UserStoreMemberResource::class).list(
            userId = userId,
            storeCode = storeCode,
            storeType = storeType
        )
    }

    override fun addMember(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeMemberReq: StoreMemberReq
    ): Result<Boolean> {
        return client.get(UserStoreMemberResource::class).add(userId = userId, storeMemberReq = storeMemberReq)
    }

    override fun deleteMember(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String,
        memberId: String
    ): Result<Boolean> {
        return client.get(UserStoreMemberResource::class).delete(
            userId = userId,
            id = memberId,
            storeCode = storeCode,
            storeType = storeType
        )
    }

    override fun changeMemberTestProject(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String,
        storeMember: String,
        projectCode: String
    ): Result<Boolean> {
        return client.get(UserStoreMemberResource::class).changeMemberTestProjectCode(
            userId = userId,
            storeMember = storeMember,
            projectCode = projectCode,
            storeCode = storeCode,
            storeType = storeType
        )
    }

    override fun getVisibleDept(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: String,
        storeCode: String,
        deptStatusInfos: String?
    ): Result<StoreVisibleDeptResp?> {
        val resource = client.get(UserStoreVisibleDeptResource::class)
        return if (deptStatusInfos.isNullOrBlank()) {
            resource.getVisibleDept(userId = userId, storeType = storeType, storeCode = storeCode)
        } else {
            resource.getVisibleDept(
                userId = userId,
                storeType = storeType,
                storeCode = storeCode,
                deptStatusInfos = deptStatusInfos
            )
        }
    }

    override fun addVisibleDept(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeVisibleDeptReq: StoreVisibleDeptReq
    ): Result<Boolean> {
        return client.get(UserStoreVisibleDeptResource::class).addVisibleDept(
            userId = userId,
            storeVisibleDeptReq = storeVisibleDeptReq
        )
    }

    override fun deleteVisibleDept(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: String,
        storeCode: String,
        deptIds: String
    ): Result<Boolean> {
        return client.get(UserStoreVisibleDeptResource::class).deleteVisibleDept(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode,
            deptIds = deptIds
        )
    }

    override fun updateRepositoryAuthorizer(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String
    ): Result<Boolean> {
        return client.get(UserStoreComponentManageResource::class).updateStoreRepositoryAuthorizer(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode
        )
    }

    override fun listSensitiveConf(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String,
        types: String?
    ): Result<List<SensitiveConfResp>?> {
        return client.get(UserSensitiveConfResource::class).list(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode,
            types = types
        )
    }

    override fun addSensitiveConf(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String,
        sensitiveConfReq: SensitiveConfReq
    ): Result<Boolean> {
        return client.get(UserSensitiveConfResource::class).create(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode,
            sensitiveConfReq = sensitiveConfReq
        )
    }

    override fun editSensitiveConf(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String,
        fieldId: String,
        sensitiveConfReq: SensitiveConfReq
    ): Result<Boolean> {
        return client.get(UserSensitiveConfResource::class).edit(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode,
            id = fieldId,
            sensitiveConfReq = sensitiveConfReq
        )
    }

    override fun deleteSensitiveConf(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String,
        ids: String
    ): Result<Boolean> {
        return client.get(UserSensitiveConfResource::class).delete(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode,
            ids = ids
        )
    }

    override fun listApprovals(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String,
        applicant: String?,
        approveType: ApproveTypeEnum?,
        approveStatus: ApproveStatusEnum?,
        page: Int,
        pageSize: Int
    ): Result<Page<StoreApproveInfo>?> {
        return client.get(UserStoreApproveResource::class).getStoreApproveInfos(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode,
            applicant = applicant,
            approveType = approveType,
            approveStatus = approveStatus,
            page = page,
            pageSize = pageSize
        )
    }

    override fun approve(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String,
        approveId: String,
        storeApproveRequest: StoreApproveRequest
    ): Result<Boolean> {
        return client.get(UserStoreApproveResource::class).approveStoreInfo(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode,
            approveId = approveId,
            storeApproveRequest = storeApproveRequest
        )
    }

    override fun getBuildLogs(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        projectCode: String,
        pipelineId: String,
        buildId: String
    ): Result<QueryLogs?> {
        return client.get(UserStoreLogResource::class).getInitLogs(
            userId = userId,
            storeType = storeType,
            projectCode = projectCode,
            pipelineId = pipelineId,
            buildId = buildId,
            tag = null,
            executeCount = null
        )
    }
}
