package com.tencent.devops.process.trigger.scm.handler

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_ACTION
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_BASE_REF
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_BASE_REPO_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_COMMIT_AUTHOR
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_COMMIT_MESSAGE
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_HEAD_REF
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_HEAD_REPO_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_ACTION
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_GROUP
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_ID
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_NAME
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_SHA
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_PR_CLOSED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_PR_CREATED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_PR_MERGED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_PR_PUSH_UPDATED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_PR_REOPENED_EVENT_DESC
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.GIT_PR_UPDATED_EVENT_DESC
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_COMMIT_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT_MSG
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MERGE_COMMIT_SHA
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MERGE_TYPE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_SOURCE_URL
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_TARGET_URL
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_URL
import com.tencent.devops.common.webhook.pojo.code.GIT_MR_NUMBER
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_REPO_NAME
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_START_WEBHOOK_USER_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_BRANCH
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_COMMIT_MESSAGE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_EVENT_TYPE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_REVISION
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_SOURCE_REPO_NAME
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_SOURCE_URL
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_TARGET_REPO_NAME
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_TARGET_URL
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
import com.tencent.devops.process.trigger.scm.condition.LabelCondition
import com.tencent.devops.process.trigger.scm.condition.PathCondition
import com.tencent.devops.process.trigger.scm.condition.ThirdCondition
import com.tencent.devops.process.trigger.scm.condition.UserCondition
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionChain
import com.tencent.devops.process.trigger.scm.condition.WebhookConditionContext
import com.tencent.devops.process.trigger.scm.condition.WebhookFactParam
import com.tencent.devops.scm.api.enums.EventAction
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import com.tencent.devops.scm.api.pojo.webhook.git.PullRequestHook
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

