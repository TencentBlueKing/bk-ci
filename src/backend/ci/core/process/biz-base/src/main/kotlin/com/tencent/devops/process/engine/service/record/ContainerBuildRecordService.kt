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

package com.tencent.devops.process.engine.service.record

import com.tencent.devops.common.api.util.timestampmilli
import com.tencent.devops.common.event.dispatcher.pipeline.PipelineEventDispatcher
import com.tencent.devops.common.pipeline.container.Container
import com.tencent.devops.common.pipeline.container.MutexGroup
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.VMBuildContainer
import com.tencent.devops.common.pipeline.enums.BuildRecordTimeStamp
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.option.MatrixControlOption
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.time.BuildRecordTimeLine
import com.tencent.devops.common.pipeline.pojo.time.BuildTimestampType
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.process.dao.record.BuildRecordContainerDao
import com.tencent.devops.process.dao.record.BuildRecordModelDao
import com.tencent.devops.process.dao.record.BuildRecordTaskDao
import com.tencent.devops.process.engine.common.BuildTimeCostUtils.generateContainerTimeCost
import com.tencent.devops.process.engine.common.BuildTimeCostUtils.generateMatrixTimeCost
import com.tencent.devops.process.engine.dao.PipelineBuildDao
import com.tencent.devops.process.engine.dao.PipelineResourceDao
import com.tencent.devops.process.engine.dao.PipelineResourceDraftVersionDao
import com.tencent.devops.process.engine.dao.PipelineResourceVersionDao
import com.tencent.devops.process.engine.utils.ContainerUtils
import com.tencent.devops.process.pojo.BatchFetchContainerRecordResp
import com.tencent.devops.process.pojo.VmInfo
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordContainer
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordTask
import com.tencent.devops.process.service.StageTagService
import com.tencent.devops.process.service.record.PipelineRecordModelService
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime

