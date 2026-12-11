/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 THL A29 Limited, a Tencent company.  All rights reserved.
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

package com.tencent.devops.openapi.resources.apigw.v4

import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.openapi.api.apigw.v4.ApigwStoreDeskComponentResourceV4
import com.tencent.devops.store.api.common.UserStoreComponentDetailResource
import com.tencent.devops.store.api.common.UserStoreComponentManageResource
import com.tencent.devops.store.api.common.UserStoreComponentQueryResource
import com.tencent.devops.store.api.common.UserStoreComponentVersionResource
import com.tencent.devops.store.api.common.UserStoreReleaseResource
import com.tencent.devops.store.pojo.common.InstallStoreReq
import com.tencent.devops.store.pojo.common.MyStoreComponent
import com.tencent.devops.store.pojo.common.StoreBaseInfoUpdateRequest
import com.tencent.devops.store.pojo.common.StoreReleaseInfoUpdateRequest
import com.tencent.devops.store.pojo.common.UnInstallReq
import com.tencent.devops.store.pojo.common.enums.StoreTypeEnum
import com.tencent.devops.store.pojo.common.publication.StoreCreateRequest
import com.tencent.devops.store.pojo.common.publication.StoreCreateResponse
import com.tencent.devops.store.pojo.common.publication.StoreOfflineRequest
import com.tencent.devops.store.pojo.common.publication.StoreProcessInfo
import com.tencent.devops.store.pojo.common.publication.StoreUpdateRequest
import com.tencent.devops.store.pojo.common.publication.StoreUpdateResponse
import com.tencent.devops.store.pojo.common.test.StoreTestItem
import com.tencent.devops.store.pojo.common.test.StoreTestRequest
import com.tencent.devops.store.pojo.common.version.StoreComponentVersionItem
import com.tencent.devops.store.pojo.common.version.StoreShowVersionInfo
import org.springframework.beans.factory.annotation.Autowired

@RestResource
@Suppress("TooManyFunctions")
class ApigwStoreDeskComponentResourceV4Impl @Autowired constructor(
    private val client: Client
) : ApigwStoreDeskComponentResourceV4 {

    override fun listMyComponents(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: String,
        name: String?,
        page: Int,
        pageSize: Int
    ): Result<Page<MyStoreComponent>?> {
        return client.get(UserStoreComponentQueryResource::class).getMyComponents(
            userId = userId,
            storeType = storeType,
            name = name,
            page = page,
            pageSize = pageSize
        )
    }

    override fun listComponentVersions(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: String,
        storeCode: String,
        page: Int,
        pageSize: Int,
        availableFlag: Boolean?
    ): Result<Page<StoreComponentVersionItem>> {
        return client.get(UserStoreComponentVersionResource::class).getComponentVersionsByCode(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode,
            page = page,
            pageSize = pageSize,
            availableFlag = availableFlag
        )
    }

    override fun deleteComponent(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: String,
        storeCode: String
    ): Result<Boolean> {
        return client.get(UserStoreComponentManageResource::class).deleteComponent(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode
        )
    }

    override fun createComponent(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeCreateRequest: StoreCreateRequest
    ): Result<StoreCreateResponse?> {
        return client.get(UserStoreReleaseResource::class).createComponent(
            userId = userId,
            storeCreateRequest = storeCreateRequest
        )
    }

    override fun updateComponent(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeUpdateRequest: StoreUpdateRequest
    ): Result<StoreUpdateResponse?> {
        return client.get(UserStoreReleaseResource::class).updateComponent(
            userId = userId,
            storeUpdateRequest = storeUpdateRequest
        )
    }

    override fun getComponentProcess(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeId: String
    ): Result<StoreProcessInfo> {
        return client.get(UserStoreReleaseResource::class).getProcessInfo(userId = userId, storeId = storeId)
    }

    override fun cancelComponentRelease(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeId: String
    ): Result<Boolean> {
        return client.get(UserStoreReleaseResource::class).cancelRelease(userId = userId, storeId = storeId)
    }

    override fun passComponentTest(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeId: String
    ): Result<Boolean> {
        return client.get(UserStoreReleaseResource::class).passTest(userId = userId, storeId = storeId)
    }

    override fun rebuildComponent(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeId: String
    ): Result<Boolean> {
        return client.get(UserStoreReleaseResource::class).rebuild(userId = userId, storeId = storeId)
    }

    override fun backComponentStep(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeId: String
    ): Result<Boolean> {
        return client.get(UserStoreReleaseResource::class).back(userId = userId, storeId = storeId)
    }

    override fun editComponentReleaseInfo(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeId: String,
        storeReleaseInfoUpdateRequest: StoreReleaseInfoUpdateRequest
    ): Result<Boolean> {
        return client.get(UserStoreReleaseResource::class).editReleaseInfo(
            userId = userId,
            storeId = storeId,
            storeReleaseInfoUpdateRequest = storeReleaseInfoUpdateRequest
        )
    }

    override fun offlineComponent(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeOfflineRequest: StoreOfflineRequest
    ): Result<Boolean> {
        return client.get(UserStoreReleaseResource::class).offlineComponent(
            userId = userId,
            storeOfflineRequest = storeOfflineRequest
        )
    }

    override fun updateComponentBaseInfo(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: String,
        storeCode: String,
        storeBaseInfoUpdateRequest: StoreBaseInfoUpdateRequest
    ): Result<Boolean> {
        return client.get(UserStoreComponentManageResource::class).updateComponentBaseInfo(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode,
            storeBaseInfoUpdateRequest = storeBaseInfoUpdateRequest
        )
    }

    override fun getComponentShowVersionInfo(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: String,
        storeCode: String
    ): Result<StoreShowVersionInfo> {
        return client.get(UserStoreComponentVersionResource::class).getComponentShowVersionInfo(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode
        )
    }

    override fun getStoreTestInfo(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String
    ): Result<Set<StoreTestItem>> {
        return client.get(UserStoreComponentDetailResource::class).getStoreTestInfo(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode
        )
    }

    override fun saveStoreTestInfo(
        appCode: String?,
        apigwType: String?,
        userId: String,
        storeType: StoreTypeEnum,
        storeCode: String,
        storeTestRequest: StoreTestRequest
    ): Result<Boolean> {
        return client.get(UserStoreComponentManageResource::class).saveStoreTestInfo(
            userId = userId,
            storeType = storeType,
            storeCode = storeCode,
            storeTestRequest = storeTestRequest
        )
    }

    override fun installComponent(
        appCode: String?,
        apigwType: String?,
        userId: String,
        installStoreReq: InstallStoreReq
    ): Result<Boolean> {
        return client.get(UserStoreComponentManageResource::class).installComponent(
            userId = userId,
            installStoreReq = installStoreReq
        )
    }

    override fun uninstallComponent(
        appCode: String?,
        apigwType: String?,
        userId: String,
        projectCode: String,
        storeType: String,
        storeCode: String,
        unInstallReq: UnInstallReq
    ): Result<Boolean> {
        return client.get(UserStoreComponentManageResource::class).uninstallComponent(
            userId = userId,
            projectCode = projectCode,
            storeType = storeType,
            storeCode = storeCode,
            unInstallReq = unInstallReq
        )
    }
}
