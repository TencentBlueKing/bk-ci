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
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_ACTION
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REF
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_GROUP
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_ID
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_NAME
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_SHA
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_TAG_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_TAG_DELETE_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_TAG_PUSH_EVENT_DESC
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_COMMIT_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_TAG_CREATE_FROM
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_TAG_NAME
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_TAG_USERNAME
import com.tencent.devops.common.webhook.pojo.code.CI_BRANCH
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_REPO_NAME
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_START_WEBHOOK_USER_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_BRANCH
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_COMMIT_MESSAGE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_EVENT_TYPE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_REVISION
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
import org.apache.commons.lang3.StringUtils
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

    override fun outputs(webhook: Webhook): Map<String, Any> {
        val outputs = mutableMapOf<String, Any>()
        with(webhook as GitTagHook) {
            // 删除标签时没有提交点, 与历史逻辑保持一致输出空值
            val tagVersion = if (action == EventAction.DELETE) "" else commit?.sha ?: ""
            outputs[PIPELINE_WEBHOOK_REVISION] = tagVersion
            outputs[PIPELINE_REPO_NAME] = repo.fullName
            outputs[PIPELINE_WEBHOOK_EVENT_TYPE] = eventType
            outputs[PIPELINE_WEBHOOK_COMMIT_MESSAGE] = ref.name
            outputs[PIPELINE_WEBHOOK_BRANCH] = ref.name

            outputs[BK_REPO_GIT_WEBHOOK_TAG_NAME] = ref.name
            outputs[BK_REPO_GIT_WEBHOOK_TAG_USERNAME] = sender.name
            // 提供者扩展变量中有创建来源时会覆盖
            outputs[BK_REPO_GIT_WEBHOOK_TAG_CREATE_FROM] = ""
            outputs[BK_REPO_GIT_WEBHOOK_BRANCH] = ref.name
            outputs[BK_REPO_GIT_WEBHOOK_COMMIT_ID] = tagVersion

            outputs[PIPELINE_GIT_REPO_ID] = repo.id
            outputs[PIPELINE_GIT_REPO_URL] = repo.httpUrl
            outputs[PIPELINE_GIT_REPO] = repo.fullName
            outputs[PIPELINE_GIT_REPO_NAME] = repo.name
            outputs[PIPELINE_GIT_REPO_GROUP] = repo.group
            outputs[PIPELINE_GIT_REF] = "refs/tags/${ref.name}"
            outputs[PIPELINE_GIT_SHA] = tagVersion
            outputs[CI_BRANCH] = ref.name
            outputs[PIPELINE_GIT_EVENT] = if (action == EventAction.DELETE) "delete" else "tag_push"
            outputs[PIPELINE_GIT_EVENT_URL] = ref.linkUrl
            outputs[PIPELINE_GIT_ACTION] = action.value
            // 与历史逻辑保持一致, tag事件触发人取的是sender.name
            outputs[PIPELINE_START_WEBHOOK_USER_ID] = sender.name
            description?.takeIf { it.isNotEmpty() }?.let {
                outputs[PIPELINE_GIT_TAG_DESC] = StringUtils.substring(it, 0, ScmHookHandlerUtils.TAG_DESC_MAX_LENGTH)
            }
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
