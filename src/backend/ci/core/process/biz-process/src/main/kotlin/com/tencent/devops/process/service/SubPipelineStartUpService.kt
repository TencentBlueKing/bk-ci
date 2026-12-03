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

package com.tencent.devops.process.service

import com.tencent.devops.common.api.context.ChannelContext
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.OperationException
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.api.util.EnvUtils
import com.tencent.devops.common.api.util.Watcher
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.log.utils.BuildLogPrinter
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.pipeline.enums.StartType
import com.tencent.devops.common.pipeline.pojo.BuildParameters
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.element.SubPipelineCallElement
import com.tencent.devops.common.pipeline.pojo.element.SubPipelineBuildInfo
import com.tencent.devops.common.pipeline.pojo.element.market.MarketBuildAtomElement
import com.tencent.devops.common.pipeline.pojo.element.market.MarketBuildLessAtomElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.enums.CodeEventType
import com.tencent.devops.common.pipeline.utils.PIPELINE_GIT_EVENT_URL
import com.tencent.devops.common.service.utils.LogUtils
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.common.webhook.pojo.code.PIPELINE_WEBHOOK_EVENT_TYPE
import com.tencent.devops.environment.api.ServiceEnvironmentResource
import com.tencent.devops.environment.pojo.NodeBaseInfo
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.process.bean.PipelineUrlBean
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.constant.ProcessMessageCode.ERROR_SUB_PIPELINE_NOT_ALLOWED_CIRCULAR_CALL
import com.tencent.devops.process.engine.compatibility.BuildParametersCompatibilityTransformer
import com.tencent.devops.process.engine.service.PipelineRepositoryService
import com.tencent.devops.process.engine.service.PipelineRuntimeService
import com.tencent.devops.process.engine.service.PipelineTaskService
import com.tencent.devops.process.engine.service.SubPipelineRefService
import com.tencent.devops.process.engine.service.record.TaskBuildRecordService
import com.tencent.devops.process.permission.PipelinePermissionService
import com.tencent.devops.process.pojo.BuildId
import com.tencent.devops.process.pojo.PipelineId
import com.tencent.devops.process.pojo.pipeline.PipelineBuildParamFormProp
import com.tencent.devops.process.pojo.pipeline.PipelineResourceVersion
import com.tencent.devops.process.pojo.pipeline.ProjectBuildId
import com.tencent.devops.process.pojo.pipeline.SubPipelineStatus
import com.tencent.devops.process.service.builds.PipelineBuildFacadeService
import com.tencent.devops.process.service.pipeline.PipelineBuildService
import com.tencent.devops.process.service.template.TemplateFacadeService
import com.tencent.devops.process.utils.PIPELINE_START_SUB_RETRY_SYNC
import com.tencent.devops.process.utils.PIPELINE_START_SUB_RUN_MODE
import com.tencent.devops.process.utils.PIPELINE_START_CHANNEL
import com.tencent.devops.process.utils.PIPELINE_START_PARENT_BUILD_ID
import com.tencent.devops.process.utils.PIPELINE_START_PARENT_BUILD_NUM
import com.tencent.devops.process.utils.PIPELINE_START_PARENT_BUILD_TASK_ID
import com.tencent.devops.process.utils.PIPELINE_START_PARENT_EXECUTE_COUNT
import com.tencent.devops.process.utils.PIPELINE_START_PARENT_PIPELINE_ID
import com.tencent.devops.process.utils.PIPELINE_START_PARENT_PIPELINE_NAME
import com.tencent.devops.process.utils.PIPELINE_START_PARENT_PROJECT_ID
import com.tencent.devops.process.utils.PIPELINE_START_PIPELINE_USER_ID
import com.tencent.devops.process.utils.PIPELINE_START_USER_ID
import com.tencent.devops.process.utils.PIPELINE_START_USER_NAME
import com.tencent.devops.process.utils.PipelineVarUtil
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import jakarta.ws.rs.core.Response

