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

package com.tencent.devops.process.engine.service

import com.tencent.devops.common.event.dispatcher.pipeline.PipelineEventDispatcher
import com.tencent.devops.common.event.enums.ActionType
import com.tencent.devops.common.log.utils.BuildLogPrinter
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.pojo.BuildEndInfo
import com.tencent.devops.common.pipeline.pojo.ParentPipelineInfo
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.engine.common.Timeout
import com.tencent.devops.process.engine.control.CancelTaskSignalService
import com.tencent.devops.process.engine.control.FastKillUtils
import com.tencent.devops.process.engine.pojo.PipelineBuildTask
import com.tencent.devops.process.engine.pojo.event.PipelineBuildContainerEvent
import com.tencent.devops.process.engine.service.record.PipelineBuildRecordService
import com.tencent.devops.process.util.TaskUtils
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

@Service
class PipelineBuildTaskService @Autowired constructor(
    private val redisOperation: RedisOperation,
    private val pipelineEventDispatcher: PipelineEventDispatcher,
    private val buildLogPrinter: BuildLogPrinter,
    private val pipelineTaskService: PipelineTaskService,
    private val pipelineRuntimeService: PipelineRuntimeService,
    private val pipelineRepositoryService: PipelineRepositoryService,
    private val pipelineBuildRecordService: PipelineBuildRecordService,
    private val cancelTaskSignalService: CancelTaskSignalService
) {

    /**
     * 对结束的任务[buildTask], 根据状态[buildStatus]是否失败，以及[buildTask]配置：
     * 1. 需要失败重试，将[buildTask]的构建状态设置为RETRY
     */
    fun finishTask(
        buildTask: PipelineBuildTask,
        buildStatus: BuildStatus,
        actionType: ActionType,
        source: String,
        sendEventFlag: Boolean = true
    ) {
        val buildId = buildTask.buildId
        val projectId = buildTask.projectId
        val pipelineId = buildTask.pipelineId
        val taskId = buildTask.taskId
        val containerId = buildTask.containerId
        val stageId = buildTask.stageId
        if (buildStatus == BuildStatus.CANCELED) {
            // 不能在单个插件取消时清掉 CANCEL_ACTION_TIME。二次取消是否升级为 TERMINATE 依赖这个标记，
            // 插件一被取消就删掉的话，再次点击仍走 END，无法收掉已经停在 QUEUE_CACHE 这种异常状态的插件。
            // #13581 同样不能在单个插件取消时清掉 Job 取消集合。插件很快完成时 Agent 会立刻认领下一个插件，
            // 集合被删后后续插件无法感知取消。集合在 Job 结束后由 UpdateStateContainerCmdFinally 清理。
            // 当task任务是取消状态时，把taskId存入redis供心跳接口获取，用于杀掉当前正在跑的插件进程
            val cancelTaskKey = TaskUtils.getCancelTaskIdRedisKey(buildId, containerId)
            redisOperation.leftPush(cancelTaskKey, taskId)
            // 为取消任务设置最大超时时间，防止构建异常产生的脏数据
            redisOperation.expire(cancelTaskKey, TimeUnit.DAYS.toSeconds(Timeout.MAX_JOB_RUN_DAYS))
            // 入队后写索引；各实例靠 ~1s 对账进本地，热路径 miss 不打 Redis
            cancelTaskSignalService.markCancelSignal(buildId = buildId, containerId = containerId)
        }
        // 如果是取消的构建/超时的构建，则会统一取消子流水线的构建
        if (buildStatus.isPassiveStop() || buildStatus.isCancel() || buildStatus.isTimeout()) {
            terminateSubPipeline(buildId, buildTask)
        }
        if (sendEventFlag) {
            // 失败的任务并且不是需要前置终止的情况才允许自动重试
            val errorCode = buildTask.errorCode ?: 0
            if (buildStatus.isFailure() && !FastKillUtils.isTerminateCode(errorCode)) {
                // 如果配置了失败重试，且重试次数上线未达上限，则将状态设置为重试，让其进入
                if (!actionType.isTerminate() &&
                    pipelineTaskService.isRetryWhenFail(buildTask.projectId, taskId, buildId, buildTask.errorMsg)
                ) {
                    logger.info("ENGINE|$buildId|$source|ATOM_FIN|$stageId|j($containerId)|t($taskId)|RetryFail")
                    // 将当前重试 task id 做记录
                    pipelineTaskService.taskRetryRecordSet(
                        projectId = projectId,
                        taskId = taskId,
                        buildId = buildId,
                        pipelineId = pipelineId,
                        containerId = containerId,
                        executeCount = buildTask.executeCount ?: 1
                    )
                    pipelineTaskService.updateTaskStatus(
                        task = buildTask, userId = buildTask.starter, buildStatus = BuildStatus.RETRY
                    )
                } else {
                    // 如果配置了失败继续，则继续下去的行为是在ContainerControl处理，而非在Task
                    pipelineTaskService.createFailTaskVar(
                        buildId = buildId,
                        projectId = projectId,
                        pipelineId = pipelineId,
                        taskId = taskId
                    )
                }
            } else {
                // 清除该原子内的重试记录
                pipelineTaskService.removeRetryCache(buildId, taskId)
                // 清理插件错误信息（重试插件成功的情况下）
                pipelineTaskService.removeFailTaskVar(
                    buildId = buildId, projectId = projectId, pipelineId = pipelineId, taskId = taskId
                )
            }
            pipelineEventDispatcher.dispatch(
                PipelineBuildContainerEvent(
                    source = "from_t($taskId)",
                    projectId = projectId,
                    pipelineId = pipelineId,
                    userId = buildTask.starter,
                    buildId = buildId,
                    stageId = stageId,
                    containerId = containerId,
                    containerHashId = buildTask.containerHashId,
                    containerType = buildTask.containerType,
                    actionType = actionType,
                    errorCode = errorCode,
                    executeCount = buildTask.executeCount,
                    errorTypeName = buildTask.errorType?.getI18n(I18nUtil.getDefaultLocaleLanguage()),
                    reason = buildTask.errorMsg
                )
            )
        }
    }

    private fun terminateSubPipeline(buildId: String, buildTask: PipelineBuildTask) {
        if (buildTask.subBuildId.isNullOrBlank()) {
            return
        }
        val subBuildInfo = pipelineRuntimeService.getBuildInfo(buildTask.subProjectId!!, buildTask.subBuildId!!)
        if (subBuildInfo?.status?.isFinish() == false) { // 子流水线状态为未构建结束的，开始下发退出命令
            try {
                // 只传父构建上已经确认的操作人。jobEnd 把任务收成取消时也会走到这里，
                // 这时没有真人取消，不能用任务启动人或子流水线代持人冒充。
                val parentOperator = pipelineBuildRecordService.getInheritedCancelOperator(
                    projectId = buildTask.projectId,
                    buildId = buildId,
                    executeCount = buildTask.executeCount ?: 1
                )
                val operatorTip = parentOperator?.let { "，Operator:$it" }.orEmpty()
                val tasks = pipelineTaskService.getRunningTask(subBuildInfo.projectId, subBuildInfo.buildId)
                tasks.forEach { task ->
                    val taskId = task["taskId"] ?: ""
                    val stepId = task["stepId"] ?: ""
                    val containerId = task["containerId"] ?: ""
                    val executeCount = task["executeCount"] ?: 1
                    buildLogPrinter.addYellowLine(
                        buildId = buildId,
                        message = "Cancelled by pipeline[${buildTask.pipelineId}]$operatorTip",
                        tag = taskId.toString(),
                        containerHashId = containerId.toString(),
                        executeCount = executeCount as Int,
                        jobId = null,
                        stepId = stepId.toString()
                    )
                }
                if (tasks.isEmpty()) {
                    buildLogPrinter.addYellowLine(
                        buildId = buildId,
                        message = "cancelled by pipeline[${buildTask.pipelineId}]$operatorTip",
                        tag = "",
                        containerHashId = "",
                        // 这条日志打在父构建上，执行次数要跟父构建对齐
                        executeCount = buildTask.executeCount ?: 1,
                        jobId = null,
                        stepId = null
                    )
                }
                val parentPipelineName = pipelineRepositoryService.getPipelineInfo(
                    buildTask.projectId, buildTask.pipelineId
                )?.pipelineName
                val parentBuildNum = pipelineRuntimeService.getBuildInfo(
                    buildTask.projectId, buildId
                )?.buildNum
                // 父构建自身的取消原因，供子构建的取消通知还原父流水线的取消动作；
                // 读取失败时降级为不还原父取消动作，不阻断子流水线取消
                val parentCancelReasonCode = runCatching {
                    pipelineBuildRecordService.getBuildCancelReasonCode(
                        projectId = buildTask.projectId,
                        pipelineId = buildTask.pipelineId,
                        buildId = buildId,
                        executeCount = buildTask.executeCount ?: 1
                    )
                }.onFailure {
                    logger.warn("ENGINE|$buildId|getParentCancelReasonCode|e=$it")
                }.getOrNull()
                pipelineRuntimeService.cancelBuild(
                    projectId = subBuildInfo.projectId,
                    pipelineId = subBuildInfo.pipelineId,
                    buildId = subBuildInfo.buildId,
                    // 事件沿用子构建启动人推进关机，取消人由下面的 buildEndInfo 决定，不受这里影响
                    userId = subBuildInfo.startUser,
                    executeCount = subBuildInfo.executeCount ?: 1,
                    buildStatus = BuildStatus.CANCELED,
                    buildEndInfo = BuildEndInfo.ofCancelParentPipeline(
                        reasonCode = ProcessMessageCode.BK_BUILD_CANCEL_PARENT_PIPELINE,
                        parentPipelineInfo = ParentPipelineInfo(
                            projectId = buildTask.projectId,
                            pipelineId = buildTask.pipelineId,
                            pipelineName = parentPipelineName,
                            buildId = buildId,
                            buildNum = parentBuildNum,
                            operator = parentOperator,
                            cancelReasonCode = parentCancelReasonCode
                        )
                    )
                )
            } catch (ignored: Exception) {
                logger.warn("ENGINE|$buildId|TerminateSubPipeline|subBuildId=${subBuildInfo.buildId}|e=$ignored")
            }
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(PipelineBuildTask::class.java)
    }
}
