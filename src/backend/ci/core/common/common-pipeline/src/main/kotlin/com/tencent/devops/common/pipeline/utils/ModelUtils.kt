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

package com.tencent.devops.common.pipeline.utils

import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.api.util.ReflectUtil
import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.container.Container
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.TriggerContainer
import com.tencent.devops.common.pipeline.container.VMBuildContainer
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.enums.JobRunCondition
import com.tencent.devops.common.pipeline.option.JobControlOption
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.element.ElementAdditionalOptions
import com.tencent.devops.common.pipeline.pojo.element.RunCondition
import com.tencent.devops.common.pipeline.pojo.element.trigger.ManualTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.RemoteTriggerElement
import com.tencent.devops.common.pipeline.template.ITemplateModel
import com.tencent.devops.common.pipeline.template.JobTemplateModel
import com.tencent.devops.common.pipeline.template.StageTemplateModel
import com.tencent.devops.common.pipeline.template.StepTemplateModel

@Suppress("ComplexMethod")
object ModelUtils {

    /**
     * 兼容旧的数据结构
     */
    @Suppress("ALL")
    fun initContainerOldData(c: Container) {
        if (c is NormalContainer) {
            if (c.jobControlOption == null) {

                c.jobControlOption = JobControlOption(
                    enable = true,
                    timeout = c.maxRunningMinutes,
                    timeoutVar = c.maxRunningMinutes.toString(),
                    runCondition = if (c.enableSkip == true) {
                        if (c.conditions?.isNotEmpty() == true) {
                            JobRunCondition.CUSTOM_VARIABLE_MATCH_NOT_RUN
                        } else {
                            JobRunCondition.STAGE_RUNNING
                        }
                    } else {
                        JobRunCondition.STAGE_RUNNING
                    },
                    customVariables = c.conditions
                )
            }
        } else if (c is VMBuildContainer) {
            if (c.jobControlOption == null) {
                c.jobControlOption = JobControlOption(
                    enable = true,
                    timeout = c.maxRunningMinutes,
                    timeoutVar = c.maxRunningMinutes.toString(),
                    runCondition = JobRunCondition.STAGE_RUNNING
                )
            }
        }
    }

    fun canManualStartup(triggerContainer: TriggerContainer): Boolean {
        triggerContainer.elements.forEach {
            if (it is ManualTriggerElement && it.elementEnabled()) {
                return true
            }
        }
        return false
    }

    fun canRemoteStartup(triggerContainer: TriggerContainer): Boolean {
        triggerContainer.elements.forEach {
            if (it is RemoteTriggerElement && it.elementEnabled()) {
                return true
            }
        }
        return false
    }

    fun stageNeedPause(triggerContainer: TriggerContainer): Boolean {
        triggerContainer.elements.forEach {
            if (it is RemoteTriggerElement && it.elementEnabled()) {
                return true
            }
        }
        return false
    }

    fun refreshCanRetry(model: Model) {
        // #11143 如果最后一个stage是finally stage，则在finally stage运行时不显示前序的重试/跳过按钮
        val lastStage = model.stages.last()
        if (lastStage.finally && BuildStatus.parse(lastStage.status).isRunning()) return
        model.stages.forEach { s ->
            val stageStatus = BuildStatus.parse(s.status)
            s.canRetry = stageStatus.isFailure() || stageStatus.isCancel()
            s.containers.forEach { c ->
                initContainerOldData(c)
                val jobStatus = BuildStatus.parse(c.status)
                c.canRetry = jobStatus.isFailure() || jobStatus.isCancel()
                if (c.matrixGroupFlag == true) {
                    // 矩阵父容器：下钻到分裂后的子容器，按子容器与子插件状态计算 canRetry/canSkip
                    refreshMatrixGroup(c)
                } else {
                    refreshContainer(c)
                }
            }
        }
    }

    private fun refreshContainer(container: Container) {
        container.elements.forEach { e ->
            if (!e.showSkippedFailure() && container.canRetry == true) {
                refreshElement(element = e)
            }
        }
    }

    // 详情记录显式关闭两个按钮时，保留实际失败状态，展示与自动继续一致。
    // 只改展示模型，不能改写后续重试的原编排或矩阵兄弟共用的模板。
    private fun Element.showSkippedFailure(): Boolean {
        if (canSkip != false || canRetry != false) return false
        val result = BuildStatus.parse(status)
        if (!result.isFailure() && !result.isCancel()) return false
        additionalOptions = additionalOptions?.copy(manualSkip = false, manualRetry = false)
            ?: ElementAdditionalOptions(continueWhenFailed = true, manualSkip = false, manualRetry = false)
        return true
    }

