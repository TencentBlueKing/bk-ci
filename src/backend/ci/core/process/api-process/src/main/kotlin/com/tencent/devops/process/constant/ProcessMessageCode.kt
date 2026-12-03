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

package com.tencent.devops.process.constant

/**
 * 流水线微服务模块请求返回状态码
 * 返回码制定规则（0代表成功，为了兼容历史接口的成功状态都是返回0）：
 * 1、返回码总长度为7位，
 * 2、前2位数字代表系统名称（如21代表平台）
 * 3、第3位和第4位数字代表微服务模块（00：common-公共模块 01：process-流水线 02：artifactory-版本仓库 03:dispatch-分发 04：dockerhost-docker机器
 *    05:environment-环境 06：experience-版本体验 07：image-镜像 08：log-日志 09：measure-度量 10：monitoring-监控 11：notify-通知
 *    12：openapi-开放api接口 13：plugin-插件 14：quality-质量红线 15：repository-代码库 16：scm-软件配置管理 17：support-支撑服务
 *    18：ticket-证书凭据 19：project-项目管理 20：store-商店 21： auth-权限 22:sign-签名服务 23:metrics-度量服务 24：external-外部
 *    25：prebuild-预建 26: dispatcher-kubernetes 27：buildless 28: lambda 29: stream  30: worker 31: dispatcher-docker
 *    32: remotedev 35：misc-杂项 50：process-流水线子领域）
 * 4、最后3位数字代表具体微服务模块下返回给客户端的业务逻辑含义（如001代表系统服务繁忙，建议一个模块一类的返回码按照一定的规则制定）
 * 5、系统公共的返回码写在CommonMessageCode这个类里面，具体微服务模块的返回码写在相应模块的常量类里面
 * 6、process 的 2101xxx 号段已冻结，新增错误码使用模块位 50，每 100 个一块分配给子领域，写到同包下对应的子对象：
 *    2150000~2150099 流水线基础 PipelineBaseMessageCode      2150100~2150199 构建执行与引擎 BuildMessageCode
 *    2150200~2150299 模板与实例化 TemplateMessageCode        2150300~2150399 触发器 TriggerMessageCode
 *    2150400~2150499 PAC/YAML/代码库 PacMessageCode          2150500~2150599 公共变量组 VarGroupMessageCode
 *    2150600~2150699 视图/标签/回调/批量任务/复制 PipelineManageMessageCode
 *    2150700~2150799 创作流 CreativeFlowMessageCode          2150800~2150999 预留
 *    领域的块用完后从预留区再申请 100 个一块并登记到上表，同一领域可以有多个不连续的块，50 用完后再申请 51
 * 7、新增文案按领域放在 support-files/i18n/process/<领域>/message_xx.properties，历史文案仍在上级目录的同名文件中，
 *    编译时合并，key 重复会导致编译失败
 * 8、本文件只保留历史错误码，新增错误码不要再写到这里
 *
 * @since: 2023-3-20
 * @version: $Revision$ $Date$ $LastChangedBy$
 *
 */
object ProcessMessageCode {

    // 常量标志 对应code
    const val SYSTEM_VIEW_LABEL = "CONST_PROCESS_VIEW_LABEL_SYSTEM" // "系统视图"
    const val PROJECT_VIEW_LABEL = "CONST_PROCESS_VIEW_LABEL_PROJECT" // "项目视图"
    const val PERSON_VIEW_LABEL = "CONST_PROCESS_VIEW_LABEL_PRIVATE" // "个人视图"
    const val FAVORITE_PIPELINES_LABEL = "CONST_PROCESS_VIEW_LABEL_FAVORITE" // "我的收藏"
    const val MY_PIPELINES_LABEL = "CONST_PROCESS_VIEW_LABEL_MY" // "我的流水线"
    const val ALL_PIPELINES_LABEL = "CONST_PROCESS_VIEW_LABEL_ALL" // "全部流水线"

    const val BK_NON_TIMED_TRIGGER_SKIP = "bkNonTimedTriggerSkip" // 非定时触发，直接跳过
    const val BK_RETRY_TIMED_TRIGGER_SKIP = "bkRetryTimedTriggerSkip" // 重试定时触发的构建，直接跳过
    const val BK_FIRST_STAGE_ENV_NOT_EMPTY = "bkFirstStageEnvNotEmpty" // 第一阶段的环境不能为空
    const val BK_QUALITY_CHECK_SUCCEED = "bkQualityCheckSucceed" // 质量红线({0})检测已通过
    const val BK_QUALITY_CHECK_INTERCEPTED = "bkQualityCheckIntercepted" // 质量红线({0})检测被拦截
    const val BK_QUALITY_TO_BE_REVIEW = "bkQualityToBeReview" // 质量红线({0})待审核!审核人：{1}
    const val BK_POLLING_WAIT_FOR_QUALITY_RESULT = "bkPollingWaitForQualityResult" // 第 {0} 次轮询等待红线结果
    const val BK_QUALITY_CHECK_RESULT = "bkQualityCheckResult" // 检测红线结果
    const val BK_AUDIT_TIMEOUT = "bkAuditTimeout" // 审核超时
    const val BK_AUDIT_RESULT = "bkAuditResult" // 步骤审核结束，审核结果：[{0}]，审核人：{1}

    // 正在处理当前上报的任务, 请稍等。。。
    const val BK_PROCESSING_CURRENT_REPORTED_TASK_PLEASE_WAIT = "bkProcessingCurrentReportedTaskPleaseWait"

    // <viewId>和<viewName>不能同时为空, 填<viewName>时需同时填写参数<isProject>
    const val BK_VIEW_ID_AND_NAME_CANNOT_BE_EMPTY_TOGETHER = "bkViewIdAndNameCannotBeEmptyTogether"

    // 因【Git事件触发】插件中，MR Request Hook勾选了【MR为同源同目标分支时，等待队列只保留最新触发的任务】配置，该次构建已被新触发的构建
    const val BK_TRIGGERED_BY_GIT_EVENT_PLUGIN = "bkTriggeredByGitEventPlugin"
    const val BK_BUILD_IN_REVIEW_STATUS = "bkBuildInReviewStatus" // 项目【{0}】下的流水线【{1}】#{2} 构建处于待审核状态

    // 用户（{0}) 没有流水线({1})的执行权限
    const val BK_USER_NO_PIPELINE_EXECUTE_PERMISSIONS = "bkUserNoPipelineExecutePermissions"
    const val BK_REMOTE_CALL_SOURCE_IP = "bkRemoteCallSourceIp" // 本次远程调用的来源IP是[$sourceIp]
    const val BK_PIPELINE_NAME = "bkPipelineName" // 流水线名称
    const val BK_CREATOR = "bkCreator" // 创建人
    const val BK_TCLS_ENVIRONMENT_MESSAGE = "bkTclsEnvironmentMessage" // 获取 TCLS 环境失败，请检查用户名密码是否正确，错误信息：
    const val BK_TCLS_ENVIRONMENT = "bkTclsEnvironment" // 获取 TCLS 环境失败，请检查用户名密码是 否正确
    const val BK_CONTINUE = "bkContinue" // 继续
    const val BK_OVERRULE = "bkOverrule" // 驳回
    const val BK_TRIGGER = "bkTrigger" // 触发

    const val OK = 0

    const val ERROR_BUILD_TASK_SUBPIPELINEID_NULL = "2101001" // 子流水线id不存在
    const val ERROR_BUILD_TASK_SUBPIPELINEID_NOT_EXISTS = "2101002" // 子流水线不存在
    const val ERROR_PIPELINE_VIEW_MAX_LIMIT = "2101003" // 最多允许同时保存30个视图
    const val ERROR_PIPELINE_VIEW_NOT_FOUND = "2101004" // 视图({0})不存在
    const val ERROR_PIPELINE_VIEW_HAD_EXISTS = "2101005" // 视图({0})已存在
    const val ERROR_DEL_PIPELINE_VIEW_NO_PERM = "2101006" // 用户({0})无权限删除视图({1})
    const val PIPELINE_LIST_LENGTH_LIMIT = "2101007" // 流水线列表长度不能超过100
    const val USER_NEED_PIPELINE_X_PERMISSION = "2101008" // 流水线: 用户无{0}权限
    const val ERROR_PIPELINE_CHANNEL_CODE = "2101009" // 流水线：流水线渠道来源不符合({0})
    const val ERROR_ATOM_NOT_FOUND = "2101010" // 插件不存在
    const val ILLEGAL_PIPELINE_MODEL_JSON = "2101011" // 流水线: 流水线Model不合法
    const val OPERATE_PIPELINE_FAIL = "2101012" // 流水线: 流水线出现异常:{0}
    const val ERROR_PIPELINE_NAME_EXISTS = "2101013" // 流水线: 流水线名称已被使用
    const val ERROR_PIPELINE_TEMPLATE_CAN_NOT_EDIT = "2101014" // 流水线: 模板流水线不支持编辑
    const val ERROR_PIPELINE_NAME_TOO_LONG = "2101015" // 流水线名称过长
    const val ERROR_PIPELINE_IS_EXISTS = "2101016" // 流水线: 流水线已存在
    const val ERROR_QUALITY_TASK_NOT_FOUND = "2101017" // 流水线: 质量红线拦截的任务[{0}]不存在
    const val ERROR_QUALITY_REVIEWER_NOT_MATCH = "2101018" // 流水线: 用户({0})不在审核人员名单中
    const val CANCEL_BUILD_BY_OTHER_USER = "2101019" // 流水线已经被{0}取消构建，请过{1}秒后再试
    const val ERROR_START_BUILD_FREQUENT_LIMIT = "2101020" // 流水线: 不能太频繁启动构建
    const val DENY_START_BY_MANUAL = "2101021" // 流水线: 该流水线不能手动启动
    const val DENY_START_BY_REMOTE = "2101022" // 流水线: 该流水线不能远程触发
    const val ERROR_PARAM_WEBHOOK_ID_NAME_ALL_NULL = "2101023" // Webhook 的ID和名称同时为空
    const val ERROR_RESTORE_PIPELINE_NOT_FOUND = "2101024" // 要还原的流水线不存在，可能已经被删除或还原了
    const val ERROR_PIPELINE_MODEL_NEED_JOB = "2101025" // Stage缺少Job{0}
    const val ONLY_MANAGE_CAN_OPERATE_TEMPLATE = "2101026" // 只有管理员才能操作模板
    const val PIPELINE_SETTING_NOT_EXISTS = "2101027" // 流水线设置不存在
    const val TEMPLATE_NAME_CAN_NOT_NULL = "2101028" // 模板名不能为空字符串
    const val PIPELINE_PARAM_CONSTANTS_DUPLICATE = "2101029" // 流水线变量参数和常量重名
    const val ERROR_TEMPLATE_NAME_IS_EXISTS = "2101030" // 模板名已经存在
    const val TEMPLATE_CAN_NOT_DELETE_WHEN_HAVE_INSTANCE = "2101031" // 模板还存在实例，不允许删除
    const val TEMPLATE_CAN_NOT_DELETE_WHEN_PUBLISH = "2101032" // 已关联到研发商店，请先下架再删除
    const val TEMPLATE_CAN_NOT_DELETE_WHEN_INSTALL = "2101033" // 已安装到其他项目下使用，不能删除
    const val ERROR_TEMPLATE_NOT_EXISTS = "2101034" // 模板不存在
    const val ERROR_SOURCE_TEMPLATE_NOT_EXISTS = "2101035" // 源模板不存在
    const val FAIL_TO_LIST_TEMPLATE_PARAMS = "2101036" // 列举流水线模板参数失败
    const val ONLY_ONE_TRIGGER_JOB_IN_PIPELINE = "2101037" // 流水线只能有一个触发Stage
    const val ERROR_PIPELINE_NOT_EXISTS = "2101038" // 流水线{0}不存在
    const val ERROR_PIPELINE_MODEL_NOT_EXISTS = "2101039" // 流水线的模型不存在
    const val ERROR_PIPELINE_NODEL_CONTAINER_NOT_EXISTS = "2101040" // 流水线的模型中指定构建容器{0}不存在
    const val ERROR_SAVE_PIPELINE_TIMER = "2101041" // 流水线的定时触发器保存失败
    const val ERROR_PIPELINE_JOB_NEED_TASK = "2101042" // Job需要至少有一个任务插件
    const val ERROR_DEL_PIPELINE_TIMER = "2101043" // 流水线{0}的定时触发器删除失败
    const val SVN_NOT_SUPPORT_TAG = "2101044" // SVN do not support tag
    const val ERROR_PIPELINE_REPO_ID_NULL = "2101045" // 仓库ID为空
    const val ERROR_PIPELINE_REPO_NAME_NULL = "2101046" // 仓库名为空
    const val ERROR_PIPELINE_LOCK = "2101047" // 流水线锁定
    const val ILLEGAL_TIMER_CRONTAB = "2101048" // 定时触发器的定时参数[{0}]不合法
    const val ERROR_PIPELINE_QUEUE_FULL = "2101049" // 流水线队列满
    const val USER_NO_PIPELINE_PERMISSION_UNDER_PROJECT = "2101050" // 用户({0})在工程({1})下没有流水线{2}权限
    const val ERROR_PIPELINE_DISPATCH_STORE_IMAGE_CODE_BLANK = "2101051" // 模型中使用了商店镜像，但code为空
    const val ERROR_PIPELINE_DISPATCH_STORE_IMAGE_VERSION_BLANK = "2101052" // 模型中使用了商店镜像，但version为空
    const val ERROR_PIPELINE_DISPATCH_VALUE_BLANK = "2101053" // 模型中非商店蓝盾源/第三方源的镜像value为空
    const val ERROR_PIPELINE_PARAMS_NAME_ERROR = "2101054" // 请使用英文命名流水线变量
    const val ERROR_PIPELINE_STAGE_NO_REVIEW_GROUP = "2101055" // Stage[{0}]准入配置不正确
    const val ERROR_PIPELINE_DESC_TOO_LONG = "2101056" // 流水线描述过长
    const val ILLEGAL_TIMER_INTERVAL_CRONTAB = "2101057" // 定时触发器的定时参数[{0}]不能秒级触发
    const val ERROR_PIPLEINE_INPUT = "2101058" // 流水线: 入参buildId与pipelineId不匹配
    const val MODEL_ATOMCODE_NOT_EXSIT = "2101059" // 流水线内包含插件市场不存在的插件
    const val QUERY_USER_INFO_FAIL = "2101060" // 获取用户信息失败
    const val PROJECT_NOT_EXIST = "2101061" // 项目不存在
    // 流水线: Stage[{0}]的Job[{1}]下的插件[{2}]与该Job的运行环境不匹配，不能运行
    const val ERROR_ATOM_RUN_BUILD_ENV_INVALID = "2101062"
    const val ERROR_TEMPLATE_PIPELINE_IS_INSTANCING = "2101063" // 流水线: 模板下的流水线实例{0}正在更新中，请稍后再试
    const val ERROR_FINALLY_STAGE = "2101064" // 流水线: 每个Model只能包含一个FinallyStage，并且处于最后位置
    const val ERROR_FINALLY_STAGE_JOB_CONDITION = "2101065" // 流水线: finally stage下的[{0}]Job运行条件配置错误: {1}
    const val ERROR_NORMAL_STAGE_JOB_CONDITION = "2101066" // 流水线: 普通stage下的[{0}]Job运行条件配置错误: {0}
    const val ERROR_EMPTY_JOB = "2101067" // 流水线: Model信息不完整，Stage[{0}] Job[{1}]下没有插件
    const val ERROR_PIPELINE_MODEL_TOO_LARGE = "2101068" // 流水线: 流水线模型超限，阈值为[{0}]个字符，请联系发布者

