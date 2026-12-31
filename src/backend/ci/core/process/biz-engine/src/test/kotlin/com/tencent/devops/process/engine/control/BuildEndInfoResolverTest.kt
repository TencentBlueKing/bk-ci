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

import com.tencent.devops.common.api.pojo.ErrorCode
import com.tencent.devops.common.api.pojo.ErrorInfo
import com.tencent.devops.common.api.pojo.ErrorType
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.container.MutexGroup
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.enums.BuildEndType
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.enums.BuildScriptType
import com.tencent.devops.common.pipeline.option.StageControlOption
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.element.ElementAdditionalOptions
import com.tencent.devops.common.pipeline.pojo.element.agent.LinuxScriptElement
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.engine.pojo.PipelineBuildStage
import com.tencent.devops.process.engine.pojo.PipelineBuildStageControlOption
import io.mockk.mockk
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/**
 * 覆盖没有任何插件错误信息时的终态归因：互斥组抢锁失败、FastKill 连带终止这两类 Job 级终止
 * 都不写 errorType，只能从 Model 中的容器状态反推。
 */
class BuildEndInfoResolverTest {

    private val resolver = BuildEndInfoResolver(mockk<Client>())

    @Test
    fun `given mutex job failed without queue then job level position is filled`() {
        val context = genContext(
            model = genModel(
                genContainer(containerId = "1", name = "job-A", status = BuildStatus.SUCCEED),
                genContainer(
                    containerId = "2",
                    name = "job-B",
                    status = BuildStatus.FAILED,
                    mutexGroup = MutexGroup(enable = true, mutexGroupName = "lock-123", queueEnable = false)
                )
            ),
            buildStatus = BuildStatus.FAILED
        )

        val endInfo = resolver.resolve(context)

        Assertions.assertNotNull(endInfo)
        Assertions.assertEquals(BuildEndType.FAIL_EXEC, endInfo!!.endType)
        val position = endInfo.positions!!.single()
        Assertions.assertEquals("1-2", position.position)
        Assertions.assertEquals("stage-1/job-B", position.componentPath)
        Assertions.assertEquals(BuildStatus.FAILED.name, position.statusAtEnd)
        Assertions.assertEquals(BuildEndType.FAIL_EXEC, position.endType)
        Assertions.assertEquals(
            ProcessMessageCode.BK_BUILD_END_FAIL_MUTEX_QUEUE_DISABLED,
            position.reasonCode
        )
        Assertions.assertEquals(listOf("lock-123"), position.reasonParams)
    }

    @Test
    fun `given mutex job failed with queue enabled then queue reason is used`() {
        val context = genContext(
            model = genModel(
                genContainer(
                    containerId = "1",
                    name = "job-A",
                    status = BuildStatus.FAILED,
                    mutexGroup = MutexGroup(enable = true, mutexGroupName = "lock-123", queueEnable = true)
                )
            ),
            buildStatus = BuildStatus.FAILED
        )

        val position = resolver.resolve(context)!!.positions!!.single()

        Assertions.assertEquals(ProcessMessageCode.BK_BUILD_END_FAIL_MUTEX_QUEUE, position.reasonCode)
        Assertions.assertEquals(listOf("lock-123"), position.reasonParams)
    }

    @Test
    fun `given no position can be resolved then end info is still returned`() {
        val context = genContext(
            model = genModel(genContainer(containerId = "1", name = "job-A", status = BuildStatus.SUCCEED)),
            buildStatus = BuildStatus.FAILED
        )

        val endInfo = resolver.resolve(context)

        Assertions.assertNotNull(endInfo)
        Assertions.assertEquals(BuildEndType.FAIL_EXEC, endInfo!!.endType)
        Assertions.assertEquals(0, endInfo.positionCount)
    }

    @Test
    fun `given fast kill terminated job then position carries cause job name`() {
        val context = genContext(
            model = genModel(
                genContainer(containerId = "1", name = "job-A", status = BuildStatus.FAILED),
                genContainer(containerId = "2", name = "job-B", status = BuildStatus.CANCELED)
            ),
            buildStatus = BuildStatus.FAILED,
            errorInfoList = listOf(genErrorInfo(containerId = "1", errorCode = ErrorCode.USER_SCRIPT_TASK_FAIL)),
            buildStages = listOf(genBuildStage(status = BuildStatus.FAILED, fastKill = true))
        )

        val endInfo = resolver.resolve(context)!!

        Assertions.assertEquals(BuildEndType.FAIL_MULTIPLE, endInfo.endType)
        val positions = endInfo.positions!!
        Assertions.assertEquals(2, positions.size)
        val fastKillPosition = positions.single { it.endType == BuildEndType.FAIL_FAST_KILL }
        Assertions.assertEquals("1-2", fastKillPosition.position)
        Assertions.assertEquals(BuildStatus.CANCELED.name, fastKillPosition.statusAtEnd)
        Assertions.assertEquals(ProcessMessageCode.BK_BUILD_END_FAIL_FAST_KILL, fastKillPosition.reasonCode)
        Assertions.assertEquals(listOf("job-A"), fastKillPosition.reasonParams)
    }

