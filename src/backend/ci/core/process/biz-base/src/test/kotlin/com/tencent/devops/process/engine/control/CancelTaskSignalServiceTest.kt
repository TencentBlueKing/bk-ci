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

import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.process.util.TaskUtils
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class CancelTaskSignalServiceTest {

    private val buildId = "b1"
    private val containerId = "1"
    private val queueKey = TaskUtils.getCancelTaskIdRedisKey(buildId, containerId)
    private val member = TaskUtils.getCancelSignalMember(buildId, containerId)

    /**
     * 对账成功且本地没有该 Job → 热路径不 RPOP。
     */
    @Test
    fun skipQueueWhenLocalMiss() {
        val redisOperation = redis(emptySet())
        val service = CancelTaskSignalService(redisOperation)

        Assertions.assertNull(service.drainCancelTaskIds(buildId, containerId))
        repeat(5) { Assertions.assertNull(service.drainCancelTaskIds(buildId, containerId)) }

        verify(exactly = 0) { redisOperation.rightPop(queueKey) }
        verify(atLeast = 1) { redisOperation.zrange(TaskUtils.CANCEL_SIGNAL_INDEX_KEY, 0, 1999) }
    }

    /**
     * 索引有该 Job：对账进本地后 RPOP（跨 pod 唯一同步路径）。
     */
    @Test
    fun drainAfterReconcileWhenIndexHit() {
        val redisOperation = redis(setOf(member))
        every { redisOperation.rightPop(queueKey) } returnsMany listOf("t1", null)
        val service = CancelTaskSignalService(redisOperation)

        Assertions.assertEquals(setOf("t1"), service.drainCancelTaskIds(buildId, containerId))
        // 读到 "t1" 后再 RPOP 一次得到 null 才结束，所以是 2 次而不是 1 次
        verify(exactly = 2) { redisOperation.rightPop(queueKey) }
    }

    /**
     * 写端 mark 后本机立刻可见，不必等下一轮对账。
     */
    @Test
    fun markSignalVisibleImmediately() {
        val redisOperation = redis(emptySet())
        every { redisOperation.zadd(TaskUtils.CANCEL_SIGNAL_INDEX_KEY, member, any()) } returns true
        every { redisOperation.rightPop(queueKey) } returnsMany listOf("t1", null)
        val service = CancelTaskSignalService(redisOperation)

        Assertions.assertNull(service.drainCancelTaskIds(buildId, containerId))
        service.markCancelSignal(buildId, containerId)

        Assertions.assertEquals(setOf("t1"), service.drainCancelTaskIds(buildId, containerId))
        verify { redisOperation.zadd(TaskUtils.CANCEL_SIGNAL_INDEX_KEY, member, any()) }
    }

    /**
     * clear 后本机不再 RPOP；其它实例靠对账删本地（本测试只验本机）。
     */
    @Test
    fun clearRemovesLocal() {
        val redisOperation = redis(emptySet())
        every { redisOperation.zadd(TaskUtils.CANCEL_SIGNAL_INDEX_KEY, member, any()) } returns true
        every { redisOperation.rightPop(queueKey) } returns null
        val service = CancelTaskSignalService(redisOperation)

        service.drainCancelTaskIds(buildId, containerId)
        service.markCancelSignal(buildId, containerId)
        service.clearCancelSignal(buildId, containerId)

        Assertions.assertNull(service.drainCancelTaskIds(buildId, containerId))
        verify(exactly = 0) { redisOperation.rightPop(queueKey) }
    }

    /**
     * 索引达到快照上限：快照可能不完整，降级为每次 RPOP，
     * 避免 miss 漏取消，也避免 removeIf 清掉本机刚 mark 的成员。
     */
    @Test
    fun degradeWhenIndexSnapshotCapped() {
        val capped = (1..2000).map { "b$it:c1" }.toSet()
        val redisOperation = redis(capped)
        every { redisOperation.rightPop(queueKey) } returns null
        val service = CancelTaskSignalService(redisOperation)

        Assertions.assertNull(service.drainCancelTaskIds(buildId, containerId))
        verify(exactly = 1) { redisOperation.rightPop(queueKey) }
    }

    /**
     * 索引不可用时退回每次心跳 RPOP，不能漏取消；
     * 对账失败后间隔内不再狂重试 ZRANGE，避免故障放大。
     */
    @Test
    fun fallbackToQueueWhenReconcileFails() {
        val redisOperation = mockk<RedisOperation>()
        every {
            redisOperation.zrange(TaskUtils.CANCEL_SIGNAL_INDEX_KEY, any(), any())
        } throws RuntimeException("redis down")
        every { redisOperation.rightPop(queueKey) } returns null
        val service = CancelTaskSignalService(redisOperation)

        repeat(3) { Assertions.assertNull(service.drainCancelTaskIds(buildId, containerId)) }

        verify(atLeast = 3) { redisOperation.rightPop(queueKey) }
        // 3 次心跳都在默认 1s 间隔内：只尝试对账 1 次，其余心跳只降级 RPOP
        verify(exactly = 1) {
            redisOperation.zrange(TaskUtils.CANCEL_SIGNAL_INDEX_KEY, any(), any())
        }
    }

    private fun redis(members: Set<String>): RedisOperation {
        val redisOperation = mockk<RedisOperation>()
        every { redisOperation.zrange(TaskUtils.CANCEL_SIGNAL_INDEX_KEY, any(), any()) } returns members
        every {
            redisOperation.zremoveRangeByScore(TaskUtils.CANCEL_SIGNAL_INDEX_KEY, any(), any())
        } returns 0L
        every { redisOperation.rightPop(any()) } returns null
        every { redisOperation.zadd(any(), any(), any()) } returns true
        return redisOperation
    }
}
