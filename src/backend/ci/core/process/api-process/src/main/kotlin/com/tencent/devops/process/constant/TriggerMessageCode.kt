package com.tencent.devops.process.constant

/**
 * 触发器：定时、代码库事件、制品等触发
 *
 * 本领域号段：2150300~2150399，用完后按 ProcessMessageCode 中的号段表追加
 * 对应文案：support-files/i18n/process/trigger/message_xx.properties
 */
object TriggerMessageCode {
    // 分支不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_BRANCH_NOT_MATCH_V2 = "bkRepoTriggerBranchNotMatchV2"

    // 分支被排除，实际：[{0}]，命中排除规则：[{1}]
    const val BK_REPO_TRIGGER_BRANCH_IGNORED_V2 = "bkRepoTriggerBranchIgnoredV2"

    // MR目标分支不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_TARGET_BRANCH_NOT_MATCH_V2 = "bkRepoTriggerTargetBranchNotMatchV2"

    // MR目标分支被排除，实际：[{0}]，命中排除规则：[{1}]
    const val BK_REPO_TRIGGER_TARGET_BRANCH_IGNORED_V2 = "bkRepoTriggerTargetBranchIgnoredV2"

    // MR源分支不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_SOURCE_BRANCH_NOT_MATCH_V2 = "bkRepoTriggerSourceBranchNotMatchV2"

    // MR源分支被排除，实际：[{0}]，命中排除规则：[{1}]
    const val BK_REPO_TRIGGER_SOURCE_BRANCH_IGNORED_V2 = "bkRepoTriggerSourceBranchIgnoredV2"

    // 触发人不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_USER_NOT_MATCH_V2 = "bkRepoTriggerUserNotMatchV2"

    // 触发人被排除，实际：[{0}]，命中排除规则：[{1}]
    const val BK_REPO_TRIGGER_USER_IGNORED_V2 = "bkRepoTriggerUserIgnoredV2"

    // 当前处理人不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_OWNER_NOT_MATCH_V2 = "bkRepoTriggerOwnerNotMatchV2"

    // 当前处理人被排除，实际：[{0}]，命中排除规则：[{1}]
    const val BK_REPO_TRIGGER_OWNER_IGNORED_V2 = "bkRepoTriggerOwnerIgnoredV2"

    // Tag 名称不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_TAG_NAME_NOT_MATCH_V2 = "bkRepoTriggerTagNameNotMatchV2"

    // Tag 名称被排除，实际：[{0}]，命中排除规则：[{1}]
    const val BK_REPO_TRIGGER_TAG_NAME_IGNORED_V2 = "bkRepoTriggerTagNameIgnoredV2"

    // Tag 来源分支不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_TAG_SOURCE_BRANCH_NOT_MATCH_V2 = "bkRepoTriggerTagSourceBranchNotMatchV2"

    // 评论内容不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_NOTE_CONTENT_NOT_MATCH_V2 = "bkRepoTriggerNoteContentNotMatchV2"

    // 评论类型不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_NOTE_ACTION_NOT_MATCH_V2 = "bkRepoTriggerNoteActionNotMatchV2"

    // 评审状态不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_REVIEW_ACTION_NOT_MATCH_V2 = "bkRepoTriggerReviewActionNotMatchV2"

    // Issue 动作不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_ISSUE_ACTION_NOT_MATCH_V2 = "bkRepoTriggerIssueActionNotMatchV2"

    // Pull request 动作不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_PR_ACTION_NOT_MATCH_V2 = "bkRepoTriggerPrActionNotMatchV2"

    // Merge request 动作不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_MR_ACTION_NOT_MATCH_V2 = "bkRepoTriggerMrActionNotMatchV2"

    // Push 动作不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_PUSH_ACTION_NOT_MATCH_V2 = "bkRepoTriggerPushActionNotMatchV2"

    // Tag 动作不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_TAG_ACTION_NOT_MATCH_V2 = "bkRepoTriggerTagActionNotMatchV2"

