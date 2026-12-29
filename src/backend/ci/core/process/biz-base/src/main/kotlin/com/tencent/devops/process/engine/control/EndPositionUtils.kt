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

import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.container.Container
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.pojo.DependOnJobInfo
import com.tencent.devops.common.pipeline.pojo.EndPosition
import com.tencent.devops.common.pipeline.utils.EndPositionCodes

/**
 * 阶段定位上下文，用于在 Model 中标识目标 Stage 的位置信息。
 */
data class StagePosition(
    val stageIndex: Int,
    val stageName: String,
    val stageId: String
) {
    /** 阶段级位置编码，用于阶段准入驳回、阶段级质量红线失败等无具体 Job 的场景 */
    val position: String get() = "$stageIndex"
}

/**
 * 容器定位上下文，携带生成 EndPosition 所需的全部信息。
 */
data class ContainerLocation(
    val stagePosition: StagePosition,
    val containerSeq: Int,
    val container: Container,
    val matrixFlag: Boolean,
    /** 容器真实ID，与索引键一致：优先 id，兜底 containerId（兼容矩阵子 Job 残留父壳 containerId） */
    val containerId: String,
    /** 矩阵子 Job 在组内的 1-based 序号；非矩阵为 null（位置编码已改用 containerId，仅保留遍历序） */
    val matrixOrdinal: Int? = null
) {
    val position: String
        get() = EndPositionCodes.job(
            stageIndex = stagePosition.stageIndex,
            containerSeq = containerSeq,
            matrixContainerId = containerId.takeIf { matrixFlag }
        )
    val componentPath: String
        get() {
            val base = "${stagePosition.stageName}/${container.name}"
            if (!matrixFlag) return base
            // 与详情页画布一致：只用 matrixContext 的值，如 矩阵Job(a)，不用 key=value
            val ctx = container.fetchMatrixContext()?.values
                ?.filter { it.isNotBlank() }
                ?.joinToString(", ")
                ?.takeIf { it.isNotBlank() }
                ?: return base
            return "$base($ctx)"
        }

    /** 按 element.id 定位其在容器内的序号（从1开始），找不到时返回 null */
    fun taskSeqOf(taskId: String): Int? {
        val index = container.elements.indexOfFirst { it.id == taskId }
        return if (index < 0) null else index + 1
    }
}

/**
 * Model 位置索引：一次遍历建立 stageId / containerId → 位置信息的映射。
 *
 * 失败场景下可能存在多条错误信息，若逐条扫描整个 Model 会退化为 O(错误数 × Model规模)，
 * 因此统一先建索引再做 O(1) 定位。
 */
class ModelPositionIndex internal constructor(
    private val stageMap: Map<String, StagePosition>,
    private val containerMap: Map<String, ContainerLocation>
) {
    fun locateStage(stageId: String?): StagePosition? = stageId?.let { stageMap[it] }

    fun locateContainer(containerId: String?): ContainerLocation? = containerId?.let { containerMap[it] }

    /** 按 Model 顺序遍历所有阶段，供需要全量扫描的场景（如收集阶段级待人工处理项）使用 */
    fun stages(): Collection<StagePosition> = stageMap.values

    /**
     * 按 Model 的编排顺序遍历所有容器（含矩阵子容器），
     * 供需要全量扫描的场景使用（如待人工处理项、补齐没有任务错误信息的 Job 级失败位置）。
     */
    fun containers(): Collection<ContainerLocation> = containerMap.values
}

/**
 * 终态位置信息解析工具，提供从 Model/Container 中生成 EndPosition 的公共方法。
 *
 */
object EndPositionUtils {

