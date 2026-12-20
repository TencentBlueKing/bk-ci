package com.tencent.devops.process.trigger.scm.handler

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_BASE_REF
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_BEFORE_SHA
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_BEFORE_SHA_SHORT
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_COMMIT_AUTHOR
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_COMMIT_MESSAGE
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_HEAD_REF
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_GROUP
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_ID
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_NAME
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_SHA
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_SHA_SHORT
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_NOTE_EVENT_DESC
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_DESCRIPTION
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_IID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_MILESTONE_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_OWNER
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_STATE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_TITLE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_ISSUE_URL
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_NOTE_AUTHOR_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_NOTE_COMMENT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_NOTE_CREATED_AT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_NOTE_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_NOTE_NOTEABLE_TYPE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_NOTE_PROJECT_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_NOTE_UPDATED_AT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_NOTE_URL
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_IID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_SOURCE_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_SOURCE_COMMIT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_SOURCE_PROJECT_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_STATE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_TARGET_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_TARGET_COMMIT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_TARGET_PROJECT_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_REPO_NAME
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_START_WEBHOOK_USER_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_COMMIT_MESSAGE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_EVENT_TYPE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_NOTE_COMMENT
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_NOTE_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_REVISION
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
import com.tencent.devops.scm.api.pojo.webhook.git.CommitCommentHook
import com.tencent.devops.scm.api.pojo.webhook.git.IssueCommentHook
import com.tencent.devops.scm.api.pojo.webhook.git.PullRequestCommentHook
import com.tencent.devops.scm.api.util.GitUtils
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

    override fun outputs(webhook: Webhook): Map<String, Any> {
        val outputs = mutableMapOf<String, Any>()
        with(webhook as AbstractCommentHook) {
            outputs[PIPELINE_WEBHOOK_EVENT_TYPE] = eventType
            outputs[PIPELINE_WEBHOOK_COMMIT_MESSAGE] = comment.body
            outputs[PIPELINE_WEBHOOK_NOTE_COMMENT] = comment.body
            outputs[BK_REPO_GIT_WEBHOOK_NOTE_COMMENT] = comment.body
            outputs[PIPELINE_REPO_NAME] = repo.fullName
            outputs[PIPELINE_START_WEBHOOK_USER_ID] = sender.username

            outputs[BK_REPO_GIT_WEBHOOK_NOTE_AUTHOR_ID] = sender.id
            outputs[BK_REPO_GIT_WEBHOOK_NOTE_ID] = comment.id
            outputs[BK_REPO_GIT_WEBHOOK_NOTE_PROJECT_ID] = repo.id
            outputs[PIPELINE_WEBHOOK_NOTE_ID] = comment.id
            outputs[BK_REPO_GIT_WEBHOOK_NOTE_NOTEABLE_TYPE] = comment.type
            outputs[BK_REPO_GIT_WEBHOOK_NOTE_URL] = comment.link
            outputs[PIPELINE_GIT_EVENT] = "note"
            outputs[PIPELINE_GIT_EVENT_URL] = comment.link
            outputs[PIPELINE_GIT_REPO_ID] = repo.id
            outputs[PIPELINE_GIT_REPO] = repo.fullName
            outputs[PIPELINE_GIT_REPO_NAME] = repo.name
            outputs[PIPELINE_GIT_REPO_GROUP] = repo.group
            outputs[PIPELINE_GIT_REPO_URL] = repo.httpUrl
            outputs[PIPELINE_WEBHOOK_REVISION] = ""
            outputs[PIPELINE_GIT_BEFORE_SHA] = ScmHookHandlerUtils.NOTE_BEFORE_SHA
            outputs[PIPELINE_GIT_BEFORE_SHA_SHORT] = ScmHookHandlerUtils.NOTE_BEFORE_SHA
            outputs[BK_REPO_GIT_WEBHOOK_NOTE_CREATED_AT] = ScmHookHandlerUtils.formatUtcTime(comment.created)
            outputs[BK_REPO_GIT_WEBHOOK_NOTE_UPDATED_AT] = comment.updated?.let {
                ScmHookHandlerUtils.formatUtcTime(it)
            } ?: ""
        }
        // 评论对象的提交变量优先级高于默认分支变量
        outputs.putAll(
            ScmHookHandlerUtils.defaultBranchOutputs(
                defaultBranch = webhook.repo.defaultBranch,
                commit = webhook.defaultBranchCommit,
                withCommitMessage = true
            )
        )
        when (webhook) {
            is CommitCommentHook -> commitCommentOutputs(webhook, outputs)
            is IssueCommentHook -> issueCommentOutputs(webhook, outputs)
            is PullRequestCommentHook -> pullRequestCommentOutputs(webhook, outputs)
            else -> Unit
        }
        return outputs
    }

    private fun commitCommentOutputs(webhook: CommitCommentHook, outputs: MutableMap<String, Any>) {
        with(webhook.commit) {
            outputs[PIPELINE_GIT_COMMIT_AUTHOR] = author?.name ?: ""
            outputs[PIPELINE_GIT_SHA] = sha
            outputs[PIPELINE_GIT_SHA_SHORT] = GitUtils.getShortSha(sha)
            outputs[PIPELINE_GIT_COMMIT_MESSAGE] = message
        }
    }

    private fun issueCommentOutputs(webhook: IssueCommentHook, outputs: MutableMap<String, Any>) {
        with(webhook.issue) {
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_TITLE] = title
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_ID] = id
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_IID] = number
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_DESCRIPTION] = body ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_STATE] = state ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_OWNER] = webhook.sender.username
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_URL] = link
            outputs[BK_REPO_GIT_WEBHOOK_ISSUE_MILESTONE_ID] = milestoneId ?: 0L
        }
    }

    private fun pullRequestCommentOutputs(webhook: PullRequestCommentHook, outputs: MutableMap<String, Any>) {
        webhook.review?.let {
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_STATE] = it.state?.value ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_ID] = it.id
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_IID] = it.iid
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_SOURCE_BRANCH] = it.sourceBranch ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_SOURCE_PROJECT_ID] = it.sourceProjectId ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_SOURCE_COMMIT] = it.sourceCommit ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_TARGET_COMMIT] = it.targetCommit ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_TARGET_BRANCH] = it.targetBranch ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_TARGET_PROJECT_ID] = it.targetProjectId ?: ""
        }
        webhook.pullRequest?.let {
            outputs.putAll(ScmHookHandlerUtils.pullRequestOutputs(it, webhook.review))
            // 历史遗留问题, 评论事件HEAD_REF和BASE_REF分别代表[源分支]和[目标分支]
            outputs[PIPELINE_GIT_HEAD_REF] = it.sourceRef.name
            outputs[PIPELINE_GIT_BASE_REF] = it.targetRef.name
        }
    }

    override fun evaluate(
        projectId: String,
        pipelineId: String,
        webHookParams: WebHookParams,
        webhook: Webhook,
        eventId: Long?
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