    // 流水线: 流水线下[{0}]的[{1}]数量超限，阈值为[{2}]个，请联系发布者
    const val ERROR_PIPELINE_MODEL_COMPONENT_NUM_TOO_LARGE = "2101069"
    const val ERROR_ATOM_PARAM_VALUE_TOO_LARGE = "2101070" // 流水线: 插件[{0}]的参数[{1}]值超限，阈值为[{2}]个字符，请联系发布者
    const val ERROR_PIPELINE_STAGE_REVIEW_GROUP_NO_USER = "2101072" // Stage[{0}]的审核组[{1}]没有未配置可执行人
    const val ERROR_PIPELINE_STAGE_REVIEW_GROUP_NOT_FOUND = "2101073" // Stage[{0}]的审核组ID[{1}]不存在
    const val ERROR_PIPELINE_STAGE_POSITION_NOT_FOUND = "2101074" // Stage[{0}]的准入准出标识[{1}]不正确
    const val ERROR_PIPELINE_START_WITH_ERROR = "2101075" // 流水线启动准备失败{0}
    const val ERROR_TEMPLATE_NOT_UPDATE = "2101076" // 该模板无法更新
    const val REPOSITORY_ID_AND_NAME_ARE_EMPTY = "2101077" // 仓库ID和仓库名都为空
    const val ERROR_TEMPLATE_VERSION_COUNT_EXCEEDS_LIMIT = "2101078" // 模板的版本数量不能超过{0}个
    const val FAIL_TEMPLATE_UPDATE_NUM_TOO_BIG = "2101079" // 模板实例更新数量[{0}]超过系统规定的最大值{1}，请调整参数或咨询助手
    const val ERROR_START_BUILD_PROJECT_UNENABLE = "2101080" // 项目[{0}]已禁用，不能启动
    const val ERROR_BUILD_EXPIRED_CANT_RETRY = "2101081" // 构建数据已过期，请使用rebuild进行重试/Please use rebuild
    const val ERROR_PIPELINE_STAGE_REVIEW_VARIABLES_OUT_OF_LENGTH = "2101082" // Stage审核参数{0}超出4000长度限制
    const val ERROR_PIPELINE_CAN_NOT_DELETE_WHEN_HAVE_BUILD_RECORD = "2101083" // 流水线版本还存在构建记录，不允许删除
    const val ERROR_JOB_TIME_OUT_PARAM_VAR = "2101084" // Job[{0}]的超时配置的流水线变量[{1}]值[{2}]超出合理范围[{3}](分钟)

    // Job[{0}]的Task[{1}]的超时配置的流水线变量[{2}]值[{3}]超出合理范围[{4}](分钟)
    const val ERROR_TASK_TIME_OUT_PARAM_VAR = "2101085"

    // Job[{0}]的互斥组[{1}]超时配置的流水线变量[{2}]值[{3}]超出合理范围[{4}](分钟)
    const val ERROR_JOB_MUTEX_TIME_OUT_PARAM_VAR = "2101086"
    const val GIT_INVALID = "2101087" // 无效的GIT仓库
    const val TGIT_INVALID = "2101088" // 无效的TGIT仓库
    const val SVN_INVALID = "2101089" // 无效的SVN仓库
    const val GITHUB_INVALID = "2101090" // 无效的GITHUB仓库
    const val P4_INVALID = "2101091" // 无效的p4仓库
    const val GIT_NOT_FOUND = "2101092" // 代码库{0}不存在
    const val NOT_SVN_CODE_BASE = "2101093" // 代码库({0})不是svn代码库
    const val FAIL_TO_GET_SVN_DIRECTORY = "2101094" // 获取Svn目录失败, msg:{0}
    const val ADD_PIPELINE_TIMER_TRIGGER_SAVE_FAIL = "2101095" // 添加流水线的定时触发器保存失败！可能是定时器参数过长！
    const val BUILD_QUEUE_FOR_SINGLE = "2101096" // 排队中: 当前构建正在排队中
    const val ERROR_JOB_MATRIX_YAML_CONFIG_ERROR = "2101097" // Job[{0]的矩阵YAML配置错误:
    const val ERROR_PIPELINE_ID_NOT_PROJECT_PIPELINE = "2101098" // {0} 非 {1} 流水线
    const val ERROR_NO_MATCHING_PIPELINE = "2101099" // 没有找到对应的流水线

    // 子流水线不允许循环调用,循环流水线:projectId:{0},pipelineId:{1}
    const val ERROR_SUB_PIPELINE_NOT_ALLOWED_CIRCULAR_CALL = "2101100"
    const val ERROR_MAX_PIPELINE_COUNT_PER_PROJECT = "2101101" // 该项目最多只能创建{0}条流水线
    const val ERROR_RETRY_3_FAILED = "2101102" // 重试3次失败
    const val ERROR_UPDATE_FAILED = "2101103" // 更新失败: {0}
    const val ERROR_PERMISSION_NOT_PROJECT_MANAGER = "2101104" // {0}非项目{1}管理员
    const val BUILD_QUEUE_FOR_CONCURRENCY = "2101105" // 排队中: 当前构建正在并发组({0})排队中
    const val USER_INSTALL_ATOM_CODE_IS_INVALID = "2101106" // 安装插件失败

    const val ERROR_PAUSE_PIPELINE_IS_RUNNING = "2101107" // 暂停的流水线已开始运行
    const val ERROR_ELEMENT_TOO_LONG = "2101109" // {0} element大小越界
    const val ERROR_RETRY_TASK_IN_CONTAINER_NOT_FINISHED = "2101110" // job非完成态，不能进行重试
    const val ERROR_TIMEOUT_IN_BUILD_QUEUE = "2101111" // 排队超时，取消运行! [{0}]
    const val ERROR_BUILD_TASK_QUALITY_OUT = "2101112" // 质量红线(准出)检测失败
    const val ERROR_TIMEOUT_IN_RUNNING = "2101113" // {0}运行达到({1})分钟，超时结束运行!
    const val ERROR_RETRY_STAGE_NOT_FAILED = "2101114" // stage非失败状态，不能进行重试
    const val ERROR_NO_PARAM_IN_JOB_CONDITION = "2101115" // 请设置Job运行的自定义变量
    const val ERROR_BACKGROUND_SERVICE_TASK_EXECUTION = "2101116" // 后台服务任务执行出错
    const val ERROR_BACKGROUND_SERVICE_RUNNING_ERROR = "2101117" // 后台服务运行出错
    const val ERROR_VIEW_NOT_FOUND_IN_PROJECT = "2101118" // 在项目 {0} 下未找到{1}视图{2}

    const val ERROR_BUILD_TASK_ENV_NAME_IS_NULL = "2101119" // 环境名未初始化
    const val ERROR_BUILD_TASK_ENV_ID_IS_NULL = "2101120" // 环境ID未初始化
    const val ERROR_BUILD_TASK_ENV_NAME_NOT_EXISTS = "2101121" // 以下这些环境名称不存在,请重新修改流水线！$noExistsEnvNames
    const val ERROR_BUILD_TASK_USER_ENV_NO_OP_PRI = "2101122" // 用户没有操作这些环境的权限！环境：$noExistsEnvNames

    // "以下这些环境id不存在,请重新修改流水线！id：
    const val ERROR_BUILD_TASK_USER_ENV_ID_NOT_EXISTS = "2101123"
    const val ERROR_BUILD_TASK_TARGETENV_TYPE_IS_NULL = "2101124" // 支持 目标环境类型: {0}

    const val ERROR_VIEW_GROUP_IS_PROJECT_NO_SAME = "2101125" // 流水线组的视图范围不一致
    const val ERROR_VIEW_EXCEED_THE_LIMIT = "2101126" // 流水线组创建太多了
    const val ERROR_VIEW_DUPLICATE_NAME = "2101127" // 流水线组名称重复
    const val ERROR_VIEW_NAME_ILLEGAL = "2101128" // 流水线组名称不合法
    const val ERROR_DUPLICATE_BUILD_RETRY_ACT = "2101129" // 当前构建正在运行中，请勿重复提交重试请求

    const val ERROR_BUILD_TASK_QUALITY_IN = "2101130" // 质量红线(准入)检测失败
    const val INCORRECT_EXCEL_FORMAT = "2101131" // Excel格式错误，或文件不存在
    const val ERROR_CALLBACK_URL_INVALID = "2101132" // 回调的url非法
    const val USER_NEED_PROJECT_X_PERMISSION = "2101133" // 用户（{0}）无（{1}）项目权限
    const val ERROR_CALLBACK_HISTORY_NOT_FOUND = "2101134" // 回调历史记录({0})不存在
    const val ERROR_CALLBACK_REPLY_FAIL = "2101135" // 回调重试失败
    const val ERROR_CALLBACK_NOT_FOUND = "2101136" // 回调记录({0})不存在
    const val ERROR_CALLBACK_SAVE_FAIL = "2101137" // 创建callback失败,失败原因:{0}

    const val ERROR_PIPELINE_TIMER_SCM_NO_CHANGE = "2101138" // 流水线定时触发时代码没有变更
    const val ERROR_PIPELINE_SUMMARY_NOT_FOUND = "2101139" // 异常：流水线的基础构建数据Summary不存在，请联系管理员
    const val ERROR_PIPELINE_IS_NOT_THE_LATEST = "2101140" // 异常：保存已拒绝，因为保存流水线时已不是最新版本
    const val ERROR_RESTART_EXSIT = "2101141" // 流水线: 待restart构建{0}已在restart中
    const val MAXIMUM_NUMBER_QUEUES_ILLEGAL = "2101142" // 最大排队数量非法
    const val ERROR_VIEW_GROUP_NO_PERMISSION = "2101143" // 没有修改流水线组权限
    const val ERROR_EXPORT_OUTPUT_CONFLICT = "2101144" // 变量名[{0}]来源不唯一，请修改变量名称或增加插件输出命名空间：{1}
    const val ERROR_PIPELINE_DEPENDON_CYCLE = "2101145" // Job[{0}]与Job[{1}]存在循环依赖，请检查Job的依赖配置及引用的变量值
    const val ERROR_PIPELINE_JOBID_EXIST = "2101146" // ({0})的jobId({1})已存在
    const val MAXIMUM_QUEUE_LENGTH_ILLEGAL = "2101147" // 最大排队时长非法
    const val BUILD_MSG_LABEL = "2101148" // 构建信息
    const val BUILD_MSG_MANUAL = "2101149" // 手动触发
    const val BUILD_MSG_TIME = "2101150" // 定时触发
    const val BUILD_MSG_REMOTE = "2101151" // 远程触发
    const val BUILD_MSG_WEBHOOK = "2101152" // webhook触发
    const val BUILD_MSG_SERVICE = "2101153" // 服务触发
    const val BUILD_MSG_PIPELINE = "2101154" // 流水线触发
    const val BUILD_MSG_DESC = "2101155" // 构建信息描述
    const val BUILD_WORKER_DEAD_ERROR = "2101156" // 其他构建进程挂掉的参考信息，自由添加方便打印到日志里
    const val BUILD_AGENT_DETAIL_LINK_ERROR = "2101157" // 构建机Agent详情链接
    const val BUILD_MSG_TRIGGERS = "2101158" // 构建触发

