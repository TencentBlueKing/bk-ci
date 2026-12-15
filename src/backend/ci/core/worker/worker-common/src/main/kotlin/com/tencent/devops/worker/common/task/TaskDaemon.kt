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

package com.tencent.devops.worker.common.task

import com.tencent.devops.common.api.exception.TaskExecuteException
import com.tencent.devops.common.api.pojo.AtomMonitorData
import com.tencent.devops.common.api.pojo.ErrorCode
import com.tencent.devops.common.api.pojo.ErrorType
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.service.utils.CommonUtils
import com.tencent.devops.process.pojo.BuildTask
import com.tencent.devops.process.pojo.BuildTaskResult
import com.tencent.devops.process.pojo.BuildVariables
import com.tencent.devops.process.utils.PIPELINE_TASK_MESSAGE_STRING_LENGTH_MAX
import com.tencent.devops.worker.common.heartbeat.Heartbeat
import com.tencent.devops.worker.common.logger.LoggerService
import com.tencent.devops.worker.common.service.SensitiveValueService
import com.tencent.devops.worker.common.utils.BatScriptUtil
import com.tencent.devops.worker.common.utils.EnvReplaceBatScriptUtil
import com.tencent.devops.worker.common.utils.TaskUtil
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class TaskDaemon(
    private val task: ITask,
    private val buildTask: BuildTask,
    private val buildVariables: BuildVariables,
    private val workspace: File
) : Callable<Map<String, String>> {
    override fun call(): Map<String, String> {
        // 绑定本插件的日志上下文到当前线程：
        // 1) 让插件执行线程内的所有日志归属到正确的elementId；
        // 2) 让插件派生的子线程（例如commons-exec的PumpStreamHandler读取流的线程）
        //    通过InheritableThreadLocal继承上下文，即使主循环已切到下一个插件，
        //    本插件残余的异步日志仍然以本elementId上报，不会污染后续插件。
        LoggerService.setTaskContext(
            LoggerService.TaskExecutionContext(
                elementId = buildTask.taskId ?: LoggerService.elementId,
                stepId = buildTask.stepId ?: LoggerService.stepId,
                elementName = buildTask.elementName
                    ?: buildTask.taskId
                    ?: LoggerService.elementName,
                containerHashId = buildVariables.containerHashId,
                jobId = buildVariables.jobId ?: LoggerService.jobId,
                executeCount = buildTask.executeCount ?: LoggerService.executeCount
            )
        )
        return try {
            task.run(buildTask, buildVariables, workspace)
            task.getAllEnv()
        } catch (e: InterruptedException) {
            task.getAllEnv()
        } finally {
            LoggerService.clearTaskContext()
        }
    }

    fun runWithTimeout() {
        val timeout = TaskUtil.getTimeOut(buildTask)
        val executor = Executors.newCachedThreadPool()
        val taskId = buildTask.taskId
        if (taskId != null) {
            TaskExecutorCache.put(taskId, executor)
        }
        val f1 = executor.submit(this)
        try {
            f1.get(timeout, TimeUnit.MINUTES)
                ?: throw TimeoutException("Task[${buildTask.elementName}] timeout: $timeout minutes")
        } catch (ignore: TimeoutException) {
            throw TaskExecuteException(
                errorType = ErrorType.USER,
                errorCode = ErrorCode.USER_TASK_OUTTIME_LIMIT,
                errorMsg = ignore.message ?: "Task[${buildTask.elementName}] timeout: $timeout minutes"
            )
        } finally {
            executor.shutdownNow()
            if (taskId != null) {
                TaskExecutorCache.invalidate(taskId)
                Heartbeat.clearTaskProgress(taskId)
            }
        }
    }

    private fun getAllEnv(): Map<String, String> {
        return task.getAllEnv()
    }

    private fun addMonitorData(monitorDataMap: Map<String, Any>) {
        task.addMonitorData(monitorDataMap)
    }

    private fun getMonitorData(): Map<String, Any> {
        return task.getMonitorData()
    }

    private fun getSensitiveKeys(): Set<String> {
        return task.getSensitiveKeys()
    }

    fun getBuildResult(
        isSuccess: Boolean = true,
        errorMessage: String? = null,
        errorType: String? = null,
        errorCode: Int? = 0
    ): BuildTaskResult {

        val allEnv = getAllEnv()
        val buildResult = mutableMapOf<String, String>()
        val sensitiveKeys = getSensitiveKeys().toMutableSet()
        if (allEnv.isNotEmpty()) {
            allEnv.forEach { (key, value) ->
                if (value.length > PARAM_MAX_LENGTH) {
                    LoggerService.addWarnLine(
                        "Warning, assignment to variable [$key] failed, " +
                            "more than $PARAM_MAX_LENGTH characters(len=${value.length})"
                    )
                    return@forEach
                }
                if (SensitiveValueService.matchSensitiveValue(value)) {
                    LoggerService.addWarnLine("Warning, credentials cannot be assigned to variable[$key]")
                    return@forEach
                }
                buildResult[key] = value
            }
        }

        // 对内置bat脚本执行失败进行监控
        val batRetryTimes = maxOf(BatScriptUtil.retryTimes(), EnvReplaceBatScriptUtil.retryTimes())
        if (batRetryTimes > 0) {
            val extData: MutableMap<String, Any> = getMonitorData()[AtomMonitorData::extData.name]?.let {
                JsonUtil.toMutableMap(it)
            } ?: mutableMapOf()
            extData["task-daemon-bat-auto-retry-times"] = batRetryTimes
            addMonitorData(mapOf(AtomMonitorData::extData.name to extData))
            BatScriptUtil.retryClean()
            EnvReplaceBatScriptUtil.retryClean()
        }
        return BuildTaskResult(
            taskId = buildTask.taskId!!,
            elementId = buildTask.taskId!!,
            containerId = buildVariables.containerHashId,
            elementVersion = buildTask.elementVersion,
            success = isSuccess,
            executeCount = buildTask.executeCount,
            buildResult = buildResult,
            message = errorMessage?.let {
                CommonUtils.interceptStringInLength(
                    string = SensitiveValueService.fixSensitiveContent(it),
                    length = PIPELINE_TASK_MESSAGE_STRING_LENGTH_MAX
                )
            },
            type = buildTask.type,
            errorType = errorType,
            errorCode = errorCode,
            platformCode = task.getPlatformCode(),
            platformErrorCode = task.getPlatformErrorCode(),
            monitorData = getMonitorData(),
            sensitiveKeys = sensitiveKeys.takeIf { it.isNotEmpty() }
        )
    }

    companion object {
        const val PARAM_MAX_LENGTH = 4000 // 流水线参数最大长度
    }
}
