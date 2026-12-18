package com.tencent.devops.dispatch

import com.tencent.devops.common.pipeline.type.agent.DockerOptions
import com.tencent.devops.dispatch.utils.ThirdPartyAgentUtils
import com.tencent.devops.environment.pojo.AgentDockerConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ThirdPartyAgentDockerConfigTest {

    @Test
    fun `job fields independently override defaults and may be higher`() {
        val options = DockerOptions(null, null, null, null, null, null, "16", "")
        val merged = ThirdPartyAgentUtils.applyDockerConfig(AgentDockerConfig("2", "512m"), options)
        assertEquals("16", merged.cpus)
        assertEquals("512m", merged.memory)
        assertEquals("", options.memory)
    }

    @Test
    fun `missing config and options keep unlimited`() {
        val merged = ThirdPartyAgentUtils.applyDockerConfig(null, null)
        assertNull(merged.cpus)
        assertNull(merged.memory)
        assertNull(merged.mountWorkspace)
    }

    @Test
    fun `mount workspace flag is preserved`() {
        val options = DockerOptions(null, null, null, null, null, null, null, null, mountWorkspace = false)
        assertEquals(false, ThirdPartyAgentUtils.applyDockerConfig(AgentDockerConfig("1"), options).mountWorkspace)
    }
}
