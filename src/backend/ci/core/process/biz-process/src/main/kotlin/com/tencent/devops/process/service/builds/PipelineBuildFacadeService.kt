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

package com.tencent.devops.process.service.builds

import com.tencent.bk.audit.annotations.ActionAuditRecord
import com.tencent.bk.audit.annotations.AuditAttribute
import com.tencent.bk.audit.annotations.AuditInstanceRecord
import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.constant.HIDDEN_SYMBOL
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.ParamBlankException
import com.tencent.devops.common.api.model.SQLPage
import com.tencent.devops.common.api.pojo.BuildHistoryPage
import com.tencent.devops.common.api.pojo.ErrorType
import com.tencent.devops.common.api.pojo.IdValue
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.api.pojo.SimpleResult
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.api.util.MessageUtil
import com.tencent.devops.common.api.util.PageUtil
import com.tencent.devops.common.audit.ActionAuditContent
import com.tencent.devops.common.auth.api.ActionId
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.ResourceTypeId
import com.tencent.devops.common.db.pojo.ARCHIVE_SHARDING_DSL_CONTEXT
import com.tencent.devops.common.event.dispatcher.pipeline.PipelineEventDispatcher
import com.tencent.devops.common.event.enums.ActionType
import com.tencent.devops.common.log.pojo.message.LogMessage
import com.tencent.devops.common.log.utils.BuildLogPrinter
import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.enums.BuildEndType
import com.tencent.devops.common.pipeline.enums.BuildFormPropertyType
import com.tencent.devops.common.pipeline.enums.BuildPropertyType
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.pipeline.enums.ManualReviewAction
import com.tencent.devops.common.pipeline.enums.StartType
import com.tencent.devops.common.pipeline.enums.VersionStatus
import com.tencent.devops.common.pipeline.pojo.BuildEndInfo
import com.tencent.devops.common.pipeline.pojo.BuildFormProperty
import com.tencent.devops.common.pipeline.pojo.BuildFormValue
import com.tencent.devops.common.pipeline.pojo.BuildNo
import com.tencent.devops.common.pipeline.pojo.BuildNoType
import com.tencent.devops.common.pipeline.pojo.BuildParameters
import com.tencent.devops.common.pipeline.pojo.PipelineBuildQuery
import com.tencent.devops.common.pipeline.pojo.StageReviewRequest
import com.tencent.devops.common.pipeline.pojo.element.EmptyElement
import com.tencent.devops.common.pipeline.pojo.element.agent.ManualReviewUserTaskElement
import com.tencent.devops.common.pipeline.pojo.element.atom.ManualReviewParam
import com.tencent.devops.common.pipeline.pojo.element.atom.ManualReviewParamType
import com.tencent.devops.common.pipeline.pojo.element.matrix.MatrixStatusElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.ManualTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.RemoteTriggerElement
import com.tencent.devops.common.pipeline.pojo.setting.BuildCancelPolicy
import com.tencent.devops.common.pipeline.utils.BuildStatusSwitcher
import com.tencent.devops.common.pipeline.utils.CascadePropertyUtils
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.service.utils.CommonUtils
import com.tencent.devops.common.service.utils.HomeHostUtil
import com.tencent.devops.common.service.utils.SpringContextUtil
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_GIT_WEBHOOK_BRANCH
import com.tencent.devops.process.bean.PipelineUrlBean
import com.tencent.devops.process.constant.PipelineBuildParamKey
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.constant.ProcessMessageCode.BK_BUILD_HISTORY
import com.tencent.devops.process.constant.ProcessMessageCode.BK_BUILD_STATUS
import com.tencent.devops.process.constant.ProcessMessageCode.BK_BUILD_VARIABLES
import com.tencent.devops.process.constant.ProcessMessageCode.BK_BUILD_VARIABLES_VALUE
import com.tencent.devops.process.constant.ProcessMessageCode.BK_DETAIL
import com.tencent.devops.process.constant.ProcessMessageCode.BK_USER_NO_PIPELINE_EXECUTE_PERMISSIONS
import com.tencent.devops.process.constant.ProcessMessageCode.BUILD_AGENT_DETAIL_LINK_ERROR
import com.tencent.devops.process.constant.ProcessMessageCode.ERROR_TRIGGER_EVENT_EXPIRED
import com.tencent.devops.process.constant.ProcessMessageCode.ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO
import com.tencent.devops.process.constant.ProcessMessageCode.USER_NO_PIPELINE_PERMISSION_UNDER_PROJECT
import com.tencent.devops.process.engine.common.VMUtils
import com.tencent.devops.process.engine.compatibility.BuildParametersCompatibilityTransformer
import com.tencent.devops.process.engine.compatibility.BuildPropertyCompatibilityTools
import com.tencent.devops.process.engine.control.lock.BuildIdLock
import com.tencent.devops.process.engine.control.lock.PipelineBuildRunLock
import com.tencent.devops.process.engine.control.lock.PipelineBuildShutdownLock
import com.tencent.devops.process.engine.control.lock.PipelineRefreshBuildLock
import com.tencent.devops.process.engine.interceptor.InterceptData
import com.tencent.devops.process.engine.interceptor.PipelineInterceptorChain
import com.tencent.devops.process.engine.pojo.BuildInfo
import com.tencent.devops.process.engine.pojo.PipelineInfo
import com.tencent.devops.process.engine.pojo.builds.BuildHistoryQueryParam
import com.tencent.devops.process.engine.pojo.event.PipelineBuildContainerEvent
import com.tencent.devops.process.engine.service.PipelineBuildQualityService
import com.tencent.devops.process.engine.service.PipelineContainerService
import com.tencent.devops.process.engine.service.PipelineRedisService
import com.tencent.devops.process.engine.service.PipelineRepositoryService
import com.tencent.devops.process.engine.service.PipelineRuntimeService
import com.tencent.devops.process.engine.service.PipelineStageService
import com.tencent.devops.process.engine.service.PipelineTaskService
import com.tencent.devops.process.engine.service.WebhookBuildParameterService
import com.tencent.devops.process.engine.service.record.BuildRunningContext
import com.tencent.devops.process.engine.service.record.BuildRunningInfoResolver
import com.tencent.devops.process.engine.service.record.ContainerBuildRecordService
import com.tencent.devops.process.engine.service.record.PipelineBuildRecordService
import com.tencent.devops.process.engine.service.record.TaskBuildRecordService
import com.tencent.devops.process.engine.utils.BuildUtils
import com.tencent.devops.process.engine.utils.PipelineUtils
import com.tencent.devops.process.enums.HistorySearchType
import com.tencent.devops.process.jmx.api.ProcessJmxApi
import com.tencent.devops.process.permission.PipelinePermissionService
import com.tencent.devops.process.permission.template.PipelineTemplatePermissionService
import com.tencent.devops.process.pojo.BuildBasicInfo
import com.tencent.devops.process.pojo.ConcurrencyQueueBuild
import com.tencent.devops.process.pojo.ConcurrencyQueueView
import com.tencent.devops.process.pojo.BuildHistory
import com.tencent.devops.process.pojo.BuildHistoryVariables
import com.tencent.devops.process.pojo.BuildHistoryWithPipelineVersion
import com.tencent.devops.process.pojo.BuildHistoryWithVars
import com.tencent.devops.process.pojo.BuildId
import com.tencent.devops.process.pojo.BuildManualStartupInfo
import com.tencent.devops.process.pojo.BuildVersionDiff
import com.tencent.devops.process.pojo.LightBuildHistory
import com.tencent.devops.process.pojo.ReviewParam
import com.tencent.devops.process.pojo.record.LargeVariableRecordQuery
import com.tencent.devops.process.pojo.record.LargeVariableScope
import com.tencent.devops.process.pojo.StageQualityRequest
import com.tencent.devops.process.pojo.VmInfo
import com.tencent.devops.process.pojo.pipeline.BuildDetailSimple
import com.tencent.devops.process.pojo.pipeline.BuildRecordInfo
import com.tencent.devops.process.pojo.pipeline.ModelDetail
import com.tencent.devops.process.pojo.pipeline.ModelRecord
import com.tencent.devops.process.pojo.pipeline.PipelineBuildParamFormProp
import com.tencent.devops.process.pojo.pipeline.PipelineLatestBuild
import com.tencent.devops.process.pojo.pipeline.PipelineResourceVersion
import com.tencent.devops.process.pojo.pipeline.StartUpInfo
import com.tencent.devops.process.pojo.pipeline.SubPipelineBuildLocateResult
import com.tencent.devops.process.pojo.pipeline.toBuildDetailSimple
import com.tencent.devops.process.service.BuildVariableService
import com.tencent.devops.process.service.ParamFacadeService
import com.tencent.devops.process.service.PipelineContextService
import com.tencent.devops.process.service.creative.CreativeStreamImateStageReviewService
import com.tencent.devops.process.service.pipeline.PipelineBuildService
import com.tencent.devops.process.service.pipeline.RuntimeResourceResolver
import com.tencent.devops.process.service.template.v2.PipelineTemplateResourceService
import com.tencent.devops.process.strategy.bus.impl.UserNormalPipelinePermissionCheckStrategy
import com.tencent.devops.process.strategy.context.UserPipelinePermissionCheckContext
import com.tencent.devops.process.strategy.factory.HistoryConditionQueryStrategyFactory
import com.tencent.devops.process.strategy.factory.UserPipelinePermissionCheckStrategyFactory
import com.tencent.devops.process.strategy.pojo.HistoryConditionQueryRequest
import com.tencent.devops.process.trigger.CreateStreamTriggerSupportService
import com.tencent.devops.process.trigger.PipelineTriggerEventService
import com.tencent.devops.process.trigger.PipelineTriggerReplayService
import com.tencent.devops.process.trigger.pac.PipelineYamlFacadeService
import com.tencent.devops.process.util.TaskUtils
import com.tencent.devops.process.utils.BUILD_NO
import com.tencent.devops.process.utils.FIXVERSION
import com.tencent.devops.process.utils.MAJORVERSION
import com.tencent.devops.process.utils.MINORVERSION
import com.tencent.devops.process.utils.NODE_AGENT_ID
import com.tencent.devops.process.utils.NODE_ENV_HASH_ID
import com.tencent.devops.process.utils.PIPELINE_BUILD_MSG
import com.tencent.devops.process.utils.PIPELINE_NAME
import com.tencent.devops.process.utils.PIPELINE_REPLAY_ORIGIN_BUILD_ID
import com.tencent.devops.process.utils.PIPELINE_REPLAY_ORIGIN_TASK_ID
import com.tencent.devops.process.utils.PIPELINE_RETRY_COUNT
import com.tencent.devops.process.utils.PIPELINE_START_TASK_ID
import com.tencent.devops.process.utils.PipelineVarUtil.recommendVersionKey
import com.tencent.devops.quality.api.v2.pojo.ControlPointPosition
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.UriBuilder
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

/**
 *
 * @version 1.0
 */
