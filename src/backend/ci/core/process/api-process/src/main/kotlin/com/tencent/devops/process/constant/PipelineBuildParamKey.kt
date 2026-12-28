package com.tencent.devops.process.constant

/**
 * 流水线上下文变量Key
 */
object PipelineBuildParamKey {
    // GIT 触发公共参数
    const val CI_REPO_TYPE = "ci.repo_type"
    const val CI_REPO_URL = "ci.repo_url"
    const val CI_REPO = "ci.repo"
    const val CI_REPO_ID = "ci.repo_id"
    const val CI_REPO_GROUP = "ci.repo_group"
    const val CI_REPO_NAME = "ci.repo_name"
    const val CI_REPO_ALIAS_NAME = "ci.repo_alias_name"
    const val CI_EVENT = "ci.event"
    const val CI_EVENT_URL = "ci.event_url"
    const val CI_BRANCH = "ci.branch"
    const val CI_BUILD_MSG = "ci.build_msg"
    const val CI_COMMIT_MESSAGE = "ci.commit_message"
    const val CI_ACTION = "ci.action"
    const val CI_ACTOR = "ci.actor"
    const val CI_ACTOR_NAME = "ci.actor_name"

    // GIT PUSH参数
    const val CI_BEFORE_SHA = "ci.before_sha"
    const val CI_BEFORE_SHA_SHORT = "ci.before_sha_short"
    const val CI_SHA = "ci.sha"
    const val CI_SHA_SHORT = "ci.sha_short"
    const val CI_OPERATION_KIND = "ci.operation_kind"

    // GIT MR参数
    const val CI_MR_PROPOSER = "ci.mr_proposer"
    const val CI_HEAD_REPO_URL = "ci.head_repo_url"
    const val CI_BASE_REPO_URL = "ci.base_repo_url"
    const val CI_HEAD_REF = "ci.head_ref"
    const val CI_BASE_REF = "ci.base_ref"
    const val CI_MR_ID = "ci.mr_id"
    const val CI_MR_IID = "ci.mr_iid"
    const val CI_MR_DESC = "ci.mr_desc"
    const val CI_MR_TITLE = "ci.mr_title"
    const val CI_MR_URL = "ci.mr_url"
    const val CI_MR_REVIEWERS = "ci.mr_reviewers"
    const val CI_MILESTONE_NAME = "ci.milestone_name"
    const val CI_MILESTONE_ID = "ci.milestone_id"
    const val CI_TAPD_ISSUES = "ci.mr_tapd_issues"
    const val CI_MR_LABELS = "ci.mr_labels"
    const val CI_MR_ASSIGNEES = "ci.mr_assignees"
    const val CI_MR_ASSIGNEE_LOGINS = "ci.mr_assignee_logins"

    // GIT TAG参数
    const val CI_COMMIT_AUTHOR = "ci.commit_author"
    const val CI_TAG_FROM = "ci.tag_from"
    const val CI_TAG_DESC = "ci.tag_desc"

    // GIT TAG参数
    const val CI_ISSUE_TITLE = "ci.issue_title"
    const val CI_ISSUE_ID = "ci.issue_id"
    const val CI_ISSUE_IID = "ci.issue_iid"
    const val CI_ISSUE_DESCRIPTION = "ci.issue_description"
    const val CI_ISSUE_STATE = "ci.issue_state"
    const val CI_ISSUE_OWNER = "ci.issue_owner"
    const val CI_ISSUE_MILESTONE_ID = "ci.issue_milestone_id"
    const val CI_ISSUE_ASSIGNEES = "ci.issue_assignees"
    const val CI_ISSUE_ASSIGNEE_LOGINS = "ci.issue_assignee_logins"
    const val CI_ISSUE_LABEL = "ci.issue_label"
    const val CI_ISSUE_LABEL_ID = "ci.issue_label_id"
    const val CI_ISSUE_LABEL_COLOR = "ci.issue_label_color"
    const val CI_ISSUE_LABEL_DESCRIPTION = "ci.issue_label_description"
    const val CI_ISSUE_LABELS = "ci.issue_labels"
    const val CI_ISSUE_LABEL_NAMES = "ci.issue_label_names"

    // GIT NOTE参数
    const val CI_NOTE_COMMENT = "ci.note_comment"
    const val CI_NOTE_ID = "ci.note_id"
    const val CI_NOTE_TYPE = "ci.note_type"
    const val CI_NOTE_AUTHOR = "ci.note_author"
    const val CI_CREATE_TIME = "ci.create_time"
    const val CI_MODIFY_TIME = "ci.modify_time"

    // GIT REVIEW参数
    const val CI_REVIEW_ID = "ci.review_id"
    const val CI_REVIEW_IID = "ci.review_iid"
    const val CI_REVIEW_TYPE = "ci.review_type"
    const val CI_REVIEW_REVIEWERS = "ci.review_reviewers"
    const val CI_REVIEW_STATE = "ci.review_state"
    const val CI_REVIEW_OWNER = "ci.review_owner"

    // GIT REVIEW参数
    const val CI_CREATE_REF = "ci.create_ref"
    const val CI_CREATE_REF_TYPE = "ci.create_type"

