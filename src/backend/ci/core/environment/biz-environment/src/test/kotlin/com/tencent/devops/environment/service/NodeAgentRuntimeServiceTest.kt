package com.tencent.devops.environment.service

import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NodeAgentRuntimeServiceTest {
    private val service = NodeAgentRuntimeService(mockk(), mockk(), mockk(), mockk())

    @Test
    fun `missing metrics match only when no runtime filter is active`() {
        assertTrue(service.matchRuntimeFilter(null, null, " "))
        assertFalse(service.matchRuntimeFilter(null, null, null, busyTaskSize = 0))
        assertFalse(service.matchRuntimeFilter(null, null, null, dockerBusyTaskSize = 0))
        assertFalse(service.matchRuntimeFilter(null, 4, null))
        assertFalse(service.matchRuntimeFilter(null, null, "8"))
    }

    @Test
    fun `all requested host and task values must match`() {
        val runtime = NodeAgentRuntimeService.NodeAgentRuntime(
            busyTaskSize = 0, parallelTaskCount = null, parallelTaskCountDefault = true,
            dockerBusyTaskSize = 1, dockerParallelTaskCount = null, dockerParallelTaskCountDefault = true,
            ncpus = 4, memTotal = "8 GB", memTotalBytes = null
        )
        assertTrue(service.matchRuntimeFilter(runtime, 4, "8", 0, 1))
        assertFalse(service.matchRuntimeFilter(runtime, 4, "8", 0, 0))
        assertFalse(service.matchRuntimeFilter(runtime, 4, "16", 0, 1))
    }
}
