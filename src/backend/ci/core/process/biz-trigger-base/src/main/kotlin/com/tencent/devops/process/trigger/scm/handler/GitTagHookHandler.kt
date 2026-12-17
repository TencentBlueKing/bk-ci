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

package com.tencent.devops.process.trigger.scm.handler

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_TAG_DELETE_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_TAG_PUSH_EVENT_DESC
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_TAG_CREATE_FROM
import com.tencent.devops.common.webhook.pojo.code.WebHookParams
import com.tencent.devops.common.webhook.service.code.filter.WebhookFilterResponse
import com.tencent.devops.common.webhook.service.code.pojo.WebhookMatchResult
import com.tencent.devops.process.trigger.scm.condition.ActionCondition
import com.tencent.devops.process.trigger.scm.condition.ActionFilterType
import com.tencent.devops.process.trigger.scm.condition.BranchCondition
import com.tencent.devops.process.trigger.scm.condition.BranchFilterType
import com.tencent.devops.process.trigger.scm.condition.UserCondition
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionChain
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionContext
import com.tencent.devops.process.trigger.scm.condition.WebhookFactParam
import com.tencent.devops.scm.api.enums.EventAction
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.api.pojo.webhook.git.GitTagHook
import org.springframework.stereotype.Service

/**
 * git tag事件处理器
 */
@Service
class GitTagHookHandler : ScmHookHandler {
    override fun support(webhook: Webhook): Boolean {
        return webhook is GitTagHook
    }

    override fun getEventDesc(webhook: Webhook): I18Variable {
        return with(webhook as GitTagHook) {
            I18Variable(
                code = if (action == EventAction.DELETE) {
                    GIT_TAG_DELETE_EVENT_DESC
                } else {
                    GIT_TAG_PUSH_EVENT_DESC
                },
                params = listOf("$createFrom", ref.linkUrl, ref.name, userName)
            )
        }
    }

    override fun getEventSubject(webhook: Webhook): String? {
        return (webhook as GitTagHook).ref.name
    }

    override fun evaluate(
        projectId: String,
        pipelineId: String,
        webHookParams: WebHookParams,
        webhook: Webhook
    ): WebhookMatchResult {
        val factParam = with(webhook as GitTagHook) {
            WebhookFactParam(
                userId = userName,
                eventType = eventType,
                action = action.value,
                branch = ref.name,
                sourceBranch = webhook.extras[BK_REPO_GIT_WEBHOOK_TAG_CREATE_FROM]?.toString() ?: "",
                changes = listOf()
            )
        }
        val context = WebhookConditionContext(
            projectId = projectId,
            pipelineId = pipelineId,
            webhookParams = webHookParams,
            factParam = factParam,
            response = WebhookFilterResponse()
        )
        val conditions = listOf(
            ActionCondition(ActionFilterType.TAG),
            BranchCondition(BranchFilterType.TAG_NAME),
            BranchCondition(BranchFilterType.TAG_CREATE_FROM),
            UserCondition()
        )
        return WebhookConditionChain(conditions).match(context)
    }
}
