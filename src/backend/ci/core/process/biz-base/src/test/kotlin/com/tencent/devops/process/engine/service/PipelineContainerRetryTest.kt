package com.tencent.devops.process.engine.service

import com.tencent.devops.common.event.enums.ActionType
import com.tencent.devops.common.pipeline.container.Container
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.container.VMBuildContainer
import com.tencent.devops.common.pipeline.enums.BuildScriptType
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.pipeline.enums.StartType
import com.tencent.devops.common.pipeline.option.JobControlOption
import com.tencent.devops.common.pipeline.pojo.element.ElementAdditionalOptions
import com.tencent.devops.common.pipeline.pojo.element.ElementPostInfo
import com.tencent.devops.common.pipeline.pojo.element.agent.LinuxScriptElement
import com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentIDDispatchType
import com.tencent.devops.process.engine.dao.PipelineBuildContainerDao
import com.tencent.devops.process.engine.pojo.PipelineBuildContainer
import com.tencent.devops.process.engine.pojo.PipelineBuildContainerControlOption
import com.tencent.devops.process.engine.pojo.PipelineBuildTask
import com.tencent.devops.process.engine.service.record.ContainerBuildRecordService
import com.tencent.devops.process.pojo.app.StartBuildContext
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordTask
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.LocalDateTime
import org.jooq.DSLContext
import org.jooq.TransactionalRunnable
import org.jooq.impl.DefaultConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PipelineContainerRetryTest {
    private val dsl = mockk<DSLContext>()
    private val dao = mockk<PipelineBuildContainerDao>(relaxUnitFun = true)
    private val tasks = mockk<PipelineTaskService>(relaxUnitFun = true)
    private val records = mockk<ContainerBuildRecordService>(relaxUnitFun = true)
    private val service = PipelineContainerService(
        mockk(), mockk(), mockk(), dsl, mockk(relaxed = true), tasks, mockk(), records, dao
    )
    private val start = LocalDateTime.of(2026, 1, 1, 12, 0)
    private val end = start.plusMinutes(1)
    private val context = StartBuildContext.init4SendBuildStartEvent(
        "user", "p", "pipeline", "build", 1, null, ActionType.START, 2,
        "first", StartType.MANUAL, BuildStatus.QUEUE, false, ChannelCode.BS
    ).copy(retryStartTaskId = "target", retryTaskInStageId = "stage-2")
    private val updated = mutableListOf<PipelineBuildTask>()
    private val details = mutableListOf<BuildRecordTask>()

    private fun job(id: String, status: BuildStatus, group: String? = null) = PipelineBuildContainer(
        projectId = "p", pipelineId = "pipeline", buildId = "build", stageId = "stage-2",
        containerId = id, containerHashId = "hash-$id", jobId = "job-$id", seq = id.toInt(),
        matrixGroupId = group, matrixGroupFlag = group == null && id == "2", containPostTaskFlag = false,
        containerType = "normal", status = status, startTime = start, endTime = end,
        controlOption = PipelineBuildContainerControlOption(JobControlOption())
    )

    private fun task(id: String, status: BuildStatus, seq: Int = 2, job: String = "1") = PipelineBuildTask(
        projectId = "p", pipelineId = "pipeline", buildId = "build", stageId = "stage-2",
        containerId = job, containerHashId = "hash-$job", containerType = "normal",
        taskId = id, taskSeq = seq, taskName = id, taskType = "linuxScript", taskAtom = "linuxScript",
        status = status, taskParams = mutableMapOf("version" to "1.*"), starter = "user",
        additionalOptions = ElementAdditionalOptions(continueWhenFailed = true, manualSkip = true),
        approver = null, subProjectId = null, subBuildId = null, startTime = start, endTime = end,
        errorMsg = if (status.isFailure()) "original failure" else null
    )

    private fun prepare(
        ctx: StartBuildContext,
        model: Container,
        parent: PipelineBuildContainer,
        history: List<PipelineBuildTask>
    ) {
        val stage = Stage(id = "stage-2", containers = listOf(model))
        assertFalse(ctx.needSkipWhenStageFailRetry(stage))
        assertFalse(ctx.needSkipCompletedContainerWhenTaskRetry(stage, model))
        assertFalse(ctx.isRetryFailedContainer(stage, model))
        val containers = mutableListOf<Pair<PipelineBuildContainer, Container>>()
        service.prepareBuildContainerTasks(
            stage, model, ctx, mutableListOf(), mutableListOf(), updated, containers,
            mutableListOf(), details, listOf(parent), history
        )
        assertEquals(parent, containers.single().first)
        assertTrue(ctx.needUpdateStage)
        assertEquals(2, parent.executeCount)
    }

    private fun matrix(
        ctx: StartBuildContext,
        children: List<PipelineBuildContainer>,
        history: List<PipelineBuildTask>
    ) {
        every { dsl.transaction(any<TransactionalRunnable>()) } answers {
            firstArg<TransactionalRunnable>().run(DefaultConfiguration())
        }
        every { dao.listByMatrixGroupId(dsl, "p", "build", "2") } returns children
        children.forEach { child ->
            every { tasks.listContainerBuildTasks("p", "build", child.containerId) } returns
                    history.filter { it.containerId == child.containerId }
        }
        val parent = job("2", children.first().status)
        val model = NormalContainer(id = "2", containerId = "2", matrixGroupFlag = true, status = parent.status.name)
        prepare(ctx, model, parent, history)
        assertEquals(BuildStatus.QUEUE, parent.status)
        assertEquals(start, parent.startTime)
        assertNull(parent.endTime)
    }

    @Test
    fun `stage retry resets failed and canceled matrix jobs including VM tasks but leaves success alone`() {
        val failed = job("2001", BuildStatus.FAILED, "2")
        val canceled = job("2002", BuildStatus.CANCELED, "2")
        val success = job("2003", BuildStatus.SUCCEED, "2")
        val history = listOf(failed, canceled).flatMap {
            listOf(task("startVM-${it.containerId}", BuildStatus.SUCCEED, 1, it.containerId),
                task("step-${it.containerId}", it.status, 2, it.containerId))
        }
        matrix(
            context.copy(stageRetry = true, retryStartTaskId = "stage-2", retryFailedContainer = true),
            listOf(failed, canceled, success), history
        )
        listOf(failed, canceled).forEach { child ->
            assertEquals(BuildStatus.QUEUE, child.status)
            assertNull(child.startTime)
            assertNull(child.endTime)
            verify { dao.batchUpdate(any(), listOf(child)) }
            verify { tasks.batchUpdate(any(), history.filter { it.containerId == child.containerId }) }
            verify {
                records.cloneMatrixChildRecordsForRetry(
                    any(), "p", "pipeline", "build", child.containerId, 1, 2,
                    setOf("startVM-${child.containerId}", "step-${child.containerId}"), emptySet(), true, false
                )
            }
        }
        assertTrue(history.all { it.status == BuildStatus.QUEUE && it.executeCount == 2 && it.errorMsg == null })
        assertEquals(job("2003", BuildStatus.SUCCEED, "2"), success)
    }

    @Test
    fun `retry canceled child does not restart failed sibling`() {
        val canceled = job("2001", BuildStatus.CANCELED, "2")
        val failed = job("2002", BuildStatus.FAILED, "2")
        val target = task("target", BuildStatus.CANCELED, job = "2001")
        matrix(
            context.copy(retryMatrixGroupId = "2", retryMatrixContainerId = "2001"),
            listOf(canceled, failed), listOf(target)
        )
        assertEquals(BuildStatus.QUEUE, canceled.status)
        assertEquals(BuildStatus.QUEUE, target.status)
        assertEquals(job("2002", BuildStatus.FAILED, "2"), failed)
        verify(exactly = 0) { tasks.listContainerBuildTasks("p", "build", "2002") }
    }

    @Test
    fun `retry failed child resets all its tasks but leaves canceled sibling alone`() {
        val failed = job("2001", BuildStatus.FAILED, "2")
        val canceled = job("2002", BuildStatus.CANCELED, "2")
        val vm = task("startVM-2001", BuildStatus.SUCCEED, 1, "2001")
        val target = task("target", BuildStatus.FAILED, 2, "2001")
        val after = task("after", BuildStatus.UNEXEC, 3, "2001")
        matrix(
            context.copy(retryMatrixGroupId = "2", retryMatrixContainerId = "2001"),
            listOf(failed, canceled), listOf(vm, target, after)
        )
        assertEquals(BuildStatus.QUEUE, failed.status)
        assertTrue(listOf(vm, target, after).all { it.status == BuildStatus.QUEUE && it.executeCount == 2 })
        assertEquals(job("2002", BuildStatus.CANCELED, "2"), canceled)
        verify(exactly = 0) { tasks.listContainerBuildTasks("p", "build", "2002") }
    }

    @Test
    fun `skip middle child step leaves child queued for remaining work`() {
        val child = job("2001", BuildStatus.FAILED, "2")
        val vm = task("startVM-2001", BuildStatus.SUCCEED, 1, "2001")
        val target = task("target", BuildStatus.FAILED, 2, "2001")
        val after = task("after", BuildStatus.UNEXEC, 3, "2001")
        matrix(
            context.copy(retryMatrixGroupId = "2", retryMatrixContainerId = "2001", skipFailedTask = true),
            listOf(child), listOf(vm, target, after)
        )
        assertEquals(BuildStatus.QUEUE, child.status)
        assertEquals(BuildStatus.SKIP, target.status)
        assertEquals(BuildStatus.QUEUE, vm.status)
        assertEquals(BuildStatus.QUEUE, after.status)
    }

    @Test
    fun `skip last failed child step closes only that child and does not reset VM`() {
        val child = job("2001", BuildStatus.FAILED, "2")
        val vm = task("startVM-2001", BuildStatus.SUCCEED, 1, "2001")
        val target = task("target", BuildStatus.FAILED, 2, "2001")
        matrix(
            context.copy(retryMatrixGroupId = "2", retryMatrixContainerId = "2001", skipFailedTask = true),
            listOf(child), listOf(vm, target)
        )
        assertEquals(BuildStatus.SUCCEED, child.status)
        assertEquals(end, child.endTime)
        assertEquals(1, vm.executeCount)
        assertEquals(BuildStatus.SKIP, target.status)
        assertEquals("original failure", target.errorMsg)
        verify {
            records.cloneMatrixChildRecordsForRetry(
                any(), "p", "pipeline", "build", "2001", 1, 2, emptySet(), setOf("target"), false, true
            )
        }
    }

    private fun skip(
        history: List<PipelineBuildTask>,
        reuse: Boolean = false,
        ctx: StartBuildContext = context.copy(skipFailedTask = true)
    ): PipelineBuildContainer {
        val model = VMBuildContainer(
            id = "1", containerId = "1", jobId = "root", status = BuildStatus.FAILED.name,
            dispatchType = ThirdPartyAgentIDDispatchType("agent", null, dockerInfo = null, reusedInfo = null),
            elements = history.filterNot { it.taskId.startsWith("startVM-") }.map {
                LinuxScriptElement(
                    name = it.taskId, id = it.taskId, scriptType = BuildScriptType.SHELL, script = "exit 1",
                    status = it.status.name, continueNoneZero = false, additionalOptions = it.additionalOptions
                )
            }
        )
        if (reuse) ctx.agentReuseJobIds = setOf("root")
        val job = job("1", BuildStatus.FAILED)
        prepare(ctx, model, job, history)
        return job
    }

    @Test
    fun `skip final step retains failure and does not leave post queued`() {
        val post = task("post", BuildStatus.UNEXEC, 3)
        post.additionalOptions!!.elementPostInfo = ElementPostInfo("", "", "target", "target", 0)
        val target = task("target", BuildStatus.FAILED)
        val vm = task("startVM-1", BuildStatus.SUCCEED, 1)
        val job = skip(listOf(vm, task("before", BuildStatus.SUCCEED), target, post))
        assertEquals(BuildStatus.SUCCEED, job.status)
        assertEquals(end, job.endTime)
        assertEquals(listOf(target, post), updated)
        assertTrue(updated.all { it.status == BuildStatus.SKIP })
        assertEquals("original failure", target.errorMsg)
        assertEquals(false, target.taskParams["canSkip"])
        assertEquals(end, target.endTime)
        assertTrue(details.isEmpty())
    }

    @Test
    fun `skip with downstream work requeues VM and following steps only`() {
        val after = task("after", BuildStatus.SUCCEED, 3)
        val vm = task("startVM-1", BuildStatus.SUCCEED, 1)
        val job = skip(listOf(vm, task("target", BuildStatus.FAILED), after))
        assertEquals(BuildStatus.QUEUE, job.status)
        assertEquals(BuildStatus.QUEUE, after.status)
        assertEquals(BuildStatus.QUEUE, vm.status)
        assertEquals("after", details.single().taskId)
    }

    @Test
    fun `skip does not hide a previous failure`() {
        val job = skip(listOf(task("before", BuildStatus.FAILED), task("target", BuildStatus.FAILED)))
        assertEquals(BuildStatus.QUEUE, job.status)
    }

    @Test
    fun `stage rerun clears previous skip marker and resets the task`() {
        val target = task("target", BuildStatus.SKIP)
        val step = LinuxScriptElement(
            name = "target", id = "target", scriptType = BuildScriptType.SHELL, script = "exit 1",
            status = "FAILED", continueNoneZero = false, additionalOptions = target.additionalOptions
        ).apply {
            canRetry = false
            canSkip = false
        }
        val model = NormalContainer(id = "1", status = "SUCCEED", elements = listOf(step))
        val ctx = context.copy(stageRetry = true, retryStartTaskId = "stage-2")
        prepare(ctx, model, job("1", BuildStatus.SUCCEED), listOf(target))
        assertEquals(BuildStatus.QUEUE, target.status)
        assertNull(target.taskParams["canSkip"])
        assertEquals(true, step.additionalOptions?.manualSkip)
        assertNull(details.single().status)
    }

    @Test
    fun `stage skip closes job with only failed steps`() {
        val history = listOf(task("first", BuildStatus.FAILED), task("second", BuildStatus.FAILED, 3))
        val ctx = context.copy(skipFailedTask = true, stageRetry = true, retryStartTaskId = "stage-2")
        assertEquals(BuildStatus.SUCCEED, skip(history, ctx = ctx).status)
        assertTrue(history.all { it.status == BuildStatus.SKIP })
        assertTrue(details.isEmpty())
    }

    @Test
    fun `stage skip requeues successful steps that still have to run`() {
        val first = task("first", BuildStatus.SUCCEED)
        val second = task("second", BuildStatus.FAILED, 3)
        val ctx = context.copy(skipFailedTask = true, stageRetry = true, retryStartTaskId = "stage-2")
        assertEquals(BuildStatus.QUEUE, skip(listOf(first, second), ctx = ctx).status)
        assertEquals(BuildStatus.QUEUE, first.status)
        assertEquals(BuildStatus.SKIP, second.status)
        assertEquals("first", details.single().taskId)
    }

    @Test
    fun `skip does not turn VM startup failure into success`() {
        val vm = task("startVM-1", BuildStatus.FAILED, 1)
        assertEquals(BuildStatus.QUEUE, skip(listOf(vm, task("target", BuildStatus.FAILED))).status)
        assertEquals(BuildStatus.QUEUE, vm.status)
    }

    @Test
    fun `skip does not bypass agent reuse root`() {
        val vm = task("startVM-1", BuildStatus.SUCCEED, 1)
        assertEquals(BuildStatus.QUEUE, skip(listOf(vm, task("target", BuildStatus.FAILED)), true).status)
        assertEquals(BuildStatus.QUEUE, vm.status)
    }
}
