/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 */

package com.tencent.devops.log.service

import com.tencent.devops.log.configuration.LogVisibilityProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LogVisibilityTrackerTest {

    private class InMemoryStore : LogVisibilityStore {
        val data = LinkedHashMap<String, String>()
        var setCalls = 0

        override fun get(key: String): String? = data[key]

        override fun set(key: String, value: String, ttlSeconds: Long) {
            setCalls++
            data[key] = value
        }

        override fun setIfAbsent(key: String, value: String, ttlSeconds: Long): Boolean {
            if (data.containsKey(key)) {
                return false
            }
            data[key] = value
            return true
        }

        override fun delete(key: String) {
            data.remove(key)
        }
    }

    @Test
    fun historicalBuildWithoutFinishKeyIsImmediatelySettled() {
        val store = InMemoryStore()
        val tracker = LogVisibilityTracker(store, LogVisibilityProperties()) { 100_000L }

        assertTrue(
            tracker.isFinishSettled(
                buildId = "b-history",
                tag = "e-1",
                subTag = null,
                containerHashId = null,
                executeCount = 1,
                jobId = null,
                stepId = null
            )
        )
    }

    @Test
    fun newlyFinishedTaskHoldsWithinSettleWindowThenSettles() {
        var now = 10_000L
        val store = InMemoryStore()
        val props = LogVisibilityProperties().apply {
            esSettleWindowMs = 5_000L
            esSettleMaxExtendMs = 15_000L
        }
        val tracker = LogVisibilityTracker(store, props) { now }

        tracker.recordFinish(
            buildId = "b-1",
            tag = "e-1",
            subTag = null,
            containerHashId = "c-1",
            executeCount = 1,
            jobId = "job-1",
            stepId = "step-1",
            finish = true
        )

        // 刚结束时按 tag 或 stepId 查询均处于收敛窗口内
        now = 14_999L
        assertFalse(tracker.isFinishSettled("b-1", "e-1", null, null, 1, null, null))
        assertFalse(tracker.isFinishSettled("b-1", null, null, null, 1, null, "step-1"))

        // 满 5s 后收敛完成
        now = 15_000L
        assertTrue(tracker.isFinishSettled("b-1", "e-1", null, null, 1, null, null))
        assertTrue(tracker.isFinishSettled("b-1", null, null, null, 1, null, "step-1"))
    }

    @Test
    fun lateEsWriteExtendsSettleWindowUpToHardCap() {
        var now = 10_000L
        val store = InMemoryStore()
        val props = LogVisibilityProperties().apply {
            esSettleWindowMs = 5_000L
            esSettleMaxExtendMs = 15_000L
            lastWriteThrottleMs = 500L
        }
        val tracker = LogVisibilityTracker(store, props) { now }

        tracker.recordFinish("b-1", "e-1", null, "c-1", 1, null, null, true)

        // 延迟到达的 ES 写入（t=14s）将收敛截止点推迟到 19s
        now = 14_000L
        tracker.recordBuildWrite("b-1")
        now = 18_999L
        assertFalse(tracker.isFinishSettled("b-1", "e-1", null, null, 1, null, null))
        now = 19_000L
        assertTrue(tracker.isFinishSettled("b-1", "e-1", null, null, 1, null, null))

        // 同构建并行 Job 持续写日志时，不能超过 finishAt + maxExtendMs（25s）
        now = 22_000L
        tracker.recordBuildWrite("b-1")
        now = 24_999L
        assertFalse(tracker.isFinishSettled("b-1", "e-1", null, null, 1, null, null))
        now = 25_000L
        assertTrue(tracker.isFinishSettled("b-1", "e-1", null, null, 1, null, null))
    }

    @Test
    fun secondFinishCallDoesNotResetSettleWindow() {
        var now = 10_000L
        val store = InMemoryStore()
        val props = LogVisibilityProperties().apply {
            esSettleWindowMs = 5_000L
            esSettleMaxExtendMs = 15_000L
        }
        val tracker = LogVisibilityTracker(store, props) { now }

        tracker.recordFinish("b-1", "e-1", null, "c-1", 1, null, null, true)

        // 模拟 10s 后后台异步归档完成、通过 finishLog 更新 ARCHIVED 状态，不应重开收敛窗口
        now = 20_000L
        tracker.recordFinish("b-1", "e-1", null, "c-1", 1, null, null, true)
        assertTrue(tracker.isFinishSettled("b-1", "e-1", null, null, 1, null, null))
    }

    @Test
    fun jobAndBuildScopesMatchQueryScopesAndThrottleWrites() {
        var now = 1_000L
        val store = InMemoryStore()
        val props = LogVisibilityProperties().apply {
            esSettleWindowMs = 5_000L
            lastWriteThrottleMs = 500L
        }
        val tracker = LogVisibilityTracker(store, props) { now }

        // 写入节流：500ms 内多次写入只写 Redis 一次
        tracker.recordBuildWrite("b-1")
        now = 1_200L
        tracker.recordBuildWrite("b-1")
        assertEquals(1, store.setCalls)
        now = 1_500L
        tracker.recordBuildWrite("b-1")
        assertEquals(2, store.setCalls)

        // Job 结束同时覆盖 containerHashId 与 userJobId 查询，不污染整次构建 scope
        tracker.recordFinish("b-1", "", "", "c-9", 2, "job-9", null, true)
        assertFalse(tracker.isFinishSettled("b-1", null, null, "c-9", 2, null, null))
        assertFalse(tracker.isFinishSettled("b-1", null, null, null, 2, "job-9", null))
        assertTrue(tracker.isFinishSettled("b-1", null, null, null, 2, null, null))

        // 重置 finish=false 清理 finish key
        tracker.recordFinish("b-1", "", "", "c-9", 2, "job-9", null, false)
        assertTrue(tracker.isFinishSettled("b-1", null, null, "c-9", 2, null, null))
    }

    @Test
    fun luceneStorageOrZeroWindowDisablesSettleDelay() {
        val store = InMemoryStore()
        val luceneProps = LogVisibilityProperties().apply {
            storageType = "lucene"
            esSettleWindowMs = 5_000L
        }
        val luceneTracker = LogVisibilityTracker(store, luceneProps) { 10_000L }
        assertFalse(luceneTracker.isEnabled())
        luceneTracker.recordFinish("b-1", "e-1", null, "c-1", 1, null, null, true)
        assertTrue(luceneTracker.isFinishSettled("b-1", "e-1", null, null, 1, null, null))

        val disabledProps = LogVisibilityProperties().apply {
            storageType = "elasticsearch"
            esSettleWindowMs = 0L
        }
        val disabledTracker = LogVisibilityTracker(store, disabledProps) { 10_000L }
        assertFalse(disabledTracker.isEnabled())
    }
}
