package com.tencent.devops.process.trigger.scm.handler

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_NOTE_EVENT_DESC
import com.tencent.devops.common.webhook.pojo.code.WebHookParams
import com.tencent.devops.common.webhook.service.code.filter.WebhookFilterResponse
import com.tencent.devops.common.webhook.service.code.pojo.WebhookMatchResult
import com.tencent.devops.process.trigger.scm.condition.ActionCondition
import com.tencent.devops.process.trigger.scm.condition.ActionFilterType
import com.tencent.devops.process.trigger.scm.condition.RegexCondition
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionChain
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionContext
import com.tencent.devops.process.trigger.scm.condition.WebhookFactParam
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.api.pojo.webhook.git.AbstractCommentHook
import org.springframework.stereotype.Service

@Service
class NoteHookHandler : ScmHookHandler {
    override fun support(webhook: Webhook): Boolean {
        return webhook is AbstractCommentHook
    }

    override fun getEventDesc(webhook: Webhook): I18Variable {
        return with(webhook as AbstractCommentHook) {
            I18Variable(
                code = GIT_NOTE_EVENT_DESC,
                params = listOf(comment.link, comment.id.toString(), userName)
            )
        }
    }

    override fun getEventSubject(webhook: Webhook): String? {
        return (webhook as AbstractCommentHook).comment.id.toString()
    }

    override fun evaluate(
        projectId: String,
        pipelineId: String,
        webHookParams: WebHookParams,
        webhook: Webhook
    ): WebhookMatchResult {
        val factParam = with(webhook as AbstractCommentHook) {
            WebhookFactParam(
                userId = userName,
                eventType = eventType,
                action = webhook.comment.type,
                comment = webhook.comment.body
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
            ActionCondition(ActionFilterType.Note),
            RegexCondition()
        )
        return WebhookConditionChain(conditions).match(context)
    }
}
