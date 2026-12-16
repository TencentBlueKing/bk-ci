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

package com.tencent.devops.process.util

import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.element.ElementAdditionalOptions
import com.tencent.devops.common.pipeline.pojo.element.RunCondition
import com.tencent.devops.common.pipeline.pojo.element.agent.ManualReviewUserTaskElement
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.service.utils.SpringContextUtil
import com.tencent.devops.process.engine.common.Timeout
import com.tencent.devops.process.engine.common.VMUtils
import com.tencent.devops.process.engine.control.ControlUtils
import com.tencent.devops.process.engine.pojo.PipelineBuildTask
import java.util.concurrent.TimeUnit

object TaskUtils {

    private val realExecuteBuildStatusList = listOf(
        BuildStatus.SUCCEED,
        BuildStatus.REVIEW_PROCESSED,
        BuildStatus.FAILED,
        BuildStatus.TERMINATE,
        BuildStatus.CANCELED,
        BuildStatus.REVIEW_ABORT,
        BuildStatus.QUALITY_CHECK_FAIL,
        BuildStatus.EXEC_TIMEOUT
    )

    val customConditionList = listOf(
        RunCondition.CUSTOM_VARIABLE_MATCH,
        RunCondition.CUSTOM_VARIABLE_MATCH_NOT_RUN,
        RunCondition.CUSTOM_CONDITION_MATCH
    )

    private val failToRunBuildStatusList = listOf(
        RunCondition.PRE_TASK_FAILED_EVEN_CANCEL, // 不管同一Job下前面任务成功/失败/取消都执行
        RunCondition.PRE_TASK_FAILED_BUT_CANCEL, // 不管同一Job下前面任务成功/失败都执行，除了取消不执行
        RunCondition.PRE_TASK_FAILED_ONLY, // 同一Job下前面任务有失败才执行（包含失败自动跳过）
        RunCondition.PRE_TASK_FAILED_ONLY_EXCEPT_SKIP // 同一Job下前面任务有失败才执行（不包含失败自动跳过）
    )

    /**
     * 从当前的容器任务列表[taskList]，容器是否出现运行失败标识[isContainerFailed]，
     * 以及容器上存在允许失败继续的任务[hasFailedTaskInInSuccessContainer],一并计算并返回当前post[task]关联的父任务[PipelineBuildTask]，
     * 如果没有关联的父任务则返回null（异常情况），并一同返回是否允许执行该post[task]标识postExecuteFlag，
     * 非post[task]的postExecuteFlag永远false
     */
    fun getPostTaskAndExecuteFlag(
        taskList: List<PipelineBuildTask>,
        task: PipelineBuildTask,
        isContainerFailed: Boolean,
        hasFailedTaskInInSuccessContainer: Boolean = false
    ): Pair<PipelineBuildTask?, Boolean> {
        var parentTask: PipelineBuildTask? = null
        val additionalOptions = task.additionalOptions
        val postInfo = additionalOptions?.elementPostInfo
        var postExecuteFlag = false
        if (postInfo == null) {
            return parentTask to postExecuteFlag
        }
        val runCondition = additionalOptions.runCondition
        parentTask = taskList.filter { it.taskId == postInfo.parentElementId }.getOrNull(0)
        val conditionFlag = if (runCondition == RunCondition.PARENT_TASK_CANCELED_OR_TIMEOUT) {
            // 判断父任务是否是取消或者超时状态
            parentTask?.status == BuildStatus.CANCELED || parentTask?.status == BuildStatus.EXEC_TIMEOUT
        } else if (runCondition == RunCondition.PARENT_TASK_FINISH) {
            parentTask?.status?.isFinish() ?: false
        } else if (runCondition == RunCondition.PRE_TASK_SUCCESS ||
            runCondition == RunCondition.PRE_TASK_FAILED_BUT_CANCEL
        ) {
            getPreTaskExecuteFlag(taskList, runCondition)
        } else {
            if (isContainerFailed) { // 当前容器有失败的任务
                runCondition in getContinueConditionListWhenFail() // 需要满足[前置任务失败时才运行]或[除了取消才不运行]条件
            } else {
                when (runCondition) {
                    // 设置了[前置任务失败时才运行]并且有失败并继续的任务，允许执行
                    RunCondition.PRE_TASK_FAILED_ONLY -> hasFailedTaskInInSuccessContainer
                    // [不包括失败跳过]模式下，容器未失败则不允许执行（失败自动跳过不算真正失败）
                    RunCondition.PRE_TASK_FAILED_ONLY_EXCEPT_SKIP -> false
                    else -> true
                }
            }
        }
        if (conditionFlag) {
            // 父任务必须是执行过的, 并且在指定的状态下和控制条件
            if (parentTask != null && parentTask.status in realExecuteBuildStatusList) {
                postExecuteFlag = true
            }
        }
        return parentTask to postExecuteFlag
    }