@Suppress("LongParameterList", "MagicNumber", "LongMethod", "ComplexMethod")
@Service
class ContainerBuildRecordService(
    private val dslContext: DSLContext,
    private val recordContainerDao: BuildRecordContainerDao,
    private val recordTaskDao: BuildRecordTaskDao,
    recordModelService: PipelineRecordModelService,
    pipelineResourceDao: PipelineResourceDao,
    pipelineBuildDao: PipelineBuildDao,
    pipelineResourceVersionDao: PipelineResourceVersionDao,
    stageTagService: StageTagService,
    buildRecordModelDao: BuildRecordModelDao,
    pipelineEventDispatcher: PipelineEventDispatcher,
    redisOperation: RedisOperation,
    pipelineResourceDraftVersionDao: PipelineResourceDraftVersionDao
) : BaseBuildRecordService(
    dslContext = dslContext,
    buildRecordModelDao = buildRecordModelDao,
    stageTagService = stageTagService,
    pipelineEventDispatcher = pipelineEventDispatcher,
    redisOperation = redisOperation,
    recordModelService = recordModelService,
    pipelineResourceDao = pipelineResourceDao,
    pipelineBuildDao = pipelineBuildDao,
    pipelineResourceVersionDao = pipelineResourceVersionDao,
    pipelineResourceDraftVersionDao = pipelineResourceDraftVersionDao
) {

    fun getRecord(
        transactionContext: DSLContext? = null,
        projectId: String,
        pipelineId: String,
        buildId: String,
        containerId: String,
        executeCount: Int? = null
    ): BuildRecordContainer? {
        val finalExecuteCount = fixedExecuteCount(
            projectId = projectId,
            buildId = buildId,
            executeCount = executeCount,
            queryDslContext = transactionContext
        )
        return recordContainerDao.getRecord(
            transactionContext ?: dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            containerId = containerId,
            executeCount = finalExecuteCount
        )
    }

    fun getLatestRecord(
        transactionContext: DSLContext? = null,
        projectId: String,
        pipelineId: String,
        buildId: String,
        containerId: String,
        executeCount: Int? = null
    ): BuildRecordContainer? {
        val finalExecuteCount = fixedExecuteCount(
            projectId = projectId,
            buildId = buildId,
            executeCount = executeCount,
            queryDslContext = transactionContext
        )
        return recordContainerDao.getLatestRecord(
            dslContext = transactionContext ?: dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            containerId = containerId,
            executeCount = finalExecuteCount
        )
    }

    fun batchSave(
        transactionContext: DSLContext?,
        containerList: List<BuildRecordContainer>,
        taskList: List<BuildRecordTask>
    ) {
        recordTaskDao.batchSave(transactionContext ?: dslContext, taskList)
        recordContainerDao.batchSave(transactionContext ?: dslContext, containerList)
    }

    /**
     * 矩阵局部重试：将矩阵子容器[childContainerId]在[oldExecuteCount]的详情记录
     * 克隆到[newExecuteCount]，并按[resetTaskIds]/[skipTaskIds]重置对应插件记录状态，
     * 使子Job在不重新分裂的前提下能在新执行次数下重跑。
     * 因为运行期的记录更新为"存在才更新"，若不预先补齐新执行次数的记录，
     * 重跑时的状态刷新会被静默丢弃。
     *
     * 重置的子容器/插件记录状态一律置为 null（待运行），而非 QUEUE：
     * 与普通Job重试新建记录口径对齐（见 PipelineRuntimeService.saveContainerRecords 容器 status=null、
     * prepareBuildContainerTasks 重试插件 record status=null）。
     * 前端 StatusIcon 将 QUEUE 与 RUNNING/PREPARE_ENV 同样渲染为“转圈”，
     * 若此处置 QUEUE 会导致子Job/插件在真正被调度运行前就提前出现“运行中”转圈；
     * 置 null 时走 defaultStatus 不转圈，待引擎实际下发后再刷新为运行态。
     *
     * [skipTaskIds] 里的插件（本次失败跳过的）原样克隆，保留上一次的状态与耗时；
     * [containerStatus] 非空且为结束态时，表示子Job本次不再执行，容器记录保留原有起止时间和耗时。
     * [refreshContainerStart] 子 Job 整体重跑时清掉起始时间；只重跑中间插件时保留上一轮起始时间。
     */
    fun cloneMatrixChildRecordsForRetry(
        transactionContext: DSLContext?,
        projectId: String,
        pipelineId: String,
        buildId: String,
        childContainerId: String,
        oldExecuteCount: Int,
        newExecuteCount: Int,
        resetTaskIds: Set<String>,
        skipTaskIds: Set<String>,
        containerStatus: BuildStatus? = null,
        refreshContainerStart: Boolean = true
    ) {
        val ctx = transactionContext ?: dslContext
        val oldContainer = recordContainerDao.getRecord(
            dslContext = ctx, projectId = projectId, pipelineId = pipelineId,
            buildId = buildId, containerId = childContainerId, executeCount = oldExecuteCount
        ) ?: return
        // #13577 单步骤失败跳过时子 Job 已是结束态，保留原有起止时间和耗时。
        // 普通重试 containerStatus 为空：续上的子 Job 与普通 Job 同一口径，记录表只留本轮起止，
        // 上一轮的起始时间转存到变量里给展示用，不进耗时计算。
        val finished = containerStatus?.isFinish() == true
        val resumed = !finished && !refreshContainerStart && newExecuteCount != oldExecuteCount
        val newContainerVar = oldContainer.containerVar.toMutableMap()
        // #13577 失败跳过收口(finished)：保留原耗时/展示起点。普通重试才清掉上一轮残留。
        if (!finished) {
            newContainerVar.remove(Container::timeCost.name)
            newContainerVar.remove(Container::startEpoch.name)
            newContainerVar.remove(Container::startVMStatus.name)
            // 详情组装时 elementElapsed/systemElapsed 优先于插件耗时求和，残留会让未启动的子Job带出上一轮耗时
            newContainerVar.remove(Container::elementElapsed.name)
            newContainerVar.remove(Container::systemElapsed.name)
            // 执行次数变了才动展示起点：续上时保留最早记下的那个，整体重跑则清掉，本轮重新记
            val inheritedStart = oldContainer.startTime?.timestampmilli()
            when {
                newExecuteCount == oldExecuteCount -> Unit
                resumed && inheritedStart != null ->
                    newContainerVar.putIfAbsent(Container::startTime.name, inheritedStart)
                !resumed -> newContainerVar.remove(Container::startTime.name)
            }
        }
        val now = LocalDateTime.now()
        val newContainer = oldContainer.copy(
            executeCount = newExecuteCount,
            status = containerStatus?.name,
            startTime = when {
                finished -> oldContainer.startTime ?: now
                refreshContainerStart || resumed -> null
                else -> oldContainer.startTime
            },
            endTime = if (finished) oldContainer.endTime ?: now else null,
            timestamps = mapOf(),
            containerVar = newContainerVar
        )
        val oldTasks = recordTaskDao.getRecords(
            ctx, projectId, pipelineId, buildId, oldExecuteCount, childContainerId
        )
        val newTasks = oldTasks.map { task ->
            // #13577 失败跳过的步骤按原样克隆：状态、起止时间、耗时都留着上一次失败的结果，
            // 看得出它执行过并失败了，同时不参与本次执行。
            // 这里不能像普通Job那样靠“不写记录、按 executeCount 回落”来实现：矩阵详情走
            // BuildRecordTaskDao.getLatestMatrixRecords，它按 CONTAINER_ID 取最新执行次数后再整批回表，
            // 少写一行的结果是这个步骤在详情里直接消失，而不是回落到上一次。
            // 也不写成 SKIP：会盖住上一次失败结果。
            val clearRuntime = !skipTaskIds.contains(task.taskId) && resetTaskIds.contains(task.taskId)
            task.copy(
                executeCount = newExecuteCount,
                status = if (clearRuntime) null else task.status,
                startTime = if (clearRuntime) null else task.startTime,
                endTime = if (clearRuntime) null else task.endTime,
                timestamps = if (clearRuntime) mapOf() else task.timestamps,
                asyncStatus = if (clearRuntime) null else task.asyncStatus,
                // 本轮要重跑的清掉上一轮耗时；跳过/保留的前置插件仍带原耗时
                taskVar = if (clearRuntime) task.taskVar.withoutLastRunVar() else task.taskVar
            )
        }
        batchSave(ctx, listOf(newContainer), newTasks)
    }

    /**
     * 重试后尚未启动就被取消：容器记为取消，还没写过状态的插件记为未执行。
     * 不走 [update]，避免把仍在排队的构建记录改成运行中。
     */
    fun cancelNeverStartedContainer(
        projectId: String,
        pipelineId: String,
        buildId: String,
        containerId: String,
        executeCount: Int,
        matrixGroupFlag: Boolean?
    ) {
        // containerVar 传空：不补 timeCost，未启动的 Job 详情上不显示耗时
        updateContainerRecord(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            containerId = containerId,
            executeCount = executeCount,
            containerVar = emptyMap(),
            buildStatus = BuildStatus.CANCELED
        )
        // 矩阵父容器的记录不是具体插件，不补未执行；只改还没有状态的行，已成功或跳过的不动
        if (!shouldMarkUnstartedTasksUnexec(BuildStatus.CANCELED, matrixGroupFlag)) return
        recordTaskDao.updateNullRecordStatus(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            executeCount = executeCount,
            containerId = containerId,
            buildStatus = BuildStatus.UNEXEC
        )
    }

    /**
     * 详情组装会用 timeCost 回填 elapsed，若不清掉，排队中被取消的重试轮次会一直展示上一轮的插件耗时
     */
    private fun Map<String, Any>.withoutLastRunVar(): MutableMap<String, Any> = toMutableMap().apply {
        remove(Element::timeCost.name)
        remove(Element::elapsed.name)
        remove(Element::startEpoch.name)
        remove(Element::startTime.name)
        remove(Element::endTime.name)
        remove(Element::errorType.name)
        remove(Element::errorCode.name)
        remove(Element::errorMsg.name)
    }

//    fun batchUpdate(transactionContext: DSLContext?, containerList: List<BuildRecordContainer>) {
//        return buildRecordContainerDao.batchUpdate(transactionContext ?: dslContext, containerList)
//    }

    fun containerPreparing(
        projectId: String,
        pipelineId: String,
        buildId: String,
        containerId: String,
        executeCount: Int
    ) {
        update(
            projectId, pipelineId, buildId, executeCount, BuildStatus.RUNNING,
            cancelUser = null, operation = "containerPreparing#$containerId"
        ) {
            updateContainerRecord(
                projectId = projectId, pipelineId = pipelineId, buildId = buildId,
                containerId = containerId, executeCount = executeCount,
                buildStatus = BuildStatus.PREPARE_ENV,
                containerVar = mapOf(
                    Container::startVMStatus.name to BuildStatus.RUNNING.name
                ),
                timestamps = mapOf(
                    BuildTimestampType.JOB_CONTAINER_STARTUP to
                        BuildRecordTimeStamp(LocalDateTime.now().timestampmilli(), null)
                )
            )
        }
    }

    fun containerStarted(
        projectId: String,
        pipelineId: String,
        buildId: String,
        containerId: String,
        executeCount: Int,
        containerBuildStatus: BuildStatus
    ) {
        update(
            projectId, pipelineId, buildId, executeCount, BuildStatus.RUNNING,
            cancelUser = null, operation = "containerStarted#$containerId"
        ) {
            updateContainerRecord(
                projectId = projectId, pipelineId = pipelineId, buildId = buildId,
                containerId = containerId, executeCount = executeCount,
                buildStatus = if (containerBuildStatus.isFailure()) {
                    containerBuildStatus
                } else {
                    BuildStatus.RUNNING
                },
                containerVar = mapOf(
                    Container::startVMStatus.name to containerBuildStatus.name,
                    Container::startEpoch.name to System.currentTimeMillis()
                ),
                timestamps = mapOf(
                    BuildTimestampType.JOB_CONTAINER_STARTUP to
                        BuildRecordTimeStamp(null, LocalDateTime.now().timestampmilli())
                )
            )
        }
    }

    fun updateContainerStatus(
        projectId: String,
        pipelineId: String,
        buildId: String,
        containerId: String,
        executeCount: Int,
        buildStatus: BuildStatus,
        operation: String
    ) {
        update(
            projectId, pipelineId, buildId, executeCount, BuildStatus.RUNNING,
            cancelUser = null, operation = "$operation#$containerId"
        ) {
            dslContext.transaction { configuration ->
                val context = DSL.using(configuration)
                val recordContainer = recordContainerDao.getRecord(
                    dslContext = context, projectId = projectId, pipelineId = pipelineId,
                    buildId = buildId, containerId = containerId, executeCount = executeCount
                ) ?: run {
                    logger.warn(
                        "ENGINE|$buildId|updateContainerByMap| get container($containerId) record failed."
                    )
                    return@transaction
                }
                val containerVar = mutableMapOf<String, Any>()
                val containerName = recordContainer.containerVar[Container::name.name]?.toString() ?: ""
                var startTime: LocalDateTime? = null
                var endTime: LocalDateTime? = null
                val now = LocalDateTime.now()
                // 存在互斥组的先将名字修改
                if (buildStatus.isReadyToRun()) {
                    if (recordContainer.startTime == null) {
                        startTime = now
                    }
                    // #10751 增加对运行中重试的兼容，因为不新增执行次数，需要刷新上一次失败的结束时间
                    if (recordContainer.endTime != null) recordContainerDao.flushEndTimeWhenRetry(
                        dslContext = context, projectId = projectId, pipelineId = pipelineId,
                        buildId = buildId, containerId = containerId, executeCount = executeCount
                    )
                    val mutexGroup = when (recordContainer.containerType) {
                        VMBuildContainer.classType -> containerVar[VMBuildContainer::mutexGroup.name]?.let {
                            it as MutexGroup
                        }
                        NormalContainer.classType -> containerVar[NormalContainer::mutexGroup.name]?.let {
                            it as MutexGroup
                        }
                        else -> null
                    }
                    if (mutexGroup?.enable == true) {
                        containerVar[Container::name.name] = ContainerUtils.getMutexWaitName(containerName)
                    }
                } else {
                    containerVar[Container::name.name] = ContainerUtils.getMutexFixedContainerName(containerName)
                }

                // 结束时进行启动状态校准，并计算所有耗时
                val newTimestamps = mutableMapOf<BuildTimestampType, BuildRecordTimeStamp>()

                if (buildStatus.isFinish()) {
                    if (recordContainer.endTime == null) {
                        endTime = now
                    }
                    // 开机回报没写上终态时，用容器终态补齐「准备 Job」，已有终态不覆盖
                    resolveTerminalStartVmStatus(
                        containerStatus = buildStatus,
                        matrixGroup = recordContainer.matrixGroupFlag,
                        currentStartVmStatus = recordContainer.containerVar[Container::startVMStatus.name]?.toString()
                    )?.let { containerVar[Container::startVMStatus.name] = it }
                    newTimestamps[BuildTimestampType.JOB_CONTAINER_SHUTDOWN] = BuildRecordTimeStamp(
                        null, now.timestampmilli()
                    )
                    // 矩阵直接以类似stage的方式计算耗时
                    if (recordContainer.matrixGroupFlag == true) {
                        val groupContainers = recordContainerDao.getRecords(
                            dslContext = context, projectId = projectId,
                            pipelineId = pipelineId, buildId = buildId,
                            executeCount = executeCount, stageId = null,
                            matrixGroupId = containerId
                        )
                        recordContainer.generateMatrixTimeCost(groupContainers)?.let {
                            containerVar[Container::timeCost.name] = it
                        }
                    } else {
                        val recordTasks = recordTaskDao.getRecords(
                            context, projectId, pipelineId, buildId, executeCount, containerId
                        )
                        val (cost, timeLine) = recordContainer.generateContainerTimeCost(recordTasks)
                        cost?.let { containerVar[Container::timeCost.name] = it }
                        containerVar[BuildRecordTimeLine::class.java.simpleName] = timeLine
                    }
                }
                recordContainerDao.updateRecord(
                    dslContext = context, projectId = projectId, pipelineId = pipelineId,
                    buildId = buildId, containerId = containerId, executeCount = executeCount,
                    containerVar = recordContainer.containerVar.plus(containerVar), buildStatus = buildStatus,
                    startTime = recordContainer.startTime ?: startTime, endTime = endTime,
                    timestamps = mergeTimestamps(newTimestamps, recordContainer.timestamps)
                )
                // 取消或失败收口时，没跑到的插件记录仍是 null，详情会和 UNEXEC 分成两种未执行
                if (shouldMarkUnstartedTasksUnexec(buildStatus, recordContainer.matrixGroupFlag)) {
                    recordTaskDao.updateNullRecordStatus(
                        dslContext = context,
                        projectId = projectId,
                        pipelineId = pipelineId,
                        buildId = buildId,
                        executeCount = executeCount,
                        containerId = containerId,
                        buildStatus = BuildStatus.UNEXEC
                    )
                }
            }
        }
    }

    fun updateMatrixGroupContainer(
        projectId: String,
        pipelineId: String,
        buildId: String,
        stageId: String,
        matrixGroupId: String,
        executeCount: Int,
        buildStatus: BuildStatus,
        matrixOption: MatrixControlOption,
        modelContainer: Container?
    ) {
        update(
            projectId, pipelineId, buildId, executeCount, BuildStatus.RUNNING,
            cancelUser = null, operation = "updateMatrixGroupContainer#$matrixGroupId"
        ) {
            logger.info(
                "[$buildId]|matrix_group_record|j(${modelContainer?.containerId})|" +
                    "groupId=$matrixGroupId|status=$buildStatus"
            )
            updateContainerRecord(
                projectId = projectId, pipelineId = pipelineId, buildId = buildId,
                containerId = matrixGroupId, executeCount = executeCount,
                buildStatus = buildStatus,
                containerVar = mapOf(
                    VMBuildContainer::matrixControlOption.name to matrixOption
                )
            )
        }
    }

    fun containerSkip(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int,
        containerId: String
    ) {
        update(
            projectId, pipelineId, buildId, executeCount, BuildStatus.RUNNING,
            cancelUser = null, operation = "containerSkip#$containerId"
        ) {
            logger.info("[$buildId]|container_skip|j($containerId)")
            recordTaskDao.updateRecordStatus(
                dslContext, projectId = projectId, pipelineId = pipelineId, buildId = buildId,
                executeCount = executeCount, containerId = containerId, buildStatus = BuildStatus.SKIP
            )
            updateContainerRecord(
                projectId = projectId, pipelineId = pipelineId, buildId = buildId,
                containerId = containerId, executeCount = executeCount, buildStatus = BuildStatus.SKIP,
                containerVar = mapOf(
                    Container::startVMStatus.name to BuildStatus.SKIP.name
                )
            )
        }
    }

    fun saveBuildVmInfo(
        projectId: String,
        pipelineId: String,
        buildId: String,
        containerId: String,
        vmInfo: VmInfo,
        executeCount: Int?
    ) {
        logger.info("ENGINE|$buildId|saveBuildVmInfo|containerId=$containerId|$vmInfo")
        if (executeCount == null) return
        update(
            projectId, pipelineId, buildId, executeCount, BuildStatus.RUNNING,
            cancelUser = null, operation = "saveBuildVmInfo($projectId,$pipelineId)"
        ) {
            dslContext.transaction { configuration ->
                val context = DSL.using(configuration)
                val recordContainer = recordContainerDao.getRecord(
                    dslContext = context, projectId = projectId, pipelineId = pipelineId,
                    buildId = buildId, containerId = containerId, executeCount = executeCount
                ) ?: run {
                    logger.warn(
                        "ENGINE|$buildId|saveBuildVmInfo| get container($containerId) record failed."
                    )
                    return@transaction
                }
                val containerVar = mutableMapOf<String, Any>()
                if (recordContainer.containerType == VMBuildContainer.classType &&
                    recordContainer.containerVar[VMBuildContainer::showBuildResource.name] == true
                ) {
                    containerVar[VMBuildContainer::name.name] = vmInfo.name
                }
                recordContainerDao.updateRecord(
                    dslContext = context, projectId = projectId, pipelineId = pipelineId,
                    buildId = buildId, containerId = containerId, executeCount = executeCount,
                    containerVar = recordContainer.containerVar.plus(containerVar), buildStatus = null,
                    startTime = null, endTime = null, timestamps = null
                )
            }
        }
    }

    fun updateContainerRecord(
        projectId: String,
        pipelineId: String,
        buildId: String,
        containerId: String,
        executeCount: Int,
        containerVar: Map<String, Any>,
        buildStatus: BuildStatus?,
        timestamps: Map<BuildTimestampType, BuildRecordTimeStamp>? = null,
        /**
         * 一步到位完成、没有运行态刷新的作业（如触发作业）由调用方补一个真实的开始时间，
         * 否则记录表只有结束时间，详情页无法展示起止区间。仅在记录本身还没有开始时间时生效。
         */
        fallbackStartTime: LocalDateTime? = null
    ) {
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            val recordContainer = recordContainerDao.getRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, containerId = containerId, executeCount = executeCount
            ) ?: run {
                logger.warn(
                    "ENGINE|$buildId|updateContainerRecord| get container($containerId) record failed."
                )
                return@transaction
            }
            val containerStatus = recordContainer.status
            if (buildStatus == BuildStatus.PREPARE_ENV && containerStatus != null &&
                BuildStatus.valueOf(containerStatus).isFinish()
            ) {
                logger.warn("ENGINE|$buildId|updateContainerRecord|container($containerId) is finish.")
                return@transaction
            }
            var startTime: LocalDateTime? = null
            var endTime: LocalDateTime? = null
            val now = LocalDateTime.now()
            if (recordContainer.startTime == null) {
                startTime = if (buildStatus?.isRunning() == true) now else fallbackStartTime
            }
            if (buildStatus?.isRunning() == true) {
                // #10751 增加对运行中重试的兼容，因为不新增执行次数，需要刷新上一次失败的结束时间
                if (recordContainer.endTime != null) recordContainerDao.flushEndTimeWhenRetry(
                    dslContext = context, projectId = projectId, pipelineId = pipelineId,
                    buildId = buildId, containerId = containerId, executeCount = executeCount
                )
            }
            if (buildStatus?.isFinish() == true && recordContainer.endTime == null) {
                endTime = now
            }
            recordContainerDao.updateRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, containerId = containerId, executeCount = executeCount,
                containerVar = recordContainer.containerVar.plus(containerVar), buildStatus = buildStatus,
                startTime = recordContainer.startTime ?: startTime, endTime = endTime,
                timestamps = timestamps?.let { mergeTimestamps(timestamps, recordContainer.timestamps) }
            )
        }
    }

    /**
     * 获取job在stage中的执行順序
     * */
    fun getContainerOrderInStage(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int,
        stageId: String,
        containerId: String
    ): Int {
        val containerIdList = recordContainerDao.getLatestNormalRecords(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            stageId = stageId,
            executeCount = executeCount
        ).map { it.containerId }
        return containerIdList.indexOf(containerId)
    }

    fun batchFetchContainerStatus(
        buildId: String,
        containerIdList: List<String>,
        executeCount: Int
    ): List<BatchFetchContainerRecordResp> {
        return recordContainerDao.fetchContainerRecords(
            dslContext = dslContext,
            buildId = buildId,
            containerIdList = containerIdList,
            executeCount = executeCount
        ).map {
            BatchFetchContainerRecordResp(
                containerId = it.containerId,
                status = it.status,
                executeCount = it.executeCount,
                startTime = it.startTime,
                endTime = it.endTime
            )
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ContainerBuildRecordService::class.java)
    }
}