    // 构建进程心跳超时{0}秒
    // \n 可能原因:
    // \n 1. 构建机网络不通，检查构建机网络代理、或所在企业安全鉴权会话是否过期。
    // \n 2. 业务构建进程进程被操作系统或其他程序杀掉，需自查并降低负载后重试。
    // \n 3. 其他参考链接[Link] 其他构建进程挂掉的参考信息，自由添加方便打印卫通日志里
    // \n 4. 平台级故障导致大面积超时。
    const val BK_TIP_MESSAGE = "2101159"
    const val ERROR_GROUP_COUNT_EXCEEDS_LIMIT = "2101160" // 一个项目标签组不能超过10个
    const val ERROR_LABEL_COUNT_EXCEEDS_LIMIT = "2101161" // 同一分组下最多可添加12个标签
    const val ERROR_LABEL_NAME_TOO_LONG = "2101162" // 一个标签最多输入20个字符
    const val ERROR_NO_BUILD_EXISTS_BY_ID = "2101163" // 流水线构建[{0}]不存在
    const val ERROR_NO_PIPELINE_EXISTS_BY_ID = "2101164" // 流水线[{0}]不存在
    const val ERROR_SUBPIPELINE_CYCLE_CALL = "2101165" // 子流水线循环调用
    const val ERROR_NO_STAGE_EXISTS_BY_ID = "2101166" // 构建中Stage[{0}]不存在
    const val ERROR_STAGE_IS_NOT_PAUSED = "2101167" // 构建中Stage[{0}]未处于等待把关状态
    const val ERROR_CONDITION_EXPRESSION_PARSE = "2101168" // 执行条件表达式解析失败
    const val ERROR_TRIGGER_REVIEW_ABORT = "2101169" // 触发审核未通过
    const val ERROR_TRIGGER_NOT_UNDER_REVIEW = "2101170" // 触发不在审核状态中
    const val ERROR_GENERATE_REMOTE_TRIGGER_TOKEN_FAILED = "2101171" // 生成远程触发token失败
    const val ERROR_NO_BUILD_RECORD_FOR_CORRESPONDING_SUB_PIPELINE = "2101172" // 找不到对应子流水线的构建记录
    const val ERROR_NO_CORRESPONDING_SUB_PIPELINE = "2101173" // "找不到对应子流水线"
    const val ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO = "2101174" // 用户（{0}) 无权限获取流水线({1})信息({2})
    const val ERROR_SUB_PIPELINE_PARAM_FILTER_FAILED = "2101175" // 子流水线参数过滤失败
    const val ERROR_NO_PERMISSION_PLUGIN_IN_TEMPLATE = "2101176" // 模版下存在无权限的插件
    const val PIPELINE_ORCHESTRATIONS_NUMBER_ILLEGAL = "2101177" // 流水线编排数量非法
    const val MAXIMUM_NUMBER_CONCURRENCY_ILLEGAL = "2101178" // 最大并发数量非法
    const val GET_PIPELINE_ATOM_INFO_NO_PERMISSION = "2101179" // 无权访问插件{0}的流水线信息，请联系组件管理员
    const val GROUP_IS_EXIST = "2101180" // 分组({0})已存在/group ({0}) is already exist
    const val GROUP_LABEL_IS_EXIST = "2101181" // 分组标签({0})已存在/group label ({0}) is already exist
    const val PIPELINE_BUILD_HAS_ENDED_CANNOT_BE_OPERATE = "2101182" // 流水线: 流水线构建已结束，不能操作
    const val ERROR_NO_PERMISSION_OPERATION_TEMPLATE = "2101183" // 用户没有操作模板的权限

    const val ERROR_NO_PIPELINE_VERSION_EXISTS_BY_ID = "2101184" // 流水线版本[{0}]不存在
    const val ERROR_NO_PIPELINE_DRAFT_EXISTS = "2101185" // 该流水不存在草稿版本
    const val ERROR_OCCURRED_IN_TRANSFER = "2101186" // 转换时出现报错
    const val ERROR_PIPELINE_CONSTANTS_BLANK_ERROR = "2101187" // 常量({0})的取值为空
    const val ERROR_PIPELINE_YAML_FILENAME = "2101188" // 流水线YAML文件后缀{0}不正确
    const val ERROR_PIPELINE_WITH_EMPTY_STAGE = "2101189" // 编辑保存stage不能为空
    const val ERROR_NO_RELEASE_PIPELINE_VERSION = "2101190" // 无发布版本的流水线无法执行

    const val ERROR_TRIGGER_DETAIL_NOT_FOUND = "2101191" // 触发详情{0}不存在
    const val ERROR_TRIGGER_EVENT_NOT_FOUND = "2101192" // 触发事件{0}不存在
    const val ERROR_TRIGGER_TYPE_REPLAY_NOT_SUPPORT = "2101193" // 触发类型{0}不支持重放
    const val ERROR_TRIGGER_REPLAY_PIPELINE_NOT_EMPTY = "2101194" // 重放流水线ID不能为空
    const val ERROR_WEBHOOK_REQUEST_NOT_FOUND = "2101195" // webhook {0} 不存在

    const val ERROR_GET_GIT_PROJECT_INFO = "2101196" // 获取git项目信息失败
    const val ERROR_GET_GIT_MERGE_INFO = "2101197" // 获取mr信息失败
    const val ERROR_GET_GIT_MERGE_REVIEW = "2101198" // 获取mr view信息失败
    const val ERROR_GET_GIT_MERGE_CHANGE = "2101199" // 获取mr change信息失败
    const val ERROR_GET_GIT_FILE_TREE = "2101200" // 获取git文件树失败
    const val ERROR_GET_YAML_CONTENT = "2101201" // 获取yaml文件内容失败
    const val ERROR_GET_GIT_FILE_INFO = "2101202" // 获取文件信息失败
    const val ERROR_CI_YAML_NEED_MERGE_OR_REBASE = "2101203" //
    const val ERROR_DEVNET_TIMEOUT = "2101204" //
    const val UNKNOWN_ERROR = "2101205"
    const val YAML_VIEW_CANNOT_DELETE = "2101206" // 由开启 PAC 模式自动创建，不支持手动修改和删除
    const val YAML_VIEW_CANNOT_UPDATE = "2101207" // 由开启 PAC 模式自动创建，不支持手动添加/移除流水线
    const val YAML_VIEW_CANNOT_BULK_REMOVE = "2101208" // 由开启 PAC 模式自动创建，删除流水线请前往代码库操作
    const val ERROR_GET_COMMIT_INFO = "2101209" // 获取commit信息失败
    const val ERROR_DELETE_YAML_PIPELINE_IN_DEFAULT_BRANCH = "2101210" // 已开启PAC模式,不能删除默认分支yaml关联的流水线
    const val ERROR_YAML_CONTENT_IS_EMPTY = "2101211" // yaml文件内容不能为空
    const val ERROR_YAML_FILE_NAME_FORMAT = "2101212" // yaml文件名格式错误,仅支持yaml、yml后缀和一级子目录
    const val ERROR_PIPELINE_BOUND_YAML = "2101213" // 流水线已绑定文件{0},不能修改
    const val ERROR_PIPELINE_BOUND_REPO = "2101214" // 流水线已绑定代码库{0},不能修改
    const val ERROR_YAML_BOUND_PIPELINE = "2101215" // 文件{0}已绑定流水线{1}
    const val ERROR_YAML_PUSH_NO_REPO_PERMISSION = "2101216" // 发布必须仓库developer以上权限
    const val ERROR_REPO_NO_INIT = "2101217" // 默认分支不存在,请先初始化代码库
    const val ERROR_REPOSITORY_NOT_OAUTH = "2101218" // 当前代码库关联人({0})未进行OAUTH授权，请尝试切换代码库凭证类型
    const val ERROR_VERSION_IS_NOT_UPDATED = "2101219" // 当前代码库关联人({0})未进行OAUTH授权，请尝试切换代码库凭证类型
    const val ERROR_TASK_NOT_ALLOWED_TO_BE_SKIPPED = "2101221" // task不允许被跳过
    const val ERROR_INCORRECT_NOTIFICATION_TYPE = "2101230" // 通知类型配置不正确，请检查
    const val ERROR_INCORRECT_NOTIFICATION_MESSAGE_CONTENT = "2101231" // 通知内容为空，请检查
    const val ERROR_AGENT_REUSE_MUTEX_JOB_NULL = "2101232" // {0}使用流水线构建机复用互斥组需要声明具体的JobId，不能为空
    // 流水线构建机复用互斥组节点 {0} 复用的 {1} 不存在，或非第三方构建机节点
    const val ERROR_AGENT_REUSE_MUTEX_DEP_NULL_NODE = "2101233"

    // 在 {0} 下，构建机复用互斥组节点 {1} 与被复用的 {2} 节点调度类型不同，AgentId和AgentEnv不能互相复用
    const val ERROR_AGENT_REUSE_MUTEX_DEP_ERROR = "2101234"
    const val ERROR_YAML_PUSH_CREATE_BRANCH = "2101235" // 创建分支失败: {0}
    const val ERROR_YAML_PUSH_CREATE_BRANCH_NO_PERMISSION = "2101236" // 用户{0}没有代码库{1}的创建分支权限
    const val ERROR_YAML_PUSH_CREATE_FILE = "2101237" // 创建文件失败: {0}
    const val ERROR_YAML_PUSH_CREATE_FILE_NO_PERMISSION = "2101238" // 用户{0}没有工蜂仓库{1}的创建文件权限
    const val ERROR_YAML_PUSH_CREATE_MERGE_REQUEST = "2101239" // 创建mr失败: {0}
    const val ERROR_YAML_PUSH_CREATE_MERGE_REQUEST_NO_PERMISSION = "2101240" // 用户{0}没有工蜂仓库{1}的创建mr权限
    const val ERROR_GIT_PROJECT_NOT_FOUND_OR_NOT_PERMISSION = "2101241" // 工蜂仓库({0})不存在或没有权限访问
    const val ERROR_TGIT_SERVER_EXCEPTION = "2101242" // 工蜂服务异常

    const val ERROR_TIMER_TRIGGER_SVN_BRANCH_NOT_EMPTY = "2101243" // 定时触发SVN分支不能为空
    const val ERROR_PIPELINE_ELEMENT_CHECK_FAILED = "2101244" // 流水线有效性校验失败
    const val ERROR_TIMER_TRIGGER_REPO_NOT_FOUND = "2101245" // 定时触发代码库不存在
    const val ERROR_TIMER_TRIGGER_NEED_ENABLE_PAC = "2101246" // 定时触发需要流水线开启PAC
    const val ERROR_PIPELINE_TIMER_BRANCH_IS_EMPTY = "2101247" // 流水线定时触发分支为空
    const val ERROR_PIPELINE_TIMER_BRANCH_NO_CHANGE = "2101248" // 定时触发分支{0}代码没有变更
    const val ERROR_PIPELINE_TIMER_BRANCH_NOT_FOUND = "2101249" // 定时触发分支{0}不存在
    const val ERROR_PIPELINE_JOB_ID_FORMAT = "2101250" // 流水线Job:{0}的jobId为空或长度超过{1}位
    const val ERROR_PIPELINE_JOB_CONTROL_NODECURR = "2101251" // 流水线Job:{0}的单节点或总结点并发配置需要为小于1000的正整数
    const val ERROR_PIPELINE_TIMER_BRANCH_UNKNOWN = "2101252" // 定时触发分支{0}未知错误
    const val BK_YAML_BRANCH_TIMER_EMPTY = "bkYamlBranchTimerEmpty" // yaml-branch 为空，未登记定时
    const val BK_YAML_BRANCH_TIMER_WILDCARD = "bkYamlBranchTimerWildcard" // yaml-branch 不支持通配，未登记定时：{0}
    const val BK_YAML_BRANCH_TIMER_DEFAULT_BRANCH = "bkYamlBranchTimerDefaultBranch" // yaml-branch 写在默认分支上，未登记定时
    // yaml-branch（{0}）与当前分支（{1}）不一致，未登记定时
    const val BK_YAML_BRANCH_TIMER_MISMATCH = "bkYamlBranchTimerMismatch"
    const val BUILD_MSG_YAML_BRANCH_TIME = "bkBuildMsgYamlBranchTime" // {0} 分支上的定时触发
    // 分支 {0} 或该分支上的流水线文件不存在，本次不执行
    const val BK_PIPELINE_TIMER_YAML_FILE_MISSING = "bkPipelineTimerYamlFileMissing"
    const val ERROR_PIPELINE_CONDITION_EXPRESSION_TOO_LONG = "2101253" // 自定义条件表达式{0}的长度超过{1}位
    const val ERROR_PIPELINE_BUILD_START_PARAM_NO_EMPTY = "2101254" // 构建启动参数如果必填，不能为空
    const val ERROR_REPEATEDLY_START_VM = "2101255" // 重复启动构建机，当前构建机的状态为：{0}
    const val ERROR_PIPELINE_VARIABLES_OUT_OF_LENGTH = "2101256" // 流水线启动参数{0}超出4000长度限制

    // 在 {0} 下，构建机复用互斥组节点 {1} 与被复用的 {2} 节点前后顺序不明，使用变量需明确前后顺序
    const val ERROR_AGENT_REUSE_MUTEX_VAR_ERROR = "2101257"
    const val ERROR_PIPELINE_RETRY_TIME_INVALID = "2101258" // 构建数据已过期，重试时间不能晚于构建开始时间{0}天以上
    const val ERROR_COMMIT_BRANCH_IS_NOT_EMPTY = "2101259" // 指定分支不能为空
    const val ERROR_NON_LATEST_RELEASE_VERSION = "2101266" // 当前构建版本已不是最新版本，请重新选择版本
    const val ERROR_REPO_HASH_ID_IS_NOT_EMPTY = "2101267" // 代码库信息不能为空

    const val ERROR_TRIGGER_EVENT_BODY_NOT_FOUND = "2101268" // 触发事件体不存在
    const val ERROR_PAC_DEFAULT_BRANCH_FILE_DELETED = "2101269" // 默认分支yaml文件已删除
    const val ERROR_NOT_SUPPORT_REPOSITORY_TYPE_ENABLE_PAC = "2101270" // 仅支持git类型代码库开启PAC
    const val ERROR_NOT_REPOSITORY_PUSH_PERMISSION = "2101271" // 用户 [{0}] 没有仓库 [{1}] PUSH权限

