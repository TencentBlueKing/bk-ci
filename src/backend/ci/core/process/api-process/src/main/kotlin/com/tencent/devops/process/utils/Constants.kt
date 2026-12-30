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

package com.tencent.devops.process.utils

const val PIPELINE_VERSION = "BK_CI_PIPELINE_VERSION" // "pipeline.version"
const val PIPELINE_START_PARENT_PROJECT_ID = "BK_CI_PARENT_PROJECT_ID"
const val PIPELINE_START_PARENT_PIPELINE_ID = "BK_CI_PARENT_PIPELINE_ID" // "pipeline.start.parent.pipeline.id"
const val PIPELINE_START_PARENT_PIPELINE_NAME = "BK_CI_PARENT_PIPELINE_NAME"
const val PIPELINE_START_PARENT_BUILD_ID = "BK_CI_PARENT_BUILD_ID" // "pipeline.start.parent.build.id"
const val PIPELINE_START_PARENT_BUILD_NUM = "BK_CI_PARENT_BUILD_NUM"
const val PIPELINE_START_PARENT_BUILD_TASK_ID = "BK_CI_PARENT_BUILD_TASK_ID" // "pipeline.start.parent.build.task.id"
const val PIPELINE_START_PARENT_EXECUTE_COUNT = "BK_CI_PARENT_EXECUTE_COUNT"
const val PIPELINE_START_USER_ID = "BK_CI_START_USER_ID" // "pipeline.start.user.id" , 表示权限代持人
const val PIPELINE_START_USER_NAME = "BK_CI_START_USER_NAME" // "pipeline.start.user.name" , 表示流水线触发人
const val PIPELINE_START_USER_DISPLAY_NAME = "BK_CI_START_USER_DISPLAY_NAME" // 表示流水线触发人展示名称
const val PIPELINE_START_WEBHOOK_USER_ID = "BK_CI_START_WEBHOOK_USER_ID" // "pipeline.start.webhook.user.id"
const val PIPELINE_START_PIPELINE_USER_ID = "BK_CI_START_PIPELINE_USER_ID" // "pipeline.start.pipeline.user.id"
const val PIPELINE_START_SERVICE_USER_ID = "BK_CI_START_SERVICE_USER_ID" // "pipeline.start.service.user.id"
const val PIPELINE_START_MANUAL_USER_ID = "BK_CI_START_MANUAL_USER_ID" // "pipeline.start.manual.user.id"
const val PIPELINE_START_TIME_TRIGGER_USER_ID = "BK_CI_START_TIME_TRIGGER_USER_ID"
const val PIPELINE_START_REMOTE_USER_ID = "BK_CI_START_REMOTE_USER_ID"
const val PIPELINE_START_TRIGGER_EVENT_USER_ID = "BK_CI_START_TRIGGER_EVENT_USER_ID"
const val PIPELINE_START_REMOTE_CLIENT_IP = "BK_CI_START_REMOTE_CLIENT_IP"
const val PIPELINE_START_TYPE = "BK_CI_START_TYPE" // "pipeline.start.type"
const val PIPELINE_START_CHANNEL = "BK_CI_START_CHANNEL" // "pipeline.start.channel"
const val PIPELINE_BUILD_NUM = "BK_CI_BUILD_NUM" // "pipeline.build.num"// 当前构建的唯一标示ID，从1开始自增
const val PIPELINE_BUILD_LAST_UPDATE = "BK_CI_BUILD_LAST_UPDATE" // "pipeline.build.last.update"
const val PIPELINE_BUILD_SVN_REVISION = "BK_CI_BUILD_SVN_REVISION" // "pipeline.build.svn.revision"
const val PIPELINE_BUILD_NUM_ALIAS = "BK_CI_BUILD_NUM_ALIAS"
const val PIPELINE_BUILD_URL = "BK_CI_BUILD_URL"

// 禁用定时触发器参数,当流水线配置这个参数，并且值为true,则禁用定时触发器
const val PIPELINE_TIMER_DISABLE = "BK_CI_TIMER_DISABLE"

