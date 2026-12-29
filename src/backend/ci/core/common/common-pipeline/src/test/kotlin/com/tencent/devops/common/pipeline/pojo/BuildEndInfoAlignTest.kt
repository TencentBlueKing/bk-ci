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
 * documentation files (the Software), to deal in the Software without restriction, including without limitation the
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

package com.tencent.devops.common.pipeline.pojo

import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.enums.BuildEndCategory
import com.tencent.devops.common.pipeline.enums.BuildEndType
import com.tencent.devops.common.pipeline.enums.BuildScriptType
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.pojo.element.agent.LinuxScriptElement
import com.tencent.devops.common.pipeline.utils.BuildEndPositionCollector
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/**
 * 覆盖终态卡片大类与构建最终状态错配：取消链路提前落库后构建以失败/成功/超时收尾。
 */
class BuildEndInfoAlignTest {

    @Test
    fun `category of build status covers cancel fail timeout success`() {
        Assertions.assertEquals(BuildEndCategory.CANCEL, BuildEndCategory.of(BuildStatus.CANCELED))
        Assertions.assertEquals(BuildEndCategory.FAIL, BuildEndCategory.of(BuildStatus.FAILED))
        Assertions.assertEquals(BuildEndCategory.FAIL, BuildEndCategory.of(BuildStatus.TERMINATE))
        Assertions.assertEquals(BuildEndCategory.FAIL, BuildEndCategory.of(BuildStatus.REVIEW_ABORT))
        Assertions.assertEquals(BuildEndCategory.FAIL, BuildEndCategory.of(BuildStatus.HEARTBEAT_TIMEOUT))
        Assertions.assertEquals(BuildEndCategory.FAIL, BuildEndCategory.of(BuildStatus.EXEC_TIMEOUT))
        Assertions.assertEquals(BuildEndCategory.TIMEOUT, BuildEndCategory.of(BuildStatus.QUEUE_TIMEOUT))
        Assertions.assertEquals(BuildEndCategory.SUCCESS, BuildEndCategory.of(BuildStatus.SUCCEED))
        Assertions.assertEquals(BuildEndCategory.SUCCESS, BuildEndCategory.of(BuildStatus.STAGE_SUCCESS))
        Assertions.assertNull(BuildEndCategory.of(BuildStatus.RUNNING))
        Assertions.assertNull(BuildEndCategory.of(BuildStatus.PAUSE))
    }