    /**
     * 刷新矩阵父容器下所有子容器及子插件的 canRetry/canSkip 状态，
     * 使矩阵子Job支持与普通Job对齐的局部重试/跳过。
     * 子插件为 [com.tencent.devops.common.pipeline.pojo.element.matrix.MatrixStatusElement]，
     * 自身不含 additionalOptions，需按下标从父模板元素读取重试/跳过配置。
     */
    private fun refreshMatrixGroup(matrixContainer: Container) {
        val groupContainers = matrixContainer.fetchGroupContainers() ?: return
        val templateElements = matrixContainer.elements
        groupContainers.forEach { child ->
            val childStatus = BuildStatus.parse(child.status)
            child.canRetry = childStatus.isFailure() || childStatus.isCancel()
            child.elements.forEachIndexed { index, childElement ->
                refreshMatrixElement(
                    templateElement = templateElements.getOrNull(index),
                    childElement = childElement
                )
            }
        }
    }

    /**
     * 计算单个矩阵子插件的 canRetry/canSkip，逻辑镜像 [refreshElement]：
     * 因子插件 MatrixStatusElement 无 additionalOptions，重试/跳过配置从父模板元素 [templateElement] 读取，
     * 再结合子插件 [childElement] 自身的运行状态判定。
     */
    private fun refreshMatrixElement(templateElement: Element?, childElement: Element) {
        if (childElement.showSkippedFailure()) return
        val additionalOptions = templateElement?.additionalOptions
        if (additionalOptions == null || !additionalOptions.enable) {
            childElement.canRetry = null
            childElement.canSkip = null
            return
        }
        val taskStatus = BuildStatus.parse(childElement.status)
        if (!taskStatus.isFailure() && !taskStatus.isCancel()) {
            childElement.canRetry = null
            childElement.canSkip = null
            return
        }
        childElement.canRetry = additionalOptions.manualRetry
        if (additionalOptions.continueWhenFailed) { // 开启了自动跳过
            if (additionalOptions.manualSkip == true) { // 开启了手动跳过 会覆盖自动跳过
                childElement.canSkip = true
            } else {
                childElement.canRetry = null // 自动跳过的不能手动重试
            }
        } else if (isFailureAwareCondition(additionalOptions.runCondition)) {
            childElement.canRetry = null
            childElement.canSkip = null
        }
    }

    private fun refreshElement(element: Element) {

        val additionalOptions = element.additionalOptions
        if (additionalOptions == null || !additionalOptions.enable) {
            return
        }

        val taskStatus = BuildStatus.parse(element.status)
        if (!taskStatus.isFailure() && !taskStatus.isCancel()) {
            element.canRetry = null // 只为了减少传输数据，置空不会被序列化出字段
            element.canSkip = null
            return
        }

        element.canRetry = additionalOptions.manualRetry

        if (additionalOptions.continueWhenFailed) { // 开启了自动跳过
            if (additionalOptions.manualSkip == true) { // 开启了手动跳过 会覆盖自动跳过
                element.canSkip = true
            } else {
                element.canRetry = null // 自动跳过的不能手动重试
            }
        } else if (isFailureAwareCondition(additionalOptions.runCondition)) {
            // “失败时才运行”的插件自身不放开重试/跳过；但不再影响前序失败插件的重试/跳过按钮
            element.canRetry = null
            element.canSkip = null
        }
    }

    private fun isFailureAwareCondition(runCondition: RunCondition?): Boolean {
        return runCondition == RunCondition.PRE_TASK_FAILED_ONLY ||
            runCondition == RunCondition.PRE_TASK_FAILED_ONLY_EXCEPT_SKIP ||
            runCondition == RunCondition.PRE_TASK_FAILED_BUT_CANCEL ||
            runCondition == RunCondition.PRE_TASK_FAILED_EVEN_CANCEL
    }

    /**
     * 根据流水线基础模型map集合和构建变量模型map集合生成完整的流水线构建模型
     * @param baseModelMap 流水线基础模型map集合
     * @param modelFieldRecordMap 构建变量模型map集合
     * @return 完整的流水线构建模型
     */
    fun generatePipelineBuildModel(
        baseModelMap: MutableMap<String, Any>,
        modelFieldRecordMap: Map<String, Any>
    ): Model {
        val modelStr = JsonUtil.toJson(generateBuildModelDetail(baseModelMap, modelFieldRecordMap), false)
        return JsonUtil.to(modelStr, Model::class.java)
    }

