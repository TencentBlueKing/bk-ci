package com.tencent.devops.process.trigger.scm.handler

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_ACTION
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_COMMIT_MESSAGE
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_GROUP
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_ID
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_NAME
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_URL
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_ISSUE_CLOSED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_ISSUE_OPENED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_ISSUE_REOPENED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_ISSUE_UPDATED_EVENT_DESC
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_ACTION
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_DESCRIPTION
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_IID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_MILESTONE_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_OWNER
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_TITLE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_URL
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_REPO_NAME
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_START_WEBHOOK_USER_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_COMMIT_MESSAGE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_EVENT_TYPE
import com.tencent.devops.common.webhook.pojo.code.WebHookParams
import com.tencent.devops.common.webhook.service.code.filter.WebhookFilterResponse
import com.tencent.devops.common.webhook.service.code.pojo.WebhookMatchResult
import com.tencent.devops.process.trigger.scm.condition.ActionCondition
import com.tencent.devops.process.trigger.scm.condition.ActionFilterType
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionChain
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionContext
import com.tencent.devops.process.trigger.scm.condition.WebhookFactParam
import com.tencent.devops.scm.api.enums.EventAction
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.api.pojo.webhook.git.IssueHook
import org.springframework.stereotype.Service

@Service
class IssueHookHandler : ScmHookHandler {
    override fun support(webhook: Webhook): Boolean {
        return webhook is IssueHook
    }

    override fun getEventDesc(webhook: Webhook): I18Variable {
        return with(webhook as IssueHook) {
            I18Variable(
                code = when (action) {
                    EventAction.CREATE -> GIT_ISSUE_OPENED_EVENT_DESC
                    EventAction.CLOSE -> GIT_ISSUE_CLOSED_EVENT_DESC
                    EventAction.UPDATE -> GIT_ISSUE_UPDATED_EVENT_DESC
                    EventAction.REOPEN -> GIT_ISSUE_REOPENED_EVENT_DESC
                    else -> ""
                },
                params = listOf(issue.link, issue.number.toString(), userName)
            )
        }
    }

    override fun getEventSubject(webhook: Webhook): String? {
        return (webhook as IssueHook).issue.number.toString()
    }

    override fun outputs(webhook: Webhook): Map<String, Any> {
        val outputs = mutableMapOf<String, Any>()
        with(webhook as IssueHook) {
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_TITLE] = issue.title
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_ID] = issue.id.toString()
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_IID] = issue.number.toString()
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_DESCRIPTION] = issue.body ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_OWNER] = issue.author.name
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_URL] = issue.link
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_ACTION] = action.value
            outputs[PIPELINE_WEBHOOK_EVENT_TYPE] = eventType

            outputs[PIPELINE_GIT_COMMIT_MESSAGE] = issue.title
            outputs[PIPELINE_GIT_REPO_URL] = repo.httpUrl
            outputs[PIPELINE_GIT_REPO] = repo.fullName
            outputs[PIPELINE_GIT_REPO_NAME] = repo.name
            outputs[PIPELINE_GIT_REPO_GROUP] = repo.group
            outputs[PIPELINE_GIT_EVENT_URL] = issue.link
            outputs[PIPELINE_GIT_ACTION] = action.value
            outputs[PIPELINE_WEBHOOK_COMMIT_MESSAGE] = issue.title
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_MILESTONE_ID] = issue.milestoneId ?: ""
            outputs[PIPELINE_REPO_NAME] = repo.fullName
            outputs[PIPELINE_GIT_REPO_ID] = repo.id
            outputs[PIPELINE_START_WEBHOOK_USER_ID] = sender.username
            outputs[PIPELINE_GIT_EVENT] = "issue"
            outputs.putAll(
                ScmHookHandlerUtils.defaultBranchOutputs(
                    defaultBranch = repo.defaultBranch,
                    commit = defaultBranchCommit,
                    withCommitMessage = false
                )
            )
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
        val factParam = with(webhook as IssueHook) {
            WebhookFactParam(
                userId = userName,
                eventType = eventType,
                action = action.value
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
            ActionCondition(ActionFilterType.ISSUE)
        )
        return WebhookConditionChain(conditions).match(context)
    }
}
