package com.tencent.devops.environment.resources

import com.tencent.devops.environment.pojo.BatchDockerConfigRequest
import com.tencent.devops.environment.pojo.DockerConfigRequest
import com.tencent.devops.environment.service.DockerConfigService
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class UserDockerConfigResourceTest {
    @ParameterizedTest
    @ValueSource(ints = [1, 2])
    fun `batch returns the updated count in the data field`(count: Int) {
        val service = mockk<DockerConfigService>()
        val request = BatchDockerConfigRequest(setOf("nodeA", "nodeB"), DockerConfigRequest(cpus = "1.25"))
        every { service.batch("user", "project", request) } returns count

        val response = UserDockerConfigResourceImpl(service).batch("user", "project", request)
        assertEquals(0, response.status)
        assertEquals(count, response.data)
    }
}
