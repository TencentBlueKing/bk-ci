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

package com.tencent.devops.process.engine.context

import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.pipeline.enums.StartType
import com.tencent.devops.common.pipeline.pojo.BuildParameters
import com.tencent.devops.process.TestBase
import com.tencent.devops.process.engine.cfg.BuildIdGenerator
import com.tencent.devops.process.engine.cfg.PipelineIdGenerator
import com.tencent.devops.process.pojo.app.StartBuildContext
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.container.VMBuildContainer
import com.tencent.devops.common.pipeline.enums.BuildScriptType
import com.tencent.devops.common.pipeline.enums.DependOnType
import com.tencent.devops.common.pipeline.option.JobControlOption
import com.tencent.devops.common.pipeline.pojo.StagePauseCheck
import com.tencent.devops.common.pipeline.pojo.StageReviewGroup
import com.tencent.devops.common.pipeline.pojo.element.ElementAdditionalOptions
import com.tencent.devops.common.pipeline.pojo.element.ElementPostInfo
import com.tencent.devops.common.pipeline.pojo.element.RunCondition
import com.tencent.devops.common.pipeline.pojo.element.agent.LinuxScriptElement
import com.tencent.devops.process.utils.PIPELINE_RETRY_ALL_FAILED_CONTAINER
import com.tencent.devops.process.utils.PIPELINE_RETRY_COUNT
import com.tencent.devops.process.utils.PIPELINE_RETRY_MATRIX_GROUP_ID
import com.tencent.devops.process.utils.PIPELINE_RETRY_RUNNING_BUILD
import com.tencent.devops.process.utils.PIPELINE_RETRY_START_TASK_ID
import com.tencent.devops.process.utils.PIPELINE_RETRY_TASK_IN_CONTAINER_ID
import com.tencent.devops.process.utils.PIPELINE_RETRY_TASK_IN_STAGE_ID
import com.tencent.devops.process.utils.PIPELINE_SKIP_FAILED_TASK
import com.tencent.devops.process.utils.PIPELINE_START_CHANNEL
import com.tencent.devops.process.utils.PIPELINE_START_PARENT_BUILD_ID
import com.tencent.devops.process.utils.PIPELINE_START_PARENT_BUILD_TASK_ID
import com.tencent.devops.process.utils.PIPELINE_START_TYPE
import com.tencent.devops.process.utils.PIPELINE_START_USER_ID
import com.tencent.devops.process.utils.PIPELINE_START_USER_NAME
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class StartBuildContextTest : TestBase() {

    private val params = mutableMapOf<String, String>()
    private val projectId = "projectId"
    private val pipelineId = PipelineIdGenerator().getNextId()
    private val buildId = BuildIdGenerator().getNextId()
    private val version = 1

    @BeforeEach
    fun setUp2() {
        params.clear()
        params[PIPELINE_START_USER_NAME] = "your name"
        params[PIPELINE_START_USER_ID] = "id123"
        params[PIPELINE_START_TYPE] = StartType.MANUAL.name
        params[PIPELINE_RETRY_START_TASK_ID] = "e-12345678901234567890123456789012"
        params[PIPELINE_RETRY_COUNT] = "1"
        params[PIPELINE_START_PARENT_BUILD_ID] = "1"
        params[PIPELINE_START_PARENT_BUILD_TASK_ID] = "12"
        params[PIPELINE_START_CHANNEL] = ChannelCode.BS.name
    }

    @Test
    fun needSkipWhenStageFailRetry() {
        params.remove(PIPELINE_RETRY_START_TASK_ID)
        params.remove(PIPELINE_RETRY_COUNT)
        val context = initDefaultStartBuildContext()
        Assertions.assertEquals(params, context.variables)
        val stage = genStages(stageSize = 2, jobSize = 2, elementSize = 2, needFinally = false)[1]
        val needSkipWhenStageFailRetry = context.needSkipWhenStageFailRetry(stage)
        println("needSkipWhenStageFailRetry=$needSkipWhenStageFailRetry")
        Assertions.assertEquals(false, needSkipWhenStageFailRetry)
    }

    @Test
    fun needSkipWhenTaskRetryPriorFinishedStage() {
        // 任务级重试后续 Stage 时，前序已完成 Stage 必须整段跳过，避免 checkIn 被清空后再次审核
        val stages = genStages(stageSize = 2, jobSize = 1, elementSize = 2, needFinally = false)
        val stage1 = stages[1]
        val stage2 = stages[2]
        stage1.status = BuildStatus.SUCCEED.name
        stage1.checkIn = StagePauseCheck(
            manualTrigger = true,
            status = BuildStatus.REVIEW_PROCESSED.name,
            reviewGroups = mutableListOf(
                StageReviewGroup(id = "g1", name = "生产", reviewers = listOf("u1"), status = "PROCESS")
            )
        )
        stage2.status = BuildStatus.FAILED.name
        params[PIPELINE_RETRY_START_TASK_ID] = stage2.containers[0].elements[0].id!!
        params[PIPELINE_RETRY_TASK_IN_STAGE_ID] = stage2.id!!
        val context = initDefaultStartBuildContext()

        Assertions.assertEquals(false, context.isRetryTargetStage(stage1))
        Assertions.assertEquals(true, context.isRetryTargetStage(stage2))
        Assertions.assertEquals(false, context.allowResetStageReview())
        Assertions.assertEquals(true, context.needSkipWhenStageFailRetry(stage1))
        Assertions.assertEquals(true, context.hasCompletedStageReview(stage1))
        // 目标 Stage 即使已失败、且尚未打上 reached 标记，也不能被跳过
        Assertions.assertEquals(false, context.needSkipWhenStageFailRetry(stage2))

        // 到达目标 Stage 后不再跳过，且允许重置审核（只作用于目标及之后）
        context.reachedRetryTargetStage = true
        Assertions.assertEquals(false, context.needSkipWhenStageFailRetry(stage2))
        Assertions.assertEquals(true, context.allowResetStageReview())
    }

    @Test
    fun needSkipWhenStageRetryResidualCanceledStage() {
        // 上一次构建被取消时，未下发的 Stage 同样会被标记 CANCELED。重试时不能把它当作已完成而整段跳过，
        // 否则它会带着残留的 CANCELED 参与 Stage 状态聚合，使构建无论重试多少次都停在取消态
        val stages = genStages(stageSize = 3, jobSize = 1, elementSize = 2, needFinally = false)
        val target = stages[1]
        val ranAndCanceled = stages[2]
        val neverRan = stages[3]
        target.status = BuildStatus.CANCELED.name
        ranAndCanceled.status = BuildStatus.CANCELED.name
        ranAndCanceled.containers.forEach { it.status = BuildStatus.CANCELED.name }
        neverRan.status = BuildStatus.CANCELED.name
        neverRan.containers.forEach { it.status = null }
        params[PIPELINE_RETRY_START_TASK_ID] = target.id!!
        val context = initDefaultStartBuildContext()
        context.reachedRetryTargetStage = true

        Assertions.assertEquals(true, context.stageRetry)
        // 重试目标本身不跳过
        Assertions.assertEquals(false, context.needSkipWhenStageFailRetry(target))
        // 真的跑过又被取消的 Stage 维持原有跳过行为
        Assertions.assertEquals(true, context.needSkipWhenStageFailRetry(ranAndCanceled))
        // 上一轮压根没下发的 Stage 必须重跑
        Assertions.assertEquals(false, context.needSkipWhenStageFailRetry(neverRan))
    }

    @Test
    fun needSkipWhenTaskRetryPriorReviewedEvenIfStatusNotFinish() {
        // status 未落成终态时，只要准入审核已完成，前序 Stage 仍跳过
        val stages = genStages(stageSize = 2, jobSize = 1, elementSize = 1, needFinally = false)
        val stage1 = stages[1]
        val stage2 = stages[2]
        stage1.status = BuildStatus.QUEUE.name
        stage1.checkIn = StagePauseCheck(
            manualTrigger = true,
            reviewGroups = mutableListOf(
                StageReviewGroup(id = "g1", name = "生产", status = "PROCESS")
            )
        )
        params[PIPELINE_RETRY_START_TASK_ID] = stage2.containers[0].elements[0].id!!
        val context = initDefaultStartBuildContext()
        Assertions.assertEquals(true, context.hasCompletedStageReview(stage1))
        Assertions.assertEquals(true, context.needSkipWhenStageFailRetry(stage1))
        // 未传 TASK_IN_STAGE_ID 时，按插件 id 扫描仍能识别目标 Stage
        Assertions.assertEquals(true, context.isRetryTargetStage(stage2))
    }

    /**
     * 用 run 脚本只模拟执行关系：父脚本成功，依赖脚本是「仅取消/超时时才跑」且保持 UNEXEC。
     * 对后续 Stage 的失败脚本做任务级跳过时：
     * - 旧逻辑会走进准备 Stage 刷新 UNEXEC，清空 checkIn 再次审核
     * - 修复后必须整段跳过准备 Stage
     */
    @Test
    fun reproduceTaskRetryUnexecPostOnPriorReviewedStage() {
        val stages = genStages(stageSize = 2, jobSize = 1, elementSize = 1, needFinally = false)
        val prepare = stages[1]
        val publish = stages[2]
        val parent = linuxRun(
            name = "父任务",
            id = "e-parent-run",
            script = "echo parent-ok",
            status = BuildStatus.SUCCEED.name
        )
        val post = linuxRun(
            name = "仅取消或超时时执行",
            id = "e-post-run",
            script = "echo post-on-cancel",
            status = BuildStatus.UNEXEC.name,
            additionalOptions = elementAdditionalOptions(
                runCondition = RunCondition.PARENT_TASK_CANCELED_OR_TIMEOUT,
                elementPostInfo = ElementPostInfo(
                    postEntryParam = "",
                    postCondition = "canceledOrTimeOut()",
                    parentElementId = parent.id!!,
                    parentElementName = parent.name,
                    parentElementJobIndex = 0
                )
            )
        )
        val skipTask = linuxRun(
            name = "故意失败后点跳过",
            id = "e-skip-run",
            script = "exit 1",
            status = BuildStatus.FAILED.name
        )
        prepare.containers[0].elements = listOf(parent, post)
        publish.containers[0].elements = listOf(skipTask)
        prepare.status = BuildStatus.SUCCEED.name
        prepare.checkIn = StagePauseCheck(
            manualTrigger = true,
            status = BuildStatus.REVIEW_PROCESSED.name,
            reviewGroups = mutableListOf(
                StageReviewGroup(id = "g1", name = "生产", reviewers = listOf("u1"), status = "PROCESS")
            )
        )
        params[PIPELINE_RETRY_START_TASK_ID] = skipTask.id!!
        params[PIPELINE_RETRY_TASK_IN_STAGE_ID] = publish.id!!
        params[PIPELINE_SKIP_FAILED_TASK] = true.toString()
        val context = initDefaultStartBuildContext()

        // 内层脏点：UNEXEC 既不是成功也不是失败，准备 Stage 一旦走进去就会 refresh 这条依赖脚本
        val postStatus = BuildStatus.parse(post.status)
        Assertions.assertEquals(false, postStatus.isSuccess())
        Assertions.assertEquals(false, postStatus.isFailure())
        Assertions.assertEquals(true, context.needSkipTaskWhenRetry(prepare, prepare.containers[0], post.id))

        // 修复后：整段跳过准备，不再走 resetBuildOption
        Assertions.assertEquals(false, context.isRetryTargetStage(prepare))
        Assertions.assertEquals(true, context.isRetryTargetStage(publish))
        Assertions.assertEquals(true, context.hasCompletedStageReview(prepare))
        Assertions.assertEquals(true, context.needSkipWhenStageFailRetry(prepare))
        Assertions.assertEquals(false, context.allowResetStageReview())
        Assertions.assertEquals(false, context.needSkipWhenStageFailRetry(publish))
    }

    @Test
    fun needSkipCompletedContainerWhenRetryEarlierFailedJob() {
        // 同 Stage：executeCount 更高的 Job 已成功/跳过，再重试更早一轮失败 Job 时不得刷新已完成 Job
        val stage = genStages(stageSize = 1, jobSize = 2, elementSize = 2, needFinally = false)[1]
        val completedJob = stage.containers[0]
        val failedJob = stage.containers[1]
        completedJob.status = BuildStatus.SUCCEED.name
        failedJob.status = BuildStatus.FAILED.name
        params[PIPELINE_RETRY_START_TASK_ID] = failedJob.elements[0].id!!
        params[PIPELINE_RETRY_TASK_IN_STAGE_ID] = stage.id!!
        val context = initDefaultStartBuildContext()

        Assertions.assertEquals(true, context.needSkipCompletedContainerWhenTaskRetry(stage, completedJob))
        Assertions.assertEquals(false, context.needSkipCompletedContainerWhenTaskRetry(stage, failedJob))
        // #2318 路径保持：已完成 Job 不是失败/取消，needSkipContainerWhenFailRetry 仍为 false
        Assertions.assertEquals(false, context.needSkipContainerWhenFailRetry(stage, completedJob))
        Assertions.assertEquals(true, context.needSkipContainerWhenFailRetry(stage, failedJob))

        // 手动跳过（无 dependOn）视为已完成，不再刷新；CANCELED 不走本函数，留给失败/取消路径
        completedJob.status = BuildStatus.SKIP.name
        Assertions.assertEquals(true, context.needSkipCompletedContainerWhenTaskRetry(stage, completedJob))
        completedJob.status = BuildStatus.CANCELED.name
        Assertions.assertEquals(false, context.needSkipCompletedContainerWhenTaskRetry(stage, completedJob))
    }

    @Test
    fun needSkipCompletedContainerKeepsDependOnSkipRerunAndStageRetry() {
        val stage = genStages(stageSize = 1, jobSize = 2, elementSize = 1, needFinally = false)[1]
        val skippedDependOn = stage.containers[0] as VMBuildContainer
        val retryJob = stage.containers[1]
        skippedDependOn.status = BuildStatus.SKIP.name
        skippedDependOn.jobControlOption = JobControlOption(
            dependOnType = DependOnType.ID,
            dependOnId = listOf(retryJob.id ?: "job-retry")
        )
        retryJob.status = BuildStatus.FAILED.name
        params[PIPELINE_RETRY_START_TASK_ID] = retryJob.elements[0].id!!
        val taskRetryContext = initDefaultStartBuildContext()
        Assertions.assertEquals(
            false,
            taskRetryContext.needSkipCompletedContainerWhenTaskRetry(stage, skippedDependOn)
        )

        // Stage 级重试：已成功 Job 仍由 #3138 isRetryFailedContainer 决定，不走本跳过
        params[PIPELINE_RETRY_START_TASK_ID] = stage.id!!
        skippedDependOn.status = BuildStatus.SUCCEED.name
        val stageRetryContext = initDefaultStartBuildContext()
        Assertions.assertEquals(
            false,
            stageRetryContext.needSkipCompletedContainerWhenTaskRetry(stage, skippedDependOn)
        )
    }

    @Test
    fun isRetryFailedContainerKeepsMatrixParentWhenChildrenNeedRetry() {
        val canceledChild = NormalContainer(
            id = "1001",
            containerId = "1001",
            name = "matrix-job (os=linux)",
            status = BuildStatus.CANCELED.name,
            elements = emptyList()
        )
        val failedChild = NormalContainer(
            id = "1002",
            containerId = "1002",
            name = "matrix-job (os=windows)",
            status = BuildStatus.FAILED.name,
            elements = emptyList()
        )
        val unexecChild = NormalContainer(
            id = "1003",
            containerId = "1003",
            name = "matrix-job (os=macos)",
            status = BuildStatus.UNEXEC.name,
            elements = emptyList()
        )
        val successChild = NormalContainer(
            id = "1004",
            containerId = "1004",
            name = "matrix-job (os=freebsd)",
            status = BuildStatus.SUCCEED.name,
            elements = emptyList()
        )
        val skipChild = NormalContainer(
            id = "1005",
            containerId = "1005",
            name = "matrix-job (os=solaris)",
            status = BuildStatus.SKIP.name,
            elements = emptyList()
        )
        val matrixParent = NormalContainer(
            id = "2",
            containerId = "2",
            name = "matrix-job",
            status = BuildStatus.SUCCEED.name,
            matrixGroupFlag = true,
            elements = emptyList(),
            groupContainers = mutableListOf(canceledChild)
        )
        val successJob = NormalContainer(
            id = "1",
            containerId = "1",
            name = "normal-job",
            status = BuildStatus.SUCCEED.name,
            elements = emptyList()
        )
        val failedJob = NormalContainer(
            id = "3",
            containerId = "3",
            name = "failed-job",
            status = BuildStatus.FAILED.name,
            elements = emptyList()
        )
        val unexecJob = NormalContainer(
            id = "4",
            containerId = "4",
            name = "unexec-job",
            status = BuildStatus.UNEXEC.name,
            elements = emptyList()
        )
        val stage = Stage(id = "stage-2", containers = listOf(successJob, matrixParent, failedJob, unexecJob))
        params[PIPELINE_RETRY_START_TASK_ID] = stage.id!!
        params[PIPELINE_RETRY_ALL_FAILED_CONTAINER] = true.toString()
        val context = initDefaultStartBuildContext()

        // 普通 Job：成功跳过；失败/未下发与 isRetryFailedContainerTarget 一致，都要重试
        Assertions.assertEquals(true, context.isRetryFailedContainer(stage, successJob))
        Assertions.assertEquals(false, context.isRetryFailedContainer(stage, failedJob))
        Assertions.assertEquals(false, context.isRetryFailedContainer(stage, unexecJob))

        // 父壳 SUCCEED 但有取消/失败/未下发子 Job 时都不能跳过（与矩阵批量同一口径）
        Assertions.assertEquals(false, context.isRetryFailedContainer(stage, matrixParent))
        matrixParent.groupContainers = mutableListOf(failedChild, successChild)
        Assertions.assertEquals(false, context.isRetryFailedContainer(stage, matrixParent))
        matrixParent.groupContainers = mutableListOf(unexecChild, successChild)
        Assertions.assertEquals(false, context.isRetryFailedContainer(stage, matrixParent))

        // 子 Job 全部为成功类（SUCCEED/SKIP）时父壳可以跳过
        matrixParent.groupContainers = mutableListOf(successChild, skipChild)
        Assertions.assertEquals(true, context.isRetryFailedContainer(stage, matrixParent))

        // 模型缺 groupContainers 时，单靠父壳状态会判跳过，需 RuntimeService 用 DB 子容器兜底
        matrixParent.groupContainers = mutableListOf()
        Assertions.assertEquals(true, context.isRetryFailedContainer(stage, matrixParent))

        // 模型丢 matrixGroupFlag，但 groupContainers 仍有取消子 Job → 不能跳过
        matrixParent.matrixGroupFlag = null
        matrixParent.status = BuildStatus.SUCCEED.name
        matrixParent.groupContainers = mutableListOf(canceledChild)
        Assertions.assertEquals(false, context.isRetryFailedContainer(stage, matrixParent))

        // 父壳自身已是取消态时本来就不会被「成功跳过」逻辑拦住
        matrixParent.matrixGroupFlag = true
        matrixParent.status = BuildStatus.CANCELED.name
        matrixParent.groupContainers = mutableListOf(canceledChild)
        Assertions.assertEquals(false, context.isRetryFailedContainer(stage, matrixParent))
    }

    @Test
    fun isRetryMatrixGroupMatchesIdContainerIdOrHashId() {
        val matrixParent = NormalContainer(
            id = "2",
            containerId = "2",
            containerHashId = "c-hash-2",
            name = "matrix-job",
            matrixGroupFlag = true,
            elements = emptyList()
        )
        params[PIPELINE_RETRY_MATRIX_GROUP_ID] = "2"
        Assertions.assertEquals(true, initDefaultStartBuildContext().isRetryMatrixGroup(matrixParent))

        params[PIPELINE_RETRY_MATRIX_GROUP_ID] = "c-hash-2"
        Assertions.assertEquals(true, initDefaultStartBuildContext().isRetryMatrixGroup(matrixParent))

        params[PIPELINE_RETRY_MATRIX_GROUP_ID] = "other"
        Assertions.assertEquals(false, initDefaultStartBuildContext().isRetryMatrixGroup(matrixParent))
    }

    @Test
    fun shouldSkipRefreshWhenRetryRunningKeepsCascadeDependOn() {
        val jobA = NormalContainer(
            id = "1",
            enableSkip = false,
            conditions = null,
            jobId = "job_a",
            jobControlOption = JobControlOption()
        )
        val jobB = NormalContainer(
            id = "2",
            enableSkip = false,
            conditions = null,
            jobId = "job_b",
            jobControlOption = JobControlOption(
                dependOnType = DependOnType.ID,
                dependOnId = listOf("job_a"),
                dependOnContainerId2JobIds = mapOf("1" to "job_a")
            )
        )
        val jobC = NormalContainer(
            id = "3",
            enableSkip = false,
            conditions = null,
            jobId = "job_c",
            jobControlOption = JobControlOption(
                dependOnType = DependOnType.ID,
                dependOnId = listOf("job_b"),
                dependOnContainerId2JobIds = mapOf("2" to "job_b")
            )
        )
        val other = NormalContainer(
            id = "4",
            enableSkip = false,
            conditions = null,
            jobId = "job_other",
            jobControlOption = JobControlOption()
        )
        val stage = Stage(id = "stage-1", containers = listOf(jobA, jobB, jobC, other))
        params[PIPELINE_RETRY_RUNNING_BUILD] = true.toString()
        params[PIPELINE_RETRY_TASK_IN_CONTAINER_ID] = "1"
        params[PIPELINE_RETRY_TASK_IN_STAGE_ID] = "stage-1"
        val context = initDefaultStartBuildContext()

        Assertions.assertEquals(false, context.shouldSkipRefreshWhenRetryRunning(stage, jobA))
        Assertions.assertEquals(false, context.shouldSkipRefreshWhenRetryRunning(stage, jobB))
        Assertions.assertEquals(false, context.shouldSkipRefreshWhenRetryRunning(stage, jobC))
        Assertions.assertEquals(true, context.shouldSkipRefreshWhenRetryRunning(stage, other))
    }

    @Test
    fun needSkipContainerWhenFailRetry() {
        params[PIPELINE_RETRY_COUNT] = "abc"
        var context = initDefaultStartBuildContext()
        Assertions.assertEquals(params, context.variables)
        Assertions.assertEquals(context.executeCount, 1)

        params[PIPELINE_RETRY_COUNT] = "2"
        context = initDefaultStartBuildContext()
        Assertions.assertEquals(context.executeCount, params[PIPELINE_RETRY_COUNT].toString().toInt() + 1)

        params[PIPELINE_START_CHANNEL] = ChannelCode.AM.name
        context = initDefaultStartBuildContext()
        Assertions.assertEquals(ChannelCode.AM, context.channelCode)
        params.remove(PIPELINE_START_CHANNEL)

        context = initDefaultStartBuildContext()
        Assertions.assertEquals(ChannelCode.BS, context.channelCode)

        val stage = genStages(stageSize = 2, jobSize = 2, elementSize = 2, needFinally = false)[1]
        val container = stage.containers[0]
        val needSkipContainerWhenFailRetry = context.needSkipContainerWhenFailRetry(stage, container)
        println("needSkipContainerWhenFailRetry=$needSkipContainerWhenFailRetry")
        Assertions.assertEquals(false, needSkipContainerWhenFailRetry)
    }

    private fun initDefaultStartBuildContext(): StartBuildContext {
        val pipelineParamMap: MutableMap<String, BuildParameters> = params.toList().associate {
            it.first to BuildParameters(key = it.first, value = it.second)
        }.toMutableMap()
        return StartBuildContext.init(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            resourceVersion = version,
            versionName = null,
            realStartParamKeys = emptyList(),
            modelStr = "",
            pipelineParamMap = pipelineParamMap,
            currentBuildNo = null,
            triggerReviewers = null,
            debug = true,
            yamlVersion = "v3.0"
        )
    }

    private fun linuxRun(
        name: String,
        id: String,
        script: String,
        status: String? = null,
        additionalOptions: ElementAdditionalOptions? = null
    ) = LinuxScriptElement(
        name = name,
        id = id,
        status = status,
        scriptType = BuildScriptType.SHELL,
        script = script,
        continueNoneZero = false,
        additionalOptions = additionalOptions
    )

    @Test
    fun needSkipTaskWhenRetry() {
        val context = initDefaultStartBuildContext()
        Assertions.assertEquals(params, context.variables)
        val stage = genStages(stageSize = 2, jobSize = 2, elementSize = 2, needFinally = false)[1]
        val container = stage.containers[0]
        val needSkipTaskWhenRetry = context.needSkipTaskWhenRetry(stage, container, taskId = "1")
        println("needSkipTaskWhenRetry=$needSkipTaskWhenRetry")
        Assertions.assertEquals(true, needSkipTaskWhenRetry)
        // 确认id不是当前要跳过的插件
        val element211 = stage.containers[0].elements[0]
        Assertions.assertEquals(false, context.inSkipStage(stage, element211))
    }

    @Test
    fun needSkipTaskWhenRetrySkip() {
        // 跳过Stage-2下所有失败插件
        params[PIPELINE_RETRY_START_TASK_ID] = "stage-2"
        params[PIPELINE_SKIP_FAILED_TASK] = true.toString()

        val stage2Context = initDefaultStartBuildContext()
        Assertions.assertEquals(params, stage2Context.variables)
        val stages = genStages(stageSize = 2, jobSize = 2, elementSize = 2, needFinally = false)
        val stage1 = stages[1]
        val stage2 = stages[2]
        val container1 = stage1.containers[0]
        val container2 = stage2.containers[0]

        var needSkipTaskWhenRetrySkip = stage2Context.needSkipTaskWhenRetry(
            stage = stage2, container = container1, taskId = container1.elements[0].id
        )
        println("needSkipTaskWhenRetrySkip=$needSkipTaskWhenRetrySkip")
        Assertions.assertEquals(false, needSkipTaskWhenRetrySkip)

        needSkipTaskWhenRetrySkip = stage2Context.needSkipTaskWhenRetry(
            stage = stage1, container = container1, taskId = container1.elements[0].id
        )
        println("needSkipTaskWhenRetrySkip=$needSkipTaskWhenRetrySkip")
        Assertions.assertEquals(true, needSkipTaskWhenRetrySkip)

        // 指定跳过插件是 Stage-1 里的 插件
        params[PIPELINE_RETRY_START_TASK_ID] = stage1.containers[0].elements[0].id!!
        params[PIPELINE_SKIP_FAILED_TASK] = true.toString()
        val skipElement = initDefaultStartBuildContext()
        needSkipTaskWhenRetrySkip = skipElement.needSkipTaskWhenRetry(
            stage = stages[2], container = container2, taskId = container2.elements[0].id
        )
        println("needSkipTaskWhenRetrySkip=$needSkipTaskWhenRetrySkip")
        Assertions.assertEquals(true, needSkipTaskWhenRetrySkip)
    }

    @Test
    fun needSkipTaskWhenRetryRerunDownstream() {
        // 单插件失败重试（skipFailedTask=false）：被重试插件之后、同Job内的后续插件需要一并重排（不跳过）
        val stages = genStages(stageSize = 2, jobSize = 2, elementSize = 3, needFinally = false)
        val stage = stages[1]
        val container = stage.containers[0]
        val parallelContainer = stage.containers[1] // 同stage的并行Job
        // 指定要重试的插件为容器中间那个
        params[PIPELINE_RETRY_START_TASK_ID] = container.elements[1].id!!
        val context = initDefaultStartBuildContext()

        // 被重试插件本身：不跳过
        Assertions.assertEquals(
            false, context.needSkipTaskWhenRetry(stage, container, container.elements[1].id)
        )
        // 被重试插件之前的插件：保持原逻辑，跳过
        Assertions.assertEquals(
            true, context.needSkipTaskWhenRetry(stage, container, container.elements[0].id)
        )
        // 被重试插件之后的插件：新逻辑，需要重排（不跳过），以便重新评估运行条件
        Assertions.assertEquals(
            false, context.needSkipTaskWhenRetry(stage, container, container.elements[2].id)
        )
        // 其它并行Job的插件：不受影响，仍跳过
        Assertions.assertEquals(
            true, context.needSkipTaskWhenRetry(stage, parallelContainer, parallelContainer.elements[0].id)
        )
    }

    @Test
    fun needSkipTaskWhenSkipRerunDownstream() {
        // 单插件跳过（skipFailedTask=true）：与重试对称，被跳过插件之后、同Job内的后续插件需要一并重排（不跳过）
        params[PIPELINE_SKIP_FAILED_TASK] = true.toString()
        val stages = genStages(stageSize = 2, jobSize = 2, elementSize = 3, needFinally = false)
        val stage = stages[1]
        val container = stage.containers[0]
        val parallelContainer = stage.containers[1]
        // 指定要跳过的插件为容器中间那个
        params[PIPELINE_RETRY_START_TASK_ID] = container.elements[1].id!!
        val context = initDefaultStartBuildContext()

        // 被跳过插件本身：不属于"重试时跳过"（其SKIP由inSkipStage处理）
        Assertions.assertEquals(
            false, context.needSkipTaskWhenRetry(stage, container, container.elements[1].id)
        )
        // 被跳过插件之前的插件：保持原逻辑，跳过
        Assertions.assertEquals(
            true, context.needSkipTaskWhenRetry(stage, container, container.elements[0].id)
        )
        // 被跳过插件之后的插件：新逻辑，需要重排（不跳过），据此重新评估运行条件
        Assertions.assertEquals(
            false, context.needSkipTaskWhenRetry(stage, container, container.elements[2].id)
        )
        // 其它并行Job的插件：不受影响，仍跳过
        Assertions.assertEquals(
            true, context.needSkipTaskWhenRetry(stage, parallelContainer, parallelContainer.elements[0].id)
        )
    }

    @Test
    fun inSkipStage() {
        // 跳过Stage-2下所有失败插件
        params[PIPELINE_RETRY_START_TASK_ID] = "stage-2"
        params[PIPELINE_SKIP_FAILED_TASK] = true.toString()

        val stage2Context = initDefaultStartBuildContext()
        Assertions.assertEquals(params, stage2Context.variables)
        val stages = genStages(stageSize = 2, jobSize = 2, elementSize = 2, needFinally = false)
        val stage1 = stages[1]
        val stage2 = stages[2]
        // 在重试要跳过的Stage-2里面
        stage2.containers.forEach { c ->
            c.elements.forEach { e ->
                e.status = BuildStatus.FAILED.name
                Assertions.assertEquals(true, stage2Context.inSkipStage(stage2, e))
            }
        }

        // Stage-1的不受影响
        stage1.containers.forEach { c ->
            c.elements.forEach { e ->
                e.status = BuildStatus.FAILED.name
                Assertions.assertEquals(false, stage2Context.inSkipStage(stage1, e))
            }
        }

        // 指定跳过插件是 Stage-1 里 插件
        params[PIPELINE_RETRY_START_TASK_ID] = stage1.containers[0].elements[0].id!!
        params[PIPELINE_SKIP_FAILED_TASK] = true.toString()
        val skipElement = initDefaultStartBuildContext()
        // Stage-2 的插件不在重试时跳过的Stage内范围
        stage2.containers.forEach { c ->
            c.elements.forEach { e ->
                e.status = BuildStatus.FAILED.name
                Assertions.assertEquals(false, skipElement.inSkipStage(stage2, e))
            }
        }

        // Stage-1 里面只有指定的跳过插件
        stage1.containers.forEach { c ->
            c.elements.forEach { e ->
                e.status = BuildStatus.FAILED.name
                if (e.id == params[PIPELINE_RETRY_START_TASK_ID]) {
                    println("Stage-1 里面只有指定的跳过插件: ${stage1.id}, ${e.id}")
                    Assertions.assertEquals(true, skipElement.inSkipStage(stage1, e))
                } else {
                    Assertions.assertEquals(false, skipElement.inSkipStage(stage1, e))
                }
            }
        }
    }

    @Test
    fun refreshRuntimeStartOnlyOnWholeRetry() {
        val stages = genStages(stageSize = 2, jobSize = 2, elementSize = 2, needFinally = true)
        val stage1 = stages[1]
        val stage2 = stages[2]
        val finallyStage = stages.last().copy(finally = true)
        val job = stage1.containers[0]
        val otherJob = stage1.containers[1]
        val firstTaskId = job.elements[0].id!!
        val laterTaskId = job.elements[1].id!!

        params.remove(PIPELINE_RETRY_START_TASK_ID)
        val rebuild = initDefaultStartBuildContext()
        Assertions.assertEquals(true, rebuild.refreshStageRuntime(stage1))
        Assertions.assertEquals(true, rebuild.refreshContainerRuntime(stage1, job))

        params[PIPELINE_RETRY_START_TASK_ID] = laterTaskId
        val continueTask = initDefaultStartBuildContext()
        Assertions.assertEquals(false, continueTask.refreshStageRuntime(stage1))
        Assertions.assertEquals(true, continueTask.refreshStageRuntime(stage2))
        Assertions.assertEquals(true, continueTask.refreshStageRuntime(finallyStage))
        Assertions.assertEquals(false, continueTask.refreshContainerRuntime(stage1, job))
        Assertions.assertEquals(true, continueTask.refreshContainerRuntime(stage1, otherJob))

        params[PIPELINE_RETRY_START_TASK_ID] = firstTaskId
        params[PIPELINE_SKIP_FAILED_TASK] = false.toString()
        val wholeJob = initDefaultStartBuildContext()
        Assertions.assertEquals(false, wholeJob.refreshStageRuntime(stage1))
        Assertions.assertEquals(true, wholeJob.refreshContainerRuntime(stage1, job))

        params[PIPELINE_RETRY_START_TASK_ID] = firstTaskId
        params[PIPELINE_SKIP_FAILED_TASK] = true.toString()
        val skipFirst = initDefaultStartBuildContext()
        Assertions.assertEquals(false, skipFirst.refreshContainerRuntime(stage1, job))

        params[PIPELINE_RETRY_START_TASK_ID] = stage1.id!!
        params.remove(PIPELINE_SKIP_FAILED_TASK)
        params.remove(PIPELINE_RETRY_ALL_FAILED_CONTAINER)
        val wholeStage = initDefaultStartBuildContext()
        Assertions.assertEquals(true, wholeStage.stageRetry)
        Assertions.assertEquals(true, wholeStage.refreshStageRuntime(stage1))
        Assertions.assertEquals(true, wholeStage.refreshContainerRuntime(stage1, job))

        params[PIPELINE_RETRY_ALL_FAILED_CONTAINER] = true.toString()
        val failedJobs = initDefaultStartBuildContext()
        Assertions.assertEquals(false, failedJobs.refreshStageRuntime(stage1))
        Assertions.assertEquals(true, failedJobs.refreshStageRuntime(stage2))
        Assertions.assertEquals(true, failedJobs.refreshContainerRuntime(stage1, job))

        params[PIPELINE_RETRY_ALL_FAILED_CONTAINER] = false.toString()
        params[PIPELINE_SKIP_FAILED_TASK] = true.toString()
        val skipFailedInStage = initDefaultStartBuildContext()
        Assertions.assertEquals(false, skipFailedInStage.refreshStageRuntime(stage1))
        Assertions.assertEquals(false, skipFailedInStage.refreshContainerRuntime(stage1, job))
    }
}
