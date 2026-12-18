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
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_ACTION
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_BEFORE_SHA
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_BEFORE_SHA_SHORT
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_COMMIT_AUTHOR
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_COMMIT_MESSAGE
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REF
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_GROUP
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_ID
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_NAME
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_SHA
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_SHA_SHORT
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_PUSH_CREATE_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_PUSH_DELETE_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_PUSH_EVENT_DESC
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_COMMIT_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_PUSH_AFTER_COMMIT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_PUSH_BEFORE_COMMIT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_PUSH_PROJECT_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_PUSH_TOTAL_COMMIT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_PUSH_USERNAME
import com.tencent.devops.common.webhook.pojo.code.CI_BRANCH
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_REPO_NAME
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_START_WEBHOOK_USER_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_BRANCH
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_COMMIT_MESSAGE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_EVENT_TYPE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_REVISION
import com.tencent.devops.common.webhook.pojo.code.WebHookParams
import com.tencent.devops.common.webhook.service.code.GitScmService
import com.tencent.devops.common.webhook.service.code.filter.WebhookFilterResponse
import com.tencent.devops.common.webhook.service.code.pojo.WebhookMatchResult
import com.tencent.devops.process.trigger.PipelineTriggerEventService
import com.tencent.devops.process.trigger.scm.condition.ActionCondition
import com.tencent.devops.process.trigger.scm.condition.ActionFilterType
import com.tencent.devops.process.trigger.scm.condition.BranchCondition
import com.tencent.devops.process.trigger.scm.condition.BranchFilterType
import com.tencent.devops.process.trigger.scm.condition.KeyWordType
import com.tencent.devops.process.trigger.scm.condition.KeywordCondition
import com.tencent.devops.process.trigger.scm.condition.PathCondition
import com.tencent.devops.process.trigger.scm.condition.ThirdCondition
import com.tencent.devops.process.trigger.scm.condition.UserCondition
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionChain
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionContext
import com.tencent.devops.process.trigger.scm.condition.WebhookFactParam
import com.tencent.devops.scm.api.enums.EventAction
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.api.pojo.webhook.git.GitPushHook
import com.tencent.devops.scm.api.util.GitUtils
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

/**
 * git push事件处理器
 */