    // 同样的触发参数, 已不满足当前流水线最新版本 {0} 的触发条件, 继续运行可能会产生错误, 确认继续吗
    const val ERROR_TRIGGER_CONDITION_NOT_MATCH = "2101272"
    const val ERROR_RETRY_TASK_IN_STAGE_NOT_RUNNING = "2101273" // stage非运行中状态，不能进行插件级重试
    const val ERROR_FAIL_IF_VARIABLE_INVALID = "2101274" // 参数[{0}]值超过系统限制(4K)，启动失败
    const val ERROR_OP_PIPELINE_NUM_INVALID = "2101275" // 处理的流水线数量[{0}]超过系统规定的最大值{1}，请调整参数或咨询助手
    const val ERROR_RUNNING_PIPELINE_ARCHIVE_INVALID = "2101276" // 流水线[{0}]正在运行中，无法归档
    const val ERROR_RETRY_TASK_NOT_FAILED = "2101277" // 重试的插件不是失败状态，不能进行插件级重试

    // 流水线[<a href="{0}" target="_blank">{1}</a>]分支版本[{2}]不存在
    const val ERROR_NO_PIPELINE_VERSION_EXISTS_BY_BRANCH = "2101278"
    const val ERROR_TASK_REVIEW_NOT_FOUND_OR_NOT_RUNNING = "2101279" // 插件【ID:{0}】不存在或者不是可审核状态
    const val ERROR_USER_NO_PUSH_PERMISSION = "2101280" // 用户[{0}]没有仓库[{1}]的推送权限, 请联系仓库管理员添加权限
    const val ERROR_BUILD_REMARK_MAX_LENGTH = "2101281" // 构建备注最多只能输入{0}个字符
    const val ERROR_MAX_BATCH_GET_BUILD_STATUS_ID_SIZE = "2101282" // 批量获取构建状态buildId数量不能超过{0}\

    // 分支版本不存在异常标题
    const val ERROR_NO_PIPELINE_VERSION_EXISTS_BY_BRANCH_TITLE = "2101283"
    // 分支定时触发未找到可执行的分支版本，本次不执行
    const val ERROR_PIPELINE_TIMER_YAML_BRANCH_VERSION = "2101284"
    const val SCM_REPO_INVALID = "2101285" // 无效的通用仓库

    // URL[{0}]中存在高危端口号
    const val ERROR_CALLBACK_URL_CONTAINS_HIGH_RISK_PORT = "2101286"

    const val ERROR_TEMPLATE_INSTANCE_NEED_PIPELINE_TYPE = "2101287" // 实例化仅支持流水线类型
    const val ERROR_TEMPLATE_PATH_REF_TEMPLATE_NEED_PAC = "2101288" // 模版没有开启PAC不能使用路径引用
    const val ERROR_TEMPLATE_PATH_REF_TEMPLATE_REF_NOT_EMPTY = "2101289" // 路径引用,模板分支不能为空
    const val ERROR_TEMPLATE_TYPE_MODEL_TYPE_NOT_MATCH = "2101290" // 模版类型和编排类型不匹配
    const val ERROR_PIPELINE_RELEASE_MUST_DRAFT_VERSION = "2101291" // 发布流水线时必须使用草稿版本
    const val ERROR_PIPELINE_BASE_VERSION_NOT_FOUND = "2101292" // 未找到基线版本
    const val ERROR_TEMPLATE_YAML_REPOSITORY_NOT_FOUND = "2101293" // 模板YAML文件所属的代码仓库不存在
    const val ERROR_YAML_FOR_TEMPLATE_NOT_FOUND = "2101294" // YAML文件{0}对应的模板不存在
    const val ERROR_TEMPLATE_YAML_VERSION_NOT_FOUND = "2101295" // 分支[{0}]下的文件[{1}]对应的模版版本不存在
    const val ERROR_TEMPLATE_VERSION_BY_ID_NOT_FOUND = "2101296" // 模版{0}对应的版本{1}不存在
    const val ERROR_TEMPLATE_VERSION_BY_PATH_NOT_FOUND = "2101297" // 模版{0}在分支{1}对应的版本不存在
    const val ERROR_TEMPLATE_REF_TYPE = "2101298" // 模版引用templateId和templatePath不能同时为空
    const val ERROR_TEMPLATE_VERSION_NAME_NOT_EMPTY = "2101299" // 模版版本名称不能为空
    const val ERROR_TEMPLATE_VERSION_NOT_FOUND = "2101300" // 模版{0}对应的版本{1}不存在
    const val ERROR_TEMPLATE_NOT_ENABLE_PAC = "2101301" // 模版没有开启PAC,不能通过路径引用查询
    const val ERROR_STATUS_NOT_MATCHED = "2101302" // 状态不匹配,预期状态为{0},实际状态为{1}
    const val ERROR_PIPELINE_NOT_RELATED_TEMPLATE = "2101303" // 流水线没有关联模板
    const val ERROR_TEMPLATE_LATEST_VERSION_NOT_PUBLISHED = "2101304" // 模板{0}的最新状态处于非发布状态
    const val ERROR_TEMPLATE_TYPE_INVALID = "2101305" // 无效的模板类型
    const val ERROR_RECENTLY_INSTALL_TEMPLATE_NOT_EXIST = "2101306" // 模板{0}的最近安装记录不存在
    const val ERROR_LATEST_PUBLISHED_TEMPLATE_NOT_EXIST = "2101307" // 模板{0}的最新发布版本记录不存在
    const val ERROR_TEMPLATE_TRANSFORM_TO_CUSTOM = "2101308" // 模板处于非约束状态，不允许转化自定义
    const val ERROR_TEMPLATE_SETTING_NOT_EXISTS = "2101309" // 模板设置不存在
    const val ERROR_PIPELINE_TRIGGER_CONFIG_STEP_ID_NOT_FOUND = "2101310" // 触发器的StepID不存在
    const val ERROR_TEMPLATE_PATH_REF_PIPELINE_NEED_PAC = "2101311" // 路径引用流水线必须开启PAC
    const val ERROR_TEMPLATE_INSTANCE_NOT_EXISTS = "2101312" // 模板实例不存在
    const val ERROR_TEMPLATE_LATEST_VERSION_CAN_NOT_DELETE = "2101313" // 模板的最新版本不允许删除
    const val ERROR_TEMPLATE_VERSION_NOT_EXISTS = "2101314" // 模板版本记录不存在
    const val ERROR_TEMPLATE_LATEST_VERSION_NOT_EXIST = "2101315" // 模板的最新版本不存在
    const val ERROR_TEMPLATE_LATEST_RELEASED_VERSION_NOT_EXIST = "2101316" // 模板的最新发布版本不存在
    const val ERROR_TEMPLATE_LATEST_PUBLISHED_VERSION_NOT_EXIST = "2101317" // 模板的最新上架研发商店版本不存在
    const val ERROR_PARENTS_TEMPLATE_NOT_EXISTS = "2101318" // 父模板{0}不存在
    const val ERROR_TEMPLATE_VERSION_NAME_DUPLICATION = "2101330" // 版本名称[{0}]已存在，不允许重复
    const val ERROR_TEMPLATE_VERSION_HAS_PUBLISHED = "2101331" // 模板{0}的最新版本已发布
    // variable [xxx][yyy][zzz] 在模版中已定义为常量，不支持实例传入
    const val ERROR_TEMPLATE_INSTANCE_OVERRIDE_CONST = "2101332"
    // 流水线引用的模版文件[{0}]在分支[{1}]不存在或已被删除
    const val ERROR_PIPELINE_REF_TEMPLATE_YAML_FILE_NOT_FOUND = "2101333"
    const val ERROR_DELETE_YAML_TEMPLATE_IN_DEFAULT_BRANCH = "2101334" // 已开启PAC模式,不能删除默认分支yaml关联的模版

    const val ERROR_BUILD_PARAM_COMBINATION_NOT_FOUND = "2101335" // 入参值组合不存在
    const val ERROR_BUILD_PARAM_COMBINATION_NAME_EXIST = "2101336" // 入参值组合名已存在
    const val ERROR_JOB_ID_DUPLICATE = "2101337" // Job ID在流水线下需全局唯一，存在重复ID[$0]的Job，保存失败!
    const val ERROR_STEP_ID_DUPLICATE = "2101338" // Step ID在Job下需全局唯一，Job[$0]下存在重复ID[$1]的Step，保存失败!
    // 历史原因导致当前约束流水线无法确定对应的模版版本,不支持一键回滚
    const val ERROR_PIPELINE_LEGACY_INSTANCE_CANNOT_ROLLBACK = "2101339"
    const val USER_NO_CANCEL_BUILD_PERMISSION = "2101340" // 用户{0}无权取消构建{1},仅限触发人或拥有流水线管理权限的用户可取消
    const val ERROR_INSTANCE_PARAM_PROP_EXCEPTION = "2101341" // 实例化的参数[{0}]属性[{1}]异常,请联系助手分析
    const val ERROR_INSTANCE_PARAM_COUNT_EXCEPTION = "2101342" // 实例化参数数量和模版的参数数量不同,请联系助手分析
    // 历史原因导致当前约束流水线无法确定对应的模版版本,不能直接开启PAC,请到模版实例列表界面升级流水线,明确引用的模版版本后再开启PAC。
    const val ERROR_PIPELINE_LEGACY_INSTANCE_CANNOT_ENABLE_PAC = "2101343"
    // 公共变量组中变量名称长度超限[{0}]，变量名最长64个字符
    const val ERROR_PIPELINE_COMMON_VAR_GROUP_VAR_NAME_TOO_LONG = "2101345"
    // 公共变量组[{0}]中存在冲突变量[{1}]，请调整变量组配置
    const val ERROR_PIPELINE_COMMON_VAR_GROUP_CONFLICT = "2101346"
    // 变量组引用更新失败
    const val ERROR_PIPELINE_COMMON_VAR_GROUP_REFER_UPDATE_FAILED = "2101347"
    // 变量组 {0} 不存在
    const val ERROR_PIPELINE_COMMON_VAR_GROUP_NOT_EXIST = "2101348"
    // 公共变量组({0})已被引用，无法删除
    const val ERROR_PUBLIC_VAR_GROUP_REFERENCED = "2101349"
    // 流水线公共变量组中变量名称({0})已存在
    const val ERROR_PIPELINE_COMMON_VAR_GROUP_VAR_NAME_DUPLICATE = "2101350"
    // 公共变量组YAML解析失败: {0}
    const val ERROR_PUBLIC_VAR_GROUP_YAML_PARSE_FAILED = "2101351"
    // 公共变量组名称必须以英文字母开头，只能包含字母、数字和下划线，长度限制为3-32个字符
    const val ERROR_PUBLIC_VAR_GROUP_YAML_NAME_FORMAT = "2101355"
    // 公共变量名格式不正确[{0}]
    const val ERROR_PUBLIC_VAR_GROUP_YAML_VARIABLE_NAME_FORMAT = "2101358"
    // 公共变量组YAML包含未知字段: {0}
    const val ERROR_PUBLIC_VAR_GROUP_YAML_UNKNOWN_FIELD = "2101359"
    // 公共变量组YAML格式不正确，请检查字段类型
    const val ERROR_PUBLIC_VAR_GROUP_YAML_DESERIALIZE_ERROR = "2101360"

    // 触发事件缓存过期已清理。若需重放，请到代码库操作。
    const val ERROR_TRIGGER_EVENT_EXPIRED = "2101361"
    const val ERROR_TEMPLATE_MIGRATING = "2101362" // 模板迁移中，不能操作
    // 非约束流水线不能保存为约束模式
    const val ERROR_NON_CONSTRAINED_PIPELINE_CANNOT_SAVE_AS_CONSTRAINED = "2101363"
    // 实例化异常：流水线其他变量[{0}]默认值被改成模版默认值,请联系助手分析
    const val ERROR_TEMPLATE_INSTANCE_OPTIONAL_PARAM_OVERRIDDEN = "2101364"
    // YAML文件[{0}]已绑定其他流水线[{1}]，不能重命名
    const val ERROR_PAC_YAML_FILE_BINDTO_OTHER_PIPELINE = "2101365"

    // 回调URL[{0}]指向内网/元数据地址，禁止使用以防止SSRF攻击
    const val ERROR_CALLBACK_URL_INTERNAL_HOST = "2101366"

    const val BUILD_MSG_TRIGGER_EVENT = "2101368" // 通用事件触发
    // 流水线{0}的权限代持人不存在
    const val ERROR_PIPELINE_AUTH_USER_NOT_EXISTS = "2101369"
    // 用户({0})不在流水线({1})的可见范围内
    const val ERROR_PIPELINE_USER_NOT_VISIBLE = "2101370"
    // 模型变量引用表达式不合规：单花括号不得以 context 前缀开头；双花括号须以前缀开头或为合法表达式函数。不合规项：{0}
    const val ERROR_PIPELINE_MODEL_VAR_REF_INVALID = "2101371"
    const val ERROR_TEMPLATE_RESOURCE_DRAFT_VERSION_NOT_EXISTS = "2101372" // 模板草稿版本编排[{0}]记录不存在
    const val ERROR_PIPELINE_IS_NOT_PAC = "2101373" // [{0}]不是PAC流水线
    const val ERROR_TEMPLATE_SETTING_DRAFT_VERSION_NOT_EXISTS = "2101374" // 模板草稿版本设置[{0}]不存在
    // 获取Fork仓库YAML失败：PR触发人[{0}]尚未完成OAUTH授权或没有仓库[{1}]读取权限
    const val ERROR_PAC_FORK_YAML_OAUTH = "2101375"
    // 分支版本[{0}]不存在, 目标分支不存在或流水线引用的Yaml文件[{1}]在分支[{0}]不存在或已被删除
    // 注意: 前端执行预览页(preview.vue)依赖该错误码值展示错误页, 不要修改
    const val ERROR_PIPELINE_REF_YAML_FILE_NOT_FOUND = "2101378"
    // 分支版本[{0}]不存在, 请检查分支版本是否被成功创建
    // 注意: 前端执行预览页(preview.vue)依赖该错误码值展示错误页, 不要修改
    const val ERROR_NOT_FOUND_PIPELINE_VERSION_EXISTS_BY_BRANCH = "2101379"
    const val ERROR_TEMPLATE_VERSION_HAS_DELETED = "2101380" // 模板版本[{0}]已删除

