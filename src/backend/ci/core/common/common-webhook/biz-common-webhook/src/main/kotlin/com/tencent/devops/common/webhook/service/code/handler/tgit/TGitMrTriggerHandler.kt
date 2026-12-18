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

package com.tencent.devops.common.webhook.service.code.handler.tgit

import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.api.util.DateTimeUtil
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
import com.tencent.devops.common.webhook.enums.code.tgit.TGitMergeActionKind.UPDATE
import com.tencent.devops.common.webhook.enums.code.tgit.TGitMergeActionKind
import com.tencent.devops.common.webhook.enums.code.tgit.TGitMrEventAction
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_MANUAL_UNLOCK
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT_MSG
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MERGE_COMMIT_SHA
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MERGE_TYPE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_SOURCE_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_SOURCE_URL
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_TARGET_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_TARGET_URL
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_TITLE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_URL
import com.tencent.devops.common.webhook.pojo.code.GIT_MR_NUMBER
import com.tencent.devops.common.webhook.pojo.code.MATCH_LABEL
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
import com.tencent.devops.common.webhook.pojo.code.PathFilterConfig
import com.tencent.devops.common.webhook.pojo.code.WebHookParams
import com.tencent.devops.common.webhook.pojo.code.git.GitMergeRequestEvent
import com.tencent.devops.common.webhook.service.code.EventCacheService
import com.tencent.devops.common.webhook.service.code.GitScmService
import com.tencent.devops.common.webhook.service.code.filter.BranchFilter
import com.tencent.devops.common.webhook.service.code.filter.ContainsFilter
import com.tencent.devops.common.webhook.service.code.filter.SkipPathsOnLimitFilter
import com.tencent.devops.common.webhook.service.code.filter.PathFilterFactory
import com.tencent.devops.common.webhook.service.code.filter.KeywordSkipFilter
import com.tencent.devops.common.webhook.service.code.filter.KeywordSkipFilter.Companion.KEYWORD_SKIP_CI
import com.tencent.devops.common.webhook.service.code.filter.KeywordSkipFilter.Companion.KEYWORD_SKIP_WIP
import com.tencent.devops.common.webhook.service.code.filter.ListContainsFilter
import com.tencent.devops.common.webhook.service.code.filter.ThirdFilter
import com.tencent.devops.common.webhook.service.code.filter.UserFilter
import com.tencent.devops.common.webhook.service.code.filter.WebhookFilter
import com.tencent.devops.common.webhook.service.code.filter.WebhookFilterResponse
import com.tencent.devops.common.webhook.service.code.handler.GitHookTriggerHandler
import com.tencent.devops.common.webhook.util.WebhookUtils
import com.tencent.devops.common.webhook.util.WebhookUtils.convert
import com.tencent.devops.common.webhook.util.WebhookUtils.getBranch
import com.tencent.devops.common.webhook.service.code.filter.CommitMessageFilter
import com.tencent.devops.process.constant.TriggerMessageCode
import com.tencent.devops.process.utils.PIPELINE_BUILD_MSG
import com.tencent.devops.repository.pojo.CodeGitlabRepository
import com.tencent.devops.repository.pojo.Repository
import com.tencent.devops.scm.pojo.WebhookCommit
import com.tencent.devops.scm.utils.code.git.GitUtils
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry
import org.apache.commons.lang3.StringUtils
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import java.util.Date

