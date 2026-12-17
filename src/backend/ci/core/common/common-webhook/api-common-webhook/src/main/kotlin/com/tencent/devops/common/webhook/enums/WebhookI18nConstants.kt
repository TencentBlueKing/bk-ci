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
 *
 */

package com.tencent.devops.common.webhook.enums

object WebhookI18nConstants {
    // 工蜂事件描述
    const val TGIT_PUSH_EVENT_DESC = "bkTgitPushEventDesc"
    const val TGIT_ISSUE_CREATED_EVENT_DESC = "bkTgitIssueCreatedEventDesc"
    const val TGIT_ISSUE_UPDATED_EVENT_DESC = "bkTgitIssueUpdatedEventDesc"
    const val TGIT_ISSUE_CLOSED_EVENT_DESC = "bkTgitIssueClosedEventDesc"
    const val TGIT_ISSUE_REOPENED_EVENT_DESC = "bkTgitIssueReopenedEventDesc"
    const val TGIT_MR_CREATED_EVENT_DESC = "bkTgitMrCreatedEventDesc"
    const val TGIT_MR_UPDATED_EVENT_DESC = "bkTgitMrUpdatedEventDesc"
    const val TGIT_MR_CLOSED_EVENT_DESC = "bkTgitMrClosedEventDesc"
    const val TGIT_MR_REOPENED_EVENT_DESC = "bkTgitMrReopenedEventDesc"
    const val TGIT_MR_PUSH_UPDATED_EVENT_DESC = "bkTgitMrPushUpdatedEventDesc"
    const val TGIT_MR_MERGED_EVENT_DESC = "bkTgitMrMergedEventDesc"
    const val TGIT_NOTE_EVENT_DESC = "bkTgitNoteEventDesc"
    const val TGIT_REVIEW_APPROVED_EVENT_DESC = "bkTgitReviewApprovedEventDesc"
    const val TGIT_REVIEW_APPROVING_EVENT_DESC = "bkTgitReviewApprovingEventDesc"
    const val TGIT_REVIEW_CLOSED_EVENT_DESC = "bkTgitReviewClosedEventDesc"
    const val TGIT_REVIEW_CHANGE_DENIED_EVENT_DESC = "bkTgitReviewChangeDeniedEventDesc"
    const val TGIT_REVIEW_CHANGE_REQUIRED_EVENT_DESC = "bkTgitReviewChangeRequiredEventDesc"
    const val TGIT_REVIEW_CREATED_EVENT_DESC = "bkTgitReviewCreatedEventDesc"
    const val TGIT_TAG_PUSH_EVENT_DESC = "bkTgitTagPushEventDesc"
    const val TGIT_TAG_DELETE_EVENT_DESC = "bkTgitTagDeleteEventDesc"

    // Github事件描述
    const val GITHUB_PUSH_EVENT_DESC = "bkGithubPushEventDesc"
    const val GITHUB_CREATE_TAG_EVENT_DESC = "bkGithubCreateTagEventDesc"
    const val GITHUB_CREATE_BRANCH_EVENT_DESC = "bkGithubCreateBranchEventDesc"
    const val GITHUB_PR_EVENT_DESC = "bkGithubPrEventDesc"
    const val GITHUB_ISSUE_ASSIGNED_EVENT_DESC = "bkGitIssueAssignedEventDesc"
    const val GITHUB_ISSUE_UNASSIGNED_EVENT_DESC = "bkGitIssueUnassignedEventDesc"
    const val GITHUB_ISSUE_LABELED_EVENT_DESC = "bkGitIssueLabeledEventDesc"
    const val GITHUB_ISSUE_UNLABELED_EVENT_DESC = "bkGitIssueUnlabeledEventDesc"
    const val GITHUB_ISSUE_STATUS_CHANGED_EVENT_DESC = "bkGithubIssueStatusChangedEventDesc"
    const val GITHUB_PR_ASSIGNED_EVENT_DESC = "bkGitPrAssignedEventDesc"
    const val GITHUB_PR_UNASSIGNED_EVENT_DESC = "bkGitPrUnassignedEventDesc"
    const val GITHUB_PR_LABELED_EVENT_DESC = "bkGitPrLabeledEventDesc"
    const val GITHUB_PR_UNLABELED_EVENT_DESC = "bkGitPrUnlabeledEventDesc"

