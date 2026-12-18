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
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.SVN_COMMIT_EVENT_DESC
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_SVN_WEBHOOK_COMMIT_TIME
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_SVN_WEBHOOK_REVERSION
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_SVN_WEBHOOK_USERNAME
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_COMMIT_MESSAGE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_EVENT_TYPE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_REVISION
import com.tencent.devops.common.webhook.pojo.code.WebHookParams
import com.tencent.devops.common.webhook.service.code.filter.WebhookFilterResponse
import com.tencent.devops.common.webhook.service.code.pojo.WebhookMatchResult
import com.tencent.devops.process.trigger.scm.condition.PathCondition
import com.tencent.devops.process.trigger.scm.condition.PathType
import com.tencent.devops.process.trigger.scm.condition.UserCondition
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionChain
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionContext
import com.tencent.devops.process.trigger.scm.condition.WebhookFactParam
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.api.pojo.webhook.svn.PostCommitHook
import org.springframework.stereotype.Service

/**
 * svn post commit事件处理器
 */
@Service
class SvnPostCommitHookHandler : ScmHookHandler {
    override fun support(webhook: Webhook): Boolean {
        return webhook is PostCommitHook
    }

    override fun getEventDesc(webhook: Webhook): I18Variable {
        return with(webhook as PostCommitHook) {
            I18Variable(
                code = SVN_COMMIT_EVENT_DESC,
                params = listOf(revision.toString(), sender.name)
            )
        }
    }

    override fun getEventSubject(webhook: Webhook): String? {
        return (webhook as PostCommitHook).revision.toString()
    }

    override fun outputs(webhook: Webhook): Map<String, Any> {
        val outputs = mutableMapOf<String, Any>()
        with(webhook as PostCommitHook) {
            outputs[BK_REPO_SVN_WEBHOOK_REVERSION] = revision
            outputs[BK_REPO_SVN_WEBHOOK_USERNAME] = sender.name
            outputs[BK_REPO_SVN_WEBHOOK_COMMIT_TIME] = commitTime
            outputs[PIPELINE_WEBHOOK_COMMIT_MESSAGE] = message
            outputs[PIPELINE_WEBHOOK_REVISION] = revision
            outputs[PIPELINE_WEBHOOK_EVENT_TYPE] = eventType
        }
        return outputs
    }

    override fun evaluate(
        projectId: String,
        pipelineId: String,
        webHookParams: WebHookParams,
        webhook: Webhook,
        eventId: Long?
    ): WebhookMatchResult {
        val factParam = with(webhook as PostCommitHook) {
            WebhookFactParam(
                userId = userName,
                eventType = eventType,
                changes = ScmHookHandlerUtils.getChangeFiles(changes)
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
            UserCondition(),
            PathCondition(PathType.SVN)
        )
        return WebhookConditionChain(conditions).match(context)
    }
}