    // 添加公共变量组失败({0})
    const val ERROR_PUBLIC_VAR_GROUP_ADD_FAILED = "2101381"
    // 删除公共变量组({0})失败
    const val ERROR_PUBLIC_VAR_GROUP_DELETE_FAILED = "2101382"
    // 获取流水线变量失败(项目:{0}, 引用ID:{1})
    const val ERROR_PUBLIC_VAR_GROUP_LIST_PIPELINE_VARIABLES_FAILED = "2101384"
    // 获取项目({0})的公共变量组信息失败
    const val ERROR_PUBLIC_VAR_GROUP_LIST_PROJECT_VAR_GROUP_FAILED = "2101385"
    // 公共变量组YAML缺少必填字段: {0}
    const val ERROR_PUBLIC_VAR_GROUP_YAML_MISSING_FIELD = "2101387"
    // 公共变量组YAML格式错误
    const val ERROR_PUBLIC_VAR_GROUP_YAML_FORMAT_ERROR = "2101388"
    // 公共变量组名称({0})已存在
    const val ERROR_PUBLIC_VAR_GROUP_NAME_DUPLICATE_CASE_INSENSITIVE = "2101390"
    // 用户无公共变量组({0})的({1})权限
    const val ERROR_PUBLIC_VAR_GROUP_NO_PERMISSION = "2101391"
    // 变量组引用信息查询失败
    const val ERROR_PIPELINE_COMMON_VAR_GROUP_REFER_QUERY_FAILED = "2101393"
    // 公共变量ID重复[{0}]，请检查引用的变量组
    const val ERROR_PIPELINE_COMMON_VAR_ID_DUPLICATE = "2101394"

    // 流水线基础相关错误码（2101400-2101499）
    // 运行环境操作系统已由{0}变更为{1}，编排中存在不适用于新系统的插件，暂不能保存，不适配插件明细：{2}
    const val ERROR_ATOM_RUN_ENV_OS_INCOMPATIBLE = "2101400"
    // 运行环境操作系统为{0}，编排中存在不适用该系统的插件，暂不能保存，不适配插件明细：{1}
    const val ERROR_ATOM_RUN_ENV_OS_UNSUPPORTED = "2101401"
    // 编排中存在不适用于所在Job构建环境操作系统的插件，暂不能保存，不适配插件明细：{0}
    const val ERROR_ATOM_JOB_OS_INCOMPATIBLE = "2101402"
    // 当前 IMATE 审核组须在 imate 会话点击锁定完成审核。taskId={0}
    const val ERROR_IMATE_STAGE_REVIEW_NOT_LOCKED = "2101403"
    // imate 会话已驳回该 Stage 审核。taskId={0}
    const val ERROR_IMATE_STAGE_REVIEW_REJECTED = "2101404"
    // CDS 审批会话与本次构建绑定的 imate 会话不一致。taskId={0}
    const val ERROR_IMATE_STAGE_REVIEW_SESSION_MISMATCH = "2101405"
    // 查询 imate 审批状态失败。taskId={0}
    const val ERROR_IMATE_STAGE_REVIEW_QUERY_FAILED = "2101406"
    // 未配置 CDS 审批凭证。taskId={0}
    const val ERROR_IMATE_STAGE_REVIEW_NOT_CONFIGURED = "2101407"
    // 无效的创作流 Stage 审核 taskId：{0}
    const val ERROR_IMATE_STAGE_REVIEW_TASK_INVALID = "2101408"
    // 运行环境操作系统不适配插件的明细项：{0} 需要 {1}（所选环境：{2}）
    const val ERROR_ATOM_RUN_ENV_OS_INCOMPATIBLE_ITEM = "2101409"
    // Job构建环境操作系统不适配插件的明细项：Job[{0}]（{1}）中的 {2} 需要 {3}
    const val ERROR_ATOM_JOB_OS_INCOMPATIBLE_ITEM = "2101410"

    // 构建执行相关错误码（2101500-2101599）
    const val ERROR_PIPELINE_START_NODE_NO_PERMISSION = "2101500" // 用户[{0}]没有节点[{1}]的操作权限，无法启动流水线
    const val ERROR_PIPELINE_VERSION_RECYCLED = "2101501" // 流水线版本[{0}]已被回收，无法启动构建，请使用最新版本重试
    const val ERROR_PIPELINE_VERSION_HAS_DELETED = "2101502" // 流水线版本[{0}]已删除
    const val ERROR_ARTIFACT_BKREPO_API = "2101503" // 调用制品库【{0}】接口失败，异常信息: {1}
    const val ERROR_ARTIFACT_TRIGGER_PARAM_INVALID = "2101504" // 插件[{0}]的字段[{1}]不能为空或者无法解析
    const val ERROR_ARTIFACT_TRIGGER_ROOT_PATH = "2101505" // [{0}]路径不能为仓库根目录[/]
    // 平台未配置制品到达触发的回调地址或密钥，插件[{0}]无法生效
    const val ERROR_ARTIFACT_TRIGGER_NOT_CONFIGURED = "2101506"
    const val ERROR_RUNTIME_RESOURCE_NODE_REQUIRED = "2101508" // 运行资源为环境[{0}]，启动时必须指定运行节点
    const val ERROR_RUNTIME_RESOURCE_NODE_UNRESOLVED = "2101509" // {0}[{1}]未找到可用的执行机器，请检查该资源是否已释放
    // {0}[{1}]不属于{2}[{3}]，无法执行，请确认运行节点与运行资源是否匹配
    const val ERROR_RUNTIME_RESOURCE_NODE_NOT_IN_ENV = "2101510"
    // 绑定的运行资源已更换，无法重跑原构建
    const val ERROR_RUNTIME_RESOURCE_ENV_CHANGED = "2101511"
    // 运行资源环境[{0}]下没有可用的运行节点，请确认环境配置后再发布
    const val ERROR_RUNTIME_RESOURCE_ENV_NO_NODE = "2101512"
    // 定时触发选择的运行节点[{0}]不属于运行资源环境[{1}]，请重新选择运行节点后再发布
    const val ERROR_TIMER_TRIGGER_NODE_NOT_IN_ENV = "2101513"
    // 暂时无法确认运行节点是否仍在运行资源环境内，请稍后重试
    const val ERROR_RUNTIME_RESOURCE_NODE_ENV_UNKNOWN = "2101514"
    // 原构建运行的{0}[{1}]不在当前绑定的{2}[{3}]内，无法重跑原构建，请直接执行流水线
    const val ERROR_RUNTIME_RESOURCE_ORIGIN_NODE_NOT_IN_ENV = "2101515"

    // 批量任务
    const val ERROR_PIPELINE_BATCH_TASK_NOT_EXISTS = "2101650" // 流水线批量任务{0}不存在
    const val ERROR_PIPELINE_BATCH_TASK_STATUS_CAN_NOT_DELETE = "2101651" // 流水线批量任务{0}当前状态为{1}，不能删除
    const val ERROR_PIPELINE_BATCH_TASK_DETAIL_NOT_EXISTS = "2101652" // 流水线批量任务明细{0}不存在
    // 流水线批量任务明细{0}当前状态为{1}，不能排除
    const val ERROR_PIPELINE_BATCH_TASK_DETAIL_CAN_NOT_EXCLUDE = "2101653"
    // 流水线批量任务明细{0}当前状态为{1}，不能恢复
    const val ERROR_PIPELINE_BATCH_TASK_DETAIL_CAN_NOT_RESTORE = "2101654"
    const val ERROR_PIPELINE_BATCH_TASK_STATUS_CAN_NOT_EXECUTE = "2101655" // 流水线批量任务{0}当前状态为{1}，不能执行
    const val ERROR_PIPELINE_BATCH_TASK_STATUS_CAN_NOT_SAVE_CONFIG = "2101656" // 流水线批量任务{0}当前状态为{1}，不能保存配置
    const val ERROR_PIPELINE_BATCH_TASK_TYPE_NOT_MATCH = "2101657" // 流水线批量任务{0}类型为{1}，不是{2}
    const val ERROR_PIPELINE_COPY_RESOURCE_NOT_ALL_PROCESSED = "2101658" // 流水线复制任务{0}还有{1}个资源未处理，不能执行
    const val ERROR_PIPELINE_COPY_TASK_CONFIG_NOT_EXISTS = "2101659" // 流水线复制任务{0}没有配置，不能保存资源
    const val ERROR_PIPELINE_COPY_RESOURCE_STRATEGY_EMPTY = "2101660" // 流水线复制任务{0}以下资源还没有处理：{1}
    // 目标项目{0}不存在资源：{1}
    const val ERROR_PIPELINE_COPY_TARGET_RESOURCE_NOT_EXISTS = "2101661"
    // 资源类型{0}，资源名称:{1},使用复制策略{2}时，目标资源不能为空
    const val ERROR_PIPELINE_COPY_TARGET_RESOURCE_EMPTY = "2101662"
    // 目标项目{0}已存在资源：{1}
    const val ERROR_PIPELINE_COPY_TARGET_RESOURCE_EXISTS = "2101663"
    // 资源类型{0},资源名称{1}，不支持复制策略{2}
    const val ERROR_PIPELINE_COPY_RESOURCE_STRATEGY_NOT_SUPPORT = "2101664"
    // 资源类型{0}，资源名称{1}的复制策略不能为空
    const val ERROR_PIPELINE_COPY_RESOURCE_STRATEGY_CAN_NOT_EMPTY = "2101665"
    // 源项目{0}不存在资源：{1}
    const val ERROR_PIPELINE_COPY_SOURCE_RESOURCE_NOT_EXISTS = "2101666"
    // 目标项目{0}创建资源{1}失败：{2}
    const val ERROR_PIPELINE_COPY_TARGET_RESOURCE_CREATE_FAILED = "2101667"
    // 流水线依赖资源迁移失败，以下资源未生成目标映射：{0}
    const val ERROR_PIPELINE_COPY_RESOURCE_MIGRATE_FAILED = "2101668"
    // 流水线依赖资源失败：{0}
    const val ERROR_PIPELINE_COPY_DEPENDENT_RESOURCE_FAILED = "2101669"
    // 流水线复制任务{0}依赖资源不存在：{1}
    const val ERROR_PIPELINE_COPY_DEPENDENT_RESOURCE_NOT_EXISTS = "2101670"
    // 资源类型{0}, 资源名{1}，目标项目不存在同名资源，不能选择资源复用策略
    const val ERROR_PIPELINE_COPY_REUSE_RESOURCE_NOT_EXISTS = "2101671"
    // 资源类型{0}不支持复制策略{1}
    const val ERROR_PIPELINE_COPY_RESOURCE_TYPE_STRATEGY_NOT_SUPPORT = "2101672"
    // 资源类型{0}，资源ID{1}当前状态为{2}，不能确认
    const val ERROR_PIPELINE_COPY_RESOURCE_STATUS_CAN_NOT_CONFIRM = "2101673"
    // 资源类型{0}，资源ID{1}自动完成，不需要确认
    const val ERROR_PIPELINE_COPY_RESOURCE_AUTO_FINISH_CAN_NOT_CONFIRM = "2101674"
    const val ERROR_PIPELINE_BATCH_TASK_NAME_DUPLICATE = "2101675" // 流水线批量任务名称[{0}]已存在，不允许重复
    // 目标项目{0}模板{1}已存在版本名称{2}，不能复制
    const val ERROR_PIPELINE_COPY_TARGET_TEMPLATE_VERSION_NAME_CONFLICT = "2101676"
    // 目标项目{0}模板{1}已存在版本排序号{2}，不能复制
    const val ERROR_PIPELINE_COPY_TARGET_TEMPLATE_VERSION_NUMBER_CONFLICT = "2101677"
    const val ERROR_PIPELINE_BATCH_TASK_STATUS_CAN_NOT_ANALYZE = "2101678" // 流水线批量任务{0}当前状态为{1}，不能分析
    const val ERROR_PIPELINE_BATCH_TASK_STATUS_CAN_NOT_RETRY = "2101679" // 流水线批量任务{0}当前状态为{1}，不能重试
    const val ERROR_PIPELINE_BATCH_TASK_DETAIL_CAN_NOT_RETRY = "2101680" // 流水线批量任务明细{0}当前状态为{1}，不能重试
    const val ERROR_PIPELINE_BATCH_TASK_NOTHING_TO_RETRY = "2101681" // 流水线批量任务{0}没有可重试的失败项

