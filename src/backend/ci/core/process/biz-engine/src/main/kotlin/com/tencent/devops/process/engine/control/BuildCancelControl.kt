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

package com.tencent.devops.process.engine.control

import com.tencent.devops.common.api.util.Watcher
import com.tencent.devops.common.event.dispatcher.SampleEventDispatcher
import com.tencent.devops.common.event.dispatcher.pipeline.PipelineEventDispatcher
import com.tencent.devops.common.event.enums.ActionType
import com.tencent.devops.common.log.utils.BuildLogPrinter
import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.container.Container
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.container.VMBuildContainer
import com.tencent.devops.common.pipeline.enums.BuildEndType
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.pojo.BuildEndInfo
import com.tencent.devops.common.pipeline.pojo.EndPosition
import com.tencent.devops.common.pipeline.pojo.DependOnJobInfo
import com.tencent.devops.common.pipeline.utils.BuildStatusSwitcher
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.service.prometheus.BkTimed
import com.tencent.devops.common.service.utils.LogUtils
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.engine.common.BS_CANCEL_BUILD_SOURCE
import com.tencent.devops.process.engine.common.Timeout
import com.tencent.devops.process.engine.common.VMUtils
import com.tencent.devops.process.engine.control.lock.BuildIdLock
import com.tencent.devops.process.engine.control.lock.ContainerIdLock
import com.tencent.devops.process.engine.pojo.BuildInfo
import com.tencent.devops.process.engine.pojo.PipelineBuildStage
import com.tencent.devops.process.engine.pojo.event.PipelineBuildCancelEvent
import com.tencent.devops.process.engine.pojo.event.PipelineBuildFinishEvent
import com.tencent.devops.process.engine.pojo.event.PipelineBuildStageEvent
import com.tencent.devops.process.engine.service.PipelineContainerService
import com.tencent.devops.process.engine.service.PipelineRuntimeService
import com.tencent.devops.process.engine.service.PipelineStageService
import com.tencent.devops.process.engine.service.measure.MeasureService
import com.tencent.devops.process.engine.service.record.ContainerBuildRecordService
import com.tencent.devops.process.engine.service.record.PipelineBuildRecordService
import com.tencent.devops.process.engine.service.record.StageBuildRecordService
import com.tencent.devops.process.engine.utils.BuildUtils
import com.tencent.devops.process.pojo.mq.PipelineAgentShutdownEvent
import com.tencent.devops.process.pojo.mq.PipelineBuildLessShutdownEvent
import com.tencent.devops.process.service.BuildVariableService
import com.tencent.devops.process.service.SubPipelineRetryAttachService
import com.tencent.devops.process.util.TaskUtils
import java.time.LocalDateTime
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