    @Test
    fun `given fast kill caused by stage level failure then position falls back to stage reason`() {
        val context = genContext(
            model = genModel(genContainer(containerId = "1", name = "job-A", status = BuildStatus.CANCELED)),
            buildStatus = BuildStatus.FAILED,
            // Stage 级质量红线失败的错误信息里没有容器，定位不到引发 FastKill 的 Job
            errorInfoList = listOf(
                genErrorInfo(containerId = "", errorCode = ErrorCode.USER_QUALITY_CHECK_FAIL)
            ),
            buildStages = listOf(genBuildStage(status = BuildStatus.FAILED, fastKill = true))
        )

        val endInfo = resolver.resolve(context)!!
        Assertions.assertEquals(BuildEndType.FAIL_MULTIPLE, endInfo.endType)
        val positions = endInfo.positions!!
        val fastKillPosition = positions.single { it.endType == BuildEndType.FAIL_FAST_KILL }

        Assertions.assertEquals(ProcessMessageCode.BK_BUILD_END_FAIL_FAST_KILL_STAGE, fastKillPosition.reasonCode)
        Assertions.assertNull(fastKillPosition.reasonParams)
    }

    @Test
    fun `given plugin fail and fast kill error then build type is multiple`() {
        val context = genContext(
            model = genModel(
                genContainer(containerId = "1", name = "job-A", status = BuildStatus.FAILED),
                genContainer(containerId = "2", name = "job-B", status = BuildStatus.FAILED)
            ),
            buildStatus = BuildStatus.FAILED,
            errorInfoList = listOf(
                genErrorInfo(containerId = "1", errorCode = ErrorCode.USER_SCRIPT_TASK_FAIL),
                genErrorInfo(containerId = "2", errorCode = ErrorCode.USER_STAGE_FASTKILL_TERMINATE)
            ),
            buildStages = listOf(genBuildStage(status = BuildStatus.FAILED, fastKill = true))
        )

        val endInfo = resolver.resolve(context)!!

        Assertions.assertEquals(BuildEndType.FAIL_MULTIPLE, endInfo.endType)
        val fastKillPosition = endInfo.positions!!.single { it.endType == BuildEndType.FAIL_FAST_KILL }
        Assertions.assertEquals("1-2", fastKillPosition.position)
        Assertions.assertEquals(ProcessMessageCode.BK_BUILD_END_FAIL_FAST_KILL, fastKillPosition.reasonCode)
        Assertions.assertEquals(listOf("job-A"), fastKillPosition.reasonParams)
        val execPosition = endInfo.positions!!.single { it.endType == BuildEndType.FAIL_EXEC }
        Assertions.assertEquals("1-1", execPosition.position)
        Assertions.assertNull(execPosition.reasonCode)
    }

    @Test
    fun `given failed job in fast kill stage without task error then it is fast kill`() {
        val context = genContext(
            model = genModel(
                genContainer(containerId = "1", name = "job-A", status = BuildStatus.FAILED),
                genContainer(containerId = "2", name = "job-B", status = BuildStatus.FAILED)
            ),
            buildStatus = BuildStatus.FAILED,
            errorInfoList = listOf(genErrorInfo(containerId = "1", errorCode = ErrorCode.USER_SCRIPT_TASK_FAIL)),
            buildStages = listOf(genBuildStage(status = BuildStatus.FAILED, fastKill = true))
        )

        val endInfo = resolver.resolve(context)!!

        Assertions.assertEquals(BuildEndType.FAIL_MULTIPLE, endInfo.endType)
        val fastKillPosition = endInfo.positions!!.single { it.endType == BuildEndType.FAIL_FAST_KILL }
        Assertions.assertEquals("1-2", fastKillPosition.position)
        Assertions.assertEquals(BuildStatus.FAILED.name, fastKillPosition.statusAtEnd)
        Assertions.assertEquals(ProcessMessageCode.BK_BUILD_END_FAIL_FAST_KILL, fastKillPosition.reasonCode)
        Assertions.assertEquals(listOf("job-A"), fastKillPosition.reasonParams)
    }