    /**
     * 为单个容器生成终态位置信息列表。
     *
     * 粒度规则：
     * - RUNNING 且有运行中的 Task → 返回每个运行中 Task 的 task 级位置（可能多条）
     * - RUNNING 但无运行中 Task → 返回单条 container 级位置
     * - 其他状态（PREPARE_ENV / QUEUE / DEPENDENT_WAITING 等）→ 返回单条 container 级位置
     *
     * @param stagePosition 阶段定位信息（stageIndex、stageName、stageId）
     * @param container Model 中的容器对象
     * @param containerSeq 容器在阶段内的序号（从1开始）
     * @param matrixFlag 是否为矩阵子容器
     * @param dependOnJobs 依赖 Job 导航信息（调用方负责解析，非 RUNNING 状态时传入）
     */
    fun collectContainerEndPositions(
        stagePosition: StagePosition,
        container: Container,
        containerSeq: Int,
        matrixFlag: Boolean = false,
        dependOnJobs: List<DependOnJobInfo>? = null,
        matrixOrdinal: Int? = null
    ): List<EndPosition> {
        val containerStatus = BuildStatus.parse(container.status)
        // 优先 id：记录模型合并后 id 一定是本容器 seq；containerId 可能残留矩阵父壳值。
        val containerId = container.id?.takeIf { it.isNotBlank() }
            ?: container.containerId?.takeIf { it.isNotBlank() }
            ?: return emptyList()
        val matrixValue = matrixFlag.takeIf { it }
        val matrixContainerId = containerId.takeIf { matrixFlag }
        val jobPath = jobComponentPath(stagePosition.stageName, container, matrixFlag)
        val jobPosition = EndPositionCodes.job(
            stageIndex = stagePosition.stageIndex,
            containerSeq = containerSeq,
            matrixContainerId = matrixContainerId
        )
        val positions = mutableListOf<EndPosition>()

        // RUNNING 状态：优先下钻到具体运行中的 Task，生成 task 级位置信息
        if (containerStatus == BuildStatus.RUNNING) {
            var taskSeq = 0
            container.elements.forEach { element ->
                taskSeq++
                val elementStatus = BuildStatus.parse(element.status)
                if (elementStatus.isRunning()) {
                    positions.add(
                        EndPosition(
                            position = EndPositionCodes.plugin(
                                stageIndex = stagePosition.stageIndex,
                                containerSeq = containerSeq,
                                taskSeq = taskSeq,
                                matrixContainerId = matrixContainerId
                            ),
                            componentPath = "$jobPath/${element.name}",
                            statusAtEnd = elementStatus.name,
                            stageId = stagePosition.stageId,
                            containerId = containerId,
                            matrixFlag = matrixValue,
                            taskId = element.id
                        )
                    )
                }
            }
            // 无运行中 Task 时回退为 container 级位置
            if (positions.isEmpty()) {
                positions.add(
                    EndPosition(
                        position = jobPosition,
                        componentPath = jobPath,
                        statusAtEnd = containerStatus.name,
                        stageId = stagePosition.stageId,
                        containerId = containerId,
                        matrixFlag = matrixValue
                    )
                )
            }
        } else {
            // 非 RUNNING 状态（PREPARE_ENV / QUEUE / DEPENDENT_WAITING 等）：直接记录 container 级位置
            positions.add(
                EndPosition(
                    position = jobPosition,
                    componentPath = jobPath,
                    statusAtEnd = containerStatus.name,
                    stageId = stagePosition.stageId,
                    containerId = containerId,
                    matrixFlag = matrixValue,
                    dependOnJobs = dependOnJobs
                )
            )
        }
        return positions
    }

