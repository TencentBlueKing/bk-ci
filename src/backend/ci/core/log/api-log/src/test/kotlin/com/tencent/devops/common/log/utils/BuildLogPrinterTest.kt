/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 */

package com.tencent.devops.common.log.utils

import com.tencent.devops.common.log.pojo.enums.LogType
import com.tencent.devops.common.log.pojo.message.LogMessage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class BuildLogPrinterTest {

    @Test
    fun sameBuildIdExecutesInStrictFifoOrder() {
        val executors = BuildLogPrinter.createStripedExecutors(stripeCount = 4, queueCapacity = 64)
        try {
            val buildId = "b-order-check"
            val stripe = BuildLogPrinter.stripeFor(buildId, executors)
            val observed = CopyOnWriteArrayList<String>()
            val done = CountDownLatch(1)

            BuildLogPrinter.submitToStripe(stripe, buildId, critical = true, task = Runnable {
                observed.add("start")
            })
            repeat(20) { idx ->
                BuildLogPrinter.submitToStripe(stripe, buildId, critical = false, task = Runnable {
                    observed.add("line-$idx")
                })
            }
            BuildLogPrinter.submitToStripe(stripe, buildId, critical = true, task = Runnable {
                observed.add("stop")
                done.countDown()
            })

            assertTrue(done.await(5, TimeUnit.SECONDS))
            val expected = buildList {
                add("start")
                repeat(20) { add("line-$it") }
                add("stop")
            }
            assertEquals(expected, observed)
        } finally {
            executors.forEach { it.shutdownNow() }
        }
    }

    @Test
    fun criticalCallFallsBackInlineWhenQueueIsFull() {
        val executors = BuildLogPrinter.createStripedExecutors(stripeCount = 1, queueCapacity = 1)
        val releaseBlocker = CountDownLatch(1)
        val blockerStarted = CountDownLatch(1)
        try {
            val stripe = executors[0]
            BuildLogPrinter.submitToStripe(stripe, "b-full", critical = false, task = Runnable {
                blockerStarted.countDown()
                releaseBlocker.await(5, TimeUnit.SECONDS)
            })
            assertTrue(blockerStarted.await(5, TimeUnit.SECONDS))

            // 占满容量为 1 的队列
            BuildLogPrinter.submitToStripe(stripe, "b-full", critical = false, task = Runnable {})

            val nonCriticalExecuted = CopyOnWriteArrayList<String>()
            BuildLogPrinter.submitToStripe(stripe, "b-full", critical = false, task = Runnable {
                nonCriticalExecuted.add("dropped")
            })

            val criticalExecuted = CopyOnWriteArrayList<String>()
            BuildLogPrinter.submitToStripe(
                stripe = stripe,
                buildId = "b-full",
                critical = true,
                task = Runnable { criticalExecuted.add("stopLog") },
                criticalOfferTimeoutMs = 20L
            )

            assertTrue(nonCriticalExecuted.isEmpty())
            assertEquals(listOf("stopLog"), criticalExecuted)
        } finally {
            releaseBlocker.countDown()
            executors.forEach { it.shutdownNow() }
        }
    }

    @Test
    fun splitLinesHandlesLfCrLfCrAndEmptyLines() {
        assertEquals(listOf("single line"), BuildLogPrinter.splitLines("single line"))
        assertEquals(listOf("a", "", "b"), BuildLogPrinter.splitLines("a\n\nb"))
        assertEquals(listOf("a", "b", "c"), BuildLogPrinter.splitLines("a\r\nb\rc"))
        assertEquals(listOf(""), BuildLogPrinter.splitLines(""))
    }

    @Test
    fun aiErrorMultilineOnlyMarksFirstLineWithAiFlag() {
        val messages = BuildLogPrinter.buildStyledMessages(
            message = "Error: exit code 1\nError message tracking:\n\nBUILD FAILED",
            tag = "e-1",
            containerHashId = "c-1",
            logType = LogType.ERROR,
            executeCount = 1,
            jobId = "j-1",
            stepId = "s-1",
            timestamp = 123456L,
            lineFormatter = BuildLogPrinter::formatAIErrorLine
        )

        assertEquals(
            listOf(
                "##[error]##[ai]Error: exit code 1",
                "##[error]Error message tracking:",
                "##[error]",
                "##[error]BUILD FAILED"
            ),
            messages.map { it.message }
        )
        assertTrue(messages.all { it.timestamp == 123456L && it.logType == LogType.ERROR && it.tag == "e-1" })
        assertTrue(messages.none { it.message.contains("\n") })
    }

    @Test
    fun expandMultilineMarkerMessagesKeepsSingleLineAndPlainMultilineUntouched() {
        val singleBatch = listOf(
            sampleLogMessage("hello"),
            sampleLogMessage("##[error]single error", LogType.ERROR)
        )
        assertSame(singleBatch, BuildLogPrinter.expandMultilineMarkerMessages(singleBatch))

        val plainMultiline = listOf(sampleLogMessage("line1\nline2\nline3"))
        assertSame(plainMultiline, BuildLogPrinter.expandMultilineMarkerMessages(plainMultiline))
    }

    @Test
    fun expandMultilineMarkerMessagesSplitsLegacyPrefixedLines() {
        val errorMsg = sampleLogMessage(
            message = "##[error]##[ai]Error: exit 1\n" +
                "##[error]Error message tracking:\n" +
                "##[error]\n" +
                "##[error]BUILD FAILED",
            logType = LogType.ERROR
        )
        val warnMsg = sampleLogMessage(
            message = "##[warning]w1\r\n##[warning]w2",
            logType = LogType.WARN
        )
        val expanded = BuildLogPrinter.expandMultilineMarkerMessages(listOf(errorMsg, warnMsg))

        assertEquals(
            listOf(
                "##[error]##[ai]Error: exit 1",
                "##[error]Error message tracking:",
                "##[error]",
                "##[error]BUILD FAILED",
                "##[warning]w1",
                "##[warning]w2"
            ),
            expanded.map { it.message }
        )
        assertEquals(List(4) { LogType.ERROR } + List(2) { LogType.WARN }, expanded.map { it.logType })
        assertEquals(List(6) { "e-1" }, expanded.map { it.tag })
        assertEquals(List(6) { "sub-1" }, expanded.map { it.subTag })
        assertEquals(List(6) { 2 }, expanded.map { it.executeCount })
    }

    private fun sampleLogMessage(message: String, logType: LogType = LogType.LOG) = LogMessage(
        message = message,
        timestamp = 1700000000000L,
        tag = "e-1",
        subTag = "sub-1",
        containerHashId = "c-1",
        logType = logType,
        executeCount = 2,
        jobId = "job-1",
        stepId = "step-1"
    )
}
