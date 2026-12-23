package com.tencent.devops.process.engine.api

import com.tencent.devops.common.api.exception.ClientException
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.client.Client
import com.tencent.devops.dispatch.api.ServiceDispatchJobResource
import com.tencent.devops.dispatch.pojo.DockerWorkerRequest
import com.tencent.devops.process.engine.control.DockerWorkerSession
import feign.Request
import feign.RetryableException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class DockerWorkerGateTest {
    private val client = mockk<Client>()
    private val dispatch = mockk<ServiceDispatchJobResource>()
    private val attempt = DockerWorkerRequest("b", "1", 2, "bkci-tpa-current")
    private val name = DockerWorkerRequest.vmName(attempt.attemptId, 2, "pool:docker")

    @Test
    fun ordinaryWorkersStayLocalAndMalformedMarkersFailClosed() {
        assertEquals(null, DockerWorkerSession.parse("host"))
        listOf("@bkci-tpa-bad", "@bkci-tpa-:1:v", "@bkci-tpa-id:0:v").forEach {
            assertThrows(ErrorCodeException::class.java) { DockerWorkerSession.parse(it) }
        }
        verify { client wasNot io.mockk.Called }
    }

    @Test
    fun dispatchIsOnlyContactedOnStartup() {
        every { client.get(ServiceDispatchJobResource::class) } returns dispatch
        every { dispatch.confirmStartup(any()) } returns Result(false)
        every { dispatch.confirmStartup(attempt) } returns Result(true)
        val worker = requireNotNull(DockerWorkerSession.parse(name))
        worker.confirmStart(client, "b", "1")
        assertEquals("pool:docker", worker.vmName)
        assertEquals(2, worker.executeCount)
        assertEquals(attempt.attemptId, worker.attemptId)
        repeat(100) { assertEquals(worker, DockerWorkerSession.parse(name)) }
        verify(exactly = 1) { dispatch.confirmStartup(any()) }
        val rejected = assertThrows(ErrorCodeException::class.java) {
            worker.copy(attemptId = "bkci-tpa-old").confirmStart(client, "b", "1")
        }
        assertEquals(400, rejected.statusCode)
    }

    @Test
    fun lostConfirmationResponseLetsWorkerRetryTheSameAttempt() {
        val timeout = RetryableException(-1, "read timeout", Request.HttpMethod.POST, null as Long?, mockk())
        every { client.get(ServiceDispatchJobResource::class) } returns dispatch
        every { dispatch.confirmStartup(attempt) } throws timeout andThen Result(true)
        val worker = requireNotNull(DockerWorkerSession.parse(name))
        val failure = assertThrows(ErrorCodeException::class.java) { worker.confirmStart(client, "b", "1") }
        assertEquals(503, failure.statusCode)
        assertSame(timeout, failure.cause)
        verify(exactly = 1) { dispatch.confirmStartup(attempt) }
        worker.confirmStart(client, "b", "1")
        verify(exactly = 2) { dispatch.confirmStartup(attempt) }
    }

    @Test
    fun missingDispatchInstanceIsRetryableByWorkerOnly() {
        every { client.get(ServiceDispatchJobResource::class) } throws ClientException("no instance")
        val worker = requireNotNull(DockerWorkerSession.parse(name))
        val failure = assertThrows(ErrorCodeException::class.java) { worker.confirmStart(client, "b", "1") }
        assertEquals(503, failure.statusCode)
        verify(exactly = 1) { client.get(ServiceDispatchJobResource::class) }
    }

    @Test
    fun rpcErrorNeverGrantsAdmission() {
        every { client.get(ServiceDispatchJobResource::class) } returns dispatch
        every { dispatch.confirmStartup(any()) } throws IllegalStateException("unavailable")
        val worker = requireNotNull(DockerWorkerSession.parse(name))
        assertThrows(IllegalStateException::class.java) { worker.confirmStart(client, "b", "1") }
    }
}
