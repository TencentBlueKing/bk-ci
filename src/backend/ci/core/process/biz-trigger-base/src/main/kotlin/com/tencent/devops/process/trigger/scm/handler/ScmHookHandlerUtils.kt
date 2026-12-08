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

import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_COMMIT_AUTHOR
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_COMMIT_MESSAGE
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_DESC
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_ID
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_IID
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_PROPOSER
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_TITLE
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_MR_URL
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_REF
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_SHA
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_SHA_SHORT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_ASSIGNEE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_AUTHOR
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_BASE_COMMIT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_CREATE_TIME
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_CREATE_TIMESTAMP
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_DESCRIPTION
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_LABELS
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MILESTONE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MILESTONE_DUE_DATE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_MILESTONE_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_NUMBER
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_REVIEWERS
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_SOURCE_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_SOURCE_COMMIT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_TARGET_BRANCH
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_TARGET_COMMIT
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_TITLE
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_UPDATE_TIME
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_MR_UPDATE_TIMESTAMP
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_ID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_IID
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_OWNER
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_REVIEW_STATE
import com.tencent.devops.common.webhook.pojo.code.CI_BRANCH
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_BRANCH
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_MR_COMMITTER
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_MR_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_SOURCE_BRANCH
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_SOURCE_PROJECT_ID
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_TARGET_BRANCH
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_TARGET_PROJECT_ID
import com.tencent.devops.scm.api.pojo.Change
import com.tencent.devops.scm.api.pojo.Commit
import com.tencent.devops.scm.api.pojo.PullRequest
import com.tencent.devops.scm.api.pojo.Review
import com.tencent.devops.scm.api.util.GitUtils
import org.apache.commons.lang3.StringUtils
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

object ScmHookHandlerUtils {

    const val PR_DESC_MAX_LENGTH = 2000

    // 评论事件没有前一次提交, 历史变量值固定为该占位符
    const val NOTE_BEFORE_SHA = "----------"

    private val UTC_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssZ").withZone(ZoneOffset.UTC)
    private val DUE_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    @SuppressWarnings("NestedBlockDepth")
    fun getChangeFiles(changes: List<Change>): List<String> {
        val changedFiles = mutableListOf<String>()
        changes.forEach {
            with(it) {
                when {
                    deleted -> oldPath?.let { path -> changedFiles.add(path) }
                    renamed -> {
                        changedFiles.add(path)
                        oldPath?.let { path -> changedFiles.add(path) }
                    }

                    else ->
                        changedFiles.add(path)
                }
            }
        }
        return changedFiles
    }