@Service
class PullRequestHookHandler @Autowired constructor(
    private val client: Client,
    private val gitScmService: GitScmService,
    private val pipelineTriggerEventService: PipelineTriggerEventService,
    // stream没有这个配置
    @Autowired(required = false)
    private val callbackCircuitBreakerRegistry: CircuitBreakerRegistry? = null
) : ScmHookHandler {
    override fun support(webhook: Webhook): Boolean {
        return webhook is PullRequestHook
    }

    override fun getEventDesc(webhook: Webhook): I18Variable {
        return with(webhook as PullRequestHook) {
            I18Variable(
                code = when (action) {
                    EventAction.OPEN -> GIT_PR_CREATED_EVENT_DESC
                    EventAction.CLOSE -> GIT_PR_CLOSED_EVENT_DESC
                    EventAction.EDIT -> GIT_PR_UPDATED_EVENT_DESC
                    EventAction.PUSH_UPDATE -> GIT_PR_PUSH_UPDATED_EVENT_DESC
                    EventAction.REOPEN -> GIT_PR_REOPENED_EVENT_DESC
                    EventAction.MERGE -> GIT_PR_MERGED_EVENT_DESC
                    else -> ""
                },
                params = listOf(pullRequest.link, pullRequest.number.toString(), userName)
            )
        }
    }

    override fun getEventSubject(webhook: Webhook): String? {
        return (webhook as PullRequestHook).pullRequest.number.toString()
    }

    override fun outputs(webhook: Webhook): Map<String, Any> {
        val outputs = mutableMapOf<String, Any>()
        with(webhook as PullRequestHook) {
            outputs[GIT_MR_NUMBER] = pullRequest.number
            outputs[BK_REPO_GIT_WEBHOOK_BRANCH] = if (action == EventAction.MERGE) {
                pullRequest.targetRef.name
            } else {
                pullRequest.sourceRef.name
            }
            outputs[BK_REPO_GIT_WEBHOOK_COMMIT_ID] = commit.sha
            outputs[BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT] = commit.sha
            outputs[BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT_MSG] = commit.message
            outputs[BK_REPO_GIT_WEBHOOK_MR_MERGE_COMMIT_SHA] = pullRequest.mergeCommitSha ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_MR_MERGE_TYPE] = pullRequest.mergeType ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_MR_SOURCE_URL] = pullRequest.sourceRepo.httpUrl
            outputs[BK_REPO_GIT_WEBHOOK_MR_TARGET_URL] = pullRequest.targetRepo.httpUrl
            outputs[BK_REPO_GIT_WEBHOOK_MR_URL] = pullRequest.link

            outputs[PIPELINE_GIT_REPO] = repo.fullName
            outputs[PIPELINE_GIT_REPO_NAME] = repo.name
            outputs[PIPELINE_GIT_REPO_GROUP] = repo.group
            outputs[PIPELINE_GIT_ACTION] = action.value
            // 历史遗留问题, PR事件HEAD_REF和BASE_REF分别代表[目标分支]和[源分支]
            outputs[PIPELINE_GIT_HEAD_REF] = pullRequest.targetRef.name
            outputs[PIPELINE_GIT_BASE_REF] = pullRequest.sourceRef.name
            outputs[PIPELINE_GIT_BASE_REPO_URL] = pullRequest.sourceRepo.httpUrl
            outputs[PIPELINE_GIT_COMMIT_AUTHOR] = commit.author?.name ?: ""
            outputs[PIPELINE_GIT_COMMIT_MESSAGE] = commit.message
            outputs[PIPELINE_GIT_EVENT] = eventType.lowercase()
            outputs[PIPELINE_GIT_EVENT_URL] = pullRequest.link
            outputs[PIPELINE_GIT_HEAD_REPO_URL] = pullRequest.targetRepo.httpUrl
            outputs[PIPELINE_GIT_MR_ACTION] = action.value
            outputs[PIPELINE_GIT_REPO_ID] = repo.id
            outputs[PIPELINE_GIT_REPO_URL] = repo.httpUrl
            outputs[PIPELINE_GIT_SHA] = commit.sha
            outputs[PIPELINE_REPO_NAME] = repo.fullName
            outputs[PIPELINE_START_WEBHOOK_USER_ID] = sender.username
            outputs[PIPELINE_WEBHOOK_BRANCH] = pullRequest.targetRef.name
            outputs[PIPELINE_WEBHOOK_COMMIT_MESSAGE] = pullRequest.title
            outputs[PIPELINE_WEBHOOK_EVENT_TYPE] = eventType
            outputs[PIPELINE_WEBHOOK_REVISION] = commit.sha
            outputs[PIPELINE_WEBHOOK_SOURCE_REPO_NAME] = pullRequest.sourceRepo.fullName
            outputs[PIPELINE_WEBHOOK_SOURCE_URL] = pullRequest.sourceRepo.httpUrl
            outputs[PIPELINE_WEBHOOK_TARGET_REPO_NAME] = pullRequest.targetRepo.fullName
            outputs[PIPELINE_WEBHOOK_TARGET_URL] = pullRequest.targetRepo.httpUrl
            outputs.putAll(ScmHookHandlerUtils.pullRequestOutputs(pullRequest, review))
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
        val factParam = with(webhook as PullRequestHook) {
            WebhookFactParam(
                userId = userName,
                eventType = eventType,
                action = action.value,
                branch = pullRequest.targetRef.name,
                sourceBranch = pullRequest.sourceRef.name,
                changes = ScmHookHandlerUtils.getChangeFiles(changes ?: listOf()),
                title = pullRequest.title,
                lastCommitMsg = commit.message ?: "",
                labels = pullRequest.labels ?: listOf()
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
            KeywordCondition(KeyWordType.SKIP_WIP),
            KeywordCondition(KeyWordType.SKIP_CI),
            ActionCondition(ActionFilterType.PULL_REQUEST),
            BranchCondition(BranchFilterType.TARGET_BRANCH),
            BranchCondition(BranchFilterType.SOURCE_BRANCH),
            PathCondition(
                largePushEnabled = webHookParams.skipPathsOnLimit,
                lineStatusProvider = matchContext.lineStatusProvider
            ),
            UserCondition(),
            LabelCondition(),
            ThirdCondition(client, gitScmService, pipelineTriggerEventService, callbackCircuitBreakerRegistry)
        )
        return WebhookConditionChain(conditions).match(context)
    }
}