    @Test
    fun `given mutex job canceled without queue then job level position is filled`() {
        val context = genContext(
            model = genModel(
                genContainer(
                    containerId = "1",
                    name = "job-B",
                    status = BuildStatus.CANCELED,
                    mutexGroup = MutexGroup(enable = true, mutexGroupName = "lock-123", queueEnable = false)
                )
            ),
            buildStatus = BuildStatus.FAILED
        )

        val position = resolver.resolve(context)!!.positions!!.single()

        Assertions.assertEquals(BuildEndType.FAIL_EXEC, position.endType)
        Assertions.assertEquals(
            ProcessMessageCode.BK_BUILD_END_FAIL_MUTEX_QUEUE_DISABLED,
            position.reasonCode
        )
        Assertions.assertEquals(listOf("lock-123"), position.reasonParams)
    }

    @Test
    fun `given pause plugin failed without error then pause reason is filled`() {
        val context = genContext(
            model = genModel(
                genContainer(
                    containerId = "1",
                    name = "job-A",
                    status = BuildStatus.FAILED,
                    elements = listOf(
                        LinuxScriptElement(
                            id = "e-0806",
                            name = "0806插件",
                            status = BuildStatus.FAILED.name,
                            scriptType = BuildScriptType.SHELL,
                            script = "echo",
                            continueNoneZero = false,
                            additionalOptions = ElementAdditionalOptions(pauseBeforeExec = true)
                        )
                    )
                )
            ),
            buildStatus = BuildStatus.FAILED
        )

        val position = resolver.resolve(context)!!.positions!!.single()

        Assertions.assertEquals(BuildEndType.FAIL_EXEC, position.endType)
        Assertions.assertEquals(ProcessMessageCode.BK_BUILD_END_FAIL_PAUSE_TERMINATED, position.reasonCode)
    }

    @Test
    fun `given canceled job in stage without fast kill then no position is filled`() {
        val context = genContext(
            model = genModel(genContainer(containerId = "1", name = "job-A", status = BuildStatus.CANCELED)),
            buildStatus = BuildStatus.FAILED,
            buildStages = listOf(genBuildStage(status = BuildStatus.FAILED, fastKill = false))
        )

        Assertions.assertEquals(0, resolver.resolve(context)!!.positionCount)
    }

    @Test
    fun `given canceled build then end info is left to the cancel flow`() {
        val context = genContext(
            model = genModel(genContainer(containerId = "1", name = "job-A", status = BuildStatus.FAILED)),
            buildStatus = BuildStatus.CANCELED
        )

        Assertions.assertNull(resolver.resolve(context))
    }

    @Test
    fun `given split matrix child error then only child plugin position is returned`() {
        val child = genContainer(
            containerId = "1001",
            name = "2-2 stage-2 - 构建环境-Linux",
            status = BuildStatus.FAILED,
            elements = listOf(genScriptElement(taskId = "e-child", status = BuildStatus.FAILED)),
            matrixGroupId = "2"
        )
        val parent = genContainer(
            containerId = "2",
            name = "stage-2",
            status = BuildStatus.FAILED,
            matrixGroupFlag = true,
            groupContainers = mutableListOf(child)
        )
        val context = genContext(
            model = genModel(parent),
            buildStatus = BuildStatus.FAILED,
            errorInfoList = listOf(
                genErrorInfo(containerId = "1001", taskId = "e-child", matrixFlag = true)
            )
        )

        val positions = resolver.resolve(context)!!.positions!!

        Assertions.assertEquals(1, positions.size)
        val position = positions.single()
        Assertions.assertEquals("1-1001-1", position.position)
        Assertions.assertEquals("stage-1/2-2 stage-2 - 构建环境-Linux/Bash", position.componentPath)
        Assertions.assertEquals("1001", position.containerId)
        Assertions.assertEquals("e-child", position.taskId)
        Assertions.assertEquals(true, position.matrixFlag)
        Assertions.assertTrue(positions.none { it.containerId == "" || it.containerId == "2" })
    }