    @Test
    fun `given cancel info and failed status then aligned to fail exec`() {
        val stored = BuildEndInfo.ofCancelUser(operator = "ccc", reasonCode = "bkBuildCancelUserInFlightStopped")
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-1-2",
                        componentPath = "stage-1/构建环境-Linux/0806插件",
                        statusAtEnd = BuildStatus.PAUSE.name,
                        stageId = "stage-2",
                        containerId = "1",
                        taskId = "e-47733d4fa30f41e9ab1c91f575b3d8f2"
                    )
                )
            )

        val aligned = stored.alignedTo(BuildStatus.FAILED) { BuildStatus.FAILED.name }

        Assertions.assertNotNull(aligned)
        Assertions.assertEquals(BuildEndType.FAIL_EXEC, aligned!!.endType)
        Assertions.assertNull(aligned.operator)
        Assertions.assertNull(aligned.reasonCode)
        val position = aligned.positions!!.single()
        Assertions.assertEquals(BuildStatus.FAILED.name, position.statusAtEnd)
        Assertions.assertEquals("1-1-2", position.position)
    }

    @Test
    fun `given cancel info and model fail positions then card uses plugin final status`() {
        val stored = BuildEndInfo.ofCancelUser(operator = "ccc", reasonCode = "bkBuildCancelUserInFlightStopped")
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-1-2",
                        componentPath = "stage-1/构建环境-Linux/0806插件",
                        statusAtEnd = BuildStatus.PAUSE.name,
                        stageId = "stage-2",
                        containerId = "1",
                        taskId = "e-0806"
                    )
                )
            )
        val modelPositions = listOf(
            EndPosition(
                position = "1-1-2",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.FAILED.name,
                endType = BuildEndType.FAIL_EXEC,
                stageId = "stage-2",
                containerId = "1",
                taskId = "e-0806"
            ),
            EndPosition(
                position = "1-1-4",
                componentPath = "stage-1/构建环境-Linux/人工审核",
                statusAtEnd = BuildStatus.REVIEW_ABORT.name,
                endType = BuildEndType.FAIL_REVIEW,
                stageId = "stage-2",
                containerId = "1",
                taskId = "e-review"
            )
        )

        val aligned = stored.alignedTo(BuildStatus.FAILED, modelFailPositions = modelPositions)

        Assertions.assertEquals(BuildEndType.FAIL_MULTIPLE, aligned!!.endType)
        Assertions.assertNull(aligned.operator)
        Assertions.assertEquals(2, aligned.positionCount)
        Assertions.assertEquals(BuildStatus.FAILED.name, aligned.positions!![0].statusAtEnd)
        Assertions.assertEquals(BuildStatus.REVIEW_ABORT.name, aligned.positions!![1].statusAtEnd)
    }

    @Test
    fun `given cancel info and succeed status then aligned drops leftover`() {
        val stored = BuildEndInfo.ofCancelSystem(reasonCode = "bkBuildCancelSystemHeartbeat")

        Assertions.assertNull(stored.alignedTo(BuildStatus.SUCCEED))
        Assertions.assertFalse(stored.matchesBuildStatus(BuildStatus.SUCCEED))
        Assertions.assertTrue(stored.matchesBuildStatus(BuildStatus.CANCELED))
    }

    @Test
    fun `given system cancel info and failed status then keep system cause`() {
        val stored = BuildEndInfo.ofCancelSystem(
            reasonCode = "bkBuildCancelSystemHeartbeat",
            reasonParams = listOf("agent-1")
        )

        val aligned = stored.alignedTo(BuildStatus.FAILED)

        Assertions.assertEquals(BuildEndType.FAIL_EXEC, aligned!!.endType)
        Assertions.assertEquals("bkBuildCancelSystemHeartbeat", aligned.reasonCode)
        Assertions.assertEquals(listOf("agent-1"), aligned.reasonParams)
    }

    @Test
    fun `given cancel info and queue timeout then aligned to timeout queue`() {
        val stored = BuildEndInfo.ofCancelUser(operator = "ccc", reasonCode = "bkBuildCancelUserManual")

        val aligned = stored.alignedTo(BuildStatus.QUEUE_TIMEOUT)

        Assertions.assertEquals(BuildEndType.TIMEOUT_QUEUE, aligned!!.endType)
    }

    @Test
    fun `given cancel info and only timeout positions then failed card stays fail exec`() {
        val stored = BuildEndInfo.ofCancelUser(operator = "ccc", reasonCode = "bkBuildCancelUserManual")
        val timeoutPosition = EndPosition(
            position = "1-1-1",
            componentPath = "stage-1/构建环境-Linux/脚本",
            statusAtEnd = BuildStatus.EXEC_TIMEOUT.name,
            endType = BuildEndType.TIMEOUT_STEP,
            reasonCode = "bkBuildEndFailPlugin",
            stageId = "stage-2",
            containerId = "1",
            taskId = "e-timeout"
        )

        val aligned = stored.alignedTo(
            status = BuildStatus.FAILED,
            modelFailPositions = listOf(timeoutPosition)
        )

        Assertions.assertEquals(BuildEndType.FAIL_EXEC, aligned!!.endType)
        Assertions.assertEquals(BuildEndCategory.FAIL, aligned.endType.category)
        Assertions.assertEquals(BuildEndType.TIMEOUT_STEP, aligned.positions!!.single().endType)
        Assertions.assertNull(aligned.operator)
    }

    @Test
    fun `given fail info and failed status then keep original`() {
        val stored = BuildEndInfo.of(endType = BuildEndType.FAIL_REVIEW, reason = "驳回")

        Assertions.assertSame(stored, stored.alignedTo(BuildStatus.FAILED))
    }

    @Test
    fun `given matching cancel info then refresh stale pause status`() {
        val stored = BuildEndInfo.ofCancelSystem(reasonCode = "bkBuildCancelSystemJobExecTimeout")
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-1-2",
                        componentPath = "stage-1/构建环境-Linux/0806插件",
                        statusAtEnd = BuildStatus.PAUSE.name,
                        stageId = "stage-2",
                        containerId = "1",
                        taskId = "e-0806"
                    )
                )
            )

        val aligned = stored.alignedTo(BuildStatus.CANCELED) { BuildStatus.CANCELED.name }

        Assertions.assertEquals(BuildEndType.CANCEL_SYSTEM, aligned!!.endType)
        Assertions.assertEquals("bkBuildCancelSystemJobExecTimeout", aligned.reasonCode)
        Assertions.assertEquals(BuildStatus.CANCELED.name, aligned.positions!!.single().statusAtEnd)
    }

    @Test
    fun `given matching fail info then fill missing reason and pause position`() {
        val stored = BuildEndInfo.of(endType = BuildEndType.FAIL_EXEC)
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-1-2",
                        componentPath = "stage-1/构建环境-Linux/0806插件",
                        statusAtEnd = BuildStatus.FAILED.name,
                        endType = BuildEndType.FAIL_EXEC,
                        stageId = "stage-2",
                        containerId = "1",
                        taskId = "e-timeout"
                    )
                )
            )
        val modelPositions = listOf(
            EndPosition(
                position = "1-1-2",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.FAILED.name,
                endType = BuildEndType.TIMEOUT_JOB,
                reasonCode = "bkBuildCancelSystemJobExecTimeout",
                reasonParams = listOf("1"),
                stageId = "stage-2",
                containerId = "1",
                taskId = "e-timeout"
            ),
            EndPosition(
                position = "1-1-1",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.CANCELED.name,
                endType = BuildEndType.FAIL_EXEC,
                reasonCode = "bkBuildEndFailPauseTerminated",
                stageId = "stage-2",
                containerId = "1",
                taskId = "e-pause"
            )
        )

        val aligned = stored.alignedTo(BuildStatus.FAILED, modelFailPositions = modelPositions)

        Assertions.assertEquals(2, aligned!!.positionCount)
        Assertions.assertEquals("bkBuildCancelSystemJobExecTimeout", aligned.positions!![0].reasonCode)
        Assertions.assertEquals("e-pause", aligned.positions!![1].taskId)
        Assertions.assertEquals("bkBuildEndFailPauseTerminated", aligned.positions!![1].reasonCode)
    }

    @Test
    fun `given matching cancel info then merge missing cancel plugins`() {
        val stored = BuildEndInfo.ofCancelSystem(reasonCode = "bkBuildCancelSystemJobExecTimeout")
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-3-2",
                        componentPath = "stage-1/构建环境-Linux/0806插件",
                        statusAtEnd = BuildStatus.PAUSE.name,
                        stageId = "stage-2",
                        containerId = "3",
                        taskId = "e-0806-a"
                    )
                )
            )
        val modelCancelPositions = listOf(
            EndPosition(
                position = "1-3-2",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.CANCELED.name,
                reasonCode = "bkBuildEndFailPauseTerminated",
                stageId = "stage-2",
                containerId = "3",
                taskId = "e-0806-a"
            ),
            EndPosition(
                position = "1-4-2",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.CANCELED.name,
                reasonCode = "bkBuildEndFailPauseTerminated",
                stageId = "stage-2",
                containerId = "4",
                taskId = "e-0806-b"
            )
        )

        val aligned = stored.alignedTo(
            status = BuildStatus.CANCELED,
            modelCancelPositions = modelCancelPositions
        ) { BuildStatus.CANCELED.name }

        Assertions.assertEquals(BuildEndType.CANCEL_SYSTEM, aligned!!.endType)
        Assertions.assertEquals("bkBuildCancelSystemJobExecTimeout", aligned.reasonCode)
        Assertions.assertEquals(2, aligned.positionCount)
        Assertions.assertEquals("e-0806-a", aligned.positions!![0].taskId)
        Assertions.assertEquals(BuildStatus.CANCELED.name, aligned.positions!![0].statusAtEnd)
        Assertions.assertEquals("bkBuildEndFailPauseTerminated", aligned.positions!![0].reasonCode)
        Assertions.assertEquals("e-0806-b", aligned.positions!![1].taskId)
    }

    @Test
    fun `given matching user cancel then merge later canceled plugins`() {
        val stored = BuildEndInfo.ofCancelUser(operator = "ccc", reasonCode = "bkBuildCancelUserInFlightStopped")
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-1-2",
                        componentPath = "stage-1/构建环境-Linux/0806插件",
                        statusAtEnd = BuildStatus.PAUSE.name,
                        stageId = "stage-2",
                        containerId = "1",
                        taskId = "e-0806-a"
                    )
                )
            )
        val modelCancelPositions = listOf(
            EndPosition(
                position = "1-1-2",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.CANCELED.name,
                stageId = "stage-2",
                containerId = "1",
                taskId = "e-0806-a"
            ),
            EndPosition(
                position = "1-2-2",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.CANCELED.name,
                stageId = "stage-2",
                containerId = "2",
                taskId = "e-0806-b"
            )
        )

        val aligned = stored.alignedTo(
            status = BuildStatus.CANCELED,
            modelCancelPositions = modelCancelPositions
        ) { BuildStatus.CANCELED.name }

        Assertions.assertEquals(BuildEndType.CANCEL_USER, aligned!!.endType)
        Assertions.assertEquals(2, aligned.positionCount)
        Assertions.assertEquals("ccc", aligned.operator)
    }

    @Test
    fun `given matching fail info then do not merge cancel extras`() {
        val stored = BuildEndInfo.of(endType = BuildEndType.FAIL_EXEC)
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-1-1",
                        componentPath = "stage-1/构建环境-Linux/Bash",
                        statusAtEnd = BuildStatus.FAILED.name,
                        endType = BuildEndType.FAIL_EXEC,
                        stageId = "stage-2",
                        containerId = "1",
                        taskId = "e-fail"
                    )
                )
            )
        val modelCancelPositions = listOf(
            EndPosition(
                position = "1-2-2",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.CANCELED.name,
                stageId = "stage-2",
                containerId = "2",
                taskId = "e-cancel"
            )
        )

        val aligned = stored.alignedTo(
            status = BuildStatus.FAILED,
            modelCancelPositions = modelCancelPositions
        )

        Assertions.assertSame(stored, aligned)
        Assertions.assertEquals(1, aligned!!.positionCount)
    }

    @Test
    fun `job timeout snapshot of one plugin is replaced by all paused plugins`() {
        val stored = BuildEndInfo.ofCancelSystem(reasonCode = "bkBuildCancelSystemJobExecTimeout")
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-3-2",
                        componentPath = "stage-1/构建环境-Linux/0806插件",
                        statusAtEnd = BuildStatus.CANCELED.name,
                        stageId = "stage-2",
                        containerId = "3",
                        taskId = "e-0806-a"
                    )
                )
            )
        val modelCancelPositions = listOf(
            EndPosition(
                position = "1-3-2",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.PAUSE.name,
                reasonCode = "bkBuildEndFailPauseTerminated",
                stageId = "stage-2",
                containerId = "3",
                taskId = "e-0806-a"
            ),
            EndPosition(
                position = "1-4-2",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.PAUSE.name,
                reasonCode = "bkBuildEndFailPauseTerminated",
                stageId = "stage-2",
                containerId = "4",
                taskId = "e-0806-b"
            )
        )

        val aligned = stored.alignedTo(
            status = BuildStatus.CANCELED,
            modelCancelPositions = modelCancelPositions
        )

        Assertions.assertEquals(BuildEndType.CANCEL_SYSTEM, aligned!!.endType)
        Assertions.assertEquals(2, aligned.positionCount)
        Assertions.assertEquals(BuildStatus.PAUSE.name, aligned.positions!![0].statusAtEnd)
        Assertions.assertEquals(BuildStatus.PAUSE.name, aligned.positions!![1].statusAtEnd)
        Assertions.assertEquals(listOf("e-0806-a", "e-0806-b"), aligned.positions!!.map { it.taskId })
    }

    @Test
    fun `given job level cancel then drop job row after merging tasks of same container`() {
        val stored = BuildEndInfo.ofCancelSystem(reasonCode = "bkBuildCancelSystemJobExecTimeout")
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-3",
                        componentPath = "stage-1/构建环境-Linux",
                        statusAtEnd = BuildStatus.PREPARE_ENV.name,
                        stageId = "stage-2",
                        containerId = "3"
                    )
                )
            )
        val modelCancelPositions = listOf(
            EndPosition(
                position = "1-3-2",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.CANCELED.name,
                reasonCode = "bkBuildEndFailPauseTerminated",
                stageId = "stage-2",
                containerId = "3",
                taskId = "e-0806-a"
            ),
            EndPosition(
                position = "1-4-2",
                componentPath = "stage-1/构建环境-Linux/0806插件",
                statusAtEnd = BuildStatus.CANCELED.name,
                reasonCode = "bkBuildEndFailPauseTerminated",
                stageId = "stage-2",
                containerId = "4",
                taskId = "e-0806-b"
            )
        )

        val aligned = stored.alignedTo(
            status = BuildStatus.CANCELED,
            modelCancelPositions = modelCancelPositions
        )

        Assertions.assertEquals(2, aligned!!.positionCount)
        Assertions.assertTrue(aligned.positions!!.none { it.taskId.isNullOrBlank() })
        Assertions.assertEquals(listOf("e-0806-a", "e-0806-b"), aligned.positions!!.map { it.taskId })
    }

    @Test
    fun `aligned fail drops stored matrix group parent when child listed`() {
        val child = NormalContainer(
            id = "1001",
            containerId = "1001",
            name = "matrix-job (os=linux)",
            status = BuildStatus.FAILED.name,
            elements = emptyList()
        )
        val model = Model(
            name = "p",
            desc = null,
            stages = listOf(
                Stage(containers = emptyList(), id = "stage-0", name = "trigger"),
                Stage(
                    id = "stage-2",
                    name = "stage-1",
                    containers = listOf(
                        NormalContainer(
                            id = "1",
                            containerId = "1",
                            name = "matrix-job",
                            status = BuildStatus.FAILED.name,
                            matrixGroupFlag = true,
                            elements = emptyList(),
                            groupContainers = mutableListOf(child)
                        )
                    )
                )
            )
        )
        val stored = BuildEndInfo.of(endType = BuildEndType.FAIL_EXEC)
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-1-1",
                        componentPath = "stage-1/matrix-job/Bash",
                        statusAtEnd = BuildStatus.FAILED.name,
                        endType = BuildEndType.FAIL_EXEC,
                        stageId = "stage-2",
                        containerId = "1",
                        taskId = "e-parent"
                    ),
                    EndPosition(
                        position = "1-1-1",
                        componentPath = "stage-1/matrix-job (os=linux)/Bash",
                        statusAtEnd = BuildStatus.FAILED.name,
                        endType = BuildEndType.FAIL_EXEC,
                        stageId = "stage-2",
                        containerId = "1001",
                        taskId = "e-child",
                        matrixFlag = true
                    )
                )
            )

        val aligned = stored.alignedTo(status = BuildStatus.FAILED, model = model)

        Assertions.assertEquals(1, aligned!!.positionCount)
        Assertions.assertEquals("1001", aligned.positions!!.single().containerId)
        Assertions.assertEquals(true, aligned.positions!!.single().matrixFlag)
    }

    @Test
    fun `aligned fail heals matrix child containerId written as parent shell`() {
        val child = NormalContainer(
            id = "1002",
            containerId = "1002",
            containerHashId = "c-1002",
            name = "matrix-job",
            status = BuildStatus.FAILED.name,
            elements = listOf(
                LinuxScriptElement(
                    id = "e-child",
                    name = "Bash",
                    status = BuildStatus.FAILED.name,
                    scriptType = BuildScriptType.SHELL,
                    script = "exit 1",
                    continueNoneZero = false
                )
            )
        )
        val model = Model(
            name = "p",
            desc = null,
            stages = listOf(
                Stage(containers = emptyList(), id = "stage-0", name = "trigger"),
                Stage(
                    id = "stage-2",
                    name = "矩阵失败Stage",
                    containers = listOf(
                        NormalContainer(
                            id = "1",
                            containerId = "1",
                            name = "矩阵Job",
                            status = BuildStatus.FAILED.name,
                            matrixGroupFlag = true,
                            elements = emptyList(),
                            groupContainers = mutableListOf(child)
                        )
                    )
                )
            )
        )
        val stored = BuildEndInfo.of(endType = BuildEndType.FAIL_EXEC)
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-1.1-1",
                        componentPath = "矩阵失败Stage/矩阵Job(matrix.case=fail)/矩阵脚本",
                        statusAtEnd = BuildStatus.FAILED.name,
                        endType = BuildEndType.FAIL_EXEC,
                        stageId = "stage-2",
                        containerId = "1",
                        taskId = "e-child",
                        matrixFlag = true,
                        containerHashId = "c-1002"
                    )
                )
            )

        val aligned = stored.alignedTo(status = BuildStatus.FAILED, model = model)

        Assertions.assertEquals(1, aligned!!.positionCount)
        Assertions.assertEquals("1002", aligned.positions!!.single().containerId)
        Assertions.assertEquals("e-child", aligned.positions!!.single().taskId)
        Assertions.assertEquals(true, aligned.positions!!.single().matrixFlag)
        Assertions.assertEquals("1-1002-1", aligned.positions!!.single().position)
    }

    @Test
    fun `aligned fail heals stage fallback spam with matrix child from model`() {
        val child = NormalContainer(
            id = "1001",
            containerId = "1001",
            name = "构建环境-Linux",
            status = BuildStatus.FAILED.name,
            elements = listOf(
                LinuxScriptElement(
                    id = "e-bash",
                    name = "Bash",
                    status = BuildStatus.FAILED.name,
                    scriptType = BuildScriptType.SHELL,
                    script = "git df",
                    continueNoneZero = false
                ).apply { errorMsg = "Script command execution failed with exit code(1)" }
            )
        )
        val model = Model(
            name = "p",
            desc = null,
            stages = listOf(
                Stage(containers = emptyList(), id = "stage-0", name = "trigger"),
                Stage(
                    id = "stage-2",
                    name = "stage-2",
                    containers = listOf(
                        NormalContainer(
                            id = "1",
                            containerId = "1",
                            name = "构建环境-Linux",
                            status = BuildStatus.FAILED.name,
                            matrixGroupFlag = true,
                            elements = emptyList(),
                            groupContainers = mutableListOf(child)
                        )
                    )
                )
            )
        )
        val stored = BuildEndInfo.of(endType = BuildEndType.FAIL_EXEC)
            .withPositions(
                listOf(
                    EndPosition(
                        position = "2",
                        componentPath = "stage-2",
                        statusAtEnd = BuildStatus.FAILED.name,
                        endType = BuildEndType.FAIL_EXEC,
                        reason = "Script command execution failed with exit code(1)",
                        errorCode = 2199011,
                        stageId = "stage-2",
                        containerId = ""
                    ),
                    EndPosition(
                        position = "2",
                        componentPath = "stage-2",
                        statusAtEnd = BuildStatus.FAILED.name,
                        endType = BuildEndType.FAIL_EXEC,
                        reason = "Script command execution failed with exit code(1)",
                        errorCode = 2199011,
                        stageId = "stage-2",
                        containerId = ""
                    ),
                    EndPosition(
                        position = "2",
                        componentPath = "stage-2",
                        statusAtEnd = BuildStatus.FAILED.name,
                        endType = BuildEndType.FAIL_EXEC,
                        reason = "Script command execution failed with exit code(1)",
                        errorCode = 2199011,
                        stageId = "stage-2",
                        containerId = ""
                    ),
                    EndPosition(
                        position = "2-2",
                        componentPath = "stage-2/构建环境-Linux",
                        statusAtEnd = BuildStatus.FAILED.name,
                        endType = BuildEndType.FAIL_EXEC,
                        stageId = "stage-2",
                        containerId = "1"
                    )
                )
            )
        val modelFailPositions = BuildEndPositionCollector.collectFailPositions(model)

        val aligned = stored.alignedTo(
            status = BuildStatus.FAILED,
            model = model,
            modelFailPositions = modelFailPositions
        )?.withoutMatrixGroupShells(model)

        Assertions.assertEquals(1, aligned!!.positionCount)
        Assertions.assertEquals("1001", aligned.positions!!.single().containerId)
        Assertions.assertEquals("e-bash", aligned.positions!!.single().taskId)
        Assertions.assertEquals(true, aligned.positions!!.single().matrixFlag)
        Assertions.assertTrue(aligned.positions!!.none { it.containerId.isBlank() })
        Assertions.assertTrue(aligned.positions!!.none { it.containerId == "1" })
    }

    @Test
    fun `aligned cancel keeps matrix child job level and drops parent`() {
        val child = NormalContainer(
            id = "1001",
            containerId = "1001",
            name = "matrix-job (os=linux)",
            status = BuildStatus.CANCELED.name,
            elements = emptyList()
        )
        val model = Model(
            name = "p",
            desc = null,
            stages = listOf(
                Stage(containers = emptyList(), id = "stage-0", name = "trigger"),
                Stage(
                    id = "stage-2",
                    name = "stage-1",
                    containers = listOf(
                        NormalContainer(
                            id = "1",
                            containerId = "1",
                            name = "matrix-job",
                            status = BuildStatus.CANCELED.name,
                            matrixGroupFlag = true,
                            elements = emptyList(),
                            groupContainers = mutableListOf(child)
                        )
                    )
                )
            )
        )
        val stored = BuildEndInfo.ofCancelUser(operator = "ccc", reasonCode = "bkBuildCancelUserInFlightStopped")
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-1",
                        componentPath = "stage-1/matrix-job",
                        statusAtEnd = BuildStatus.RUNNING.name,
                        stageId = "stage-2",
                        containerId = "1"
                    ),
                    EndPosition(
                        position = "1-1",
                        componentPath = "stage-1/matrix-job (os=linux)",
                        statusAtEnd = BuildStatus.PREPARE_ENV.name,
                        stageId = "stage-2",
                        containerId = "1001",
                        matrixFlag = true
                    )
                )
            )
        val modelCancelPositions = listOf(
            EndPosition(
                position = "1-1",
                componentPath = "stage-1/matrix-job (os=linux)",
                statusAtEnd = BuildStatus.CANCELED.name,
                stageId = "stage-2",
                containerId = "1001",
                matrixFlag = true
            )
        )

        val aligned = stored.alignedTo(
            status = BuildStatus.CANCELED,
            model = model,
            modelCancelPositions = modelCancelPositions
        )

        Assertions.assertEquals(1, aligned!!.positionCount)
        Assertions.assertEquals("1001", aligned.positions!!.single().containerId)
        Assertions.assertNull(aligned.positions!!.single().taskId)
        Assertions.assertEquals(true, aligned.positions!!.single().matrixFlag)
    }

    @Test
    fun `aligned cancel keeps unsplit matrix parent job`() {
        val model = Model(
            name = "p",
            desc = null,
            stages = listOf(
                Stage(containers = emptyList(), id = "stage-0", name = "trigger"),
                Stage(
                    id = "stage-2",
                    name = "stage-1",
                    containers = listOf(
                        NormalContainer(
                            id = "1",
                            containerId = "1",
                            name = "matrix-job",
                            status = BuildStatus.CANCELED.name,
                            matrixGroupFlag = true,
                            elements = emptyList(),
                            groupContainers = null
                        )
                    )
                )
            )
        )
        val stored = BuildEndInfo.ofCancelUser(operator = "ccc", reasonCode = "bkBuildCancelUserInFlightStopped")
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-1",
                        componentPath = "stage-1/matrix-job",
                        statusAtEnd = BuildStatus.QUEUE.name,
                        stageId = "stage-2",
                        containerId = "1"
                    )
                )
            )

        val aligned = stored.alignedTo(status = BuildStatus.CANCELED, model = model)
            ?.withoutMatrixGroupShells(model)

        Assertions.assertEquals(1, aligned!!.positionCount)
        Assertions.assertEquals("1", aligned.positions!!.single().containerId)
    }

    @Test
    fun `preserve system cause when fail card has no reason`() {
        val existing = BuildEndInfo.ofCancelSystem(
            reasonCode = "bkBuildCancelSystemHeartbeat",
            reasonParams = listOf("agent-1")
        )
        val incoming = BuildEndInfo.of(endType = BuildEndType.FAIL_EXEC)

        val merged = incoming.preserveSystemCause(existing)

        Assertions.assertEquals(BuildEndType.FAIL_EXEC, merged.endType)
        Assertions.assertEquals("bkBuildCancelSystemHeartbeat", merged.reasonCode)
        Assertions.assertEquals(listOf("agent-1"), merged.reasonParams)
    }

    @Test
    fun `preserve system cause does not override incoming fail reason`() {
        val existing = BuildEndInfo.ofCancelSystem(reasonCode = "bkBuildCancelSystemHeartbeat")
        val incoming = BuildEndInfo.of(endType = BuildEndType.FAIL_QUALITY, reason = "指标超标")

        val merged = incoming.preserveSystemCause(existing)

        Assertions.assertEquals("指标超标", merged.reason)
        Assertions.assertNull(merged.reasonCode)
    }

    @Test
    fun `preserve system cause merges pause positions from cancel snapshot`() {
        val existing = BuildEndInfo.ofCancelSystem(
            reasonCode = "bkBuildCancelSystemJobExecTimeout",
            reasonParams = listOf("30")
        ).withPositions(
            listOf(
                EndPosition(
                    position = "1-1-1",
                    componentPath = "stage-1/job-A/pause",
                    statusAtEnd = BuildStatus.CANCELED.name,
                    reasonCode = BuildEndPositionCollector.REASON_PAUSE_TERMINATED,
                    stageId = "stage-2",
                    containerId = "1",
                    taskId = "e-pause"
                ),
                EndPosition(
                    position = "1-2",
                    componentPath = "stage-1/job-B",
                    statusAtEnd = BuildStatus.CANCELED.name,
                    stageId = "stage-2",
                    containerId = "2"
                )
            )
        )
        val incoming = BuildEndInfo.of(endType = BuildEndType.FAIL_EXEC).withPositions(
            listOf(
                EndPosition(
                    position = "1-3-1",
                    componentPath = "stage-1/job-C/Bash",
                    statusAtEnd = BuildStatus.FAILED.name,
                    endType = BuildEndType.FAIL_EXEC,
                    stageId = "stage-2",
                    containerId = "3",
                    taskId = "e-bash"
                )
            )
        )

        val merged = incoming.preserveSystemCause(existing)

        Assertions.assertEquals("bkBuildCancelSystemJobExecTimeout", merged.reasonCode)
        Assertions.assertEquals(listOf("30"), merged.reasonParams)
        val positions = merged.positions!!
        Assertions.assertEquals(2, positions.size)
        Assertions.assertTrue(positions.any { it.taskId == "e-bash" })
        val pause = positions.single { it.taskId == "e-pause" }
        Assertions.assertEquals(BuildEndType.FAIL_EXEC, pause.endType)
        Assertions.assertEquals(BuildEndPositionCollector.REASON_PAUSE_TERMINATED, pause.reasonCode)
        // 普通取消 Job 行不并进失败卡片
        Assertions.assertTrue(positions.none { it.containerId == "2" })
    }

    @Test
    fun `preserve system cause merges pause positions even when fail reason exists`() {
        val existing = BuildEndInfo.ofCancelSystem(reasonCode = "bkBuildCancelSystemHeartbeat")
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1-1-1",
                        componentPath = "stage-1/job-A/pause",
                        statusAtEnd = BuildStatus.CANCELED.name,
                        reasonCode = BuildEndPositionCollector.REASON_PAUSE_TERMINATED,
                        stageId = "stage-2",
                        containerId = "1",
                        taskId = "e-pause"
                    )
                )
            )
        val incoming = BuildEndInfo.of(endType = BuildEndType.FAIL_QUALITY, reason = "指标超标")
            .withPositions(
                listOf(
                    EndPosition(
                        position = "1",
                        componentPath = "stage-1",
                        statusAtEnd = BuildStatus.QUALITY_CHECK_FAIL.name,
                        endType = BuildEndType.FAIL_QUALITY,
                        stageId = "stage-2",
                        containerId = ""
                    )
                )
            )

        val merged = incoming.preserveSystemCause(existing)

        Assertions.assertEquals("指标超标", merged.reason)
        Assertions.assertNull(merged.reasonCode)
        Assertions.assertEquals(BuildEndType.FAIL_MULTIPLE, merged.endType)
        Assertions.assertEquals(2, merged.positionCount)
        Assertions.assertTrue(merged.positions!!.any { it.taskId == "e-pause" })
    }

    @Test
    fun `inherited operator follows the user through any parent depth`() {
        val root = BuildEndInfo.ofCancelUser(
            operator = "xxx",
            reasonCode = "bkBuildCancelUserManual"
        )
        Assertions.assertEquals(
            "xxx",
            BuildEndInfo.inheritedCancelOperator(root, "oauth-holder")
        )

        var operator: String? = "xxx"
        repeat(5) { depth ->
            val info = BuildEndInfo.ofCancelParentPipeline(
                reasonCode = "bkBuildCancelParentPipeline",
                parentPipelineInfo = ParentPipelineInfo(
                    projectId = "p",
                    pipelineId = "pipe",
                    buildId = "b$depth",
                    operator = operator
                )
            )
            operator = BuildEndInfo.inheritedCancelOperator(info, "layer-$depth-holder")
            Assertions.assertEquals("xxx", operator)
        }
    }

    @Test
    fun `inherited operator is empty for system cancel and parent cancel without a user`() {
        val system = BuildEndInfo.ofCancelSystem(reasonCode = "bkBuildCancelSystemConcurrencyPriority")
        Assertions.assertNull(BuildEndInfo.inheritedCancelOperator(system, "newer-build-starter"))

        val parentWithoutUser = BuildEndInfo.ofCancelParentPipeline(
            reasonCode = "bkBuildCancelParentPipeline",
            parentPipelineInfo = ParentPipelineInfo(
                projectId = "p",
                pipelineId = "pipe",
                buildId = "b",
                operator = null
            )
        )
        Assertions.assertNull(BuildEndInfo.inheritedCancelOperator(parentWithoutUser, "oauth-holder"))
        Assertions.assertNull(
            BuildEndInfo.inheritedCancelOperator(parentWithoutUser, BuildEndInfo.SYSTEM_CANCEL_USER)
        )
    }

    @Test
    fun `inherited operator falls back to stored cancel user only before end info is saved`() {
        Assertions.assertEquals("xxx", BuildEndInfo.inheritedCancelOperator(null, "xxx"))
        Assertions.assertNull(BuildEndInfo.inheritedCancelOperator(null, BuildEndInfo.SYSTEM_CANCEL_USER))
        Assertions.assertNull(BuildEndInfo.inheritedCancelOperator(null, " "))
        Assertions.assertNull(BuildEndInfo.inheritedCancelOperator(null, null))
    }

    @Test
    fun `confirmed operator keeps real users and drops the system placeholder`() {
        Assertions.assertEquals("xxx", BuildEndInfo.confirmedOperator("xxx"))
        Assertions.assertNull(BuildEndInfo.confirmedOperator(BuildEndInfo.SYSTEM_CANCEL_USER))
        Assertions.assertNull(BuildEndInfo.confirmedOperator(""))
        Assertions.assertNull(BuildEndInfo.confirmedOperator("  "))
        Assertions.assertNull(BuildEndInfo.confirmedOperator(null))
    }
}