    // Merge request 关联标签不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_MR_LABEL_NOT_MATCH_V2 = "bkRepoTriggerMrLabelNotMatchV2"

    // Merge request 关联标签被排除，实际：[{0}]，命中排除规则：[{1}]
    const val BK_REPO_TRIGGER_MR_LABEL_IGNORED_V2 = "bkRepoTriggerMrLabelIgnoredV2"

    // 标签不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_LABEL_NOT_MATCH_V2 = "bkRepoTriggerLabelNotMatchV2"

    // 标签被排除，实际：[{0}]，命中排除规则：[{1}]
    const val BK_REPO_TRIGGER_LABEL_IGNORED_V2 = "bkRepoTriggerLabelIgnoredV2"

    // TAPD 事件来源不匹配，期望：[{1}]，实际：[{0}]
    const val BK_TAPD_TRIGGER_EVENT_FROM_NOT_MATCH = "bkTapdTriggerEventFromNotMatch"

    // TAPD 事件动作不匹配，期望：[{1}]，实际：[{0}]
    const val BK_TAPD_TRIGGER_ACTION_NOT_MATCH = "bkTapdTriggerActionNotMatch"

    // TAPD 优先级不匹配，期望：[{1}]，实际：[{0}]
    const val BK_TAPD_TRIGGER_PRIORITY_NOT_MATCH = "bkTapdTriggerPriorityNotMatch"

    // 提交信息包含 [skip ci]，跳过触发
    const val BK_REPO_TRIGGER_SKIP_CI = "bkRepoTriggerSkipCi"

    // 提交信息不匹配，期望包含：[{0}]
    const val BK_REPO_TRIGGER_COMMIT_MSG_NOT_MATCH = "bkRepoTriggerCommitMsgNotMatch"

    // 提交信息被排除，命中排除规则：[{0}]
    const val BK_REPO_TRIGGER_COMMIT_MSG_IGNORED = "bkRepoTriggerCommitMsgIgnored"

    // 评审对象类型不匹配，期望：[{1}]，实际：[{0}]
    const val BK_REPO_TRIGGER_CR_TYPE_NOT_MATCH = "bkRepoTriggerCrTypeNotMatch"

    // 路径不匹配，期望：[{0}]
    const val BK_REPO_TRIGGER_PATH_NOT_MATCH_V2 = "bkRepoTriggerPathNotMatchV2"

    // 路径被排除，排除规则：[{0}]
    const val BK_REPO_TRIGGER_PATH_IGNORED_V2 = "bkRepoTriggerPathIgnoredV2"

    // 路径不匹配，变更路径为空，期望：[{0}]
    const val BK_REPO_TRIGGER_CHANGE_PATH_EMPTY = "bkRepoTriggerChangePathEmpty"

    // 制品仓库类型不匹配，期望：[{1}]，实际：[{0}]
    const val BK_ARTIFACT_TRIGGER_REPO_TYPE_NOT_MATCH = "bkArtifactTriggerRepoTypeNotMatch"

    // 制品来源流水线不匹配，期望：[{1}]，实际：[{0}]
    const val BK_ARTIFACT_TRIGGER_WATCH_PIPELINE_NOT_MATCH = "bkArtifactTriggerWatchPipelineNotMatch"

    // 制品路径不在监听根路径下，监听根路径：[{1}]，实际：[{0}]
    const val BK_ARTIFACT_TRIGGER_WATCH_ROOT_PATH_NOT_MATCH = "bkArtifactTriggerWatchRootPathNotMatch"

    // 制品名称不匹配，期望：[{1}]，实际：[{0}]
    const val BK_ARTIFACT_TRIGGER_NAME_NOT_MATCH = "bkArtifactTriggerNameNotMatch"

    // 制品名称被排除，实际：[{0}]，命中排除规则：[{1}]
    const val BK_ARTIFACT_TRIGGER_NAME_IGNORED = "bkArtifactTriggerNameIgnored"