    /**
     * 根据流水线基础模型map集合和构建变量模型map集合生成完整的构建模型map集合
     * @param baseModelMap 流水线基础模型map集合
     * @param modelFieldRecordMap 构建变量模型map集合
     * @return 完整的构建模型map集合
     */
    @Suppress("UNCHECKED_CAST")
    fun generateBuildModelDetail(
        baseModelMap: MutableMap<String, Any>,
        modelFieldRecordMap: Map<String, Any>
    ): MutableMap<String, Any> {
        // 遍历变量字段map集合
        modelFieldRecordMap.forEach { (fieldRecordName, fieldRecordValue) ->
            if (!ReflectUtil.isCollectionType(fieldRecordValue)) {
                // 如果字段不是集合类型，则直接替换流水线基础模型同字段的值
                baseModelMap[fieldRecordName] = fieldRecordValue
            } else if (baseModelMap[fieldRecordName] == null) {
                // 如果基础模型字段值为空，则直接拿变量集合中的字段值覆盖
                baseModelMap[fieldRecordName] = fieldRecordValue
            } else {
                if (fieldRecordValue is Map<*, *> && fieldRecordValue.isNotEmpty()) {
                    // 如果变量字段类型为map，则进行递归合并
                    val baseDataMap = baseModelMap[fieldRecordName] as MutableMap<String, Any>
                    val varDataMap = fieldRecordValue as MutableMap<String, Any>
                    baseModelMap[fieldRecordName] = generateBuildModelDetail(baseDataMap, varDataMap)
                } else if (fieldRecordValue is List<*> && fieldRecordValue.isNotEmpty()) {
                    // 如果变量字段类型为list，则遍历list进行递归合并
                    val baseDataList = baseModelMap[fieldRecordName] as MutableList<Any>
                    val varDataList = fieldRecordValue as MutableList<Any>
                    handleListFieldMergeBus(baseDataList, varDataList)
                }
            }
        }
        return baseModelMap
    }

    /**
     * 处理list变量合并逻辑
     * @param baseDataList 流水线基础模型list集合
     * @param recordDataList 构建变量模型list集合
     */
    @Suppress("UNCHECKED_CAST")
    private fun handleListFieldMergeBus(baseDataList: MutableList<Any>, recordDataList: MutableList<Any>) {
        recordDataList.forEachIndexed { index, listItemObj ->
            // 判断构建变量模型list集合中的对象是否是集合类型
            if (!ReflectUtil.isCollectionType(listItemObj)) {
                if (index > baseDataList.size - 1) {
                    // 如果基础模型list集合中没有该对象则直接添加
                    baseDataList.add(listItemObj)
                } else {
                    // 如果基础模型list集合中有该对象则直接覆盖
                    baseDataList[index] = listItemObj
                }
            } else {
                if (listItemObj is Map<*, *> && listItemObj.isNotEmpty()) {
                    val baseListItemDataMap = if (index > baseDataList.size - 1) {
                        // 如果基础模型list集合中没有该对象则在添加一个空map集合用于合并
                        val emptyMap = mutableMapOf<String, Any>()
                        baseDataList.add(emptyMap)
                        emptyMap
                    } else {
                        baseDataList[index] as MutableMap<String, Any>
                    }
                    val varListItemDataMap = listItemObj as MutableMap<String, Any>
                    // 对map类型对象进行递归合并
                    baseDataList[index] = generateBuildModelDetail(baseListItemDataMap, varListItemDataMap)
                } else if (listItemObj is List<*> && listItemObj.isNotEmpty()) {
                    val baseListItemDataList = if (index > baseDataList.size - 1) {
                        // 如果基础模型list集合中没有该对象则在添加一个空list集合用于合并
                        val emptyList = mutableListOf<Any>()
                        baseDataList.add(emptyList)
                        emptyList
                    } else {
                        baseDataList[index] as MutableList<Any>
                    }
                    val varListItemDataList = listItemObj as MutableList<Any>
                    // 对list类型对象进行递归合并
                    handleListFieldMergeBus(baseListItemDataList, varListItemDataList)
                }
            }
        }
    }

    /**
     * 获取模型下的插件列表
     * @param model 模型
     * @return 插件列表
     */
    fun getModelAtoms(
        model: Model
    ): MutableSet<String> {
        val atomCodes = mutableSetOf<String>()
        model.stages.forEach { stage ->
            stage.containers.forEach { container ->
                container.elements.forEach { element ->
                    atomCodes.add(element.getAtomCode())
                }
            }
        }
        return atomCodes
    }

    fun getTemplateModelAtoms(templateModel: ITemplateModel): MutableSet<String> = when (templateModel) {
        is Model -> getModelAtoms(templateModel)
        is StageTemplateModel -> templateModel.stages
            .flatMap { it.containers }
            .flatMap { it.elements }
            .mapTo(mutableSetOf()) { it.getAtomCode() }
        is JobTemplateModel -> templateModel.containers
            .flatMap { it.elements }
            .mapTo(mutableSetOf()) { it.getAtomCode() }
        is StepTemplateModel -> templateModel.container.elements
            .mapTo(mutableSetOf()) { it.getAtomCode() }
        else -> mutableSetOf()
    }
}