/**
 * 容器进入终态时，「准备 Job」仍停在非终态就补写。
 * 已经结束的开机结果保持不变；矩阵组没有开机步骤。
 * 成功收成 [BuildStatus.SUCCEED]，失败、取消、超时沿用容器终态。
 */
internal fun resolveTerminalStartVmStatus(
    containerStatus: BuildStatus,
    matrixGroup: Boolean?,
    currentStartVmStatus: String?
): String? {
    if (!containerStatus.isFinish() || matrixGroup == true) {
        return null
    }
    if (BuildStatus.parse(currentStartVmStatus).isFinish()) {
        return null
    }
    return if (containerStatus.isSuccess() && !containerStatus.isSkip()) {
        BuildStatus.SUCCEED.name
    } else {
        containerStatus.name
    }
}

/**
 * Job 以取消或失败结束时，尚未写入状态的插件应记为未执行。
 * 成功不改。跳过由 [ContainerBuildRecordService.containerSkip] 写成 SKIP。
 * 矩阵组容器上的记录不是具体插件，不在这里补。
 */
internal fun shouldMarkUnstartedTasksUnexec(
    containerStatus: BuildStatus,
    matrixGroup: Boolean?
): Boolean {
    return containerStatus.isFinish() && !containerStatus.isSuccess() && matrixGroup != true
}
