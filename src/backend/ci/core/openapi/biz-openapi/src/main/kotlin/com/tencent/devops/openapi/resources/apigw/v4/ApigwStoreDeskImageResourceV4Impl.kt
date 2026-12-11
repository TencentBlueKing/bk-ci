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
import com.tencent.devops.openapi.api.apigw.v4.ApigwStoreDeskImageResourceV4
import com.tencent.devops.store.api.image.UserImageReleaseResource
import com.tencent.devops.store.api.image.UserMarketImageResource
import com.tencent.devops.store.pojo.common.publication.StoreProcessInfo
import com.tencent.devops.store.pojo.common.version.StoreShowVersionInfo
import com.tencent.devops.store.pojo.image.request.ImageBaseInfoUpdateRequest
import com.tencent.devops.store.pojo.image.request.MarketImageRelRequest
import com.tencent.devops.store.pojo.image.request.MarketImageUpdateRequest
import com.tencent.devops.store.pojo.image.request.OfflineMarketImageReq
import com.tencent.devops.store.pojo.image.response.ImageDetail
import com.tencent.devops.store.pojo.image.response.MyImage
import org.springframework.beans.factory.annotation.Autowired

@Suppress("TooManyFunctions")
@RestResource
class ApigwStoreDeskImageResourceV4Impl @Autowired constructor(
    private val client: Client
) : ApigwStoreDeskImageResourceV4 {

    override fun listMyImages(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageName: String?,
        page: Int?,
        pageSize: Int?
    ): Result<Page<MyImage>> {
        return client.get(UserMarketImageResource::class).getMyImageList(
            userId = userId,
            imageName = imageName,
            page = page,
            pageSize = pageSize
        )
    }

    override fun getImageDetail(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageCode: String
    ): Result<ImageDetail> {
        return client.get(UserMarketImageResource::class).getImageDetailByCode(
            userId = userId,
            imageCode = imageCode
        )
    }

    override fun listImageVersions(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageCode: String,
        page: Int?,
        pageSize: Int?
    ): Result<Page<ImageDetail>> {
        return client.get(UserMarketImageResource::class).getImageVersionListByCode(
            userId = userId,
            imageCode = imageCode,
            page = page,
            pageSize = pageSize
        )
    }

    override fun relateImage(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageCode: String,
        marketImageRelRequest: MarketImageRelRequest
    ): Result<String> {
        return client.get(UserImageReleaseResource::class).addMarketImage(
            userId = userId,
            imageCode = imageCode,
            marketImageRelRequest = marketImageRelRequest
        )
    }

    override fun releaseImage(
        appCode: String?,
        apigwType: String?,
        userId: String,
        marketImageUpdateRequest: MarketImageUpdateRequest
    ): Result<String?> {
        return client.get(UserImageReleaseResource::class).updateMarketImage(
            userId = userId,
            marketImageUpdateRequest = marketImageUpdateRequest
        )
    }

    override fun getImageProcess(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageId: String
    ): Result<StoreProcessInfo> {
        return client.get(UserImageReleaseResource::class).getProcessInfo(userId = userId, imageId = imageId)
    }

    override fun cancelImageRelease(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageId: String
    ): Result<Boolean> {
        return client.get(UserImageReleaseResource::class).cancelRelease(userId = userId, imageId = imageId)
    }

    override fun recheckImage(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageId: String
    ): Result<Boolean> {
        return client.get(UserImageReleaseResource::class).recheck(userId = userId, imageId = imageId)
    }

    override fun passImageTest(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageId: String
    ): Result<Boolean> {
        return client.get(UserImageReleaseResource::class).passTest(userId = userId, imageId = imageId)
    }

    override fun offlineImage(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageCode: String,
        offlineMarketImageReq: OfflineMarketImageReq
    ): Result<Boolean> {
        return client.get(UserImageReleaseResource::class).offlineMarketImage(
            userId = userId,
            imageCode = imageCode,
            offlineMarketImageReq = offlineMarketImageReq
        )
    }

    override fun deleteImage(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageCode: String
    ): Result<Boolean> {
        return client.get(UserMarketImageResource::class).delete(userId = userId, imageCode = imageCode)
    }

    override fun updateImageBaseInfo(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageCode: String,
        imageBaseInfoUpdateRequest: ImageBaseInfoUpdateRequest
    ): Result<Boolean> {
        return client.get(UserMarketImageResource::class).updateImageBaseInfo(
            userId = userId,
            imageCode = imageCode,
            imageBaseInfoUpdateRequest = imageBaseInfoUpdateRequest
        )
    }

    override fun getImageShowVersionInfo(
        appCode: String?,
        apigwType: String?,
        userId: String,
        imageCode: String
    ): Result<StoreShowVersionInfo> {
        return client.get(UserImageReleaseResource::class).getImageShowVersionInfo(
            userId = userId,
            imageCode = imageCode
        )
    }
}