@Service
class GitPushHookHandler @Autowired constructor (
    private val client: Client,
    private val gitScmService: GitScmService,
    private val pipelineTriggerEventService: PipelineTriggerEventService,
    // stream没有这个配置
    @Autowired(required = false)
    private val callbackCircuitBreakerRegistry: CircuitBreakerRegistry? = null
) : ScmHookHandler {
    override fun support(webhook: Webhook): Boolean {
        return webhook is GitPushHook
    }

    override fun getEventDesc(webhook: Webhook): I18Variable {
        return with(webhook as GitPushHook) {
            I18Variable(
                code = when (action) {
                    EventAction.NEW_BRANCH -> GIT_PUSH_CREATE_EVENT_DESC
                    EventAction.DELETE -> GIT_PUSH_DELETE_EVENT_DESC
                    else -> GIT_PUSH_EVENT_DESC
                },
                params = listOf(
                    GitUtils.trimRef(ref),
                    link,
                    commit?.sha?.let { GitUtils.getShortSha(it) } ?: "",
                    userName
                )
            )
        }
    }

    override fun getEventSubject(webhook: Webhook): String? {
        return (webhook as GitPushHook).commit?.sha
    }

    override fun outputs(webhook: Webhook): Map<String, Any> {
        val outputs = mutableMapOf<String, Any>()
        with(webhook as GitPushHook) {
            outputs[PIPELINE_REPO_NAME] = repo.fullName
            outputs[PIPELINE_START_WEBHOOK_USER_ID] = sender.username
            outputs[PIPELINE_WEBHOOK_EVENT_TYPE] = eventType
            outputs[PIPELINE_WEBHOOK_BRANCH] = ref

            outputs[BK_REPO_GIT_WEBHOOK_PUSH_USERNAME] = sender.username
            outputs[BK_REPO_GIT_WEBHOOK_PUSH_BEFORE_COMMIT] = before
            outputs[BK_REPO_GIT_WEBHOOK_PUSH_AFTER_COMMIT] = after
            outputs[BK_REPO_GIT_WEBHOOK_PUSH_TOTAL_COMMIT] = totalCommitsCount
            outputs[BK_REPO_GIT_WEBHOOK_PUSH_PROJECT_ID] = repo.id
            outputs[BK_REPO_GIT_WEBHOOK_BRANCH] = ref

            outputs[PIPELINE_GIT_REPO_ID] = repo.id
            outputs[PIPELINE_GIT_REPO] = repo.fullName
            outputs[PIPELINE_GIT_REPO_NAME] = repo.name
            outputs[PIPELINE_GIT_REPO_GROUP] = repo.group
            outputs[PIPELINE_GIT_REPO_URL] = repo.httpUrl
            outputs[PIPELINE_GIT_REF] = "refs/heads/$ref"
            outputs[CI_BRANCH] = ref
            outputs[PIPELINE_GIT_EVENT] = if (action == EventAction.DELETE) "delete" else "push"

            commit?.let {
                outputs[BK_REPO_GIT_WEBHOOK_COMMIT_ID] = it.sha
                outputs[PIPELINE_WEBHOOK_REVISION] = it.sha
                outputs[PIPELINE_WEBHOOK_COMMIT_MESSAGE] = it.message
                outputs[PIPELINE_GIT_EVENT_URL] = it.link
                outputs[PIPELINE_GIT_COMMIT_MESSAGE] = it.message
                outputs[PIPELINE_GIT_SHA_SHORT] = GitUtils.getShortSha(it.sha)
                outputs[PIPELINE_GIT_SHA] = it.sha
            }
            outputs[PIPELINE_GIT_COMMIT_AUTHOR] = commits.firstOrNull { it.sha == after }?.author?.name ?: ""
            outputs[PIPELINE_GIT_BEFORE_SHA] = before
            outputs[PIPELINE_GIT_BEFORE_SHA_SHORT] = GitUtils.getShortSha(before)
            outputs[PIPELINE_GIT_ACTION] = action.value
            if (outputCommitIndexVar) {
                outputs.putAll(GitUtils.getOutputCommitIndexVar(commits))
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
    ): WebhookMatchResult =
        evaluate(projectId, pipelineId, webHookParams, webhook, eventId, ScmHookMatchContext())

    override fun evaluate(
        projectId: String,
        pipelineId: String,
        webHookParams: WebHookParams,
        webhook: Webhook,
        eventId: Long?,
        matchContext: ScmHookMatchContext
    ): WebhookMatchResult {
        val factParam = with(webhook as GitPushHook) {
            WebhookFactParam(
                userId = userName,
                eventType = eventType,
                action = action.value,
                branch = ref,
                changes = ScmHookHandlerUtils.getChangeFiles(changes),
                lastCommitMsg = commit?.message ?: ""
            )
        }
        val context = WebhookConditionContext(
            projectId = projectId,
            pipelineId = pipelineId,
            webhookParams = webHookParams,
            factParam = factParam,
            response = WebhookFilterResponse(),
            eventId = eventId
        )
        val conditions = listOf(
            KeywordCondition(KeyWordType.SKIP_CI),
            ActionCondition(ActionFilterType.PUSH),
            BranchCondition(BranchFilterType.BRANCH),
            UserCondition(),
            PathCondition(
                largePushEnabled = webHookParams.skipPathsOnLimit,
                lineStatusProvider = matchContext.lineStatusProvider
            ),
            ThirdCondition(client, gitScmService, pipelineTriggerEventService, callbackCircuitBreakerRegistry)
        )
        return WebhookConditionChain(conditions).match(context)
    }
}