    // scm webhook事件描述
    const val GIT_PUSH_EVENT_DESC = "bkGitPushEventDesc"
    const val GIT_PUSH_CREATE_EVENT_DESC = "bkGitPushCreateEventDesc"
    const val GIT_PUSH_DELETE_EVENT_DESC = "bkGitPushDeleteEventDesc"
    const val GIT_ISSUE_OPENED_EVENT_DESC = "bkGitIssueOpenedEventDesc"
    const val GIT_ISSUE_UPDATED_EVENT_DESC = "bkGitIssueUpdatedEventDesc"
    const val GIT_ISSUE_CLOSED_EVENT_DESC = "bkGitIssueClosedEventDesc"
    const val GIT_ISSUE_REOPENED_EVENT_DESC = "bkGitIssueReopenedEventDesc"
    const val GIT_PR_CREATED_EVENT_DESC = "bkGitPrCreatedEventDesc"
    const val GIT_PR_UPDATED_EVENT_DESC = "bkGitPrUpdatedEventDesc"
    const val GIT_PR_CLOSED_EVENT_DESC = "bkGitPrClosedEventDesc"
    const val GIT_PR_REOPENED_EVENT_DESC = "bkGitPrReopenedEventDesc"
    const val GIT_PR_PUSH_UPDATED_EVENT_DESC = "bkGitPrPushUpdatedEventDesc"
    const val GIT_PR_MERGED_EVENT_DESC = "bkGitPrMergedEventDesc"
    const val GIT_NOTE_EVENT_DESC = "bkGitNoteEventDesc"
    const val GIT_REVIEW_APPROVED_EVENT_DESC = "bkGitReviewApprovedEventDesc"
    const val GIT_REVIEW_APPROVING_EVENT_DESC = "bkGitReviewApprovingEventDesc"
    const val GIT_REVIEW_CLOSED_EVENT_DESC = "bkGitReviewClosedEventDesc"
    const val GIT_REVIEW_CHANGE_DENIED_EVENT_DESC = "bkGitReviewChangeDeniedEventDesc"
    const val GIT_REVIEW_CHANGE_REQUIRED_EVENT_DESC = "bkGitReviewChangeRequiredEventDesc"
    const val GIT_TAG_PUSH_EVENT_DESC = "bkGitTagPushEventDesc"
    const val GIT_TAG_DELETE_EVENT_DESC = "bkGitTagDeleteEventDesc"

    // P4事件描述
    const val P4_EVENT_DESC = "bkP4EventDesc"

    // SVN事件描述
    const val SVN_COMMIT_EVENT_DESC = "bkSvnCommitEventDesc"

    // 手动触发
    const val MANUAL_START_EVENT_DESC = "bkManualStartEventDesc"

    // 远程触发
    const val REMOTE_START_EVENT_DESC = "bkRemoteStartEventDesc"

    // openApi触发
    const val OPENAPI_START_EVENT_DESC = "bkServiceStartEventDesc"

    // 流水线触发
    const val PIPELINE_START_EVENT_DESC = "bkPipelineStartEventDesc"

    // 定时触发
    const val TIMING_START_EVENT_DESC = "bkTimingStartEventDesc"

    // 事件类型匹配
    const val EVENT_TYPE_MATCHED = "bkRepoTriggerEventTypeMatched"

    // 事件类型不匹配
    const val EVENT_TYPE_NOT_MATCH = "bkRepoTriggerEventTypeNotMatch"

    // 分支不匹配
    const val BRANCH_NOT_MATCH = "bkRepoTriggerBranchNotMatch"

    // 分支被排除
    const val BRANCH_IGNORED = "bkRepoTriggerBranchIgnored"

    // 目标分支不匹配
    const val TARGET_BRANCH_NOT_MATCH = "bkRepoTriggerTargetBranchNotMatch"

    // 目标分支被排除
    const val TARGET_BRANCH_IGNORED = "bkRepoTriggerTargetBranchIgnored"

    // 源分支不匹配
    const val SOURCE_BRANCH_NOT_MATCH = "bkRepoTriggerSourceBranchNotMatch"