    @Test
    fun `given matrix child with stale parent containerId then write child seq for locate`() {
        // 复现详情模型合并缺陷：子 Job id 已是 1002，containerId 仍残留父壳 1。
        // 写路径必须记 1002，否则前端按 groupContainers.id 定位失败。
        val okChild = NormalContainer(
            id = "1001",
            containerId = "1",
            containerHashId = "c-1001",
            name = "矩阵Job",
            status = BuildStatus.SUCCEED.name,
            matrixContext = mapOf("matrix.case" to "ok"),
            elements = listOf(genScriptElement(taskId = "e-ok", status = BuildStatus.SUCCEED)),
            matrixGroupId = "1"
        )
        val failChild = NormalContainer(
            id = "1002",
            containerId = "1",
            containerHashId = "c-1002",
            name = "矩阵Job",
            status = BuildStatus.FAILED.name,
            matrixContext = mapOf("matrix.case" to "fail"),
            elements = listOf(genScriptElement(taskId = "e-child", status = BuildStatus.FAILED)),
            matrixGroupId = "1"
        )
        val parent = genContainer(
            containerId = "1",
            name = "矩阵Job",
            status = BuildStatus.FAILED,
            matrixGroupFlag = true,
            groupContainers = mutableListOf(okChild, failChild)
        )
        val context = genContext(
            model = genModel(parent),
            buildStatus = BuildStatus.FAILED,
            errorInfoList = listOf(
                genErrorInfo(containerId = "1002", taskId = "e-child", matrixFlag = true)
            )
        )

        val position = resolver.resolve(context)!!.positions!!.single()

        Assertions.assertEquals("1002", position.containerId)
        Assertions.assertEquals("e-child", position.taskId)
        Assertions.assertEquals(true, position.matrixFlag)
        Assertions.assertEquals("c-1002", position.containerHashId)
        Assertions.assertEquals("1-1002-1", position.position)
        Assertions.assertEquals("stage-1/矩阵Job(fail)/Bash", position.componentPath)
    }

    @Test
    fun `given matrix child errors missing from model then do not fallback to stage positions`() {
        val parent = genContainer(
            containerId = "2",
            name = "构建环境-Linux",
            status = BuildStatus.SUCCEED,
            matrixGroupFlag = true,
            groupContainers = null
        )
        val context = genContext(
            model = genModel(parent),
            buildStatus = BuildStatus.FAILED,
            errorInfoList = listOf("1001", "1002", "1003").map { childId ->
                genErrorInfo(containerId = childId, taskId = "e-child", matrixFlag = true)
            }
        )

        val positions = resolver.resolve(context)!!.positions.orEmpty()

        // 有 containerId 却定位不到时丢弃，禁止刷出多条「N stage-X」假 Stage 行
        Assertions.assertTrue(positions.none { it.containerId.isBlank() })
        Assertions.assertTrue(positions.none { it.componentPath == STAGE_ID })
        Assertions.assertTrue(positions.none { it.containerId == "2" })
    }

    @Test
    fun `given failed matrix parent and missing children then parent shell is not written`() {
        val parent = genContainer(
            containerId = "2",
            name = "构建环境-Linux",
            status = BuildStatus.FAILED,
            matrixGroupFlag = true,
            groupContainers = emptyList<NormalContainer>().toMutableList()
        )
        val context = genContext(
            model = genModel(parent),
            buildStatus = BuildStatus.FAILED,
            errorInfoList = listOf("1001", "1002", "1003").map { childId ->
                genErrorInfo(containerId = childId, taskId = "e-child", matrixFlag = true)
            }
        )

        val positions = resolver.resolve(context)!!.positions.orEmpty()

        // 失败写路径始终跳过矩阵父壳；未分裂保留父 Job 只走取消链路
        Assertions.assertTrue(positions.none { it.containerId == "2" })
        Assertions.assertTrue(positions.none { it.containerId.isBlank() })
    }

    @Test
    fun `given blank containerId quality error then stage position is kept`() {
        // Stage 准出红线失败时 Job 通常已成功；若 Job 也是 FAILED，还会多出 Job 级 FAIL_EXEC，
        // 本用例只验证 blank containerId 仍能落到 Stage 位置且不被误丢弃。
        val context = genContext(
            model = genModel(genContainer(containerId = "1", name = "job-A", status = BuildStatus.SUCCEED)),
            buildStatus = BuildStatus.FAILED,
            errorInfoList = listOf(
                ErrorInfo(
                    stageId = STAGE_ID,
                    containerId = "",
                    taskId = "",
                    taskName = "",
                    atomCode = "",
                    errorType = ErrorType.USER.num,
                    errorCode = ErrorCode.USER_QUALITY_CHECK_FAIL,
                    errorMsg = "Stage quality check failed"
                )
            )
        )

        val position = resolver.resolve(context)!!.positions!!.single()

        Assertions.assertEquals("", position.containerId)
        Assertions.assertEquals(STAGE_ID, position.componentPath)
        Assertions.assertEquals(BuildEndType.FAIL_QUALITY, position.endType)
    }

