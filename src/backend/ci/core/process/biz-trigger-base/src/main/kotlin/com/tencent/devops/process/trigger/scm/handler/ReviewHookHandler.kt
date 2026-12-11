package com.tencent.devops.process.trigger.scm.handler

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_BASE_REF
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_HEAD_REF
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_IID
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_PROPOSER
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_GROUP
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_ID
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_NAME
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_URL
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_REVIEW_APPROVED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_REVIEW_APPROVING_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_REVIEW_CHANGE_DENIED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_REVIEW_CHANGE_REQUIRED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_REVIEW_CLOSED_EVENT_DESC
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_AUTHOR
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_NUMBER
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_IID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_REPO_NAME
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_COMMIT_MESSAGE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_EVENT_TYPE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_MR_COMMITTER
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_REVISION
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_SOURCE_PROJECT_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_TARGET_PROJECT_ID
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

    override fun outputs(webhook: Webhook): Map<String, Any> {
        val outputs = mutableMapOf<String, Any>()
        with(webhook as PullRequestReviewHook) {
            outputs[PIPELINE_WEBHOOK_EVENT_TYPE] = eventType
            outputs[PIPELINE_GIT_EVENT_URL] = review.link
            outputs[PIPELINE_GIT_REPO_URL] = repo.httpUrl
            outputs[PIPELINE_GIT_EVENT] = "review"
            (pullRequest?.title ?: review.title).takeIf { it.isNotBlank() }?.let {
                outputs[PIPELINE_WEBHOOK_COMMIT_MESSAGE] = it
            }
            outputs[PIPELINE_WEBHOOK_REVISION] = ""
            outputs[PIPELINE_GIT_REPO_ID] = repo.id
            outputs[PIPELINE_REPO_NAME] = repo.fullName
            outputs[PIPELINE_GIT_REPO] = repo.fullName
            outputs[PIPELINE_GIT_REPO_NAME] = repo.name
            outputs[PIPELINE_GIT_REPO_GROUP] = repo.group
            pullRequest?.let {
                outputs.putAll(ScmHookHandlerUtils.pullRequestOutputs(it, null))
                // 历史遗留问题, Review事件HEAD_REF和BASE_REF分别代表[源分支]和[目标分支]
                outputs[PIPELINE_GIT_HEAD_REF] = it.sourceRef.name
                outputs[PIPELINE_GIT_BASE_REF] = it.targetRef.name
                // 没有获取到MR详情时只有webhook中的占位MR, 编号、作者和仓库ID不是真实值
                if (it.number <= 0) {
                    PLACEHOLDER_PULL_REQUEST_OUTPUTS.forEach { key -> outputs[key] = "" }
                }
            }
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_ID] = review.id.toString()
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_IID] = review.iid.toString()
            outputs.putAll(
                ScmHookHandlerUtils.defaultBranchOutputs(
                    defaultBranch = repo.defaultBranch,
                    commit = defaultBranchCommit,
                    withCommitMessage = true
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

    companion object {
        private val PLACEHOLDER_PULL_REQUEST_OUTPUTS = listOf(
            PIPELINE_GIT_MR_IID,
            BK_REPO_GIT_WEBHOOK_MR_NUMBER,
            PIPELINE_WEBHOOK_MR_COMMITTER,
            BK_REPO_GIT_WEBHOOK_MR_AUTHOR,
            PIPELINE_GIT_MR_PROPOSER,
            PIPELINE_WEBHOOK_SOURCE_PROJECT_ID,
            PIPELINE_WEBHOOK_TARGET_PROJECT_ID
        )
    }
}