    // 源分支被排除
    const val SOURCE_BRANCH_IGNORED = "bkRepoTriggerSourceBranchIgnored"

    // 用户不匹配
    const val USER_NOT_MATCH = "bkRepoTriggerUserNotMatch"

    // 用户被排除
    const val USER_IGNORED = "bkRepoTriggerUserIgnored"

    // 当前处理人不匹配
    const val OWNER_NOT_MATCH = "bkRepoTriggerOwnerNotMatch"

    // 当前处理人被排除
    const val OWNER_IGNORED = "bkRepoTriggerOwnerIgnored"

    // 路径不匹配
    const val PATH_NOT_MATCH = "bkRepoTriggerPathNotMatch"

    // 路径被排除
    const val PATH_IGNORED = "bkRepoTriggerPathIgnored"

    // Tag名称不匹配
    const val TAG_NAME_NOT_MATCH = "bkRepoTriggerTagNameNotMatch"

    // Tag名称被排除
    const val TAG_NAME_IGNORED = "bkRepoTriggerTagNameIgnored"

    // Tag来源分支不匹配
    const val TAG_SOURCE_BRANCH_NOT_MATCH = "bkRepoTriggerTagSourceBranchNotMatch"

    // 评论内容不匹配
    const val NOTE_CONTENT_NOT_MATCH = "bkRepoTriggerNoteContentNotMatch"

    // 评论类型不匹配
    const val NOTE_ACTION_NOT_MATCH = "bkRepoTriggerNoteActionNotMatch"

    // 评审操作类型不匹配
    const val REVIEW_ACTION_NOT_MATCH = "bkRepoTriggerReviewActionNotMatch"

    // issues操作类型不匹配
    const val ISSUES_ACTION_NOT_MATCH = "bkRepoTriggerIssueActionNotMatch"

    // Github Pr操作类型不匹配
    const val PR_ACTION_NOT_MATCH = "bkRepoTriggerPrActionNotMatch"

    // Github Mr操作类型不匹配
    const val MR_ACTION_NOT_MATCH = "bkRepoTriggerMrActionNotMatch"

    // Github Push操作类型不匹配
    const val PUSH_ACTION_NOT_MATCH = "bkRepoTriggerPushActionNotMatch"

    // WIP阶段不触发
    const val MR_SKIP_WIP = "bkRepoTriggerSkipWipNotMatch"

    // 自定义触发控制不匹配
    const val THIRD_FILTER_NOT_MATCH = "bkRepoTriggerThirdFilterNotMatch"

    // 事件回放
    const val EVENT_REPLAY_DESC = "bkEventReplayDesc"

    // 触发条件不匹配默认文案
    const val TRIGGER_CONDITION_NOT_MATCH = "bkTriggerConditionNotMatch"

    // 代码库开启PAC事件描述
    const val ENABLE_PAC_EVENT_DESC = "bkRepoEnablePacEventDesc"

    // 代码库关闭PAC事件描述
    const val DISABLE_PAC_EVENT_DESC = "bkRepoDisablePacEventDesc"

    // Git Tag操作类型不匹配
    const val TAG_ACTION_NOT_MATCH = "bkRepoTriggerTagActionNotMatch"

    // Git MR Label不匹配
    const val MR_LABEL_NOT_MATCH = "bkRepoTriggerMrLabelNotMatch"

    // Git MR Label被排除
    const val MR_LABEL_IGNORED = "bkRepoTriggerMrLabelIgnored"

    // TAPD 触发事件描述: 需求 [<a href="{0}">!{1}</a>] 由 {2} 创建
    const val BK_TAPD_STORY_CREATE_EVENT_DESC = "bkTapdStoryCreateEventDesc"

    // TAPD 触发事件描述: 需求 [<a href="{0}">!{1}</a>] 由 {2} 更新
    const val BK_TAPD_STORY_UPDATE_EVENT_DESC = "bkTapdStoryUpdateEventDesc"

    // TAPD 触发事件描述: 需求 [<a href="{0}">!{1}</a>] 由 {2} 删除
    const val BK_TAPD_STORY_DELETE_EVENT_DESC = "bkTapdStoryDeleteEventDesc"

    // TAPD 触发事件描述: 缺陷 [<a href="{0}">!{1}</a>] 由 {2} 创建
    const val BK_TAPD_BUG_CREATE_EVENT_DESC = "bkTapdBugCreateEventDesc"

