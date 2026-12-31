/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the Software), to deal in the Software without restriction, including without limitation the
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

package com.tencent.devops.common.pipeline.utils

import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.container.Container
import com.tencent.devops.common.pipeline.container.MutexGroup
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.VMBuildContainer
import com.tencent.devops.common.pipeline.enums.BuildEndCategory
import com.tencent.devops.common.pipeline.enums.BuildEndType
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.pojo.EndPosition
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.element.agent.ManualReviewUserTaskElement

/**
 * 从编排模型收集终态位置。取消链路拍下的是当时的中间态（如 PAUSE），
 * 构建真正结束后要以插件当前终态（FAILED / REVIEW_ABORT / CANCELED 等）为准。
 *
 * 词条常量与 process 模块 [ProcessMessageCode] 保持同值，供读取侧直接国际化。
 */
object BuildEndPositionCollector {

    const val REASON_PAUSE_TERMINATED = "bkBuildEndFailPauseTerminated"
    const val REASON_PLUGIN_FAIL = "bkBuildEndFailPlugin"
    const val REASON_MUTEX_QUEUE_DISABLED = "bkBuildEndFailMutexQueueDisabled"
    const val REASON_MUTEX_QUEUE = "bkBuildEndFailMutexQueue"
    const val REASON_JOB_ABORTED = "bkBuildEndFailJobAborted"
    const val REASON_JOB_EXEC_TIMEOUT = "bkBuildCancelSystemJobExecTimeout"

    /** 卡片展示用原因上限：脚本错误原文可能数千字，铺在位置列表里会把整张卡片撑开 */
    const val REASON_DISPLAY_MAX = 200
    const val ERROR_MSG_MAX = 512
    const val POSITION_MAX_SIZE = 50

    private val WHITESPACE = Regex("\\s+")

