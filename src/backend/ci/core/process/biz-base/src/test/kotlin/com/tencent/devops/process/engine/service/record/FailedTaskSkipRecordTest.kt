package com.tencent.devops.process.engine.service.record

import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.enums.BuildScriptType
import com.tencent.devops.common.pipeline.pojo.element.ElementAdditionalOptions
import com.tencent.devops.common.pipeline.pojo.element.agent.LinuxScriptElement
import com.tencent.devops.common.pipeline.pojo.element.matrix.MatrixStatusElement
import com.tencent.devops.common.pipeline.utils.ModelUtils
import com.tencent.devops.process.dao.record.BuildRecordContainerDao
import com.tencent.devops.process.dao.record.BuildRecordStageDao
import com.tencent.devops.process.dao.record.BuildRecordTaskDao
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordContainer
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordStage
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordTask
import com.tencent.devops.process.pojo.pipeline.record.MergeBuildRecordParam
import com.tencent.devops.process.service.record.PipelineRecordModelService
import com.tencent.devops.process.service.record.PipelineRecordModelService.Companion.SKIPPED_FAILED_TASK_IDS
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.time.LocalDateTime
import org.jooq.DSLContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class FailedTaskSkipRecordTest {
    private val dsl = mockk<DSLContext>()
    private val containers = mockk<BuildRecordContainerDao>()
    private val tasks = mockk<BuildRecordTaskDao>()
    private val stages = mockk<BuildRecordStageDao>()
    private val model = PipelineRecordModelService(stages, containers, tasks, mockk(), dsl, mockk())
    private val service = ContainerBuildRecordService(
        dsl, containers, tasks, model, mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk()
    )
    private val start = LocalDateTime.of(2026, 1, 1, 12, 0)
    private val job = BuildRecordContainer(
        buildId = "b", projectId = "p", pipelineId = "pipeline", resourceVersion = 1,
        stageId = "stage-2", containerId = "2001", executeCount = 1, containerType = "normal",
        containerVar = mutableMapOf("timeCost" to 10), status = "FAILED", matrixGroupId = "2",
        startTime = start, endTime = start.plusSeconds(10), timestamps = emptyMap()
    )
    private val task = BuildRecordTask(
        buildId = "b", projectId = "p", pipelineId = "pipeline", resourceVersion = 1,
        stageId = "stage-2", containerId = "2001", taskId = "target", taskSeq = 2, executeCount = 1,
        taskVar = mutableMapOf("errorMsg" to "reason", "timeCost" to 10), classType = "matrixStatus",
        atomCode = "script", status = "FAILED", startTime = start, endTime = job.endTime,
        asyncStatus = "FAILED", timestamps = emptyMap()
    )

    @Test
    fun `matrix skip copies failed detail and next full retry removes skip and timing`() {
        val savedJobs = slot<List<BuildRecordContainer>>()
        val savedTasks = slot<List<BuildRecordTask>>()
        every { containers.batchSave(dsl, capture(savedJobs)) } returns Unit
        every { tasks.batchSave(dsl, capture(savedTasks)) } returns Unit
        every { containers.getRecord(dsl, "p", "pipeline", "b", "2001", 1) } returns job
        every { tasks.getRecords(dsl, "p", "pipeline", "b", 1, "2001") } returns listOf(task)
        service.cloneMatrixChildRecordsForRetry(
            dsl, "p", "pipeline", "b", "2001", 1, 2, emptySet(), setOf("target"),
            refreshContainerStart = false, closedWithoutStart = true
        )
        val closed = savedJobs.captured.single()
        assertEquals("SUCCEED", closed.status)
        assertEquals(start, closed.startTime)
        assertEquals(job.endTime, closed.endTime)
        assertEquals(10, closed.containerVar["timeCost"])
        assertEquals(setOf("target"), closed.containerVar[SKIPPED_FAILED_TASK_IDS])
        assertEquals(task.copy(executeCount = 2), savedTasks.captured.single())
        assertFalse(job.containerVar.containsKey(SKIPPED_FAILED_TASK_IDS))

        every { containers.getRecord(dsl, "p", "pipeline", "b", "2001", 2) } returns closed
        every { tasks.getRecords(dsl, "p", "pipeline", "b", 2, "2001") } returns savedTasks.captured
        service.cloneMatrixChildRecordsForRetry(dsl, "p", "pipeline", "b", "2001", 2, 3, setOf("target"), emptySet())
        val queued = savedJobs.captured.single()
        assertNull(queued.status)
        assertNull(queued.startTime)
        assertNull(queued.endTime)
        assertFalse(queued.containerVar.containsKey(SKIPPED_FAILED_TASK_IDS))
        val rerun = savedTasks.captured.single()
        assertNull(rerun.status)
        assertNull(rerun.asyncStatus)
        assertFalse(rerun.taskVar.containsKey("errorMsg"))
    }

    @Test
    fun `ordinary job reads prior failure with disabled actions in new attempt`() {
        val stage = BuildRecordStage("b", "p", "pipeline", 1, "stage-2", 2, 2, mutableMapOf(), timestamps = mapOf())
        val record = job.copy(
            containerId = "1", matrixGroupId = null, executeCount = 2,
            containerVar = mutableMapOf(SKIPPED_FAILED_TASK_IDS to listOf("target"))
        )
        every { stages.getLatestRecords(dsl, "p", "pipeline", "b", 2) } returns listOf(stage)
        every { containers.getLatestNormalRecords(dsl, "p", "pipeline", "b", 2) } returns listOf(record)
        every { containers.getLatestMatrixRecords(dsl, "p", "pipeline", "b", 2) } returns emptyList()
        every { tasks.getLatestNormalRecords(dsl, "p", "b", 2, emptyList()) } returns
            listOf(task.copy(containerId = "1", classType = "linuxScript"))
        val base = mutableMapOf<String, Any>(
            "stages" to listOf(
                mutableMapOf("id" to "stage-2", "containers" to listOf(
                    mutableMapOf("id" to "1", "elements" to listOf(mutableMapOf("id" to "target")))
                ))
            )
        )
        val result = model.generateFieldRecordModelMap(
            MergeBuildRecordParam(
                projectId = "p", pipelineId = "pipeline", buildId = "b", executeCount = 2,
                recordModelMap = mutableMapOf(), pipelineBaseModelMap = base
            )
        )
        fun Map<*, *>.only(key: String) = (get(key) as List<*>).single() as Map<*, *>
        val container = result.only("stages").only("containers")
        assertFalse(container.containsKey(SKIPPED_FAILED_TASK_IDS))
        val step = container.only("elements")
        assertEquals("FAILED", step["status"])
        assertEquals("reason", step["errorMsg"])
        assertEquals(1, step["executeCount"])
        assertFalse(step.containsKey("additionalOptions"))
        assertEquals(false, step["canSkip"])
        assertEquals(false, step["canRetry"])
    }

    @Test
    fun `ordinary skipped failure disables actions only for display and a new failure restores them`() {
        val options = ElementAdditionalOptions(continueWhenFailed = true, manualSkip = true, manualRetry = true)
        fun step() = LinuxScriptElement(
            name = "target", id = "target", scriptType = BuildScriptType.SHELL, script = "exit 1",
            status = "FAILED", continueNoneZero = false, additionalOptions = options
        )
        fun display(status: String, skipped: Boolean): LinuxScriptElement {
            val step = step()
            if (skipped) {
                step.canRetry = false
                step.canSkip = false
            }
            val job = NormalContainer(id = "1", status = status, elements = listOf(step))
            ModelUtils.refreshCanRetry(Model("test", null, listOf(Stage(id = "stage-2", containers = listOf(job)))))
            return step
        }
        for (status in listOf("SUCCEED", "FAILED")) {
            val skipped = display(status, true)
            assertEquals(false, skipped.canRetry)
            assertEquals(false, skipped.canSkip)
            assertEquals(false, skipped.additionalOptions?.manualSkip)
            assertEquals(false, skipped.additionalOptions?.manualRetry)
        }
        assertEquals(true, options.manualSkip)
        assertEquals(true, options.manualRetry)
        val fresh = display("FAILED", false)
        assertEquals(true, fresh.canSkip)
        assertEquals(true, fresh.canRetry)
    }

    @Test
    fun `matrix template does not restore actions for skipped child or hide them on sibling`() {
        fun step() = MatrixStatusElement(
            status = "FAILED", stepId = null, originClassType = "linuxScript",
            originAtomCode = "script", originTaskAtom = "script"
        )
        val skipped = step().apply {
            canRetry = false
            canSkip = false
        }
        val failed = step()
        val template = step().apply {
            additionalOptions = ElementAdditionalOptions(continueWhenFailed = true, manualSkip = true)
        }
        val group = NormalContainer(
            id = "2", matrixGroupFlag = true, elements = listOf(template),
            groupContainers = mutableListOf(
                NormalContainer(id = "2001", status = "FAILED", elements = listOf(skipped)),
                NormalContainer(id = "2002", status = "FAILED", elements = listOf(failed))
            )
        )
        ModelUtils.refreshCanRetry(Model("test", null, listOf(Stage(id = "stage-2", containers = listOf(group)))))
        assertEquals(false, skipped.canRetry)
        assertEquals(false, skipped.canSkip)
        assertEquals(false, skipped.additionalOptions?.manualSkip)
        assertEquals(true, template.additionalOptions?.manualSkip)
        assertEquals(true, failed.canRetry)
        assertEquals(true, failed.canSkip)
    }
}
