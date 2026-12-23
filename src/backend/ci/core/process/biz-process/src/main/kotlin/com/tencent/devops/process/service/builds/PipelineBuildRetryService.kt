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

import com.tencent.devops.common.api.check.Preconditions
import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.util.MessageUtil
import com.tencent.devops.common.api.util.timestampmilli
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.pipeline.container.Container
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.enums.BuildFormPropertyType
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.pipeline.enums.StartType
import com.tencent.devops.common.pipeline.pojo.BuildParameters
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.engine.control.lock.BuildIdLock
import com.tencent.devops.process.engine.control.lock.StageIdLock
import com.tencent.devops.process.engine.pojo.BuildInfo
import com.tencent.devops.process.engine.pojo.PipelineBuildContainer
import com.tencent.devops.process.engine.pojo.PipelineInfo
import com.tencent.devops.process.engine.service.PipelineContainerService
import com.tencent.devops.process.engine.service.PipelineRepositoryService
import com.tencent.devops.process.engine.service.PipelineRuntimeService
import com.tencent.devops.process.engine.service.PipelineStageService
import com.tencent.devops.process.engine.service.PipelineTaskService
import com.tencent.devops.process.engine.service.WebhookBuildParameterService
import com.tencent.devops.process.engine.service.record.PipelineBuildRecordService
import com.tencent.devops.process.permission.PipelinePermissionService
import com.tencent.devops.process.pojo.BuildId
import com.tencent.devops.process.pojo.pipeline.PipelineResourceVersion
import com.tencent.devops.process.service.BuildVariableService
import com.tencent.devops.process.service.PipelineTaskPauseService
import com.tencent.devops.process.service.SubPipelineRetryAttachService
import com.tencent.devops.process.service.pipeline.PipelineBuildService
import com.tencent.devops.process.service.pipeline.RuntimeResourceResolver
import com.tencent.devops.process.utils.NODE_AGENT_ID
import com.tencent.devops.process.utils.NODE_ENV_HASH_ID
import com.tencent.devops.process.utils.PIPELINE_RETRY_ALL_FAILED_CONTAINER
import com.tencent.devops.process.utils.PIPELINE_RETRY_BUILD_ID
import com.tencent.devops.process.utils.PIPELINE_RETRY_COUNT
import com.tencent.devops.process.utils.PIPELINE_RETRY_MATRIX_CONTAINER_ID
import com.tencent.devops.process.utils.PIPELINE_RETRY_MATRIX_GROUP_ID
import com.tencent.devops.process.utils.PIPELINE_RETRY_RUNNING_BUILD
import com.tencent.devops.process.utils.PIPELINE_RETRY_START_TASK_ID
import com.tencent.devops.process.utils.PIPELINE_RETRY_TASK_IN_CONTAINER_ID
import com.tencent.devops.process.utils.PIPELINE_RETRY_TASK_IN_STAGE_ID
import com.tencent.devops.process.utils.PIPELINE_SKIP_FAILED_TASK
import com.tencent.devops.process.utils.PIPELINE_START_TASK_ID
import com.tencent.devops.process.utils.PipelineVarUtil
import jakarta.ws.rs.core.Response
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.time.LocalDateTime