    // 镜像名不匹配，期望：[{1}]，实际：[{0}]
    const val BK_ARTIFACT_TRIGGER_IMAGE_NAME_NOT_MATCH = "bkArtifactTriggerImageNameNotMatch"

    // 镜像 Tag 不匹配，期望：[{1}]，实际：[{0}]
    const val BK_ARTIFACT_TRIGGER_TAG_NOT_MATCH = "bkArtifactTriggerTagNotMatch"

    // 镜像 Tag 被排除，实际：[{0}]，命中排除规则：[{1}]
    const val BK_ARTIFACT_TRIGGER_TAG_IGNORED = "bkArtifactTriggerTagIgnored"

    // 元数据不匹配，期望：[{1}]，实际：[{0}]
    const val BK_ARTIFACT_TRIGGER_METADATA_NOT_MATCH = "bkArtifactTriggerMetadataNotMatch"

    // Pull request [!{1}] 由 {2} 创建
    const val BK_GITHUB_PR_OPENED_EVENT_DESC = "bkGithubPrOpenedEventDesc"

    // Pull request [!{1}] 由 {2} 编辑
    const val BK_GITHUB_PR_EDITED_EVENT_DESC = "bkGithubPrEditedEventDesc"

    // Pull request [!{1}] 由 {2} 关闭
    const val BK_GITHUB_PR_CLOSED_EVENT_DESC = "bkGithubPrClosedEventDesc"

    // Pull request [!{1}] 由 {2} 重新打开
    const val BK_GITHUB_PR_REOPENED_EVENT_DESC = "bkGithubPrReopenedEventDesc"

    // Pull request [!{1}] 由 {2} 在源分支提交代码触发
    const val BK_GITHUB_PR_PUSH_UPDATED_EVENT_DESC = "bkGithubPrPushUpdatedEventDesc"

    // Pull request [!{1}] 由 {2} 合并
    const val BK_GITHUB_PR_MERGED_EVENT_DESC = "bkGithubPrMergedEventDesc"

    // Push 动作名称，key 格式：前缀.选项值
    const val BK_REPO_TRIGGER_PUSH_ACTION_LABEL_PREFIX = "bkRepoTriggerPushAction"

    // Tag 动作名称，key 格式：前缀.选项值
    const val BK_REPO_TRIGGER_TAG_ACTION_LABEL_PREFIX = "bkRepoTriggerTagAction"

    // Merge request/Pull request 动作名称，key 格式：前缀.选项值
    const val BK_REPO_TRIGGER_MR_ACTION_LABEL_PREFIX = "bkRepoTriggerMrAction"

    // Issue 动作名称，key 格式：前缀.选项值
    const val BK_REPO_TRIGGER_ISSUE_ACTION_LABEL_PREFIX = "bkRepoTriggerIssueAction"

    // 评审状态名称，key 格式：前缀.选项值
    const val BK_REPO_TRIGGER_REVIEW_STATE_LABEL_PREFIX = "bkRepoTriggerReviewState"

    // 评审对象类型名称，key 格式：前缀.选项值
    const val BK_REPO_TRIGGER_CR_TYPE_LABEL_PREFIX = "bkRepoTriggerCrType"

    // TAPD 事件动作名称，key 格式：前缀.选项值
    const val BK_TAPD_TRIGGER_ACTION_LABEL_PREFIX = "bkTapdTriggerAction"

    // TAPD 事件来源名称，key 格式：前缀.选项值
    const val BK_TAPD_TRIGGER_EVENT_FROM_LABEL_PREFIX = "bkTapdTriggerEventFrom"

    // 制品仓库类型名称，key 格式：前缀.选项值
    const val BK_ARTIFACT_TRIGGER_REPO_TYPE_LABEL_PREFIX = "bkArtifactTriggerRepoType"
}
