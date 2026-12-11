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
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.openapi.api.apigw.v4.ApigwStoreDeskAtomResourceV4
import com.tencent.devops.store.api.atom.UserAtomReleaseResource
import com.tencent.devops.store.api.atom.UserAtomResource
import com.tencent.devops.store.api.atom.UserMarketAtomResource
import com.tencent.devops.store.pojo.atom.AtomBaseInfoUpdateRequest
import com.tencent.devops.store.pojo.atom.AtomOfflineReq
import com.tencent.devops.store.pojo.atom.AtomVersion
import com.tencent.devops.store.pojo.atom.AtomVersionListItem
import com.tencent.devops.store.pojo.atom.MarketAtomUpdateRequest
import com.tencent.devops.store.pojo.common.publication.StoreProcessInfo
import com.tencent.devops.store.pojo.common.version.StoreShowVersionInfo
import org.springframework.beans.factory.annotation.Autowired

@Suppress("TooManyFunctions")
@RestResource
class ApigwStoreDeskAtomResourceV4Impl @Autowired constructor(
    private val client: Client
) : ApigwStoreDeskAtomResourceV4 {

    override fun getAtomById(
        appCode: String?,
        apigwType: String?,
        userId: String,
        atomId: String
    ): Result<AtomVersion?> {
        return client.get(UserMarketAtomResource::class).getAtomById(
            userId = userId,
            atomId = atomId,
            serviceScope = null
        )
    }

    override fun listAtomVersions(
        appCode: String?,
        apigwType: String?,
        userId: String,
        atomCode: String,
        page: Int,
        pageSize: Int
    ): Result<Page<AtomVersionListItem>> {
        return client.get(UserMarketAtomResource::class).getAtomVersionsByCode(
            userId = userId,
            atomCode = atomCode,
            page = page,
            pageSize = pageSize
        )
    }

    override fun releaseAtom(
        appCode: String?,
        apigwType: String?,
        userId: String,
        projectCode: String,
        marketAtomUpdateRequest: MarketAtomUpdateRequest
    ): Result<String?> {
        return client.get(UserAtomReleaseResource::class).updateMarketAtom(
            userId = userId,
            projectCode = projectCode,
            marketAtomUpdateRequest = marketAtomUpdateRequest
        )
    }

    override fun getAtomProcess(
        appCode: String?,
        apigwType: String?,
        userId: String,
        atomId: String
    ): Result<StoreProcessInfo> {
        return client.get(UserAtomReleaseResource::class).getProcessInfo(userId = userId, atomId = atomId)
    }

    override fun cancelAtomRelease(
        appCode: String?,
        apigwType: String?,
        userId: String,
        atomId: String
    ): Result<Boolean> {
        return client.get(UserAtomReleaseResource::class).cancelRelease(userId = userId, atomId = atomId)
    }

    override fun passAtomTest(
        appCode: String?,
        apigwType: String?,
        userId: String,
        atomId: String
    ): Result<Boolean> {
        return client.get(UserAtomReleaseResource::class).passTest(userId = userId, atomId = atomId)
    }

    override fun endAtomBranchTest(
        appCode: String?,
        apigwType: String?,
        userId: String,
        atomId: String
    ): Result<Boolean> {
        return client.get(UserAtomReleaseResource::class).endBranchVersionTest(userId = userId, atomId = atomId)
    }

    override fun checkAtomCanAddMainVersion(
        appCode: String?,
        apigwType: String?,
        userId: String,
        atomCode: String
    ): Result<Boolean> {
        return client.get(UserAtomReleaseResource::class).checkCanAddMainVersion(
            userId = userId,
            atomCode = atomCode
        )
    }

    override fun offlineAtom(
        appCode: String?,
        apigwType: String?,
        userId: String,
        atomCode: String,
        atomOfflineReq: AtomOfflineReq
    ): Result<Boolean> {
        return client.get(UserAtomReleaseResource::class).offlineAtom(
            userId = userId,
            atomCode = atomCode,
            atomOfflineReq = atomOfflineReq
        )
    }

    override fun deleteAtom(
        appCode: String?,
        apigwType: String?,
        userId: String,
        atomCode: String
    ): Result<Boolean> {
        return client.get(UserMarketAtomResource::class).deleteAtom(userId = userId, atomCode = atomCode)
    }

    override fun updateAtomBaseInfo(
        appCode: String?,
        apigwType: String?,
        userId: String,
        atomCode: String,
        atomBaseInfoUpdateRequest: AtomBaseInfoUpdateRequest
    ): Result<Boolean> {
        return client.get(UserAtomResource::class).updateAtomBaseInfo(
            userId = userId,
            atomCode = atomCode,
            atomBaseInfoUpdateRequest = atomBaseInfoUpdateRequest
        )
    }

    override fun getAtomShowVersionInfo(
        appCode: String?,
        apigwType: String?,
        userId: String,
        atomCode: String
    ): Result<StoreShowVersionInfo> {
        return client.get(UserMarketAtomResource::class).getAtomShowVersionInfo(userId = userId, atomCode = atomCode)
    }
}