@Suppress("ALL")
@Service
class PipelineBuildFacadeService(
    private val pipelineEventDispatcher: PipelineEventDispatcher,
    private val pipelineInterceptorChain: PipelineInterceptorChain,
    private val pipelineBuildService: PipelineBuildService,
    private val pipelineRepositoryService: PipelineRepositoryService,
    private val pipelineRuntimeService: PipelineRuntimeService,
    private val pipelineUrlBean: PipelineUrlBean,
    private val buildVariableService: BuildVariableService,
    private val pipelineTaskService: PipelineTaskService,
    private val pipelineContainerService: PipelineContainerService,
    private val pipelineStageService: PipelineStageService,
    private val redisOperation: RedisOperation,
    private val buildRecordService: PipelineBuildRecordService,
    private val taskBuildRecordService: TaskBuildRecordService,
    private val containerBuildRecordService: ContainerBuildRecordService,
    private val jmxApi: ProcessJmxApi,
    private val pipelinePermissionService: PipelinePermissionService,
    private val pipelineBuildQualityService: PipelineBuildQualityService,
    private val paramFacadeService: ParamFacadeService,
    private val buildLogPrinter: BuildLogPrinter,
    private val buildParamCompatibilityTransformer: BuildParametersCompatibilityTransformer,
    private val pipelineRedisService: PipelineRedisService,
    private val webhookBuildParameterService: WebhookBuildParameterService,
    private val pipelineYamlFacadeService: PipelineYamlFacadeService,
    private val pipelineBuildRetryService: PipelineBuildRetryService,
    private val pipelineTemplateResourceService: PipelineTemplateResourceService,
    private val pipelineTemplatePermissionService: PipelineTemplatePermissionService,
    private val pipelineTriggerEventService: PipelineTriggerEventService,
    private val pipelineTriggerReplayService: PipelineTriggerReplayService,
    private val historyConditionQueryStrategyFactory: HistoryConditionQueryStrategyFactory,
    private val createStreamService: CreateStreamTriggerSupportService,
    private val creativeStreamImateStageReviewService: CreativeStreamImateStageReviewService,
    private val buildRunningInfoResolver: BuildRunningInfoResolver,
    private val runtimeResourceResolver: RuntimeResourceResolver,
    private val pipelineContextService: PipelineContextService
) {

    @Value("\${pipeline.build.cancel.intervalLimitTime:60}")
    private var cancelIntervalLimitTime: Int = 60 // 取消间隔时间为60秒

    companion object {
        private val logger = LoggerFactory.getLogger(PipelineBuildFacadeService::class.java)
        private const val RETRY_THIRD_AGENT_ENV = "RETRY_THIRD_AGENT_ENV"
        private val VERSION_PARAMS = listOf(MAJORVERSION, MINORVERSION, FIXVERSION)
    }

    private fun filterParams(
        userId: String?,
        projectId: String,
        pipelineId: String,
        params: List<BuildFormProperty>,
        channelCode: ChannelCode = ChannelCode.getRequestChannelCode()
    ): List<BuildFormProperty> {
        return paramFacadeService.filterParams(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            params = params,
            channelCode = channelCode
        )
    }

    fun buildManualStartupInfo(
        userId: String?,
        projectId: String,
        pipelineId: String,
        channelCode: ChannelCode,
        checkPermission: Boolean = true,
        version: Int? = null,
        branch: String? = null
    ): BuildManualStartupInfo {

        if (checkPermission) { // 不用校验查看权限，只校验执行权限
            val permission = AuthPermission.EXECUTE
            pipelinePermissionService.validPipelinePermission(
                userId = userId!!,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = permission,
                message = MessageUtil.getMessageByLocale(
                    CommonMessageCode.USER_NOT_PERMISSIONS_OPERATE_PIPELINE,
                    I18nUtil.getLanguage(userId),
                    arrayOf(
                        userId, projectId, permission.getI18n(I18nUtil.getLanguage(userId)), pipelineId
                    )
                )
            )
        }
        val targetVersion = version ?: branch?.takeIf { it.isNotBlank() }?.let {
            pipelineYamlFacadeService.getPipelineYamlVersion(
                projectId = projectId,
                pipelineId = pipelineId,
                branch = branch
            )
        }
        val (pipeline, resource, debug) = pipelineRepositoryService.getBuildTriggerInfo(
            projectId, pipelineId, targetVersion
        )
        if (pipeline.locked == true) {
            throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_PIPELINE_LOCK)
        }
        val versionSetting = pipelineRepositoryService.getSettingByPipelineVersion(
            projectId = projectId,
            pipelineId = pipelineId,
            pipelineVersion = resource.version
        )
        if (pipelineRepositoryService.isYamlLockedOnRun(
                projectId = projectId,
                pipelineId = pipelineId,
                setting = versionSetting
            )
        ) {
            throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_PIPELINE_LOCK)
        }
        val triggerContainer = resource.model.getTriggerContainer()

        var canManualStartup = false
        var canElementSkip = false
        var useLatestParameters = false
        var manualBuildMsg: String? = null
        run lit@{
            triggerContainer.elements.forEach {
                if (it is ManualTriggerElement && it.elementEnabled()) {
                    canManualStartup = true
                    canElementSkip = it.canElementSkip ?: false
                    useLatestParameters = it.useLatestParameters ?: false
                    manualBuildMsg = it.buildMsg
                    return@lit
                }
            }
        }
        if (debug) canManualStartup = true

        // 获取最后一次的构建id
        val lastTimeInfo = pipelineRuntimeService.getLastTimeBuild(projectId, pipelineId, debug)
        if (lastTimeInfo?.buildParameters?.isNotEmpty() == true) {
            val latestParamsMap = lastTimeInfo.buildParameters!!.associateBy { it.key }
            triggerContainer.params.forEach { param ->
                val latestParam = latestParamsMap[param.id]
                // 入参、推荐版本号参数有上一次的构建参数的时候才设置成默认值，否者依然使用默认值
                // 当值是boolean类型的时候，需要转为boolean类型
                param.value = when {
                    param.constant == true -> {
                        param.readOnly = true
                        param.defaultValue
                    }

                    !param.required && !recommendVersionKey(param.id) -> {
                        param.defaultValue
                    }

                    param.defaultValue is Boolean -> {
                        latestParam?.value?.toString()?.toBoolean()
                    }

                    // 级联参数（如代码库分支参数）存表时被转为JSON字符串，回显时需解析回Map，
                    // 否则前端读不到子字段（repo-name/branch），导致上一次的参数值无法回显
                    CascadePropertyUtils.supportCascadeParam(param.type) -> {
                        latestParam?.value?.let {
                            CascadePropertyUtils.parseDefaultValue(
                                key = param.id,
                                defaultValue = it,
                                type = param.type
                            )
                        }
                    }

                    else -> {
                        latestParam?.value
                    }
                } ?: param.defaultValue
                // 如果上次构建指定了最新的目录随机字符串，则填充到构建预览信息
                param.latestRandomStringInPath =
                    latestParam?.latestRandomStringInPath ?: param.randomStringInPath
            }
        } else {
            triggerContainer.params.forEach { param ->
                // 如果没有上次构建的记录则直接使用默认值
                param.value = param.defaultValue
                param.latestRandomStringInPath = param.randomStringInPath
            }
        }
        // 构建参数
        val params = getBuildManualParams(
            projectId = projectId,
            pipelineId = pipelineId,
            version = resource.version,
            userId = userId,
            triggerParams = triggerContainer.params,
            checkPermission = false, // 已校验权限
            debug = debug,
            manualBuildMsg = manualBuildMsg,
            channelCode = channelCode
        )

        val currentBuildNo = triggerContainer.buildNo?.apply {
            currentBuildNo = pipelineRepositoryService.getBuildNo(
                projectId = projectId,
                pipelineId = pipelineId
            ) ?: buildNo
        }

        return BuildManualStartupInfo(
            canManualStartup = canManualStartup,
            canElementSkip = canElementSkip,
            properties = params,
            buildNo = currentBuildNo,
            useLatestParameters = useLatestParameters
        )
    }

    fun buildManualSearchOptions(
        userId: String?,
        projectId: String,
        pipelineId: String,
        search: String? = null,
        property: BuildFormProperty
    ): List<BuildFormValue> {
        return paramFacadeService.filterOptions(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            search = search,
            property = property
        )
    }

    fun getBuildParameters(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        archiveFlag: Boolean? = false
    ): List<BuildParameters> {
        val userPipelinePermissionCheckStrategy =
            UserPipelinePermissionCheckStrategyFactory.createUserPipelinePermissionCheckStrategy(archiveFlag)
        UserPipelinePermissionCheckContext(userPipelinePermissionCheckStrategy).checkUserPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.VIEW
        )
        val queryDslContext = CommonUtils.getJooqDslContext(archiveFlag, ARCHIVE_SHARDING_DSL_CONTEXT)
        return pipelineRuntimeService.getBuildParametersFromStartup(
            projectId = projectId, buildId = buildId, queryDslContext = queryDslContext
        ).onEach {
            if (it.sensitive == true) {
                it.value = HIDDEN_SYMBOL
                it.defaultValue = HIDDEN_SYMBOL
            }
        }
    }

    /**
     * 按变量名获取构建运行期变量真实值（大变量从制品库按需下载，敏感变量脱敏）。
     * 供日志「查看完整值」等场景使用。
     *
     * 带了 [executeCount] 时，先按 [LargeVariableScope] 取该次执行的引用串。
     * 插件级取不到直接返回 null（前端提示不可用）：变量表里的同名变量可能是别的插件写的，不能冒充。
     * Job、Stage、流水线级取不到时用变量表里的当前值：最后一次写入，不区分执行次数；
     * 都不带组件 id 时，构建结束后从模型记录取这一次的引用串，还没结束时同样退回变量表。
     */
    @Suppress("LongParameterList")
    fun getBuildVariableValue(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        varName: String,
        executeCount: Int? = null,
        taskId: String? = null,
        containerId: String? = null,
        stageId: String? = null,
        archiveFlag: Boolean? = false
    ): String? {
        val userPipelinePermissionCheckStrategy =
            UserPipelinePermissionCheckStrategyFactory.createUserPipelinePermissionCheckStrategy(archiveFlag)
        UserPipelinePermissionCheckContext(userPipelinePermissionCheckStrategy).checkUserPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.VIEW
        )
        val queryDslContext = CommonUtils.getJooqDslContext(archiveFlag, ARCHIVE_SHARDING_DSL_CONTEXT)
        val scope = LargeVariableScope.of(taskId, containerId, stageId)
        // 指定执行次数时，引用串从该次执行的记录里取；null 则下面退回变量表当前值
        val reference = executeCount?.let {
            taskBuildRecordService.getLargeVariableReference(
                query = LargeVariableRecordQuery(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId,
                    executeCount = it,
                    varName = varName,
                    scope = scope
                ),
                queryDslContext = queryDslContext
            )
        }
        if (executeCount != null && scope is LargeVariableScope.Task && reference == null) return null
        return buildVariableService.getVariableValue(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            varName = varName,
            reference = reference,
            queryDslContext = queryDslContext,
            maskSensitive = true
        )
    }

    fun retry(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String, // 要重试的构建ID
        taskId: String? = null, // 要重试或跳过的插件ID，或者StageId, 或则stepId
        failedContainer: Boolean? = false, // 仅重试所有失败Job
        skipFailedTask: Boolean? = false, // 跳过失败插件，为true时需要传taskId值（值为stageId则表示跳过Stage下所有失败插件）
        isMobile: Boolean = false,
        channelCode: ChannelCode? = ChannelCode.getRequestChannelCode(),
        checkPermission: Boolean? = true,
        checkManualStartup: Boolean? = false
    ): BuildId {
        return pipelineBuildRetryService.retry(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            taskId = taskId,
            failedContainer = failedContainer,
            skipFailedTask = skipFailedTask,
            isMobile = isMobile,
            channelCode = channelCode,
            checkPermission = checkPermission
        )
    }

    fun buildManualStartup(
        userId: String,
        startType: StartType,
        projectId: String,
        pipelineId: String,
        values: Map<String, String>,
        channelCode: ChannelCode,
        checkPermission: Boolean = true,
        isMobile: Boolean = false,
        startByMessage: String? = null,
        buildNo: Int? = null,
        frequencyLimit: Boolean = true,
        triggerReviewers: List<String>? = null,
        version: Int? = null,
        imateSessionId: String? = null,
        branch: String? = null,
        replayOriginBuildId: String? = null
    ): BuildId {
        // 重放标记只认本方法的 replayOriginBuildId。用户在启动参数里自带同名变量不能算重放，
        // 否则单体运行资源「普通启动不可改派」会被这个标记绕过去
        val startupValues = values - PIPELINE_REPLAY_ORIGIN_BUILD_ID
        val mergedValues = imateSessionId?.takeIf { it.isNotBlank() }?.let {
            startupValues + (PipelineBuildParamKey.CI_IMATE_SESSION_ID to it)
        } ?: startupValues
        logger.info(
            "[$pipelineId] Manual build start with buildNo[$buildNo] and vars: $mergedValues " +
                    "and version[${version ?: branch}]"
        )
        if (checkPermission) {
            val permission = AuthPermission.EXECUTE
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = permission,
                message = MessageUtil.getMessageByLocale(
                    CommonMessageCode.USER_NOT_PERMISSIONS_OPERATE_PIPELINE,
                    I18nUtil.getLanguage(userId),
                    arrayOf(
                        userId,
                        projectId,
                        permission.getI18n(I18nUtil.getLanguage(userId)),
                        pipelineId
                    )
                )
            )
        }

        val startEpoch = System.currentTimeMillis()
        try {
            // 优先使用version参数，如果version为空，则使用branchName
            val targetVersion = version ?: branch?.takeIf { it.isNotBlank() }?.let {
                pipelineYamlFacadeService.getPipelineYamlVersion(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    branch = it
                )
            }

            val (readyToBuildPipelineInfo, resource, debug) = pipelineRepositoryService.getBuildTriggerInfo(
                projectId, pipelineId, targetVersion
            )
            if (readyToBuildPipelineInfo.locked == true) {
                throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_PIPELINE_LOCK)
            } else if (branch.isNullOrBlank() && startType == StartType.SERVICE &&
                readyToBuildPipelineInfo.latestVersionStatus?.isNotReleased() == true) {
                // 服务间的API触发允许执行分支版本，但草稿版本无正式版本，为避免意外产生调试构建，直接拦截
                throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_NO_RELEASE_PIPELINE_VERSION)
            }
            // PAC流水线相关参数
            val yamlParams = mutableMapOf<String, BuildParameters>()
            // 如果是PAC流水线,需要加上代码库hashId,给checkout:self使用，如果用户已有yaml参数, 则以用户侧为准
            pipelineYamlFacadeService.buildYamlManualParamMap(
                projectId = projectId,
                pipelineId = pipelineId
            )?.let {
                yamlParams.putAll(it)
                when {
                    version == null && !branch.isNullOrBlank() -> {
                        branch
                    }

                    // 指定version执行时，若是分支版本则记录分支信息，发布瞬间兼容旧前端
                    version != null && resource.status == VersionStatus.BRANCH -> {
                        resource.versionName ?: ""
                    }

                    else -> {
                        null
                    }
                }?.let { branchName ->
                    yamlParams[BK_REPO_GIT_WEBHOOK_BRANCH] = BuildParameters(
                        key = BK_REPO_GIT_WEBHOOK_BRANCH,
                        value = branchName
                    )
                }
            }
            // 非PAC流水线的正式版本必须使用最新版本执行
            // 正式版本,必须使用最新版本执行
            if (version != null &&
                resource.status == VersionStatus.RELEASED &&
                readyToBuildPipelineInfo.version != version
            ) {
                logger.warn(
                    "version resource [${resource.versionName}] for version [$targetVersion] of [$pipelineId] " +
                            "pipeline is RELEASED and not the latest pipeline version"
                )
                throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_NON_LATEST_RELEASE_VERSION)
            }
            logger.info("[$pipelineId] start with version[${resource.versionName}] status is ${resource.status}")

            /**
             * 验证流水线参数构建启动参数
             */
            val triggerContainer = resource.model.getTriggerContainer()

            if (startType == StartType.MANUAL && !debug) {
                // 不能通过pipelineInfo里面的canManualStartup来判断,pipelineInfo总是使用的最新版本,但是执行可以使用分支版本
                var canManualStartup = false
                run lit@{
                    triggerContainer.elements.forEach {
                        if (it is ManualTriggerElement && it.elementEnabled()) {
                            canManualStartup = true
                            return@lit
                        }
                    }
                }

                if (!canManualStartup) {
                    throw ErrorCodeException(
                        errorCode = ProcessMessageCode.DENY_START_BY_MANUAL
                    )
                }
            } else if (startType == StartType.REMOTE) {
                var canRemoteStartup = false
                run lit@{
                    triggerContainer.elements.forEach {
                        if (it is RemoteTriggerElement && it.elementEnabled()) {
                            canRemoteStartup = true
                            return@lit
                        }
                    }
                }

                if (!canRemoteStartup) {
                    throw ErrorCodeException(
                        errorCode = ProcessMessageCode.DENY_START_BY_REMOTE
                    )
                }
            }

            if (buildNo != null) {
                pipelineRuntimeService.updateBuildNo(
                    projectId, pipelineId, buildNo, debug
                )
                logger.info("[$pipelineId] buildNo was changed to [$buildNo]")
            }

            val paramMap = buildParamCompatibilityTransformer.parseTriggerParam(
                userId = userId, projectId = projectId, pipelineId = pipelineId,
                paramProperties = triggerContainer.params, paramValues = mergedValues
            )
            yamlParams.forEach { paramMap.putIfAbsent(it.key, it.value) }

            // 重放链上的原触发器 id 不是编排里声明的流水线变量，parseTriggerParam 不会收它，
            // 这里显式带上，保证重放出来的构建再被重放时仍按原触发器校验
            mergedValues[PIPELINE_REPLAY_ORIGIN_TASK_ID]?.takeIf { it.isNotBlank() }?.let {
                paramMap[PIPELINE_REPLAY_ORIGIN_TASK_ID] = BuildParameters(
                    key = PIPELINE_REPLAY_ORIGIN_TASK_ID, value = it, readOnly = true
                )
            }
            replayOriginBuildId?.takeIf { it.isNotBlank() }?.let {
                paramMap[PIPELINE_REPLAY_ORIGIN_BUILD_ID] = BuildParameters(
                    key = PIPELINE_REPLAY_ORIGIN_BUILD_ID, value = it, readOnly = true
                )
            }

            // 创作流流水线填充基础变量
            if (channelCode == ChannelCode.CREATIVE_STREAM) {
                val creativeParam = createStreamService.creativeStreamBuildParameters(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    paramMap = mergedValues,
                    userId = userId
                )
                paramMap.putAll(creativeParam)
            }

            return pipelineBuildService.startPipeline(
                userId = userId,
                pipeline = readyToBuildPipelineInfo,
                startType = startType,
                pipelineParamMap = paramMap,
                channelCode = channelCode,
                isMobile = isMobile,
                resource = resource,
                frequencyLimit = frequencyLimit,
                buildNo = buildNo,
                startValues = mergedValues,
                triggerReviewers = triggerReviewers,
                signPipelineVersion = targetVersion,
                debug = debug
            )
        } finally {
            logger.info("[$pipelineId]|$userId|It take(${System.currentTimeMillis() - startEpoch})ms to start pipeline")
        }
    }

    /**
     * 定时触发
     */
    fun timerTriggerPipelineBuild(
        userId: String,
        projectId: String,
        pipelineId: String,
        parameters: Map<String, String> = emptyMap(),
        checkPermission: Boolean = true,
        version: Int? = null
    ): String? {

        if (checkPermission) {
            val permission = AuthPermission.EXECUTE
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = permission,
                message = MessageUtil.getMessageByLocale(
                    CommonMessageCode.USER_NOT_PERMISSIONS_OPERATE_PIPELINE,
                    I18nUtil.getLanguage(userId),
                    arrayOf(
                        userId,
                        projectId,
                        permission.getI18n(I18nUtil.getLanguage(userId)),
                        pipelineId
                    )
                )
            )
        }

        val startEpoch = System.currentTimeMillis()
        try {
            // 定时触发不存在调试的情况
            val (pipeline, resource, _) = pipelineRepositoryService.getBuildTriggerInfo(
                projectId, pipelineId, version
            )
            if (pipeline.locked == true) {
                throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_PIPELINE_LOCK)
            }
            if (version == null && pipeline.latestVersionStatus?.isNotReleased() == true) {
                throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_NO_RELEASE_PIPELINE_VERSION)
            }
            if (version != null && resource.status != VersionStatus.BRANCH) {
                throw ErrorCodeException(
                    errorCode = ProcessMessageCode.ERROR_PIPELINE_TIMER_YAML_BRANCH_VERSION,
                    params = arrayOf(version.toString())
                )
            }

            /**
             * 验证流水线参数构建启动参数
             */
            val triggerContainer = resource.model.getTriggerContainer()

            val paramPamp = buildParamCompatibilityTransformer.parseTriggerParam(
                userId = userId, projectId = projectId, pipelineId = pipelineId,
                paramProperties = triggerContainer.params, paramValues = parameters
            )
            parameters.forEach { (key, value) ->
                if (!paramPamp.containsKey(key)) {
                    paramPamp[key] = BuildParameters(key = key, value = value)
                }
            }
            return pipelineBuildService.startPipeline(
                userId = userId,
                pipeline = pipeline,
                startType = StartType.TIME_TRIGGER,
                pipelineParamMap = paramPamp,
                channelCode = pipeline.channelCode,
                isMobile = false,
                resource = resource,
                signPipelineVersion = version,
                frequencyLimit = false
            ).id
        } finally {
            logger.info("Timer| It take(${System.currentTimeMillis() - startEpoch})ms to start pipeline($pipelineId)")
        }
    }

    /**
     * 代码库回调钩子触发
     */
    fun webhookTriggerPipelineBuild(
        userId: String,
        projectId: String,
        pipelineId: String,
        parameters: Map<String, String> = emptyMap(),
        checkPermission: Boolean = true,
        startType: StartType = StartType.WEB_HOOK,
        startValues: Map<String, String>? = null,
        userParameters: List<BuildParameters>? = null,
        triggerReviewers: List<String>? = null,
        pipelineResource: PipelineResourceVersion? = null,
        pipelineInfo: PipelineInfo? = null
    ): String? {

        if (checkPermission) {
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.EXECUTE,
                message = I18nUtil.getCodeLanMessage(
                    messageCode = USER_NO_PIPELINE_PERMISSION_UNDER_PROJECT,
                    params = arrayOf(userId, projectId, AuthPermission.EXECUTE.getI18n(I18nUtil.getLanguage(userId)))
                )
            )
        }

        val startEpoch = System.currentTimeMillis()
        try {
            // 定时触发不存在调试的情况
            val (readyToBuildPipelineInfo, resource, _) = if (pipelineResource != null && pipelineInfo != null) {
                Triple(pipelineInfo, pipelineResource, null)
            } else {
                pipelineRepositoryService.getBuildTriggerInfo(
                    projectId, pipelineId, null
                )
            }
            if (readyToBuildPipelineInfo.locked == true) {
                throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_PIPELINE_LOCK)
            }
            if (readyToBuildPipelineInfo.latestVersionStatus?.isNotReleased() == true) throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_NO_RELEASE_PIPELINE_VERSION
            )

            /**
             * 验证流水线参数构建启动参数
             */
            val triggerContainer = resource.model.getTriggerContainer()
            val paramMap = buildParamCompatibilityTransformer.parseTriggerParam(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                paramProperties = triggerContainer.params,
                paramValues = parameters.plus(
                    userParameters?.associateBy({ it.key }, { it.value.toString() }) ?: emptyMap()
                )
            )
            val pipelineParamMap = mutableMapOf<String, BuildParameters>()
            pipelineParamMap.putAll(paramMap)
            parameters.forEach { (key, value) ->
                if (paramMap.containsKey(key)) {
                    return@forEach
                }
                pipelineParamMap[key] = BuildParameters(key, value)
            }

            // 添加用户自定义参数
            userParameters?.forEach { param ->
                if (paramMap.containsKey(param.key)) {
                    return@forEach
                }
                pipelineParamMap[param.key] = param
            }
            val buildId = pipelineBuildService.startPipeline(
                userId = userId,
                pipeline = readyToBuildPipelineInfo,
                startType = startType,
                pipelineParamMap = pipelineParamMap,
                channelCode = readyToBuildPipelineInfo.channelCode,
                isMobile = false,
                resource = resource,
                signPipelineVersion = null,
                frequencyLimit = false,
                startValues = startValues,
                triggerReviewers = triggerReviewers
            ).id
            if (buildId.isNotBlank()) {
                webhookBuildParameterService.save(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId,
                    buildParameters = pipelineParamMap.values.toList()
                )
                if (parameters[PIPELINE_START_TASK_ID] != null) {
                    buildLogPrinter.addLines(
                        buildId = buildId,
                        logMessages = pipelineParamMap.map {
                            LogMessage(
                                message = "${it.key}=${it.value.value}",
                                timestamp = System.currentTimeMillis(),
                                tag = parameters[PIPELINE_START_TASK_ID]?.toString() ?: ""
                            )
                        },
                        projectId = projectId,
                        pipelineId = pipelineId
                    )
                }
            }
            return buildId
        } finally {
            logger.info("Webhook| It take(${System.currentTimeMillis() - startEpoch})ms to start pipeline($pipelineId)")
        }
    }

    fun buildManualShutdown(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode,
        checkPermission: Boolean = true,
        terminateFlag: Boolean? = false
    ) {
        if (checkPermission) {
            // 检查用户是否有权限取消构建
            if (!hasPermissionToCancelBuild(userId, projectId, pipelineId, buildId)) {
                logger.warn("[$buildId]|User $userId has no permission to cancel build.")
                // 根据不同的策略抛出不同的错误信息
                // #12697 按本次构建实际运行的版本读取设置,保证分支版本的取消策略生效
                val buildInfo = pipelineRuntimeService.getBuildInfo(projectId, buildId)
                val setting = pipelineRepositoryService.getSettingByPipelineVersion(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    pipelineVersion = buildInfo?.version
                )
                val cancelPolicy = setting?.buildCancelPolicy ?: BuildCancelPolicy.EXECUTE_PERMISSION

                if (cancelPolicy == BuildCancelPolicy.RESTRICTED) {
                    throw ErrorCodeException(
                        errorCode = ProcessMessageCode.USER_NO_CANCEL_BUILD_PERMISSION,
                        params = arrayOf(userId, buildId)
                    )
                } else {
                    throw ErrorCodeException(
                        errorCode = ProcessMessageCode.USER_NEED_PIPELINE_X_PERMISSION,
                        params = arrayOf(AuthPermission.EXECUTE.getI18n(I18nUtil.getLanguage(userId)))
                    )
                }
            }
        }
        buildManualShutdown(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            userId = userId,
            channelCode = channelCode,
            terminateFlag = terminateFlag
        )
    }

    fun buildManualReview(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        elementId: String?,
        params: ReviewParam,
        channelCode: ChannelCode,
        checkPermission: Boolean = true,
        stepId: String?
    ) {

        val buildInfo = pipelineRuntimeService.getBuildInfo(projectId, buildId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )

        if (buildInfo.pipelineId != pipelineId) {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_PIPLEINE_INPUT
            )
        }

        val model = buildRecordService.getRecordModel(
            projectId = projectId,
            pipelineId = pipelineId,
            version = buildInfo.version,
            buildId = buildId,
            executeCount = buildInfo.executeCount,
            debug = buildInfo.debug
        ) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_PIPELINE_MODEL_NOT_EXISTS
        )
        // 对人工审核提交时的参数做必填和范围校验
        checkManualReviewParam(params = params.params)
        var trueElementId = elementId ?: ""

        model.stages.forEachIndexed { index, s ->
            if (index == 0) {
                return@forEachIndexed
            }
            s.containers.forEach { cc ->
                cc.elements.forEach element@{ el ->
                    if (!elementId.isNullOrBlank() && el.id != elementId) return@element
                    if (!stepId.isNullOrBlank() && el.stepId != stepId) return@element
                    if (el is ManualReviewUserTaskElement) {
                        trueElementId = el.id!!
                        checkReviewUser(
                            reviewUsers = el.actualReviewUsers ?: el.reviewUsers,
                            projectId = projectId,
                            buildId = buildId,
                            userId = userId
                        )
                    }
                }

                if (cc.matrixGroupFlag == true) {
                    cc.fetchGroupContainers()?.forEach { gc ->
                        gc.elements.forEach element@{ el ->
                            if (!elementId.isNullOrBlank() && el.id != elementId) return@element
                            if (!stepId.isNullOrBlank() && el.stepId != stepId) return@element
                            if (el is MatrixStatusElement &&
                                el.originClassType == ManualReviewUserTaskElement.classType
                            ) {
                                trueElementId = el.id!!
                                checkReviewUser(
                                    projectId = projectId,
                                    buildId = buildId,
                                    userId = userId,
                                    reviewUsers = el.actualReviewUsers ?: el.reviewUsers ?: emptyList()
                                )
                            }
                        }
                    }
                }
            }
        }

        params.params.forEach {
            when (it.valueType) {
                ManualReviewParamType.BOOLEAN, ManualReviewParamType.CHECKBOX -> {
                    it.value = it.value ?: false
                }

                else -> {
                    it.value = buildVariableService.replaceTemplate(
                        projectId = projectId,
                        buildId = buildId,
                        template = it.value.toString()
                    )
                }
            }
        }
        logger.info("[$buildId]|buildManualReview|taskId=$trueElementId|userId=$userId|params=$params")

        if (!pipelineRuntimeService.manualDealReview(
                taskId = trueElementId,
                userId = userId,
                params = params.apply {
                    this.projectId = projectId
                    this.pipelineId = pipelineId
                    this.buildId = buildId
                }
            )
        ) {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_TASK_REVIEW_NOT_FOUND_OR_NOT_RUNNING,
                params = arrayOf(trueElementId)
            )
        }
        if (params.status == ManualReviewAction.ABORT) {
            buildRecordService.updateBuildCancelUser(
                projectId = projectId,
                buildId = buildId,
                executeCount = buildInfo.executeCount,
                cancelUserId = userId
            )
        }
    }

    private fun checkReviewUser(
        reviewUsers: List<String>,
        projectId: String,
        buildId: String,
        userId: String
    ) {
        // Replace the review user with environment
        val reviewUser = mutableListOf<String>()
        reviewUsers.forEach { user ->
            reviewUser.addAll(
                buildVariableService.replaceTemplate(projectId, buildId, user)
                    .split(",")
            )
        }
        if (!reviewUser.contains(userId)) {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_QUALITY_REVIEWER_NOT_MATCH,
                params = arrayOf(userId)
            )
        }
    }

    fun buildTriggerReview(
        userId: String,
        buildId: String,
        pipelineId: String,
        projectId: String,
        approve: Boolean,
        channelCode: ChannelCode = ChannelCode.getRequestChannelCode(),
        checkPermission: Boolean = true
    ): Boolean {
        if (checkPermission) {
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.EXECUTE,
                message = MessageUtil.getMessageByLocale(
                    BK_USER_NO_PIPELINE_EXECUTE_PERMISSIONS,
                    I18nUtil.getLanguage(userId),
                    arrayOf(userId, pipelineId)
                )
            )
        }
        val buildInfo = pipelineRuntimeService.getBuildInfo(projectId, buildId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )
        if (!buildInfo.isTriggerReviewing()) {
            throw ErrorCodeException(
                statusCode = Response.Status.BAD_REQUEST.statusCode,
                errorCode = ProcessMessageCode.ERROR_TRIGGER_NOT_UNDER_REVIEW,
                params = arrayOf(buildId)
            )
        }
        if (!pipelineRuntimeService.checkTriggerReviewer(userId, buildId, pipelineId, projectId)) {
            throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_QUALITY_REVIEWER_NOT_MATCH,
                params = arrayOf(userId)
            )
        }
        if (approve) {
            pipelineRuntimeService.approveTriggerReview(userId = userId, buildInfo = buildInfo)
        } else {
            pipelineRuntimeService.disapproveTriggerReview(
                userId = userId, buildId = buildId, pipelineId = pipelineId,
                projectId = projectId, executeCount = buildInfo.executeCount
            )
        }
        return true
    }

    fun buildManualStartStage(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        stageId: String,
        isCancel: Boolean,
        reviewRequest: StageReviewRequest?
    ) {
        val pipelineInfo = pipelineRepositoryService.getPipelineInfo(projectId, pipelineId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_PIPELINE_NOT_EXISTS,
                params = arrayOf(buildId)
            )
        val buildInfo = pipelineRuntimeService.getBuildInfo(projectId, buildId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )

        if (buildInfo.pipelineId != pipelineId) {
            logger.warn("[$buildId]|buildManualStartStage error|input=$pipelineId|pipeline=${buildInfo.pipelineId}")
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_PIPLEINE_INPUT
            )
        }

        val buildStage = pipelineStageService.getStage(projectId, buildId, stageId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_STAGE_EXISTS_BY_ID,
                params = arrayOf(stageId)
            )

        if (buildStage.status.name != BuildStatus.PAUSE.name) throw ErrorCodeException(
            errorCode = ProcessMessageCode.ERROR_STAGE_IS_NOT_PAUSED,
            params = arrayOf(stageId)
        )
        val group = buildStage.checkIn?.getReviewGroupById(reviewRequest?.id)
        if (group?.id != buildStage.checkIn?.groupToReview()?.id) {
            throw ErrorCodeException(
                statusCode = Response.Status.FORBIDDEN.statusCode,
                errorCode = ProcessMessageCode.ERROR_PIPELINE_STAGE_REVIEW_GROUP_NOT_FOUND,
                params = arrayOf(stageId, reviewRequest?.id ?: "Flow 1")
            )
        }

        if (buildStage.checkIn?.reviewerContains(userId) != true) {
            throw ErrorCodeException(
                statusCode = Response.Status.FORBIDDEN.statusCode,
                errorCode = ProcessMessageCode.USER_NEED_PIPELINE_X_PERMISSION,
                params = arrayOf(stageId)
            )
        }
        creativeStreamImateStageReviewService.assertLock(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            stageId = stageId,
            isCancel = isCancel,
            buildStage = buildStage,
            channelCode = buildInfo.channelCode
        )
        PipelineUtils.checkStageReviewParam(reviewRequest?.reviewParams)
        if (!reviewRequest?.reviewParams.isNullOrEmpty()) {
            reviewParamsCheck(
                projectId = projectId,
                buildId = buildId,
                reviewRequest = reviewRequest!!,
                pipelineId = pipelineId
            )
        }

        // #12697 按本次构建实际运行的版本读取设置,保证分支版本/调试版本的并发配置生效
        val setting = pipelineRepositoryService.getSettingByPipelineVersion(
            projectId = projectId,
            pipelineId = pipelineId,
            pipelineVersion = buildInfo.version
        )
            ?: throw ErrorCodeException(
                statusCode = Response.Status.BAD_REQUEST.statusCode,
                errorCode = ProcessMessageCode.OPERATE_PIPELINE_FAIL,
                defaultMessage = "pipeline($pipelineId) setting is missing.",
                params = arrayOf("pipeline($pipelineId) setting is missing.")
            )
        val runLock = PipelineBuildRunLock(redisOperation, pipelineId)
        try {
            setting.correctAndPadding()
            val maxConRunningQueueSize = setting.maxConRunningQueueSize!!
            runLock.lock()
            val interceptResult = pipelineInterceptorChain.filter(
                InterceptData(
                    pipelineInfo = pipelineInfo,
                    model = null,
                    startType = StartType.MANUAL,
                    buildId = buildId,
                    runLockType = setting.runLockType,
                    waitQueueTimeMinute = setting.waitQueueTimeMinute,
                    maxQueueSize = setting.maxQueueSize,
                    concurrencyGroup = buildInfo.concurrencyGroup,
                    concurrencyCancelInProgress = setting.concurrencyCancelInProgress,
                    concurrencySubGroup = buildInfo.concurrencySubGroup,
                    maxConRunningQueueSize = maxConRunningQueueSize,
                    // stage审核时暂不执行流水线并发组取消逻辑
                    cancelAllowed = false
                )
            )

            if (interceptResult.isNotOk()) {
                // 发送排队失败的事件
                logger.warn("[$pipelineId]|START_PIPELINE_MANUAL|pipeline Startup failed:[${interceptResult.message}]")
                throw ErrorCodeException(
                    errorCode = interceptResult.status.toString(),
                    defaultMessage = "Stage Startup failed![${interceptResult.message}]"
                )
            }
            val success = if (isCancel) {
                pipelineStageService.cancelStage(
                    userId = userId,
                    triggerUserId = buildInfo.triggerUser,
                    pipelineName = pipelineInfo.pipelineName,
                    buildNum = buildInfo.buildNum,
                    buildStage = buildStage,
                    reviewRequest = reviewRequest,
                    debug = buildInfo.debug
                )
            } else {
                pipelineStageService.stageManualStart(
                    userId = userId,
                    buildStage = buildStage,
                    reviewRequest = reviewRequest,
                    debug = buildInfo.debug
                )
            }
            if (!success) throw ErrorCodeException(
                statusCode = Response.Status.BAD_REQUEST.statusCode,
                errorCode = ProcessMessageCode.ERROR_PIPLEINE_INPUT,
                params = arrayOf(stageId)
            )
        } finally {
            runLock.unlock()
        }
    }

    private fun reviewParamsCheck(
        projectId: String,
        buildId: String,
        reviewRequest: StageReviewRequest,
        pipelineId: String
    ) {
        // feat: 检测stage审核参数与入参之间的不规范写法 #11853
        val variables = buildVariableService.getAllVariableWithType(projectId, buildId).associateBy { it.key }
        reviewRequest.reviewParams.forEach {
            val prefix = "[$projectId][$pipelineId][$buildId]"
            variables[it.key]?.let { check ->
                logger.info("$prefix|11853_CHECK|STAGE|reviewParams|key=${it.key}|")
                if (check.readOnly == true) {
                    logger.info("$prefix|11853_CHECK|STAGE|READ_ONLY|key=${it.key}|")
                }
            }
            variables["variables.${it.key}"]?.let { check ->
                logger.info("$prefix|11853_CHECK|STAGE|HAS_VARIABLES|key=${it.key}|")
                if (check.readOnly == true) {
                    logger.info("$prefix|11853_CHECK|STAGE|VARIABLES_READ_ONLY|key=${it.key}|")
                }
            }
        }
    }

    fun qualityTriggerStage(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        stageId: String,
        qualityRequest: StageQualityRequest
    ) {
        val buildInfo = pipelineRuntimeService.getBuildInfo(projectId, buildId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )
        if (buildInfo.pipelineId != pipelineId) {
            logger.warn("[$buildId]|qualityTriggerStage error|input=$pipelineId|pipeline=${buildInfo.pipelineId}")
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_PIPLEINE_INPUT
            )
        }

        val buildStage = pipelineStageService.getStage(projectId, buildId, stageId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_STAGE_EXISTS_BY_ID,
                params = arrayOf(stageId)
            )
        val (check, inOrOut) = when (qualityRequest.position) {
            ControlPointPosition.BEFORE_POSITION -> {
                Pair(buildStage.checkIn, true)
            }

            ControlPointPosition.AFTER_POSITION -> {
                Pair(buildStage.checkOut, false)
            }

            else -> {
                throw ErrorCodeException(
                    statusCode = Response.Status.FORBIDDEN.statusCode,
                    errorCode = ProcessMessageCode.ERROR_PIPELINE_STAGE_POSITION_NOT_FOUND,
                    params = arrayOf(stageId, qualityRequest.position)
                )
            }
        }
        if (check?.status != BuildStatus.QUALITY_CHECK_WAIT.name) throw ErrorCodeException(
            errorCode = ProcessMessageCode.ERROR_STAGE_IS_NOT_PAUSED,
            params = arrayOf(stageId)
        )
        pipelineStageService.qualityTriggerStage(
            userId = userId,
            buildStage = buildStage,
            qualityRequest = qualityRequest,
            inOrOut = inOrOut,
            check = check
        )
    }

    fun goToReview(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        elementId: String
    ): ReviewParam {

        val buildInfo = pipelineRuntimeService.getBuildInfo(projectId, buildId) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
            params = arrayOf(buildId)
        )

        val model = buildRecordService.getRecordModel(
            projectId = projectId,
            pipelineId = pipelineId,
            version = buildInfo.version,
            buildId = buildId,
            executeCount = buildInfo.executeCount,
            debug = buildInfo.debug
        ) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_PIPELINE_MODEL_NOT_EXISTS
        )

        // 与插件执行时一致：构建变量 + 审核插件所在 Job 的上下文，否则 steps.xxx.outputs.xxx 等上下文取不到
        fun reviewContext(stageId: String?, containerId: String?, taskId: String?): Map<String, String> {
            val variables = buildVariableService.getAllVariable(projectId, pipelineId, buildId)
            return variables.plus(
                pipelineContextService.buildContext(
                    projectId = projectId, pipelineId = pipelineId, buildId = buildId,
                    stageId = stageId, containerId = containerId, taskId = taskId,
                    variables = variables, model = model, executeCount = buildInfo.executeCount
                )
            )
        }

        model.stages.forEachIndexed { index, s ->
            if (index == 0) {
                return@forEachIndexed
            }
            s.containers.forEach { cc ->
                cc.elements.forEach { el ->
                    if (el is ManualReviewUserTaskElement && el.id == elementId) {
                        return reviewParam(
                            projectId = projectId,
                            buildId = buildId,
                            userId = userId,
                            pipelineId = pipelineId,
                            reviewUsers = el.actualReviewUsers ?: el.reviewUsers,
                            params = el.params,
                            desc = el.desc ?: "",
                            suggestRequired = el.suggestRequired,
                            contextMap = reviewContext(s.id, cc.id, el.id)
                        )
                    }
                }
                if (cc.matrixGroupFlag == true) {
                    cc.fetchGroupContainers()?.forEach { gc ->
                        gc.elements.forEach { el ->
                            if (el is MatrixStatusElement &&
                                el.originClassType == ManualReviewUserTaskElement.classType &&
                                el.id == elementId
                            ) {
                                return reviewParam(
                                    projectId = projectId,
                                    buildId = buildId,
                                    userId = userId,
                                    pipelineId = pipelineId,
                                    reviewUsers = el.actualReviewUsers ?: el.reviewUsers ?: emptyList(),
                                    params = el.params ?: mutableListOf(),
                                    desc = el.desc ?: "",
                                    suggestRequired = el.suggestRequired,
                                    contextMap = reviewContext(s.id, gc.id, el.id)
                                )
                            }
                        }
                    }
                }
            }
        }
        return ReviewParam()
    }

    private fun reviewParam(
        projectId: String,
        buildId: String,
        userId: String,
        pipelineId: String,
        reviewUsers: List<String>,
        params: MutableList<ManualReviewParam>,
        desc: String,
        suggestRequired: Boolean? = false,
        contextMap: Map<String, String>
    ): ReviewParam {
        val reviewUser = mutableListOf<String>()
        reviewUsers.forEach { user ->
            reviewUser.addAll(
                buildVariableService.replaceTemplate(projectId, buildId, user)
                    .split(",")
            )
        }
        params.forEach { param ->
            when (param.valueType) {
                ManualReviewParamType.BOOLEAN, ManualReviewParamType.CHECKBOX -> {
                    param.value = param.value ?: false
                }

                else -> {
                    param.value = buildVariableService.replaceTemplate(
                        projectId = projectId,
                        buildId = buildId,
                        template = param.value.toString(),
                        contextMap = contextMap
                    )
                }
            }
        }
        if (!reviewUser.contains(userId)) {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_QUALITY_REVIEWER_NOT_MATCH,
                params = arrayOf(userId)
            )
        }
        val reviewParam = ReviewParam(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            reviewUsers = reviewUser,
            status = null,
            desc = buildVariableService.replaceTemplate(projectId, buildId, desc, contextMap),
            suggest = "",
            params = params,
            suggestRequired = suggestRequired
        )
        logger.info("reviewParam : $reviewParam")
        return reviewParam
    }

    fun serviceShutdown(projectId: String, pipelineId: String, buildId: String, channelCode: ChannelCode) {
        val redisLock = PipelineBuildShutdownLock(redisOperation, buildId)
        try {
            redisLock.lock()

            val buildInfo = pipelineRuntimeService.getBuildInfo(projectId, buildId)

            if (buildInfo == null) {
                return
            } else {
                val parentBuildId = buildInfo.parentBuildId
                if (parentBuildId != null && parentBuildId != buildId) {
                    if (StartType.PIPELINE.name == buildInfo.trigger) {
                        if (buildInfo.parentTaskId != null) {
                            val superPipeline = pipelineRuntimeService.getBuildInfo(projectId, parentBuildId)
                            if (superPipeline != null) {
                                serviceShutdown(
                                    projectId = projectId,
                                    pipelineId = superPipeline.pipelineId,
                                    buildId = superPipeline.buildId,
                                    channelCode = channelCode
                                )
                            }
                        }
                    }
                }
            }

            try {
                pipelineRuntimeService.cancelBuild(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId,
                    userId = buildInfo.startUser,
                    executeCount = buildInfo.executeCount,
                    buildStatus = BuildStatus.FAILED,
                    buildEndInfo = BuildEndInfo.ofCancelSystem(
                        reasonCode = ProcessMessageCode.BK_BUILD_CANCEL_SYSTEM_SERVICE_SHUTDOWN
                    )
                )
                logger.info("$pipelineId|CANCEL_PIPELINE_BUILD|buildId=$buildId|user=${buildInfo.startUser}")
            } catch (t: Throwable) {
                logger.warn("Fail to shutdown the build($buildId) of pipeline($pipelineId)", t)
            }
        } finally {
            redisLock.unlock()
        }
    }

    @ActionAuditRecord(
        actionId = ActionId.PIPELINE_VIEW,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.PIPELINE,
            instanceNames = "#pipelineId",
            instanceIds = "#pipelineId"
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.PIPELINE_VIEW_CONTENT
    )
    fun getBuildDetail(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode,
        checkPermission: Boolean = true
    ): ModelDetail {

        if (checkPermission) {
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.VIEW,
                message = MessageUtil.getMessageByLocale(
                    ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                    I18nUtil.getLanguage(userId),
                    arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_DETAIL))
                )
            )
        }

        return getBuildDetail(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId
        )
    }

    /**
     * 当前构建因互斥组排队时，返回占用者和前方队列。只读已有构建记录，不改变入队出队。
     */
    fun getConcurrencyQueue(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String
    ): ConcurrencyQueueView {
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.VIEW,
            message = MessageUtil.getMessageByLocale(
                ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                I18nUtil.getLanguage(userId),
                arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_DETAIL))
            )
        )
        val serverTime = System.currentTimeMillis()
        val buildInfo = pipelineRuntimeService.getUserBuildInfo(projectId, buildId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )
        if (buildInfo.pipelineId != pipelineId) {
            throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_PIPLEINE_INPUT)
        }
        val concurrencyGroup = buildInfo.concurrencyGroup
        val queued = buildInfo.status == BuildStatus.QUEUE ||
            buildInfo.status == BuildStatus.QUEUE_CACHE ||
            buildInfo.status == BuildStatus.LOOP_WAITING
        if (concurrencyGroup.isNullOrBlank() || !queued) {
            return ConcurrencyQueueView(visible = false, serverTime = serverTime)
        }
        val running = listConcurrencyRunning(projectId, pipelineId, concurrencyGroup, buildId)
        val ahead = pipelineRuntimeService.listConcurrencyQueueCards(
            projectId = projectId,
            concurrencyGroup = concurrencyGroup,
            status = listOf(BuildStatus.QUEUE, BuildStatus.QUEUE_CACHE),
            beforeQueueTime = buildInfo.queueTime,
            beforePipelineId = pipelineId,
            beforeBuildNum = buildInfo.buildNum,
            excludeBuildId = buildId,
            limit = ConcurrencyQueueView.AHEAD_LIMIT
        )
        val aheadCount = pipelineRuntimeService.countConcurrencyQueueCards(
            projectId = projectId,
            concurrencyGroup = concurrencyGroup,
            status = listOf(BuildStatus.QUEUE, BuildStatus.QUEUE_CACHE),
            beforeQueueTime = buildInfo.queueTime,
            beforePipelineId = pipelineId,
            beforeBuildNum = buildInfo.buildNum,
            excludeBuildId = buildId
        )
        val visibleCards = maskConcurrencyQueueCards(
            userId = userId,
            projectId = projectId,
            currentPipelineId = pipelineId,
            cards = running + ahead
        )
        val visibleById = visibleCards.associateBy { it.buildId to it.pipelineId }
        return ConcurrencyQueueView(
            visible = true,
            serverTime = serverTime,
            concurrencyGroup = concurrencyGroup,
            queueTime = buildInfo.queueTime,
            running = running.mapNotNull { visibleById[it.buildId to it.pipelineId] },
            ahead = ahead.mapNotNull { visibleById[it.buildId to it.pipelineId] },
            aheadCount = aheadCount
        )
    }

    private fun listConcurrencyRunning(
        projectId: String,
        pipelineId: String,
        concurrencyGroup: String,
        buildId: String
    ): List<ConcurrencyQueueBuild> {
        val running = pipelineRuntimeService.listConcurrencyQueueCards(
            projectId = projectId,
            concurrencyGroup = concurrencyGroup,
            status = listOf(BuildStatus.RUNNING),
            excludeBuildId = buildId,
            limit = ConcurrencyQueueView.RUNNING_LIMIT,
            orderByStartTime = true
        ).toMutableList()
        // 旧数据并发组为空、实际组名等于流水线 ID 时，仍可能挡住当前构建
        if (concurrencyGroup == pipelineId) {
            running += pipelineRuntimeService.listConcurrencyQueueCards(
                projectId = projectId,
                nullGroupPipelineId = pipelineId,
                status = listOf(BuildStatus.RUNNING),
                excludeBuildId = buildId,
                limit = ConcurrencyQueueView.RUNNING_LIMIT,
                orderByStartTime = true
            )
        }
        return running.sortedBy { it.startTime ?: Long.MAX_VALUE }.take(ConcurrencyQueueView.RUNNING_LIMIT)
    }

    private fun maskConcurrencyQueueCards(
        userId: String,
        projectId: String,
        currentPipelineId: String,
        cards: List<ConcurrencyQueueBuild>
    ): List<ConcurrencyQueueBuild> {
        if (cards.isEmpty()) {
            return cards
        }
        val pipelineIds = cards.map { it.pipelineId }.toSet()
        val names = pipelineRepositoryService.listPipelineNameByIds(
            projectId = projectId,
            pipelineIds = pipelineIds,
            filterDelete = false
        )
        val otherPipelineIds = pipelineIds.filter { it != currentPipelineId }
        val permitted = if (otherPipelineIds.isEmpty()) {
            emptySet()
        } else {
            pipelinePermissionService.filterPipelines(
                userId = userId,
                projectId = projectId,
                authPermissions = setOf(AuthPermission.VIEW),
                pipelineIds = otherPipelineIds
            )[AuthPermission.VIEW]?.toSet() ?: emptySet()
        }
        return cards.map { card ->
            val canView = card.pipelineId == currentPipelineId || permitted.contains(card.pipelineId)
            if (canView) {
                card.copy(pipelineName = names[card.pipelineId], detailVisible = true)
            } else {
                card.copy(
                    pipelineName = null,
                    userId = "",
                    trigger = "",
                    buildMsg = null,
                    detailVisible = false
                )
            }
        }
    }

    fun getBuildDetailSimple(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode,
        checkPermission: Boolean = true
    ): BuildDetailSimple {
        return getBuildDetail(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            channelCode = channelCode,
            checkPermission = checkPermission
        ).toBuildDetailSimple()
    }

    fun locateSubPipelineBuild(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        parentTaskId: String,
        parentExecuteCount: Int,
        checkPermission: Boolean = true
    ): SubPipelineBuildLocateResult {
        if (checkPermission) {
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.VIEW,
                message = MessageUtil.getMessageByLocale(
                    ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                    I18nUtil.getLanguage(userId),
                    arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_DETAIL))
                )
            )
        }
        val taskRecord = taskBuildRecordService.getTaskBuildRecord(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            taskId = parentTaskId,
            executeCount = parentExecuteCount
        )
        if (taskRecord == null) {
            return SubPipelineBuildLocateResult(
                matchType = "NONE",
                notices = listOf(
                    "未找到父构建插件的构建记录，请检查 parentTaskId 和 parentExecuteCount，" +
                        "不要使用子流水线最新构建代替。"
                )
            )
        }
        val subPipelineBuildInfo = taskRecord.taskVar["subPipelineBuildInfo"] as? Map<*, *>
        val subProjectId = subPipelineBuildInfo?.get("projectId")?.toString()
        val subPipelineId = subPipelineBuildInfo?.get("pipelineId")?.toString()
        val subBuildId = subPipelineBuildInfo?.get("buildId")?.toString()
        if (subProjectId.isNullOrBlank() || subPipelineId.isNullOrBlank() || subBuildId.isNullOrBlank()) {
            return SubPipelineBuildLocateResult(
                matchType = "NONE",
                triggerStartEpoch = taskRecord.taskVar["startEpoch"]?.toString()?.toLongOrNull(),
                parentExecuteCount = taskRecord.executeCount,
                notices = listOf(
                    "父构建插件记录的 TASK_VAR 中没有完整的 subPipelineBuildInfo，" +
                        "不要使用子流水线最新构建代替。"
                )
            )
        }
        val subBuildInfo = pipelineRuntimeService.getBuildInfo(subProjectId, subBuildId)
        return SubPipelineBuildLocateResult(
            matchType = "RECORD_TASK",
            projectId = subProjectId,
            pipelineId = subPipelineId,
            buildId = subBuildId,
            buildNum = subBuildInfo?.buildNum,
            status = subBuildInfo?.status?.name,
            startTime = subBuildInfo?.startTime,
            triggerStartEpoch = taskRecord.taskVar["startEpoch"]?.toString()?.toLongOrNull(),
            parentExecuteCount = taskRecord.executeCount,
            notices = listOf(
                "已从 T_PIPELINE_BUILD_RECORD_TASK.TASK_VAR.subPipelineBuildInfo 精确定位子构建，" +
                    "请使用该 buildId 继续诊断。"
            )
        )
    }

    fun getBuildDetail(
        projectId: String,
        pipelineId: String,
        buildId: String
    ): ModelDetail {
        val newModel = buildRecordService.getBuildRecord(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            encryptedFlag = true
        ) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_PIPELINE_MODEL_NOT_EXISTS
        )

        pipelineBuildQualityService.addQualityGateReviewUsers(projectId, pipelineId, buildId, newModel.model)

        return ModelDetail(
            id = newModel.id,
            pipelineId = newModel.pipelineId,
            pipelineName = newModel.pipelineName,
            userId = newModel.userId,
            triggerUser = newModel.triggerUser,
            trigger = newModel.trigger,
            startTime = newModel.startTime ?: 0,
            endTime = newModel.endTime ?: 0,
            status = newModel.status,
            model = newModel.model,
            currentTimestamp = newModel.currentTimestamp,
            buildNum = newModel.buildNum,
            cancelUserId = newModel.cancelUserId ?: "",
            curVersion = newModel.curVersion,
            latestVersion = newModel.latestVersion,
            latestBuildNum = newModel.latestBuildNum,
            lastModifyUser = newModel.lastModifyUser,
            executeTime = newModel.executeTime,
            triggerReviewers = newModel.triggerReviewers,
            debug = newModel.debug
        )
    }

    @ActionAuditRecord(
        actionId = ActionId.PIPELINE_VIEW,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.PIPELINE,
            instanceNames = "#pipelineId",
            instanceIds = "#pipelineId"
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.PIPELINE_VIEW_CONTENT
    )
    fun getBuildDetailByBuildNo(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildNo: Int,
        channelCode: ChannelCode,
        checkPermission: Boolean = true,
        debugVersion: Int?
    ): ModelDetail {
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.VIEW,
            message = MessageUtil.getMessageByLocale(
                ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                I18nUtil.getLanguage(userId),
                arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_DETAIL))
            )
        )
        // 如果请求的参数是草稿版本的版本号，则用该版本查询调试记录，否则正常调用普通构建
        val targetDebugVersion = debugVersion?.takeIf {
            val draftVersion = pipelineRepositoryService.getDraftVersionResource(projectId, pipelineId)
            draftVersion?.version == debugVersion
        }
        val buildId = pipelineRuntimeService.getBuildIdByBuildNum(
            projectId, pipelineId, buildNo, targetDebugVersion
        ) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
            params = arrayOf("buildNo=$buildNo")
        )
        return getBuildDetail(
            projectId = projectId, pipelineId = pipelineId, buildId = buildId
        )
    }

    @ActionAuditRecord(
        actionId = ActionId.PIPELINE_VIEW,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.PIPELINE,
            instanceNames = "#pipelineId",
            instanceIds = "#pipelineId"
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.PIPELINE_VIEW_CONTENT
    )
    fun getBuildRecordByBuildNum(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildNum: Int,
        channelCode: ChannelCode,
        checkPermission: Boolean = true,
        debugVersion: Int? = null,
        archiveFlag: Boolean? = false
    ): ModelRecord {
        val userPipelinePermissionCheckStrategy =
            UserPipelinePermissionCheckStrategyFactory.createUserPipelinePermissionCheckStrategy(archiveFlag)
        UserPipelinePermissionCheckContext(userPipelinePermissionCheckStrategy).checkUserPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.VIEW,
            message = MessageUtil.getMessageByLocale(
                ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                I18nUtil.getLanguage(userId),
                arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_DETAIL))
            )
        )
        // 如果请求的参数是草稿版本的版本号，则用该版本查询调试记录，否则正常调用普通构建
        val targetDebugVersion = debugVersion?.takeIf {
            val draftVersion = pipelineRepositoryService.getDraftVersionResource(projectId, pipelineId, archiveFlag)
            draftVersion?.version == debugVersion
        }
        val buildId = pipelineRuntimeService.getBuildIdByBuildNum(
            projectId = projectId,
            pipelineId = pipelineId,
            buildNum = buildNum,
            debugVersion = targetDebugVersion,
            archiveFlag = archiveFlag
        ) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
            params = arrayOf("buildNum=$buildNum")
        )
        return getBuildRecord(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            executeCount = null,
            archiveFlag = archiveFlag,
            encryptedFlag = !pipelinePermissionService.checkPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.EDIT
            )
        )
    }

    fun getBuildRecord(
        userId: String? = null,
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int?,
        archiveFlag: Boolean? = false,
        encryptedFlag: Boolean? = false
    ): ModelRecord {
        val queryDslContext = CommonUtils.getJooqDslContext(archiveFlag, ARCHIVE_SHARDING_DSL_CONTEXT)
        val buildInfo = pipelineRuntimeService.getBuildInfo(
            projectId = projectId,
            buildId = buildId,
            queryDslContext = queryDslContext
        ) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
            params = arrayOf(buildId)
        )
        if (projectId != buildInfo.projectId || pipelineId != buildInfo.pipelineId) {
            throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )
        }
        val buildRecord = buildRecordService.getBuildRecord(
            userId = userId,
            buildInfo = buildInfo,
            executeCount = executeCount,
            encryptedFlag = encryptedFlag,
            archiveFlag = archiveFlag
        ) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
            params = arrayOf(buildId)
        )
        if (userId != null) {
            val cancelBuildPerm = hasPermissionToCancelBuild(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId
            )
            buildRecord.cancelBuildPerm = cancelBuildPerm
        }
        // 运行态卡片与终态卡片互斥。阶段准入挂起时记录表会先变成 STAGE_SUCCESS 并合成「审核中」，
        // 历史表可能仍短暂停留在 RUNNING；这时再算完整运行态会把两张卡片叠在一起。
        // 「审核中」时流程并没走完。状态位继续用终态卡片，只补待人工处理入口。
        // 驳回后以阶段成功结束的构建已经结束，模型里残留的中间态不能再冒出待处理。
        val runningContext = BuildRunningContext(
            buildInfo = buildInfo,
            model = buildRecord.model,
            executeCount = buildRecord.executeCount,
            queueTime = buildRecord.queueTime,
            startTime = buildRecord.startTime,
            triggerDesc = buildRecord.trigger
        )
        buildRecord.buildRunningInfo = if (
            buildRecord.buildEndInfo?.endType == BuildEndType.SUCCESS_STAGE_REVIEWING
        ) {
            buildRunningInfoResolver.resolveStageReviewPending(runningContext)
        } else if (buildRecord.buildEndInfo == null) {
            buildRunningInfoResolver.resolve(runningContext)
        } else {
            null
        }
        return buildRecord
    }

    @ActionAuditRecord(
        actionId = ActionId.PIPELINE_VIEW,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.PIPELINE,
            instanceNames = "#pipelineId",
            instanceIds = "#pipelineId"
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.PIPELINE_VIEW_CONTENT
    )
    fun getBuildRecord(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int?,
        channelCode: ChannelCode,
        checkPermission: Boolean = true,
        archiveFlag: Boolean? = false
    ): ModelRecord {

        if (checkPermission) {
            val userPipelinePermissionCheckStrategy =
                UserPipelinePermissionCheckStrategyFactory.createUserPipelinePermissionCheckStrategy(archiveFlag)
            UserPipelinePermissionCheckContext(userPipelinePermissionCheckStrategy).checkUserPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.VIEW
            )
        }

        return getBuildRecord(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            executeCount = executeCount,
            archiveFlag = archiveFlag,
            encryptedFlag = true
        )
    }

    @ActionAuditRecord(
        actionId = ActionId.PIPELINE_VIEW,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.PIPELINE,
            instanceNames = "#pipelineId",
            instanceIds = "#pipelineId"
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.PIPELINE_VIEW_CONTENT
    )
    fun getBuildRecordInfo(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode,
        checkPermission: Boolean = true
    ): List<BuildRecordInfo> {

        if (checkPermission) {
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.VIEW,
                message = null
            )
        }

        return buildRecordService.getRecordInfo(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId
        )
    }

    @ActionAuditRecord(
        actionId = ActionId.PIPELINE_VIEW,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.PIPELINE,
            instanceNames = "#pipelineId",
            instanceIds = "#pipelineId"
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.PIPELINE_VIEW_CONTENT
    )
    fun goToLatestFinishedBuild(
        userId: String,
        projectId: String,
        pipelineId: String,
        channelCode: ChannelCode,
        checkPermission: Boolean
    ): Response {

        if (checkPermission) {
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.VIEW,
                message = MessageUtil.getMessageByLocale(
                    ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                    I18nUtil.getLanguage(userId),
                    arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_DETAIL))
                )
            )
        }
        val buildId = pipelineRuntimeService.getLatestFinishedBuildId(projectId, pipelineId)
        val apiDomain = HomeHostUtil.innerServerHost()
        val redirectURL = when (buildId) {
            null -> "$apiDomain/console/pipeline/$projectId/$pipelineId/history"
            else -> "$apiDomain/console/pipeline/$projectId/$pipelineId/detail/$buildId"
        }
        val uri = UriBuilder.fromUri(redirectURL).build()
        return Response.temporaryRedirect(uri).build()
    }

    fun genBuildDetailUrl(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode,
        expireDays: Int?
    ): String {
        val days = expireDays ?: PipelineUrlBean.DEFAULT_SHORT_URL_DAYS
        if (days < 1 || days > PipelineUrlBean.DEFAULT_SHORT_URL_DAYS) {
            throw ErrorCodeException(
                errorCode = CommonMessageCode.ERROR_INVALID_PARAM_,
                params = arrayOf("expireDays=$days, min=1, max=${PipelineUrlBean.DEFAULT_SHORT_URL_DAYS}")
            )
        }
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.VIEW,
            message = MessageUtil.getMessageByLocale(
                ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                I18nUtil.getLanguage(userId),
                arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_DETAIL))
            )
        )
        if (pipelineRuntimeService.getBuildInfo(projectId, pipelineId, buildId) == null) {
            throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )
        }
        return pipelineUrlBean.genBuildDetailUrl(
            projectCode = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            position = null,
            stageId = null,
            channelCode = channelCode,
            ttl = TimeUnit.DAYS.toSeconds(days.toLong()).toInt()
        )
    }

    fun getBuildStatusWithVars(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode,
        checkPermission: Boolean
    ): BuildHistoryWithVars {
        if (checkPermission) {
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.VIEW,
                message = MessageUtil.getMessageByLocale(
                    ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                    I18nUtil.getLanguage(userId),
                    arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_BUILD_STATUS))
                )
            )
        }

        val buildHistory = pipelineRuntimeService.getBuildHistoryById(projectId, buildId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )
        val currentQueuePosition = if (BuildStatus.valueOf(buildHistory.status).isReadyToRun()) {
            getCurrentQueuePosition(buildHistory, projectId, pipelineId)
        } else 0

        val variables = buildVariableService.getAllVariable(projectId, pipelineId, buildId)
        return BuildHistoryWithVars(
            id = buildHistory.id,
            userId = buildHistory.userId,
            trigger = buildHistory.trigger,
            buildNum = buildHistory.buildNum,
            pipelineVersion = buildHistory.pipelineVersion,
            startTime = buildHistory.startTime,
            endTime = buildHistory.endTime,
            status = buildHistory.status,
            stageStatus = buildHistory.stageStatus,
            currentTimestamp = buildHistory.currentTimestamp,
            isMobileStart = buildHistory.isMobileStart,
            material = buildHistory.material,
            queueTime = buildHistory.queueTime,
            currentQueuePosition = currentQueuePosition,
            artifactList = buildHistory.artifactList,
            remark = buildHistory.remark,
            totalTime = buildHistory.totalTime,
            executeTime = buildHistory.executeTime,
            buildParameters = buildHistory.buildParameters,
            webHookType = buildHistory.webHookType,
            startType = buildHistory.startType,
            recommendVersion = buildHistory.recommendVersion,
            variables = variables,
            buildMsg = buildHistory.buildMsg,
            retry = buildHistory.retry,
            errorInfoList = buildHistory.errorInfoList,
            buildNumAlias = buildHistory.buildNumAlias,
            webhookInfo = buildHistory.webhookInfo,
            imateStageReview = if (buildHistory.status == BuildStatus.STAGE_SUCCESS.name) {
                creativeStreamImateStageReviewService.hint(projectId, pipelineId, buildId)
            } else {
                null
            }
        )
    }

    /**
     * 拿排队位置，分两种排队。GROUP_LOCK 排队只算当前并发组、 LOCK排队只算当前流水线。
     */
    private fun getCurrentQueuePosition(
        buildHistory: BuildHistory,
        projectId: String,
        pipelineId: String
    ) = if (!buildHistory.concurrencyGroup.isNullOrBlank()) {
        pipelineRuntimeService.getBuildInfoListByConcurrencyGroup(
            projectId = projectId,
            concurrencyGroup = buildHistory.concurrencyGroup!!,
            status = listOf(BuildStatus.QUEUE, BuildStatus.QUEUE_CACHE)
        ).indexOfFirst { it.buildId == buildHistory.id } + 1
    } else {
        pipelineRuntimeService.getTotalBuildHistoryCount(
            projectId = projectId,
            pipelineId = pipelineId,
            status = listOf(BuildStatus.QUEUE, BuildStatus.QUEUE_CACHE),
            startTimeEndTime = buildHistory.startTime
        )
    }

    fun getBuildVars(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        checkPermission: Boolean
    ): Result<BuildHistoryVariables> {
        if (checkPermission) {
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.VIEW,
                message = MessageUtil.getMessageByLocale(
                    ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                    I18nUtil.getLanguage(userId),
                    arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_BUILD_VARIABLES))
                )
            )
        }

        val buildHistory = pipelineRuntimeService.getBuildHistoryById(projectId, buildId)
            ?: return I18nUtil.generateResponseDataObject(
                messageCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId),
                language = I18nUtil.getLanguage(userId)
            )

        val allVariable = buildVariableService.getAllVariable(projectId, pipelineId, buildId)

        return Result(
            BuildHistoryVariables(
                id = buildHistory.id,
                userId = buildHistory.userId,
                trigger = buildHistory.trigger,
                pipelineName = allVariable[PIPELINE_NAME] ?: "",
                buildNum = buildHistory.buildNum ?: 1,
                pipelineVersion = buildHistory.pipelineVersion,
                status = buildHistory.status,
                startTime = buildHistory.startTime,
                endTime = buildHistory.endTime,
                variables = allVariable
            )
        )
    }

    fun getBuildVarsByNames(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        variableNames: List<String>,
        checkPermission: Boolean
    ): Map<String, String> {
        if (checkPermission) {
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.VIEW,
                message = MessageUtil.getMessageByLocale(
                    ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                    I18nUtil.getLanguage(userId),
                    arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_BUILD_VARIABLES_VALUE))
                )
            )
        }

        val allVariable = buildVariableService.getAllVariable(projectId, pipelineId, buildId)

        val varMap = HashMap<String, String>()
        variableNames.forEach {
            varMap[it] = (allVariable[it] ?: "")
        }
        return varMap
    }

    fun getBatchBuildStatus(
        projectId: String,
        buildIdSet: Set<String>,
        channelCode: ChannelCode,
        startBeginTime: String?,
        endBeginTime: String?,
        checkPermission: Boolean
    ): List<BuildHistory> {
        return pipelineRuntimeService.getBuildHistoryByIds(
            buildIds = buildIdSet,
            startBeginTime = startBeginTime,
            endBeginTime = endBeginTime,
            projectId = projectId
        )
    }

    fun batchGetBuildStatus(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildIdSet: Set<String>,
        channelCode: ChannelCode,
        startBeginTime: String?,
        endBeginTime: String?,
        checkPermission: Boolean
    ): List<BuildHistory> {
        if (checkPermission) {
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.VIEW,
                message = MessageUtil.getMessageByLocale(
                    ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                    I18nUtil.getLanguage(userId),
                    arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_BUILD_STATUS))
                )
            )
        }
        return pipelineRuntimeService.getBuildHistoryByIds(
            buildIds = buildIdSet,
            startBeginTime = startBeginTime,
            endBeginTime = endBeginTime,
            projectId = projectId
        )
    }

    fun getBuilds(
        userId: String,
        projectId: String,
        pipelineId: String?,
        buildStatus: Set<BuildStatus>?,
        checkPermission: Boolean,
        debugVersion: Int?
    ): List<String> {
        return pipelineRuntimeService.getBuilds(
            projectId, pipelineId, buildStatus, debugVersion
        )
    }

    @ActionAuditRecord(
        actionId = ActionId.PIPELINE_VIEW,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.PIPELINE,
            instanceNames = "#pipelineId",
            instanceIds = "#pipelineId"
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.PIPELINE_VIEW_CONTENT
    )
    fun getHistoryBuild(
        userId: String?,
        projectId: String,
        pipelineId: String,
        page: Int?,
        pageSize: Int?,
        checkPermission: Boolean = true,
        updateTimeDesc: Boolean? = null,
        debugVersion: Int? = null
    ): BuildHistoryPage<BuildHistory> {
        val pageNotNull = page ?: 0
        val pageSizeNotNull = pageSize ?: 50
        val sqlLimit =
            if (pageSizeNotNull != -1) PageUtil.convertPageSizeToSQLLimitMaxSize(pageNotNull, pageSizeNotNull) else null
        val offset = sqlLimit?.offset ?: 0
        val limit = sqlLimit?.limit ?: 50

        val pipelineInfo = pipelineRepositoryService.getPipelineInfo(projectId, pipelineId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_PIPELINE_NOT_EXISTS,
                params = arrayOf(pipelineId)
            )

        val apiStartEpoch = System.currentTimeMillis()
        try {
            if (checkPermission) {
                pipelinePermissionService.validPipelinePermission(
                    userId = userId!!,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    permission = AuthPermission.VIEW,
                    message = MessageUtil.getMessageByLocale(
                        ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                        I18nUtil.getLanguage(userId),
                        arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_BUILD_HISTORY))
                    )
                )
            }
            // 如果请求的参数是草稿版本的版本号，则用该版本查询调试记录，否则正常调用普通构建
            val targetDebugVersion = debugVersion?.takeIf {
                val draftVersion = pipelineRepositoryService.getDraftVersionResource(projectId, pipelineId)
                draftVersion?.version == debugVersion
            }
            val newTotalCount = pipelineRuntimeService.getPipelineBuildHistoryCount(
                projectId = projectId, pipelineId = pipelineId, debugVersion = targetDebugVersion
            )
            val newHistoryBuilds = pipelineRuntimeService.listPipelineBuildHistory(
                projectId = projectId,
                pipelineId = pipelineId,
                offset = offset,
                limit = limit,
                updateTimeDesc = updateTimeDesc
            )
            val buildHistories = mutableListOf<BuildHistory>()
            buildHistories.addAll(newHistoryBuilds)
            val count = newTotalCount + 0L
            // 获取流水线版本号
            val result = BuildHistoryWithPipelineVersion(
                history = SQLPage(count, buildHistories),
                hasDownloadPermission = !checkPermission || pipelinePermissionService.checkPipelinePermission(
                    userId = userId!!,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    permission = AuthPermission.EXECUTE
                ),
                pipelineVersion = pipelineInfo.version
            )
            return BuildHistoryPage(
                page = pageNotNull,
                pageSize = limit,
                count = result.history.count,
                records = result.history.records,
                hasDownloadPermission = result.hasDownloadPermission,
                pipelineVersion = result.pipelineVersion
            )
        } finally {
            jmxApi.execute(ProcessJmxApi.LIST_NEW_BUILDS_DETAIL, System.currentTimeMillis() - apiStartEpoch)
        }
    }

    @ActionAuditRecord(
        actionId = ActionId.PIPELINE_VIEW,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.PIPELINE,
            instanceNames = "#pipelineId",
            instanceIds = "#pipelineId"
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.PIPELINE_VIEW_CONTENT
    )
    fun getHistoryBuild(
        userId: String? = null,
        page: Int? = null,
        pageSize: Int? = null,
        queryParam: BuildHistoryQueryParam,
        checkPermission: Boolean = true,
        updateTimeDesc: Boolean? = null,
        archiveFlag: Boolean? = false
    ): BuildHistoryPage<BuildHistory> {
        val projectId = queryParam.projectId
        val pipelineId = queryParam.pipelineId
        val pageNotNull = page ?: 0
        val pageSizeNotNull = pageSize ?: 50
        val sqlLimit =
            if (pageSizeNotNull != -1) PageUtil.convertPageSizeToSQLLimit(pageNotNull, pageSizeNotNull) else null
        val offset = sqlLimit?.offset ?: 0
        val limit = sqlLimit?.limit ?: 1000

        val channelCode = if (projectId.startsWith("git_")) ChannelCode.GIT else ChannelCode.getRequestChannelCode()
        val queryDslContext = CommonUtils.getJooqDslContext(archiveFlag, ARCHIVE_SHARDING_DSL_CONTEXT)
        val pipelineInfo = pipelineRepositoryService.getPipelineInfo(
            projectId = projectId,
            pipelineId = pipelineId,
            channelCode = channelCode,
            queryDslContext = queryDslContext
        )
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_PIPELINE_NOT_EXISTS,
                params = arrayOf(pipelineId)
            )

        val apiStartEpoch = System.currentTimeMillis()
        try {
            if (checkPermission) {
                val userPipelinePermissionCheckStrategy =
                    UserPipelinePermissionCheckStrategyFactory.createUserPipelinePermissionCheckStrategy(archiveFlag)
                UserPipelinePermissionCheckContext(userPipelinePermissionCheckStrategy).checkUserPipelinePermission(
                    userId = userId!!,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    permission = AuthPermission.VIEW
                )
            }

            val newTotalCount = pipelineRuntimeService.getPipelineBuildHistoryCount(
                queryParam = queryParam,
                queryDslContext = queryDslContext
            )

            val newHistoryBuilds = pipelineRuntimeService.listPipelineBuildHistory(
                userId = userId,
                offset = offset,
                limit = limit,
                queryParam = queryParam,
                updateTimeDesc = updateTimeDesc,
                queryDslContext = queryDslContext
            )
            val buildHistories = mutableListOf<BuildHistory>()
            buildHistories.addAll(newHistoryBuilds)
            val count = newTotalCount + 0L
            // 获取流水线版本号
            val result = BuildHistoryWithPipelineVersion(
                history = SQLPage(count, buildHistories),
                hasDownloadPermission = checkPermission || pipelinePermissionService.checkPipelinePermission(
                    userId = userId!!,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    permission = AuthPermission.EXECUTE
                ),
                pipelineVersion = pipelineInfo.version
            )
            return BuildHistoryPage(
                page = pageNotNull,
                pageSize = limit,
                count = result.history.count,
                records = result.history.records,
                hasDownloadPermission = result.hasDownloadPermission,
                pipelineVersion = result.pipelineVersion
            )
        } finally {
            jmxApi.execute(ProcessJmxApi.LIST_NEW_BUILDS_DETAIL, System.currentTimeMillis() - apiStartEpoch)
        }
    }

    /**
     * 轻量级构建历史查询：
     * - 返回轻量数据结构，减少不必要的数据传输
     * - 查询条件轻量化
     */
    fun getLightHistoryBuild(
        userId: String,
        page: Int,
        pageSize: Int,
        query: PipelineBuildQuery
    ): Page<LightBuildHistory> {
        UserPipelinePermissionCheckContext(
            SpringContextUtil.getBean(UserNormalPipelinePermissionCheckStrategy::class.java)
        ).checkUserPipelinePermission(
            userId = userId,
            projectId = query.projectId,
            pipelineId = query.pipelineId,
            permission = AuthPermission.VIEW
        )

        // 查询构建历史记录
        val newHistoryBuilds = pipelineRuntimeService.listLightPipelineBuildHistory(
            query = query
        )

        val totalCount: Long = if (query.offset == 0 && newHistoryBuilds.size < query.limit) {
            // 第一页且不满一页（包含空结果），总数为返回的记录数
            newHistoryBuilds.size.toLong()
        } else {
            // 其他情况查询精确总数
            pipelineRuntimeService.getLightPipelineBuildHistoryCount(query).toLong()
        }

        return Page(
            page = page,
            pageSize = query.limit,
            count = totalCount,
            records = newHistoryBuilds
        )
    }

    fun updateRemark(userId: String, projectId: String, pipelineId: String, buildId: String, remark: String?) {
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.EXECUTE,
            message = MessageUtil.getMessageByLocale(
                BK_USER_NO_PIPELINE_EXECUTE_PERMISSIONS,
                I18nUtil.getLanguage(userId),
                arrayOf(userId, pipelineId)
            ) + "(Notes cannot be modified)"
        )
        pipelineRuntimeService.updateBuildRemark(projectId, pipelineId, buildId, remark)
    }

    fun getHistoryConditionStatus(userId: String, projectId: String, pipelineId: String): List<IdValue> {
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.VIEW,
            message = MessageUtil.getMessageByLocale(
                ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                I18nUtil.getLanguage(userId),
                arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_BUILD_HISTORY))
            )
        )
        val result = mutableListOf<IdValue>()
        BuildStatusSwitcher.pipelineStatusMaker.statusSet().filter { it.visible }.forEach {
            result.add(IdValue(it.name, it.getI18n(I18nUtil.getLanguage(I18nUtil.getRequestUserId()))))
        }
        return result
    }

    fun getHistoryConditionTrigger(userId: String, projectId: String, pipelineId: String): List<IdValue> {
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.VIEW,
            message = MessageUtil.getMessageByLocale(
                ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                I18nUtil.getLanguage(userId),
                arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_BUILD_HISTORY))
            )
        )
        return StartType.getStartTypeMap(I18nUtil.getLanguage(I18nUtil.getRequestUserId()))
    }

    fun getHistoryConditions(request: HistoryConditionQueryRequest): Page<IdValue> {
        // 权限校验
        pipelinePermissionService.validPipelinePermission(
            userId = request.userId,
            projectId = request.projectId,
            pipelineId = request.pipelineId,
            permission = AuthPermission.VIEW,
            message = MessageUtil.getMessageByLocale(
                ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                I18nUtil.getLanguage(request.userId),
                arrayOf(request.userId, request.pipelineId, I18nUtil.getCodeLanMessage(BK_BUILD_HISTORY))
            )
        )
        // 根据条件类型获取对应的策略
        val strategy = historyConditionQueryStrategyFactory.getStrategy(request.conditionType)
        // 调用策略查询数据
        return strategy.query(request)
    }

    fun getHistoryConditionRepo(
        userId: String,
        projectId: String,
        pipelineId: String,
        debugVersion: Int?,
        search: String?,
        type: HistorySearchType?
    ): List<String> {
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.VIEW,
            message = MessageUtil.getMessageByLocale(
                ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                I18nUtil.getLanguage(userId),
                arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_BUILD_HISTORY))
            )
        )
        // 如果请求的参数是草稿版本的版本号，则用该版本查询调试记录，否则正常调用普通构建
        val targetDebugVersion = debugVersion?.takeIf {
            val draftVersion = pipelineRepositoryService.getDraftVersionResource(projectId, pipelineId)
            draftVersion?.version == debugVersion
        }
        return pipelineRuntimeService.getHistoryConditionRepo(
            projectId = projectId,
            pipelineId = pipelineId,
            debugVersion = targetDebugVersion,
            search = search,
            type = type
        )
    }

    fun getHistoryConditionBranch(
        userId: String,
        projectId: String,
        pipelineId: String,
        alias: List<String>?,
        debugVersion: Int?,
        search: String?,
        type: HistorySearchType?
    ): List<String> {
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.VIEW,
            message = MessageUtil.getMessageByLocale(
                ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                I18nUtil.getLanguage(userId),
                arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_BUILD_HISTORY))
            )
        )
        // 如果请求的参数是草稿版本的版本号，则用该版本查询调试记录，否则正常调用普通构建
        val targetDebugVersion = debugVersion?.takeIf {
            val draftVersion = pipelineRepositoryService.getDraftVersionResource(projectId, pipelineId)
            draftVersion?.version == debugVersion
        }
        return pipelineRuntimeService.getHistoryConditionBranch(
            projectId = projectId,
            pipelineId = pipelineId,
            aliasList = alias,
            debugVersion = targetDebugVersion,
            search = search,
            type = type
        )
    }

    fun serviceBuildBasicInfo(projectId: String, buildId: String): BuildBasicInfo {
        val build = pipelineRuntimeService.getBuildInfo(projectId, buildId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )
        return BuildBasicInfo(
            buildId = buildId,
            projectId = build.projectId,
            pipelineId = build.pipelineId,
            pipelineVersion = build.version,
            status = build.status
        )
    }

    fun batchServiceBasic(buildIds: Set<String>): Map<String, BuildBasicInfo> {
        val buildBasicInfoMap = pipelineRuntimeService.getBuildBasicInfoByIds(buildIds)
        if (buildBasicInfoMap.isEmpty()) {
            return emptyMap()
        }
        return buildBasicInfoMap
    }

    fun getSingleHistoryBuild(
        projectId: String,
        pipelineId: String,
        buildNum: Int,
        buildId: String?
    ): BuildHistory? {
        val statusSet = mutableSetOf<BuildStatus>()
        if (buildNum == -1) {
            BuildStatus.values().forEach { status ->
                if (status.isFinish()) {
                    statusSet.add(status)
                } else if (status.isRunning()) {
                    statusSet.add(status)
                }
            }
        }
        val buildInfo = buildId?.let {
            pipelineRuntimeService.getBuildInfo(projectId, pipelineId, buildId)
        }
        val buildHistory = pipelineRuntimeService.getBuildHistoryByBuildNum(
            projectId = projectId,
            pipelineId = pipelineId,
            buildNum = buildNum,
            statusSet = statusSet,
            debug = buildInfo?.debug
        )
        logger.info("[$pipelineId]|buildHistory=$buildHistory")
        return buildHistory
    }

    fun getLatestSuccessBuild(
        projectId: String,
        pipelineId: String,
        buildId: String?
    ): BuildHistory? {
        val buildInfo = buildId?.let {
            pipelineRuntimeService.getBuildInfo(projectId, pipelineId, buildId)
        }
        val buildHistory = pipelineRuntimeService.getBuildHistoryByBuildNum(
            projectId = projectId,
            pipelineId = pipelineId,
            buildNum = -1,
            statusSet = setOf(BuildStatus.SUCCEED),
            debug = buildInfo?.debug
        )
        logger.info("[$pipelineId]|buildHistory=$buildHistory")
        return buildHistory
    }

    fun getPipelineResourceVersion(projectId: String, pipelineId: String, version: Int? = null) =
        pipelineRepositoryService.getPipelineResourceVersion(projectId, pipelineId, version)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_PIPELINE_MODEL_NOT_EXISTS
            )

    private fun buildManualShutdown(
        projectId: String,
        pipelineId: String,
        buildId: String,
        userId: String,
        channelCode: ChannelCode,
        terminateFlag: Boolean? = false
    ) {

        val redisLock = BuildIdLock(redisOperation = redisOperation, buildId = buildId)
        try {
            redisLock.lock()

            val buildInfo = pipelineRuntimeService.getBuildInfo(projectId, buildId)
            if (buildInfo == null) {
                logger.warn("The build($buildId) of pipeline($pipelineId) is not exist")
                throw ErrorCodeException(
                    statusCode = Response.Status.NOT_FOUND.statusCode,
                    errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                    params = arrayOf(buildId)
                )
            }

            if (buildInfo.status.isFinish()) {
                logger.warn("The build $buildId of project $projectId already finished ")
                throw ErrorCodeException(
                    errorCode = ProcessMessageCode.PIPELINE_BUILD_HAS_ENDED_CANNOT_BE_OPERATE
                )
            }

            if (buildInfo.pipelineId != pipelineId) {
                logger.warn("shutdown error: input|$pipelineId| buildId-pipeline| ${buildInfo.pipelineId}| $buildId")
                throw ErrorCodeException(
                    errorCode = ProcessMessageCode.ERROR_PIPLEINE_INPUT
                )
            }

            val finalTerminateFlag = if (terminateFlag == true) {
                terminateFlag
            } else {
                // 兼容post任务的场景，处于”运行中“的构建可以支持多次取消操作(第二次取消直接强制终止流水线构建)
                val cancelActionTime = redisOperation.get(BuildUtils.getCancelActionBuildKey(buildId))?.toLong() ?: 0
                val intervalTime = System.currentTimeMillis() - cancelActionTime
                var flag = false // 是否强制终止
                if (intervalTime <= cancelIntervalLimitTime * 1000) {
                    val alreadyCancelUser = buildRecordService.getBuildCancelUser(
                        projectId = projectId, buildId = buildId, executeCount = buildInfo.executeCount
                    )
                    logger.warn("The build $buildId of project $projectId already cancel by user $alreadyCancelUser")
                    val timeTip = cancelIntervalLimitTime - intervalTime / 1000
                    throw ErrorCodeException(
                        errorCode = ProcessMessageCode.CANCEL_BUILD_BY_OTHER_USER,
                        params = arrayOf(userId, timeTip.toString())
                    )
                } else if (cancelActionTime > 0) {
                    flag = true
                }
                flag
            }

            val pipelineInfo = pipelineRepositoryService.getPipelineInfo(projectId, pipelineId)

            if (pipelineInfo == null) {
                logger.warn("The pipeline($pipelineId) of project($projectId) is not exist")
                return
            }
            if (pipelineInfo.channelCode != channelCode) {
                return
            }

            val tasks = pipelineTaskService.getRunningTask(projectId, buildId)

            tasks.forEach { task ->
                val taskId = task["taskId"]?.toString() ?: ""
                val stepId = task["stepId"]?.toString() ?: ""
                val containerId = task["containerId"]?.toString() ?: ""
                val status = task["status"] ?: ""
                val executeCount = task["executeCount"] as? Int ?: 1
                logger.info("build($buildId) shutdown by $userId, taskId: $taskId, status: $status")
                TaskUtils.recordCancelTaskId(
                    redisOperation = redisOperation,
                    buildId = buildId,
                    containerId = containerId,
                    taskId = taskId
                )
                buildLogPrinter.addYellowLine(
                    buildId = buildId,
                    message = "Cancelled by $userId",
                    tag = taskId,
                    containerHashId = containerId,
                    executeCount = executeCount,
                    jobId = null,
                    stepId = stepId,
                    projectId = projectId,
                    pipelineId = pipelineId
                )
            }

            if (tasks.isEmpty()) {
                val jobId = "0"
                buildLogPrinter.addYellowLine(
                    buildId = buildId,
                    message = "Cancelled by $userId",
                    tag = VMUtils.genStartVMTaskId(jobId),
                    containerHashId = jobId,
                    executeCount = 1,
                    jobId = null,
                    stepId = VMUtils.genStartVMTaskId(jobId),
                    projectId = projectId,
                    pipelineId = pipelineId
                )
            }

            try {
                pipelineRuntimeService.cancelBuild(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId,
                    userId = userId,
                    executeCount = buildInfo.executeCount,
                    buildStatus = BuildStatus.CANCELED,
                    terminateFlag = finalTerminateFlag,
                    buildEndInfo = BuildEndInfo.ofCancelUser(
                        operator = userId,
                        reasonCode = if (finalTerminateFlag) {
                            ProcessMessageCode.BK_BUILD_CANCEL_USER_FORCE_TERMINATE
                        } else {
                            ProcessMessageCode.BK_BUILD_CANCEL_USER_MANUAL
                        }
                    )
                )
                logger.info("Cancel the pipeline($pipelineId) of instance($buildId) by the user($userId)")
            } catch (t: Throwable) {
                logger.warn("Fail to shutdown the build($buildId) of pipeline($pipelineId)", t)
            }
        } finally {
            redisLock.unlock()
        }
    }

    /**
     * 检查用户是否有权限取消构建
     * @return true表示有权限，false表示无权限
     */
    fun hasPermissionToCancelBuild(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String
    ): Boolean {
        // #12697 按本次构建实际运行的版本读取设置,保证分支版本的取消策略生效
        val buildInfo = pipelineRuntimeService.getBuildInfo(projectId, buildId)
        val setting = pipelineRepositoryService.getSettingByPipelineVersion(
            projectId = projectId,
            pipelineId = pipelineId,
            pipelineVersion = buildInfo?.version
        )
        val cancelPolicy = setting?.buildCancelPolicy ?: BuildCancelPolicy.EXECUTE_PERMISSION

        return when (cancelPolicy) {
            BuildCancelPolicy.RESTRICTED -> {
                // 受限策略：仅触发人或管理员可取消
                if (buildInfo == null) return false
                val isTriggerUser = userId == buildInfo.triggerUser
                val hasManagePermission = pipelinePermissionService.checkPipelinePermission(
                    userId = userId,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    permission = AuthPermission.MANAGE
                )
                isTriggerUser || hasManagePermission
            }

            else -> {
                // 默认策略：检查执行权限
                pipelinePermissionService.checkPipelinePermission(
                    userId = userId,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    permission = AuthPermission.EXECUTE
                )
            }
        }
    }

    fun getPipelineLatestBuildByIds(projectId: String, pipelineIds: List<String>): Map<String, PipelineLatestBuild> {
        logger.info("getPipelineLatestBuildByIds: $projectId | $pipelineIds")

        return pipelineRuntimeService.getLatestBuild(projectId, pipelineIds)
    }

    /**
     * @return <启动人，#9910 环境构建时遇到启动错误时调度到一个新的Agent 是否重新调度>
     */
    fun workerBuildFinish(
        projectCode: String,
        pipelineId: String, /* pipelineId在agent请求的数据有值前不可用 */
        buildId: String,
        vmSeqId: String,
        nodeHashId: String?,
        executeCount: Int?,
        createMode: Boolean?,
        simpleResult: SimpleResult
    ): Pair<String?, Boolean> {
        var msg = simpleResult.message

        if (!nodeHashId.isNullOrBlank()) {
            val link = if (createMode == true) {
                "/console/environment/$projectCode/creative-stream/node/allNode?nodeHashId=$nodeHashId"
            } else {
                "/console/environment/$projectCode/pipeline/node/allNode?nodeHashId=$nodeHashId"
            }
            val linkTag = "<a target='_blank' href='$link'>${I18nUtil.getCodeLanMessage(
                messageCode = BUILD_AGENT_DETAIL_LINK_ERROR
            )}</a>"
            msg = "$linkTag $msg"
        }
        // #5046 worker-agent.jar进程意外退出，经由devopsAgent转达
        if (simpleResult.success) {
            val startUpVMTask = pipelineTaskService.getBuildTask(
                projectId = projectCode,
                buildId = buildId,
                taskId = VMUtils.genStartVMTaskId(vmSeqId),
                executeCount = executeCount
            )
            if (startUpVMTask?.status?.isRunning() == true) {
                msg = "$msg| ${
                    I18nUtil.getCodeLanMessage(messageCode = ProcessMessageCode.BUILD_WORKER_DEAD_ERROR)
                }"
            } else {
                logger.info("[$buildId]|Job#$vmSeqId| worker had been exit. msg=$msg")
                msg?.let { self ->
                    buildLogPrinter.addLine(
                        buildId = buildId,
                        message = self,
                        tag = startUpVMTask!!.taskId,
                        containerHashId = startUpVMTask.containerHashId,
                        executeCount = startUpVMTask.executeCount ?: 1,
                        jobId = null, stepId = startUpVMTask.stepId,
                        projectId = projectCode,
                        pipelineId = pipelineId
                    )
                }
                return Pair(startUpVMTask?.starter, false)
            }
        } else {
            msg = "$msg| ${I18nUtil.getCodeLanMessage(ProcessMessageCode.BUILD_WORKER_DEAD_ERROR)}"
            // #9910 环境构建时遇到启动错误时调度到一个新的Agent
            // 通过更新 task param 一个固定的参数，使其在尝试完成时重新发送启动请求
            if (!simpleResult.ignoreAgentIds.isNullOrEmpty()) {
                val startUpVMTask = pipelineTaskService.getBuildTask(
                    projectId = projectCode,
                    buildId = buildId,
                    taskId = VMUtils.genStartVMTaskId(vmSeqId),
                    executeCount = executeCount
                )
                if (startUpVMTask?.status?.isRunning() == true) {
                    val taskParam = startUpVMTask.taskParams
                    taskParam[RETRY_THIRD_AGENT_ENV] = simpleResult.ignoreAgentIds!!.joinToString(",")
                    pipelineTaskService.updateTaskParam(
                        transactionContext = null,
                        projectId = startUpVMTask.projectId,
                        buildId = startUpVMTask.buildId,
                        taskId = startUpVMTask.taskId,
                        taskParam = JsonUtil.toJson(taskParam)
                    )
                    return Pair(startUpVMTask.starter, true)
                }
            }
        }

        // 添加错误码日志
        val realErrorType = ErrorType.getErrorType(simpleResult.error?.errorType)
        simpleResult.error?.errorType.let {
            msg = "$msg \nerrorType: ${realErrorType?.getI18n(I18nUtil.getDefaultLocaleLanguage())}"
        }
        simpleResult.error?.errorCode.let { msg = "$msg \nerrorCode: ${simpleResult.error?.errorCode}" }
        simpleResult.error?.errorMessage.let { msg = "$msg \nerrorMsg: ${simpleResult.error?.errorMessage}" }

        val buildInfo = pipelineRuntimeService.getBuildInfo(projectCode, buildId)
        if (buildInfo == null || buildInfo.status.isFinish()) {
            logger.warn("[$buildId]|workerBuildFinish|The build status is ${buildInfo?.status}")
            return Pair(buildInfo?.startUser, false)
        }

        if (executeCount != null && buildInfo.executeCount != null && executeCount != buildInfo.executeCount) {
            logger.warn("[$buildId]|workerBuildFinish|executeCount ne [$executeCount != ${buildInfo.executeCount}]")
            return Pair(buildInfo.startUser, false)
        }

        val container = pipelineContainerService.getContainer(
            projectId = buildInfo.projectId,
            buildId = buildId,
            stageId = null,
            containerId = vmSeqId
        )
        if (container != null) {
            val stage = pipelineStageService.getStage(
                projectId = buildInfo.projectId,
                buildId = buildId,
                stageId = container.stageId
            )
            if (stage != null && stage.status.isRunning()) { // Stage 未处于运行中，不接受下面容器结束事件
                logger.info("[$buildId]|Job#$vmSeqId|${simpleResult.success}|$msg")
                pipelineEventDispatcher.dispatch(
                    PipelineBuildContainerEvent(
                        source = "worker_build_finish",
                        projectId = buildInfo.projectId,
                        pipelineId = buildInfo.pipelineId,
                        userId = buildInfo.startUser,
                        buildId = buildId,
                        stageId = container.stageId,
                        containerId = vmSeqId,
                        containerHashId = container.containerHashId,
                        containerType = container.containerType,
                        executeCount = container.executeCount,
                        actionType = ActionType.TERMINATE,
                        reason = msg,
                        errorCode = simpleResult.error?.errorCode ?: 0,
                        errorTypeName = realErrorType?.getI18n(I18nUtil.getDefaultLocaleLanguage())
                    )
                )
            }
        }

        return Pair(buildInfo.startUser, false)
    }

    fun saveBuildVmInfo(projectId: String, pipelineId: String, buildId: String, vmSeqId: String, vmInfo: VmInfo) {
        val buildInfo = pipelineRuntimeService.getBuildInfo(projectId, buildId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )
        containerBuildRecordService.saveBuildVmInfo(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            containerId = vmSeqId,
            vmInfo = vmInfo,
            executeCount = buildInfo.executeCount
        )
    }

    fun getBuildDetailStatus(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode,
        checkPermission: Boolean
    ): String {
        if (checkPermission) {
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = AuthPermission.VIEW,
                message = MessageUtil.getMessageByLocale(
                    ERROR_USER_NO_PERMISSION_GET_PIPELINE_INFO,
                    I18nUtil.getLanguage(userId),
                    arrayOf(userId, pipelineId, I18nUtil.getCodeLanMessage(BK_DETAIL))
                )
            )
        }
        return pipelineRuntimeService.getBuildInfo(projectId, buildId)?.status?.name
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )
    }

    fun replayBuild(
        projectId: String,
        pipelineId: String,
        buildId: String,
        userId: String,
        forceTrigger: Boolean
    ): BuildId {
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = AuthPermission.EXECUTE,
            message = MessageUtil.getMessageByLocale(
                CommonMessageCode.USER_NOT_PERMISSIONS_OPERATE_PIPELINE,
                I18nUtil.getLanguage(userId),
                arrayOf(
                    userId,
                    projectId,
                    AuthPermission.EXECUTE.getI18n(I18nUtil.getLanguage(userId)),
                    pipelineId
                )
            )
        )
        val buildInfo = checkPipelineInfo(projectId, pipelineId, buildId)
        val buildVars = buildVariableService.getAllVariable(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            // 原触发器 id 不是编排声明的流水线变量，进不了启动参数，只存在于构建变量里，要单独取
            keys = setOf(PIPELINE_START_TASK_ID, PIPELINE_REPLAY_ORIGIN_TASK_ID)
        )
        // 按原有的启动参数组装启动参数(排除重试次数)
        val startParameters = buildInfo.buildParameters?.filter {
            it.key != PIPELINE_RETRY_COUNT
        }?.associate {
            it.key to if (CascadePropertyUtils.supportCascadeParam(it.valueType) && it.value is Map<*, *>) {
                JsonUtil.toJson(it.value)
            } else {
                it.value.toString()
            }
        }?.toMutableMap() ?: mutableMapOf()
        startParameters.putAll(buildVars)
        val startType = StartType.toStartType(buildInfo.trigger)
        // 定时触发不存在调试的情况
        val (readyToBuildPipelineInfo, resource, _) = pipelineRepositoryService.getBuildTriggerInfo(
            projectId, pipelineId, null
        )
        if (readyToBuildPipelineInfo.locked == true) {
            throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_PIPELINE_LOCK)
        }
        if (readyToBuildPipelineInfo.latestVersionStatus?.isNotReleased() == true) throw ErrorCodeException(
            errorCode = ProcessMessageCode.ERROR_NO_RELEASE_PIPELINE_VERSION
        )
        val model = resource.model
        val triggerContainer = model.getTriggerContainer()
        // 检查触发器是否存在。重放保留原触发类型，定时触发的构建重放后仍是定时触发，
        // 要校验的仍是它最初那个定时触发器，所以重放链上一路带着原触发器 id，
        // 否则编排变更后按类型找不到原来那一个
        val originTaskId = startParameters[PIPELINE_REPLAY_ORIGIN_TASK_ID]
        val matchedTrigger = if (originTaskId != null) {
            triggerContainer.elements.find { it.id == originTaskId }
        } else when (startType) {
            StartType.WEB_HOOK, StartType.TRIGGER_EVENT -> {
                triggerContainer.elements.find { it.id == startParameters[PIPELINE_START_TASK_ID] }
            }

            StartType.MANUAL, StartType.SERVICE -> {
                triggerContainer.elements.find { it is ManualTriggerElement }
            }

            StartType.REMOTE -> {
                triggerContainer.elements.find { it is RemoteTriggerElement }
            }

            StartType.TIME_TRIGGER -> {
                triggerContainer.elements.find { it.id == startParameters[PIPELINE_START_TASK_ID] }
            }

            else -> {
                EmptyElement()
            }
        }
        // 运行资源衔接不上时直接拒绝，二次确认放不过去。
        // forceTrigger 只表示用户接受「触发器已经不在或被关掉」，不能用来绕过运行资源。
        // 和重新执行同一条规则、同一组错误码，前端不会把它当成可确认的触发条件不满足。
        checkRerunRuntimeResource(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildInfo = buildInfo,
            startParameters = startParameters
        )
        val checkTriggerResult = forceTrigger || matchedTrigger?.takeIf { it.elementEnabled() } != null
        if (!checkTriggerResult) {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_TRIGGER_CONDITION_NOT_MATCH,
                params = arrayOf(resource.versionName ?: "")
            )
        }
        if (startType == StartType.WEB_HOOK || startType == StartType.TRIGGER_EVENT) {
            return pipelineTriggerEventService.getBuildTriggerDetail(
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId
            )?.let {
                pipelineTriggerReplayService.replayByBuild(
                    userId = userId,
                    projectId = projectId,
                    triggerDetail = it
                )
            } ?: throw ErrorCodeException(errorCode = ERROR_TRIGGER_EVENT_EXPIRED)
        }
        // 只有按 id 认定触发器的定时触发需要传递：手动、远程触发是按类型认定的，
        // 触发器 id 在编排变更后会变，带上反而会把正常的重放判成触发条件不满足
        (originTaskId ?: startParameters[PIPELINE_START_TASK_ID]?.takeIf { startType == StartType.TIME_TRIGGER })
            ?.let { startParameters[PIPELINE_REPLAY_ORIGIN_TASK_ID] = it }
        // 重放是把原来那次重跑一遍，触发类型要跟着原构建走，和重新执行保持一致：
        // 定时触发的构建重放后仍记为定时触发，否则执行记录里同一件事会出现两种触发类型。
        // 触发人由启动流程按触发类型从原启动参数里算回来（webhook 为提交人，定时等算不出的落到操作人），
        // 与重新执行同口径，触发来源不因重放而改变。
        // 子流水线触发例外：父构建的上下文无法复现，按手动执行处理
        val replayStartType = if (startType == StartType.PIPELINE) StartType.MANUAL else startType
        // 原构建若是重放产生的，启动参数里会带上一次的重放标记。先去掉，避免和这次要写的标记混在一起
        startParameters.remove(PIPELINE_REPLAY_ORIGIN_BUILD_ID)
        return buildManualStartup(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            channelCode = buildInfo.channelCode,
            values = startParameters,
            startType = replayStartType,
            replayOriginBuildId = buildId
        )
    }

    /**
     * 校验原构建的运行资源与流水线当前绑定的是否还能衔接，判定口径见
     * [RuntimeResourceResolver.checkRerunRuntimeResource]。只有创作流由设置指定运行资源，其它渠道不参与。
     *
     * 启动参数里缺的节点、环境从构建变量补回，与重新执行同口径，重放随后按它们在原机器上启动。
     * 原构建跑在单台机器上时去掉记下的环境：那不是原构建认定的环境，留着会让启动流程拿它去校验节点归属。
     */
    private fun checkRerunRuntimeResource(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildInfo: BuildInfo,
        startParameters: MutableMap<String, String>
    ) {
        if (buildInfo.channelCode != ChannelCode.CREATIVE_STREAM) return
        listOf(NODE_AGENT_ID, NODE_ENV_HASH_ID).forEach { key ->
            if (!startParameters[key].isNullOrBlank()) return@forEach
            buildVariableService.getVariable(projectId, pipelineId, buildInfo.buildId, key)
                ?.takeIf { it.isNotBlank() }?.let { startParameters[key] = it }
        }
        val originGroup = runtimeResourceResolver.checkRerunRuntimeResource(
            projectId = projectId,
            userId = pipelineRepositoryService.getPipelineOauthUser(projectId, pipelineId) ?: userId,
            originResource = pipelineRepositoryService.getRuntimeResourceByPipelineVersion(
                projectId = projectId,
                pipelineId = pipelineId,
                pipelineVersion = buildInfo.version
            ),
            currentSetting = pipelineRepositoryService.getSetting(projectId, pipelineId),
            startParameters = startParameters
        )
        if (originGroup == false) startParameters.remove(NODE_ENV_HASH_ID)
    }

    fun getByTaskId(
        projectId: String,
        pipelineId: String,
        buildId: String,
        taskId: String
    ) = pipelineTaskService.getByTaskId(
        projectId = projectId,
        buildId = buildId,
        taskId = taskId
    )

    fun buildRestart(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String
    ): String {
        // 校验用户是否有执行流水线权限
        val permission = AuthPermission.EXECUTE
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = permission,
            message = MessageUtil.getMessageByLocale(
                CommonMessageCode.USER_NOT_PERMISSIONS_OPERATE_PIPELINE,
                I18nUtil.getLanguage(userId),
                arrayOf(
                    userId,
                    projectId,
                    permission.getI18n(I18nUtil.getLanguage(userId)),
                    pipelineId
                )
            )
        )
        // 校验是否pipeline跟buildId匹配, 防止误传参数
        val buildInfo = checkPipelineInfo(projectId, pipelineId, buildId)
        // 防止接口有并发问题
        val redisLock = PipelineRefreshBuildLock(redisOperation, buildId)
        try {
            if (redisLock.tryLock()) {
                // 同一个buildId只能有一个在refresh的请求
                if (pipelineRedisService.getBuildRestartValue(buildId) != null) {
                    throw ErrorCodeException(
                        statusCode = Response.Status.BAD_REQUEST.statusCode,
                        errorCode = ProcessMessageCode.ERROR_RESTART_EXSIT,
                        params = arrayOf(buildId)
                    )
                }

                // 目标构建已经结束,直接按原有启动参数新发起一次构建,此次构建会遵循流水线配置的串行阈值
                if (buildInfo.status.isFinish()) {
                    return buildRestartPipeline(
                        projectId = projectId,
                        pipelineId = pipelineId,
                        buildInfo = buildInfo
                    )
                }

                // 锁定当前构建refresh操作
                pipelineRedisService.setBuildRestartValue(buildId)
                // 取消当次构建
                pipelineRuntimeService.cancelBuild(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId,
                    userId = userId,
                    executeCount = buildInfo.executeCount,
                    buildStatus = BuildStatus.CANCELED,
                    buildEndInfo = BuildEndInfo.ofCancelUser(
                        operator = userId,
                        reasonCode = ProcessMessageCode.BK_BUILD_CANCEL_USER_RESTART
                    )
                )
                return buildRestartPipeline(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildInfo = buildInfo
                )
            }
        } finally {
            redisLock.unlock()
        }
        throw ErrorCodeException(
            statusCode = Response.Status.BAD_REQUEST.statusCode,
            errorCode = ProcessMessageCode.ERROR_RESTART_EXSIT,
            params = arrayOf(buildId)
        )
    }

    fun getBuildParamFormProp(
        projectId: String,
        pipelineId: String,
        includeConst: Boolean?,
        includeNotRequired: Boolean?,
        userId: String,
        version: Int?,
        isTemplate: Boolean?,
        subModel: Model? = null
    ): List<PipelineBuildParamFormProp> {
        val model: Model = if (isTemplate == true) {
            // 模板触发器
            val templateVersion = version?.toLong()
            try {
                pipelineRepositoryService.getTemplateVersionRecord(
                    templateId = pipelineId,
                    version = templateVersion
                )?.template?.let {
                    JsonUtil.to(it, Model::class.java)
                } ?: (pipelineTemplateResourceService.get(
                    projectId = projectId,
                    templateId = pipelineId,
                    version = templateVersion!!
                ).model as Model)
            } catch (e: Exception) {
                logger.error("parse process($pipelineId) model fail", e) // 记录更具体的错误
                throw ErrorCodeException(
                    errorCode = ProcessMessageCode.ERROR_TEMPLATE_NOT_EXISTS,
                    params = arrayOf(pipelineId) // 传递模板ID以便于错误定位
                )
            }
        } else {
            // 非模板触发器
            subModel ?: pipelineRepositoryService.getBuildTriggerInfo(
                projectId, pipelineId, version
            ).second.model
        }
        val triggerContainer = model.getTriggerContainer()
        val properties = getBuildManualParams(
            projectId = projectId,
            pipelineId = pipelineId,
            version = model.latestVersion,
            userId = userId,
            debug = false,
            checkPermission = true,
            triggerParams = triggerContainer.params,
            isTemplate = isTemplate,
            channelCode = ChannelCode.getRequestChannelCode()
        ).toMutableList()
        // 推荐版本号需额外处理
        handleVersionParam(properties, triggerContainer.buildNo)
        val parameter = ArrayList<PipelineBuildParamFormProp>()
        val prop = properties.filter {
            val const = if (includeConst == false) {
                it.constant != true
            } else {
                true
            }
            val required = if (includeNotRequired == false) {
                it.required
            } else {
                true
            }
            const && required && it.id != NODE_AGENT_ID
        }
        for (item in prop) {
            if (item.type == BuildFormPropertyType.MULTIPLE || item.type == BuildFormPropertyType.ENUM) {
                val keyList = ArrayList<StartUpInfo>()
                val valueList = ArrayList<StartUpInfo>()
                val defaultValue = item.defaultValue.toString()
                item.options?.forEach { option ->
                    valueList.add(
                        StartUpInfo(
                            id = option.key,
                            name = option.value
                        )
                    )
                }
                val info = PipelineBuildParamFormProp(
                    key = item.id,
                    keyDisable = true,
                    keyType = "input",
                    keyListType = "",
                    keyUrl = "",
                    keyUrlQuery = ArrayList(),
                    keyList = keyList,
                    keyMultiple = false,
                    value = if (item.type == BuildFormPropertyType.MULTIPLE) {
                        if (defaultValue.isBlank()) {
                            ArrayList()
                        } else {
                            defaultValue.split(",")
                        }
                    } else {
                        defaultValue
                    },
                    valueDisable = false,
                    valueType = "select",
                    valueListType = "list",
                    valueUrl = "",
                    valueUrlQuery = ArrayList(),
                    valueList = valueList,
                    valueMultiple = item.type == BuildFormPropertyType.MULTIPLE,
                    type = item.type.value
                )
                parameter.add(info)
            } else {
                val keyList = ArrayList<StartUpInfo>()
                val valueList = ArrayList<StartUpInfo>()
                val info = PipelineBuildParamFormProp(
                    key = item.id,
                    keyDisable = true,
                    keyType = "input",
                    keyListType = "",
                    keyUrl = "",
                    keyUrlQuery = ArrayList(),
                    keyList = keyList,
                    keyMultiple = false,
                    value = item.defaultValue,
                    valueDisable = false,
                    valueType = "input",
                    valueListType = "",
                    valueUrl = "",
                    valueUrlQuery = ArrayList(),
                    valueList = valueList,
                    valueMultiple = false,
                    type = item.type.value
                )
                parameter.add(info)
            }
        }
        return parameter
    }

    fun getBuildVersionDiff(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String
    ): BuildVersionDiff? {
        // 校验用户是否有查看权限
        val permission = AuthPermission.VIEW
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = permission,
            message = MessageUtil.getMessageByLocale(
                CommonMessageCode.USER_NOT_PERMISSIONS_OPERATE_PIPELINE,
                I18nUtil.getLanguage(userId),
                arrayOf(
                    userId,
                    projectId,
                    permission.getI18n(I18nUtil.getLanguage(userId)),
                    pipelineId
                )
            )
        )
        val currBuildInfo = pipelineRuntimeService.getBuildInfo(
            projectId = projectId, pipelineId = pipelineId, buildId = buildId
        ) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
            params = arrayOf(buildId)
        )
        if (currBuildInfo.buildNum == 1 || currBuildInfo.versionChange == false || currBuildInfo.debug) {
            return null
        }
        val prevBuildInfo = pipelineRuntimeService.getBuildInfoByBuildNum(
            projectId = projectId,
            pipelineId = pipelineId,
            buildNum = currBuildInfo.buildNum - 1
        )
        return BuildVersionDiff(
            currVersion = currBuildInfo.version,
            currVersionName = currBuildInfo.versionName,
            prevVersion = prevBuildInfo?.version,
            prevVersionName = prevBuildInfo?.versionName,
            buildVersionDiffs = emptyList()
        )
    }

    fun canReplay(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String
    ): Boolean {
        // 校验是否pipeline跟buildId匹配, 防止误传参数
        val buildInfo = checkPipelineInfo(projectId, pipelineId, buildId)
        return when (StartType.toStartType(buildInfo.trigger)) {
            StartType.WEB_HOOK -> {
                pipelineTriggerEventService.getBuildTriggerDetail(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId
                ) != null
            }

            else -> true
        }
    }

    fun getBuildFailedTasks(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int?
    ) = buildRecordService.getBuildFailedTasks(
        projectId = projectId,
        pipelineId = pipelineId,
        buildId = buildId,
        executeCount = executeCount
    )

    fun getPipelineYamlVersion(
        projectId: String,
        pipelineId: String,
        branchName: String,
        yamlParams: MutableMap<String, BuildParameters>
    ) = pipelineYamlFacadeService.getPipelineYamlVersion(
        projectId = projectId,
        pipelineId = pipelineId,
        branch = branchName,
        yamlParams = yamlParams
    )

    private fun getBuildManualParams(
        projectId: String,
        pipelineId: String,
        version: Int,
        userId: String?,
        debug: Boolean,
        checkPermission: Boolean,
        triggerParams: List<BuildFormProperty>,
        manualBuildMsg: String? = null,
        isTemplate: Boolean? = false,
        channelCode: ChannelCode = ChannelCode.getRequestChannelCode()
    ): List<BuildFormProperty> {
        if (checkPermission) {
            if (isTemplate == true) {
                pipelineTemplatePermissionService.checkPipelineTemplatePermissionWithMessage(
                    userId = userId!!,
                    projectId = projectId,
                    templateId = pipelineId,
                    permission = AuthPermission.EDIT
                )
            } else {
                // 不用校验查看权限，只校验执行权限
                val permission = AuthPermission.EXECUTE
                pipelinePermissionService.validPipelinePermission(
                    userId = userId!!,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    permission = permission,
                    message = MessageUtil.getMessageByLocale(
                        CommonMessageCode.USER_NOT_PERMISSIONS_OPERATE_PIPELINE,
                        I18nUtil.getLanguage(userId),
                        arrayOf(
                            userId, projectId, permission.getI18n(I18nUtil.getLanguage(userId)), pipelineId
                        )
                    )
                )
            }
        }
        // #2902 默认增加构建信息
        val params = mutableListOf<BuildFormProperty>()
        if (!debug) params.add(
            BuildFormProperty(
                id = PIPELINE_BUILD_MSG,
                required = true,
                type = BuildFormPropertyType.STRING,
                defaultValue = manualBuildMsg ?: "",
                value = manualBuildMsg ?: "",
                options = null,
                desc = I18nUtil.getCodeLanMessage(
                    messageCode = ProcessMessageCode.BUILD_MSG_DESC,
                    language = I18nUtil.getLanguage(userId)
                ),
                repoHashId = null,
                relativePath = null,
                scmType = null,
                containerType = null,
                glob = null,
                properties = null,
                label = I18nUtil.getCodeLanMessage(messageCode = ProcessMessageCode.BUILD_MSG_LABEL),
                placeholder = I18nUtil.getCodeLanMessage(messageCode = ProcessMessageCode.BUILD_MSG_MANUAL),
                propertyType = BuildPropertyType.BUILD.name
            )
        )
        if (channelCode == ChannelCode.CREATIVE_STREAM) {
            // 单体运行资源（数字分身 / 云桌面）固定一台机器，不展示「运行节点」，由启动时按运行资源解析
            val envHashId = pipelineRepositoryService.getSettingByPipelineVersion(
                projectId = projectId,
                pipelineId = pipelineId,
                pipelineVersion = version
            )?.runtimeResource()?.envHashId
            envHashId?.let {
                val payload = mapOf(
                    "type" to "remote",
                    "url" to "/environment/api/user/environment/$projectId/$envHashId/listNodesNew?page=-1",
                    "dataPath" to "data.records",
                    "paramName" to "displayName",
                    "paramId" to "agentHashId"
                )
                params.add(
                    BuildFormProperty(
                        id = NODE_AGENT_ID,
                        required = true,
                        type = BuildFormPropertyType.ENUM,
                        defaultValue = "",
                        value = "",
                        options = null,
                        desc = I18nUtil.getCodeLanMessage(ProcessMessageCode.BK_CREATIVE_STREAM_NODE_DESC),
                        repoHashId = null,
                        relativePath = null,
                        scmType = null,
                        containerType = null,
                        glob = null,
                        properties = null,
                        label = I18nUtil.getCodeLanMessage(ProcessMessageCode.BK_CREATIVE_STREAM_NODE_LABEL),
                        propertyType = BuildPropertyType.BUILD.name,
                        valueNotEmpty = true,
                        payload = payload
                    )
                )
            }
        }
        params.addAll(
            filterParams(
                userId = if (checkPermission) userId else null,
                projectId = projectId,
                pipelineId = pipelineId,
                params = triggerParams,
                channelCode = channelCode
            )
        )

        BuildPropertyCompatibilityTools.fix(params)
        return params
    }

    private fun buildRestartPipeline(
        projectId: String,
        pipelineId: String,
        buildInfo: BuildInfo
    ): String {
        // 按原有的启动参数组装启动参数(排除重试次数)
        val startParameters = mutableMapOf<String, String>()
        buildInfo.buildParameters?.filter {
            it.key != PIPELINE_RETRY_COUNT
        }?.forEach {
            startParameters[it.key] = it.value.toString()
        }
        val startType = StartType.toStartType(buildInfo.trigger)
        // 发起新构建
        return if (startType == StartType.WEB_HOOK) {
            webhookBuildParameterService.getBuildParameters(
                projectId = projectId,
                buildId = buildInfo.buildId
            )?.forEach { param ->
                startParameters[param.key] = param.value.toString()
            }
            webhookTriggerPipelineBuild(
                userId = buildInfo.startUser,
                projectId = projectId,
                pipelineId = pipelineId,
                parameters = startParameters,
                checkPermission = false,
                startType = startType
            )!!
        } else {
            // 发起新构建
            buildManualStartup(
                userId = buildInfo.startUser,
                startType = StartType.MANUAL,
                projectId = projectId,
                pipelineId = pipelineId,
                values = startParameters,
                channelCode = buildInfo.channelCode
            ).id
        }
    }

    private fun checkPipelineInfo(projectId: String, pipelineId: String, buildId: String): BuildInfo {
        return pipelineRuntimeService.getBuildInfo(projectId, pipelineId, buildId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )
    }

    private fun checkManualReviewParamOut(
        type: ManualReviewParamType,
        originParam: ManualReviewParam,
        param: String
    ) {
        when (type) {
            ManualReviewParamType.MULTIPLE -> {
                if (!originParam.options!!.map { it.key }.toList().containsAll(param.split(","))) {
                    throw ParamBlankException("param: ${originParam.key} value not in multipleParams")
                }
            }

            ManualReviewParamType.ENUM -> {
                if (!originParam.options!!.map { it.key }.toList().contains(param)) {
                    throw ParamBlankException("param: ${originParam.key} value not in enumParams")
                }
            }

            ManualReviewParamType.BOOLEAN -> {
                originParam.value = param.toBoolean()
            }

            ManualReviewParamType.CHECKBOX -> {
                val value = param.toBoolean()
                if (originParam.required && !value) {
                    throw ParamBlankException("param: ${originParam.key} value must be true")
                }
                originParam.value = value
            }

            else -> {
                originParam.value = param
            }
        }
    }

    private fun checkManualReviewParam(params: MutableList<ManualReviewParam>) {
        params.forEach { item ->
            val value = item.value.toString()
            if (item.required && value.isBlank()) {
                throw ParamBlankException("requiredParam: ${item.key}  is Null")
            }
            if (value.isBlank()) {
                return@forEach
            }
            checkManualReviewParamOut(item.valueType, item, value)
        }
    }

    private fun handleVersionParam(pipelineProps: MutableList<BuildFormProperty>, buildNo: BuildNo?) {
        buildNo?.let {
            // 固定版本号且为入参则填入
            if (it.required == true) {
                pipelineProps.forEach { formProp ->
                    if (VERSION_PARAMS.contains(formProp.id)) {
                        formProp.required = true
                        formProp.type = BuildFormPropertyType.LONG
                    }
                }
                if (it.buildNoType == BuildNoType.CONSISTENT) {
                    pipelineProps.add(
                        BuildFormProperty(
                            id = BUILD_NO,
                            required = true,
                            type = BuildFormPropertyType.LONG,
                            defaultValue = it.buildNo,
                            options = null,
                            desc = null,
                            repoHashId = null,
                            relativePath = null,
                            scmType = null,
                            containerType = null,
                            glob = null,
                            properties = null
                        )
                    )
                }
            }
        }
    }
}