    private fun jobComponentPath(stageName: String, container: Container, matrixFlag: Boolean): String {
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

    /**
     * 一次遍历 Model 建立位置索引，供需要批量定位的场景（如失败位置收集）使用。
     *
     * 详情页不展示触发器阶段（Model 中的第一个 Stage），因此索引跳过 Stage-0，
     * 页面上的第一个 Stage 对应的 stageIndex 从 1 开始。
     */
    fun buildPositionIndex(model: Model): ModelPositionIndex {
        val stageMap = LinkedHashMap<String, StagePosition>()
        // 用 LinkedHashMap 保证遍历顺序与 Model 中的编排顺序一致，页面上的位置列表才是稳定有序的
        val containerMap = LinkedHashMap<String, ContainerLocation>()
        model.stages.forEachIndexed { stageIndex, stage ->
            if (stageIndex == 0) return@forEachIndexed
            val stageId = stage.id ?: return@forEachIndexed
            val stagePosition = StagePosition(stageIndex, stage.name.orEmpty(), stageId)
            stageMap[stageId] = stagePosition
            stage.containers.forEachIndexed { containerIndex, container ->
                val containerSeq = containerIndex + 1
                indexContainer(containerMap, stagePosition, container, containerSeq, matrixFlag = false)
                // 矩阵子容器沿用父容器 job 序号，再追加组内序号，避免卡片位置撞车；定位仍靠 containerId
                container.fetchGroupContainers()?.forEachIndexed { matrixIndex, matrixContainer ->
                    indexContainer(
                        containerMap = containerMap,
                        stagePosition = stagePosition,
                        container = matrixContainer,
                        containerSeq = containerSeq,
                        matrixFlag = true,
                        matrixOrdinal = matrixIndex + 1
                    )
                }
            }
        }
        return ModelPositionIndex(stageMap, containerMap)
    }

    private fun indexContainer(
        containerMap: MutableMap<String, ContainerLocation>,
        stagePosition: StagePosition,
        container: Container,
        containerSeq: Int,
        matrixFlag: Boolean,
        matrixOrdinal: Int? = null
    ) {
        // 优先 id：记录模型合并后 id 一定是本容器 seq；containerId 可能残留矩阵父壳值。
        // 详情页定位与 errorInfoList 都以子 Job seq 为准，索引键必须与之对齐。
        val containerId = container.id?.takeIf { it.isNotBlank() }
            ?: container.containerId?.takeIf { it.isNotBlank() }
            ?: return
        containerMap[containerId] = ContainerLocation(
            stagePosition = stagePosition,
            containerSeq = containerSeq,
            container = container,
            matrixFlag = matrixFlag,
            containerId = containerId,
            matrixOrdinal = matrixOrdinal?.takeIf { matrixFlag }
        )
    }

    /**
     * 从 Model 中按 stageId + containerId 定位指定容器，生成终态位置信息（支持 task 级粒度）。
     * 适用于已知具体受影响容器的场景（如心跳超时、Job 执行超时）。
     *
     * @param model 流水线编排模型
     * @param targetStageId 目标容器所在阶段ID
     * @param targetContainerId 目标容器ID
     * @return 位置信息列表，找不到目标容器时返回空列表
     */
    fun resolveEndPositions(
        model: Model,
        targetStageId: String,
        targetContainerId: String
    ): List<EndPosition> {
        // 查找目标阶段（跳过 Stage-0 系统保留阶段）
        val stage = model.stages
            .filterIndexed { index, _ -> index > 0 }
            .firstOrNull { it.id == targetStageId } ?: return emptyList()

        val stageIndex = model.stages.indexOf(stage)
        val stageName = stage.name.orEmpty()
        return findContainerInStage(
            stage = stage,
            stagePosition = StagePosition(stageIndex, stageName, targetStageId),
            targetContainerId = targetContainerId
        )
    }

    /**
     * 在指定阶段内按 containerId 查找容器（含 Matrix 子容器），找到后委托 collectContainerEndPositions 生成位置信息。
     * 使用 for 循环替代嵌套 lambda，避免深层嵌套和标签混淆。
     */
    private fun findContainerInStage(
        stage: Stage,
        stagePosition: StagePosition,
        targetContainerId: String
    ): List<EndPosition> {
        for ((containerIndex, container) in stage.containers.withIndex()) {
            val containerSeq = containerIndex + 1
            // 获取容器真实 ID：优先 containerId，兜底使用 id（兼容历史数据）
            val cId = container.containerId ?: container.id ?: continue
            if (cId == targetContainerId) {
                return collectContainerEndPositions(
                    stagePosition = stagePosition,
                    container = container,
                    containerSeq = containerSeq
                )
            }
            // 检查 Matrix 子容器（Group 容器下的分组容器）
            val matrixContainers = container.fetchGroupContainers() ?: continue
            matrixContainers.forEachIndexed { matrixIndex, matrixContainer ->
                val mcId = matrixContainer.containerId ?: matrixContainer.id ?: return@forEachIndexed
                if (mcId == targetContainerId) {
                    return collectContainerEndPositions(
                        stagePosition = stagePosition,
                        container = matrixContainer,
                        containerSeq = containerSeq,
                        matrixFlag = true,
                        matrixOrdinal = matrixIndex + 1
                    )
                }
            }
        }
        return emptyList()
    }
}