    /**
     * 压缩空白并截断，供卡片 [EndPosition.reason] 展示。
     * 完整错误仍可走日志，不要把脚本堆到终态卡片上。
     */
    fun toDisplayReason(raw: String?, maxLength: Int = REASON_DISPLAY_MAX): String? {
        val normalized = raw?.replace(WHITESPACE, " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (normalized.length <= maxLength) return normalized
        return normalized.take(maxLength) + "..."
    }

    /**
     * 脚本上报的错误信息按换行保留前几行，供结论条展示。
     * 错误列表仍使用完整 errorMsg。
     */
    fun toLineLimitedReason(
        raw: String?,
        maxLines: Int = 2,
        maxLength: Int = REASON_DISPLAY_MAX
    ): String? {
        val text = raw?.replace("\r\n", "\n")?.replace('\r', '\n')?.trimEnd()
            ?.takeIf { it.isNotEmpty() } ?: return null
        val clipped = text.split('\n').take(maxLines).joinToString("\n").trimEnd()
        if (clipped.length <= maxLength) return clipped
        return clipped.take(maxLength) + "..."
    }

    /**
     * 失败/超时类位置：失败插件、审核驳回、执行前暂停被终止、Job 超时插件，
     * 以及没有任何插件错误的互斥组 / Job 超时容器。
     *
     * 矩阵已分裂时位置只落到子 Job；尚未分裂时保留父 Job，避免卡片空白。
     */
    fun collectFailPositions(model: Model): List<EndPosition> {
        return dropMatrixGroupShells(model, traverseModel(model) { ctx -> collectFailFromContainer(ctx) })
    }

    /**
     * 从单个容器采集失败/超时类**插件级**位置（不含 Job 级兜底）。
     * 供写路径在已有 Model 位置索引时复用，避免再整棵遍历一遍编排。
     *
     * 矩阵父壳若已分裂，调用方应跳过本容器；本方法不感知兄弟子 Job。
     */
    fun collectFailPluginPositions(
        stageIndex: Int,
        stageName: String,
        stageId: String,
        container: Container,
        containerSeq: Int,
        matrixFlag: Boolean = false,
        matrixOrdinal: Int? = null
    ): List<EndPosition> {
        val positions = mutableListOf<EndPosition>()
        val walk = ContainerWalk(
            positions = positions,
            stageIndex = stageIndex,
            stageName = stageName,
            stageId = stageId,
            container = container,
            containerSeq = containerSeq,
            matrixFlag = matrixFlag,
            matrixOrdinal = matrixOrdinal
        )
        val containerId = walk.containerId() ?: return emptyList()
        val jobPath = walk.jobPath()
        container.elements.forEachIndexed { elementIndex, element ->
            if (isControlElement(element)) return@forEachIndexed
            val classified = classifyFailPlugin(element, container) ?: return@forEachIndexed
            positions.add(
                pluginPosition(
                    walk = walk,
                    containerId = containerId,
                    jobPath = jobPath,
                    element = element,
                    elementIndex = elementIndex,
                    endType = classified.endType,
                    reason = classified.reason,
                    reasonCode = classified.reasonCode,
                    reasonParams = classified.reasonParams
                )
            )
        }
        return positions
    }

    /**
     * 取消类位置：已被取消/终止/仍停在暂停的用户插件，以及没有可见插件时的 Job 级取消。
     * 未执行（UNEXEC）的后续步骤不进入卡片，避免把整条流水线都列进去。
     *
     * 矩阵已分裂且子 Job 已有位置时去掉父壳；尚未分裂时保留父 Job。
     */
    fun collectCancelPositions(model: Model): List<EndPosition> {
        return dropMatrixGroupShells(model, traverseModel(model) { ctx -> collectCancelFromContainer(ctx) })
    }

    /**
     * 去掉矩阵父容器位置：仅当列表里已经出现该组的子 Job（按模型 childId 命中，不依赖 matrixFlag）时才删父壳。
     * 尚未分裂、或子 Job 还没有任何位置时保留父 Job，避免取消/失败卡片空白。
     */
    fun dropMatrixGroupShells(model: Model, positions: List<EndPosition>): List<EndPosition> {
        if (positions.isEmpty()) return positions
        val present = positions.map { it.containerId }.filter { it.isNotBlank() }.toSet()
        val shells = mutableSetOf<String>()
        model.stages.forEach { stage ->
            stage.containers.forEach { container ->
                if (container.matrixGroupFlag != true) return@forEach
                val childIds = container.fetchGroupContainers().orEmpty().mapNotNull { child ->
                    // 与 resolvedContainerId 一致：优先 id，避免子 Job 残留父壳 containerId 时被当成父壳
                    child.id?.takeIf { it.isNotBlank() } ?: child.containerId?.takeIf { it.isNotBlank() }
                }
                if (childIds.isEmpty() || childIds.none { it in present }) return@forEach
                container.id?.takeIf { it.isNotBlank() }?.let { shells.add(it) }
                container.containerId?.takeIf { it.isNotBlank() }?.let { shells.add(it) }
            }
        }
        if (shells.isEmpty()) return positions
        return positions.filterNot { it.containerId in shells }
    }

    /**
     * 读侧自愈：同 Stage 已有真实 Job/插件位置时，丢掉误降级的 Stage 行。
     * 矩阵子 Job 定位失败时曾把插件错误写成「N stage-X」重复行；质量红线等真 Stage 错误保留。
     */
    fun dropRedundantStageFallbacks(positions: List<EndPosition>): List<EndPosition> {
        if (positions.isEmpty()) return positions
        val stagesWithConcrete = positions
            .filter { it.containerId.isNotBlank() }
            .mapTo(mutableSetOf()) { it.stageId }
        if (stagesWithConcrete.isEmpty()) return positions
        return positions.filterNot { pos ->
            pos.containerId.isBlank() &&
                pos.stageId in stagesWithConcrete &&
                pos.endType != BuildEndType.FAIL_QUALITY &&
                pos.endType?.category != BuildEndCategory.SUCCESS
        }
    }

    /** 读侧统一清洗：修正矩阵子 Job containerId + 去矩阵父壳 + 去误 Stage 降级行 */
    fun sanitizeCardPositions(model: Model, positions: List<EndPosition>): List<EndPosition> {
        return dropRedundantStageFallbacks(
            dropMatrixGroupShells(model, healMatrixChildContainerIds(model, positions))
        )
    }

    /**
     * 读侧自愈：矩阵失败落库时若把子 Job 的 containerId 写成了父壳 seq，
     * 前端按 groupContainers.id 定位会失败。用 taskId / containerHashId 找回子 Job seq。
     */
    fun healMatrixChildContainerIds(model: Model, positions: List<EndPosition>): List<EndPosition> {
        if (positions.isEmpty()) return positions
        val taskToChild = mutableMapOf<String, String>()
        val hashToChild = mutableMapOf<String, String>()
        val shellIds = mutableSetOf<String>()
        model.stages.forEach { stage ->
            stage.containers.forEach { container ->
                if (container.matrixGroupFlag != true) return@forEach
                container.id?.takeIf { it.isNotBlank() }?.let { shellIds.add(it) }
                container.containerId?.takeIf { it.isNotBlank() }?.let { shellIds.add(it) }
                container.fetchGroupContainers().orEmpty().forEach { child ->
                    val childId = resolvedContainerId(child) ?: return@forEach
                    child.containerHashId?.takeIf { it.isNotBlank() }?.let { hashToChild[it] = childId }
                    child.elements.forEach { element ->
                        element.id?.takeIf { it.isNotBlank() }?.let { taskToChild[it] = childId }
                    }
                }
            }
        }
        if (taskToChild.isEmpty() && hashToChild.isEmpty()) return positions
        return positions.map { pos ->
            val healed = pos.taskId?.takeIf { it.isNotBlank() }?.let { taskToChild[it] }
                ?: pos.containerHashId?.takeIf { it.isNotBlank() }?.let { hashToChild[it] }
                ?: return@map pos
            if (pos.containerId == healed) {
                // containerId 已对，但历史 position 仍可能是 1-1.2-1，顺带改成 1-1002-1
                val rewritten = rewriteMatrixPositionCode(pos.position, healed)
                return@map if (rewritten == pos.position) pos
                else pos.copy(position = rewritten, matrixFlag = true)
            }
            val shouldRewrite = pos.containerId in shellIds ||
                (pos.matrixFlag == true && pos.containerId != healed)
            if (!shouldRewrite) return@map pos
            pos.copy(
                containerId = healed,
                matrixFlag = true,
                position = rewriteMatrixPositionCode(pos.position, healed)
            )
        }
    }

    /**
     * 矩阵位置编码中间段改为真实 containerId：`1-1.2-1` / `1-1.2` → `1-1002-1` / `1-1002`。
     * 仅改展示字段，定位仍靠 containerId。
     */
    private fun rewriteMatrixPositionCode(position: String, matrixContainerId: String): String {
        if (matrixContainerId.isBlank()) return position
        val parts = position.split("-", limit = 3)
        if (parts.size < 2) return position
        return if (parts.size == 2) {
            "${parts[0]}-$matrixContainerId"
        } else {
            "${parts[0]}-$matrixContainerId-${parts[2]}"
        }
    }

    /**
     * 失败卡片的构建级子类型。读取兜底用：历史构建现算、取消卡片按失败重写、
     * 失败卡片补了暂停或审核位置之后重算。口径与写入侧汇总一致。
     *
     * FastKill 不能单独当构建级标签。它和其它失败同时出现时必须是 [BuildEndType.FAIL_MULTIPLE]，
     * 否则页面在单一失败类型下把该行画成错误码 2199010。只有 FastKill、没有其它成因时归 [BuildEndType.FAIL_EXEC]。
     * 模型采集本身不会标出 FastKill，这条只在重算已落库位置时生效。
     *
     * Job / 步骤超时只留在位置上。构建级若直接采用 TIMEOUT_JOB / TIMEOUT_STEP，
     * 页面会变成「状态：失败，卡片：超时」。排队超时不走这里。位置自身的 endType 不改。
     */
    fun aggregateFailEndType(positions: List<EndPosition>): BuildEndType {
        val raw = positions.mapNotNull { it.endType }
        val hasFastKill = BuildEndType.FAIL_FAST_KILL in raw
        val causes = raw
            .filter { it != BuildEndType.FAIL_FAST_KILL }
            .map { if (it.category == BuildEndCategory.TIMEOUT) BuildEndType.FAIL_EXEC else it }
            .distinct()
        return when {
            causes.isEmpty() -> BuildEndType.FAIL_EXEC
            hasFastKill -> BuildEndType.FAIL_MULTIPLE
            causes.size == 1 -> causes.first()
            else -> BuildEndType.FAIL_MULTIPLE
        }
    }

    private data class ContainerWalk(
        val positions: MutableList<EndPosition>,
        val stageIndex: Int,
        val stageName: String,
        val stageId: String,
        val container: Container,
        val containerSeq: Int,
        val matrixFlag: Boolean,
        /** 矩阵子 Job 在组内的 1-based 序号；非矩阵为 null */
        val matrixOrdinal: Int? = null
    )

    private fun traverseModel(
        model: Model,
        collect: (ContainerWalk) -> Unit
    ): List<EndPosition> {
        val positions = mutableListOf<EndPosition>()
        model.stages.forEachIndexed { stageIndex, stage ->
            if (stageIndex == 0) return@forEachIndexed
            val stageId = stage.id ?: return@forEachIndexed
            val stageName = stage.name.orEmpty()
            stage.containers.forEachIndexed { containerIndex, container ->
                val containerSeq = containerIndex + 1
                val matrixChildren = container.fetchGroupContainers()
                // 已分裂：父壳上的 MatrixStatusElement 只是模板占位，真实失败/取消在子 Job。
                // 未分裂：没有子 Job 可定位，必须采集父 Job，否则卡片空白。
                val skipMatrixParent = container.matrixGroupFlag == true && !matrixChildren.isNullOrEmpty()
                if (!skipMatrixParent) {
                    collect(
                        ContainerWalk(
                            positions = positions,
                            stageIndex = stageIndex,
                            stageName = stageName,
                            stageId = stageId,
                            container = container,
                            containerSeq = containerSeq,
                            matrixFlag = false
                        )
                    )
                    // 卡片只留前 POSITION_MAX_SIZE 个，顺序就是这次遍历的顺序。
                    // 一个容器必须收完再停：里面没有插件错误时，收尾才会补 Job 超时或互斥组那一行。
                    // 停在容器之间再截断，留下的位置与走完整个编排后 take 相同。
                    if (positions.size >= POSITION_MAX_SIZE) {
                        return positions.take(POSITION_MAX_SIZE)
                    }
                }
                matrixChildren?.forEachIndexed { matrixIndex, matrixContainer ->
                    collect(
                        ContainerWalk(
                            positions = positions,
                            stageIndex = stageIndex,
                            stageName = stageName,
                            stageId = stageId,
                            container = matrixContainer,
                            containerSeq = containerSeq,
                            matrixFlag = true,
                            matrixOrdinal = matrixIndex + 1
                        )
                    )
                    if (positions.size >= POSITION_MAX_SIZE) {
                        return positions.take(POSITION_MAX_SIZE)
                    }
                }
            }
        }
        return positions.take(POSITION_MAX_SIZE)
    }

    private fun collectFailFromContainer(walk: ContainerWalk) {
        val containerId = walk.containerId() ?: return
        val jobPath = walk.jobPath()
        val before = walk.positions.size
        walk.container.elements.forEachIndexed { elementIndex, element ->
            if (isControlElement(element)) return@forEachIndexed
            val classified = classifyFailPlugin(element, walk.container) ?: return@forEachIndexed
            walk.positions.add(
                pluginPosition(
                    walk = walk,
                    containerId = containerId,
                    jobPath = jobPath,
                    element = element,
                    elementIndex = elementIndex,
                    endType = classified.endType,
                    reason = classified.reason,
                    reasonCode = classified.reasonCode,
                    reasonParams = classified.reasonParams
                )
            )
        }
        if (walk.positions.size == before) {
            collectJobLevelFail(walk, containerId, jobPath)
        }
    }

    private fun collectCancelFromContainer(walk: ContainerWalk) {
        val containerId = walk.containerId() ?: return
        val jobPath = walk.jobPath()
        val before = walk.positions.size
        walk.container.elements.forEachIndexed { elementIndex, element ->
            if (isControlElement(element)) return@forEachIndexed
            val status = BuildStatus.parse(element.status)
            if (!isCancelVisible(status)) return@forEachIndexed
            walk.positions.add(
                pluginPosition(
                    walk = walk,
                    containerId = containerId,
                    jobPath = jobPath,
                    element = element,
                    elementIndex = elementIndex,
                    endType = null,
                    reason = null,
                    reasonCode = if (element.additionalOptions?.pauseBeforeExec == true) {
                        REASON_PAUSE_TERMINATED
                    } else {
                        null
                    },
                    reasonParams = null
                )
            )
        }
        if (walk.positions.size == before) {
            collectJobLevelCancel(walk, containerId, jobPath)
        }
    }

    private fun collectJobLevelFail(
        walk: ContainerWalk,
        containerId: String,
        jobPath: String
    ) {
        val status = BuildStatus.parse(walk.container.status)
        val mutex = walk.container.enabledMutexGroup()
        val timeoutMinutes = walk.container.jobTimeoutMinutes()
        val classified = when {
            status.isTimeout() && timeoutMinutes != null -> ClassifiedEnd(
                endType = BuildEndType.TIMEOUT_JOB,
                reasonCode = REASON_JOB_EXEC_TIMEOUT,
                reasonParams = listOf(timeoutMinutes.toString())
            )
            mutex != null && (status.isFailure() || status.isCancel()) -> mutex.toFailClassified()
            else -> return
        }
        walk.positions.add(
            jobPosition(walk, containerId, jobPath, status, classified)
        )
    }

    /**
     * 插件层没有可见取消项时，补一条 Job 级位置。
     * 覆盖：排队/准备环境被取消、矩阵子 Job 尚未启动插件、互斥组抢锁失败被取消等。
     * 有互斥组时带上互斥原因；普通取消只记位置，原因留在构建级文案。
     */
    private fun collectJobLevelCancel(
        walk: ContainerWalk,
        containerId: String,
        jobPath: String
    ) {
        val status = BuildStatus.parse(walk.container.status)
        if (!status.isCancel()) return
        val classified = walk.container.enabledMutexGroup()?.toFailClassified()
            ?: ClassifiedEnd(endType = null)
        walk.positions.add(
            jobPosition(walk, containerId, jobPath, status, classified)
        )
    }

    private fun classifyFailPlugin(element: Element, container: Container): ClassifiedEnd? {
        val status = BuildStatus.parse(element.status)
        val pauseTerminated = element.additionalOptions?.pauseBeforeExec == true &&
            (status.isFailure() || status.isCancel() || status == BuildStatus.TERMINATE)
        val containerStatus = BuildStatus.parse(container.status)
        val timeoutMinutes = container.jobTimeoutMinutes()
        return when {
            status == BuildStatus.REVIEW_ABORT -> ClassifiedEnd(BuildEndType.FAIL_REVIEW)
            status == BuildStatus.QUALITY_CHECK_FAIL -> ClassifiedEnd(BuildEndType.FAIL_QUALITY)
            status.isTimeout() -> ClassifiedEnd(BuildEndType.TIMEOUT_STEP)
            pauseTerminated -> ClassifiedEnd(
                endType = BuildEndType.FAIL_EXEC,
                reasonCode = REASON_PAUSE_TERMINATED
            )
            (status.isFailure() || status == BuildStatus.TERMINATE) &&
                containerStatus.isTimeout() && timeoutMinutes != null -> ClassifiedEnd(
                endType = BuildEndType.TIMEOUT_JOB,
                reasonCode = REASON_JOB_EXEC_TIMEOUT,
                reasonParams = listOf(timeoutMinutes.toString())
            )
            status.isFailure() -> {
                val errorMsg = toDisplayReason(element.errorMsg)
                ClassifiedEnd(
                    endType = BuildEndType.FAIL_EXEC,
                    reason = errorMsg,
                    reasonCode = if (errorMsg == null) REASON_PLUGIN_FAIL else null
                )
            }
            else -> null
        }
    }

    private fun pluginPosition(
        walk: ContainerWalk,
        containerId: String,
        jobPath: String,
        element: Element,
        elementIndex: Int,
        endType: BuildEndType?,
        reason: String?,
        reasonCode: String?,
        reasonParams: List<String>?
    ): EndPosition {
        val status = BuildStatus.parse(element.status)
        val review = element as? ManualReviewUserTaskElement
        return EndPosition(
            position = EndPositionCodes.plugin(
                stageIndex = walk.stageIndex,
                containerSeq = walk.containerSeq,
                taskSeq = elementIndex + 1,
                matrixContainerId = containerId.takeIf { walk.matrixFlag }
            ),
            componentPath = "$jobPath/${element.name}",
            statusAtEnd = status.name,
            endType = endType,
            reason = reason,
            reasonCode = reasonCode,
            reasonParams = reasonParams,
            stageId = walk.stageId,
            containerId = containerId,
            taskId = element.id,
            matrixFlag = walk.matrixFlag.takeIf { it },
            errorMsg = toDisplayReason(element.errorMsg, ERROR_MSG_MAX),
            operator = review?.actualReviewUsers?.firstOrNull(),
            reviewSuggest = review?.suggest?.takeIf { it.isNotBlank() },
            containerHashId = walk.container.containerHashId,
            stepId = element.stepId
        )
    }

    private fun jobPosition(
        walk: ContainerWalk,
        containerId: String,
        jobPath: String,
        status: BuildStatus,
        classified: ClassifiedEnd
    ) = EndPosition(
        position = EndPositionCodes.job(
            stageIndex = walk.stageIndex,
            containerSeq = walk.containerSeq,
            matrixContainerId = containerId.takeIf { walk.matrixFlag }
        ),
        componentPath = jobPath,
        statusAtEnd = status.name,
        endType = classified.endType,
        reason = classified.reason,
        reasonCode = classified.reasonCode,
        reasonParams = classified.reasonParams,
        stageId = walk.stageId,
        containerId = containerId,
        matrixFlag = walk.matrixFlag.takeIf { it },
        containerHashId = walk.container.containerHashId
    )

    private fun ContainerWalk.containerId(): String? = resolvedContainerId(container)

    /**
     * 优先 id：记录模型合并后 id 一定是本容器 seq；containerId 可能残留矩阵父壳值。
     */
    private fun resolvedContainerId(container: Container): String? {
        return container.id?.takeIf { it.isNotBlank() }
            ?: container.containerId?.takeIf { it.isNotBlank() }
    }

    private fun ContainerWalk.jobPath(): String {
        val base = "$stageName/${container.name}"
        if (!matrixFlag) return base
        // 与详情页画布一致：只用 matrixContext 的值，如 矩阵Job(a)，不用 key=value
        val ctx = container.fetchMatrixContext()?.values
            ?.filter { it.isNotBlank() }
            ?.joinToString(", ")
            ?.takeIf { it.isNotBlank() }
            ?: return base
        return "$base($ctx)"
    }

    private fun isCancelVisible(status: BuildStatus): Boolean {
        return status.isCancel() ||
            status == BuildStatus.TERMINATE ||
            status.isPause() ||
            status == BuildStatus.EXEC_TIMEOUT ||
            status == BuildStatus.HEARTBEAT_TIMEOUT
    }

    private fun isControlElement(element: Element): Boolean {
        val id = element.id ?: return false
        return id.startsWith("startVM-") || id.startsWith("stopVM-") || id.startsWith("end-")
    }

    private fun Container.enabledMutexGroup(): MutexGroup? {
        val group = when (this) {
            is VMBuildContainer -> mutexGroup
            is NormalContainer -> mutexGroup
            else -> null
        }
        return group?.takeIf { it.enable && it.fetchRuntimeMutexGroup().isNotBlank() }
    }

    private fun Container.jobTimeoutMinutes(): Int? {
        val minutes = when (this) {
            is VMBuildContainer -> jobControlOption?.timeout
            is NormalContainer -> jobControlOption?.timeout
            else -> null
        }
        return minutes?.takeIf { it > 0 }
    }

    private fun MutexGroup.toFailClassified(): ClassifiedEnd {
        val groupName = fetchRuntimeMutexGroup()
        return ClassifiedEnd(
            endType = BuildEndType.FAIL_EXEC,
            reasonCode = if (queueEnable) REASON_MUTEX_QUEUE else REASON_MUTEX_QUEUE_DISABLED,
            reasonParams = listOf(groupName)
        )
    }

    private data class ClassifiedEnd(
        val endType: BuildEndType? = null,
        val reason: String? = null,
        val reasonCode: String? = null,
        val reasonParams: List<String>? = null
    )
}
