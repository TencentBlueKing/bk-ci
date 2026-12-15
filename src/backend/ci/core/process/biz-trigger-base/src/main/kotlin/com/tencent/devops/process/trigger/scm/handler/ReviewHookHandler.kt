package com.tencent.devops.process.trigger.scm.handler

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_REVIEW_APPROVED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_REVIEW_APPROVING_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_REVIEW_CHANGE_DENIED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_REVIEW_CHANGE_REQUIRED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_REVIEW_CLOSED_EVENT_DESC
import com.tencent.devops.common.webhook.pojo.code.WebHookParams
import com.tencent.devops.common.webhook.service.code.filter.WebhookFilterResponse
import com.tencent.devops.common.webhook.service.code.pojo.WebhookMatchResult
import com.tencent.devops.process.trigger.scm.condition.ActionCondition
import com.tencent.devops.process.trigger.scm.condition.ActionFilterType
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionChain
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionContext
import com.tencent.devops.process.trigger.scm.condition.WebhookFactParam
import com.tencent.devops.scm.api.enums.ReviewState
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.api.pojo.webhook.git.PullRequestReviewHook
import org.springframework.stereotype.Service

@Service
class ReviewHookHandler : ScmHookHandler {
    override fun support(webhook: Webhook): Boolean {
        return webhook is PullRequestReviewHook
    }

    override fun getEventDesc(webhook: Webhook): I18Variable {
        return with(webhook as PullRequestReviewHook) {
            I18Variable(
                code = when (review.state) {
                    ReviewState.APPROVING -> GIT_REVIEW_APPROVING_EVENT_DESC
                    ReviewState.APPROVED -> GIT_REVIEW_APPROVED_EVENT_DESC
                    ReviewState.CHANGE_REQUIRED -> GIT_REVIEW_CHANGE_REQUIRED_EVENT_DESC
                    ReviewState.CHANGE_DENIED -> GIT_REVIEW_CHANGE_DENIED_EVENT_DESC
                    ReviewState.CLOSED -> GIT_REVIEW_CLOSED_EVENT_DESC
                    else -> ""
                },
                params = listOf(review.link, review.iid.toString(), userName)
            )
        }
    }

    override fun getEventSubject(webhook: Webhook): String? {
        return (webhook as PullRequestReviewHook).review.iid.toString()
    }

    override fun evaluate(
        projectId: String,
        pipelineId: String,
        webHookParams: WebHookParams,
        webhook: Webhook
    ): WebhookMatchResult {
        val factParam = with(webhook as PullRequestReviewHook) {
            WebhookFactParam(
                userId = userName,
                eventType = eventType,
                action = webhook.review.state?.value ?: ""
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
            ActionCondition(ActionFilterType.REVIEW)
        )
        return WebhookConditionChain(conditions).match(context)
    }
}
