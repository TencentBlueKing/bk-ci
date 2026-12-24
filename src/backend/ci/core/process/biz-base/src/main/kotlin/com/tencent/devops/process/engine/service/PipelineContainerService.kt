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

import com.tencent.devops.common.api.constant.coerceAtMaxLength
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.db.utils.JooqUtils
import com.tencent.devops.common.event.enums.ActionType
import com.tencent.devops.common.log.utils.BuildLogPrinter
import com.tencent.devops.common.pipeline.container.AgentReuseMutex
import com.tencent.devops.common.pipeline.container.Container
import com.tencent.devops.common.pipeline.container.MutexGroup
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.container.TriggerContainer
import com.tencent.devops.common.pipeline.container.VMBuildContainer
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.enums.VMBaseOS
import com.tencent.devops.common.pipeline.extend.ModelCheckPlugin
import com.tencent.devops.common.pipeline.option.JobControlOption
import com.tencent.devops.common.pipeline.pojo.BuildNoType
import com.tencent.devops.common.pipeline.pojo.BuildParameters
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.element.market.MarketBuildAtomElement
import com.tencent.devops.common.pipeline.pojo.element.market.MarketBuildLessAtomElement
import com.tencent.devops.common.pipeline.pojo.element.matrix.MatrixStatusElement
import com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentDispatch
import com.tencent.devops.common.pipeline.utils.ElementUtils
import com.tencent.devops.common.pipeline.utils.ModelUtils
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.process.constant.ProcessMessageCode.BK_START_USER
import com.tencent.devops.process.constant.ProcessMessageCode.BK_TRIGGER_USER
import com.tencent.devops.process.engine.common.VMUtils
import com.tencent.devops.process.engine.context.MatrixBuildContext
import com.tencent.devops.process.engine.control.VmOperateTaskGenerator
import com.tencent.devops.process.engine.control.lock.PipelineBuildNoLock
import com.tencent.devops.process.engine.dao.PipelineBuildContainerDao
import com.tencent.devops.process.engine.dao.PipelineBuildSummaryDao
import com.tencent.devops.process.engine.pojo.PipelineBuildContainer
import com.tencent.devops.process.engine.pojo.PipelineBuildContainerControlOption
import com.tencent.devops.process.engine.pojo.PipelineBuildTask
import com.tencent.devops.process.engine.service.record.ContainerBuildRecordService
import com.tencent.devops.process.engine.utils.ContainerUtils
import com.tencent.devops.process.pojo.app.StartBuildContext
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordContainer
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordStage
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordTask
import com.tencent.devops.process.utils.BUILD_NO
import com.tencent.devops.process.utils.NODE_OS
import com.tencent.devops.process.utils.PIPELINE_NAME
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.time.LocalDateTime

/**
 * 流水线Container相关的服务
 * @version 1.0
 */