    // 创作流分享授权
    const val ERROR_CREATIVE_FLOW_SHARE_GRANT_NOT_EXISTS = "2101682" // 创作流分享授权不存在或已撤销：{0}#{1}
    const val ERROR_CREATIVE_FLOW_SHARE_SOURCE_NOT_EXISTS = "2101683" // 源创作流不存在：{0}/{1}
    const val ERROR_CREATIVE_FLOW_SHARE_CHANNEL_INVALID = "2101684" // 流水线{0}不是创作流，不支持分享
    const val ERROR_CREATIVE_FLOW_VERSION_NUM_INVALID = "2101685" // 发布版本号格式非法：{0}，正确写法形如 V208
    const val ERROR_CREATIVE_FLOW_VERSION_NUM_NOT_FOUND = "2101686" // 源创作流{0}/{1}不存在已发布的版本号{2}
    const val ERROR_CREATIVE_FLOW_COPY_ENV_OS_NOT_MATCH = "2101687" // 目标环境操作系统({1})与该分享要求的({0})不一致
    const val ERROR_CREATIVE_FLOW_COPY_TARGET_ENV_INVALID = "2101688" // 目标环境不存在或不可用：{0}
    const val ERROR_CREATIVE_FLOW_COPY_TARGET_NOT_TRACED = "2101689" // 目标创作流{0}不是该分享的副本，不允许覆盖
    const val ERROR_CREATIVE_FLOW_COPY_TARGET_NAME_CONFLICT = "2101690" // 目标项目{0}已存在创作流{1}
    const val ERROR_CREATIVE_FLOW_COPY_DEPENDENCIES_NOT_SUPPORT = "2101691" // 暂不支持依赖资源迁移
    const val ERROR_CREATIVE_FLOW_VARIABLE_OVERRIDE_INVALID = "2101692" // 变量{0}不存在或不允许覆盖
    const val ERROR_CREATIVE_FLOW_SHARE_TEAM_PROJECT_NOT_SUPPORT = "2101693" // 项目{0}不是个人项目，团队创作流分享暂未支持
    const val ERROR_CREATIVE_FLOW_SHARE_REVOKE_PARAM_INVALID = "2101694" // 撤销授权须提供 shareId+flowIds 或 talentCode

    // 矩阵Job最大并发数（支持变量）在模板实例化时解析后不在1-MAX之间
    const val ERROR_TEMPLATE_MATRIX_MAX_CONCURRENCY_INVALID = "2101695" // {0} 中 Matrix job「{1}」的最大并发数为 {2}，须为 1-{3} 的整数
    // 矩阵Job最大并发数（支持变量）在运行时启动matrix job时解析后不在1-MAX之间
    const val ERROR_MATRIX_MAX_CONCURRENCY_INVALID = "2101696" // Matrix job「{0}」的最大并发数为 {1}，须为 1-{2} 的整数
    const val ERROR_TRIGGER_REPLAY_BUILD_FAILED = "2101697" // 重新构建未触发构建：{0}
    const val ERROR_TRIGGER_REPLAY_REPO_NO_PERMISSION = "2101698" // 用户[{0}]没有代码库[{1}]的使用权限，无法重放该事件

    const val BK_SUCCESSFULLY_DISTRIBUTED = "bkSuccessfullyDistributed" // 跨项目构件分发成功，共分发了{0}个文件
    const val BK_SUCCESSFULLY_FAILED = "bkSuccessfullyFailed" // 跨项目构件分发失败，
    const val BK_NO_MATCH_FILE_DISTRIBUTE = "bkNoMatchFileDistribute" // 匹配不到待分发的文件: {0}

    // 开始对文件（{0}）执行Gcloud相关操作，详情请去gcloud官方地址查看：
    const val BK_START_PERFORMING_GCLOUD_OPERATION = "bkStartPerformingGcloudOperation"
    const val BK_START_UPLOAD_OPERATION = "bkStartUploadOperation" // 开始执行 \"上传动态资源版本\" 操作
    const val BK_OPERATION_PARAMETERS = "bkOperationParameters" // \"上传动态资源版本\" 操作参数：
    const val BK_QUERY_VERSION_UPLOAD = "bkQueryVersionUpload" // 开始执行 \"查询版本上传 CDN 任务状态\" 操作\n
    const val BK_WAIT_QUERY_VERSION = "bkWaitQueryVersion" // \"等待查询版本上传 CDN 任务状态\" 操作执行完毕: \n

    // \"查询版本上传 CDN 任务状态\" 操作 成功执行完毕\n
    const val BK_OPERATION_COMPLETED_SUCCESSFULLY = "bkOperationCompletedSuccessfully"
    const val BK_FAILED_UPLOAD_FILE = "bkFailedUploadFile" // 上传文件失败:
    const val BK_CREATE_RESOURCE_OPERATION = "bkCreateResourceOperation" // 开始执行 \"创建资源\" 操作\n
    const val BK_CREATE_RESOURCES_OPERATION_PARAMETERS = "bkCreateResourcesOperationParameters" // \"创建资源\" 操作参数：
    const val BK_START_RELEASE_OPERATION = "bkStartReleaseOperation" // 开始执行 \"预发布\" 操作\n
    const val BK_RESPONSE_RESULT = "bkResponseResult" // 预发布单个或多个渠道响应结果:
    const val BK_RECIPIENT_EMPTY = "bkRecipientEmpty" // 收件人为空
    const val BK_EMAIL_NOTIFICATION_CONTENT_EMPTY = "bkEmailNotificationContentEmpty" // 邮件通知内容为空
    const val BK_MESSAGE_SUBJECT_EMPTY = "bkMessageSubjectEmpty" // 邮件主题为空
    const val BK_EXPERIENCE_PATH_EMPTY = "bkExperiencePathEmpty" // 体验路径为空
    const val BK_INCORRECT_NOTIFICATION_METHOD = "bkIncorrectNotificationMethod" // 通知方式不正确

    // 版本体验({0})创建成功
    const val BK_VERSION_EXPERIENCE_CREATED_SUCCESSFULLY = "bkVersionExperienceCreatedSuccessfully"
    const val BK_VIEW_RESULT = "bkViewResult" // 查看结果:
    const val BK_RECEIVER_EMPTY = "bkReceiverEmpty" // Message Receivers is empty(接收人为空)
    const val BK_MESSAGE_CONTENT_EMPTY = "bkMessageContentEmpty" // Message Body is empty(消息内容为空)
    const val BK_EMPTY_TITLE = "bkEmptyTitle" // Message Title is empty(标题为空)
    const val BK_COMPUTER_VIEW_DETAILS = "bkComputerViewDetails" // {0}\n\n电脑查看详情：{1}\n手机查看详情：{2}

    // send enterprise wechat message(发送企业微信消息):\n{0}\nto\n{1}
    const val BK_SEND_WECOM_MESSAGE = "bkSendWecomMessage"
    const val BK_INVALID_NOTIFICATION_RECIPIENT = "bkInvalidNotificationRecipient" // 通知接收者不合法:
    const val BK_WECOM_NOTICE = "bkWecomNotice" // 企业微信通知内容:
    const val BK_SEND_WECOM_CONTENT = "bkSendWecomContent" // 发送企业微信内容: ({0}) 到 {1}
    const val BK_SEND_WECOM_CONTENT_SUCCESSFULLY = "bkSendWecomContentSuccessfully" // 发送企业微信内容: ({0}) 到 {1}成功
    const val BK_SEND_WECOM_CONTENT_FAILED = "bkSendWecomContentFailed" // 发送企业微信内容: ({0}) 到 {1}失败:
    const val BK_PULL_GIT_WAREHOUSE_CODE = "bkPullGitWarehouseCode" // 拉取Git仓库代码
    const val BK_AUTOMATIC_EXPORT_NOT_SUPPORTED = "bkAutomaticExportNotSupported"

    // ### 可以通过 runs-on: macos-10.15 使用macOS公共构建集群。
    const val BK_BUILD_CLUSTERS_THROUGH = "bkBuildClustersThrough"

    // 注意默认的Xcode版本为12.2，若需自定义，请在JOB下自行执行 xcode-select 命令切换 ###
    const val BK_NOTE_DEFAULT_XCODE_VERSION = "bkNoteDefaultXcodeVersion"
    const val BK_PLEASE_USE_STAGE_AUDIT = "bkPleaseUseStageAudit" // 人工审核插件请改用Stage审核 ###
    const val BK_PLUG_NOT_SUPPORTED = "bkPlugNotSupported" // # 注意：不支持插件【{0}({1})】的导出
    const val BK_FIND_RECOMMENDED_REPLACEMENT_PLUG = "bkFindRecommendedReplacementPlug" // 请在蓝盾研发商店查找推荐的替换插件！
    const val BK_OLD_PLUG_NOT_SUPPORT = "bkOldPlugNotSupport" // 内置老插件不支持导出，请使用市场插件 ###
    const val BK_NO_RIGHT_EXPORT_PIPELINE = "bkNoRightExportPipeline" // 用户({0})无权限在工程({1})下导出流水线
    const val BK_PIPELINED_ID = "bkPipelinedId" // # 流水线ID:
    const val BK_EXPORT_TIME = "bkExportTime" // # 导出时间:
    const val BK_EXPORT_SYSTEM_CREDENTIALS = "bkExportSystemCredentials"

    // # 注意：[插件]输入参数可能存在敏感信息，请仔细检查，谨慎分享！！！ \n
    const val BK_SENSITIVE_INFORMATION_IN_PARAMETERS = "bkSensitiveInformationInParameters"

    // # 注意：[插件]Stream不支持蓝盾老版本的插件，请在研发商店搜索新插件替换 \n
    const val BK_STREAM_NOT_SUPPORT = "bkStreamNotSupport"

    // # \n# tips：部分参数导出会存在\[该字段限制导出，请手动填写]\,需要手动指定。原因有:\n
    const val BK_PARAMETERS_BE_EXPORTED = "bkParametersBeExported"
    const val BK_IDENTIFIED_SENSITIVE_INFORMATION = "bkIdentifiedSensitiveInformation" // # ①识别出为敏感信息，不支持导出\n
    const val BK_UNKNOWN_CONTEXT_EXISTS = "bkUnknownContextExists" // # ②部分字段校验格式时存在未知上下文，不支持导出\n
    const val BK_AUTOMATIC_EXPORT_NOT_SUPPORTED_IMAGE = "bkAutomaticExportNotSupportedImage"

    // ###请直接填入镜像(TLinux2.2公共镜像)的URL地址，若存在鉴权请增加 credentials 字段###
    const val BK_ENTER_URL_ADDRESS_IMAGE = "bkEnterUrlAddressImage"
    const val BK_ADMINISTRATOR = "bkAdministrator" // 管理员
    const val BK_QUICK_APPROVAL_MOA = "bkQuickApprovalMoa" // 【通过MOA快速审批】
    const val BK_QUICK_APPROVAL_PC = "bkQuickApprovalPc" // 【通过PC快速审批】
    const val BK_PIPELINE_LOCK_BY_APP = "bkPipelineLockByApp" // 由{0}通过APP禁用
    const val BK_NOT_CONFIRMED_CAN_EXECUTED = "bkNotConfirmedCanExecuted" // 插件 {0} 尚未确认是否可以在工蜂CI执行
    const val BK_CONTACT_PLUG_DEVELOPER = "bkContactPlugDeveloper" // ，请联系插件开发者
    const val BK_CHECK_INTEGRITY_YAML = "bkCheckIntegrityYaml" // 请检查YAML的完整性，或切换为研发商店推荐的插件后再导出
    const val BK_BEE_CI_NOT_SUPPORT = "bkBeeCiNotSupport" // 工蜂CI不支持蓝盾老版本插件
    const val BK_SEARCH_STORE = "bkSearchStore" // 请在研发商店搜索新插件替换

    // # 注意：工蜂CI暂不支持当前类型的构建机
    const val BK_NOT_SUPPORT_CURRENT_CONSTRUCTION_MACHINE = "bkNotSupportCurrentConstructionMachine"
    const val BK_EXPORT = "bkExport" // 的导出,
    const val BK_CHECK_POOL_FIELD = "bkCheckPoolField" // 需检查JOB({0})的Pool字段
    const val BK_CONSTRUCTION_MACHINE_NOT_SUPPORTED = "bkConstructionMachineNotSupported" // # 注意：暂不支持当前类型的构建机

    // # 注意：【{0}】的环境【{1}】在新业务下可能不存在，
    const val BK_NOT_EXIST_UNDER_NEW_BUSINESS = "bkNotExistUnderNewBusiness"

    // 请手动修改成存在的环境，并检查操作系统是否正确
    const val BK_CHECK_OPERATING_SYSTEM_CORRECT = "bkCheckOperatingSystemCorrect"

    // # 注意：【{0}】的节点【{1}】在新业务下可能不存在，
    const val BK_NODE_NOT_EXIST_UNDER_NEW_BUSINESS = "bkNodeNotExistUnderNewBusiness"
    const val BK_PLEASE_MANUALLY_MODIFY = "bkPleaseManuallyModify" // 请手动修改成存在的节点

    // # 注意：【{0}】仅对PCG业务可见，请检查当前业务是否属于PCG！ \n
    const val BK_ONLY_VISIBLE_PCG_BUSINESS = "bkOnlyVisiblePcgBusiness"

    // # 注意：[插件]工蜂CI不支持依赖蓝盾项目的服务（如凭证、节点等），
    const val BK_WORKER_BEE_CI_NOT_SUPPORT = "bkWorkerBeeCiNotSupport"
    const val BK_MODIFICATION_GUIDELINES = "bkModificationGuidelines"
    const val BK_BUILD_INFO = "bkBuildInfo" // 构建信息
    const val BK_DETAIL = "bkDetail" // 详情
    const val BK_BUILD_STATUS = "bkBuildStatus" // 构建状态
    const val BK_BUILD_VARIABLES = "bkBuildVariables" // 构建变量
    const val BK_BUILD_VARIABLES_VALUE = "bkBuildVariablesValue" // 构建变量的值
    const val BK_BUILD_HISTORY = "bkBuildHistory" // 构建历史
    const val BK_PENDING_APPROVAL = "bkPendingApproval" // 步骤等待审核(Pending approval)
    const val BK_REVIEWERS = "bkReviewers" // 待审核人(Reviewers)
    const val BK_REVIEWER = "bkReviewer" // 审核人(Reviewer)
    const val BK_DESCRIPTION = "bkDescription" // 审核说明(Description)
    const val BK_PARAMS = "bkParams" // 审核参数(Params)
    const val BK_AUDIT_RESULTS_APPROVE = "bkAuditResultsApprove" // 审核结果(result)：继续(Approve)
    const val BK_AUDIT_RESULTS_REJECT = "bkAuditResultsReject" // 审核结果(result)：驳回(Reject)
    const val BK_FINAL_APPROVAL = "bkFinalApproval" // 步骤审核结束(Final approval)
    const val BK_REVIEW_COMMENTS = "bkReviewComments" // 审核意见(Review comments)
    const val BK_QUEUE_TIMEOUT = "bkQueueTimeout" // 排队超时(Queue timeout)
    const val BK_JOB_QUEUE_TIMEOUT = "bkJobQueueTimeout" // Job排队超时，请检查并发配置/Queue timeout
    const val BK_TRIGGER_USER = "bkTriggerUser" // 触发人(trigger user)
    const val BK_START_USER = "bkStartUser" // 执行人(start user)

