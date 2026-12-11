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
import com.tencent.devops.openapi.api.apigw.v4.ApigwStoreDeskTemplateResourceV4
import com.tencent.devops.store.api.template.UserTemplateReleaseResource
import com.tencent.devops.store.api.template.UserTemplateResource
import com.tencent.devops.store.pojo.common.publication.StoreProcessInfo
import com.tencent.devops.store.pojo.template.MarketTemplateRelRequest
import com.tencent.devops.store.pojo.template.MarketTemplateReleaseReq
import com.tencent.devops.store.pojo.template.MarketTemplateUpdateV2Request
import com.tencent.devops.store.pojo.template.MyTemplateItemResponse
import com.tencent.devops.store.pojo.template.PublishStrategyUpdateReq
import com.tencent.devops.store.pojo.template.TemplateDetail
import com.tencent.devops.store.pojo.template.TemplateOfflineReq
import com.tencent.devops.store.pojo.template.TemplatePublishedVersionInfo
import com.tencent.devops.store.pojo.template.enums.TemplateStatusEnum
import org.springframework.beans.factory.annotation.Autowired

@RestResource
class ApigwStoreDeskTemplateResourceV4Impl @Autowired constructor(
    private val client: Client
) : ApigwStoreDeskTemplateResourceV4 {

    override fun listMyTemplates(
        appCode: String?,
        apigwType: String?,
        userId: String,
        templateName: String?,
        projectName: String?,
        status: TemplateStatusEnum?,
        modifier: String?,
        description: String?,
        page: Int,
        pageSize: Int
    ): Result<Page<MyTemplateItemResponse>> {
        return client.get(UserTemplateResource::class).getMyTemplatesNew(
            userId = userId,
            templateName = templateName,
            projectName = projectName,
            status = status,
            modifier = modifier,
            description = description,
            page = page,
            pageSize = pageSize
        )
    }

    override fun getTemplateDetail(
        appCode: String?,
        apigwType: String?,
        userId: String,
        templateCode: String
    ): Result<TemplateDetail?> {
        return client.get(UserTemplateResource::class).getTemplateDetailByCode(
            userId = userId,
            templateCode = templateCode
        )
    }

    override fun relateTemplate(
        appCode: String?,
        apigwType: String?,
        userId: String,
        templateCode: String,
        marketTemplateRelRequest: MarketTemplateRelRequest
    ): Result<Boolean> {
        return client.get(UserTemplateReleaseResource::class).addMarketTemplate(
            userId = userId,
            templateCode = templateCode,
            marketTemplateRelRequest = marketTemplateRelRequest
        )
    }

    override fun releaseTemplate(
        appCode: String?,
        apigwType: String?,
        userId: String,
        request: MarketTemplateUpdateV2Request
    ): Result<String> {
        return client.get(UserTemplateReleaseResource::class).releaseMarketTemplate(
            userId = userId,
            request = request
        )
    }

    override fun releaseTemplateVersions(
        appCode: String?,
        apigwType: String?,
        userId: String,
        request: MarketTemplateReleaseReq
    ): Result<Boolean> {
        return client.get(UserTemplateReleaseResource::class).releaseMarketTemplateVersions(
            userId = userId,
            request = request
        )
    }

    override fun getTemplateProcess(
        appCode: String?,
        apigwType: String?,
        userId: String,
        templateCode: String
    ): Result<StoreProcessInfo> {
        return client.get(UserTemplateReleaseResource::class).getProcessInfoByCode(
            userId = userId,
            templateCode = templateCode
        )
    }

    override fun cancelTemplateRelease(
        appCode: String?,
        apigwType: String?,
        userId: String,
        templateCode: String
    ): Result<Boolean> {
        return client.get(UserTemplateReleaseResource::class).cancelReleaseByCode(
            userId = userId,
            templateCode = templateCode
        )
    }

    override fun offlineTemplate(
        appCode: String?,
        apigwType: String?,
        userId: String,
        templateCode: String,
        request: TemplateOfflineReq
    ): Result<Boolean> {
        return client.get(UserTemplateReleaseResource::class).offlineTemplateV2(
            userId = userId,
            templateCode = templateCode,
            request = request
        )
    }

    override fun deleteTemplate(
        appCode: String?,
        apigwType: String?,
        userId: String,
        templateCode: String
    ): Result<Boolean> {
        return client.get(UserTemplateResource::class).delete(userId = userId, templateCode = templateCode)
    }

    override fun updateTemplatePublishStrategy(
        appCode: String?,
        apigwType: String?,
        userId: String,
        templateCode: String,
        strategy: PublishStrategyUpdateReq
    ): Result<Boolean> {
        return client.get(UserTemplateResource::class).updatePublishStrategy(
            userId = userId,
            templateCode = templateCode,
            strategy = strategy
        )
    }

    override fun listTemplatePublishedHistory(
        appCode: String?,
        apigwType: String?,
        userId: String,
        templateCode: String,
        page: Int,
        pageSize: Int
    ): Result<Page<TemplatePublishedVersionInfo>> {
        return client.get(UserTemplateResource::class).listPublishedHistory(
            userId = userId,
            templateCode = templateCode,
            page = page,
            pageSize = pageSize
        )
    }
}