    // TAPD 触发事件描述: 缺陷 [<a href="{0}">!{1}</a>] 由 {2} 更新
    const val BK_TAPD_BUG_UPDATE_EVENT_DESC = "bkTapdBugUpdateEventDesc"

    // TAPD 触发事件描述: 缺陷 [<a href="{0}">!{1}</a>] 由 {2} 删除
    const val BK_TAPD_BUG_DELETE_EVENT_DESC = "bkTapdBugDeleteEventDesc"

    // TAPD 触发事件描述: 需求 [<a href="{0}">!{1}</a>] 由 {2} 新增评论
    const val BK_TAPD_STORY_ADD_COMMENT_EVENT_DESC = "bkTapdStoryAddCommentEventDesc"

    // TAPD 触发事件描述: 需求 [<a href="{0}">!{1}</a>] 由 {2} 更新评论
    const val BK_TAPD_STORY_UPDATE_COMMENT_EVENT_DESC = "bkTapdStoryUpdateCommentEventDesc"

    // TAPD 触发事件描述: 需求 [<a href="{0}">!{1}</a>] 由 {2} 删除评论
    const val BK_TAPD_STORY_DELETE_COMMENT_EVENT_DESC = "bkTapdStoryDeleteCommentEventDesc"

    // TAPD 触发事件描述: 需求 [<a href="{0}">!{1}</a>] 由 {2} 变更状态
    const val BK_TAPD_STORY_STATUS_CHANGE_EVENT_DESC = "bkTapdStoryStatusChangeEventDesc"

    // TAPD 触发事件描述: 需求 [<a href="{0}">!{1}</a>] 由 {2} 关联需求
    const val BK_TAPD_STORY_LINK_EVENT_DESC = "bkTapdStoryLinkEventDesc"

    // TAPD 触发事件描述: 需求 [<a href="{0}">!{1}</a>] 由 {2} 解除需求关联
    const val BK_TAPD_STORY_UNLINK_EVENT_DESC = "bkTapdStoryUnlinkEventDesc"

    // TAPD 触发事件描述: 需求 [<a href="{0}">!{1}</a>] 由 {2} 关联缺陷
    const val BK_TAPD_STORY_BUG_LINK_EVENT_DESC = "bkTapdStoryBugLinkEventDesc"

    // TAPD 触发事件描述: 需求 [<a href="{0}">!{1}</a>] 由 {2} 解除缺陷关联
    const val BK_TAPD_STORY_BUG_UNLINK_EVENT_DESC = "bkTapdStoryBugUnlinkEventDesc"

    // TAPD 触发事件描述: 缺陷 [<a href="{0}">!{1}</a>] 由 {2} 新增评论
    const val BK_TAPD_BUG_ADD_COMMENT_EVENT_DESC = "bkTapdBugAddCommentEventDesc"

    // TAPD 触发事件描述: 缺陷 [<a href="{0}">!{1}</a>] 由 {2} 更新评论
    const val BK_TAPD_BUG_UPDATE_COMMENT_EVENT_DESC = "bkTapdBugUpdateCommentEventDesc"

    // TAPD 触发事件描述: 缺陷 [<a href="{0}">!{1}</a>] 由 {2} 删除评论
    const val BK_TAPD_BUG_DELETE_COMMENT_EVENT_DESC = "bkTapdBugDeleteCommentEventDesc"

    // TAPD 触发事件描述: 缺陷 [<a href="{0}">!{1}</a>] 由 {2} 变更状态
    const val BK_TAPD_BUG_STATUS_CHANGE_EVENT_DESC = "bkTapdBugStatusChangeEventDesc"

    // TAPD 触发事件描述（通用兜底）：TAPD {3} 事件 [!{1}] 由 {2} 触发动作 [{4}]
    // 占位符: {0}=详情页URL（可能为空）, {1}=对象ID, {2}=触发用户, {3}=事件类型, {4}=事件动作
    const val BK_TAPD_GENERIC_EVENT_DESC = "bkTapdGenericEventDesc"

    // 通用: 事件动作不匹配
    const val BK_TRIGGER_ACTION_NOT_MATCH = "bkTriggerActionNotMatch"