    private fun getPreTaskExecuteFlag(taskList: List<PipelineBuildTask>, runCondition: RunCondition): Boolean {
        var flag = true
        val taskSize = taskList.size - 1
        for (i in 0..taskSize) {
            val tmpTask = taskList[i]
            // 只需判断post任务之前的任务状态
            if (tmpTask.additionalOptions?.elementPostInfo != null) {
                return flag
            }
            val breakFlag = when (runCondition) {
                RunCondition.PRE_TASK_SUCCESS -> {
                    // 当前插件前面的插件存在失败的情况则返回true
                    !tmpTask.status.isSuccess() && tmpTask.status != BuildStatus.UNEXEC &&
                        !ControlUtils.continueWhenFailure(tmpTask.additionalOptions)
                }

                RunCondition.PRE_TASK_FAILED_BUT_CANCEL -> {
                    // 当前插件前面的插件存在取消的情况则返回true
                    tmpTask.status == BuildStatus.CANCELED
                }

                else -> {
                    false
                }
            }
            if (breakFlag) {
                flag = false
                break
            }
        }
        return flag
    }

    /**
     * 从当前的容器任务列表[taskList]，容器是否出现运行失败标识[isContainerFailed]，
     * 以及容器上存在允许失败继续的任务[hasFailedTaskInInSuccessContainer],一并计算并返回是否允许执行该[task]标识
     */
    fun getPostExecuteFlag(
        taskList: List<PipelineBuildTask>,
        task: PipelineBuildTask,
        isContainerFailed: Boolean,
        hasFailedTaskInInSuccessContainer: Boolean = false
    ): Boolean {
        return getPostTaskAndExecuteFlag(taskList, task, isContainerFailed, hasFailedTaskInInSuccessContainer).second
    }

    fun getContinueConditionListWhenFail() = failToRunBuildStatusList

    /**
     * 判断[task]是否为启动构建环境的任务，是返回true
     */
    fun isStartVMTask(task: PipelineBuildTask) = VMUtils.genStartVMTaskId(task.containerId) == task.taskId

    /**
     * Job 级取消标记。不能用具体插件 taskId：插件执行很快时，取消瞬间可能没有 RUNNING 插件，
     * 但 Agent 仍会继续认领后续插件，导致 Job 取消不掉。
     */
    const val JOB_CANCEL_FLAG = "JOB_CANCEL_FLAG"

    /**
     * 获取当前构建取消任务ID集合的redis键。
     * 格式保持不变，供灰度/生产共用 Redis 时生产进程继续按原 Key 读取。
     */
    fun getCancelTaskIdRedisKey(
        buildId: String,
        containerId: String,
        killFlag: Boolean = true
    ): String {
        return if (killFlag) {
            "CANCEL_TASK_IDS_${buildId}_$containerId"
        } else {
            "CANCEL_TASK_IDS_${buildId}_${containerId}_set"
        }
    }

    /**
     * 取消信号索引：记录"杀进程队列里确实有数据"的 Job，供心跳用极低成本判断是否需要读队列。
     * 成员很少（只有正在取消的 Job），由 Job 结束清理 + 按分数过期兜底。
     */
    const val CANCEL_SIGNAL_INDEX_KEY = "CANCEL_TASK_IDS:signal:index"