    // 流水线基础变量
    const val CI_BUILD_NO = "ci.build_no"
    const val CI_BUILD_NUM = "ci.build_num"
    const val CI_PIPELINE_CREATOR = "ci.pipeline_creator"
    const val CI_PIPELINE_CREATOR_NAME = "ci.pipeline_creator_name"
    const val CI_PIPELINE_MODIFIER = "ci.pipeline_modifier"
    const val CI_PIPELINE_MODIFIER_NAME = "ci.pipeline_modifier_name"
    const val CI_PIPELINE_VERSION = "ci.pipeline_version"
    const val CI_PROJECT_ID = "ci.project_id"
    const val CI_PROJECT_NAME = "ci.project_name"
    const val CI_BUILD_START_TYPE = "ci.build_start_type"
    const val CI_PIPELINE_ID = "ci.pipeline_id"
    const val CI_BUILD_ID = "ci.build_id"
    const val CI_PIPELINE_NAME = "ci.pipeline_name"
    const val CI_WORKSPACE = "ci.workspace"
    const val CI_FAILED_TASKNAMES = "ci.failed_tasknames"
    const val CI_FAILED_TASKS = "ci.failed_tasks"
    const val CI_REMARK = "ci.remark"

    // 流水线Step变量
    const val STEP_NAME = "step.name"
    const val STEP_ID = "step.id"
    const val STEP_RETRY_COUNT_MANUAL = "step.retry-count-manual"
    const val STEP_RETRY_COUNT_AUTO = "step.retry-count-auto"
    const val STEP_STATUS_TEMPLATE = "steps.<step-id>.status"
    const val STEP_OUTCOME_TEMPLATE = "steps.<step-id>.outcome"

    // 流水线Job变量
    const val JOB_NAME = "job.name"
    const val JOB_ID = "job.id"
    const val JOB_OS = "job.os"
    const val JOB_CONTAINER_NETWORK = "job.container.network"
    const val JOB_CONTAINER_NODE_ALIAS = "job.container.node_alias"
    const val JOB_STAGE_ID = "job.stage_id"
    const val JOB_STAGE_NAME = "job.stage_name"
    const val JOB_INDEX = "job.index"
    const val JOB_STATUS_TEMPLATE = "jobs.<job-id>.status"
    const val JOB_OUTCOME_TEMPLATE = "jobs.<job-id>.outcome"

    // 流水线标识， 可选值为 PIPELINE、CREATIVE_STREAM
    const val CI_CATEGORY = "ci.category"
    // 启动时指定的节点信息
    // 节点 ID
    const val CI_NODE_ID = "ci.node_id"
    // 节点名称
    const val CI_NODE_NAME = "ci.node_name"
    // 节点 IP
    const val CI_NODE_IP = "ci.node_ip"

    // TAPD 变量
    const val CI_TAPD_WORKSPACE_ID = "ci.tapd_workspace_id"
    const val CI_TAPD_ID = "ci.tapd_id"
    const val CI_TAPD_PARENT_ID = "ci.tapd_parent_id"
    const val CI_TAPD_PRIORITY_ID = "ci.tapd_priority"
    const val CI_TAPD_OWNER = "ci.tapd_owner"
    const val CI_TAPD_STATUS = "ci.tapd_status"
    const val CI_TAPD_STATUS_ID = "ci.tapd_status_id"
    const val CI_TAPD_WORKITEM_TYPE_ID = "ci.tapd_workitem_type_id"
    const val CI_TAPD_LINK_ID = "ci.tapd_link_id"
    const val CI_TAPD_LINK_TYPE = "ci.tapd_link_type"
    const val CI_EVENT_FROM = "ci.event_from"
    const val CI_EVENT_ID = "ci.event_id"
    const val CI_TAPD_TITLE = "ci.tapd_title"
    // IMATE会话ID
    const val CI_IMATE_SESSION_ID = "ci.imate_session_id"

    // 制品到达触发变量（对齐 REQ-PL-009 接入规范 §4.2）
    // 公共字段
    const val CI_ARTIFACT_REPO_TYPE = "ci.artifact_repo_type"
    const val CI_ARTIFACT_KIND = "ci.artifact_kind"
    // 本次触发的制品数量，单文件 / 镜像为 1
    const val CI_ARTIFACT_COUNT = "ci.artifact_count"
    const val CI_ARTIFACT_SOURCE_PIPELINE = "ci.artifact_source_pipeline"
    const val CI_ARTIFACT_SOURCE_BUILD_ID = "ci.artifact_source_build_id"
    // 单文件字段
    const val CI_ARTIFACT_NAME = "ci.artifact_name"
    const val CI_ARTIFACT_PATH = "ci.artifact_path"
    const val CI_ARTIFACT_SHA256 = "ci.artifact_sha256"
    const val CI_ARTIFACT_SIZE = "ci.artifact_size"
    // 目录字段
    const val CI_ARTIFACT_DIR = "ci.artifact_dir"
    // 镜像字段
    const val CI_ARTIFACT_IMAGE_NAME = "ci.artifact_image_name"
    const val CI_ARTIFACT_IMAGE_TAG = "ci.artifact_image_tag"
    const val CI_ARTIFACT_IMAGE_DIGEST = "ci.artifact_image_digest"
}