@Service
class PipelineBuildRetryService @Autowired constructor(
    private val pipelinePermissionService: PipelinePermissionService,
    private val redisOperation: RedisOperation,
    private val pipelineRepositoryService: PipelineRepositoryService,
    private val pipelineRuntimeService: PipelineRuntimeService,
    private val webhookBuildParameterService: WebhookBuildParameterService,
    private val buildVariableService: BuildVariableService,
    private val pipelineTaskPauseService: PipelineTaskPauseService,
    private val pipelineBuildService: PipelineBuildService,
    private val pipelineStageService: PipelineStageService,
    private val pipelineTaskService: PipelineTaskService,
    private val pipelineContainerService: PipelineContainerService,
    private val pipelineBuildRecordService: PipelineBuildRecordService,
    private val subPipelineRetryAttachService: SubPipelineRetryAttachService,
    private val runtimeResourceResolver: RuntimeResourceResolver
) {

    @Value("\${pipeline.build.retry.limit_days:28}")
    private var retryLimitDays: Int = 28

    @Suppress("CyclomaticComplexMethod", "NestedBlockDepth")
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
        checkPermission: Boolean? = true
    ): BuildId {
        if (checkPermission!!) {
            val permission = AuthPermission.EXECUTE
            pipelinePermissionService.validPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                permission = permission,
                message = MessageUtil.getMessageByLocale(
                    CommonMessageCode.USER_NOT_PERMISSIONS_OPERATE_PIPELINE,
                    I18nUtil.getLanguage(userId),
                    arrayOf(userId, projectId, permission.getI18n(I18nUtil.getLanguage(userId)), pipelineId)
                )
            )
        }

        BuildIdLock(redisOperation = redisOperation, buildId = buildId).use { redisLock ->
            redisLock.lock()
            return retryWithinLock(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                taskId = taskId,
                failedContainer = failedContainer,
                skipFailedTask = skipFailedTask,
                isMobile = isMobile,
                channelCode = channelCode
            )
        }
    }

    /**
     * #8609 在调用方已持有 BuildIdLock(buildId) 的前提下执行构建重试。
     * 供手动 retry() 与子流水线重试联动 SubPipelineRetrySyncService 共同复用，
     * 保证单步重试、运行中局部重试、矩阵子步骤局部重试与并发拦截逻辑完全一致。
     *
     * @param preAcquiredStageLock 运行中重试时是否已由调用方以非阻塞方式持有 StageIdLock
     * @param clearAttachOnRetry true 表示普通手动重试，需清理残留的子流水线绑定凭证以防误复用旧子构建
     * @param frequencyLimit 是否受构建频率限制（子流水线联动与 SubPipelineStartUpService 对齐为 false）
     * @param extraParamMap 调用方附加透传的构建参数（如多级子流水线回溯链路）
     */
    @Suppress("CyclomaticComplexMethod", "NestedBlockDepth", "LongParameterList")
    internal fun retryWithinLock(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        taskId: String? = null,
        failedContainer: Boolean? = false,
        skipFailedTask: Boolean? = false,
        isMobile: Boolean = false,
        channelCode: ChannelCode? = ChannelCode.getRequestChannelCode(),
        preAcquiredStageLock: Boolean = false,
        clearAttachOnRetry: Boolean = true,
        frequencyLimit: Boolean = true,
        extraParamMap: Map<String, BuildParameters> = emptyMap()
    ): BuildId {
        val buildInfo = pipelineRuntimeService.getBuildInfo(projectId, buildId)
            ?: throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )

        if (buildInfo.pipelineId != pipelineId) {
            throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_PIPLEINE_INPUT)
        }
        // #8609 并发竞态拦截：构建刚被子流水线回调或并发请求切为 QUEUE/QUEUE_CACHE 时，
        // 统一返回重复重试错误，避免全量/Job 重试误入 runningBuildRetry 抛出 PARAMETER_IS_NULL。
        if (!buildInfo.isFinish() && buildInfo.status.isReadyToRun()) {
            throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_DUPLICATE_BUILD_RETRY_ACT)
        }
        buildInfo.startTime?.let {
            // 判断当前时间是否超过最大重试时间
            if (LocalDateTime.now().minusDays(retryLimitDays.toLong()).timestampmilli() - it > 0) {
                throw ErrorCodeException(
                    errorCode = ProcessMessageCode.ERROR_PIPELINE_RETRY_TIME_INVALID,
                    params = arrayOf(retryLimitDays.toString())
                )
            }
        }

        val (readyToBuildPipelineInfo, resource, _) = pipelineRepositoryService.getBuildTriggerInfo(
            projectId, pipelineId, buildInfo.version
        )
        if (readyToBuildPipelineInfo.locked == true) {
            throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_PIPELINE_LOCK)
        }

        checkRuntimeResourceStillMatch(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildInfo = buildInfo
        )

        resource.model = pipelineBuildRecordService.getRecordModel(
            projectId = projectId,
            pipelineId = pipelineId,
            version = buildInfo.version,
            buildId = buildId,
            executeCount = buildInfo.executeCount,
            debug = buildInfo.debug
        ) ?: throw ErrorCodeException(
            errorCode = ProcessMessageCode.ERROR_PIPELINE_MODEL_NOT_EXISTS
        )

        val paramMap = mutableMapOf<String, BuildParameters>()
        // #2821 构建重试均要传递触发插件ID，否则当有多个事件触发插件时，rebuild后触发器的标记不对
        buildVariableService.getVariable(
            projectId, pipelineId, buildId, PIPELINE_START_TASK_ID
        )?.let { startTaskId ->
            paramMap[PIPELINE_START_TASK_ID] = BuildParameters(PIPELINE_START_TASK_ID, startTaskId)
        }

        val webHookStartParam = mutableMapOf<String, BuildParameters>()
        // 填充构建参数时，若为流水线基础变量，则需补充[variable.]前缀
        val paramKeys = resource.model.getTriggerContainer().params.map { it.id }
        buildInfo.buildParameters?.forEach { param ->
            webHookStartParam[param.key] = param
            if (paramKeys.contains(param.key)) {
                val variableKey = PipelineVarUtil.getVariableKey(param.key)
                webHookStartParam[variableKey] = param.copy(
                    key = variableKey
                )
            }
        }
        webhookBuildParameterService.getBuildParameters(
            projectId = projectId, buildId = buildId
        )?.forEach { param ->
            webHookStartParam[param.key] = param
        }

        if (!taskId.isNullOrBlank()) {
            findRetryStartTaskId(
                userId = userId,
                projectId = projectId,
                buildId = buildId,
                taskId = taskId,
                skipFailedTask = skipFailedTask,
                failedContainer = failedContainer,
                buildInfo = buildInfo,
                paramMap = paramMap,
                resource = resource
            )
        } else {
            // 完整构建重试，去掉启动参数中的重试插件ID保证不冲突，同时保留重试次数，并清理VAR表内容
            try {
                paramMap.putAll(webHookStartParam)
                val setting = pipelineRepositoryService.getSetting(projectId, pipelineId)
                if (setting?.cleanVariablesWhenRetry == true) {
                    buildVariableService.deleteBuildVars(projectId, pipelineId, buildId)
                }
            } catch (ignored: Exception) {
                logger.warn("ENGINE|$buildId|Fail to get the startup param: $ignored")
            }
        }

        // 环境类运行资源的节点是上次启动时选定的。Stage/Job/插件重试不会重新带上启动参数，
        // 这里沿用上次的节点，避免被「必须指定运行节点」拦住。
        reusePreviousRuntimeNode(
            channelCode = buildInfo.channelCode,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            paramMap = paramMap,
            webHookStartParam = webHookStartParam
        )

        // 重置因暂停而变化的element(需同时支持流水线重试和stage重试, task重试), model不在这保存，在startBuild中保存
        pipelineTaskPauseService.resetElementWhenPauseRetry(projectId, buildId, resource.model)

        // rebuild重试计数
        val retryCount = (paramMap[PIPELINE_RETRY_COUNT]?.value?.toString()?.toInt() ?: 0) + 1

        logger.info(
            "ENGINE|$buildId|RETRY_PIPELINE_ORIGIN|taskId=$taskId|$pipelineId|" +
                    "retryCount=$retryCount|fc=$failedContainer|skip=$skipFailedTask"
        )

        paramMap[PIPELINE_RETRY_COUNT] = BuildParameters(PIPELINE_RETRY_COUNT, retryCount)
        paramMap[PIPELINE_RETRY_BUILD_ID] = BuildParameters(PIPELINE_RETRY_BUILD_ID, buildId, readOnly = true)
        if (extraParamMap.isNotEmpty()) {
            paramMap.putAll(extraParamMap)
        }

        // #8609 普通手动重试前清理可能残留的子流水线自动绑定凭证，确保用户手动重跑一定会启动全新的子构建
        if (clearAttachOnRetry) {
            if (taskId.isNullOrBlank() || taskId.startsWith("stage-")) {
                subPipelineRetryAttachService.clearBuildAttachInfos(projectId, buildId)
            } else {
                val retryStartTaskId = paramMap[PIPELINE_RETRY_START_TASK_ID]?.value?.toString()
                if (!retryStartTaskId.isNullOrBlank() && retryStartTaskId == taskId) {
                    subPipelineRetryAttachService.clearTaskAttachInfo(projectId, buildId, retryStartTaskId)
                } else {
                    // Job 级或矩阵批量重试可能覆盖多个子流水线步骤，直接清理整条构建的残留凭证
                    subPipelineRetryAttachService.clearBuildAttachInfos(projectId, buildId)
                }
            }
        }

        val startType = StartType.toStartType(buildInfo.trigger)
        return if (!buildInfo.isFinish()) {
            runningBuildRetry(
                userId = userId,
                pipeline = readyToBuildPipelineInfo,
                startType = startType,
                paramMap = paramMap,
                channelCode = channelCode ?: ChannelCode.getRequestChannelCode(),
                isMobile = isMobile,
                resource = resource,
                buildInfo = buildInfo,
                webHookStartParam = webHookStartParam,
                preAcquiredStageLock = preAcquiredStageLock,
                frequencyLimit = frequencyLimit
            )
        } else {
            pipelineBuildService.startPipeline(
                userId = userId,
                originTriggerUser = buildInfo.triggerUser,
                pipeline = readyToBuildPipelineInfo,
                startType = startType,
                pipelineParamMap = paramMap,
                channelCode = channelCode ?: ChannelCode.getRequestChannelCode(),
                isMobile = isMobile,
                resource = resource,
                signPipelineVersion = buildInfo.version,
                frequencyLimit = frequencyLimit,
                handlePostFlag = false,
                debug = buildInfo.debug,
                webHookStartParam = webHookStartParam
            )
        }
    }

    /**
     * 原构建的运行资源与流水线当前绑定的运行资源衔接不上时，重新执行直接拒绝，判定见
     * [RuntimeResourceResolver.checkRerunRuntimeResource]，与重放同一条规则。
     * 重新执行读的是原构建版本的设置，必须在这里按当前设置校验一次，否则当前设置的变更在重新执行时看不见。
     *
     * 只拦已结束构建的重跑。构建还在跑时的局部重试是在补完这一次执行，机器已经占住了，
     * 不能因为流水线期间改绑了别的环境就把它拦死，那会让正在跑的构建再也无法继续。
     */
    private fun checkRuntimeResourceStillMatch(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildInfo: BuildInfo
    ) {
        if (buildInfo.channelCode != ChannelCode.CREATIVE_STREAM) return
        if (!buildInfo.isFinish()) return
        val startParameters = buildInfo.buildParameters
            ?.associate { it.key to it.value.toString() }?.toMutableMap() ?: mutableMapOf()
        // 启动参数里没有节点、环境时以构建变量为准，与 reusePreviousRuntimeNode 同口径
        listOf(NODE_AGENT_ID, NODE_ENV_HASH_ID).forEach { key ->
            if (!startParameters[key].isNullOrBlank()) return@forEach
            buildVariableService.getVariable(projectId, pipelineId, buildInfo.buildId, key)
                ?.takeIf { it.isNotBlank() }?.let { startParameters[key] = it }
        }
        runtimeResourceResolver.checkRerunRuntimeResource(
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
    }

    /**
     * 重试沿用上一次已经跑过的节点。整次重试已经把启动参数抄进 [paramMap]，这里只补缺。
     */
    private fun reusePreviousRuntimeNode(
        channelCode: ChannelCode,
        projectId: String,
        pipelineId: String,
        buildId: String,
        paramMap: MutableMap<String, BuildParameters>,
        webHookStartParam: Map<String, BuildParameters>
    ) {
        // 只有该渠道会把节点当成启动必填项。其它流水线的 Stage 重试不能因为同名变量被改派
        if (channelCode != ChannelCode.CREATIVE_STREAM) return
        // 节点和它所属的环境要一起沿用：只带节点的话，启动时拿不到原构建认定的环境，
        // 就无从判断这个节点是不是已经被移出环境了
        listOf(NODE_AGENT_ID, NODE_ENV_HASH_ID).forEach { key ->
            if (!paramMap[key]?.value?.toString().isNullOrBlank()) return@forEach
            val previous = webHookStartParam[key]?.takeIf { it.value.toString().isNotBlank() }
                ?: buildVariableService.getVariable(projectId, pipelineId, buildId, key)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { BuildParameters(key = key, value = it, readOnly = true) }
                ?: return@forEach
            paramMap[key] = previous
        }
    }

    @Suppress("LongParameterList")
    private fun runningBuildRetry(
        userId: String,
        pipeline: PipelineInfo,
        startType: StartType,
        paramMap: MutableMap<String, BuildParameters>,
        channelCode: ChannelCode,
        isMobile: Boolean,
        resource: PipelineResourceVersion,
        buildInfo: BuildInfo,
        webHookStartParam: MutableMap<String, BuildParameters> = mutableMapOf(),
        preAcquiredStageLock: Boolean = false,
        frequencyLimit: Boolean = true
    ): BuildId {
        if (buildInfo.isStageSuccess()) {
            throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_DUPLICATE_BUILD_RETRY_ACT)
        }
        val retryTaskInStageId = paramMap[PIPELINE_RETRY_TASK_IN_STAGE_ID]?.value?.toString()
            ?: throw ErrorCodeException(
                errorCode = CommonMessageCode.PARAMETER_IS_NULL,
                params = arrayOf(PIPELINE_RETRY_TASK_IN_STAGE_ID)
            )
        val doStart: () -> BuildId = {
            checkStatus(pipeline = pipeline, buildInfo = buildInfo, paramMap = paramMap)
            pipelineBuildService.startPipeline(
                userId = userId,
                originTriggerUser = buildInfo.triggerUser,
                pipeline = pipeline,
                startType = startType,
                pipelineParamMap = paramMap,
                channelCode = channelCode,
                isMobile = isMobile,
                resource = resource,
                signPipelineVersion = buildInfo.version,
                frequencyLimit = frequencyLimit,
                handlePostFlag = false,
                debug = buildInfo.debug,
                webHookStartParam = webHookStartParam
            )
        }
        if (preAcquiredStageLock) {
            return doStart()
        }
        // 运行中重试,需要判断当前的stage的状态,防止当前stage已经执行完成,准备往下一个stage执行,那么运行中重试就会导致执行异常
        val stageIdLock = StageIdLock(redisOperation, buildInfo.buildId, retryTaskInStageId)
        return stageIdLock.use {
            if (!stageIdLock.tryLock()) {
                throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_DUPLICATE_BUILD_RETRY_ACT)
            }
            doStart()
        }
    }

    private fun findRetryStartTaskId(
        userId: String,
        projectId: String,
        buildId: String,
        taskId: String?,
        failedContainer: Boolean?,
        skipFailedTask: Boolean?,
        buildInfo: BuildInfo,
        paramMap: MutableMap<String, BuildParameters>,
        resource: PipelineResourceVersion
    ) {
        buildInfo.buildParameters?.associateBy { it.key }?.get(PIPELINE_RETRY_COUNT)?.let { param ->
            paramMap[param.key] = param
        }
        // stage/job/task级重试
        val lastTimeBuildContainers = pipelineContainerService.listByBuildId(projectId, buildId)
        resource.model.stages.forEach { s ->
            // stage 级重试
            if (s.id == taskId) {
                fillRetryStageParams(projectId, buildId, s, paramMap, failedContainer, skipFailedTask)
                return
            }
            s.containers.forEach { c ->
                // 矩阵父容器：支持子Job整体/子插件/矩阵级批量的局部重试（子容器在DB中已存在）。
                // 未命中局部重试（如对整个矩阵Job做普通重试）时继续走下方普通逻辑（全量重分裂），保持存量行为不变。
                // 模型偶发丢失 matrixGroupFlag 时，用 DB 组键识别真实矩阵父壳，避免误入普通 Job。
                val matrixGroupDbId = pipelineContainerService.resolveMatrixGroupDbId(
                    matrixContainer = c,
                    lastTimeBuildContainers = lastTimeBuildContainers,
                    stageId = s.id
                )
                if ((c.matrixGroupFlag == true || matrixGroupDbId != null) &&
                    findRetryInMatrixGroup(
                        userId = userId,
                        projectId = projectId,
                        buildId = buildId,
                        taskId = taskId,
                        failedContainer = failedContainer,
                        skipFailedTask = skipFailedTask,
                        buildInfo = buildInfo,
                        paramMap = paramMap,
                        stage = s,
                        matrixContainer = c,
                        lastTimeBuildContainers = lastTimeBuildContainers,
                        matrixGroupDbId = matrixGroupDbId ?: c.id ?: return@forEach
                    )
                ) {
                    return
                }
                val pos = if (c.id == taskId) 0 else -1 // 容器job级别的重试，则找job的第一个原子
                c.elements.forEachIndexed { index, element ->
                    if (index == pos) {
                        pipelineContainerService.getContainer(projectId, buildId, s.id, c.id!!) ?: run {
                            throw ErrorCodeException(
                                errorCode = ProcessMessageCode.ERROR_BUILD_EXPIRED_CANT_RETRY
                            )
                        }
                        paramMap[PIPELINE_RETRY_START_TASK_ID] = BuildParameters(
                            key = PIPELINE_RETRY_START_TASK_ID, value = element.id!!
                        )
                        putRetryTaskInStageId(paramMap, s.id!!)
                        return
                    }
                    if (element.id == taskId || element.stepId == taskId) {
                        fillRetryTaskParams(
                            userId = userId,
                            projectId = projectId,
                            buildId = buildId,
                            buildInfo = buildInfo,
                            stage = s,
                            container = c,
                            element = element,
                            taskId = taskId,
                            paramMap = paramMap,
                            skipFailedTask = skipFailedTask
                        )
                        return
                    }
                }
            }
        }
    }

    /**
     * 在矩阵组内定位重试目标，命中返回 true。支持：
     * 1. 矩阵级批量重试：taskId=父矩阵容器ID 且 failedContainer=true，重试该矩阵下所有失败子Job
     * 2. 子Job整体重试：taskId=子容器ID，重跑该子Job内全部插件
     * 3. 子插件重试/跳过：taskId=子插件taskId或stepId
     */
    @Suppress("LongParameterList", "ReturnCount", "NestedBlockDepth")
    private fun findRetryInMatrixGroup(
        userId: String,
        projectId: String,
        buildId: String,
        taskId: String?,
        failedContainer: Boolean?,
        skipFailedTask: Boolean?,
        buildInfo: BuildInfo,
        paramMap: MutableMap<String, BuildParameters>,
        stage: Stage,
        matrixContainer: Container,
        lastTimeBuildContainers: List<PipelineBuildContainer>,
        matrixGroupDbId: String
    ): Boolean {
        val matrixGroupId = matrixContainer.id ?: return false
        // 矩阵级批量重试：重试该矩阵下所有失败/取消的子Job。
        // 仅当显式勾选"重试所有失败Job"(failedContainer=true)时走局部批量重试；
        // 否则对整个矩阵Job的普通重试仍走原全量重分裂逻辑，保持存量行为。
        // taskId 可能是模型 id / containerId / containerHashId / DB 组键，任一命中即视为点父壳。
        val hitMatrixParent = taskId != null && (
            taskId == matrixGroupId ||
                taskId == matrixContainer.containerId ||
                taskId == matrixContainer.containerHashId ||
                taskId == matrixGroupDbId
            )
        if (hitMatrixParent) {
            if (failedContainer != true) return false
            pipelineContainerService.getContainer(projectId, buildId, stage.id, matrixGroupDbId)
                ?: pipelineContainerService.getContainer(projectId, buildId, stage.id, matrixGroupId)
                ?: throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_BUILD_EXPIRED_CANT_RETRY)
            // 以父矩阵容器ID作为重试起点哨兵，避免被识别为整条流水线重跑；组键统一写 DB containerId
            paramMap[PIPELINE_RETRY_START_TASK_ID] = BuildParameters(
                key = PIPELINE_RETRY_START_TASK_ID, value = matrixGroupDbId
            )
            paramMap[PIPELINE_RETRY_MATRIX_GROUP_ID] = BuildParameters(
                key = PIPELINE_RETRY_MATRIX_GROUP_ID, value = matrixGroupDbId,
                valueType = BuildFormPropertyType.TEMPORARY
            )
            paramMap[PIPELINE_RETRY_ALL_FAILED_CONTAINER] = BuildParameters(
                key = PIPELINE_RETRY_ALL_FAILED_CONTAINER, value = true,
                valueType = BuildFormPropertyType.TEMPORARY
            )
            paramMap[PIPELINE_SKIP_FAILED_TASK] = BuildParameters(
                key = PIPELINE_SKIP_FAILED_TASK, value = skipFailedTask ?: false,
                valueType = BuildFormPropertyType.TEMPORARY
            )
            putRetryTaskInStageId(paramMap, stage.id!!)
            return true
        }
        // 子Job/子插件级重试：优先模型 groupContainers；为空时用 DB 子容器兜底（取消后详情模型常缺组）
        val modelChildren = matrixContainer.fetchGroupContainers().orEmpty()
        modelChildren.forEach { child ->
            val childId = child.id ?: return@forEach
            // 子Job整体重试：取子Job第一个插件作为重试起点
            if (childId == taskId) {
                val firstElement = child.elements.firstOrNull()
                    ?: throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_BUILD_EXPIRED_CANT_RETRY)
                pipelineContainerService.getContainer(projectId, buildId, stage.id, childId)
                    ?: throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_BUILD_EXPIRED_CANT_RETRY)
                fillMatrixRetryParams(
                    paramMap = paramMap,
                    matrixGroupId = matrixGroupDbId,
                    childContainerId = childId,
                    retryStartTaskId = firstElement.id!!,
                    skipFailedTask = false,
                    buildInfo = buildInfo,
                    stage = stage
                )
                return true
            }
            // 子插件重试/跳过
            child.elements.forEachIndexed { index, element ->
                if (element.id == taskId || element.stepId == taskId) {
                    // 子元素为MatrixStatusElement无additionalOptions，跳过校验从父模板元素读取manualSkip
                    if (skipFailedTask == true) {
                        val templateManualSkip =
                            matrixContainer.elements.getOrNull(index)?.additionalOptions?.manualSkip
                        if (!isSkipTask(userId, projectId, templateManualSkip)) {
                            throw ErrorCodeException(
                                errorCode = ProcessMessageCode.ERROR_TASK_NOT_ALLOWED_TO_BE_SKIPPED
                            )
                        }
                    }
                    pipelineTaskService.getByTaskId(
                        transactionContext = null, projectId = projectId, buildId = buildId, taskId = element.id
                    ) ?: throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_BUILD_EXPIRED_CANT_RETRY)
                    fillMatrixRetryParams(
                        paramMap = paramMap,
                        matrixGroupId = matrixGroupDbId,
                        childContainerId = childId,
                        retryStartTaskId = element.id!!,
                        skipFailedTask = skipFailedTask ?: false,
                        buildInfo = buildInfo,
                        stage = stage
                    )
                    return true
                }
            }
        }
        if (taskId.isNullOrBlank()) return false
        // 模型无 groupContainers：用 DB 判断 taskId 是否为本矩阵下的子容器，或子容器内的插件
        val taskRecord = pipelineTaskService.getByTaskId(
            transactionContext = null, projectId = projectId, buildId = buildId, taskId = taskId
        )
        val dbChild = lastTimeBuildContainers.firstOrNull { child ->
            child.matrixGroupId == matrixGroupDbId &&
                (child.containerId == taskId || child.containerHashId == taskId)
        } ?: taskRecord?.let { task ->
            lastTimeBuildContainers.firstOrNull { child ->
                child.matrixGroupId == matrixGroupDbId && child.containerId == task.containerId
            }
        }
        if (dbChild != null) {
            val childTasks = pipelineTaskService.listContainerBuildTasks(
                projectId = projectId, buildId = buildId, containerSeqId = dbChild.containerId
            ).sortedBy { it.taskSeq }
            val retryTaskId = when {
                taskRecord != null -> taskId
                else -> childTasks.firstOrNull()?.taskId
                    ?: throw ErrorCodeException(errorCode = ProcessMessageCode.ERROR_BUILD_EXPIRED_CANT_RETRY)
            }
            fillMatrixRetryParams(
                paramMap = paramMap,
                matrixGroupId = matrixGroupDbId,
                childContainerId = dbChild.containerId,
                retryStartTaskId = retryTaskId,
                skipFailedTask = skipFailedTask ?: false,
                buildInfo = buildInfo,
                stage = stage
            )
            return true
        }
        return false
    }

    /**
     * 填充矩阵子Job/子插件重试参数
     *
     * 运行中重试（[buildInfo].isFinish() == false，即整条构建尚未结束、其它兄弟子Job可能仍在运行）时，
     * 额外补写运行中重试参数，使 [runningBuildRetry]/[checkStatus] 校验通过，并在“同一次执行次数”下
     * 只对目标失败子Job就地重跑（不新增执行次数、不影响运行中的兄弟子Job）：
     *  - [PIPELINE_RETRY_TASK_IN_STAGE_ID]     = 矩阵父容器所在 stage.id（该 stage 处于运行中）
     *  - [PIPELINE_RETRY_TASK_IN_CONTAINER_ID] = 目标“子容器ID”（非矩阵父容器ID）；
     *    checkStatus 需校验该子容器已结束(失败/取消)，矩阵父容器此刻仍在运行不满足校验，故填子容器ID。
     */
    private fun fillMatrixRetryParams(
        paramMap: MutableMap<String, BuildParameters>,
        matrixGroupId: String,
        childContainerId: String,
        retryStartTaskId: String,
        skipFailedTask: Boolean,
        buildInfo: BuildInfo,
        stage: Stage
    ) {
        paramMap[PIPELINE_RETRY_START_TASK_ID] = BuildParameters(
            key = PIPELINE_RETRY_START_TASK_ID, value = retryStartTaskId
        )
        paramMap[PIPELINE_RETRY_MATRIX_GROUP_ID] = BuildParameters(
            key = PIPELINE_RETRY_MATRIX_GROUP_ID, value = matrixGroupId,
            valueType = BuildFormPropertyType.TEMPORARY
        )
        paramMap[PIPELINE_RETRY_MATRIX_CONTAINER_ID] = BuildParameters(
            key = PIPELINE_RETRY_MATRIX_CONTAINER_ID, value = childContainerId,
            valueType = BuildFormPropertyType.TEMPORARY
        )
        paramMap[PIPELINE_SKIP_FAILED_TASK] = BuildParameters(
            key = PIPELINE_SKIP_FAILED_TASK, value = skipFailedTask,
            valueType = BuildFormPropertyType.TEMPORARY
        )
        // 结束后任务级重试也需要目标 StageId，以便 startBuild 跳过前序已完成 Stage、不清空 checkIn
        putRetryTaskInStageId(paramMap, stage.id!!)
        // 运行中(其它子Job还在跑)对已失败子Job/子插件做局部重试：补写运行中重试参数
        if (!buildInfo.isFinish()) {
            paramMap[PIPELINE_RETRY_RUNNING_BUILD] = BuildParameters(
                key = PIPELINE_RETRY_RUNNING_BUILD, value = true,
                valueType = BuildFormPropertyType.TEMPORARY
            )
            // 目标是已结束的“子容器”，checkStatus 据此校验子Job已结束；矩阵父容器仍在运行不作为校验对象
            paramMap[PIPELINE_RETRY_TASK_IN_CONTAINER_ID] = BuildParameters(
                key = PIPELINE_RETRY_TASK_IN_CONTAINER_ID, value = childContainerId,
                valueType = BuildFormPropertyType.TEMPORARY
            )
        }
    }

    /**
     * 填充stage级重试参数
     */
    private fun fillRetryStageParams(
        projectId: String,
        buildId: String,
        stage: Stage,
        paramMap: MutableMap<String, BuildParameters>,
        failedContainer: Boolean?,
        skipFailedTask: Boolean?
    ) {
        val buildStage = pipelineStageService.getStage(projectId, buildId, stageId = stage.id) ?: run {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_BUILD_EXPIRED_CANT_RETRY
            )
        }
        // 只有失败或取消情况下提供重试得可能
        if (!buildStage.status.isFailure() && !buildStage.status.isCancel()) throw ErrorCodeException(
            errorCode = ProcessMessageCode.ERROR_RETRY_STAGE_NOT_FAILED
        )
        paramMap[PIPELINE_RETRY_START_TASK_ID] = BuildParameters(
            key = PIPELINE_RETRY_START_TASK_ID, value = stage.id!!
        )
        paramMap[PIPELINE_RETRY_ALL_FAILED_CONTAINER] = BuildParameters(
            key = PIPELINE_RETRY_ALL_FAILED_CONTAINER,
            value = failedContainer ?: false,
            valueType = BuildFormPropertyType.TEMPORARY
        )
        paramMap[PIPELINE_SKIP_FAILED_TASK] = BuildParameters(
            key = PIPELINE_SKIP_FAILED_TASK,
            value = skipFailedTask ?: false,
            valueType = BuildFormPropertyType.TEMPORARY
        )
    }

    /**
     * 填充task级重试参数
     */
    private fun fillRetryTaskParams(
        userId: String,
        projectId: String,
        buildId: String,
        buildInfo: BuildInfo,
        stage: Stage,
        container: Container,
        element: Element,
        taskId: String?,
        paramMap: MutableMap<String, BuildParameters>,
        skipFailedTask: Boolean?,
    ) {
        // 校验task是否允许跳过
        if (skipFailedTask == true) {
            val isSkipTask = isSkipTask(
                userId = userId,
                projectId = projectId,
                manualSkip = element.additionalOptions?.manualSkip
            )
            if (!isSkipTask) {
                throw ErrorCodeException(
                    errorCode = ProcessMessageCode.ERROR_TASK_NOT_ALLOWED_TO_BE_SKIPPED
                )
            }
        }
        pipelineTaskService.getByTaskId(
            transactionContext = null,
            projectId = projectId,
            buildId = buildId,
            taskId = element.id
        ) ?: throw ErrorCodeException(
            errorCode = ProcessMessageCode.ERROR_BUILD_EXPIRED_CANT_RETRY
        )

        paramMap[PIPELINE_RETRY_START_TASK_ID] = BuildParameters(
            key = PIPELINE_RETRY_START_TASK_ID, value = element.id!!
        )
        paramMap[PIPELINE_SKIP_FAILED_TASK] = BuildParameters(
            key = PIPELINE_SKIP_FAILED_TASK,
            value = skipFailedTask ?: false,
            valueType = BuildFormPropertyType.TEMPORARY
        )
        // 结束后任务级重试也需要目标 StageId，以便 startBuild 跳过前序已完成 Stage、不清空 checkIn
        putRetryTaskInStageId(paramMap, stage.id!!)
        // 重试运行中的构建
        if (!buildInfo.isFinish()) {
            paramMap[PIPELINE_RETRY_RUNNING_BUILD] = BuildParameters(
                key = PIPELINE_RETRY_RUNNING_BUILD,
                value = true,
                valueType = BuildFormPropertyType.TEMPORARY
            )
            paramMap[PIPELINE_RETRY_TASK_IN_CONTAINER_ID] = BuildParameters(
                key = PIPELINE_RETRY_TASK_IN_CONTAINER_ID,
                value = container.id!!,
                valueType = BuildFormPropertyType.TEMPORARY
            )
        }
    }

    private fun putRetryTaskInStageId(paramMap: MutableMap<String, BuildParameters>, stageId: String) {
        paramMap[PIPELINE_RETRY_TASK_IN_STAGE_ID] = BuildParameters(
            key = PIPELINE_RETRY_TASK_IN_STAGE_ID,
            value = stageId,
            valueType = BuildFormPropertyType.TEMPORARY
        )
    }

    private  fun isSkipTask(
        userId: String,
        projectId: String,
        manualSkip: Boolean?
    ): Boolean {
        // 若该task具有手动跳过配置或者用户拥有API特殊操作权限，才允许跳过.
        return manualSkip == true || try {
            pipelinePermissionService.checkPipelinePermission(
                userId = userId,
                projectId = projectId,
                authResourceType = AuthResourceType.PROJECT,
                permission = AuthPermission.API_OPERATE
            )
        } catch (ignore: Exception) {
            logger.info("the project has not registered api operation permission:$userId|$projectId|$ignore")
            false
        }
    }

    private fun checkStatus(
        pipeline: PipelineInfo,
        buildInfo: BuildInfo,
        paramMap: MutableMap<String, BuildParameters>,
    ) {
        val retryTaskInStageId = paramMap[PIPELINE_RETRY_TASK_IN_STAGE_ID]?.value?.toString()
            ?: throw ErrorCodeException(
                errorCode = CommonMessageCode.PARAMETER_IS_NULL,
                params = arrayOf(PIPELINE_RETRY_TASK_IN_STAGE_ID)
            )
        val retryTaskInContainerId = paramMap[PIPELINE_RETRY_TASK_IN_CONTAINER_ID]?.value?.toString()
            ?: throw ErrorCodeException(
                errorCode = CommonMessageCode.PARAMETER_IS_NULL,
                params = arrayOf(PIPELINE_RETRY_TASK_IN_CONTAINER_ID)
            )
        val retryTaskId = paramMap[PIPELINE_RETRY_START_TASK_ID]?.value?.toString()
            ?: throw ErrorCodeException(
                errorCode = CommonMessageCode.PARAMETER_IS_NULL,
                params = arrayOf(PIPELINE_RETRY_START_TASK_ID)
            )

        val stage = pipelineStageService.getStage(
            projectId = pipeline.projectId,
            buildId = buildInfo.buildId,
            stageId = retryTaskInStageId
        ) ?: run {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_BUILD_EXPIRED_CANT_RETRY
            )
        }
        // retry/skip的 task 所在的 stage 必须是运行中，否则无法被重试或者跳过
        Preconditions.checkTrue(
            condition = stage.status.isRunning(),
            exception = ErrorCodeException(errorCode = ProcessMessageCode.ERROR_RETRY_TASK_IN_STAGE_NOT_RUNNING)
        )
        val container = pipelineContainerService.getContainer(
            projectId = pipeline.projectId,
            buildId = buildInfo.buildId,
            stageId = retryTaskInStageId,
            containerId = retryTaskInContainerId
        ) ?: run {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_BUILD_EXPIRED_CANT_RETRY
            )
        }
        // retry/skip的 task 所在的 Job 必须是结束状态，否则无法被重试或者跳过
        Preconditions.checkTrue(
            condition = container.status.isFinish(),
            exception = ErrorCodeException(errorCode = ProcessMessageCode.ERROR_RETRY_TASK_IN_CONTAINER_NOT_FINISHED)
        )
        val task = pipelineTaskService.getByTaskId(
            projectId = pipeline.projectId,
            buildId = buildInfo.buildId,
            taskId = retryTaskId
        ) ?: throw ErrorCodeException(
            errorCode = ProcessMessageCode.ERROR_BUILD_EXPIRED_CANT_RETRY
        )

        // retry/skip的 task 必须是失败或者被取消的状态，否则无法被重试或者跳过
        Preconditions.checkTrue(
            condition = task.status.isFailure() || task.status.isCancel(),
            exception = ErrorCodeException(errorCode = ProcessMessageCode.ERROR_RETRY_TASK_NOT_FAILED)
        )
    }

    companion object {
        private val logger = LoggerFactory.getLogger(PipelineBuildRetryService::class.java)
    }
}
