package com.tencent.devops.process.engine.api

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.client.Client
import com.tencent.devops.dispatch.api.ServiceDispatchJobResource
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.redis.properties.RedisSplitProperties
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.process.engine.control.DockerWorkerSession
import com.tencent.devops.process.engine.pojo.PipelineBuildTask
import com.tencent.devops.process.engine.service.PipelineContainerService
import com.tencent.devops.dispatch.pojo.DockerWorkerRequest
import com.tencent.devops.process.engine.common.VMUtils
import com.tencent.devops.process.engine.control.BuildingHeartBeatUtils
import com.tencent.devops.process.engine.control.CancelTaskSignalService
import com.tencent.devops.process.engine.service.PipelineProgressRateService
import com.tencent.devops.process.engine.service.PipelineTaskService
import com.tencent.devops.process.engine.service.PipelineRuntimeService
import com.tencent.devops.process.engine.service.vmbuild.EngineVMBuildService
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class DockerWorkerExecutionTest {
    private val tasks = mockk<PipelineTaskService>()
    private val heartbeat = mockk<BuildingHeartBeatUtils>(relaxed = true)
    private val signals = mockk<CancelTaskSignalService>(relaxed = true)
    private val progress = mockk<PipelineProgressRateService>(relaxed = true)
    private val redis = spyk(RedisOperation(mockk(relaxed = true), splitMode = RedisSplitProperties.Mode.ONLY_MASTER))
    private val client = mockk<Client>()
    private val containers = mockk<PipelineContainerService>()
    private val runtime = mockk<PipelineRuntimeService>()
    private val engine = EngineVMBuildService(
        runtime, mockk(), mockk(), mockk(), mockk(), null, mockk(), mockk(), tasks, mockk(),
        mockk(), client, containers, mockk(), mockk(), heartbeat, signals, redis, progress, mockk()
    )
    private val api = BuildJobResourceImpl(engine, mockk())
    private val name = DockerWorkerRequest.vmName("bkci-tpa-old", 1, "vm")

    @Test
    fun steadyHeartbeatsKeepTheOriginalPath() {
        repeat(100) {
            api.jobHeartbeat("b", "1", name)
            api.jobHeartbeatV1("p", "b", "1", name, 1, null)
        }
        verify(exactly = 200) { heartbeat.addHeartBeat("b", "1", any()) }
        verify(exactly = 100) { progress.reportProgressRate("p", "b", 1, null) }
        verify(exactly = 100) { signals.drainCancelTaskIds("b", "1") }
        verify { listOf(redis, tasks, containers, client) wasNot io.mockk.Called }
    }

    @Test
    fun rejectedStartCannotLockOrChangeProcessState() {
        val dispatch = mockk<ServiceDispatchJobResource>()
        every { client.get(ServiceDispatchJobResource::class) } returns dispatch
        every { dispatch.confirmStartup(DockerWorkerRequest("b", "1", 1, "bkci-tpa-old")) } returns Result(false)
        assertThrows(ErrorCodeException::class.java) { api.jobStarted("p", "b", "1", name, "0") }
        verify(exactly = 1) { dispatch.confirmStartup(any()) }
        verify { listOf(redis, tasks, heartbeat, runtime, containers) wasNot io.mockk.Called }
    }

    @Test
    fun onlyTheSuccessfulAttemptCanEndTheJob() {
        val owner = requireNotNull(DockerWorkerSession.parse(name))
        val task = mockk<PipelineBuildTask> {
            every { executeCount } returns 1
            every { status } returns BuildStatus.SUCCEED
            every { taskParams } returns mutableMapOf(DockerWorkerSession.ATTEMPT to owner.attemptId)
        }
        owner.checkTask(task)
        assertThrows(ErrorCodeException::class.java) { owner.copy(executeCount = 2).checkTask(task) }
        assertThrows(ErrorCodeException::class.java) { owner.copy(attemptId = "other").checkTask(task) }
    }

    @Test
    fun failedStartupCannotEndReplacementWithSameExecution() {
        val startup = mockk<PipelineBuildTask> {
            every { taskId } returns VMUtils.genStartVMTaskId("1")
            every { status } returns BuildStatus.SUCCEED
            every { executeCount } returns 1
            every { taskParams } returns mutableMapOf(DockerWorkerSession.ATTEMPT to "bkci-tpa-new")
        }
        every { tasks.listContainerBuildTasks("p", "b", "1") } returns listOf(startup)
        assertThrows(ErrorCodeException::class.java) { api.jobEnd("p", "b", "1", name, null) }
        verify(exactly = 0) { redis.delete(key = "build:b:job:1:ending_task") }
    }

    @Test
    fun endOnStartupFailureCannotFinishAStillPendingTask() {
        every { tasks.listContainerBuildTasks("p", "b", "1") } returns listOf(mockk {
            every { taskId } returns VMUtils.genStartVMTaskId("1")
            every { executeCount } returns 1
            every { status } returns BuildStatus.RUNNING
        })
        assertThrows(ErrorCodeException::class.java) { api.jobEnd("p", "b", "1", name, null) }
        verify { runtime wasNot io.mockk.Called }
        verify(exactly = 0) { redis.delete(key = "build:b:job:1:ending_task") }
    }

    @Test
    fun unmanagedHeartbeatDoesNotValidateOrCallDispatch() {
        api.jobHeartbeat("b", "1", "vm")
        api.jobHeartbeatV1("p", "b", "1", "vm", 1, null)
        verify { listOf(tasks, client) wasNot io.mockk.Called }
        verify(exactly = 1) { signals.drainCancelTaskIds("b", "1") }
    }
}
