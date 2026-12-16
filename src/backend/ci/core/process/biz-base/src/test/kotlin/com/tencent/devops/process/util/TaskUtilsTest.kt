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

import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.pojo.element.ElementPostInfo
import com.tencent.devops.common.pipeline.pojo.element.RunCondition
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.process.TestBase
import com.tencent.devops.process.engine.common.VMUtils
import com.tencent.devops.process.engine.pojo.PipelineBuildContainer
import com.tencent.devops.process.engine.pojo.PipelineBuildTask
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class TaskUtilsTest : TestBase() {

    private val taskList = mutableListOf<PipelineBuildTask>()

    private var vmBuildContainer: PipelineBuildContainer =
        genVmBuildContainer(id = firstContainerIdInt, status = BuildStatus.RUNNING)

    @BeforeEach
    override fun setUp() {
        super.setUp()
        vmBuildContainer = genVmBuildContainer(id = firstContainerIdInt, status = BuildStatus.RUNNING)
        taskList.add(genTask(taskId = "e-11", vmContainer = vmBuildContainer)
            .copy(taskSeq = 1, status = BuildStatus.SUCCEED)
        )
        taskList.add(genTask(taskId = "e-12", vmContainer = vmBuildContainer)
            .copy(taskSeq = 2, status = BuildStatus.SUCCEED)
        )
        taskList.add(genTask(taskId = "e-13", vmContainer = vmBuildContainer)
            .copy(taskSeq = 4, status = BuildStatus.QUEUE)
        )
    }

    @Test
    fun getPostTaskAndExecuteFlag() {
        val task = genTask(taskId = "e-12345678901234567890123456789012", vmContainer = vmBuildContainer,
            elementAdditionalOptions = elementAdditionalOptions().copy(elementPostInfo = nullObject))
        Assertions.assertFalse(
            TaskUtils.getPostExecuteFlag(
                task = task, taskList = taskList, isContainerFailed = true, hasFailedTaskInInSuccessContainer = true
            )
        )
    }

    @Test
    fun isStartVMTask() {
        var taskId = "mockId"
        Assertions.assertFalse(
            TaskUtils.isStartVMTask(
                genTask(taskId = taskId, vmContainer = genVmBuildContainer(id = firstContainerIdInt))
            )
        )
        // startVM-xxxx
        taskId = VMUtils.genStartVMTaskId(firstContainerId)
        Assertions.assertTrue(
            TaskUtils.isStartVMTask(
                genTask(taskId = taskId, vmContainer = genVmBuildContainer(id = firstContainerIdInt))
            )
        )
    }

    @Test
    fun getCancelTaskIdRedisKey() {
        Assertions.assertEquals(
            "CANCEL_TASK_IDS_b1_c1",
            TaskUtils.getCancelTaskIdRedisKey("b1", "c1", true)
        )
        Assertions.assertEquals(
            "CANCEL_TASK_IDS_b1_c1_set",
            TaskUtils.getCancelTaskIdRedisKey("b1", "c1", false)
        )
    }

    /**
     * #13581 Job 取消标记需要落到 Job 级 Redis 集合，且与具体插件 ID 解耦。
     */
    @Test
    fun markAndCheckJobCancelFlag() {
        val redisOperation = mockk<RedisOperation>()
        val key = TaskUtils.getCancelTaskIdRedisKey("b1", "c1", false)
        every { redisOperation.addSetValue(key, TaskUtils.JOB_CANCEL_FLAG) } returns true
        every { redisOperation.expire(key, any(), any()) } just runs
        every { redisOperation.hasKey(key) } returns true

        TaskUtils.markJobCancelFlag(redisOperation, "b1", "c1")
        Assertions.assertTrue(TaskUtils.isJobCancelFlag(redisOperation, "b1", "c1"))

        verify { redisOperation.addSetValue(key, TaskUtils.JOB_CANCEL_FLAG) }
        verify { redisOperation.expire(key, any(), any()) }
    }

    @Test
    fun skipAgentClaimKeepsNormalPluginBlockedAndReleasesPost() {
        val container = genVmBuildContainer()
        val normal = genTask(taskId = "e-normal", vmContainer = container)
            .copy(status = BuildStatus.QUEUE_CACHE, taskAtom = "")
        val post = genTask(
            taskId = "e-post",
            vmContainer = container,
            elementAdditionalOptions = elementAdditionalOptions(
                elementPostInfo = ElementPostInfo(
                    postEntryParam = "",
                    postCondition = "",
                    parentElementId = "e-11",
                    parentElementName = "Checkout Spark",
                    parentElementJobIndex = 0
                )
            )
        ).copy(status = BuildStatus.QUEUE_CACHE, taskAtom = "")
        val runningPost = post.copy(status = BuildStatus.RUNNING)
        val evenCancel = genTask(
            taskId = "e-even",
            vmContainer = container,
            elementAdditionalOptions = elementAdditionalOptions(
                runCondition = RunCondition.PRE_TASK_FAILED_EVEN_CANCEL
            )
        ).copy(status = BuildStatus.RUNNING, taskAtom = "")
        val shutdown = genTask(taskId = "stopVM-1", vmContainer = container)
            .copy(status = BuildStatus.QUEUE_CACHE, taskAtom = "dispatchVMShutdownTaskAtom", taskSeq = 1)
        val endPoint = genTask(taskId = VMUtils.genEndPointTaskId(1), vmContainer = container)
            .copy(status = BuildStatus.QUEUE_CACHE, taskAtom = "", taskSeq = 1)

        Assertions.assertFalse(TaskUtils.shouldSkipAgentClaimWhenJobCanceling(normal, jobCanceling = false))
        Assertions.assertTrue(TaskUtils.shouldSkipAgentClaimWhenJobCanceling(normal, jobCanceling = true))
        Assertions.assertFalse(TaskUtils.shouldSkipAgentClaimWhenJobCanceling(post, jobCanceling = true))
        Assertions.assertTrue(TaskUtils.shouldSkipAgentClaimWhenJobCanceling(runningPost, jobCanceling = true))
        Assertions.assertFalse(TaskUtils.shouldSkipAgentClaimWhenJobCanceling(evenCancel, jobCanceling = true))
        Assertions.assertFalse(TaskUtils.shouldSkipAgentClaimWhenJobCanceling(shutdown, jobCanceling = true))
        Assertions.assertFalse(TaskUtils.shouldSkipAgentClaimWhenJobCanceling(endPoint, jobCanceling = true))
    }

    @Test
    fun isJobCancelFlagWhenKeyMissing() {
        val redisOperation = mockk<RedisOperation>()
        every { redisOperation.hasKey(any()) } returns false
        Assertions.assertFalse(TaskUtils.isJobCancelFlag(redisOperation, "b1", "c1"))
    }

    @Test
    fun clearBuildJobCancelFlagsDeletesOriginalKeys() {
        val redisOperation = mockk<RedisOperation>()
        every { redisOperation.delete(any<Collection<String>>(), any()) } just runs
        every { redisOperation.zremove(any(), *anyVararg(), any()) } returns 1L

        TaskUtils.clearBuildJobCancelFlags(redisOperation, "b1", listOf("c1"))

        verify {
            redisOperation.delete(
                match<Collection<String>> { keys ->
                    keys.contains(TaskUtils.getCancelTaskIdRedisKey("b1", "c1", false)) &&
                        keys.contains(TaskUtils.getCancelTaskIdRedisKey("b1", "c1", true)) &&
                        keys.contains(TaskUtils.getCancelSignalSweepKey("b1", "c1"))
                },
                any()
            )
        }
        // 重试前还要清掉取消信号索引，否则新一轮心跳会误命中上一轮的取消
        verify {
            redisOperation.zremove(
                TaskUtils.CANCEL_SIGNAL_INDEX_KEY,
                TaskUtils.getCancelSignalMember("b1", "c1")
            )
        }
    }
}