@Suppress("LongParameterList", "ComplexMethod", "ReturnCount", "NestedBlockDepth")
@Service
class SubPipelineStartUpService @Autowired constructor(
    private val pipelineRepositoryService: PipelineRepositoryService,
    private val pipelineListFacadeService: PipelineListFacadeService,
    private val pipelineBuildFacadeService: PipelineBuildFacadeService,
    private val buildVariableService: BuildVariableService,
    private val pipelineBuildService: PipelineBuildService,
    private val pipelineRuntimeService: PipelineRuntimeService,
    private val subPipelineStatusService: SubPipelineStatusService,
    private val pipelineTaskService: PipelineTaskService,
    private val buildParamCompatibilityTransformer: BuildParametersCompatibilityTransformer,
    private val pipelinePermissionService: PipelinePermissionService,
    private val pipelineUrlBean: PipelineUrlBean,
    private val templateFacadeService: TemplateFacadeService,
    private val subPipelineRefService: SubPipelineRefService,
    private val taskBuildRecordService: TaskBuildRecordService,
    private val subPipelineRetryAttachService: SubPipelineRetryAttachService,
    private val buildLogPrinter: BuildLogPrinter,
    private val client: Client
) {

    companion object {
        private val logger = LoggerFactory.getLogger(SubPipelineStartUpService::class.java)
        private const val SYNC_RUN_MODE = "syn"
    }

    /**
     * 启动子流水线方法，带入子流水线运行参数
     * @param projectId 流水线所在项目的ID，只能启动同一个项目下的子流水线
     * @param parentPipelineId 启动子流水线的流水线ID
     * @param buildId 本次流水线构建的ID
     * @param callPipelineId 子流水线ID
     * @param taskId 本次构建任务的ID
     * @param runMode 子流水线运行方式
     * @param values 子流水线启动参数
     */
    fun callPipelineStartup(
        projectId: String,
        parentPipelineId: String,
        buildId: String,
        callProjectId: String = "",
        callPipelineId: String,
        atomCode: String,
        taskId: String,
        runMode: String,
        channelCode: ChannelCode? = null,
        values: Map<String, String>,
        executeCount: Int?,
        branch: String?,
        enableRetrySync: Boolean? = null
    ): Result<ProjectBuildId> {
        val fixProjectId = callProjectId.ifBlank { projectId }
        // #8609 同项目调用与内置插件 SubPipelineCallAtom 入口：若命中子流水线重试绑定凭证，
        // 跳过新建子构建，直接返回正在重试的原 subBuildId 供插件继续轮询。
        tryAttachExistingSubBuild(
            parentProjectId = projectId,
            parentPipelineId = parentPipelineId,
            parentBuildId = buildId,
            callProjectId = fixProjectId,
            callPipelineId = callPipelineId,
            taskId = taskId,
            runMode = runMode,
            executeCount = executeCount
        )?.let { return it }

        // PAC子流水线相关的参数
        val yamlParams = mutableMapOf<String, BuildParameters>()
        // 获取分支版本Model
        val subPipelineResource = getBranchVersionResource(
            projectId = fixProjectId,
            pipelineId = callPipelineId,
            branch = branch,
            yamlParams = yamlParams
        )
        // 通过 runVariables获取 userId 和 channelCode
        val runVariables = buildVariableService.getAllVariable(projectId, parentPipelineId, buildId)
        val userId =
            runVariables[PIPELINE_START_USER_ID] ?: runVariables[PipelineVarUtil.newVarToOldVar(PIPELINE_START_USER_ID)]
                ?: "null"
        val triggerUser =
            runVariables[PIPELINE_START_USER_NAME] ?: runVariables[
                PipelineVarUtil.newVarToOldVar(
                    PIPELINE_START_USER_NAME
                )
            ]
                ?: userId

        logger.info(
            "[$buildId]|callPipelineStartup|$userId|$triggerUser|$fixProjectId|$callProjectId" +
                "|$projectId|$parentPipelineId|$callPipelineId|$taskId"
        )
        val callChannelCode = channelCode ?: ChannelCode.valueOf(
            runVariables[PIPELINE_START_CHANNEL]
                ?: return I18nUtil.generateResponseDataObject(
                    messageCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                    params = arrayOf(buildId),
                    language = I18nUtil.getLanguage(userId)
                )
        )
        // 获取子流水线启动参数
        val startParams = mutableMapOf<String, String>()
        values.forEach {
            startParams[it.key] = parseVariable(it.value, runVariables)
        }
        // 子流水线启动时补充pac相关参数
        yamlParams.map { (key, value) -> key to value.value.toString() }.forEach {
            startParams.putIfAbsent(it.first, it.second)
        }

        val existPipelines = HashSet<String>()
        existPipelines.add(parentPipelineId)
        val watcher = Watcher("subPipeline start up")
        try {
            watcher.start("start check circular dependency")
            if (subPipelineResource == null &&
                    subPipelineRefService.exists(
                        projectId = projectId,
                        pipelineId = parentPipelineId,
                        subProjectId = fixProjectId,
                        subPipelineId = callPipelineId
                    )
            ) {
                // 链路已归档(分支版本resource仍需校验，后续优化)，则说明不存在递归调用的情况
                logger.info(
                    "pipeline link already verified|" +
                            "[$projectId|$parentPipelineId]->[$fixProjectId|$callPipelineId]"
                )
            } else {
                checkSub(
                    atomCode = atomCode,
                    projectId = fixProjectId,
                    pipelineId = callPipelineId,
                    existPipelines = existPipelines,
                    pipelineResource = subPipelineResource
                )
            }
        } catch (e: OperationException) {
            return I18nUtil.generateResponseDataObject(
                messageCode = ProcessMessageCode.ERROR_SUBPIPELINE_CYCLE_CALL,
                language = I18nUtil.getLanguage(userId)
            )
        } finally {
            watcher.stop()
            LogUtils.printCostTimeWE(watcher)
        }

        val subBuildId = subPipelineStartup(
            userId = userId,
            projectId = fixProjectId,
            parentProjectId = projectId,
            parentPipelineId = parentPipelineId,
            parentBuildId = buildId,
            parentTaskId = taskId,
            pipelineId = callPipelineId,
            channelCode = callChannelCode,
            parameters = startParams,
            triggerUser = triggerUser,
            runMode = runMode,
            parentExecuteCount = executeCount,
            pipelineResource = subPipelineResource,
            branch = branch,
            enableRetrySync = enableRetrySync
        )
        if (runMode == SYNC_RUN_MODE) {
            subPipelineStatusService.onStart(subBuildId.id)
        }

        return Result(
            ProjectBuildId(
                id = subBuildId.id,
                projectId = fixProjectId,
                buildNum = subBuildId.num
            )
        )
    }

    /**
     * #8609 在父构建所属集群解析当前父步骤是否开启了子流水线重试同步开关（同步模式 + enableRetrySync == true）。
     */
    fun isParentTaskRetrySyncEnabled(
        parentProjectId: String,
        parentBuildId: String,
        parentTaskId: String,
        runMode: String
    ): Boolean {
        if (runMode != SYNC_RUN_MODE) return false
        val parentTask = runCatching {
            pipelineTaskService.getByTaskId(
                transactionContext = null,
                projectId = parentProjectId,
                buildId = parentBuildId,
                taskId = parentTaskId
            )
        }.getOrNull() ?: return false
        return SubPipelineRetryAttachService.isRetrySyncEnabled(parentTask)
    }

    /**
     * #8609 尝试复用由「子流水线重试联动」绑定的原重试子构建：
     * 仅在同步模式且校验并一次性消费绑定凭证后生效；命中后不启动新子构建，
     * 仅刷新本次执行记录的 subPipelineBuildInfo 并打印可追溯日志，直接返回原 ProjectBuildId 供插件轮询。
     */
    fun tryAttachExistingSubBuild(
        parentProjectId: String,
        parentPipelineId: String,
        parentBuildId: String,
        callProjectId: String,
        callPipelineId: String,
        taskId: String,
        runMode: String,
        executeCount: Int?
    ): Result<ProjectBuildId>? {
        if (runMode != SYNC_RUN_MODE) return null
        val fixCallProjectId = callProjectId.ifBlank { parentProjectId }
        val actualExecuteCount = executeCount ?: 1
        val parentTask = pipelineTaskService.getByTaskId(
            transactionContext = null,
            projectId = parentProjectId,
            buildId = parentBuildId,
            taskId = taskId
        ) ?: return null
        val attach = subPipelineRetryAttachService.consumeAttachInfo(
            parentProjectId = parentProjectId,
            parentBuildId = parentBuildId,
            parentTaskId = taskId,
            actualExecuteCount = actualExecuteCount,
            callProjectId = fixCallProjectId,
            callPipelineId = callPipelineId,
            taskSubProjectId = parentTask.subProjectId,
            taskSubBuildId = parentTask.subBuildId
        ) ?: return null

        taskBuildRecordService.updateTaskRecord(
            projectId = parentProjectId,
            pipelineId = parentPipelineId,
            buildId = parentBuildId,
            taskId = taskId,
            executeCount = actualExecuteCount,
            taskVar = mapOf(
                Element::subPipelineBuildInfo.name to SubPipelineBuildInfo(
                    projectId = attach.subProjectId,
                    pipelineId = attach.subPipelineId,
                    buildId = attach.subBuildId,
                    pipelineName = attach.subPipelineName,
                    buildNum = attach.subBuildNum
                )
            ),
            buildStatus = null,
            operation = "attachSubPipelineRetry#$taskId",
            timestamps = null
        )

        val subBuildNumLabel = attach.subBuildNum?.let { "#$it" } ?: attach.subBuildId
        val operatorLabel = attach.operator?.takeIf { it.isNotBlank() } ?: "-"
        val detailUrl = "/console/pipeline/${attach.subProjectId}/${attach.subPipelineId}/detail/${attach.subBuildId}"
        buildLogPrinter.addLine(
            buildId = parentBuildId,
            message = "[SubPipelineRetrySync] Triggered by sub-pipeline retry (operator=$operatorLabel, " +
                "executeCount=${attach.subExecuteCount}), attaching to existing sub-build " +
                "<a target='_blank' href='$detailUrl'>${attach.subPipelineName} $subBuildNumLabel</a>",
            tag = taskId,
            containerHashId = parentTask.containerHashId,
            executeCount = actualExecuteCount,
            jobId = null,
            stepId = parentTask.stepId,
            projectId = parentProjectId,
            pipelineId = parentPipelineId
        )

        logger.info(
            "SUB_PIPELINE_RETRY_ATTACH|attached|parent=$parentProjectId/$parentBuildId|taskId=$taskId|" +
                "executeCount=$actualExecuteCount|sub=${attach.subProjectId}/${attach.subBuildId}"
        )
        return Result(
            ProjectBuildId(
                id = attach.subBuildId,
                projectId = attach.subProjectId,
                buildNum = attach.subBuildNum
            )
        )
    }

    private fun subPipelineStartup(
        userId: String,
        projectId: String,
        parentProjectId: String,
        parentPipelineId: String,
        parentBuildId: String,
        parentTaskId: String,
        pipelineId: String,
        channelCode: ChannelCode,
        parameters: Map<String, String>,
        isMobile: Boolean = false,
        triggerUser: String? = null,
        runMode: String,
        parentExecuteCount: Int?,
        pipelineResource: PipelineResourceVersion?,
        branch: String?,
        enableRetrySync: Boolean? = null
    ): BuildId {
        val readyToBuildPipelineInfo = getPipelineInfo(
            projectId = projectId,
            pipelineId = pipelineId
        )
        // 没有分支版本则以正式版本
        val resource = pipelineResource ?: pipelineRepositoryService.getPipelineResourceVersion(
            projectId = projectId,
            pipelineId = pipelineId
        ) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_NO_PIPELINE_EXISTS_BY_ID,
            params = arrayOf(pipelineId)
        )
        if (readyToBuildPipelineInfo.locked == true) {
            throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_PIPELINE_LOCK)
        }
        // 引用分支版本时，无需校验是否存在正式版本
        if (branch.isNullOrBlank() && readyToBuildPipelineInfo.latestVersionStatus?.isNotReleased() == true) {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_NO_RELEASE_PIPELINE_VERSION
            )
        }
        val parentPipelineInfo = getPipelineInfo(
            projectId = parentProjectId,
            pipelineId = parentPipelineId
        )

        val parentBuildInfo = pipelineRuntimeService.getBuildInfo(
            projectId = parentProjectId,
            buildId = parentBuildId
        ) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
            params = arrayOf(parentBuildId)
        )

        val startEpoch = System.currentTimeMillis()
        try {
            val triggerContainer = resource.model.getTriggerContainer()
            // #6090 拨乱反正
            val params = buildParamCompatibilityTransformer.parseTriggerParam(
                userId = userId, projectId = projectId, pipelineId = pipelineId,
                paramProperties = triggerContainer.params, paramValues = parameters
            )

            params[PIPELINE_START_PIPELINE_USER_ID] =
                BuildParameters(key = PIPELINE_START_PIPELINE_USER_ID, value = triggerUser ?: userId)
            params[PIPELINE_START_PARENT_PROJECT_ID] =
                BuildParameters(key = PIPELINE_START_PARENT_PROJECT_ID, value = parentProjectId)
            params[PIPELINE_START_PARENT_PIPELINE_ID] =
                BuildParameters(key = PIPELINE_START_PARENT_PIPELINE_ID, value = parentPipelineId)
            params[PIPELINE_START_PARENT_PIPELINE_NAME] =
                BuildParameters(key = PIPELINE_START_PARENT_PIPELINE_NAME, value = parentPipelineInfo.pipelineName)
            params[PIPELINE_START_PARENT_BUILD_ID] =
                BuildParameters(key = PIPELINE_START_PARENT_BUILD_ID, value = parentBuildId)
            params[PIPELINE_START_SUB_RUN_MODE] =
                BuildParameters(key = PIPELINE_START_SUB_RUN_MODE, value = runMode, readOnly = true)
            // #8609 透传父步骤插件级开关 enableRetrySync 至子构建只读变量，
            // 供子构建重试入队时 O(1) 前置过滤存量调用（未开启或存量旧插件写入 false，避免无效 MQ）。
            // 跨项目/跨集群场景优先采用父集群入口透传值，同项目/老入口回落本地解析父步骤。
            val retrySyncEnabled = enableRetrySync ?: isParentTaskRetrySyncEnabled(
                parentProjectId = parentProjectId,
                parentBuildId = parentBuildId,
                parentTaskId = parentTaskId,
                runMode = runMode
            )
            params[PIPELINE_START_SUB_RETRY_SYNC] = BuildParameters(
                key = PIPELINE_START_SUB_RETRY_SYNC,
                value = retrySyncEnabled.toString(),
                readOnly = true
            )
            // 父流水线执行次数
            parentExecuteCount?.let {
                params[PIPELINE_START_PARENT_EXECUTE_COUNT] =
                    BuildParameters(
                        key = PIPELINE_START_PARENT_EXECUTE_COUNT,
                        value = parentExecuteCount,
                        readOnly = true
                    )
            }
            params[PIPELINE_START_PARENT_BUILD_NUM] =
                BuildParameters(key = PIPELINE_START_PARENT_BUILD_NUM, value = parentBuildInfo.buildNum)
            params[PIPELINE_START_PARENT_BUILD_TASK_ID] =
                BuildParameters(key = PIPELINE_START_PARENT_BUILD_TASK_ID, value = parentTaskId)
            params[PIPELINE_GIT_EVENT_URL] =
                BuildParameters(
                    key = PIPELINE_GIT_EVENT_URL,
                    value = pipelineUrlBean.genBuildDetailUrl(
                        projectCode = parentProjectId,
                        pipelineId = parentPipelineId,
                        buildId = parentBuildId,
                        position = null,
                        stageId = null,
                        needShortUrl = false,
                        channelCode = parentPipelineInfo.channelCode
                    )
                )
            // 给触发材料展示时使用
            params[PIPELINE_WEBHOOK_EVENT_TYPE] =
                BuildParameters(key = PIPELINE_WEBHOOK_EVENT_TYPE, value = CodeEventType.PARENT_PIPELINE.name)
            // 兼容子流水线插件按照名称调用,传递的参数没有在子流水线变量中声明，仍然可以传递
            parameters.forEach {
                if (!params.containsKey(it.key)) {
                    params[it.key] = BuildParameters(key = it.key, value = it.value)
                }
            }
            // 启动子流水线时使用子流水线的代持人身份，存量数据父流水线的权限代持人可能没有子流水线执行权限
            val oauthUser = pipelineRepositoryService.getPipelineOauthUser(
                projectId = projectId,
                pipelineId = pipelineId
            ) ?: readyToBuildPipelineInfo.lastModifyUser
            // 校验父流水线授权人是否有子流水线执行权限
            // 以子流水线自身渠道恢复上下文,确保权限校验命中子流水线在权限中心的正确资源类型
            ChannelContext.withChannel(readyToBuildPipelineInfo.channelCode.name) {
                checkPermission(userId = oauthUser, projectId = projectId, pipelineId = pipelineId)
            }
            // 子流水线的调用不受频率限制
            val subBuildId = pipelineBuildService.startPipeline(
                userId = oauthUser,
                pipeline = readyToBuildPipelineInfo,
                startType = StartType.PIPELINE,
                pipelineParamMap = params,
                channelCode = channelCode,
                isMobile = isMobile,
                resource = resource,
                frequencyLimit = false,
                signPipelineVersion = resource.version
            )
            // 更新父流水线关联子流水线构建id
            pipelineTaskService.updateSubBuildId(
                projectId = parentProjectId,
                buildId = parentBuildId,
                taskId = parentTaskId,
                subBuildId = subBuildId.id,
                subProjectId = readyToBuildPipelineInfo.projectId
            )
            parentExecuteCount?.let { ec ->
                taskBuildRecordService.updateTaskRecord(
                    projectId = parentProjectId,
                    pipelineId = parentPipelineId,
                    buildId = parentBuildId,
                    taskId = parentTaskId,
                    executeCount = ec,
                    taskVar = mapOf(
                        Element::subPipelineBuildInfo.name to SubPipelineBuildInfo(
                            projectId = readyToBuildPipelineInfo.projectId,
                            pipelineId = pipelineId,
                            buildId = subBuildId.id,
                            // 子流水线失败时父构建的终态详情需展示子流水线名称与构建号，
                            // 此处随构建信息一并记录，避免读取详情时再跨流水线查询
                            pipelineName = readyToBuildPipelineInfo.pipelineName,
                            buildNum = subBuildId.num
                        )
                    ),
                    buildStatus = null,
                    operation = "updateSubPipelineBuildInfo#$parentTaskId",
                    timestamps = null
                )
            }
            return subBuildId
        } finally {
            logger.info("It take(${System.currentTimeMillis() - startEpoch})ms to start sub-pipeline($pipelineId)")
        }
    }

    /**
     * 解析子流水线启动参数
     * @param value 子流水线启动参数
     * @param runVariables 本地运行时变量
     */
    private fun parseVariable(value: String?, runVariables: Map<String, String>): String {
        if (value.isNullOrBlank()) {
            return ""
        }
        return EnvUtils.parseEnv(value, runVariables)
    }

    /**
     * 检查本次子流水线调用是否有循环调用问题，注意：
     * 在加入新的子流水线调用插件后，为防止新旧插件循环调用的情况，需要检查MarketBuildLessAtomElement和
     * SubPipelineCallElement两种类型的插件是否调用了当前流水线的情况
     * @param projectId 流水线所在项目的ID
     * @param pipelineId 子流水线ID
     * @param existPipelines 保存当前递归次时父流水线的ID
     */
    private fun checkSub(
        atomCode: String,
        projectId: String,
        pipelineId: String,
        existPipelines: HashSet<String>,
        branch: String? = "",
        pipelineResource: PipelineResourceVersion? = null
    ) {
        if (existPipelines.contains(pipelineId)) {
            logger.warn(
                "subPipeline does not allow loop calls|" +
                        "projectId:$projectId|pipelineId:$pipelineId|version:${pipelineResource?.versionNum}"
            )
            throw OperationException(
                I18nUtil.getCodeLanMessage(
                    messageCode = ERROR_SUB_PIPELINE_NOT_ALLOWED_CIRCULAR_CALL,
                    params = arrayOf(projectId, pipelineId)
                )
            )
        }
        existPipelines.add(pipelineId)
        val pipeline = pipelineRepositoryService.getPipelineInfo(projectId, pipelineId) ?: return
        val existModel = pipelineResource?.model ?: pipelineRepositoryService.getPipelineResourceVersion(
            projectId, pipelineId, pipeline.version
        )?.model ?: return
        // 子流水线的启动参数
        val triggerParams = pipelineRepositoryService.getTriggerParams(existModel.getTriggerContainer())
        val currentExistPipelines = HashSet(existPipelines)
        existModel.stages.forEachIndexed stage@{ index, stage ->
            if (index == 0) {
                // Ignore the trigger container
                return@stage
            }
            stage.containers.forEach container@{ container ->
                container.elements.forEach element@{ element ->
                    if (!needCheckSubElement(element, atomCode)) {
                        return@element
                    }

                    if (element is SubPipelineCallElement) {
                        val exist = HashSet(currentExistPipelines)
                        checkSub(atomCode, projectId, pipelineId = element.subPipelineId, existPipelines = exist)
                        existPipelines.addAll(exist)
                    } else {
                        val map = when (element) {
                            is MarketBuildLessAtomElement -> element.data
                            is MarketBuildAtomElement -> element.data
                            else -> return@element
                        }
                        val msg = map["input"] as? Map<*, *> ?: return@element
                        val subPip = msg["subPip"]?.toString() ?: return@element
                        // 分支参数以变量形式输入
                        val subBranch = EnvUtils.parseEnv(
                            command = msg["branch"]?.toString() ?: "",
                            data = triggerParams
                        )
                        logger.info(
                            "callPipelineStartup|supProjectId:${msg["projectId"]},subPipelineId:$subPip," +
                                    "subElementId:${element.id},subBranch:$subBranch,parentProjectId:$projectId, " +
                                    "parentPipelineId:$pipelineId,parentBranch:$branch"
                        )
                        val subProj = msg["projectId"]?.toString()?.ifBlank { projectId } ?: projectId
                        val subPipelineResource = getBranchVersionResource(subProj, subPip, subBranch)
                        val exist = HashSet(currentExistPipelines)
                        checkSub(
                            atomCode = atomCode,
                            projectId = subProj,
                            pipelineId = subPip,
                            existPipelines = exist,
                            pipelineResource = subPipelineResource
                        )
                        existPipelines.addAll(exist)
                    }
                }
            }
        }
    }

    private fun needCheckSubElement(element: Element, atomCode: String): Boolean {
        return when {
            !element.elementEnabled() -> false
            (element is MarketBuildLessAtomElement || element is MarketBuildAtomElement) &&
                element.getAtomCode() != atomCode -> false
            element is SubPipelineCallElement && element.subPipelineId.isBlank() -> false
            else -> true
        }
    }

    fun checkPermission(userId: String, projectId: String, pipelineId: String) {
        if (!pipelinePermissionService.checkPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.EXECUTE
            )
        ) {
            logger.info("sub-pipeline calling has no execution permission|$userId|$projectId|$pipelineId")
        }
    }

    /**
     * 获取流水线的手动启动参数，返回至前端渲染界面。
     * @param projectId 流水线所在项目ID
     * @param pipelineId 流水线ID
     */
    fun subPipelineManualStartupInfo(
        userId: String,
        projectId: String,
        pipelineId: String,
        includeConst: Boolean?,
        includeNotRequired: Boolean?,
        parentProjectId: String = "",
        parentPipelineId: String = "",
        branch: String?
    ): Result<List<PipelineBuildParamFormProp>> {
        if (pipelineId.isBlank() || projectId.isBlank()) {
            return Result(ArrayList())
        }
        val oauthUser = if (parentProjectId.isNotBlank() && parentPipelineId.isNotBlank()) {
            pipelineRepositoryService.getPipelineOauthUser(
                projectId = parentProjectId,
                pipelineId = parentPipelineId
            ) ?: userId
        } else {
            userId
        }
        val subPipelineResource = getBranchVersionResource(projectId, pipelineId, branch)
        val parameter = pipelineBuildFacadeService.getBuildParamFormProp(
            projectId = projectId,
            pipelineId = pipelineId,
            includeConst = includeConst,
            includeNotRequired = includeNotRequired,
            userId = oauthUser,
            isTemplate = null,
            version = null,
            subModel = subPipelineResource?.model
        )
        return Result(parameter)
    }

    /**
     * 获取流水线的手动启动参数，返回至前端渲染界面。
     * @param projectId 流水线所在项目ID
     * @param pipelineId 流水线ID
     */
    fun subStreamManualStartupNodeList(
        userId: String,
        projectId: String,
        pipelineId: String,
        parentProjectId: String = "",
        parentPipelineId: String = "",
        nodeIp: String?,
        displayName: String?,
        nodeStatus: NodeStatus?,
        createdUser: String?
    ): Result<List<NodeBaseInfo>> {
        val oauthUser = if (parentProjectId.isNotBlank() && parentPipelineId.isNotBlank()) {
            pipelineRepositoryService.getPipelineOauthUser(
                projectId = parentProjectId,
                pipelineId = parentPipelineId
            ) ?: userId
        } else {
            userId
        }
        val subPipelineSetting = pipelineRepositoryService.getSetting(projectId, pipelineId)
        // 子创作流绑定单台数字分身/云桌面时不展示「运行节点」，由子构建启动时按自身运行资源解析
        val list = subPipelineSetting?.runtimeResource()?.envHashId?.let { env ->
            client.get(ServiceEnvironmentResource::class).listNodesNew(
                userId = oauthUser,
                projectId = projectId,
                envHashId = env,
                nodeIp = nodeIp,
                nodeStatus = nodeStatus,
                displayName = displayName,
                createdUser = createdUser,
                page = 1,
                pageSize = 100
            ).data?.records
        }

        return Result(list ?: emptyList())
    }

    fun getSubVar(projectId: String, buildId: String, taskId: String): Result<Map<String, String>> {
        val task = pipelineTaskService.getByTaskId(projectId = projectId, buildId = buildId, taskId = taskId)
            ?: return Result(emptyMap())

        logger.info("getSubVar sub build :${task.subBuildId}|${task.subProjectId}")

        val subBuildId = task.subBuildId ?: return Result(emptyMap())
        val subProjectId = task.subProjectId ?: return Result(emptyMap())
        val subPipelineId = pipelineRuntimeService.getBuildInfo(subProjectId, subBuildId)?.pipelineId
            ?: return Result(emptyMap())
        return Result(buildVariableService.getAllVariable(subProjectId, subPipelineId, subBuildId))
    }

    fun getPipelineByName(projectId: String, pipelineName: String): Result<List<PipelineId?>> {
        val pipelines = pipelineListFacadeService.getPipelineIdByNames(projectId, setOf(pipelineName), true)

        val data: MutableList<PipelineId?> = mutableListOf()
        if (pipelines.isNotEmpty()) {
            pipelines.forEach { (k, v) ->
                if (k == pipelineName) data.add(PipelineId(id = v))
            }
        }

        return Result(data)
    }

    fun getSubPipelineStatus(projectId: String, buildId: String): Result<SubPipelineStatus> {
        return Result(subPipelineStatusService.getSubPipelineStatus(projectId, buildId))
    }

    private fun getBranchVersionResource(
        projectId: String,
        pipelineId: String,
        branch: String?,
        yamlParams: MutableMap<String, BuildParameters> = mutableMapOf()
    ): PipelineResourceVersion? {
        return if (!branch.isNullOrBlank()) {
            val branchVersionResource = pipelineBuildFacadeService.getPipelineYamlVersion(
                projectId = projectId,
                pipelineId = pipelineId,
                branchName = branch,
                yamlParams = yamlParams
            )?.let {
                pipelineRepositoryService.getPipelineResourceVersion(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    version = it
                )
            }
            if (branchVersionResource == null) {
                val pipelineInfo = getPipelineInfo(projectId, pipelineId)
                throw ErrorCodeException(
                    errorCode = ProcessMessageCode.ERROR_NO_PIPELINE_VERSION_EXISTS_BY_BRANCH,
                    params = arrayOf(
                        "/console/pipeline/$projectId/$pipelineId",
                        pipelineInfo.pipelineName,
                        branch
                    )
                )
            } else {
                branchVersionResource
            }
        } else {
            null
        }
    }

    private fun getPipelineInfo(projectId: String, pipelineId: String) = pipelineRepositoryService.getPipelineInfo(
        projectId = projectId,
        pipelineId = pipelineId
    ) ?: throw ErrorCodeException(
        statusCode = Response.Status.NOT_FOUND.statusCode,
        errorCode = ProcessMessageCode.ERROR_PIPELINE_NOT_EXISTS,
        params = arrayOf(pipelineId)
    )
}