// 子流水线运行方式
const val PIPELINE_START_SUB_RUN_MODE = "BK_CI_SUB_PIPELINE_RUN_MODE"

// #8609 子流水线重试同步开关变量（由父步骤插件参数透传，供子构建重试时前置过滤存量调用）
const val PIPELINE_START_SUB_RETRY_SYNC = "BK_CI_SUB_PIPELINE_RETRY_SYNC"

// #8609 多级子流水线重试联动回溯链路（JSON 列表，用于环路/深度保护与日志追溯）
const val PIPELINE_SUB_PIPELINE_RETRY_SYNC_CHAIN = "BK_CI_SUB_PIPELINE_RETRY_SYNC_CHAIN"

// #8609 子流水线调用插件参数名：同步模式下是否开启重试状态回写
const val SUB_PIPELINE_ENABLE_RETRY_SYNC_PARAM = "enableRetrySync"

const val GIT_MR_NUMBER = "BK_CI_GIT_MR_NUMBER" // git_mr_number
const val GITHUB_PR_NUMBER = "BK_CI_GITHUB_PR_NUMBER" // github_pr_number

const val PIPELINE_NAME = "BK_CI_PIPELINE_NAME" // "pipeline.name"
const val PIPELINE_ID = "BK_CI_PIPELINE_ID" // "pipeline.id"
const val WORKSPACE = "WORKSPACE" // "ci.workspace"

const val PIPELINE_TIME_DURATION = "BK_CI_BUILD_TOTAL_TIME" // "pipeline.time.duration"

const val PIPELINE_BUILD_ID = "BK_CI_BUILD_ID" // "pipeline.build.id"
const val PIPELINE_BUILD_DEBUG = "ci.debug"
const val PIPELINE_VMSEQ_ID = "BK_CI_BUILD_JOB_ID" // "pipeline.job.id"
const val PIPELINE_ELEMENT_ID = "BK_CI_BUILD_TASK_ID" // "pipeline.task.id"
const val PIPELINE_TURBO_TASK_ID = "BK_CI_TURBO_ID" // "turbo.task.id"
const val PROJECT_NAME = "BK_CI_PROJECT_NAME" // "project.name"
const val REPORT_DYNAMIC_ROOT_URL = "BK_CI_REPORT_DYNAMIC_ROOT_URL" // "report.dynamic.root.url"

const val PROJECT_NAME_CHINESE = "BK_CI_PROJECT_NAME_CN" // "project.name.chinese"

const val PIPELINE_START_MOBILE = "BK_CI_IS_MOBILE" // "pipeline.start.isMobile"

const val PIPELINE_START_TASK_ID = "BK_CI_START_TASK_ID" // "pipeline.start.task.id"
// 定时触发可以有多个，重放只能靠元素 id 认定当初那一个；记在新构建上，否则再重放时对不上
const val PIPELINE_REPLAY_ORIGIN_TASK_ID = "BK_CI_REPLAY_ORIGIN_TASK_ID"
// 被重放的那个构建。重放出来的是一个新构建，没有这个标记就分不出「重跑历史构建」和「新发起一次构建」
const val PIPELINE_REPLAY_ORIGIN_BUILD_ID = "BK_CI_REPLAY_ORIGIN_BUILD_ID"
const val PIPELINE_TRIGGER_EVENT_ID = "BK_CI_TRIGGER_EVENT_ID"
const val PIPELINE_TRIGGER_DETAIL_ID = "BK_CI_TRIGGER_DETAIL_ID"
const val PIPELINE_RETRY_COUNT = "BK_CI_RETRY_COUNT" // "pipeline.retry.count"
const val PIPELINE_RETRY_BUILD_ID = "BK_CI_RETRY_BUILD_ID" // "pipeline.retry.build.id"
const val PIPELINE_RETRY_START_TASK_ID = "BK_CI_RETRY_TASK_ID" // "pipeline.retry.start.task.id"
const val PIPELINE_RETRY_ALL_FAILED_CONTAINER = "BK_CI_RETRY_ALL_FAILED_CONTAINER"
const val PIPELINE_SKIP_FAILED_TASK = "BK_CI_SKIP_FAILED_TASK"
const val PIPELINE_RETRY_RUNNING_BUILD = "BK_CI_RETRY_RUNNING_BUILD"
const val PIPELINE_RETRY_TASK_IN_STAGE_ID = "BK_CI_RETRY_TASK_IN_STAGE_ID"
const val PIPELINE_RETRY_TASK_IN_CONTAINER_ID = "BK_CI_RETRY_TASK_IN_CONTAINER_ID"