    // [自定义变量全部满足时不运行](Don‘t run it when all the custom variables are matched)
    const val BK_WHEN_THE_CUSTOM_VARIABLES_ARE_ALL_SATISFIED = "bkWhenTheCustomVariablesAreAllSatisfied"

    // [自定义变量全部满足时运行](Run it when all the custom variables are matched)
    const val BK_CUSTOM_VARIABLES_ARE_ALL_SATISFIED = "bkCustomVariablesAreAllSatisfied"
    const val BK_CHECK_TASK_RUN_CONDITION = "bkCheckTaskRunCondition" // 检查插件运行条件/Check Task Run Condition:
    const val BK_TASK_DISABLED = "bkTaskDisabled" // [插件被禁用](Task disabled) = true

    // [只有前面有任务失败时才运行（包括失败自动跳过情况）](Only when a previous task has failed)
    const val BK_ONLY_WHEN_PREVIOUS_TASK_HAS_FAILED = "bkOnlyWhenPreviousTaskHasFailed"

    // [只有前面有任务失败时才运行（不包括失败自动跳过情况）]
    const val BK_ONLY_WHEN_PREVIOUS_TASK_FAILED_EXCEPT_SKIP = "bkOnlyWhenPreviousTaskFailedExceptSkip"

    // [即使前面有插件运行失败也运行，除非被取消才不运行] (Even if a previous task has failed, unless the build was canceled)
    const val BK_IT_DOES_NOT_RUN_UNLESS_IT_IS_CANCELED = "bkItDoesNotRunUnlessItIsCanceled"

    // [即使前面有插件运行失败也运行，即使被取消也运行](Run even if a previous plugin failed, and run even if it was cancelled)
    const val BK_RUNS_EVEN_IF_CANCELED = "bkRunsEvenIfCanceled"
    const val BK_JOB_FAILURE_OR_CANCEL = "bkJobFailureOrCancel" // Job失败或被取消(Job failure or cancel) skip=true
    const val BK_CHECK_JOB_RUN_CONDITION = "bkCheckJobRunCondition" // 检查Job运行条件/Check Job Run Condition:
    const val BK_RELEASE_LOCK = "bkReleaseLock" // 释放互斥组锁(Release Lock)
    const val BK_GET_LOCKED = "bkGetLocked" // 获得锁定(Matched) 锁定期(Exp):
    const val BK_QUEUE_DISABLED = "bkQueueDisabled" // 未开启排队(Queue disabled)

    // 当前排队数(Queuing)[{0}], 已等待(Waiting)[{1}} seconds]
    const val BK_CURRENT_NUMBER_OF_QUEUES = "bkCurrentNumberOfQueues"
    const val BK_QUEUE_FULL = "bkQueueFull" // 队列满(Queue full)
    const val BK_ENQUEUE = "bkEnqueue" // 当前排队数(Queuing)[{0}]. 入队等待(Enqueue)

    // Job#{0}|互斥组Mutex[{1}]|
    const val BK_MUTUALLY_EXCLUSIVE_GROUPS = "bkMutuallyExclusiveGroups"
    const val BK_LOCKED = "bkLocked" // 锁定中(Running)
    const val BK_CLICK = "bkClick" // 查看
    const val BK_CURRENT = "bkCurrent" // 当前(Current)
    const val BK_PREVIOUS_STAGE_CANCEL = "bkPreviousStageCancel" // [上游 Stage 取消时](Previous Stage Cancel):
    const val BK_PREVIOUS_STAGE_FAILED = "bkPreviousStageFailed" // [上游 Stage 失败时](Previous Stage Failed):
    const val BK_PREVIOUS_STAGE_SUCCESS = "bkPreviousStageSuccess" // [上游 Stage 成功时](Previous Stage Success):
    const val BK_UNEXECUTE_TASK = "bkUnexecuteTask" // 终止构建，跳过(UnExecute Task)
    const val BK_CONDITION_INVALID = "bkConditionInvalid" // 执行条件判断失败(Condition Invalid)
    const val BK_STAGE_REVIEW_EMPTY_REVIEWER = "bkStageReviewEmptyViewer" // 由于无审核人，被系统自动驳回
    // 当前审核组 [IMATE] 待审核，请在 imate 会话点击锁定。taskId={0}
    const val BK_IMATE_STAGE_REVIEW_WAITING = "bkImateStageReviewWaiting"
    // imate 锁定审批已通过，继续执行 Stage。taskId={0} approver={1}
    const val BK_IMATE_STAGE_REVIEW_PASSED = "bkImateStageReviewPassed"
    // 拒绝执行 Stage 审核：{0}
    const val BK_IMATE_STAGE_REVIEW_DENIED = "bkImateStageReviewDenied"
    // 创作流审核：{0} #{1} / {2}
    const val BK_IMATE_STAGE_REVIEW_CARD_TITLE = "bkImateStageReviewCardTitle"
    // CDS 锁定卡片 Markdown 正文
    const val BK_IMATE_STAGE_REVIEW_CARD_CONTENT = "bkImateStageReviewCardContent"

    // [SystemLog]收到终止指令(UnExecute PostAction Task)
    const val BK_UNEXECUTE_POSTACTION_TASK = "bkUnexecutePostactionTask"
    const val BK_MAX_PARALLEL = "bkMaxParallel" // 并行上限/Max parallel:
    const val BK_MANUALLY_SKIPPED = "bkManuallySkipped" // 被手动跳过 Manually skipped
    const val BK_EVENT = "bkEvent" // {0}事件
    const val BK_WAREHOUSE_EVENTS = "bkWarehouseEvents" // 仓库事件
    const val BK_CI_DEFAULT_WEBHOOK_TRIGGER_ALIAS = "BK_CI_DEFAULT_WEBHOOK_TRIGGER_ALIAS" // webhook事件
    const val BK_VM_START_ALREADY = "bkVmStartAlready" // 重复启动构建机/VM Start already:
    const val BK_CONTINUE_WHEN_ERROR = "bkContinueWhenError" // 失败自动跳过/continue when error
    const val BK_MUTEX_WAITING = "bkMutexWaiting" // 互斥中(Mutex waiting)
    const val BK_QUEUING = "bkQueuing" // 排队中(Queuing)
    const val BK_PENDING = "bkPending" // 审核中(Pending)
    const val BK_QUALITY_IN = "bkQualityIn" // 质量红线(准入)
    const val BK_QUALITY_OUT = "bkQualityOut" // 质量红线(准出)
    const val BK_BUILD_FINISHED_AND_DENY_PAUSE = "bkBuildFinishedAndDenyPause" // 构建已结束，禁止暂停请求
    const val BK_PIPELINE_RUN_CONDITION_RESULT = "bkPipelineRunConditionResult" // 执行条件计算结果
    const val BK_PIPELINE_RUN_CONDITION_NOT_MATCH = "bkPipelineRunConditionNotMatch" // 执行条件为满足，将跳过
    const val BK_PIPELINE_RUN_CONDITION_WITH_ERROR = "bkPipelineRunConditionWithError" // 执行条件计算报错

    const val BK_AGENT_REUSE_MUTEX = "bkAgentReuseMutex"
    const val BK_AGENT_REUSE_MUTEX_AGENT_ID_NULL = "bkAgentReuseMutexAgentIdNull"
    const val BK_MERGE_PIPELINE_YAML_CREATE_TITLE = "bkMergePipelineYamlCreateTitle" // 新增流水线发布mr标题
    const val BK_MERGE_PIPELINE_YAML_UPDATE_TITLE = "bkMergePipelineYamlUpdateTitle" // 修改流水线发布mr标题
    const val BK_MERGE_TEMPLATE_YAML_CREATE_TITLE = "bkMergeTemplateYamlCreateTitle" // 新增模版发布mr标题
    const val BK_MERGE_TEMPLATE_YAML_UPDATE_TITLE = "bkMergeTemplateYamlUpdateTitle" // 修改模版发布mr标题
    const val BK_MERGE_TEMPLATE_INSTANCE_YAML_TITLE = "bkMergeTemplateInstanceYamlTitle" // 模版实例化标题
    const val BK_BUILD_QUEUE_WAIT_FOR_CONCURRENCY = "bkBuildQueueWaitingForConcurrency" // 并发组配置的排队
    const val BK_CONCURRENCY_SUB_GROUP_EMPTY = "bkConcurrencySubGroupEmpty" // 同一批标识启动时为空
    // {0} 是触发取代的构建链接。拦截器提前取消和启动时的权威去重都会传入。
    const val BK_CONCURRENCY_SUB_GROUP_REPLACED = "bkConcurrencySubGroupReplaced"
    // 启动时的队列对账没有单一触发构建，文案不能带占位符。
    const val BK_CONCURRENCY_QUEUE_SIZE_CANCEL = "bkConcurrencyQueueSizeCancel"
    // 拦截器满员挤出能指向当前构建。与上面拆开，避免对账日志打出未替换的 {0}。
    const val BK_CONCURRENCY_QUEUE_SIZE_CANCEL_BY_BUILD = "bkConcurrencyQueueSizeCancelByBuild"
    const val BK_BUILD_QUEUE_WAIT = "bkBuildQueueWaiting" // 并发配置的排队
    const val BK_BUILD_CANCEL_BY_CONCURRENCY = "bkBuildCancelByConcurrency" // 并发组配置的取消
    const val BK_CANCEL_REASON_MANUAL = "bkCancelReasonManual" // 取消通知原因：手动/API取消
    const val BK_CANCEL_REASON_TIMEOUT = "bkCancelReasonTimeout" // 取消通知原因：超时取消
    const val BK_CANCEL_REASON_PARENT_PIPELINE = "bkCancelReasonParentPipeline" // 取消通知原因：父流水线级联取消，{0}=父取消人，{1}=父取消动作文案
    const val BK_CANCEL_ACTION_TIMEOUT = "bkCancelActionTimeout" // 取消通知父取消动作：超时
    const val BK_CANCEL_ACTION_MANUAL = "bkCancelActionManual" // 取消通知父取消动作：手动/API
    const val BK_BUILD_TASK_RETRY_NOTICE = "bkBuildTaskRetryNotice" // 插件[{0}]执行失败，即将进行第[{1}]次自动重试。失败原因:{2}

    const val BK_PIPELINE_ELEMENT_CHECK_FAILED_MESSAGE = "bkPipelineElementCheckFailedMessage"

    const val BK_TEMPLATE_VERSION_REFACTOR_SUFFIX_DESC = "bkTemplateVersionRefactorSuffixDesc"

    // 没有子流水线执行权限错误标题
    const val BK_NOT_SUB_PIPELINE_EXECUTE_PERMISSION_ERROR_TITLE = "bkNotSubPipelineExecutePermissionErrorTitle"

    // 没有子流水线执行权限错误消息
    const val BK_NOT_SUB_PIPELINE_EXECUTE_PERMISSION_ERROR_MESSAGE = "bkNotSubPipelineExecutePermissionErrorMessage"

    // 用户[xxx] 没有如下子流水线的执行权限，重置授权失败
    const val BK_NOT_SUB_PIPELINE_EXECUTE_PERMISSION_RESET_ERROR_TITLE =
        "bkNotSubPipelineExecutePermissionResetErrorTitle"

    // 权限代持人[xxx]已无当前流水线执行权限，可能是权限已过期或不再负责此流水线，请联系流水线拥有者处理
    const val BK_AUTHOR_NOT_PIPELINE_EXECUTE_PERMISSION = "bkAuthorNotPipelineExecutePermission"

    // 子流水线循环依赖错误标题
    const val BK_SUB_PIPELINE_CIRCULAR_DEPENDENCY_ERROR_TITLE = "bkSubPipelineCircularDependencyErrorTitle"

    // 当前流水线存在循环依赖
    const val BK_CURRENT_SUB_PIPELINE_CIRCULAR_DEPENDENCY_ERROR_MESSAGE =
        "bkCurrentSubPipelineCircularDependencyErrorMessage"

    // 子流水线[xxx]调用了当前流水线，形成循环依赖
    const val BK_SUB_PIPELINE_CIRCULAR_DEPENDENCY_ERROR_MESSAGE =
        "bkSubPipelineCircularDependencyErrorMessage"

    // [xxx]流水线循环调用[xxx]流水线，形成循环依赖
    const val BK_OTHER_SUB_PIPELINE_CIRCULAR_DEPENDENCY_ERROR_MESSAGE =
        "bkOtherSubPipelineCircularDependencyErrorMessage"

    // [<a href={0}>{1}</a>]创建成功,版本:{2}
    const val BK_YAML_PIPELINE_CREATE_SUCCESS = "bkYamlPipelineCreateSuccess"

    // [<a href={0}>{1}</a>]更新成功,版本:{2}
    const val BK_YAML_PIPELINE_UPDATE_SUCCESS = "bkYamlPipelineUpdateSuccess"

    // [<a href={0}>{1}</a>|{2}]重命名成功,{3} → {4}
    const val BK_YAML_PIPELINE_RENAME_SUCCESS = "bkYamlPipelineRenameSuccess"

    // [<a href={0}>{1}</a>]删除版本成功,版本:{2}
    const val BK_YAML_PIPELINE_DELETE_VERSION_SUCCESS = "bkYamlPipelineDeleteVersionSuccess"