    fun getCancelSignalMember(buildId: String, containerId: String) = "$buildId:$containerId"

    /**
     * 兜底探测的全集群标记。Key 存在表示最近一个兜底周期内已经有实例读过该 Job 的杀进程队列，
     * 其它实例（含其它 pod）不应再空 RPOP。TTL 与 fallbackSweepMs 对齐。
     */
    fun getCancelSignalSweepKey(buildId: String, containerId: String) =
        "CANCEL_TASK_IDS:signal:sweep:${buildId}_$containerId"

    private fun removeCancelSignals(redisOperation: RedisOperation, members: Collection<String>) {
        if (members.isEmpty()) {
            return
        }
        redisOperation.zremove(CANCEL_SIGNAL_INDEX_KEY, *members.toTypedArray())
    }

    private fun jobCancelTtlSec(): Long = TimeUnit.DAYS.toSeconds(Timeout.MAX_JOB_RUN_DAYS)

    /**
     * 给已经在运行或即将领任务的 Job 写入取消标记。
     */
    fun markJobCancelFlag(
        redisOperation: RedisOperation,
        buildId: String,
        containerId: String
    ) {
        val key = getCancelTaskIdRedisKey(buildId, containerId, false)
        redisOperation.addSetValue(key, JOB_CANCEL_FLAG)
        redisOperation.expire(key, jobCancelTtlSec())
    }

    /**
     * 当前 Job 是否处于取消中。只要取消集合还在（含 Job 标记或被记录的插件 ID），即视为取消中。
     */
    fun isJobCancelFlag(
        redisOperation: RedisOperation,
        buildId: String,
        containerId: String
    ): Boolean {
        return redisOperation.hasKey(getCancelTaskIdRedisKey(buildId, containerId, false))
    }

    /**
     * Job 取消过程中，构建机是否应放弃认领 [task]。
     *
     * 普通插件必须放弃：插件很快结束时，构建机会立刻来领下一条，取消标记若挡不住，Job 会继续跑完。
     * 以下仍要认领，否则队头停住，后面的关机插件无法调度：
     * 即使取消也执行的插件、引擎已经选出且尚未开始的 post、引擎侧任务（关机等）、结束节点。
     * 已经在跑的 post 不再下发，避免完成上报和认领交叉时把同一个 post 执行两遍。
     */
    fun shouldSkipAgentClaimWhenJobCanceling(
        task: PipelineBuildTask,
        jobCanceling: Boolean
    ): Boolean {
        if (!jobCanceling) {
            return false
        }
        val options = task.additionalOptions
        if (options?.runCondition == RunCondition.PRE_TASK_FAILED_EVEN_CANCEL) {
            return false
        }
        if (options?.elementPostInfo != null && !task.status.isRunning()) {
            return false
        }
        if (task.taskAtom.isNotBlank()) {
            return false
        }
        if (task.taskId == VMUtils.genEndPointTaskId(task.taskSeq)) {
            return false
        }
        return true
    }

    /**
     * 把正在运行的插件 ID 记入取消集合，供完成上报识别。
     */
    fun recordCancelTaskId(
        redisOperation: RedisOperation,
        buildId: String,
        containerId: String,
        taskId: String
    ) {
        if (containerId.isBlank() || taskId.isBlank()) {
            return
        }
        val key = getCancelTaskIdRedisKey(buildId, containerId, false)
        redisOperation.addSetValue(key, taskId)
        redisOperation.expire(key, jobCancelTtlSec())
    }

    /**
     * 清理指定 Job 的取消集合、杀进程队列和取消信号索引。
     */
    fun clearJobCancelFlag(
        redisOperation: RedisOperation,
        buildId: String,
        containerId: String
    ) {
        redisOperation.delete(
            listOf(
                getCancelTaskIdRedisKey(buildId, containerId, false),
                getCancelTaskIdRedisKey(buildId, containerId, true),
                getCancelSignalSweepKey(buildId, containerId)
            )
        )
        removeCancelSignals(redisOperation, listOf(getCancelSignalMember(buildId, containerId)))
    }