// 矩阵局部重试：目标父矩阵容器ID（存在则表示本次为矩阵组内的局部重试，不做整组重新分裂）
const val PIPELINE_RETRY_MATRIX_GROUP_ID = "BK_CI_RETRY_MATRIX_GROUP_ID"

// 矩阵局部重试：目标子容器ID（为空时配合 PIPELINE_RETRY_ALL_FAILED_CONTAINER 表示重试该矩阵下所有失败子Job）
const val PIPELINE_RETRY_MATRIX_CONTAINER_ID = "BK_CI_RETRY_MATRIX_CONTAINER_ID"

const val BK_CI_BUILD_FAIL_TASKS = "BK_CI_BUILD_FAIL_TASKS"
const val BK_CI_BUILD_FAIL_TASKNAMES = "BK_CI_BUILD_FAIL_TASKNAMES"

const val PIPELINE_VIEW_MY_PIPELINES = "myPipeline"
const val PIPELINE_VIEW_MY_LIST_PIPELINES = "myListPipeline" // 兼容APP , 后面需要干掉
const val PIPELINE_VIEW_FAVORITE_PIPELINES = "collect"
const val PIPELINE_VIEW_ALL_PIPELINES = "allPipeline"
const val PIPELINE_VIEW_UNCLASSIFIED = "unclassified" // 流水线视图未分组
const val PIPELINE_VIEW_RECENT_USE = "recentUse"

const val PIPELINE_MATERIAL_URL = "BK_CI_PIEPLEINE_MATERIAL_URL" // pipeline.material.url
const val PIPELINE_MATERIAL_BRANCHNAME = "BK_CI_PIPELINE_MATERIAL_BRANCHNAME" // pipeline.material.branchName
const val PIPELINE_MATERIAL_ALIASNAME = "BK_CI_PIPELINE_MATERIAL_ALIASNAME" // pipeline.material.aliasName
const val PIPELINE_MATERIAL_NEW_COMMIT_ID = "BK_CI_PIPELINE_MATERIAL_NEW_COMMIT_ID" // pipeline.material.new.commit.id
const val PIPELINE_MATERIAL_NEW_COMMIT_COMMENT =
    "BK_CI_PIPELINE_MATERIAL_NEW_COMMIT_COMMENT" // pipeline.material.new.commit.comment
const val PIPELINE_MATERIAL_NEW_COMMIT_TIMES =
    "BK_CI_PIPELINE_MATERIAL_NEW_COMMIT_TIMES" // pipeline.material.new.commit.times

const val MAJORVERSION = "BK_CI_MAJOR_VERSION" // MajorVersion
const val MINORVERSION = "BK_CI_MINOR_VERSION" // MinorVersion
const val FIXVERSION = "BK_CI_FIX_VERSION" // FixVersion
const val BUILD_NO = "BK_CI_BUILD_NO" // "BuildNo"
const val BUILD_STATUS = "BK_CI_BUILD_STATUS" // "BuildStatus"
const val BK_DOCKER_TARGE_IMAGE_TAG = "BK_DOCKER_TARGE_IMAGE_TAG"
const val BK_DOCKER_TARGE_IMAGE_NAME = "BK_DOCKER_TARGE_IMAGE_NAME"

const val JOB_RETRY_TASK_ID = "job.retry_task_id"

/**
 * 后续新增的变量统一用“BK_CI_大写的变量名称”命名，历史的变量名称统一整改
 */