@CodeWebhookHandler
@Suppress("TooManyFunctions")
class TGitMrTriggerHandler(
    private val gitScmService: GitScmService,
    private val eventCacheService: EventCacheService,
    // stream没有这个配置
    @Autowired(required = false)
    private val callbackCircuitBreakerRegistry: CircuitBreakerRegistry? = null
) : GitHookTriggerHandler<GitMergeRequestEvent> {

    companion object {
        private val logger = LoggerFactory.getLogger(TGitMrTriggerHandler::class.java)
    }

    override fun eventClass(): Class<GitMergeRequestEvent> {
        return GitMergeRequestEvent::class.java
    }

    override fun getEventType(): CodeEventType {
        return CodeEventType.MERGE_REQUEST
    }

    override fun getUrl(event: GitMergeRequestEvent): String {
        return event.object_attributes.target.http_url
    }

    override fun getUsername(event: GitMergeRequestEvent): String {
        return event.user.username
    }

    override fun getAction(event: GitMergeRequestEvent): String? {
        return event.object_attributes.action
    }

    override fun getRevision(event: GitMergeRequestEvent): String {
        return event.object_attributes.last_commit?.id ?: ""
    }

    override fun getRepoName(event: GitMergeRequestEvent): String {
        return GitUtils.getProjectName(event.object_attributes.target.ssh_url)
    }

    override fun getBranchName(event: GitMergeRequestEvent): String {
        return event.object_attributes.target_branch
    }

    override fun getMessage(event: GitMergeRequestEvent): String {
        return event.object_attributes.title
    }

    override fun getHookSourceUrl(event: GitMergeRequestEvent): String {
        return event.object_attributes.source.http_url
    }

    override fun getHookTargetUrl(event: GitMergeRequestEvent): String {
        return event.object_attributes.target.http_url
    }

    override fun getMergeRequestId(event: GitMergeRequestEvent): Long {
        return event.object_attributes.id
    }

    override fun getEventDesc(event: GitMergeRequestEvent): String {
        return I18Variable(
            code = getI18Code(event),
            params = listOf(
                "${event.object_attributes.url}",
                event.object_attributes.iid.toString(),
                getUsername(event)
            )
        ).toJsonStr()
    }

    override fun getEventSubject(event: GitMergeRequestEvent): String? {
        return event.object_attributes.iid.toString()
    }

    override fun getExternalId(event: GitMergeRequestEvent): String {
        return event.object_attributes.target_project_id.toString()
    }

    override fun getEnv(event: GitMergeRequestEvent): Map<String, Any> {
        return mapOf(
            GIT_MR_NUMBER to event.object_attributes.iid,
            BK_REPO_GIT_MANUAL_UNLOCK to (event.manual_unlock ?: false)
        )
    }

    override fun getEventFilters(
        event: GitMergeRequestEvent,
        projectId: String,
        pipelineId: String,
        repository: Repository,
        webHookParams: WebHookParams
    ): List<WebhookFilter> {
        with(webHookParams) {
            val wipFilter = KeywordSkipFilter(
                pipelineId = pipelineId,
                enable = skipWip,
                keyWord = KEYWORD_SKIP_WIP,
                triggerOnMessage = getMessage(event),
                failedReason = I18Variable(WebhookI18nConstants.MR_SKIP_WIP).toJsonStr()
            )
            val userId = getUsername(event)
            val userFilter = UserFilter(
                pipelineId = pipelineId,
                triggerOnUser = getUsername(event),
                includedUsers = convert(includeUsers),
                excludedUsers = convert(excludeUsers),
                includedFailedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_USER_NOT_MATCH_V2,
                    params = listOf(userId)
                ).toJsonStr(),
                excludedFailedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_USER_IGNORED_V2,
                    params = listOf(userId)
                ).toJsonStr()
            )
            val targetBranch = getBranchName(event)
            val targetBranchFilter = BranchFilter(
                pipelineId = pipelineId,
                triggerOnBranchName = targetBranch,
                includedBranches = convert(branchName),
                excludedBranches = convert(excludeBranchName),
                includedFailedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_TARGET_BRANCH_NOT_MATCH_V2,
                    params = listOf(targetBranch)
                ).toJsonStr(),
                excludedFailedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_TARGET_BRANCH_IGNORED_V2,
                    params = listOf(targetBranch)
                ).toJsonStr()
            )
            val sourceBranch = getBranch(event.object_attributes.source_branch)
            val sourceBranchFilter = BranchFilter(
                pipelineId = pipelineId,
                triggerOnBranchName = sourceBranch,
                includedBranches = convert(includeSourceBranchName),
                excludedBranches = convert(excludeSourceBranchName),
                includedFailedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_SOURCE_BRANCH_NOT_MATCH_V2,
                    params = listOf(sourceBranch)
                ).toJsonStr(),
                excludedFailedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_SOURCE_BRANCH_IGNORED_V2,
                    params = listOf(sourceBranch)
                ).toJsonStr()
            )
            val skipCiFilter = KeywordSkipFilter(
                pipelineId = pipelineId,
                keyWord = KEYWORD_SKIP_CI,
                triggerOnMessage = event.object_attributes.last_commit?.message ?: "",
                failedReason = I18Variable(code = TriggerMessageCode.BK_REPO_TRIGGER_SKIP_CI).toJsonStr()
            )
            val actionFilter = ContainsFilter(
                pipelineId = pipelineId,
                filterName = "mrAction",
                triggerOn = if (repository is CodeGitlabRepository && getAction(event) == UPDATE.value) {
                    TGitMrEventAction.PUSH_UPDATE.value
                } else {
                    TGitMrEventAction.getActionValue(event)
                } ?: "",
                included = convert(includeMrAction).ifEmpty {
                    listOf("empty-action")
                },
                failedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_MR_ACTION_NOT_MATCH_V2,
                    params = listOf(getAction(event) ?: "")
                ).toJsonStr()
            )
            val labelFilter = ListContainsFilter(
                pipelineId = pipelineId,
                filterName = "mrLabel",
                triggerOn = if (repository is CodeGitlabRepository) {
                    event.labels
                } else {
                    event.object_attributes.labels
                }?.mapNotNull { it.title }?.toSet() ?: setOf(),
                included = convert(includeLabels),
                excluded = convert(excludeLabels),
                includeFailedReason = { item ->
                    I18Variable(
                        TriggerMessageCode.BK_REPO_TRIGGER_MR_LABEL_NOT_MATCH_V2,
                        params = listOf(item)
                    ).toJsonStr()
                },
                excludedFailedReason = { item ->
                    I18Variable(
                        TriggerMessageCode.BK_REPO_TRIGGER_MR_LABEL_IGNORED_V2,
                        params = listOf(item)
                    ).toJsonStr()
                },
                includeItemKey = MATCH_LABEL
            )
            val mrId = if (repository is CodeGitlabRepository) {
                event.object_attributes.iid
            } else {
                event.object_attributes.id
            }
            // 只有开启路径匹配时才查询mr change file list
            val changeFiles = if (tryGetChangeFilePath(this)) {
                eventCacheService.getMergeRequestChangeInfo(projectId, mrId, repository)
            } else {
                null
            }?.toList() ?: emptyList()
            // 懒加载请求修改的路径,只有前面所有匹配通过,再去查询
            val pathFilter = SkipPathsOnLimitFilter(
                delegate = object : WebhookFilter {
                    override fun doFilter(response: WebhookFilterResponse): Boolean {
                        return PathFilterFactory.newPathFilter(
                            PathFilterConfig(
                                pathFilterType = pathFilterType,
                                pipelineId = pipelineId,
                                triggerOnPath = changeFiles,
                                includedPaths = convert(includePaths),
                                excludedPaths = convert(excludePaths),
                                includedFailedReason = I18Variable(
                                    code = TriggerMessageCode.BK_REPO_TRIGGER_PATH_NOT_MATCH_V2,
                                    params = listOf()
                                ).toJsonStr(),
                                excludedFailedReason = I18Variable(
                                    code = TriggerMessageCode.BK_REPO_TRIGGER_PATH_IGNORED_V2,
                                    params = listOf()
                                ).toJsonStr()
                            )
                        ).doFilter(response)
                    }
                },
                enabled = skipPathsOnLimit
            ) {
                gitScmService.getMergeRequestLineThresholdStatus(
                    projectId = projectId,
                    repo = repository,
                    mrId = mrId
                )
            }
            val commitMessageFilter = CommitMessageFilter(
                includeCommitMsg,
                excludeCommitMsg,
                event.object_attributes.last_commit?.message ?: "",
                pipelineId
            )
            val thirdFilter = ThirdFilter(
                projectId = projectId,
                pipelineId = pipelineId,
                event = event,
                changeFiles = changeFiles.toSet(),
                enableThirdFilter = enableThirdFilter,
                thirdUrl = thirdUrl,
                secretToken = lazy { gitScmService.getCredential(projectId, thirdSecretToken) }.value,
                callbackCircuitBreakerRegistry = callbackCircuitBreakerRegistry,
                failedReason = I18Variable(code = WebhookI18nConstants.THIRD_FILTER_NOT_MATCH).toJsonStr(),
                eventType = getEventType().name
            )
            // 不需要请求外部接口的filter放在优先处理
            return listOf(
                wipFilter, userFilter, targetBranchFilter,
                sourceBranchFilter, skipCiFilter, commitMessageFilter,
                actionFilter, labelFilter, pathFilter, thirdFilter
            )
        }
    }

    override fun retrieveParams(
        event: GitMergeRequestEvent,
        projectId: String?,
        repository: Repository?
    ): Map<String, Any> {
        val startParams = mutableMapOf<String, Any>()
        startParams.putAll(
            mrStartParam(
                event = event,
                projectId = projectId,
                repository = repository
            )
        )
        startParams[BK_REPO_GIT_WEBHOOK_MR_URL] = event.object_attributes.url ?: ""
        val lastCommit = event.object_attributes.last_commit
        startParams[BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT] = lastCommit?.id ?: ""
        startParams[BK_REPO_GIT_WEBHOOK_MR_LAST_COMMIT_MSG] = lastCommit?.message ?: ""
        startParams[PIPELINE_GIT_COMMIT_MESSAGE] = lastCommit?.message ?: ""
        startParams[BK_REPO_GIT_WEBHOOK_MR_MERGE_TYPE] = event.object_attributes.mergeType ?: ""
        startParams[BK_REPO_GIT_WEBHOOK_MR_MERGE_COMMIT_SHA] = event.object_attributes.mergeCommitSha ?: ""

        // 兼容stream变量
        startParams[PIPELINE_GIT_REPO_URL] = event.object_attributes.target.http_url
        startParams[PIPELINE_GIT_BASE_REPO_URL] = event.object_attributes.source.http_url
        startParams[PIPELINE_GIT_HEAD_REPO_URL] = event.object_attributes.target.http_url
        startParams[PIPELINE_GIT_EVENT] = GitMergeRequestEvent.classType

        // HEAD_REF 和 BASE_REF 不符合github规范 但是已经按此规则用了，所以target和source相关的上下文暂时不计划改动
        startParams[PIPELINE_GIT_HEAD_REF] = event.object_attributes.target_branch
        startParams[PIPELINE_GIT_BASE_REF] = event.object_attributes.source_branch
        startParams[BK_REPO_GIT_WEBHOOK_MR_TARGET_BRANCH] = event.object_attributes.target_branch
        startParams[BK_REPO_GIT_WEBHOOK_MR_SOURCE_BRANCH] = event.object_attributes.source_branch
        startParams[PIPELINE_WEBHOOK_TARGET_PROJECT_ID] = event.object_attributes.target_project_id
        startParams[PIPELINE_WEBHOOK_SOURCE_PROJECT_ID] = event.object_attributes.source_project_id
        startParams[BK_REPO_GIT_WEBHOOK_MR_TARGET_URL] = event.object_attributes.target.http_url
        startParams[BK_REPO_GIT_WEBHOOK_MR_SOURCE_URL] = event.object_attributes.source.http_url
        startParams[PIPELINE_WEBHOOK_TARGET_BRANCH] = event.object_attributes.target_branch
        startParams[PIPELINE_WEBHOOK_SOURCE_BRANCH] = event.object_attributes.source_branch
        startParams[PIPELINE_WEBHOOK_TARGET_REPO_NAME] =
            GitUtils.getProjectName(event.object_attributes.target.http_url)
        startParams[PIPELINE_WEBHOOK_SOURCE_REPO_NAME] =
            GitUtils.getProjectName(event.object_attributes.source.http_url)

        startParams[PIPELINE_WEBHOOK_EVENT_TYPE] = CodeEventType.MERGE_REQUEST.name
        startParams[PIPELINE_WEBHOOK_SOURCE_URL] = event.object_attributes.source.http_url
        startParams[PIPELINE_WEBHOOK_TARGET_URL] = event.object_attributes.target.http_url
        startParams[PIPELINE_GIT_COMMIT_AUTHOR] = event.object_attributes.last_commit?.author?.name ?: ""
        startParams[PIPELINE_GIT_MR_ACTION] = event.object_attributes.action ?: ""
        startParams[PIPELINE_GIT_ACTION] = event.object_attributes.action ?: ""
        startParams[PIPELINE_GIT_EVENT_URL] = event.object_attributes.url ?: ""
        startParams[BK_REPO_GIT_WEBHOOK_BRANCH] = if (getAction(event) == TGitMergeActionKind.MERGE.value) {
            event.object_attributes.target_branch
        } else {
            event.object_attributes.source_branch
        }
        // 有覆盖风险的上下文做二次确认
        startParams.putIfEmpty(GIT_MR_NUMBER, event.object_attributes.iid.toString())
        startParams.putIfEmpty(PIPELINE_GIT_MR_ID, event.object_attributes.id.toString())
        startParams.putIfEmpty(PIPELINE_GIT_MR_URL, event.object_attributes.url ?: "")
        startParams.putIfEmpty(PIPELINE_GIT_MR_IID, event.object_attributes.iid.toString())
        startParams.putIfEmpty(PIPELINE_GIT_MR_TITLE, event.object_attributes.title)
        if (!event.object_attributes.description.isNullOrBlank()) {
            startParams.putIfEmpty(PIPELINE_GIT_MR_DESC, event.object_attributes.description!!)
        }
        startParams.putIfEmpty(PIPELINE_GIT_MR_PROPOSER, event.user.username)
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

    private fun <K, V> MutableMap<K, V>.putIfEmpty(key: K, value: V): V {
        val v = get(key)
        if (v != null && v.toString().isNotEmpty()) {
            return v
        }
        this[key] = value
        return value
    }

    override fun getWebhookCommitList(
        event: GitMergeRequestEvent,
        projectId: String?,
        repository: Repository?,
        page: Int,
        size: Int
    ): List<WebhookCommit> {
        if (projectId == null || repository == null) {
            return emptyList()
        }
        val mrId = if (repository is CodeGitlabRepository) {
            event.object_attributes.iid
        } else {
            event.object_attributes.id
        }
        return gitScmService.getWebhookCommitList(
            projectId = projectId,
            repo = repository,
            mrId = mrId,
            page = page,
            size = size
        ).map {
            val commitTime =
                DateTimeUtil.convertDateToLocalDateTime(Date(DateTimeUtil.zoneDateToTimestamp(it.committed_date)))
            WebhookCommit(
                commitId = it.id,
                authorName = it.author_name,
                message = it.message,
                repoType = ScmType.CODE_TGIT.name,
                commitTime = commitTime,
                eventType = CodeEventType.MERGE_REQUEST.name,
                mrId = mrId.toString(),
                action = event.object_attributes.action
            )
        }
    }

    private fun mrStartParam(
        event: GitMergeRequestEvent,
        projectId: String?,
        repository: Repository?
    ): Map<String, Any> {
        if (projectId == null || repository == null) {
            return emptyMap()
        }
        val mrRequestId = if (repository is CodeGitlabRepository) {
            event.object_attributes.iid
        } else {
            event.object_attributes.id
        }
        // MR提交人
        val mrInfo = eventCacheService.getMergeRequestInfo(projectId, mrRequestId, repository)
        val reviewInfo = eventCacheService.getMergeRequestReviewersInfo(projectId, mrRequestId, repository)

        return WebhookUtils.mrStartParam(
            mrInfo = mrInfo,
            reviewInfo = reviewInfo,
            mrRequestId = mrRequestId
        )
    }

    private fun getI18Code(event: GitMergeRequestEvent) = with(event) {
        when {
            // 关闭
            isClosed() -> {
                WebhookI18nConstants.TGIT_MR_CLOSED_EVENT_DESC
            }
            // 创建
            isCreated() -> {
                WebhookI18nConstants.TGIT_MR_CREATED_EVENT_DESC
            }
            // MR源分支提交更新
            isUpdate() -> {
                WebhookI18nConstants.TGIT_MR_PUSH_UPDATED_EVENT_DESC
            }
            // MR基础信息更新
            isUpdateInfo() -> {
                WebhookI18nConstants.TGIT_MR_UPDATED_EVENT_DESC
            }
            // 重新打开
            isReopen() -> {
                WebhookI18nConstants.TGIT_MR_REOPENED_EVENT_DESC
            }
            // 合并MR
            isMerged() -> {
                WebhookI18nConstants.TGIT_MR_MERGED_EVENT_DESC
            }

            else -> {
                ""
            }
        }
    }

    private fun tryGetChangeFilePath(webHookParams: WebHookParams) = with(webHookParams) {
        !excludePaths.isNullOrBlank() || !includePaths.isNullOrBlank() || enableThirdFilter == true
    }
}