    /**
     * PR/MR详情变量
     */
    fun pullRequestOutputs(pullRequest: PullRequest, review: Review?): Map<String, Any> {
        val outputs = mutableMapOf<String, Any>()
        with(pullRequest) {
            val prId = id.toString()
            val prNumber = number.toString()
            val proposer = author?.username ?: ""
            val prDesc = StringUtils.substring(description ?: "", 0, PR_DESC_MAX_LENGTH)
            outputs[PIPELINE_WEBHOOK_SOURCE_BRANCH] = sourceRef.name
            outputs[BK_REPO_GIT_WEBHOOK_MR_SOURCE_BRANCH] = sourceRef.name
            outputs[PIPELINE_WEBHOOK_TARGET_BRANCH] = targetRef.name
            outputs[BK_REPO_GIT_WEBHOOK_MR_TARGET_BRANCH] = targetRef.name
            outputs[PIPELINE_GIT_MR_ID] = prId
            outputs[PIPELINE_WEBHOOK_MR_ID] = prId
            outputs[BK_REPO_GIT_WEBHOOK_MR_ID] = prId
            outputs[PIPELINE_GIT_MR_IID] = prNumber
            outputs[BK_REPO_GIT_WEBHOOK_MR_NUMBER] = prNumber
            outputs[PIPELINE_WEBHOOK_MR_COMMITTER] = proposer
            outputs[BK_REPO_GIT_WEBHOOK_MR_AUTHOR] = proposer
            outputs[PIPELINE_GIT_MR_PROPOSER] = proposer
            outputs[PIPELINE_WEBHOOK_SOURCE_PROJECT_ID] = sourceRepo.id.toString()
            outputs[PIPELINE_WEBHOOK_TARGET_PROJECT_ID] = targetRepo.id.toString()
            outputs[BK_REPO_GIT_WEBHOOK_MR_DESCRIPTION] = prDesc
            outputs[PIPELINE_GIT_MR_DESC] = prDesc
            outputs[BK_REPO_GIT_WEBHOOK_MR_TITLE] = title
            outputs[PIPELINE_GIT_MR_TITLE] = title
            outputs[PIPELINE_GIT_MR_URL] = link
            outputs[BK_REPO_GIT_WEBHOOK_MR_CREATE_TIME] = created?.let { formatUtcTime(it) } ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_MR_CREATE_TIMESTAMP] = created?.let { toTimestamp(it) } ?: 0L
            outputs[BK_REPO_GIT_WEBHOOK_MR_UPDATE_TIME] = updated?.let { formatUtcTime(it) } ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_MR_UPDATE_TIMESTAMP] = updated?.let { toTimestamp(it) } ?: 0L
            outputs[BK_REPO_GIT_WEBHOOK_MR_ASSIGNEE] = assignee?.firstOrNull()?.username ?: ""
            milestone?.let {
                outputs[BK_REPO_GIT_WEBHOOK_MR_MILESTONE] = it.title
                outputs[BK_REPO_GIT_WEBHOOK_MR_MILESTONE_ID] = it.id.toString()
                it.dueDate?.let { dueDate ->
                    outputs[BK_REPO_GIT_WEBHOOK_MR_MILESTONE_DUE_DATE] = DUE_DATE_FORMATTER.format(dueDate)
                }
            }
            outputs[BK_REPO_GIT_WEBHOOK_MR_LABELS] = labels?.joinToString(",") ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_MR_BASE_COMMIT] = baseCommit ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_MR_TARGET_COMMIT] = targetCommit ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_MR_SOURCE_COMMIT] = sourceCommit ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_MR_REVIEWERS] = reviewers?.joinToString(",") { it.username } ?: ""
        }
        review?.let {
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_STATE] = it.state?.value ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_OWNER] = it.author?.username ?: ""
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_ID] = it.id
            outputs[BK_REPO_GIT_WEBHOOK_REVIEW_IID] = it.iid
        }
        return outputs
    }

    /**
     * 默认分支最新提交变量
     */
    fun defaultBranchOutputs(
        defaultBranch: String?,
        commit: Commit?,
        withCommitMessage: Boolean
    ): Map<String, Any> {
        if (defaultBranch.isNullOrBlank() || commit == null) {
            return emptyMap()
        }
        val outputs = mutableMapOf<String, Any>(
            PIPELINE_GIT_REF to defaultBranch,
            CI_BRANCH to defaultBranch,
            PIPELINE_WEBHOOK_BRANCH to defaultBranch,
            PIPELINE_GIT_COMMIT_AUTHOR to (commit.author?.name ?: ""),
            PIPELINE_GIT_SHA to commit.sha,
            PIPELINE_GIT_SHA_SHORT to GitUtils.getShortSha(commit.sha)
        )
        if (withCommitMessage) {
            outputs[PIPELINE_GIT_COMMIT_MESSAGE] = commit.message
        }
        return outputs
    }

    /**
     * 格式化为UTC时间, 如: 2024-01-01T00:00:00+0000
     */
    fun formatUtcTime(time: LocalDateTime): String {
        return UTC_TIME_FORMATTER.format(time.atZone(ZoneId.systemDefault()))
    }

    private fun toTimestamp(time: LocalDateTime): Long {
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}