const val PIPELINE_CREATE_USER = "BK_CI_PIPELINE_CREATE_USER" // "流水线创建用户"
const val PIPELINE_CREATE_USER_NAME = "BK_CI_PIPELINE_CREATE_USER_NAME" // "流水线创建用户名称"
const val PIPELINE_UPDATE_USER = "BK_CI_PIPELINE_UPDATE_USER" // "流水线最后更新用户"
const val PIPELINE_UPDATE_USER_NAME = "BK_CI_PIPELINE_UPDATE_USER_NAME" // "流水线最后更新用户名称"
const val PIPELINE_BUILD_REMARK = "BK_CI_BUILD_REMARK" // "流水线构建备注"
const val PIPELINE_ATOM_NAME = "BK_CI_ATOM_NAME" // "流水线插件名称"
const val PIPELINE_ATOM_CODE = "BK_CI_ATOM_CODE" // "流水线插件代码"
const val PIPELINE_ATOM_VERSION = "BK_CI_ATOM_VERSION" // "流水线插件版本"
const val PIPELINE_TASK_NAME = "BK_CI_TASK_NAME" // "流水线任务名称（步骤名称）"
const val PIPELINE_STEP_ID = "BK_CI_STEP_ID" // "用户自定义ID（上下文标识）"
const val PIPELINE_ATOM_TIMEOUT = "BK_CI_ATOM_TIMEOUT" // "流水线插件超时时间"
const val PIPELINE_DIALECT = "BK_CI_PIPELINE_DIALECT" // 流水线语法风格
const val PIPELINE_FAIL_IF_VARIABLE_INVALID_FLAG = "BK_CI_FAIL_IF_VARIABLE_INVALID_FLAG" // "流水线变量校验失败是否继续执行"

/**
 * 自定义触发材料
 */
const val BK_CI_MATERIAL_ID = "BK_CI_MATERIAL_ID" // 触发材料ID
const val BK_CI_MATERIAL_NAME = "BK_CI_MATERIAL_NAME" // 触发材料名称
const val BK_CI_MATERIAL_URL = "BK_CI_MATERIAL_URL" // 触发材料链接

const val BK_CI_AUTHORIZER = "BK_CI_AUTHORIZER" // 流水线权限代持人

/**
 * 流水线设置-最大排队数量-默认值
 */
const val PIPELINE_SETTING_MAX_QUEUE_SIZE_DEFAULT = 10

/**
 * 流水线插件设置-失败重试最大值
 */
const val TASK_FAIL_RETRY_MAX_COUNT = 5

/**
 * 流水线插件设置-失败重试最小值
 */
const val TASK_FAIL_RETRY_MIN_COUNT = 1

/**
 * 流水线设置-最大排队数量-最小值
 */
const val PIPELINE_SETTING_MAX_QUEUE_SIZE_MIN = 0

/**
 * 流水线设置-最大排队数量-最大值
 */
const val PIPELINE_SETTING_MAX_QUEUE_SIZE_MAX = 200

/**
 * 流水线设置-最大排队时间-默认值 单位:分钟
 */
const val PIPELINE_SETTING_WAIT_QUEUE_TIME_MINUTE_DEFAULT = 1

/**
 * 流水线设置-最大排队时间-最小值 单位:分钟
 */
const val PIPELINE_SETTING_WAIT_QUEUE_TIME_MINUTE_MIN = 1

/**
 * 流水线设置-最大排队时间-默认值 单位:分钟
 */
const val PIPELINE_SETTING_WAIT_QUEUE_TIME_MINUTE_MAX = 1440

/**
 * 流水线设置-插件错误信息入库长度最大值 单位:分钟
 */
const val PIPELINE_TASK_MESSAGE_STRING_LENGTH_MAX = 4000

/**
 * 流水线设置-流水线错误信息入库长度最大值 单位:分钟
 */
const val PIPELINE_MESSAGE_STRING_LENGTH_MAX = 30000

/**
 * 流水线设置-流水线最大任务并发数量-最大值
 */
const val PIPELINE_CON_RUNNING_CONTAINER_SIZE_MAX = 30

/**
 * 流水线设置-矩阵内最大并发数量-默认值
 */
const val PIPELINE_MATRIX_MAX_CON_RUNNING_SIZE_DEFAULT = 5

/**
 * 流水线设置-矩阵内最大并发数量-最大值
 */