@Suppress(
    "TooManyFunctions",
    "LongParameterList",
    "LongMethod",
    "ComplexMethod",
    "NestedBlockDepth",
    "ReturnCount",
    "LargeClass"
)
@Service
class PipelineContainerService @Autowired constructor(
    private val buildLogPrinter: BuildLogPrinter,
    private val redisOperation: RedisOperation,
    private val pipelineBuildSummaryDao: PipelineBuildSummaryDao,
    private val dslContext: DSLContext,
    private val modelCheckPlugin: ModelCheckPlugin,
    private val pipelineTaskService: PipelineTaskService,
    private val vmOperatorTaskGenerator: VmOperateTaskGenerator,
    private val containerBuildRecordService: ContainerBuildRecordService,
    private val pipelineBuildContainerDao: PipelineBuildContainerDao
) {
    companion object {
        private val logger = LoggerFactory.getLogger(PipelineContainerService::class.java)
        private const val ELEMENT_NAME_MAX_LENGTH = 128
    }

    fun getContainer(
        projectId: String,
        buildId: String,
        stageId: String?,
        containerId: String
    ): PipelineBuildContainer? {
        // #4518 防止出错暂时保留两个字段的兼容查询
        return pipelineBuildContainerDao.getByContainerId(
            dslContext = dslContext,
            projectId = projectId,
            buildId = buildId,
            stageId = stageId,
            containerId = containerId
        )
    }

    fun listContainers(
        projectId: String,
        buildId: String,
        stageId: String? = null,
        containsMatrix: Boolean? = true,
        statusSet: Set<BuildStatus>? = null,
        executeCount: Int? = null
    ): List<PipelineBuildContainer> {
        return pipelineBuildContainerDao.listByBuildId(
            dslContext = dslContext,
            projectId = projectId,
            buildId = buildId,
            stageId = stageId,
            containsMatrix = containsMatrix,
            statusSet = statusSet,
            executeCount = executeCount
        )
    }

    fun countStageContainers(
        transactionContext: DSLContext?,
        projectId: String,
        buildId: String,
        stageId: String,
        onlyMatrixGroup: Boolean
    ): Int {
        return pipelineBuildContainerDao.countStageContainers(
            dslContext = transactionContext ?: dslContext,
            projectId = projectId,
            buildId = buildId,
            stageId = stageId,
            onlyMatrixGroup = onlyMatrixGroup
        )
    }

    fun listGroupContainers(
        projectId: String,
        buildId: String,
        matrixGroupId: String
    ): List<PipelineBuildContainer> {
        return pipelineBuildContainerDao.listByMatrixGroupId(
            dslContext = dslContext,
            projectId = projectId,
            buildId = buildId,
            matrixGroupId = matrixGroupId
        )
    }

    /**
     * 解析矩阵在 DB 中的组键（子 Job 的 [PipelineBuildContainer.matrixGroupId]）。
     *
     * 分裂入库时用的是父壳运行时 [PipelineBuildContainer.containerId]。
     * 重试准备阶段模型上的 id / containerId / containerHashId / jobId 可能与入库键不完全一致
     * （历史数据、详情回放模型等），只拿 `matrixContainer.id` 会导致：
     *  - [hasRetryableMatrixChildrenInDb] 找不到取消/失败子 Job → 父壳被 RETRY_SKIP_SUC_JOB；
     *  - [prepareMatrixGroupRetry] 查空 → 误清组或根本不重置子 Job。
     * 因此按父壳 DB 行与子 Job 反查，统一回到父壳 containerId。
     */
    fun resolveMatrixGroupDbId(
        matrixContainer: Container,
        lastTimeBuildContainers: Collection<PipelineBuildContainer>,
        stageId: String? = null
    ): String? {
        val hints = listOfNotNull(
            matrixContainer.containerId?.takeIf { it.isNotBlank() },
            matrixContainer.id?.takeIf { it.isNotBlank() },
            matrixContainer.containerHashId?.takeIf { it.isNotBlank() }
        ).distinct()
        val jobId = matrixContainer.jobId?.takeIf { it.isNotBlank() }
        lastTimeBuildContainers.firstOrNull { db ->
            db.matrixGroupFlag == true && (
                db.containerId in hints ||
                    (!db.containerHashId.isNullOrBlank() && db.containerHashId in hints) ||
                    (jobId != null && db.jobId == jobId)
                )
        }?.containerId?.let { return it }
        hints.firstOrNull { hint ->
            lastTimeBuildContainers.any { it.matrixGroupId == hint }
        }?.let { return it }
        // 模型丢旗标或 id/hash/jobId 与 DB 对不上（详情回放/调试模型偶发）时：
        // 优先同 Stage 唯一矩阵父壳，其次整次构建唯一父壳，避免「识别到矩阵却什么都不重置」。
        // 不强制要求模型 matrixGroupFlag——丢旗标时同样要能解析，否则会走 RETRY_SKIP_SUC_JOB。
        val stageParents = lastTimeBuildContainers.filter { db ->
            db.matrixGroupFlag == true && (stageId.isNullOrBlank() || db.stageId == stageId)
        }
        if (stageParents.size == 1) {
            return stageParents.first().containerId
        }
        if (!stageId.isNullOrBlank()) {
            val buildParents = lastTimeBuildContainers.filter { it.matrixGroupFlag == true }
            if (buildParents.size == 1) {
                return buildParents.first().containerId
            }
        }
        return null
    }

    /**
     * Stage 调度兜底（#13577）：仅当矩阵父壳仍是终态时触发。
     * 1) 组内有取消/失败/UNEXEC 空壳子 Job → 父壳与这些子 Job 重置为 QUEUE（成功兄弟保留）
     * 2) 子 Job 已是 QUEUE/RUNNING 但父壳仍终态 → 只把父壳拉回 QUEUE（prepare 只改了子、漏了父）
     *
     * 只处理父壳 isFinish：对应「误跳过导致父壳绿勾、Stage 直接成功」的补救。
     * 不处理父壳已 QUEUE 的局部重试——那种场景由 [resetStaleMatrixChildrenForParentStart] 按
     * executeCount / 本轮是否已有可跑子 Job 判断，避免把「单子 Job 重试时保留的失败兄弟」误拉起。
     */
    fun requeueMatrixGroupIfStaleFinish(
        parent: PipelineBuildContainer,
        executeCount: Int
    ): Boolean {
        if (parent.matrixGroupFlag != true || !parent.status.isFinish()) {
            return false
        }
        val groupContainers = listGroupContainers(
            projectId = parent.projectId,
            buildId = parent.buildId,
            matrixGroupId = parent.containerId
        )
        // needsMatrixChildReset：含 UNEXEC；不含 QUEUE/RUNNING（避免误重置）
        val targetContainers = groupContainers.filter { it.status.needsMatrixChildReset() }
        // 仅 QUEUE/RUNNING 算「本轮已有可跑」；UNEXEC 的 isFinish=false，不能当成已可跑
        val hasActiveChildren = groupContainers.any { it.status.isMatrixChildDispatchable() }
        if (targetContainers.isEmpty() && !hasActiveChildren) {
            return false
        }
        logger.warn(
            "[${parent.buildId}]|MATRIX_STAGE_REQUEUE_STALE|" +
                "matrix(${parent.containerId})|parentStatus=${parent.status}|" +
                "retryChildren=${targetContainers.map { "${it.containerId}:${it.status}" }}|" +
                "activeChildren=$hasActiveChildren"
        )
        if (targetContainers.isNotEmpty()) {
            resetMatrixChildrenToQueue(
                parent = parent,
                targetContainers = targetContainers,
                executeCount = executeCount
            )
        }
        parent.status = BuildStatus.QUEUE
        parent.endTime = null
        parent.executeCount = executeCount
        parent.controlOption.agentReuseMutex?.runtimeAgentOrEnvId = null
        parent.controlOption.mutexGroup?.runtimeMutexGroup = null
        batchUpdate(null, listOf(parent))
        return true
    }

    /**
     * 矩阵父壳启动/调度补救（#13577）：
     * 父壳已重入，但组内仍是取消/失败/UNEXEC 空壳、且本轮还没有任何可跑子 Job 时，
     * 才把这些空壳重置为 QUEUE，供 MatrixExecute 下发。
     *
     * 明确不碰这些历史合理场景：
     * 1) 成功/SKIP 兄弟 —— 不是 isRetryFailedContainerTarget
     * 2) 单子 Job / 子插件局部重试 —— 本轮已有 QUEUE/RUNNING 子 Job，保留失败兄弟原结果
     * 3) 本轮刚失败的子 Job —— 父壳已 RUNNING 且 executeCount 已对齐时不会重置
     * 4) 正常首次分裂后的 QUEUE 子 Job —— isMatrixChildDispatchable，不会进目标集
     * 5) UNEXEC 空壳 —— needsMatrixChildReset=true；不能因 !isFinish 被当成「本轮已有可跑」
     */
    fun resetStaleMatrixChildrenForParentStart(
        parent: PipelineBuildContainer,
        executeCount: Int
    ): Int {
        if (parent.matrixGroupFlag != true) {
            return 0
        }
        val groupContainers = listGroupContainers(
            projectId = parent.projectId,
            buildId = parent.buildId,
            matrixGroupId = parent.containerId
        )
        // 本轮已有排队/运行中的子 Job → 局部重试已准备好目标，禁止动历史失败兄弟。
        // 必须用 isMatrixChildDispatchable：UNEXEC 的 !isFinish 不能误判为已可跑。
        val hasCurrentRoundActive = groupContainers.any { child ->
            child.executeCount >= executeCount && child.status.isMatrixChildDispatchable()
        }
        if (hasCurrentRoundActive) {
            return 0
        }
        // 优先：executeCount 仍落后于父壳的上轮取消/失败/UNEXEC 空壳
        var targetContainers = groupContainers.filter { child ->
            child.status.needsMatrixChildReset() && child.executeCount < executeCount
        }
        // 父壳仍待启动，且没有可调度子 Job：本轮无法推进时，把空壳补重置。
        // 只在 isReadyToRun 时启用，避免 MatrixExecute 轮询中把本轮刚失败的子 Job 拉起死循环。
        if (targetContainers.isEmpty() &&
            parent.status.isReadyToRun() &&
            groupContainers.isNotEmpty() &&
            groupContainers.none { it.status.isMatrixChildDispatchable() }
        ) {
            targetContainers = groupContainers.filter { it.status.needsMatrixChildReset() }
        }
        if (targetContainers.isEmpty()) {
            return 0
        }
        logger.warn(
            "[${parent.buildId}]|MATRIX_REUSE_RESET_STALE|" +
                "matrix(${parent.containerId})|parentStatus=${parent.status}|" +
                "retryChildren=${targetContainers.map { "${it.containerId}:${it.status}:ec=${it.executeCount}" }}"
        )
        resetMatrixChildrenToQueue(
            parent = parent,
            targetContainers = targetContainers,
            executeCount = executeCount
        )
        return targetContainers.size
    }

    private fun resetMatrixChildrenToQueue(
        parent: PipelineBuildContainer,
        targetContainers: List<PipelineBuildContainer>,
        executeCount: Int
    ) {
        dslContext.transaction { configuration ->
            val transactionContext = DSL.using(configuration)
            targetContainers.forEach { child ->
                val oldExecuteCount = child.executeCount
                val childTasks = pipelineTaskService.listContainerBuildTasks(
                    projectId = parent.projectId,
                    buildId = parent.buildId,
                    containerSeqId = child.containerId
                ).sortedBy { it.taskSeq }
                val resetTaskIds = childTasks.map { it.taskId }.toSet()
                val updateTasks = childTasks.map { task ->
                    setRetryBuildTask(target = task, executeCount = executeCount, atomElement = null)
                    task
                }
                if (updateTasks.isNotEmpty()) {
                    pipelineTaskService.batchUpdate(transactionContext, updateTasks)
                }
                child.status = BuildStatus.QUEUE
                child.startTime = null
                child.endTime = null
                child.executeCount = executeCount
                child.controlOption.agentReuseMutex?.runtimeAgentOrEnvId = null
                child.controlOption.mutexGroup?.runtimeMutexGroup = null
                batchUpdate(transactionContext, listOf(child))
                containerBuildRecordService.cloneMatrixChildRecordsForRetry(
                    transactionContext = transactionContext,
                    projectId = parent.projectId,
                    pipelineId = parent.pipelineId,
                    buildId = parent.buildId,
                    childContainerId = child.containerId,
                    oldExecuteCount = oldExecuteCount,
                    newExecuteCount = executeCount,
                    resetTaskIds = resetTaskIds,
                    skipTaskIds = emptySet(),
                    containerStatus = null,
                    refreshContainerStart = true
                )
            }
        }
    }

    fun listByBuildId(projectId: String, buildId: String, stageId: String? = null): List<PipelineBuildContainer> {
        return pipelineBuildContainerDao.listByBuildId(dslContext, projectId, buildId, stageId)
    }

    fun listByBuildIds(projectId: String, buildIds: Collection<String>): List<PipelineBuildContainer> {
        return pipelineBuildContainerDao.listByBuildIds(
            dslContext = dslContext,
            projectId = projectId,
            buildIds = buildIds,
        )
    }

    fun batchSave(transactionContext: DSLContext?, containerList: Collection<PipelineBuildContainer>) {
        return pipelineBuildContainerDao.batchSave(transactionContext ?: dslContext, containerList)
    }

    fun batchUpdate(transactionContext: DSLContext?, containerList: List<PipelineBuildContainer>) {
        JooqUtils.retryWhenDeadLock {
            pipelineBuildContainerDao.batchUpdate(transactionContext ?: dslContext, containerList)
        }
    }

    fun batchUpdateControlOption(containerList: List<PipelineBuildContainer>) {
        if (containerList.isEmpty()) {
            return
        }
        JooqUtils.retryWhenDeadLock {
            containerList.forEach { container ->
                pipelineBuildContainerDao.updateControlOption(
                    dslContext = dslContext,
                    projectId = container.projectId,
                    buildId = container.buildId,
                    stageId = container.stageId,
                    containerId = container.containerId,
                    controlOption = container.controlOption
                )
            }
        }
    }

    fun updateContainerStatus(
        projectId: String,
        buildId: String,
        stageId: String,
        containerId: String,
        startTime: LocalDateTime? = null,
        controlOption: PipelineBuildContainerControlOption? = null,
        endTime: LocalDateTime? = null,
        buildStatus: BuildStatus
    ) {
        logger.info("[$buildId]|updateContainerStatus|status=$buildStatus|containerSeqId=$containerId|s($stageId)")
        JooqUtils.retryWhenDeadLock {
            pipelineBuildContainerDao.updateStatus(
                dslContext = dslContext,
                projectId = projectId,
                buildId = buildId,
                stageId = stageId,
                containerId = containerId,
                buildStatus = buildStatus,
                startTime = startTime,
                controlOption = controlOption,
                endTime = endTime
            )
        }
    }

    fun updateMatrixGroupStatus(
        projectId: String,
        pipelineId: String,
        buildId: String,
        stageId: String,
        matrixGroupId: String,
        executeCount: Int,
        buildStatus: BuildStatus,
        modelContainer: Container?,
        controlOption: PipelineBuildContainerControlOption
    ) {
        logger.info("[$buildId]|updateMatrixGroupStatus|option=$controlOption|matrixGroupId=$matrixGroupId|s($stageId)")
        JooqUtils.retryWhenDeadLock {
            pipelineBuildContainerDao.updateControlOption(
                dslContext = dslContext,
                projectId = projectId,
                buildId = buildId,
                stageId = stageId,
                containerId = matrixGroupId,
                controlOption = controlOption
            )
        }
        containerBuildRecordService.updateMatrixGroupContainer(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            stageId = stageId,
            matrixGroupId = matrixGroupId,
            executeCount = executeCount,
            buildStatus = buildStatus,
            matrixOption = controlOption.matrixControlOption!!,
            modelContainer = modelContainer
        )
    }

    private fun cleanContainersInMatrixGroup(
        transactionContext: DSLContext?,
        projectId: String,
        pipelineId: String,
        buildId: String,
        matrixGroupId: String
    ) {
        val groupContainers = pipelineBuildContainerDao.listBuildContainerIdsInMatrixGroup(
            dslContext = transactionContext ?: dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            matrixGroupId = matrixGroupId
        )
        logger.info("[$buildId]|cleanContainersInMatrixGroup|groupContainers=$groupContainers")
        var taskCount = 0
        groupContainers.forEach { containerId ->
            taskCount += pipelineTaskService.deleteTasksByContainerSeqId(
                dslContext = transactionContext ?: dslContext,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                containerId = containerId
            )
        }
        val containerCount = pipelineBuildContainerDao.deleteBuildContainerInMatrixGroup(
            dslContext = transactionContext ?: dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            matrixGroupId = matrixGroupId
        )
        logger.info("[$buildId]|cleanContainersInMatrixGroup|deleteT=$taskCount|deleteC=$containerCount")
    }

    /**
     * 矩阵局部重试：只重置目标子容器及其任务，保留兄弟子Job结果，不重新分裂。
     * 目标范围：
     *  - 单子容器：[StartBuildContext.retryMatrixContainerId] 指定的子容器
     *  - 矩阵级批量：retryMatrixContainerId 为空 + retryFailedContainer=true，
     *    重试该矩阵下所有 [BuildStatus.isRetryFailedContainerTarget] 子Job（与普通 Job 一致）
     * 重置粒度：
     *  - 子Job整体/批量重试：重置子容器内全部任务
     *  - 子插件重试：重置目标插件及其后续插件（含开关机VM任务），保留其前置已完成插件
     *  - 子插件跳过：目标插件置为SKIP，其后续插件重排以便重新评估运行条件
     */
    private fun prepareMatrixGroupRetry(
        context: StartBuildContext,
        matrixContainer: Container,
        lastTimeBuildContainers: Collection<PipelineBuildContainer>,
        stageId: String? = null
    ): Boolean {
        val matrixGroupId = resolveMatrixGroupDbId(
            matrixContainer = matrixContainer,
            lastTimeBuildContainers = lastTimeBuildContainers,
            stageId = stageId
        ) ?: return false
        val groupContainers = listGroupContainers(
            projectId = context.projectId, buildId = context.buildId, matrixGroupId = matrixGroupId
        )
        // 子容器已被清空（如历史全量/Stage重试已删空）→ 交回上层做整组重新分裂
        if (groupContainers.isEmpty()) return false
        val batchRetry = context.retryMatrixContainerId.isNullOrBlank()
        val targetContainers = if (batchRetry) {
            // 与普通 Job「只重试失败」对称：非成功即重置，成功类兄弟保留
            groupContainers.filter { it.status.isRetryFailedContainerTarget() }
        } else {
            groupContainers.filter { it.containerId == context.retryMatrixContainerId }
        }
        // 没有可局部重试的目标子容器 → 交回上层按存量逻辑处理
        if (targetContainers.isEmpty()) return false

        // 父壳必须在同一事务里重回 QUEUE。只重置子 Job 而父壳仍是 SUCCEED 时，
        // Stage pickJob 不会 STAGE_CONTAINER_SEND，也不会走到 MATRIX_CONTAINER_REUSE，
        // 表现就是子 Job 空壳停住、Stage 直接进入下一阶段（#13577 线上日志已证实）。
        // 优先读库，保证 batchUpdate 的 seq/stageId 与行一致（batchUpdate 按 seq 定位）。
        val parentRecord = getContainer(
            projectId = context.projectId,
            buildId = context.buildId,
            stageId = stageId,
            containerId = matrixGroupId
        ) ?: lastTimeBuildContainers.firstOrNull {
            it.containerId == matrixGroupId && it.matrixGroupFlag == true
        } ?: lastTimeBuildContainers.firstOrNull { it.containerId == matrixGroupId }

        dslContext.transaction { configuration ->
            val transactionContext = DSL.using(configuration)
            targetContainers.forEach { child ->
                val oldExecuteCount = child.executeCount
                val childTasks = pipelineTaskService.listContainerBuildTasks(
                    projectId = context.projectId, buildId = context.buildId, containerSeqId = child.containerId
                ).sortedBy { it.taskSeq }
                val (resetTaskIds, skipTaskIds) = computeChildRetryTasks(
                    childTasks = childTasks,
                    retryStartTaskId = context.retryStartTaskId,
                    skipFailedTask = context.skipFailedTask,
                    wholeJob = batchRetry
                )
                // #13577 失败跳过且没有任何用户步骤会再跑：不再重置开关机任务，子 Job 直接结束。
                // 还有用户步骤要重排，或有没被跳过的失败/取消留在子 Job 里时不收口，
                // 否则会把一个仍然失败的子 Job 记成成功。开关机和收尾步骤不算用户步骤。
                val userTasks = childTasks.filter { task ->
                    !VMUtils.isVMTask(task.taskId) && task.additionalOptions?.elementPostInfo == null
                }
                val closeChild = context.skipFailedTask &&
                    !tiedToAgentReuse(context, matrixContainer) &&
                    userTasks.any { skipTaskIds.contains(it.taskId) } &&
                    userTasks.none { resetTaskIds.contains(it.taskId) } &&
                    childTasks.none { !skipTaskIds.contains(it.taskId) && taskBrokenForClose(it) }
                val tasksToReset = if (closeChild) emptySet() else resetTaskIds
                val tasksToSkip = skipTaskIds
                val updateTasks = mutableListOf<PipelineBuildTask>()
                childTasks.forEach { task ->
                    when {
                        tasksToSkip.contains(task.taskId) -> {
                            setRetryBuildTask(
                                target = task, executeCount = context.executeCount,
                                atomElement = null, initialStatus = BuildStatus.SKIP
                            )
                            updateTasks.add(task)
                        }

                        tasksToReset.contains(task.taskId) -> {
                            setRetryBuildTask(target = task, executeCount = context.executeCount, atomElement = null)
                            updateTasks.add(task)
                        }
                    }
                }
                if (updateTasks.isNotEmpty()) {
                    pipelineTaskService.batchUpdate(transactionContext, updateTasks)
                }
                // 子 Job 整体重跑才清起始时间；只重跑中间插件时保留，结束时间留到本轮结束再写。
                // closeChild 时子 Job 直接成功，起止时间与详情记录口径对齐，不走重排队清空。
                val refreshChildStart = !closeChild && skipTaskIds.isEmpty() &&
                    resetTaskIds.containsAll(childTasks.map { it.taskId })
                if (closeChild) {
                    // 子 Job 记为成功后，矩阵调度不会再把它放进待运行列表。开始时间保留，避免耗时被清空。
                    val now = LocalDateTime.now()
                    child.status = BuildStatus.SUCCEED
                    if (child.startTime == null) {
                        child.startTime = now
                    }
                    if (child.endTime == null) {
                        child.endTime = now
                    }
                } else {
                    child.status = BuildStatus.QUEUE
                    if (refreshChildStart) {
                        child.startTime = null
                    }
                    child.endTime = null
                }
                child.executeCount = context.executeCount
                child.controlOption.agentReuseMutex?.runtimeAgentOrEnvId = null
                child.controlOption.mutexGroup?.runtimeMutexGroup = null
                batchUpdate(transactionContext, listOf(child))
                containerBuildRecordService.cloneMatrixChildRecordsForRetry(
                    transactionContext = transactionContext,
                    projectId = context.projectId,
                    pipelineId = context.pipelineId,
                    buildId = context.buildId,
                    childContainerId = child.containerId,
                    oldExecuteCount = oldExecuteCount,
                    newExecuteCount = context.executeCount,
                    resetTaskIds = tasksToReset,
                    skipTaskIds = tasksToSkip,
                    containerStatus = if (closeChild) BuildStatus.SUCCEED else null,
                    refreshContainerStart = refreshChildStart
                )
            }
            parentRecord?.let { parent ->
                val oldStatus = parent.status
                parent.status = BuildStatus.QUEUE
                parent.endTime = null
                parent.executeCount = context.executeCount
                parent.controlOption.agentReuseMutex?.runtimeAgentOrEnvId = null
                parent.controlOption.mutexGroup?.runtimeMutexGroup = null
                batchUpdate(transactionContext, listOf(parent))
                // 同步快照，避免后续 findHistory 仍拿着 SUCCEED 旧对象去覆盖
                lastTimeBuildContainers.forEach { snap ->
                    if (snap.containerId == matrixGroupId) {
                        snap.status = BuildStatus.QUEUE
                        snap.endTime = null
                        snap.executeCount = context.executeCount
                    }
                }
                logger.info(
                    "[${context.buildId}]|MATRIX_PARTIAL_RETRY|" +
                        "matrix($matrixGroupId)|parentStatus=$oldStatus->QUEUE|" +
                        "retryChildren=${targetContainers.map { it.containerId }}|" +
                        "modelId=${matrixContainer.id}"
                )
            } ?: logger.warn(
                "[${context.buildId}]|MATRIX_PARTIAL_RETRY_NO_PARENT|" +
                    "matrix($matrixGroupId)|modelId=${matrixContainer.id}|" +
                    "retryChildren=${targetContainers.map { it.containerId }}"
            )
        }
        return true
    }

    /**
     * 计算矩阵子容器内需要重置(重跑)与需要跳过的任务集合
     */
    private fun computeChildRetryTasks(
        childTasks: List<PipelineBuildTask>,
        retryStartTaskId: String?,
        skipFailedTask: Boolean,
        wholeJob: Boolean
    ): Pair<Set<String>, Set<String>> {
        // 批量或未指定具体插件：整个子Job重跑
        if (wholeJob || retryStartTaskId.isNullOrBlank()) {
            return childTasks.map { it.taskId }.toSet() to emptySet()
        }
        val target = childTasks.firstOrNull { it.taskId == retryStartTaskId }
            ?: return childTasks.map { it.taskId }.toSet() to emptySet()
        // 子Job第一个可执行(非VM)任务即为目标，且非跳过场景 → 视为整体重跑
        val firstRealTask = childTasks.firstOrNull { !VMUtils.isVMTask(it.taskId) }
        if (firstRealTask != null && firstRealTask.taskId == target.taskId && !skipFailedTask) {
            return childTasks.map { it.taskId }.toSet() to emptySet()
        }
        // 目标插件及其后续插件 + 开关机VM任务需要重置；前置已完成插件保留
        val resetIds = childTasks.filter {
            VMUtils.isVMTask(it.taskId) || it.taskSeq >= target.taskSeq
        }.map { it.taskId }.toMutableSet()
        val skipIds = if (skipFailedTask) {
            resetIds.remove(target.taskId)
            setOf(target.taskId)
        } else {
            emptySet()
        }
        return resetIds to skipIds
    }

    fun prepareMatrixBuildContainer(
        projectId: String,
        pipelineId: String,
        buildId: String,
        stage: Stage,
        container: Container,
        context: MatrixBuildContext,
        buildTaskList: MutableList<PipelineBuildTask>,
        recordTaskList: MutableList<BuildRecordTask>,
        resourceVersion: Int?,
        matrixGroupId: String,
        jobControlOption: JobControlOption,
        postParentIdMap: Map<String, String>,
        mutexGroup: MutexGroup?,
        agentReuseMutex: AgentReuseMutex?
    ): PipelineBuildContainer {
        var startVMTaskSeq = -1 // 启动构建机位置，解决如果在执行人工审核插件时，无编译环境不需要提前无意义的启动
        var taskSeq = 0
        var needStartVM = false // 是否需要启动构建
        val parentElements = container.elements

        parentElements.forEach nextElement@{ atomElement ->
            taskSeq++ // 跳过的也要+1，Seq不需要连续性
            // 计算启动构建机的插件任务的序号
            if (startVMTaskSeq < 0) {
                startVMTaskSeq = calculateStartVMTaskSeq(taskSeq, container, atomElement)
                if (startVMTaskSeq > 0) {
                    taskSeq++ // 当前插件任务的执行序号往后移动一位，留给构建机启动插件任务
                }
            }
            context.taskCount++
            val buildTask = genBuildTaskToList(
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                userId = context.userId,
                stage = stage,
                container = container,
                taskSeq = taskSeq,
                atomElement = atomElement,
                status = BuildStatus.QUEUE,
                executeCount = context.executeCount,
                postParentIdMap = postParentIdMap
            )
            buildTaskList.add(buildTask)
            resourceVersion?.let {
                if (ElementUtils.getTaskAddFlag(
                        element = atomElement,
                        stageEnableFlag = stage.stageEnabled(),
                        containerEnableFlag = container.containerEnabled(),
                        originMatrixContainerFlag = container.matrixGroupFlag == true
                    )
                ) {
                    val taskVar = atomElement.initTaskVar()
                    taskVar["@type"] = MatrixStatusElement.classType
                    taskVar[MatrixStatusElement::originClassType.name] = atomElement.getClassType()
                    taskVar[MatrixStatusElement::originAtomCode.name] = atomElement.getAtomCode()
                    taskVar[MatrixStatusElement::originTaskAtom.name] = atomElement.getTaskAtom()
                    recordTaskList.add(
                        BuildRecordTask(
                            projectId = projectId,
                            pipelineId = pipelineId,
                            buildId = buildId,
                            stageId = stage.id!!,
                            containerId = container.id!!,
                            taskSeq = taskSeq,
                            taskId = atomElement.id!!,
                            classType = MatrixStatusElement.classType,
                            atomCode = atomElement.getAtomCode(),
                            executeCount = context.executeCount,
                            originClassType = atomElement.getClassType(),
                            resourceVersion = resourceVersion,
                            timestamps = mapOf(),
                            elementPostInfo = buildTask.additionalOptions?.elementPostInfo,
                            // 对矩阵产生的插件特殊表示类型
                            taskVar = taskVar
                        )
                    )
                }
            }
            // 确认是否要启动构建机/无编译环境
            if (!needStartVM && startVMTaskSeq > 0) {
                needStartVM = true
            }
        }
        container.startVMTaskSeq = startVMTaskSeq
        // 填入: 构建机或无编译环境的环境处理，需要启动和结束构建机/环境的插件任务
        // 判断是否为无编译环境的写法保持和 prepareBuildContainerTasks() 一致
        if (needStartVM) {
            supplyVMTask(
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                userId = context.userId,
                stage = stage,
                container = container,
                containerSeq = context.containerSeq,
                startVMTaskSeq = startVMTaskSeq,
                lastTimeBuildTasks = listOf(),
                updateExistsTask = mutableListOf(),
                buildTaskList = buildTaskList,
                executeCount = context.executeCount
            )
        }

        return PipelineBuildContainer(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            stageId = stage.id!!,
            containerId = container.id!!,
            containerHashId = container.containerHashId ?: "",
            jobId = container.jobId,
            containerType = container.getClassType(),
            seq = context.containerSeq,
            status = BuildStatus.QUEUE,
            executeCount = context.executeCount,
            controlOption = PipelineBuildContainerControlOption(
                jobControlOption = jobControlOption,
                inFinallyStage = stage.finally,
                mutexGroup = mutexGroup,
                containPostTaskFlag = container.containPostTaskFlag,
                agentReuseMutex = agentReuseMutex
            ),
            containPostTaskFlag = container.containPostTaskFlag,
            matrixGroupFlag = false,
            matrixGroupId = matrixGroupId
        )
    }

    fun prepareBuildContainerTasks(
        stage: Stage,
        container: Container,
        context: StartBuildContext,
        buildTaskList: MutableList<PipelineBuildTask>,
        buildContainers: MutableList<Pair<PipelineBuildContainer, Container>>,
        updateExistsTask: MutableList<PipelineBuildTask>,
        updateExistsContainer: MutableList<Pair<PipelineBuildContainer, Container>>,
        containerBuildRecords: MutableList<BuildRecordContainer>,
        taskBuildRecords: MutableList<BuildRecordTask>,
        lastTimeBuildContainers: Collection<PipelineBuildContainer>,
        lastTimeBuildTasks: Collection<PipelineBuildTask>
    ) {
        var startVMTaskSeq = -1 // 启动构建机位置，解决如果在执行人工审核插件时，无编译环境不需要提前无意义的启动
        var needStartVM = false // 是否需要启动构建
        var needUpdateContainer = false
        // 矩阵局部重试保留了子容器：父容器是续上，不刷新起始时间
        var matrixKeptPartial = false
        var taskSeq = 0
        val containerElements = container.elements
        val newBuildFlag = lastTimeBuildTasks.isEmpty()

        // #4245 直接将启动时跳过的插件置为不可用，减少存储变量
        // #10751 如果不存在需要运行的插件，则直接将container设为不启用
        var containerEnable = false
        containerElements.forEach { atomElement ->
            atomElement.disableBySkipVar(variables = context.variables)
            if (atomElement.additionalOptions?.enable != false) {
                containerEnable = true
            }
        }
        if (!containerEnable) container.setContainerEnable(false)

        // #13577 失败跳过，且这次没有任何插件会真正执行时，直接收口，不再为了标记跳过而启动构建机。
        // 矩阵父容器走 prepareMatrixGroupRetry，这里排除。复用链上的 Job 仍要开机。
        val userSteps = containerElements.filter { element ->
            element.elementEnabled() && element.additionalOptions?.elementPostInfo == null
        }
        // 前三个条件先挡掉全新构建和普通重试，后面的遍历只在失败跳过时才做。
        val skippingStepIds = if (
            !newBuildFlag && context.skipFailedTask && container.matrixGroupFlag != true
        ) {
            userSteps.filter { context.inSkipStage(stage, it) }.mapNotNull { it.id }.toSet()
        } else {
            emptySet()
        }
        // 本 Job 历史任务按 taskId 索引一次，收口判定复用，避免每个步骤都全量扫一遍。
        val containerTaskById = if (skippingStepIds.isNotEmpty()) {
            lastTimeBuildTasks.asSequence()
                .filter { it.containerId == container.id }
                .associateBy { it.taskId }
        } else {
            emptyMap()
        }
        val closeWithoutStart = skippingStepIds.isNotEmpty() &&
            !tiedToAgentReuse(context, container) &&
            // 被跳过的步骤都要有历史行，准备循环才开得了 needUpdateContainer；缺行时退回原流程。
            skippingStepIds.all { containerTaskById.containsKey(it) } &&
            userSteps.none { userStepWillRun(context, stage, container, it, containerTaskById) } &&
            noBrokenTaskLeft(containerTaskById.values, skippingStepIds)

        containerElements.forEach nextElement@{ atomElement ->
            modelCheckPlugin.checkElementTimeoutVar(container, atomElement, contextMap = context.variables)
            taskSeq++ // 跳过的也要+1，Seq不需要连续性
            // 计算启动构建机的插件任务的序号
            if (startVMTaskSeq < 0) {
                startVMTaskSeq = calculateStartVMTaskSeq(taskSeq, container, atomElement)
                if (startVMTaskSeq > 0) {
                    taskSeq++ // 当前插件任务的执行序号往后移动一位，留给构建机启动插件任务
                }
            }

            val status = atomElement.initStatus(
                rerun = context.needRerunTask(stage = stage, container = container)
            )
            if (status.isFinish()) {
                logger.info("[${context.buildId}|${atomElement.id}] status=$status")
                atomElement.status = status.name
                if (newBuildFlag && ElementUtils.getTaskAddFlag(
                        element = atomElement,
                        stageEnableFlag = stage.stageEnabled(),
                        containerEnableFlag = container.containerEnabled(),
                        originMatrixContainerFlag = container.matrixGroupFlag == true
                    )
                ) {
                    taskBuildRecords.add(
                        BuildRecordTask(
                            projectId = context.projectId, pipelineId = context.pipelineId,
                            buildId = context.buildId, stageId = stage.id!!, containerId = container.id!!,
                            taskId = atomElement.id!!, classType = atomElement.getClassType(),
                            atomCode = atomElement.getAtomCode(), executeCount = context.executeCount,
                            resourceVersion = context.resourceVersion, taskSeq = taskSeq, status = status.name,
                            taskVar = atomElement.initTaskVar(), timestamps = mapOf(),
                            elementPostInfo = atomElement.additionalOptions?.elementPostInfo?.takeIf { info ->
                                info.parentElementId != atomElement.id
                            }
                        )
                    )
                }
                return@nextElement
            }

            // 全新构建，其中构建矩阵不需要添加待执行插件
            if (newBuildFlag) {
                if (container.matrixGroupFlag != true) {
                    context.taskCount++
                    val buildTask = genBuildTaskToList(
                        projectId = context.projectId,
                        pipelineId = context.pipelineId,
                        buildId = context.buildId,
                        userId = context.userId,
                        stage = stage,
                        container = container,
                        taskSeq = taskSeq,
                        atomElement = atomElement,
                        status = status,
                        executeCount = context.executeCount,
                        postParentIdMap = emptyMap()
                    )
                    buildTaskList.add(buildTask)
                }
                needUpdateContainer = true
            } else {
                // 如果是失败的插件重试，并且当前插件不是要重试或跳过的插件，则检查其之前的状态，如果已经执行过，则跳过（取消状态除外）
                if (context.needSkipTaskWhenRetry(stage, container, atomElement.id)) {
                    val target = findLastTimeBuildTask(
                        lastTimeBuildTasks = lastTimeBuildTasks,
                        container = container,
                        retryStartTaskId = atomElement.id!!
                    )
                    // 插件任务在历史中找不到，则跳过当前插件
                    // 如果插件任务之前已经是完成状态，则跳过当前插件
                    // 如果是取消状态的，则不能跳过，取消状态属于要重试再次执行的状态（比如重试的是checkout插件，其post-action如是取消)
                    try {
                        if (target == null || (target.status.isSuccess() || target.status.isFailure())) {
                            return@nextElement
                        }
                    } catch (ignored: Exception) { // 如果存在异常的ordinal
                        logger.error("[${context.buildId}]|BAD_B_STATUS|${target?.taskId}|${target?.status}|$ignored")
                        return@nextElement
                    }
                }

                // Rebuild/Stage-Retry/Fail-Task-Retry  重跑/Stage重试/失败的插件重试
                // #13577 本 Job 已确定不再启动，它名下的插件（含 post）一个都不会跑，统一按跳过处理。
                // 否则 post 元素在本轮遍历里会被重新置为排队，盖掉前面按 post 关系打上的 SKIP。
                val skipWhenFailed = closeWithoutStart || context.inSkipStage(stage, atomElement)
                val buildStatus = if (skipWhenFailed) BuildStatus.SKIP else null
                val recordStatus = if (skipWhenFailed) BuildStatus.SKIP.name else null
                val taskRecord = retryDetailModelStatus(
                    lastTimeBuildTasks = lastTimeBuildTasks,
                    container = container,
                    retryStartTaskId = atomElement.id!!,
                    executeCount = context.executeCount,
                    atomElement = atomElement, // #4245 将失败跳过的插件置为跳过
                    initialStatus = buildStatus
                )

                if (taskRecord != null) {
                    if (updateExistsTask.find { it.taskId == taskRecord.taskId } == null) {
                        updateExistsTask.add(taskRecord)
                    }
                    // 新插件重试需要判断其是否有post操作,如果有那么post操作也需要重试
                    if (atomElement is MarketBuildAtomElement || atomElement is MarketBuildLessAtomElement) {
                        val pair = findPostTask(lastTimeBuildTasks, atomElement, containerElements)
                        // 整体重试时，如果update列表已经包含post插件则不反复插入
                        if (pair != null && updateExistsTask.find { it.taskId == pair.first.taskId } == null) {
                            setRetryBuildTask(
                                target = pair.first,
                                executeCount = context.executeCount,
                                atomElement = pair.second,
                                // 本次不再启动 Job 时，收尾步骤不能留在排队，否则引擎仍会去拉起容器
                                initialStatus = if (closeWithoutStart) BuildStatus.SKIP else null
                            )
                            updateExistsTask.add(pair.first)
                        }
                    }
                    // #8955 针对被跳过或重试插件单独保留原状态
                    // #13577 手动失败跳过不写本次执行记录。详情按 executeCount 取最新记录，
                    // 缺这一行就回落到上一次的失败结果。运行态已是 SKIP 且有结束时间，后面的插件继续执行。
                    if (!skipWhenFailed) {
                        taskBuildRecords.add(
                            BuildRecordTask(
                                projectId = context.projectId, pipelineId = context.pipelineId,
                                buildId = context.buildId, stageId = taskRecord.stageId,
                                containerId = taskRecord.containerId, taskSeq = taskRecord.taskSeq,
                                taskId = taskRecord.taskId, classType = taskRecord.taskType,
                                atomCode = taskRecord.atomCode ?: taskRecord.taskAtom, timestamps = mapOf(),
                                executeCount = taskRecord.executeCount ?: 1,
                                taskVar = atomElement.initTaskVar(),
                                status = recordStatus, resourceVersion = context.resourceVersion,
                                elementPostInfo = taskRecord.additionalOptions?.elementPostInfo?.takeIf { info ->
                                    info.parentElementId != taskRecord.taskId
                                }
                            )
                        )
                    }
                    needUpdateContainer = true
                }
            }

            // 确认是否要启动构建机/无编译环境
            if (!needStartVM && startVMTaskSeq > 0 && container.matrixGroupFlag != true) {
                needStartVM = true
            }
        }
        container.startVMTaskSeq = startVMTaskSeq
        if (container is VMBuildContainer) {
            context.variables[NODE_OS]
                ?.takeIf { it.isNotBlank() && container.baseOS != null }
                ?.let { nodeOs ->
                    container.baseOS = VMBaseOS.valueOf(nodeOs)
                }
        }

        // 构建矩阵永远跟随stage重试，在需要重试的stage中，单独增加重试记录
        // 仅当该矩阵父容器确实需要在本次运行中(重)执行时才处理，避免局部重试时误动前序/无关矩阵：
        //  - 全新构建 newBuildFlag：需要建立矩阵父容器；
        //  - 本stage整体重跑 needRerunTask（全量rebuild / stage重试命中本stage / finally / dependOn跳过后重跑）；
        //  - 显式矩阵局部重试目标 isRetryMatrixGroup（子Job整体/子插件/矩阵批量）；
        //  - 尚未进入完成态的矩阵（后续未执行stage的矩阵、或本次待重试的失败矩阵）。
        // 反之，前序已完成stage的矩阵、以及同stage中其它Job被局部重试时已成功的矩阵（父容器已 isFinish），
        // 一律不重置、不重新分裂——严格遵循“只向后执行、前序stage任何job/task都不执行”的底层设计。
        // （历史BUG：任务级重试时 needSkipWhenStageFailRetry 恒为false，前序矩阵会被误清空子容器并重排导致重新分裂执行。）
        // 模型旗标丢失时仍用 DB 识别矩阵父壳，否则会当成普通成功 Job 直接跳过，子 Job 第 N 次空壳。
        val matrixGroupDbId = resolveMatrixGroupDbId(
            matrixContainer = container,
            lastTimeBuildContainers = lastTimeBuildContainers,
            stageId = stage.id
        )
        val isMatrixParent = container.matrixGroupFlag == true || matrixGroupDbId != null
        val matrixHasRetryableChildren = matrixGroupDbId != null && lastTimeBuildContainers.any { child ->
            child.matrixGroupId == matrixGroupDbId && child.status.isRetryFailedContainerTarget()
        }
        // 目标 Stage 重试时 needRerunTask 已为 true；显式矩阵局部重试 / 未完成矩阵照旧。
        // 额外：父壳已终态但仍有可重试子 Job 时必须进入，避免上游漏判后直接空跑。
        val needProcessMatrixRetry = newBuildFlag ||
            context.needRerunTask(stage = stage, container = container) ||
            context.isRetryMatrixGroup(container) ||
            !BuildStatus.parse(container.status).isFinish() ||
            (context.retryFailedContainer && matrixHasRetryableChildren)
        if (isMatrixParent &&
            !context.needSkipWhenStageFailRetry(stage = stage) &&
            needProcessMatrixRetry
        ) {
            // 矩阵局部重试（保留分裂结果，只重跑目标/非成功子Job，不整组重新分裂）触发条件：
            //  1) 显式矩阵局部重试（子Job整体/子插件/矩阵批量按钮）：isRetryMatrixGroup
            //  2) Stage级“仅重试失败Job”(retryFailedContainer=true)：矩阵父容器按
            //     isRetryFailedContainerTarget 批量局部重试，与普通 Job 口径一致，避免整组重新分裂。
            // prepareMatrixGroupRetry 命中并成功重置目标子容器时返回true；若子容器已被清空或无可重试目标，
            // 则返回false回退到原整组重新分裂逻辑（保持全量重试/存量行为不变）。
            val partialRetried = (context.isRetryMatrixGroup(container) || context.retryFailedContainer) &&
                prepareMatrixGroupRetry(
                    context = context,
                    matrixContainer = container,
                    lastTimeBuildContainers = lastTimeBuildContainers,
                    stageId = stage.id
                )
            if (partialRetried) {
                // 让父矩阵容器重新进入排队（走下方 needUpdateContainer 分支重置状态），并保留 groupContainers
                matrixKeptPartial = true
                needUpdateContainer = true
            } else if (matrixGroupDbId != null) {
                container.retryFreshMatrixOption()
                cleanContainersInMatrixGroup(
                    transactionContext = dslContext,
                    projectId = context.projectId,
                    pipelineId = context.pipelineId,
                    buildId = context.buildId,
                    matrixGroupId = matrixGroupDbId
                )
                // 去掉要重试的矩阵内部数据
                updateExistsTask.removeIf { it.containerId == container.id || it.containerId == matrixGroupDbId }
                updateExistsContainer.removeIf {
                    it.first.matrixGroupId == matrixGroupDbId || it.first.containerId == matrixGroupDbId
                }
                needUpdateContainer = true
            } else {
                // 识别到矩阵父壳，但组键仍解析失败：绝不能空跑。
                // 否则父壳保持 SUCCEED，Stage pickJob 不再下发，整 Stage 被当成成功进入下一阶段。
                logger.warn(
                    "[${context.buildId}]|MATRIX_RETRY_NO_GROUP_ID|j(${container.id})|" +
                        "containerId=${container.containerId}|hashId=${container.containerHashId}|" +
                        "jobId=${container.jobId}|flag=${container.matrixGroupFlag}"
                )
                needUpdateContainer = true
            }
        }

        // #13577 本次没有插件会真正执行，不再准备构建机
        if (closeWithoutStart) {
            needStartVM = false
        }
        // 填入: 构建机或无编译环境的环境处理，需要启动和结束构建机/环境的插件任务
        if (needStartVM) {
            supplyVMTask(
                projectId = context.projectId,
                pipelineId = context.pipelineId,
                buildId = context.buildId,
                userId = context.userId,
                stage = stage,
                container = container,
                containerSeq = context.containerSeq,
                startVMTaskSeq = startVMTaskSeq,
                lastTimeBuildTasks = lastTimeBuildTasks,
                updateExistsTask = updateExistsTask,
                buildTaskList = buildTaskList,
                executeCount = context.executeCount
            )
        }
        logger.info(
            "prepareBuildContainerTasks|buildId=${context.buildId}|containerId=${container.id}|" +
                "matrixGroupFlag=${container.matrixGroupFlag}|needUpdateContainer=$needUpdateContainer|" +
                "needStartVM=$needStartVM|startVMTaskSeq=$startVMTaskSeq|"
        )
        if (needUpdateContainer) {
            container.resetBuildOption(context.executeCount)
            if (closeWithoutStart) {
                // resetBuildOption 会把状态清成空。这里改回成功：Stage 只调度未结束的 Job，成功态不会再启动。
                container.status = BuildStatus.SUCCEED.name
            }
            if (lastTimeBuildContainers.isNotEmpty()) {
                run findHistoryContainer@{
                    // 矩阵父壳：模型 id / containerId / hashId 与 DB containerId 可能不一致，
                    // 只比 container.id 会漏更新，父壳继续 SUCCEED → Stage 不再下发。
                    val parentMatchIds = listOfNotNull(
                        container.id?.takeIf { it.isNotBlank() },
                        container.containerId?.takeIf { it.isNotBlank() },
                        matrixGroupDbId?.takeIf { it.isNotBlank() }
                    ).toSet()
                    val parentHashId = container.containerHashId?.takeIf { it.isNotBlank() }
                    lastTimeBuildContainers.forEach { dbRecord ->
                        val idHit = dbRecord.containerId in parentMatchIds
                        val hashHit = !parentHashId.isNullOrBlank() &&
                            !dbRecord.containerHashId.isNullOrBlank() &&
                            dbRecord.containerHashId == parentHashId
                        if (idHit || hashHit) { // #958 在Element.initStatus 位置确认重试插件
                            dbRecord.run {
                                if (closeWithoutStart) {
                                    // 保留开始时间，只补结束时间。Job 耗时停在失败那一次，不会再叠一段开机时间。
                                    val now = LocalDateTime.now()
                                    status = BuildStatus.SUCCEED
                                    if (startTime == null) {
                                        startTime = now
                                    }
                                    if (endTime == null) {
                                        endTime = now
                                    }
                                } else {
                                    status = BuildStatus.QUEUE
                                    // 矩阵父容器在局部重试里只是续上。其余按 Stage/Job 是否整体重跑决定
                                    val refreshStart = if (matrixKeptPartial) {
                                        false
                                    } else {
                                        context.refreshContainerRuntime(stage, container)
                                    }
                                    if (refreshStart) {
                                        startTime = null
                                    }
                                    endTime = null
                                }
                                executeCount = context.executeCount
                                /*重试时重置构建机互斥组名称，以便变量更改时能生效*/
                                controlOption.agentReuseMutex?.runtimeAgentOrEnvId = null
                                /*重试时重置互斥组名称，以便变量更改时能生效*/
                                controlOption.mutexGroup?.runtimeMutexGroup = null
                                updateExistsContainer.add(Pair(this, container))
                            }
                            return@findHistoryContainer
                        }
                    }
                }
                // 矩阵父壳只要本次需要更新，就必须进 updateExistsContainer 且为 QUEUE。
                // 不能只依赖 matrixKeptPartial：整组重分裂 / 模型 id 对不上时同样会漏更新，
                // Stage 看到父壳仍是 SUCCEED 就直接进下一 Stage（线上：prepare 了 j6 却无 STAGE_CONTAINER_SEND）。
                if (isMatrixParent && !closeWithoutStart && !matrixGroupDbId.isNullOrBlank()) {
                    val parentInUpdate = updateExistsContainer.firstOrNull {
                        it.first.containerId == matrixGroupDbId
                    }
                    if (parentInUpdate == null) {
                        lastTimeBuildContainers.firstOrNull { it.containerId == matrixGroupDbId }?.let { dbRecord ->
                            dbRecord.status = BuildStatus.QUEUE
                            dbRecord.endTime = null
                            dbRecord.executeCount = context.executeCount
                            dbRecord.controlOption.agentReuseMutex?.runtimeAgentOrEnvId = null
                            dbRecord.controlOption.mutexGroup?.runtimeMutexGroup = null
                            updateExistsContainer.add(Pair(dbRecord, container))
                            logger.warn(
                                "[${context.buildId}]|MATRIX_PARENT_FORCE_QUEUE|" +
                                    "matrix($matrixGroupDbId)|modelId=${container.id}|" +
                                    "keptPartial=$matrixKeptPartial"
                            )
                        }
                    } else if (parentInUpdate.first.status.isFinish() ||
                        !parentInUpdate.first.status.isReadyToRun()
                    ) {
                        val oldStatus = parentInUpdate.first.status
                        parentInUpdate.first.status = BuildStatus.QUEUE
                        parentInUpdate.first.endTime = null
                        parentInUpdate.first.executeCount = context.executeCount
                        logger.warn(
                            "[${context.buildId}]|MATRIX_PARENT_FIX_QUEUE|" +
                                "matrix($matrixGroupDbId)|$oldStatus->QUEUE|modelId=${container.id}"
                        )
                    }
                }
            } else {
                ModelUtils.initContainerOldData(container)
                val controlOption = when (container) {
                    is NormalContainer -> PipelineBuildContainerControlOption(
                        jobControlOption = container.jobControlOption ?: JobControlOption(),
                        matrixControlOption = container.matrixControlOption,
                        inFinallyStage = stage.finally,
                        mutexGroup = container.mutexGroup?.also { s ->
                            s.linkTip = "${context.pipelineId}_Pipeline" +
                                "[${context.variables[PIPELINE_NAME]}]Job[${container.name}]"
                            s.runtimeMutexGroup = null
                        },
                        containPostTaskFlag = container.containPostTaskFlag
                    )

                    is VMBuildContainer -> PipelineBuildContainerControlOption(
                        jobControlOption = container.jobControlOption ?: JobControlOption(),
                        matrixControlOption = container.matrixControlOption,
                        inFinallyStage = stage.finally,
                        mutexGroup = container.mutexGroup?.also { s ->
                            s.linkTip = "${context.pipelineId}_Pipeline" +
                                "[${context.variables[PIPELINE_NAME]}]Job[${container.name}]"
                            s.runtimeMutexGroup = null
                        },
                        containPostTaskFlag = container.containPostTaskFlag
                    )

                    else -> PipelineBuildContainerControlOption(jobControlOption = JobControlOption())
                }
                buildContainers.add(
                    Pair(
                        PipelineBuildContainer(
                            projectId = context.projectId,
                            pipelineId = context.pipelineId,
                            buildId = context.buildId,
                            stageId = stage.id!!,
                            containerId = container.id!!,
                            containerHashId = container.containerHashId ?: "",
                            jobId = container.jobId,
                            containerType = container.getClassType(),
                            seq = context.containerSeq,
                            // 重试几乎都会命中上面的历史容器。这里是新建容器的兜底，口径与上面一致。
                            status = if (closeWithoutStart) BuildStatus.SUCCEED else BuildStatus.QUEUE,
                            startTime = if (closeWithoutStart) LocalDateTime.now() else null,
                            endTime = if (closeWithoutStart) LocalDateTime.now() else null,
                            controlOption = controlOption,
                            containPostTaskFlag = container.containPostTaskFlag,
                            matrixGroupFlag = container.matrixGroupFlag,
                            matrixGroupId = null
                        ),
                        container
                    )
                )
            }
            context.needUpdateStage = true
        } else if (lastTimeBuildContainers.isEmpty()) {
            // 新的构建需要为跳过的container增加SKIP的状态记录
            containerBuildRecords.add(
                BuildRecordContainer(
                    projectId = context.projectId, pipelineId = context.pipelineId, buildId = context.buildId,
                    resourceVersion = context.resourceVersion, stageId = stage.id!!,
                    containerId = container.id!!, containerType = container.getClassType(),
                    executeCount = context.executeCount, containPostTaskFlag = container.containPostTaskFlag,
                    matrixGroupFlag = container.matrixGroupFlag, matrixGroupId = null, status = BuildStatus.SKIP.name,
                    containerVar = mutableMapOf(), startTime = null, endTime = null, timestamps = mapOf()
                )
            )
        }
    }

    fun findLastTimeBuildTask(
        lastTimeBuildTasks: Collection<PipelineBuildTask>,
        container: Container,
        retryStartTaskId: String?
    ): PipelineBuildTask? {
        var target: PipelineBuildTask? = null
        run findOutRetryTask@{
            lastTimeBuildTasks.forEach {
                if (it.containerId == container.id && retryStartTaskId == it.taskId) {
                    target = it
                    logger.info("[${it.buildId}|found|j(${container.id})|${container.name}|retryId=$retryStartTaskId")
                    return@findOutRetryTask
                }
            }
        }
        return target
    }

    private fun supplyVMTask(
        projectId: String,
        pipelineId: String,
        buildId: String,
        userId: String,
        stage: Stage,
        container: Container,
        containerSeq: Int,
        startVMTaskSeq: Int,
        lastTimeBuildTasks: Collection<PipelineBuildTask>,
        updateExistsTask: MutableList<PipelineBuildTask>,
        buildTaskList: MutableList<PipelineBuildTask>,
        executeCount: Int
    ) {
        if (startVMTaskSeq <= 0) {
            return
        }

        if (lastTimeBuildTasks.isEmpty()) {
            buildTaskList.add(
                vmOperatorTaskGenerator.makeStartVMContainerTask(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId,
                    stageId = stage.id!!,
                    container = container,
                    taskSeq = startVMTaskSeq,
                    userId = userId,
                    executeCount = executeCount
                )
            )
            buildTaskList.addAll(
                vmOperatorTaskGenerator.makeShutdownVMContainerTasks(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId,
                    stageId = stage.id!!,
                    container = container,
                    containerSeq = containerSeq,
                    taskSeq = startVMTaskSeq,
                    userId = userId,
                    executeCount = executeCount
                )
            )
        } else {
            val startTaskVMId = VMUtils.genStartVMTaskId(container.id!!)
            var taskRecord = retryDetailModelStatus(
                lastTimeBuildTasks = lastTimeBuildTasks,
                container = container,
                executeCount = executeCount,
                retryStartTaskId = startTaskVMId
            )
            if (taskRecord != null) {
                updateExistsTask.add(taskRecord)
            } else {
                logger.info("[$buildId]|RETRY| not found $startTaskVMId(${container.name})")
            }

            val endPointTaskId = VMUtils.genEndPointTaskId(
                VMUtils.genVMTaskSeq(containerSeq, taskSeq = startVMTaskSeq - 1)
            )
            taskRecord = retryDetailModelStatus(
                lastTimeBuildTasks = lastTimeBuildTasks,
                container = container,
                executeCount = executeCount,
                retryStartTaskId = endPointTaskId
            )
            if (taskRecord != null) {
                updateExistsTask.add(taskRecord)
                val stopVmTaskId = VMUtils.genStopVMTaskId(VMUtils.genVMTaskSeq(containerSeq, taskSeq = startVMTaskSeq))
                taskRecord = retryDetailModelStatus(
                    lastTimeBuildTasks = lastTimeBuildTasks,
                    container = container,
                    executeCount = executeCount,
                    retryStartTaskId = stopVmTaskId
                )
                if (taskRecord != null) {
                    updateExistsTask.add(taskRecord)
                } else {
                    logger.warn("[$buildId]|RETRY| not found $stopVmTaskId(${container.name})")
                }
            } else {
                logger.info("[$buildId]|RETRY| not found $endPointTaskId(${container.name})")
            }
        }
    }

    /**
     * 刷新要重试的任务，如果任务是在当前容器，需要将当前容器的状态一并刷新
     * @param lastTimeBuildTasks 之前重试任务记录列表
     * @param container 当前任务所在构建容器
     * @param retryStartTaskId 要重试的任务i
     * @param atomElement 需要重置状态的任务原子Element，可以为空。
     * @param initialStatus 插件在重试时的初始状态，默认是QUEUE，也可以指定
     */
    private fun retryDetailModelStatus(
        lastTimeBuildTasks: Collection<PipelineBuildTask>,
        container: Container,
        retryStartTaskId: String,
        executeCount: Int,
        atomElement: Element? = null,
        initialStatus: BuildStatus? = null
    ): PipelineBuildTask? {
        val target: PipelineBuildTask? = findLastTimeBuildTask(
            lastTimeBuildTasks = lastTimeBuildTasks,
            container = container,
            retryStartTaskId = retryStartTaskId
        )

        if (target != null) {
            setRetryBuildTask(
                target = target,
                executeCount = executeCount,
                atomElement = atomElement,
                initialStatus = initialStatus
            )
        }
        return target
    }

    private fun setRetryBuildTask(
        target: PipelineBuildTask,
        executeCount: Int,
        atomElement: Element?,
        initialStatus: BuildStatus? = null
    ) {
        val skipping = initialStatus == BuildStatus.SKIP
        // 换机标记只对原执行轮次有效，重试开机时不能带入新一轮。
        if (target.taskAtom == VmOperateTaskGenerator.START_VM_TASK_ATOM) {
            target.taskParams.remove("RETRY_THIRD_AGENT_ENV")
        }
        target.executeCount = executeCount
        target.status = initialStatus ?: BuildStatus.QUEUE // 如未指定状态，则默认进入排队状态
        if (!skipping) { // 排队要准备执行，要清除掉上次失败状态
            target.startTime = null
            target.endTime = null
            target.errorMsg = null
            target.errorCode = null
            target.errorType = null
        } else if (target.endTime == null) {
            // StartActionTaskContainerCmd 只处理 endTime 为空的 SKIP。补上结束时间后，引擎直接走过这一步，
            // 后面的插件继续执行。原始错误和开始时间保留在运行态上，不改成“未执行”。
            target.endTime = LocalDateTime.now()
        }
        if (atomElement != null) { // 将原子状态重置
            if (!skipping) { // 未指定跳过的，将重新运行
                atomElement.status = null
                atomElement.elapsed = null
                atomElement.startEpoch = null
                atomElement.errorMsg = null
                atomElement.errorCode = null
                atomElement.errorType = null
                atomElement.timeCost = null
            } else {
                // 失败跳过只关掉重试/跳过按钮。步骤展示仍用上一次失败记录，不改成“未执行的跳过”
                atomElement.additionalOptions =
                    atomElement.additionalOptions?.copy(manualSkip = false, manualRetry = false)
            }
            atomElement.executeCount = executeCount
            atomElement.canRetry = false
            val originVersion = JsonUtil.toMutableMap(target.taskParams)["version"] as String
            if (originVersion.contains("*")) {
                atomElement.version = originVersion
            }
            target.taskParams = atomElement.genTaskParams() // 更新参数
        }
    }

    /**
     * 本次重试这个用户步骤会不会真的被排队执行。
     * 分支与 [prepareBuildContainerTasks] 准备循环里的提前 return 一一对应：
     * 本次失败跳过的会被置成 SKIP；初始状态已结束的走不到重置；
     * [StartBuildContext.needSkipTaskWhenRetry] 为真且历史已成功或已失败的保留原状态；
     * 其余（含未执行、已取消）都会被重置为排队。
     */
    private fun userStepWillRun(
        context: StartBuildContext,
        stage: Stage,
        container: Container,
        element: Element,
        containerTaskById: Map<String, PipelineBuildTask>
    ): Boolean {
        if (context.inSkipStage(stage, element)) {
            return false
        }
        if (element.initStatus(
                rerun = context.needRerunTask(stage = stage, container = container)
            ).isFinish()
        ) {
            return false
        }
        if (!context.needSkipTaskWhenRetry(stage, container, element.id)) {
            return true
        }
        val target = element.id?.let { containerTaskById[it] }
        return try {
            !(target == null || target.status.isSuccess() || target.status.isFailure())
        } catch (ignored: Exception) { // 状态值异常时准备循环也会跳过它
            logger.warn("[${context.buildId}]|CLOSE_CHECK_BAD_STATUS|${element.id}|$ignored")
            false
        }
    }

    /**
     * 收口时除被跳过的步骤外，其它任务都带着上一次的状态原样留下，
     * 里面若还有失败或取消（开关机失败、开了失败继续的前置步骤、仍失败的收尾步骤），
     * 把 Job 记成成功就会把这些失败藏掉，因此不能收口。未执行不算问题：本来就没跑过。
     */
    private fun noBrokenTaskLeft(
        containerTasks: Collection<PipelineBuildTask>,
        skippingTaskIds: Set<String>
    ): Boolean {
        return containerTasks.none { task ->
            !skippingTaskIds.contains(task.taskId) && taskBrokenForClose(task)
        }
    }

    /**
     * 收口时这个任务会不会把一个没解决的失败留在 Job 里。状态值异常时按会留下处理。
     */
    private fun taskBrokenForClose(task: PipelineBuildTask): Boolean {
        return try {
            task.status.isFailure() || task.status.isCancel()
        } catch (ignored: Exception) {
            true
        }
    }

    /**
     * 构建机复用链上的 Job 仍走原来的启动流程，避免复用方拿不到机器。
     *
     * 不能只看 dispatchType：reusedInfo 要等所有 Job 准备完、AgentReuseMutexTree.rewriteModel 才回写，
     * 而且被复用的那一端自身的 agentType 就是普通的 ID/ENV，从它身上看不出有人在复用它。
     * 所以以 [StartBuildContext.agentReuseJobIds] 为准，它在遍历编排前就从复用方反查出了两端的 jobId。
     */
    private fun tiedToAgentReuse(context: StartBuildContext, container: Container): Boolean {
        val dispatch = (container as? VMBuildContainer)?.dispatchType as? ThirdPartyAgentDispatch ?: return false
        if (dispatch.hasReuseMutex()) return true
        return container.jobId?.let { context.agentReuseJobIds.contains(it) } == true
    }

    private fun findPostTask(
        lastTimeBuildTaskRecords: Collection<PipelineBuildTask>,
        atomElement: Element,
        containerElements: List<Element>
    ): Pair<PipelineBuildTask, Element>? {
        lastTimeBuildTaskRecords.forEach { buildTaskRecord ->
            val additionalOptions = buildTaskRecord.additionalOptions
            if (additionalOptions != null) {
                val elementPostInfo = additionalOptions.elementPostInfo
                if (elementPostInfo != null && elementPostInfo.parentElementId == atomElement.id) {
                    containerElements.forEach { element ->
                        if (element.id == buildTaskRecord.taskId) {
                            return buildTaskRecord to element
                        }
                    }
                }
            }
        }
        return null
    }

    private fun calculateStartVMTaskSeq(taskSeq: Int, container: Container, atomElement: Element): Int {
        // 在当前位置插入启动构建机
        if (container is VMBuildContainer) {
            return taskSeq
        }
        // 如果是无编译环境，检查是否存在研发商店上架类插件，需要启动无编译环境机器
        if (container is NormalContainer) {
            if (atomElement is MarketBuildAtomElement || atomElement is MarketBuildLessAtomElement) {
                return taskSeq
            }
        }
        return -1
    }

    private fun genBuildTaskToList(
        projectId: String,
        pipelineId: String,
        buildId: String,
        userId: String,
        stage: Stage,
        container: Container,
        taskSeq: Int,
        atomElement: Element,
        status: BuildStatus,
        executeCount: Int,
        postParentIdMap: Map<String, String>
    ) = PipelineBuildTask(
        projectId = projectId,
        pipelineId = pipelineId,
        buildId = buildId,
        stageId = stage.id!!,
        containerId = container.id!!,
        containerHashId = container.containerHashId ?: "",
        containerType = container.getClassType(),
        taskSeq = taskSeq,
        taskId = atomElement.id!!,
        taskName = atomElement.name.coerceAtMaxLength(ELEMENT_NAME_MAX_LENGTH),
        taskType = atomElement.getClassType(),
        taskAtom = atomElement.getTaskAtom(),
        status = status,
        taskParams = atomElement.genTaskParams(),
        // 由于遍历时对内部属性有修改，需要复制一个新对象赋值
        additionalOptions = postParentIdMap[atomElement.id]?.let { self ->
            atomElement.additionalOptions?.copy(
                elementPostInfo = atomElement.additionalOptions?.elementPostInfo?.copy(
                    parentElementId = self
                )
            )
        } ?: atomElement.additionalOptions,
        executeCount = executeCount,
        starter = userId,
        approver = null,
        subProjectId = null,
        subBuildId = null,
        atomCode = atomElement.getAtomCode(),
        stepId = atomElement.stepId,
        jobId = container.jobId
    )

    fun setUpTriggerContainer(
        stage: Stage,
        container: TriggerContainer,
        context: StartBuildContext,
        stageBuildRecords: MutableList<BuildRecordStage>,
        containerBuildRecords: MutableList<BuildRecordContainer>,
        taskBuildRecords: MutableList<BuildRecordTask>
    ) {
        // #4518 Model中的container.containerId转移至container.containerHashId，进行新字段值补充
        container.containerHashId = container.containerHashId ?: container.containerId
        container.containerId = container.id

        val buildNoObj = container.buildNo
        if (buildNoObj != null && context.actionType == ActionType.START) {
            context.buildNoType = buildNoObj.buildNoType
            var needUpdateBuildNoRecord = false
            var needAddCurrentBuildNo = false
            if (context.buildNoType == BuildNoType.CONSISTENT) {
                // 只有用户勾选中"锁定构建号"这种类型才允许指定构建号
                needUpdateBuildNoRecord = context.currentBuildNo != null
            } else if (context.buildNoType == BuildNoType.EVERY_BUILD_INCREMENT) {
                needAddCurrentBuildNo = true
                needUpdateBuildNoRecord = true
            }

            if (needAddCurrentBuildNo || needUpdateBuildNoRecord || context.currentBuildNo == null) {
                PipelineBuildNoLock(redisOperation = redisOperation, pipelineId = context.pipelineId).use { lock ->
                    context.watcher.start("${stage.id}.currentBuildNo_lock")
                    lock.lock()
                    context.watcher.stop()
                    if (context.currentBuildNo == null) { // 兼容buildNo为空的情况

                        context.currentBuildNo = pipelineBuildSummaryDao.getBuildNo(
                            dslContext = dslContext,
                            projectId = context.projectId,
                            pipelineId = context.pipelineId,
                            debug = context.debug
                        ) ?: let {
                            if (needAddCurrentBuildNo) {
                                0
                            } else {
                                buildNoObj.buildNo
                            }
                        }
                    }

                    if (needAddCurrentBuildNo) { // buildNo根据数据库的记录值每次新增1
                        context.currentBuildNo = context.currentBuildNo!! + 1
                    }

                    if (needUpdateBuildNoRecord) {
                        pipelineBuildSummaryDao.updateBuildNo(
                            dslContext = dslContext,
                            projectId = context.projectId,
                            pipelineId = context.pipelineId,
                            buildNo = context.currentBuildNo!!,
                            debug = context.debug
                        )
                    }
                }

                if (context.buildNoType != BuildNoType.SUCCESS_BUILD_INCREMENT) { // 成功才+1的构建只在真正启动时赋值,配合排队
                    val buildParameters = BuildParameters(BUILD_NO, value = context.currentBuildNo!!, readOnly = true)
                    context.pipelineParamMap[BUILD_NO] = buildParameters
                    context.buildParameters.add(buildParameters)
                }
            }
        }

        container.name = ContainerUtils.getQueuingWaitName(container.name, context.startBuildStatus)
        container.status = BuildStatus.RUNNING.name
        container.executeCount = context.executeCount

        // TODO #7983 后续全换到record时保持同步刷新
//        stageBuildRecords.add(
//            BuildRecordStage(
//                buildId = context.buildId, projectId = context.projectId, pipelineId = context.pipelineId,
//                resourceVersion = resourceVersion, stageId = stage.id!!, status = BuildStatus.RUNNING.name,
//                executeCount = context.executeCount, stageSeq = 0, stageVar = mutableMapOf(), timestamps = mapOf()
//            )
//        )
//        containerBuildRecords.add(
//            BuildRecordContainer(
//                buildId = context.buildId, projectId = context.projectId, pipelineId = context.pipelineId,
//                resourceVersion = resourceVersion, stageId = stage.id!!, containerId = container.containerId!!,
//                executeCount = context.executeCount, matrixGroupFlag = null, matrixGroupId = null,
//                containerType = container.getClassType(), status = BuildStatus.RUNNING.name, timestamps = mapOf(),
//                containerVar = mutableMapOf(
//                    // 名字刷新成非队列中
//                    Container::name.name to container.name,
//                    Container::startEpoch.name to System.currentTimeMillis()
//                )
//            )
//        )
        container.elements.forEachIndexed { index, atomElement ->
            if (context.firstTaskId.isBlank() && atomElement.elementEnabled()) {
                context.firstTaskId = atomElement.findFirstTaskIdByStartType(context.startType)
            }

            if (context.firstTaskId.isNotBlank() && context.firstTaskId == atomElement.id) {
                atomElement.status = BuildStatus.SUCCEED.name
                atomElement.executeCount = context.executeCount
//                taskBuildRecords.add(
//                    BuildRecordTask(
//                        buildId = context.buildId, projectId = context.projectId,
//                        pipelineId = context.pipelineId, resourceVersion = resourceVersion,
//                        stageId = stage.id!!, containerId = container.containerId!!,
//                        taskId = atomElement.id!!, taskSeq = index + 1,
//                        executeCount = context.executeCount, taskVar = mutableMapOf(),
//                        classType = atomElement.getClassType(), atomCode = atomElement.getAtomCode(),
//                        status = BuildStatus.SUCCEED.name, timestamps = mapOf(), originClassType = null
//                    )
//                )
                buildLogPrinter.addLine(
                    buildId = context.buildId,
                    message = "${I18nUtil.getCodeLanMessage(BK_TRIGGER_USER)}: ${context.triggerUser}," +
                            " ${I18nUtil.getCodeLanMessage(BK_START_USER)}: ${context.userId}",
                    tag = context.firstTaskId,
                    containerHashId = container.id,
                    executeCount = context.executeCount,
                    jobId = container.jobId,
                    stepId = atomElement.stepId,
                    projectId = context.projectId,
                    pipelineId = context.pipelineId
                )
                return
            }
        }
    }
}
