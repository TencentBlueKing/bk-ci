package com.tencent.devops.process.engine.control.command.container.impl

import com.tencent.devops.common.api.util.Watcher
import com.tencent.devops.common.event.dispatcher.pipeline.PipelineEventDispatcher
import com.tencent.devops.common.event.enums.ActionType
import com.tencent.devops.common.event.pojo.pipeline.IPipelineEvent
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.option.JobControlOption
import com.tencent.devops.common.pipeline.option.MatrixControlOption
import com.tencent.devops.process.engine.control.command.container.ContainerContext
import com.tencent.devops.process.engine.control.command.stage.StageContext
import com.tencent.devops.process.engine.control.command.stage.impl.StartContainerStageCmd
import com.tencent.devops.process.engine.pojo.PipelineBuildContainer
import com.tencent.devops.process.engine.pojo.PipelineBuildContainerControlOption
import com.tencent.devops.process.engine.pojo.PipelineBuildStage
import com.tencent.devops.process.engine.pojo.event.PipelineBuildContainerEvent
import com.tencent.devops.process.engine.pojo.event.PipelineBuildStageEvent
import com.tencent.devops.process.engine.service.PipelineContainerService
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MatrixRetryDispatchTest {
    @Test
    fun `stage waits for retried matrix children and dispatches only queued jobs`() {
        val sent = mutableListOf<PipelineBuildContainerEvent>()
        val dispatcher = object : PipelineEventDispatcher {
            override fun dispatch(vararg events: IPipelineEvent) {
                sent.addAll(events.filterIsInstance<PipelineBuildContainerEvent>())
            }
        }
        val parent = PipelineBuildContainer(
            projectId = "p", pipelineId = "pipeline", buildId = "build", stageId = "stage-2",
            containerId = "2", containerHashId = "hash", jobId = "matrix", seq = 2,
            matrixGroupId = null, matrixGroupFlag = true, containPostTaskFlag = false,
            containerType = "normal", status = BuildStatus.QUEUE, executeCount = 2,
            controlOption = PipelineBuildContainerControlOption(
                JobControlOption(), MatrixControlOption(totalCount = 3, finishCount = 1)
            )
        )
        val stageCmd = StartContainerStageCmd(dispatcher, mockk())
        val stage = PipelineBuildStage("p", "pipeline", "build", "stage-2", 2, BuildStatus.QUEUE, controlOption = null)
        fun refreshStage(): BuildStatus {
            val event = PipelineBuildStageEvent("test", "p", "pipeline", "user", "build", "stage-2", ActionType.REFRESH)
            val context = StageContext(
                stage, listOf(parent), stage.status, event, "", debug = false,
                variables = emptyMap(), watcher = Watcher("stage"), executeCount = 2
            )
            stageCmd.execute(context)
            return context.buildStatus
        }
        assertEquals(BuildStatus.RUNNING, refreshStage())
        val start = sent.single()
        assertEquals("2", start.containerId)
        assertEquals(ActionType.START, start.actionType)
        val children = (2001..2003).map {
            parent.copy(
                containerId = it.toString(), seq = it, matrixGroupId = "2", matrixGroupFlag = false,
                status = if (it == 2003) BuildStatus.SUCCEED else BuildStatus.QUEUE,
                executeCount = if (it == 2003) 1 else 2,
                controlOption = PipelineBuildContainerControlOption(JobControlOption())
            )
        }
        val service = mockk<PipelineContainerService>(relaxUnitFun = true)
        every { service.listGroupContainers("p", "build", "2") } returns children
        val matrixCmd = MatrixExecuteContainerCmd(service, dispatcher, mockk(relaxed = true))
        fun refreshMatrix() {
            val ctx = ContainerContext(
                parent, emptyList(), BuildStatus.RUNNING, start, "",
                variables = emptyMap(), watcher = Watcher("matrix"), executeCount = 2
            )
            matrixCmd.execute(ctx)
            parent.status = ctx.buildStatus
        }
        stage.status = BuildStatus.RUNNING
        refreshMatrix()
        assertEquals(listOf("2", "2001", "2002"), sent.map { it.containerId })
        assertEquals(listOf(2, 2, 2), sent.map { it.executeCount })
        assertEquals(BuildStatus.RUNNING, refreshStage())
        children[0].status = BuildStatus.SUCCEED
        children[1].status = BuildStatus.RUNNING
        refreshMatrix()
        assertEquals(BuildStatus.RUNNING, refreshStage())
        children[1].status = BuildStatus.SUCCEED
        refreshMatrix()
        assertEquals(BuildStatus.SUCCEED, refreshStage())
        assertEquals(3, sent.size)
    }
}
