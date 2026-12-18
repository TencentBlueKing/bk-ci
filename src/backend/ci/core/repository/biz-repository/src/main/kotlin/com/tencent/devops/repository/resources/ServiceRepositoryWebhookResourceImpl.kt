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

package com.tencent.devops.repository.resources

import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.repository.api.ServiceRepositoryWebhookResource
import com.tencent.devops.repository.pojo.RepositoryWebhookRequest
import com.tencent.devops.repository.pojo.webhook.WebhookData
import com.tencent.devops.repository.pojo.webhook.WebhookDeltaResult
import com.tencent.devops.repository.pojo.webhook.WebhookParseRequest
import com.tencent.devops.repository.service.RepositoryWebhookSecretService
import com.tencent.devops.repository.service.RepositoryWebhookService
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.api.pojo.webhook.WebhookDeltaRequest
import org.springframework.beans.factory.annotation.Autowired

@Suppress("ALL")
@RestResource
class ServiceRepositoryWebhookResourceImpl @Autowired constructor(
    private val secretService: RepositoryWebhookSecretService,
    private val repositoryWebhookService: RepositoryWebhookService
) : ServiceRepositoryWebhookResource {

    override fun getWebhookSecret(scmCode: String, providerCode: String, externalId: String): Result<String?> {
        return Result(secretService.getSecret(scmCode, providerCode, externalId))
    }

    override fun webhookParse(
        scmCode: String,
        request: WebhookParseRequest
    ): Result<WebhookData?> {
        return Result(repositoryWebhookService.webhookParse(scmCode = scmCode, request = request))
    }

    override fun webhookParseByRepo(
        scmCode: String,
        projectId: String,
        repoHashId: String,
        request: WebhookParseRequest
    ): Result<Webhook?> {
        return Result(
            repositoryWebhookService.webhookParseByRepo(
                scmCode = scmCode,
                projectId = projectId,
                repoHashId = repoHashId,
                request = request
            )
        )
    }

    override fun saveWebhookRequest(repositoryWebhookRequest: RepositoryWebhookRequest): Result<Boolean> {
        repositoryWebhookService.saveWebhookRequest(repositoryWebhookRequest)
        return Result(true)
    }

    override fun getWebhookRequest(requestId: String): Result<RepositoryWebhookRequest?> {
        return Result(repositoryWebhookService.getWebhookRequest(requestId = requestId))
    }

    override fun webhookDelta(
        projectId: String,
        repoHashId: String,
        request: WebhookDeltaRequest
    ): Result<WebhookDeltaResult> {
        return Result(
            repositoryWebhookService.webhookDelta(
                projectId = projectId,
                repoHashId = repoHashId,
                request = request
            )
        )
    }

    override fun webhookVerify(
        projectId: String,
        repoHashId: String,
        request: WebhookDeltaRequest
    ): Result<WebhookDeltaResult> {
        return Result(
            repositoryWebhookService.webhookVerify(
                projectId = projectId,
                repoHashId = repoHashId,
                request = request
            )
        )
    }
}
