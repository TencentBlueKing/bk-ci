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

package com.tencent.devops.common.log.utils

import com.tencent.devops.common.client.Client
import com.tencent.devops.common.log.pojo.enums.LogType
import com.tencent.devops.common.log.pojo.message.LogMessage
import com.tencent.devops.log.api.print.ServiceLogPrintResource
import com.tencent.devops.log.meta.Ansi
import io.github.resilience4j.circuitbreaker.CallNotPermittedException
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry
import org.slf4j.LoggerFactory
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

@Suppress("LongParameterList", "TooManyFunctions")
class BuildLogPrinter(
    private val client: Client,
    private val circuitBreakerRegistry: CircuitBreakerRegistry
) {

    fun addLine(
        buildId: String,
        message: String,
        tag: String,
        containerHashId: String? = null,
        executeCount: Int,
        subTag: String? = null,
        jobId: String?,
        stepId: String?,
        projectId: String? = null,
        pipelineId: String? = null
    ) {
        addStyledLines(
            buildId = buildId,
            message = message,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            logType = LogType.LOG,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            projectId = projectId,
            pipelineId = pipelineId,
            methodName = "addLine"
        ) { _, line -> line }
    }

    fun addLines(
        buildId: String,
        logMessages: List<LogMessage>,
        projectId: String? = null,
        pipelineId: String? = null
    ) {
        try {
            doWithCircuitBreaker(buildId = buildId) {
                genLogPrintPrintResource().addLogMultiLine(
                    buildId = buildId,
                    logMessages = logMessages,
                    projectId = projectId,
                    pipelineId = pipelineId
                )
            }
        } catch (e: CallNotPermittedException) {
            logger.warn("[LOG]|LOG_SERVER_ERROR|causingCircuitBreakerName=${e.causingCircuitBreakerName}|$buildId|")
        } catch (ignore: Exception) {
            logger.error("[$buildId]|addLines error|logMessages=$logMessages", ignore)
        }
    }

    fun addFoldStartLine(
        buildId: String,
        groupName: String,
        tag: String,
        subTag: String? = null,
        containerHashId: String? = null,
        executeCount: Int,
        jobId: String?,
        stepId: String?,
        projectId: String? = null,
        pipelineId: String? = null
    ) = addLine(
        buildId = buildId,
        message = "##[group]$groupName",
        tag = tag,
        subTag = subTag,
        containerHashId = containerHashId,
        executeCount = executeCount,
        jobId = jobId,
        stepId = stepId,
        projectId = projectId,
        pipelineId = pipelineId
    )

    fun addFoldEndLine(
        buildId: String,
        groupName: String,
        tag: String,
        subTag: String? = null,
        containerHashId: String? = null,
        executeCount: Int,
        jobId: String?,
        stepId: String?,
        projectId: String? = null,
        pipelineId: String? = null
    ) = addLine(
        buildId = buildId,
        message = "##[endgroup]$groupName",
        tag = tag,
        subTag = subTag,
        containerHashId = containerHashId,
        executeCount = executeCount,
        jobId = jobId,
        stepId = stepId,
        projectId = projectId,
        pipelineId = pipelineId
    )

    fun addAIErrorLine(
        buildId: String,
        message: String,
        tag: String,
        containerHashId: String? = null,
        executeCount: Int,
        subTag: String? = null,
        jobId: String?,
        stepId: String?,
        projectId: String? = null,
        pipelineId: String? = null
    ) {
        addStyledLines(
            buildId = buildId,
            message = message,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            logType = LogType.ERROR,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            projectId = projectId,
            pipelineId = pipelineId,
            methodName = "addAIErrorLine",
            lineFormatter = ::formatAIErrorLine
        )
    }

    fun addErrorLine(
        buildId: String,
        message: String,
        tag: String,
        containerHashId: String? = null,
        executeCount: Int,
        subTag: String? = null,
        jobId: String?,
        stepId: String?,
        projectId: String? = null,
        pipelineId: String? = null
    ) {
        addStyledLines(
            buildId = buildId,
            message = message,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            logType = LogType.ERROR,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            projectId = projectId,
            pipelineId = pipelineId,
            methodName = "addErrorLine"
        ) { _, line -> "$LOG_ERROR_FLAG$line" }
    }

    fun addDebugLine(
        buildId: String,
        message: String,
        tag: String,
        containerHashId: String? = null,
        executeCount: Int,
        subTag: String? = null,
        jobId: String?,
        stepId: String?,
        projectId: String? = null,
        pipelineId: String? = null
    ) {
        addStyledLines(
            buildId = buildId,
            message = message,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            logType = LogType.DEBUG,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            projectId = projectId,
            pipelineId = pipelineId,
            methodName = "addDebugLine"
        ) { _, line -> "$LOG_DEBUG_FLAG$line" }
    }

    fun addWarnLine(
        buildId: String,
        message: String,
        tag: String,
        containerHashId: String? = null,
        executeCount: Int,
        subTag: String? = null,
        jobId: String?,
        stepId: String?,
        projectId: String? = null,
        pipelineId: String? = null
    ) {
        addStyledLines(
            buildId = buildId,
            message = message,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            logType = LogType.WARN,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            projectId = projectId,
            pipelineId = pipelineId,
            methodName = "addWarnLine"
        ) { _, line -> "$LOG_WARN_FLAG$line" }
    }

    fun addYellowLine(
        buildId: String,
        message: String,
        tag: String,
        containerHashId: String? = null,
        executeCount: Int,
        subTag: String? = null,
        jobId: String?,
        stepId: String?,
        projectId: String? = null,
        pipelineId: String? = null
    ) {
        addStyledLines(
            buildId = buildId,
            message = message,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            logType = LogType.LOG,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            projectId = projectId,
            pipelineId = pipelineId,
            methodName = "addYellowLine"
        ) { _, line -> Ansi().bold().fgYellow().a(line).reset().toString() }
    }

    @Suppress("UNUSED")
    fun addGreenLine(
        buildId: String,
        message: String,
        tag: String,
        containerHashId: String?,
        executeCount: Int,
        subTag: String? = null,
        jobId: String?,
        stepId: String?,
        projectId: String? = null,
        pipelineId: String? = null
    ) {
        addStyledLines(
            buildId = buildId,
            message = message,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            logType = LogType.LOG,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            projectId = projectId,
            pipelineId = pipelineId,
            methodName = "addGreenLine"
        ) { _, line -> Ansi().bold().fgGreen().a(line).reset().toString() }
    }

    fun addRedLine(
        buildId: String,
        message: String,
        tag: String,
        containerHashId: String?,
        executeCount: Int,
        subTag: String? = null,
        jobId: String?,
        stepId: String?,
        projectId: String? = null,
        pipelineId: String? = null
    ) {
        addStyledLines(
            buildId = buildId,
            message = message,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            logType = LogType.LOG,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            projectId = projectId,
            pipelineId = pipelineId,
            methodName = "addRedLine"
        ) { _, line -> Ansi().bold().fgRed().a(line).reset().toString() }
    }

    fun stopLog(
        buildId: String,
        tag: String? = null,
        containerHashId: String? = null,
        executeCount: Int? = null,
        subTag: String? = null,
        jobId: String? = null,
        stepId: String? = null,
        projectId: String? = null,
        pipelineId: String? = null
    ) {
        try {
            doWithCircuitBreaker(buildId = buildId, critical = true) {
                genLogPrintPrintResource().updateLogStatus(
                    buildId = buildId,
                    finished = true,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = containerHashId,
                    executeCount = executeCount,
                    jobId = jobId,
                    stepId = stepId,
                    projectId = projectId,
                    pipelineId = pipelineId
                )
            }
        } catch (ignore: Exception) {
            logger.warn("[$buildId]|stopLog fail", ignore)
        }
    }

    fun startLog(
        buildId: String,
        tag: String?,
        containerHashId: String?,
        executeCount: Int? = null,
        subTag: String? = null,
        jobId: String? = null,
        stepId: String? = null,
        projectId: String? = null,
        pipelineId: String? = null
    ) {
        try {
            doWithCircuitBreaker(buildId = buildId, critical = true) {
                genLogPrintPrintResource().addLogStatus(
                    buildId = buildId,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = containerHashId,
                    executeCount = executeCount,
                    jobId = jobId,
                    stepId = stepId,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    ownerProjectId = projectId,
                    ownerPipelineId = pipelineId
                )
            }
        } catch (ignore: Exception) {
            logger.warn("[$buildId]|startLog fail", ignore)
        }
    }

    private fun addStyledLines(
        buildId: String,
        message: String,
        tag: String,
        subTag: String? = null,
        containerHashId: String? = null,
        logType: LogType,
        executeCount: Int,
        jobId: String?,
        stepId: String?,
        projectId: String? = null,
        pipelineId: String? = null,
        methodName: String,
        lineFormatter: (index: Int, line: String) -> String
    ) {
        try {
            val timestamp = System.currentTimeMillis()
            val logMessages = buildStyledMessages(
                message = message,
                tag = tag,
                subTag = subTag,
                containerHashId = containerHashId,
                logType = logType,
                executeCount = executeCount,
                jobId = jobId,
                stepId = stepId,
                timestamp = timestamp,
                lineFormatter = lineFormatter
            )
            doWithCircuitBreaker(buildId = buildId) {
                if (logMessages.size == 1) {
                    genLogPrintPrintResource().addLogLine(
                        buildId = buildId,
                        logMessage = logMessages[0],
                        projectId = projectId,
                        pipelineId = pipelineId
                    )
                } else {
                    genLogPrintPrintResource().addLogMultiLine(
                        buildId = buildId,
                        logMessages = logMessages,
                        projectId = projectId,
                        pipelineId = pipelineId
                    )
                }
            }
        } catch (e: CallNotPermittedException) {
            logger.warn("[LOG]|LOG_SERVER_ERROR|causingCircuitBreakerName=${e.causingCircuitBreakerName}|$buildId|")
        } catch (ignore: Exception) {
            logger.error("[$buildId]|$methodName error|message=$message", ignore)
        }
    }

    private fun genLogPrintPrintResource(): ServiceLogPrintResource {
        return client.get(ServiceLogPrintResource::class)
    }

    /**
     * 按 buildId 分片到单线程队列异步执行，保证同一构建的 startLog / addLine / stopLog 严格保序。
     * 连接、超时和熔断均在执行器内部消化，不中断构建主流程；
     * 队列满时普通日志行丢弃，关键生命周期调用（startLog / stopLog）短时等待后回退同步执行。
     */
    private fun doWithCircuitBreaker(
        buildId: String,
        critical: Boolean = false,
        action: () -> Unit
    ) {
        val task = Runnable { executeWithCircuitBreaker(buildId, action) }
        submitToStripe(
            stripe = stripeFor(buildId, logCallExecutors),
            buildId = buildId,
            critical = critical,
            task = task
        )
    }

    private fun executeWithCircuitBreaker(buildId: String, action: () -> Unit) {
        try {
            circuitBreakerRegistry.circuitBreaker(javaClass.name).executeCallable {
                action()
            }
        } catch (e: CallNotPermittedException) {
            logger.warn(
                "[LOG]|LOG_SERVER_ERROR|causingCircuitBreakerName=${e.causingCircuitBreakerName}|$buildId|",
                e
            )
        } catch (thrown: Throwable) {
            logger.warn("[$buildId]|build log call failed", thrown)
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(BuildLogPrinter::class.java)
        private const val LOG_CALL_STRIPE_COUNT = 8
        private const val LOG_CALL_QUEUE_SIZE = 2048
        private const val CRITICAL_OFFER_TIMEOUT_MS = 500L

        private val logCallExecutors: Array<ThreadPoolExecutor> = createStripedExecutors(
            stripeCount = LOG_CALL_STRIPE_COUNT,
            queueCapacity = LOG_CALL_QUEUE_SIZE
        )

        internal fun createStripedExecutors(
            stripeCount: Int,
            queueCapacity: Int
        ): Array<ThreadPoolExecutor> = Array(stripeCount) { index ->
            ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                LinkedBlockingQueue(queueCapacity),
                { runnable ->
                    Thread(runnable, "build-log-printer-$index").apply { isDaemon = true }
                },
                ThreadPoolExecutor.AbortPolicy()
            )
        }

        internal fun stripeFor(
            buildId: String,
            executors: Array<ThreadPoolExecutor>
        ): ThreadPoolExecutor {
            val index = (buildId.hashCode() and Int.MAX_VALUE) % executors.size
            return executors[index]
        }

        internal fun submitToStripe(
            stripe: ThreadPoolExecutor,
            buildId: String,
            critical: Boolean,
            task: Runnable,
            criticalOfferTimeoutMs: Long = CRITICAL_OFFER_TIMEOUT_MS
        ) {
            try {
                stripe.execute(task)
            } catch (rejected: RejectedExecutionException) {
                if (!critical) {
                    logger.warn("[$buildId]|drop build log call, async queue is full")
                    return
                }
                val enqueued = try {
                    stripe.prestartCoreThread()
                    stripe.queue.offer(task, criticalOfferTimeoutMs, TimeUnit.MILLISECONDS)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    false
                }
                if (!enqueued) {
                    logger.warn("[$buildId]|critical log call queue full, run inline as fallback")
                    task.run()
                }
            } catch (thrown: Throwable) {
                logger.warn("[$buildId]|submit build log call failed", thrown)
            }
        }

        private const val LOG_DEBUG_FLAG = "##[debug]"

        private const val LOG_ERROR_FLAG = "##[error]"

        private const val LOG_WARN_FLAG = "##[warning]"

        private const val LOG_AI_FLAG = "##[ai]"

        fun splitLines(message: String): List<String> {
            if (message.indexOf('\n') < 0 && message.indexOf('\r') < 0) {
                return listOf(message)
            }
            val lines = mutableListOf<String>()
            var start = 0
            var i = 0
            while (i < message.length) {
                val ch = message[i]
                if (ch == '\r' || ch == '\n') {
                    lines.add(message.substring(start, i))
                    if (ch == '\r' && i + 1 < message.length && message[i + 1] == '\n') {
                        i++
                    }
                    start = i + 1
                }
                i++
            }
            lines.add(message.substring(start))
            return lines
        }

        internal fun buildStyledMessages(
            message: String,
            tag: String,
            subTag: String? = null,
            containerHashId: String? = null,
            logType: LogType,
            executeCount: Int,
            jobId: String?,
            stepId: String?,
            timestamp: Long = System.currentTimeMillis(),
            lineFormatter: (index: Int, line: String) -> String
        ): List<LogMessage> = splitLines(message).mapIndexed { index, line ->
            LogMessage(
                message = lineFormatter(index, line),
                timestamp = timestamp,
                tag = tag,
                subTag = subTag,
                containerHashId = containerHashId ?: "",
                logType = logType,
                executeCount = executeCount,
                jobId = jobId ?: "",
                stepId = stepId ?: ""
            )
        }

        private val MULTILINE_MARKER_REGEX = Regex(
            "(?:\\r\\n|\\r|\\n)##\\[(?:error|warning|warn|debug|info|command)\\]",
            RegexOption.IGNORE_CASE
        )

        /**
         * 兜底展开历史/旧版 Worker 或微服务写入的单条多行带续行 marker 的日志（如 `\n##[error]`），
         * 按逻辑行拆成多条独立 LogMessage 分别分配行号，避免续行 marker 残留。
         */
        fun expandMultilineMarkerMessages(logMessages: List<LogMessage>): List<LogMessage> {
            if (logMessages.none { hasMultilineMarker(it.message) }) {
                return logMessages
            }
            val expanded = ArrayList<LogMessage>(logMessages.size)
            for (msg in logMessages) {
                if (!hasMultilineMarker(msg.message)) {
                    expanded.add(msg)
                    continue
                }
                splitLines(msg.message).forEach { line ->
                    expanded.add(msg.copy(message = line))
                }
            }
            return expanded
        }

        private fun hasMultilineMarker(message: String): Boolean {
            if (message.indexOf('\n') < 0 && message.indexOf('\r') < 0) {
                return false
            }
            return MULTILINE_MARKER_REGEX.containsMatchIn(message)
        }

        internal fun formatAIErrorLine(index: Int, line: String): String =
            if (index == 0) "$LOG_ERROR_FLAG$LOG_AI_FLAG$line" else "$LOG_ERROR_FLAG$line"
    }
}