    /**
     * 同 buildId 重试前，清掉上一轮的取消集合、杀进程队列、取消信号索引和兜底标记，
     * 避免新一轮领取或心跳误命中旧数据。
     */
    fun clearBuildJobCancelFlags(
        redisOperation: RedisOperation,
        buildId: String,
        containerIds: Collection<String>
    ) {
        if (containerIds.isEmpty()) {
            return
        }
        val keys = mutableListOf<String>()
        val signalMembers = mutableListOf<String>()
        containerIds.forEach { containerId ->
            keys.add(getCancelTaskIdRedisKey(buildId, containerId, false))
            keys.add(getCancelTaskIdRedisKey(buildId, containerId, true))
            keys.add(getCancelSignalSweepKey(buildId, containerId))
            signalMembers.add(getCancelSignalMember(buildId, containerId))
        }
        redisOperation.delete(keys)
        removeCancelSignals(redisOperation, signalMembers)
    }

    /**
     * 获取当前构建插件失败自动重试的redis键
     */
    fun getFailRetryTaskRedisKey(buildId: String, taskId: String): String {
        return "process:task:failRetry:count:$buildId:$taskId"
    }

    /**
     * 是否刷新task的时间
     */
    fun isRefreshTaskTime(
        buildId: String,
        taskId: String,
        additionalOptions: ElementAdditionalOptions?,
        executeCount: Int? = null,
        taskAtom: String?
    ) = when {
        additionalOptions?.retryWhenFailed != true -> true
        // 人工审核插件若设置超时时间，则需刷新开始时间，否则[超时自动重试]会直接超时失败
        taskAtom == ManualReviewUserTaskElement.TASK_ATOM -> true
        else -> {
            // 获取Redis重试次数
            val redisOperation: RedisOperation = SpringContextUtil.getBean(RedisOperation::class.java)
            val retryCount = redisOperation.get(
                getFailRetryTaskRedisKey(buildId = buildId, taskId = taskId)
            )?.toInt() ?: 0
            // 核心判断：重试次数 < 1 或 执行次数存在且大于1
            retryCount < 1 || (executeCount != null && executeCount > 1)
        }
    }

    /**
     * 解析[task]中的[ElementAdditionalOptions]配置的超时设定，做变量替换，并返回日志信息
     */
    fun parseTimeout(task: PipelineBuildTask, contextMap: Map<String, String>): String {
        val timeoutStr = task.additionalOptions?.timeoutVar
        return if (!timeoutStr.isNullOrBlank()) {
            val obj = Timeout.decTimeout(timeoutStr, contextMap)
            task.additionalOptions!!.change = true
            task.additionalOptions!!.timeout = obj.minutes.toLong() // 替换成真正的超时分钟数
            val ele: Element = JsonUtil.mapTo((task.taskParams), Element::class.java)
            ele.additionalOptions = task.additionalOptions
            task.taskParams["additionalOptions"] = JsonUtil.toMap(task.additionalOptions!!) // opt有变需要一起变

            if (obj.change && obj.replaceByVar) {
                "[SystemLog]Task[${task.taskName}] " +
                    "reset illegal timeout var[$timeoutStr=${obj.beforeChangeStr}]: ${obj.minutes} minutes"
            } else if (obj.replaceByVar) {
                "[SystemLog]Task[${task.taskName}] set timeout var[$timeoutStr]: ${obj.minutes} minutes"
            } else if (obj.change) {
                "[SystemLog]Task[${task.taskName}] reset illegal timeout[$timeoutStr]: ${obj.minutes} minutes"
            } else {
                "[SystemLog]Task[${task.taskName}] set timeout: ${obj.minutes} minutes"
            }
        } else {
            "[SystemLog]Task[${task.taskName}] set timeout: ${task.additionalOptions?.timeout} minutes"
        }
    }
}
