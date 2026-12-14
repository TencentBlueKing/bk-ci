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

package com.tencent.devops.common.webhook.service.code.handler.github

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.pipeline.pojo.element.trigger.enums.CodeEventType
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
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_DESC
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_ID
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_IID
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_PROPOSER
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_TITLE
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REPO_URL
import com.tencent.devops.common.webhook.annotation.CodeWebhookHandler
import com.tencent.devops.common.webhook.constants.CodeWebhookConstants.MAX_MR_TITLE_LENGTH
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_ACTION
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_ASSIGNEE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_ASSIGNEES
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_ASSIGNEE_LOGINS
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_AUTHOR
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_CREATE_TIME
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_DESCRIPTION
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_LABELS
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT_MSG
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MERGE_COMMIT_SHA
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MERGE_TYPE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MILESTONE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MILESTONE_DUE_DATE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MILESTONE_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_NUMBER
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_REVIEWERS
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_SOURCE_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_SOURCE_URL
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_TARGET_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_TARGET_URL
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_TITLE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_UPDATE_TIME
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_URL
import com.tencent.devops.common.webhook.pojo.code.GITHUB_PR_NUMBER
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_COMMIT_MESSAGE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_EVENT_TYPE
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_SOURCE_BRANCH
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_SOURCE_PROJECT_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_SOURCE_REPO_NAME
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_SOURCE_URL
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_TARGET_BRANCH
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_TARGET_PROJECT_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_TARGET_REPO_NAME
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_TARGET_URL
import com.tencent.devops.common.webhook.pojo.code.WebHookParams
import com.tencent.devops.common.webhook.pojo.code.github.GithubPullRequestEvent
import com.tencent.devops.common.webhook.service.code.EventCacheService
import com.tencent.devops.common.webhook.service.code.filter.BranchFilter
import com.tencent.devops.common.webhook.service.code.filter.ContainsFilter
import com.tencent.devops.common.webhook.service.code.filter.NotContainsFilter
import com.tencent.devops.common.webhook.service.code.filter.UserFilter
import com.tencent.devops.common.webhook.service.code.filter.WebhookFilter
import com.tencent.devops.common.webhook.service.code.handler.GitHookTriggerHandler
import com.tencent.devops.common.webhook.service.code.pojo.WebhookMatchResult
import com.tencent.devops.common.webhook.util.WebhookUtils
import com.tencent.devops.process.constant.TriggerMessageCode
import com.tencent.devops.process.utils.PIPELINE_BUILD_MSG
import com.tencent.devops.repository.pojo.Repository
import com.tencent.devops.scm.utils.code.git.GitUtils
import org.apache.commons.lang3.StringUtils
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired

@CodeWebhookHandler
@SuppressWarnings("TooManyFunctions")
class GithubPrTriggerHandler @Autowired constructor(
    val eventCacheService: EventCacheService
) : GitHookTriggerHandler<GithubPullRequestEvent> {

    companion object {
        private val logger = LoggerFactory.getLogger(GithubPrTriggerHandler::class.java)
    }

    override fun eventClass(): Class<GithubPullRequestEvent> {
        return GithubPullRequestEvent::class.java
    }

    override fun getUrl(event: GithubPullRequestEvent): String {
        return event.repository.cloneUrl
    }

    override fun getUsername(event: GithubPullRequestEvent): String {
        return event.sender.login
    }

    override fun getRevision(event: GithubPullRequestEvent): String {
        return event.pullRequest.head.sha
    }

    override fun getRepoName(event: GithubPullRequestEvent): String {
        return GitUtils.getProjectName(event.repository.sshUrl)
    }

    override fun getBranchName(event: GithubPullRequestEvent): String {
        return event.pullRequest.base.ref
    }

    override fun getEventType(): CodeEventType {
        return CodeEventType.PULL_REQUEST
    }

    override fun getMessage(event: GithubPullRequestEvent): String? {
        return event.pullRequest.title
    }

    override fun getAction(event: GithubPullRequestEvent): String? {
        return event.getRealAction()
    }

    override fun getEventDesc(event: GithubPullRequestEvent): String {
        val changeName = getEventChangeName(event)
        val actionName = if (event.isMerged()) "merge" else event.action
        return I18Variable(
            code = getI18Code(event),
            params = listOf(
                event.pullRequest.htmlUrl,
                event.pullRequest.number.toString(),
                getUsername(event),
                changeName.ifEmpty { actionName }
            )
        ).toJsonStr()
    }

    override fun getEventSubject(event: GithubPullRequestEvent): String? {
        return event.pullRequest.number.toString()
    }

    override fun getExternalId(event: GithubPullRequestEvent): String {
        return event.repository.id.toString()
    }

    override fun getEnv(event: GithubPullRequestEvent): Map<String, Any> {
        return mapOf(GITHUB_PR_NUMBER to event.number)
    }

    override fun getHookSourceUrl(event: GithubPullRequestEvent): String? {
        return event.pullRequest.head.repo.cloneUrl
    }

    override fun getHookTargetUrl(event: GithubPullRequestEvent): String? {
        return event.pullRequest.base.repo.cloneUrl
    }

    @SuppressWarnings("ComplexCondition")
    override fun preMatch(event: GithubPullRequestEvent): WebhookMatchResult {
        if (getAction(event) == null) {
            logger.info("The github pull request does not meet the triggering conditions $event")
            return WebhookMatchResult(false)
        }
        return WebhookMatchResult(true)
    }

    override fun getEventFilters(
        event: GithubPullRequestEvent,
        projectId: String,
        pipelineId: String,
        repository: Repository,
        webHookParams: WebHookParams
    ): List<WebhookFilter> {
        with(webHookParams) {
            val userId = getUsername(event)
            val actionFilter = ContainsFilter(
                pipelineId = pipelineId,
                included = WebhookUtils.convert(includeMrAction),
                triggerOn = getAction(event) ?: "",
                filterName = "prActionFilter",
                failedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_PR_ACTION_NOT_MATCH_V2,
                    params = listOf(getAction(event) ?: "")
                ).toJsonStr()
            )
            val userFilter = UserFilter(
                pipelineId = pipelineId,
                triggerOnUser = userId,
                includedUsers = WebhookUtils.convert(includeUsers),
                excludedUsers = WebhookUtils.convert(excludeUsers),
                includedFailedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_USER_NOT_MATCH_V2,
                    params = listOf(getUsername(event))
                ).toJsonStr(),
                excludedFailedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_USER_IGNORED_V2,
                    params = listOf(getUsername(event))
                ).toJsonStr()
            )
            val targetBranch = getBranchName(event)
            val targetBranchFilter = BranchFilter(
                pipelineId = pipelineId,
                triggerOnBranchName = targetBranch,
                includedBranches = WebhookUtils.convert(branchName),
                excludedBranches = WebhookUtils.convert(excludeBranchName),
                includedFailedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_TARGET_BRANCH_NOT_MATCH_V2,
                    params = listOf(targetBranch)
                ).toJsonStr(),
                excludedFailedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_TARGET_BRANCH_IGNORED_V2,
                    params = listOf(targetBranch)
                ).toJsonStr()
            )
            val filters = mutableListOf(actionFilter, userFilter, targetBranchFilter)
            if (event.label != null) {
                val labelFilter = ContainsFilter(
                    pipelineId = pipelineId,
                    filterName = "mrLabel",
                    triggerOn = event.label!!.name,
                    included = WebhookUtils.convert(includeLabels),
                    failedReason = I18Variable(
                        code = TriggerMessageCode.BK_REPO_TRIGGER_MR_LABEL_NOT_MATCH_V2,
                        params = listOf()
                    ).toJsonStr()
                )
                val excludeLabelFilter = NotContainsFilter(
                    pipelineId = pipelineId,
                    filterName = "mrLabelExclude",
                    triggerOn = event.label!!.name,
                    excluded = WebhookUtils.convert(excludeLabels),
                    failedReason = I18Variable(
                        code = TriggerMessageCode.BK_REPO_TRIGGER_MR_LABEL_IGNORED_V2,
                        params = listOf(event.label!!.name)
                    ).toJsonStr()
                )
                filters.add(labelFilter)
                filters.add(excludeLabelFilter)
            }
            if (event.assignee != null) {
                val assigneeFilter = UserFilter(
                    pipelineId = pipelineId,
                    triggerOnUser = event.assignee!!.login,
                    includedUsers = WebhookUtils.convert(includeAssignees),
                    excludedUsers = WebhookUtils.convert(excludeAssignees),
                    includedFailedReason = I18Variable(
                        code = TriggerMessageCode.BK_REPO_TRIGGER_OWNER_NOT_MATCH_V2,
                        params = listOf(event.assignee!!.login)
                    ).toJsonStr(),
                    excludedFailedReason = I18Variable(
                        code = TriggerMessageCode.BK_REPO_TRIGGER_OWNER_IGNORED_V2,
                        params = listOf(event.assignee!!.login)
                    ).toJsonStr(),
                    filterName = "mrAssignee"
                )
                filters.add(assigneeFilter)
            }
            return filters
        }
    }

    override fun retrieveParams(
        event: GithubPullRequestEvent,
        projectId: String?,
        repository: Repository?
    ): Map<String, Any> {
        val startParams = mutableMapOf<String, Any>()
        startParams[BK_REPO_GIT_WEBHOOK_MR_AUTHOR] = event.sender.login
        startParams[BK_REPO_GIT_WEBHOOK_MR_NUMBER] = event.number
        startParams[BK_REPO_GIT_WEBHOOK_MR_ACTION] = getAction(event) ?: ""
        pullRequestStartParam(event = event, startParams = startParams)

        startParams.putAll(
            WebhookUtils.prStartParam(pullRequest = event.pullRequest)
        )
        if (repository != null && !projectId.isNullOrBlank()) {
            // 注意：PR[fork库 → main库]
            eventCacheService.getGithubCommitInfo(
                githubRepoName = event.pullRequest.head.repo.fullName,
                commitId = event.pullRequest.head.ref,
                repo = repository,
                projectId = projectId
            )?.run {
                startParams[PIPELINE_GIT_COMMIT_MESSAGE] = commit.message
            }
        }
        // 事件重放时，基础触发变量需覆盖
        val mrTitle = startParams[BK_REPO_GIT_WEBHOOK_MR_TITLE] as String?
        val commitMsg = StringUtils.substring(
            if (mrTitle.isNullOrBlank()) {
                getMessage(event)
            } else {
                mrTitle
            },
            0,
            MAX_MR_TITLE_LENGTH
        )
        startParams[PIPELINE_WEBHOOK_COMMIT_MESSAGE] = commitMsg
        startParams[PIPELINE_BUILD_MSG] = commitMsg
        return startParams
    }

    @Suppress("ComplexMethod")
    private fun pullRequestStartParam(event: GithubPullRequestEvent, startParams: MutableMap<String, Any>) {
        with(event) {
            startParams[BK_REPO_GIT_WEBHOOK_MR_TARGET_URL] = pullRequest.base.repo.cloneUrl
            startParams[BK_REPO_GIT_WEBHOOK_MR_SOURCE_URL] = pullRequest.head.repo.cloneUrl
            startParams[BK_REPO_GIT_WEBHOOK_MR_TARGET_BRANCH] = pullRequest.base.ref
            startParams[BK_REPO_GIT_WEBHOOK_MR_SOURCE_BRANCH] = pullRequest.head.ref
            startParams[BK_REPO_GIT_WEBHOOK_MR_CREATE_TIME] = pullRequest.createdAt ?: ""
            startParams[BK_REPO_GIT_WEBHOOK_MR_UPDATE_TIME] = pullRequest.updatedAt ?: ""
            startParams[BK_REPO_GIT_WEBHOOK_MR_ID] = pullRequest.id
            startParams[BK_REPO_GIT_WEBHOOK_MR_DESCRIPTION] = pullRequest.commentsUrl ?: ""
            startParams[BK_REPO_GIT_WEBHOOK_MR_TITLE] = pullRequest.title ?: ""
            startParams[BK_REPO_GIT_WEBHOOK_MR_ASSIGNEE] =
                pullRequest.assignees.joinToString(",") { it.login }
            startParams[BK_REPO_GIT_WEBHOOK_MR_ASSIGNEES] = JsonUtil.toJson(pullRequest.assignees, false)
            startParams[BK_REPO_GIT_WEBHOOK_MR_ASSIGNEE_LOGINS] =
                pullRequest.assignees.joinToString(",") { it.login }
            startParams[BK_REPO_GIT_WEBHOOK_MR_URL] = pullRequest.url
            startParams[BK_REPO_GIT_WEBHOOK_MR_REVIEWERS] =
                pullRequest.requestedReviewers.joinToString(",") { it.login ?: "" }
            startParams[BK_REPO_GIT_WEBHOOK_MR_MILESTONE] = pullRequest.milestone?.title ?: ""
            startParams[BK_REPO_GIT_WEBHOOK_MR_MILESTONE_ID] = pullRequest.milestone?.id ?: ""
            startParams[BK_REPO_GIT_WEBHOOK_MR_MILESTONE_DUE_DATE] =
                pullRequest.milestone?.dueOn ?: ""
            startParams[BK_REPO_GIT_WEBHOOK_MR_LABELS] =
                pullRequest.labels.joinToString(",") { it.name }
            startParams[PIPELINE_WEBHOOK_SOURCE_BRANCH] = pullRequest.head.ref
            startParams[PIPELINE_WEBHOOK_TARGET_BRANCH] = pullRequest.base.ref
            startParams[PIPELINE_WEBHOOK_SOURCE_PROJECT_ID] = pullRequest.head.repo.id
            startParams[PIPELINE_WEBHOOK_TARGET_PROJECT_ID] = pullRequest.base.repo.id
            startParams[PIPELINE_WEBHOOK_SOURCE_REPO_NAME] = pullRequest.head.repo.fullName
            startParams[PIPELINE_WEBHOOK_TARGET_REPO_NAME] = pullRequest.base.repo.fullName
            startParams[BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT] = pullRequest.head.sha
            startParams[BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT_MSG] = ""
            startParams[BK_REPO_GIT_WEBHOOK_MR_MERGE_TYPE] = ""
            startParams[BK_REPO_GIT_WEBHOOK_MR_MERGE_COMMIT_SHA] = pullRequest.mergeCommitSha ?: ""

            // 兼容stream变量
            startParams[PIPELINE_GIT_REPO_URL] = pullRequest.base.repo.url
            startParams[PIPELINE_GIT_BASE_REPO_URL] = pullRequest.head.repo.url
            startParams[PIPELINE_GIT_HEAD_REPO_URL] = pullRequest.base.repo.url
            startParams[PIPELINE_GIT_MR_URL] = pullRequest.htmlUrl ?: ""
            startParams[PIPELINE_GIT_EVENT] = GithubPullRequestEvent.classType
            startParams[PIPELINE_GIT_HEAD_REF] = pullRequest.base.ref
            startParams[PIPELINE_GIT_BASE_REF] = pullRequest.head.ref
            startParams[PIPELINE_WEBHOOK_EVENT_TYPE] = CodeEventType.PULL_REQUEST.name
            startParams[PIPELINE_WEBHOOK_SOURCE_URL] = pullRequest.head.repo.cloneUrl
            startParams[PIPELINE_WEBHOOK_TARGET_URL] = pullRequest.base.repo.cloneUrl
            startParams[PIPELINE_GIT_MR_ID] = pullRequest.id.toString()
            startParams[PIPELINE_GIT_MR_IID] = pullRequest.number.toString()
            startParams[PIPELINE_GIT_COMMIT_AUTHOR] = pullRequest.head.user.login
            startParams[PIPELINE_GIT_MR_TITLE] = pullRequest.title
            startParams[PIPELINE_GIT_MR_DESC] = pullRequest.body ?: ""
            startParams[PIPELINE_GIT_MR_PROPOSER] = pullRequest.user.login
            startParams[PIPELINE_GIT_EVENT_URL] = pullRequest.htmlUrl ?: ""
        }
        val normalizedActions = setOf("labeled", "unlabeled", "assigned", "unassigned")
        val pipelineAction = if (event.action in normalizedActions) {
            getAction(event) ?: event.action
        } else {
            event.action
        }
        startParams[PIPELINE_GIT_MR_ACTION] = pipelineAction
        startParams[PIPELINE_GIT_ACTION] = pipelineAction
    }

    private fun getI18Code(event: GithubPullRequestEvent) = when (event.action) {
        "opened" -> TriggerMessageCode.BK_GITHUB_PR_OPENED_EVENT_DESC
        "edited" -> TriggerMessageCode.BK_GITHUB_PR_EDITED_EVENT_DESC
        "closed" -> if (event.isMerged()) {
            TriggerMessageCode.BK_GITHUB_PR_MERGED_EVENT_DESC
        } else {
            TriggerMessageCode.BK_GITHUB_PR_CLOSED_EVENT_DESC
        }
        "reopened" -> TriggerMessageCode.BK_GITHUB_PR_REOPENED_EVENT_DESC
        "synchronize" -> TriggerMessageCode.BK_GITHUB_PR_PUSH_UPDATED_EVENT_DESC
        "assigned" -> WebhookI18nConstants.GITHUB_PR_ASSIGNED_EVENT_DESC
        "unassigned" -> WebhookI18nConstants.GITHUB_PR_UNASSIGNED_EVENT_DESC
        "labeled" -> WebhookI18nConstants.GITHUB_PR_LABELED_EVENT_DESC
        "unlabeled" -> WebhookI18nConstants.GITHUB_PR_UNLABELED_EVENT_DESC
        else -> WebhookI18nConstants.GITHUB_PR_EVENT_DESC
    }

    private fun getEventChangeName(event: GithubPullRequestEvent): String {
        return when (event.action) {
            "assigned", "unassigned" -> event.assignee?.login ?: ""
            "labeled", "unlabeled" -> event.label?.name ?: ""
            else -> ""
        }
    }
}