    @Test
    fun `given many plugin errors then mutex job level position is still kept`() {
        val pluginContainers = (1..50).map { id ->
            genContainer(
                containerId = "$id",
                name = "job-$id",
                status = BuildStatus.FAILED,
                elements = listOf(genScriptElement(taskId = "e-$id", status = BuildStatus.FAILED))
            )
        }
        val mutexContainer = genContainer(
            containerId = "51",
            name = "job-mutex",
            status = BuildStatus.FAILED,
            mutexGroup = MutexGroup(enable = true, mutexGroupName = "lock-cap", queueEnable = false)
        )
        val context = genContext(
            model = genModel(*(pluginContainers + mutexContainer).toTypedArray()),
            buildStatus = BuildStatus.FAILED,
            errorInfoList = (1..50).map { id -> genErrorInfo(containerId = "$id", taskId = "e-$id") }
        )

        val positions = resolver.resolve(context)!!.positions!!

        Assertions.assertEquals(50, positions.size)
        val mutex = positions.single { it.containerId == "51" }
        Assertions.assertEquals(BuildEndType.FAIL_EXEC, mutex.endType)
        Assertions.assertEquals(ProcessMessageCode.BK_BUILD_END_FAIL_MUTEX_QUEUE_DISABLED, mutex.reasonCode)
        Assertions.assertEquals(listOf("lock-cap"), mutex.reasonParams)
    }

    private fun genContext(
        model: Model,
        buildStatus: BuildStatus,
        errorInfoList: List<ErrorInfo>? = null,
        buildStages: List<PipelineBuildStage> = emptyList()
    ) = BuildEndContext(
        projectId = PROJECT_ID,
        pipelineId = PIPELINE_ID,
        buildId = BUILD_ID,
        buildStatus = buildStatus,
        model = model,
        errorInfoList = errorInfoList,
        buildTasks = emptyList(),
        buildStages = buildStages
    )

    /** 详情页不展示触发器阶段，因此 Model 的第一个阶段是占位的触发器阶段 */
    private fun genModel(vararg containers: NormalContainer) = Model(
        name = "test-pipeline",
        desc = null,
        stages = listOf(
            Stage(containers = emptyList(), id = "stage-0", name = "trigger"),
            Stage(containers = containers.toList(), id = STAGE_ID, name = STAGE_ID)
        )
    )

    private fun genContainer(
        containerId: String,
        name: String,
        status: BuildStatus,
        mutexGroup: MutexGroup? = null,
        elements: List<Element> = emptyList(),
        matrixGroupFlag: Boolean = false,
        matrixGroupId: String? = null,
        groupContainers: MutableList<NormalContainer>? = null
    ) = NormalContainer(
        id = containerId,
        containerId = containerId,
        containerHashId = "c-$containerId",
        name = name,
        status = status.name,
        jobId = "job_$containerId",
        mutexGroup = mutexGroup,
        elements = elements,
        matrixGroupFlag = matrixGroupFlag,
        matrixGroupId = matrixGroupId,
        groupContainers = groupContainers
    )

    private fun genScriptElement(taskId: String, status: BuildStatus) = LinuxScriptElement(
        id = taskId,
        name = "Bash",
        status = status.name,
        scriptType = BuildScriptType.SHELL,
        script = "exit 1",
        continueNoneZero = false
    )

    private fun genErrorInfo(
        containerId: String,
        errorCode: Int = ErrorCode.USER_SCRIPT_TASK_FAIL,
        taskId: String = "t-$containerId",
        matrixFlag: Boolean = false
    ) = ErrorInfo(
        stageId = STAGE_ID,
        containerId = containerId,
        matrixFlag = matrixFlag,
        taskId = taskId,
        taskName = "Bash",
        atomCode = "linuxScript",
        errorType = ErrorType.USER.num,
        errorCode = errorCode,
        errorMsg = "script exit with code 1"
    )

    private fun genBuildStage(status: BuildStatus, fastKill: Boolean) = PipelineBuildStage(
        projectId = PROJECT_ID,
        pipelineId = PIPELINE_ID,
        buildId = BUILD_ID,
        stageId = STAGE_ID,
        seq = 1,
        status = status,
        controlOption = PipelineBuildStageControlOption(
            stageControlOption = StageControlOption(),
            fastKill = fastKill
        )
    )

    companion object {
        private const val PROJECT_ID = "test-project"
        private const val PIPELINE_ID = "p-test"
        private const val BUILD_ID = "b-test"
        private const val STAGE_ID = "stage-1"
    }
}