@Suppress("LongParameterList", "ComplexCondition", "TooManyFunctions")
@Service
class BuildCancelControl @Autowired constructor(
    private val mutexControl: MutexControl,
    private val redisOperation: RedisOperation,
    private val pipelineMQEventDispatcher: PipelineEventDispatcher,
    private val routeEventDispatcher: SampleEventDispatcher,
    private val pipelineRuntimeService: PipelineRuntimeService,
    private val pipelineContainerService: PipelineContainerService,
    private val pipelineStageService: PipelineStageService,
    private val pipelineBuildRecordService: PipelineBuildRecordService,
    private val containerBuildRecordService: ContainerBuildRecordService,
    private val stageBuildRecordService: StageBuildRecordService,
    private val buildVariableService: BuildVariableService,
    private val buildLogPrinter: BuildLogPrinter,
    @Autowired(required = false)
    private val measureService: MeasureService?,
    private val dependOnControl: DependOnControl,
    private val subPipelineRetryAttachService: SubPipelineRetryAttachService
) {

    companion object {
        private val LOG = LoggerFactory.getLogger(BuildCancelControl::class.java)
    }

    @BkTimed
    fun handle(event: PipelineBuildCancelEvent) {
        val watcher = Watcher(id = "ENGINE|BuildCancel|${event.traceId}|${event.buildId}|${event.status}")
        val redisLock = BuildIdLock(redisOperation = redisOperation, buildId = event.buildId)
        try {
            watcher.start("lock")
            redisLock.lock()
            watcher.start("execute")
            execute(event)
        } catch (ignored: Exception) {
            LOG.error("ENGINE|${event.buildId}|{${event.source}}|build finish fail: $ignored", ignored)
        } finally {
            redisLock.unlock()
            watcher.stop()
            LogUtils.printCostTimeWE(watcher = watcher)
        }
    }

    private fun execute(event: PipelineBuildCancelEvent): Boolean {
        val buildId = event.buildId
        val buildInfo = pipelineRuntimeService.getBuildInfo(projectId = event.projectId, buildId = buildId)
        // 已经结束的构建，不再受理，抛弃消息
        if (buildInfo == null || buildInfo.status.isFinish()) {
            LOG.info("[$$buildId|${event.source}|REPEAT_CANCEL_EVENT|${event.status}| abandon!")
            return false
        }
        // 执行次数不匹配的时间直接丢弃，防止异步延迟
        if (event.executeCount?.let { buildInfo.executeCount != it } == true) {
            LOG.info("[$$buildId|${event.source}|EXECUTE_COUNT_NOT_MATCH|${event.status}| abandon!")
            return false
        }

        val model = pipelineBuildRecordService.getRecordModel(
            projectId = event.projectId,
            pipelineId = event.pipelineId,
            version = buildInfo.version,
            buildId = buildId,
            executeCount = buildInfo.executeCount,
            debug = buildInfo.debug
        )
        return if (model != null) {
            LOG.info("ENGINE|${event.buildId}|${event.source}|CANCEL|status=${event.status}")
            // #8609 构建取消时清理残留的子流水线重试绑定凭证，避免后续手动重试误复用旧子构建
            subPipelineRetryAttachService.clearBuildAttachInfos(event.projectId, buildId)
            if (event.actionType != ActionType.TERMINATE) {
                // 往redis中设置取消构建标识以防止重复提交
                setBuildCancelActionRedisFlag(buildId)
            }
            val endPositions = cancelAllPendingTask(event = event, model = model)
            event.buildEndInfo?.let { info ->
                if (endPositions.isNotEmpty()) {
                    info.withPositions(endPositions)
                    refineUserCancelReason(info, endPositions.size)
                }
            }

            if (event.actionType == ActionType.TERMINATE) {
                // 强制终止不走下面的 Pending Stage 分支，排队期的空状态也要在这里收口
                cancelQueuedStageIfNeeded(event, buildInfo)
                pipelineBuildRecordService.buildCancel(
                    projectId = event.projectId,
                    pipelineId = event.pipelineId,
                    buildId = event.buildId,
                    buildStatus = event.status,
                    // 与 cancelBuild 的取消人口径保持一致：系统取消时事件里的 userId 是启动人，
                    // 不能覆盖成取消人，否则取消入口刚落的 System 占位又被改回真人。
                    cancelUser = BuildEndInfo.inheritedCancelOperator(event.buildEndInfo, event.userId)
                        ?: BuildEndInfo.SYSTEM_CANCEL_USER,
                    executeCount = buildInfo.executeCount ?: 1,
                    buildEndInfo = event.buildEndInfo
                )
                sendBuildFinishEvent(event)
                return true
            }

            event.buildEndInfo?.let { info ->
                pipelineBuildRecordService.saveBuildEndInfo(
                    projectId = event.projectId,
                    pipelineId = event.pipelineId,
                    buildId = event.buildId,
                    executeCount = buildInfo.executeCount ?: 1,
                    buildEndInfo = info
                )
            }

            // 排队的则不再获取Pending Stage，防止Final Stage被执行
            val pendingStage: PipelineBuildStage? =
                if (buildInfo.status.isReadyToRun() || buildInfo.status.isNeverRun()) {
                    null
                } else {
                    pipelineStageService.getPendingStage(event.projectId, buildId)
                }
            if (pendingStage != null) {
                pipelineStageService.cancelQualityCheck(
                    userId = event.userId,
                    buildInfo = buildInfo,
                    buildStage = pendingStage,
                    timeout = false
                )
                if (pendingStage.status.isPause()) { // 处于审核暂停的Stage需要走取消Stage逻辑
                    pipelineStageService.cancelStageBySystem(
                        userId = event.userId,
                        buildInfo = buildInfo,
                        buildStage = pendingStage,
                        timeout = false
                    )
                } else {
                    pendingStage.dispatchEvent(event)
                }
            } else {
                // 不派发 Stage 的 END：排队期发 END 会去启动 Finally。只把本轮已排上、还没启动的 Stage 写成取消。
                cancelQueuedStageIfNeeded(event, buildInfo)
                sendBuildFinishEvent(event)
            }

            measureService?.postCancelData(
                projectId = event.projectId,
                pipelineId = event.pipelineId,
                buildId = buildId,
                userId = event.userId
            )
            true
        } else {
            false
        }
    }

    private fun setBuildCancelActionRedisFlag(buildId: String) =
        redisOperation.set(
            key = BuildUtils.getCancelActionBuildKey(buildId),
            value = System.currentTimeMillis().toString(),
            expiredInSecond = Timeout.transMinuteTimeoutToSec(Timeout.MAX_MINUTES)
        )

    /**
     * 重试把待执行的 Stage/Job 重置成空状态后，若在启动前（例如还在等并发组 GROUP_LOCK）被取消，
     * [cancelAllPendingTask] 会跳过空状态，详情上就没有取消态，重试按钮也不会出现。
     * 只收口本轮执行次数下、序号最小的那个还在排队的 Stage 及其未结束 Job。
     * 已成功的矩阵子 Job 不动。
     *
     * 不派发 Stage 事件：与上方「排队的则不再获取 Pending Stage，防止 Final Stage 被执行」同一口径。
     * 构建级还在 QUEUE 时本轮业务 Stage 从未真正跑起来，第一次执行排队取消也不跑 Finally；
     * 这里只补写取消态，不改变这条既有行为。构建已是 RUNNING 时取消不进本方法，仍走 Pending Stage，Finally 正常执行。
     */
    private fun cancelQueuedStageIfNeeded(event: PipelineBuildCancelEvent, buildInfo: BuildInfo) {
        val executeCount = buildInfo.executeCount ?: 1
        // 第一次执行、以及 Job 已经跑起来的取消都保持原样：后者由 Pending Stage 派发 END 收口
        if (!buildInfo.status.isReadyToRun() || executeCount <= 1) {
            return
        }
        try {
            // 触发器 Stage(seq=0)不算；只取本轮重置过、还在排队的序号最小的那个，后面的 Stage 和 Finally 不动
            val stage = pipelineStageService.listStages(event.projectId, event.buildId)
                .filter { it.seq > 0 && it.status.isReadyToRun() && it.executeCount == executeCount }
                .minByOrNull { it.seq }
                ?: return
            LOG.info(
                "ENGINE|${event.buildId}|CANCEL_QUEUED_STAGE|${stage.stageId}|executeCount=$executeCount"
            )
            // 含矩阵子容器。已成功的兄弟子 Job 执行次数还是上一轮、状态也不是排队，会被过滤掉
            pipelineContainerService.listContainers(
                projectId = event.projectId,
                buildId = event.buildId,
                stageId = stage.stageId,
                containsMatrix = true
            ).filter { it.status.isReadyToRun() && it.executeCount == executeCount }
                .forEach { container ->
                    // 不传结束时间：带结束时间会按 START_TIME 累加 COST，续上的 Job 起始时间还是上一轮的
                    pipelineContainerService.updateContainerStatus(
                        projectId = event.projectId,
                        buildId = event.buildId,
                        stageId = stage.stageId,
                        containerId = container.containerId,
                        buildStatus = BuildStatus.CANCELED
                    )
                    containerBuildRecordService.cancelNeverStartedContainer(
                        projectId = event.projectId,
                        pipelineId = event.pipelineId,
                        buildId = event.buildId,
                        containerId = container.containerId,
                        executeCount = executeCount,
                        matrixGroupFlag = container.matrixGroupFlag
                    )
                }
            // 不用 updateStageStatus：它同样会按上一轮的 START_TIME 累加 COST。这里只改状态和结束时间
            pipelineStageService.batchUpdate(
                transactionContext = null,
                stageList = listOf(stage.copy(status = BuildStatus.CANCELED, endTime = LocalDateTime.now()))
            )
            // 详情记录的状态决定重试按钮，refreshCanRetry 只认失败或取消
            stageBuildRecordService.updateStageRecord(
                projectId = event.projectId,
                pipelineId = event.pipelineId,
                buildId = event.buildId,
                stageId = stage.stageId,
                executeCount = executeCount,
                stageVar = mutableMapOf(),
                buildStatus = BuildStatus.CANCELED
            )
        } catch (ignored: Exception) {
            // 收口失败不能挡住构建结束，否则构建会一直停在排队
            LOG.error("ENGINE|${event.buildId}|CANCEL_QUEUED_STAGE_FAIL|$ignored", ignored)
        }
    }

    private fun sendBuildFinishEvent(event: PipelineBuildCancelEvent) {
        pipelineMQEventDispatcher.dispatch(
            PipelineBuildFinishEvent(
                source = BS_CANCEL_BUILD_SOURCE,
                projectId = event.projectId,
                pipelineId = event.pipelineId,
                userId = event.userId,
                buildId = event.buildId,
                status = event.status
            )
        )
    }

    fun PipelineBuildStage.dispatchEvent(event: PipelineBuildCancelEvent) {
        // #3138 buildCancel支持finallyStage
        pipelineMQEventDispatcher.dispatch(
            PipelineBuildStageEvent(
                source = BS_CANCEL_BUILD_SOURCE,
                projectId = projectId,
                pipelineId = pipelineId,
                userId = event.userId,
                buildId = buildId,
                stageId = stageId,
                actionType = ActionType.END
            )
        )
    }

    /**
     * 用户手动取消的文案需带出被终止的在途位置数，而位置要等到实际终止后才收集完成，
     * 因此在此处补齐；强制终止、重启等其他用户取消场景有各自的文案，不做替换。
     */
    private fun refineUserCancelReason(buildEndInfo: BuildEndInfo, positionCount: Int) {
        if (buildEndInfo.endType != BuildEndType.CANCEL_USER) return
        if (buildEndInfo.reasonCode != ProcessMessageCode.BK_BUILD_CANCEL_USER_MANUAL) return
        buildEndInfo.withReason(
            reasonCode = ProcessMessageCode.BK_BUILD_CANCEL_USER_IN_FLIGHT_STOPPED,
            reasonParams = listOf(positionCount.toString())
        )
    }

    /**
     * 取消位置收集的上下文，将Stage级和构建级公共参数封装为一个对象，避免方法参数过多
     */
    private data class EndPositionContext(
        val projectId: String,
        val pipelineId: String,
        val buildId: String,
        val executeCount: Int,
        val stageIndex: Int,
        val stageName: String,
        val stageId: String,
        val containerInfoMap: Map<String, ContainerBriefInfo>
    )

    private data class ContainerBriefInfo(
        val name: String,
        val matrixGroupFlag: Boolean?
    )

    @Suppress("ALL")
    private fun cancelAllPendingTask(
        event: PipelineBuildCancelEvent,
        model: Model
    ): List<EndPosition> {
        val projectId = event.projectId
        val pipelineId = event.pipelineId
        val buildId = event.buildId
        val endPositions = mutableListOf<EndPosition>()
        val variables: Map<String, String> by lazy {
            buildVariableService.getAllVariable(
                projectId,
                pipelineId,
                buildId
            )
        }
        val executeCount: Int by lazy { buildVariableService.getBuildExecuteCount(projectId, pipelineId, buildId) }
        val stages = model.stages
        stages.forEachIndexed nextStage@{ index, stage ->
            if (stage.status.isNullOrBlank() || index == 0) { // Trigger 和 未启动的忽略
                return@nextStage
            }

            if (event.actionType != ActionType.TERMINATE && stage.finally && index > 1) {
                // 当前stage为finallyStage且它前一个stage也已经运行过了或者还未运行业务逻辑，则finallyStage也能取消
                val preStageStatus = BuildStatus.parse(stages[index - 1].status)
                val preStageNoExecuteBusFlag = !preStageStatus.isFinish() && preStageStatus != BuildStatus.UNEXEC
                // 当触发器stage执行完成且业务stage还未执行，则不需要执行finallyStage
                if (getStageExecuteBusFlag(stages[0]) &&
                    (preStageNoExecuteBusFlag || !getStageExecuteBusFlag(stages[1]))
                ) {
                    return@nextStage
                }
            }

            val ctx = EndPositionContext(
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                executeCount = executeCount,
                stageIndex = index,
                stageName = stage.name ?: "",
                stageId = stage.id ?: "",
                containerInfoMap = buildContainerInfoMap(stage)
            )
            var containerSeq = 0
            stage.containers.forEach nextC@{ container ->
                containerSeq++
                if (container.status.isNullOrBlank() || BuildStatus.parse(container.status).isFinish()) {
                    return@nextC
                }
                // 矩阵父容器是分组壳：已有未结束的子 Job 时，卡片只记子 Job（matrixFlag=true 才能定位）。
                // 尚未分裂、或模型里还看不到子 Job 时，记父 Job 级位置，避免取消卡片空白。
                // 父容器仍要走 cancelContainerPendingTask，否则矩阵组状态不会收口。
                val matrixChildren = container.fetchGroupContainers()
                val matrixShell = container.matrixGroupFlag == true && matrixChildren.orEmpty().any { c ->
                    !c.status.isNullOrBlank() && !BuildStatus.parse(c.status).isFinish()
                }
                if (!matrixShell) {
                    collectEndPositions(endPositions, ctx, container, containerSeq)
                }
                cancelContainerPendingTask(
                    stageId = ctx.stageId,
                    event = event,
                    variables = variables,
                    container = container,
                    executeCount = executeCount
                )
                matrixChildren?.forEachIndexed matrix@{ matrixIndex, c ->
                    if (c.status.isNullOrBlank() || BuildStatus.parse(c.status).isFinish()) {
                        return@matrix
                    }
                    collectEndPositions(
                        endPositions = endPositions,
                        ctx = ctx,
                        container = c,
                        containerSeq = containerSeq,
                        matrixFlag = true,
                        matrixOrdinal = matrixIndex + 1
                    )
                    cancelContainerPendingTask(
                        event = event,
                        stageId = ctx.stageId,
                        variables = variables,
                        container = c,
                        executeCount = executeCount
                    )
                }
            }
        }
        return endPositions
    }

    private fun buildContainerInfoMap(stage: Stage): Map<String, ContainerBriefInfo> {
        val map = mutableMapOf<String, ContainerBriefInfo>()
        stage.containers.forEach { c ->
            val info = ContainerBriefInfo(name = c.name, matrixGroupFlag = c.matrixGroupFlag)
            c.id?.let { map[it] = info }
            c.containerId?.let { map[it] = info }
            c.jobId?.let { map[it] = info }
        }
        return map
    }

    private fun collectEndPositions(
        endPositions: MutableList<EndPosition>,
        ctx: EndPositionContext,
        container: Container,
        containerSeq: Int,
        matrixFlag: Boolean = false,
        matrixOrdinal: Int? = null
    ) {
        val dependOnJobs = if (BuildStatus.parse(container.status) != BuildStatus.RUNNING) {
            resolveDependOnJobs(container, ctx)
        } else null
        endPositions.addAll(
            EndPositionUtils.collectContainerEndPositions(
                stagePosition = StagePosition(ctx.stageIndex, ctx.stageName, ctx.stageId),
                container = container,
                containerSeq = containerSeq,
                matrixFlag = matrixFlag,
                dependOnJobs = dependOnJobs,
                matrixOrdinal = matrixOrdinal
            )
        )
    }

    private fun resolveDependOnJobs(
        container: Container,
        ctx: EndPositionContext
    ): List<DependOnJobInfo>? {
        val jobControlOption = when (container) {
            is VMBuildContainer -> container.jobControlOption
            is NormalContainer -> container.jobControlOption
            else -> null
        } ?: return null
        val depMap = jobControlOption.dependOnContainerId2JobIds
        if (depMap.isNullOrEmpty()) return null
        val infos = depMap.mapNotNull { (depContainerId, _) ->
            val depInfo = ctx.containerInfoMap[depContainerId] ?: return@mapNotNull null
            DependOnJobInfo(
                jobName = depInfo.name,
                projectId = ctx.projectId,
                pipelineId = ctx.pipelineId,
                buildId = ctx.buildId,
                executeCount = ctx.executeCount,
                stageId = ctx.stageId,
                containerId = depContainerId,
                matrixFlag = depInfo.matrixGroupFlag?.takeIf { it }
            )
        }
        return infos.ifEmpty { null }
    }

    private fun cancelContainerPendingTask(
        event: PipelineBuildCancelEvent,
        variables: Map<String, String>,
        stageId: String,
        container: Container,
        executeCount: Int
    ) {
        val projectId = event.projectId
        val pipelineId = event.pipelineId
        val buildId = event.buildId
        val containerId = container.id ?: return
        val containerIdLock = ContainerIdLock(redisOperation, buildId, containerId)
        try {
            containerIdLock.lock()
            val pipelineContainer = pipelineContainerService.getContainer(
                projectId = projectId,
                buildId = event.buildId,
                stageId = stageId,
                containerId = containerId
            ) ?: run {
                LOG.warn("ENGINE|$buildId|${event.source}|$stageId|j($containerId)|bad container")
                return
            }
            // 调整Container状态位
            val containerBuildStatus = BuildStatus.parse(container.status)
            // 取消构建,如果actionType不为TERMINATE那么当前运行的stage及当前stage下的job不能马上置为取消状态
            if (event.actionType == ActionType.TERMINATE ||
                containerBuildStatus != BuildStatus.RUNNING || // 运行中的返回Stage流程进行闭环处理
                dependOnControl.dependOnJobStatus(pipelineContainer) != BuildStatus.SUCCEED // 非运行中的判断是否有依赖
            ) {
                // 删除redis中取消构建操作标识
                redisOperation.delete(BuildUtils.getCancelActionBuildKey(buildId))
                redisOperation.delete(TaskUtils.getCancelTaskIdRedisKey(buildId, containerId, false))
                // 更新job状态
                val switchedStatus = BuildStatusSwitcher.jobStatusMaker.cancel(containerBuildStatus)
                pipelineContainerService.updateContainerStatus(
                    projectId = projectId,
                    buildId = buildId,
                    stageId = stageId,
                    containerId = containerId,
                    startTime = null,
                    endTime = LocalDateTime.now(),
                    buildStatus = switchedStatus
                )
                containerBuildRecordService.updateContainerStatus(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId,
                    containerId = containerId,
                    buildStatus = switchedStatus,
                    executeCount = executeCount,
                    operation = "cancelContainerPendingTask#${container.containerId}"
                )
                // 释放互斥锁
                unlockMutexGroup(
                    variables = variables, container = container, pipelineId = event.pipelineId,
                    buildId = event.buildId, projectId = event.projectId, stageId = stageId
                )
                // 构建机关机
                if (container is VMBuildContainer) {
                    container.shutdown(event = event, executeCount = executeCount)
                } else if (container is NormalContainer) { // 非编译环境关机
                    container.shutdown(event = event, executeCount = executeCount)
                }
                buildLogPrinter.addYellowLine(
                    buildId = buildId,
                    message = "[$executeCount]|Job#${container.id} was cancel by ${event.userId}",
                    tag = VMUtils.genStartVMTaskId(container.id!!),
                    containerHashId = container.containerHashId,
                    executeCount = executeCount,
                    jobId = container.jobId,
                    stepId = VMUtils.genStartVMTaskId(container.id!!)
                )
                buildLogPrinter.stopLog(
                    buildId = buildId,
                    tag = VMUtils.genStartVMTaskId(container.id!!),
                    containerHashId = container.containerHashId,
                    executeCount = executeCount,
                    jobId = container.jobId
                )
            }
        } finally {
            containerIdLock.unlock()
        }
    }

    private fun getStageExecuteBusFlag(tmpStage: Stage): Boolean {
        val containers = tmpStage.containers
        val containerSize = containers.size - 1
        var flag = false
        for (i in 0..containerSize) {
            val container = containers[i]
            if (!container.status.isNullOrBlank() && container.status != BuildStatus.UNEXEC.name) {
                // stage下有容器执行过业务，跳出循环
                flag = true
                break
            }
        }
        return flag
    }

    private fun NormalContainer.shutdown(event: PipelineBuildCancelEvent, executeCount: Int) {
        routeEventDispatcher.dispatch(
            PipelineBuildLessShutdownEvent(
                source = "BuildCancelControl",
                projectId = event.projectId,
                pipelineId = event.pipelineId,
                userId = event.userId,
                buildId = event.buildId,
                buildResult = true,
                vmSeqId = id,
                executeCount = executeCount
            )
        )
    }

    private fun VMBuildContainer.shutdown(event: PipelineBuildCancelEvent, executeCount: Int) {
        routeEventDispatcher.dispatch(
            PipelineAgentShutdownEvent(
                source = "BuildCancelControl",
                projectId = event.projectId,
                pipelineId = event.pipelineId,
                userId = event.userId,
                buildId = event.buildId,
                buildResult = false, // #5046 取消不是成功
                vmSeqId = id,
                routeKeySuffix = dispatchType?.routeKeySuffix?.routeKeySuffix,
                executeCount = executeCount,
                dispatchType = dispatchType!!,
                jobId = jobId,
                containerHashId = containerHashId
            )
        )
    }

    private fun unlockMutexGroup(
        container: Container,
        buildId: String,
        pipelineId: String,
        projectId: String,
        stageId: String,
        variables: Map<String, String>
    ) {

        val mutexGroup = when (container) {
            is VMBuildContainer -> mutexControl.decorateMutexGroup(container.mutexGroup, variables)
            is NormalContainer -> mutexControl.decorateMutexGroup(container.mutexGroup, variables)
            else -> null
        }

        if (mutexGroup?.enable == true && !mutexGroup.mutexGroupName.isNullOrBlank()) {
            mutexControl.releaseContainerMutex(
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                stageId = stageId,
                containerId = container.id!!,
                mutexGroup = mutexGroup,
                executeCount = container.executeCount
            )
        }
    }
}