const val PIPELINE_MATRIX_CON_RUNNING_SIZE_MAX = 50

/**
 * 流水线设置-Stage内最大分裂后Job数量-最大值
 */
const val PIPELINE_STAGE_CONTAINERS_COUNT_MAX = 256

/**
 * 流水线设置-自定义表达式执行条件的条件长度-最大值
 */
const val PIPELINE_CONDITION_EXPRESSION_LENGTH_MAX = 512

/**
 * 入库VAR表，流水线变量主表 VALUE 列最大长度。
 * 超过该长度的值以文件形式存入制品库，主表只保存大变量引用串（见 [PIPELINE_VARIABLES_OVERFLOW_PREFIX]）。
 */
const val PIPELINE_VARIABLES_STRING_LENGTH_MAX = 4000

/**
 * 大变量单值上限的默认值（UTF-8 字节数，256KB）。超过则不能作为大变量存入制品库。
 *
 * 运行时覆盖：process / engine 配置 `pipeline.variables.largeValueMaxBytes`；
 * 构建机使用同名环境变量、JVM 系统属性或 `.agent.properties`。两边应配成同一个值。
 */
const val PIPELINE_VARIABLES_LARGE_VALUE_MAX_BYTES = 256 * 1024

/**
 * 大变量引用前缀。主表中大变量的值为引用串：
 *
 *     __BK_OVF__:<字符长度>:<写入时的执行次数>:<UTF-8 内容的 sha256 十六进制>
 *
 * 真实值以文件形式存放在制品库（见 [BuildVarOverflowUtils.blobPath]），按需下载。
 */
const val PIPELINE_VARIABLES_OVERFLOW_PREFIX = "__BK_OVF__:"

/**
 * 服务端单次表达式求值会话允许从制品库加载的大变量总字符数上限，默认 2M。
 * 约等于 8 个打满 256KB 的 ASCII 大变量。超过后抛 BuildVarOverflowBudgetExceededException。
 *
 * **运营可配置**：`pipeline.variables.lazyLoad.budgetMax`
 */
const val PIPELINE_VARIABLES_LAZY_LOAD_BUDGET_MAX = 2 * 1024 * 1024

/**
 * 服务端单次求值会话内大变量缓存的最大字符数，默认 1M。
 * 约等于 4 个打满 256KB 的 ASCII 大变量，且不超过预算。
 *
 * **运营可配置**：`pipeline.variables.lazyLoad.cacheMax`
 */
const val PIPELINE_VARIABLES_LAZY_LOAD_CACHE_MAX = 1 * 1024 * 1024

const val PIPELINE_TIME_START = "BK_CI_BUILD_START_TIME" // "pipeline.time.start"

const val PIPELINE_TIME_END = "BK_CI_BUILD_END_TIME" // "pipeline.time.end"

const val PIPELINE_BUILD_MSG = "BK_CI_BUILD_MSG"

const val NODE_AGENT_ID = "BK_CI_NODE_AGENT_ID"

const val NODE_OS = "BK_CI_NODE_OS"

const val NODE_HASH_ID = "BK_CI_NODE_HASH_ID"

const val NODE_ENV_HASH_ID = "BK_CI_NODE_ENV_HASH_ID"

// 运行资源级工作空间，Job 未指定工作空间时回落到该值
const val NODE_WORKSPACE = "BK_CI_NODE_WORKSPACE"

/**
 * 保存流水线编排的最大个数
 */
const val PIPELINE_RES_NUM_MIN = 50

const val KEY_PIPELINE_ID = "pipelineId"

const val KEY_PIPELINE_NAME = "pipelineName"

const val KEY_PROJECT_ID = "projectId"

const val KEY_TEMPLATE_ID = "templateId"

const val KEY_STAGE = "stage"

const val KEY_JOB = "job"

const val KEY_TASK = "task"

const val KEY_TASK_ATOM = "taskAtom"

const val BK_EMPTY_PIPELINE = "bkEmptyPipeline"

const val BK_EMPTY_CREATIVE_STREAM = "bkEmptyCreativeStream"
