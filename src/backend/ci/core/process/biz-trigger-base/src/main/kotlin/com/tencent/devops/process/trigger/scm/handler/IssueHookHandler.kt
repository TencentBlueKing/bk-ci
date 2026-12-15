package com.tencent.devops.process.trigger.scm.handler

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_ISSUE_CLOSED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_ISSUE_OPENED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_ISSUE_REOPENED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_ISSUE_UPDATED_EVENT_DESC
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

    override fun evaluate(
        projectId: String,
        pipelineId: String,
        webHookParams: WebHookParams,
        webhook: Webhook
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