    // [{0}]删除成功,流水线ID:{1}
    const val BK_YAML_PIPELINE_DELETE_SUCCESS = "bkYamlPipelineDeleteSuccess"

    // 创建流水线失败
    const val BK_YAML_PIPELINE_CREATE_FAILED = "bkYamlPipelineCreateFailed"

    // [<a href={0}>{1}</a>]更新失败
    const val BK_YAML_PIPELINE_UPDATE_FAILED = "bkYamlPipelineUpdateFailed"

    // [<a href={0}>{1}</a>]重命名失败,{2} → {3}
    const val BK_YAML_PIPELINE_RENAME_FAILED = "bkYamlPipelineRenameFailed"

    // [<a href={0}>{1}</a>]更新失败
    const val BK_YAML_PIPELINE_DEPENDENCY_UPGRADE_FAILED = "bkYamlPipelineDependencyUpgradeFailed"

    // [<a href={0}>{1}</a>]删除版本失败,版本:{2}
    const val BK_YAML_PIPELINE_DELETE_VERSION_FAILED = "bkYamlPipelineDeleteVersionFailed"

    // [<a href={0}>{1}</a>]删除失败
    const val BK_YAML_PIPELINE_DELETE_FAILED = "bkYamlPipelineDeleteFailed"

    // [<a href={0}>{1}</a>]实例化状态更新失败
    const val BK_YAML_PIPELINE_CLOSE_FAILED = "bkYamlPipelineCloseFailed"

    // MR [<a href={0}>{1}</a>]已关闭，变更未发布到默认分支
    const val BK_YAML_INSTANCE_PULL_REQUEST_CLOSED = "bkYamlInstancePullRequestClosed"

    // 自定义模板名称
    const val BK_CUSTOM_PIPELINE_TEMPLATE_NAME = "bkCustomPipelineTemplateName"

    // 研发商店模板名称
    const val BK_MARKET_PIPELINE_TEMPLATE_NAME = "bkMarketPipelineTemplateName"

    // 公共模板名称
    const val BK_PUBLIC_PIPELINE_TEMPLATE_NAME = "bkPublicPipelineTemplateName"

    // 回滚自模板实例化任务，基于版本[xxx]
    const val BK_ROLLBACK_FROM_TEMPLATE_INSTANCE_BASED_ON_VERSION = "bkRollbackFromTemplateInstanceBasedOnVersion"

    // 创作流节点标签
    const val BK_CREATIVE_STREAM_NODE_LABEL = "bkCreativeStreamNodeLabel"

    // 创作流节点描述
    const val BK_CREATIVE_STREAM_NODE_DESC = "bkCreativeStreamNodeDesc"

    // 云桌面触发事件描述
    const val BK_CDS_TRIGGER_DESC = "bkCdsTriggerDesc"

    // 触发事件配置不存在或已下架, 请联系管理员处理
    const val BK_TRIGGER_EVENT_CONFIG_NOT_FOUND_DESC = "bkTriggerEventConfigNotFoundDesc"

    // 云桌面[{0}]不匹配
    const val BK_CDS_NODE_NAME_NOT_MATCH = "bkCdsNodeNameNotMatch"
    // 云桌面[{0}]被排除
    const val BK_CDS_NODE_NAME_IGNORED = "bkCdsNodeNameIgnored"
    // 云桌面触发用户[{0}]不匹配
    const val BK_CDS_USER_NOT_MATCH = "bkCdsUserNotMatch"
    // 云桌面触发用户[{0}]被排除
    const val BK_CDS_USER_IGNORED = "bkCdsUserIgnored"
    // 云桌面变更前归属人[{0}]不匹配
    const val BK_CDS_OLD_OWNER_NOT_MATCH = "bkCdsOldOwnerNotMatch"
    // 云桌面变更前归属人[{0}]被排除
    const val BK_CDS_OLD_OWNER_IGNORED = "bkCdsOldOwnerIgnored"
    // 云桌面变更后归属人[{0}]不匹配
    const val BK_CDS_NEW_OWNER_NOT_MATCH = "bkCdsNewOwnerNotMatch"
    // 云桌面变更后归属人[{0}]被排除
    const val BK_CDS_NEW_OWNER_IGNORED = "bkCdsNewOwnerIgnored"
    // iMate消息[{0}]不匹配会话关键字
    const val BK_IMATE_KEYWORD_NOT_MATCH = "bkImateKeywordNotMatch"

    const val BK_ARTIFACT_TRIGGER_FIELD_WATCH_PIPELINE = "bkArtifactTriggerFieldWatchPipeline" // 监听流水线
    const val BK_ARTIFACT_TRIGGER_FIELD_WATCH_ROOT_PATH = "bkArtifactTriggerFieldWatchRootPath" // 监听根路径
    const val BK_ARTIFACT_TRIGGER_FIELD_IMAGE = "bkArtifactTriggerFieldImage" // 镜像名

    // 创作流启动节点为空
    const val BK_CREATIVE_STREAM_START_TASK_IS_EMPTY = "bkCreativeStreamStartTaskIsEmpty"

    // 定时触发未指定创作节点
    const val BK_CREATIVE_STREAM_TIMER_TRIGGER_NODE_IS_EMPTY = "bkCreativeStreamTimerTriggerNodeIsEmpty"

    // [{0}]创作环境下的创作节点为空
    const val BK_CREATIVE_STREAM_ENV_NODE_IS_EMPTY = "bkCreativeStreamEnvNodeIsEmpty"

    // 定时触发失败通知标题：定时触发失败：{0}
    const val BK_TIMER_TRIGGER_FAILED_NOTIFY_TITLE = "bkTimerTriggerFailedNotifyTitle"

    // 定时触发失败通知内容：流水线[{0}]的定时触发未能执行，原因：{1}
    const val BK_TIMER_TRIGGER_FAILED_NOTIFY_BODY = "bkTimerTriggerFailedNotifyBody"
    // 运行资源类型名，用于拼接重跑校验的报错文案
    const val BK_RUNTIME_RESOURCE_AVATAR = "bkRuntimeResourceAvatar" // 数字分身
    const val BK_RUNTIME_RESOURCE_DESKTOP = "bkRuntimeResourceDesktop" // 云桌面
    const val BK_RUNTIME_RESOURCE_AVATAR_GROUP = "bkRuntimeResourceAvatarGroup" // 数字分身环境
    const val BK_RUNTIME_RESOURCE_DESKTOP_GROUP = "bkRuntimeResourceDesktopGroup" // 云桌面环境
    const val BK_RUNTIME_RESOURCE_NODE = "bkRuntimeResourceNode" // 运行节点
    const val BK_RUNTIME_RESOURCE_ENV = "bkRuntimeResourceEnv" // 运行环境
    // 构建机容器发生重启，构建进程已中断
    const val BK_BUILD_CONTAINER_RESTARTED = "bkBuildContainerRestarted"

    // 用户手动取消构建
    const val BK_BUILD_CANCEL_USER_MANUAL = "bkBuildCancelUserManual"
    // {0} 处在途均已停止
    const val BK_BUILD_CANCEL_USER_IN_FLIGHT_STOPPED = "bkBuildCancelUserInFlightStopped"
    // 用户强制终止构建
    const val BK_BUILD_CANCEL_USER_FORCE_TERMINATE = "bkBuildCancelUserForceTerminate"
    // 用户重启构建，原构建被取消
    const val BK_BUILD_CANCEL_USER_RESTART = "bkBuildCancelUserRestart"
    // 系统服务端取消构建
    const val BK_BUILD_CANCEL_SYSTEM_SERVICE_SHUTDOWN = "bkBuildCancelSystemServiceShutdown"
    // 排队已满，新构建入队导致排队中的构建被自动取消
    const val BK_BUILD_CANCEL_SYSTEM_QUEUE_FULL = "bkBuildCancelSystemQueueFull"
    // 并发组[{0}]互斥，新构建入队导致排队中的构建被自动取消
    const val BK_BUILD_CANCEL_SYSTEM_CONCURRENCY_GROUP = "bkBuildCancelSystemConcurrencyGroup"
    // 并发组[{0}]中有更高优先级的构建等待执行
    const val BK_BUILD_CANCEL_SYSTEM_CONCURRENCY_PRIORITY = "bkBuildCancelSystemConcurrencyPriority"
    // 流水线编排模型不存在，无法启动构建
    const val BK_BUILD_CANCEL_SYSTEM_MODEL_NOT_FOUND = "bkBuildCancelSystemModelNotFound"
    // 流水线被删除，运行中的构建被终止
    const val BK_BUILD_CANCEL_SYSTEM_PIPELINE_DELETED = "bkBuildCancelSystemPipelineDeleted"
    // 构建机 Agent 异常退出，与节点失联
    const val BK_BUILD_CANCEL_SYSTEM_HEARTBEAT_TIMEOUT = "bkBuildCancelSystemHeartbeatTimeout"
    // 所属 Job 超过执行时限 {0}m，步骤被终止
    const val BK_BUILD_CANCEL_SYSTEM_JOB_EXEC_TIMEOUT = "bkBuildCancelSystemJobExecTimeout"
    // Job 排队超时，已被系统终止
    const val BK_BUILD_CANCEL_SYSTEM_JOB_QUEUE_TIMEOUT = "bkBuildCancelSystemJobQueueTimeout"
    // 本次构建随父流水线取消而终止
    const val BK_BUILD_CANCEL_PARENT_PIPELINE = "bkBuildCancelParentPipeline"

    // ---- 构建终态(失败/超时/成功)原因 ----
    // 子流水线执行失败
    const val BK_BUILD_END_FAIL_SUB_PIPELINE = "bkBuildEndFailSubPipeline"
    // 已启用 Fastkill，因「{0}」失败被终止
    const val BK_BUILD_END_FAIL_FAST_KILL = "bkBuildEndFailFastKill"
    // 已启用 Fastkill，因同阶段其他 Job 失败被终止(定位不到引发终止的Job时使用)
    const val BK_BUILD_END_FAIL_FAST_KILL_STAGE = "bkBuildEndFailFastKillStage"
    // Job 互斥组[{0}]未开启排队，被其他构建占用后直接终止
    const val BK_BUILD_END_FAIL_MUTEX_QUEUE_DISABLED = "bkBuildEndFailMutexQueueDisabled"
    // Job 互斥组[{0}]排队失败(排队超时或队列已满)，已被终止
    const val BK_BUILD_END_FAIL_MUTEX_QUEUE = "bkBuildEndFailMutexQueue"
    // Job 异常结束，未产生插件错误信息（Job 失败但归不出具体成因时的兜底文案）
    const val BK_BUILD_END_FAIL_JOB_ABORTED = "bkBuildEndFailJobAborted"
    // 暂停执行期间被终止（执行前暂停后选择终止，插件常无 errorMsg）
    const val BK_BUILD_END_FAIL_PAUSE_TERMINATED = "bkBuildEndFailPauseTerminated"
    // 执行前暂停被终止后的位置状态文案，对齐编排图「暂停/终止」
    const val BK_BUILD_END_STATUS_PAUSE_TERMINATED = "bkBuildEndStatusPauseTerminated"
    // 步骤执行失败（插件失败但未留下错误信息时的兜底文案）
    const val BK_BUILD_END_FAIL_PLUGIN = "bkBuildEndFailPlugin"
    // 质量红线未达标(无指标详情时的兜底文案)
    const val BK_BUILD_END_FAIL_QUALITY = "bkBuildEndFailQuality"
    // {0} 超过阈值 {1}（阈值为上限的指标，如代码坏味道数）
    const val BK_BUILD_END_FAIL_QUALITY_INDICATOR_EXCEED = "bkBuildEndFailQualityIndicatorExceed"
    // {0} 未达到阈值 {1}（阈值为下限的指标，如覆盖率）
    const val BK_BUILD_END_FAIL_QUALITY_INDICATOR_BELOW = "bkBuildEndFailQualityIndicatorBelow"
    // {0} 等 {1} 项质量红线指标未达标
    const val BK_BUILD_END_FAIL_QUALITY_INDICATORS = "bkBuildEndFailQualityIndicators"
    // 本步骤超过执行时限 {0}m
    const val BK_BUILD_END_TIMEOUT_STEP = "bkBuildEndTimeoutStep"
    // 阶段准入审核被驳回，后续阶段不再执行
    const val BK_BUILD_END_STAGE_REVIEW_ABORT = "bkBuildEndStageReviewAbort"

    // ---- 构建运行态(排队中/执行中)详情 ----
    // 执行前暂停无固定处理人名单，由是否具备执行权限决定
    const val BK_BUILD_RUNNING_HANDLER_EXECUTE_PERM = "bkBuildRunningHandlerExecutePerm"
    // 无Job在运行且存在等待中的Job时的当前阶段提示
    const val BK_BUILD_RUNNING_JOB_QUEUING = "bkBuildRunningJobQueuing"
    // 无Job在运行且存在待人工处理项时的当前阶段提示
    const val BK_BUILD_RUNNING_PENDING_MANUAL = "bkBuildRunningPendingManual"
    // 构建机复用互斥，等待被依赖的节点 {0} 调度到具体节点后再进行复用调度
    const val BK_BUILD_RUNNING_AGENT_REUSE_WAIT = "bkBuildRunningAgentReuseWait"
    // 手动触发（运行态卡片补全 START_TYPE_MANUAL 的「手动」）
    const val BK_BUILD_RUNNING_TRIGGER_MANUAL = "bkBuildRunningTriggerManual"
    // 定时触发
    const val BK_BUILD_RUNNING_TRIGGER_TIMER = "bkBuildRunningTriggerTimer"
    // 流水线触发
    const val BK_BUILD_RUNNING_TRIGGER_PIPELINE = "bkBuildRunningTriggerPipeline"
}