    // 通用: 触发来源不匹配
    const val BK_RIGGER_EVENT_FROM_NOT_MATCH = "bkRiggerEventFromNotMatch"

    // 通用: label不匹配
    const val BK_TRIGGER_LABEL_NOT_MATCH = "bkTriggerLabelNotMatch"

    // 通用: label被排除
    const val BK_TRIGGER_LABEL_IGNORED = "bkTriggerLabelIgnored"

    // 通用: 优先级不匹配
    const val BK_TRIGGER_PRIORITY_NOT_MATCH = "bkTriggerPriorityNotMatch"

    // 制品到达触发事件描述-文件：制品 {name} {size}到达，来源 {pipeline}#{buildNo}, by {user}，{repo}
    const val BK_ARTIFACT_FILE_ARRIVED_EVENT_DESC = "bkArtifactFileArrivedEventDesc"

    // 制品到达触发事件描述-目录：制品目录 {name} {size}到达，来源 {pipeline}#{buildNo}，by {user}，{repo}
    const val BK_ARTIFACT_FOLDER_ARRIVED_EVENT_DESC = "bkArtifactFolderArrivedEventDesc"

    // 制品到达触发事件描述-镜像：镜像: {name} 到达，来源: {pipeline}#{buildNo}, by {user}
    const val BK_ARTIFACT_IMAGE_ARRIVED_EVENT_DESC = "bkArtifactImageArrivedEventDesc"

    // 制品到达构建信息：制品{0}到达
    const val BK_ARTIFACT_ARRIVED_BUILD_MSG = "bkArtifactArrivedBuildMsg"

    // 制品到达构建信息-目录：制品目录{0}到达
    const val BK_ARTIFACT_FOLDER_ARRIVED_BUILD_MSG = "bkArtifactFolderArrivedBuildMsg"

    // 制品到达构建信息-镜像：镜像{0}到达
    const val BK_ARTIFACT_IMAGE_ARRIVED_BUILD_MSG = "bkArtifactImageArrivedBuildMsg"

    // 制品触发: 自产制品跳过（防循环）
    const val BK_ARTIFACT_SOURCE_PIPELINE_SELF = "bkArtifactSourcePipelineSelf"

    // 制品触发: 来源流水线不满足触发条件
    const val BK_ARTIFACT_WATCH_PIPELINE_NOT_MATCH = "bkArtifactWatchPipelineNotMatch"

    // 制品触发: 元数据不满足触发条件
    const val BK_ARTIFACT_METADATA_NOT_MATCH = "bkArtifactMetadataNotMatch"

    // 制品触发: 镜像名不满足触发条件
    const val BK_ARTIFACT_IMAGE_NAME_NOT_MATCH = "bkArtifactImageNameNotMatch"

    // 制品触发: 仓库类型不满足触发条件
    const val BK_ARTIFACT_REPO_TYPE_NOT_MATCH = "bkArtifactRepoTypeNotMatch"

    // 制品触发: 根路径不满足触发条件
    const val BK_ARTIFACT_WATCH_ROOT_PATH_NOT_MATCH = "bkArtifactWatchRootPathNotMatch"

    // 制品触发: 制品名称不满足触发条件
    const val BK_ARTIFACT_NAME_NOT_MATCH = "bkArtifactNameNotMatch"

    // 制品触发: 制品名称被排除
    const val BK_ARTIFACT_NAME_IGNORED = "bkArtifactNameIgnored"

    // 制品触发: 镜像Tag不满足触发条件
    const val BK_ARTIFACT_TAG_NOT_MATCH = "bkArtifactTagNotMatch"

    // 制品触发: 镜像Tag被排除
    const val BK_ARTIFACT_TAG_IGNORED = "bkArtifactTagIgnored"

    // TAPD 触发: 状态不在监听范围内
    const val BK_TAPD_STATUS_NOT_MATCH = "bkTapdStatusNotMatch"

    // TAPD 触发: 状态被排除
    const val BK_TAPD_STATUS_IGNORED = "bkTapdStatusIgnored"

    // TAPD 触发: 状态中英文映射失败
    const val BK_TAPD_STATUS_MAPPING_FAILED = "bkTapdStatusMappingFailed"
}
