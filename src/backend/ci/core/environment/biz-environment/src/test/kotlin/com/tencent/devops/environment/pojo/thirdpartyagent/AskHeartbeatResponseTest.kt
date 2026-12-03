package com.tencent.devops.environment.pojo.thirdpartyagent

import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AskHeartbeatResponseTest {
    @Test
    fun `ask heartbeat keeps collector manifest URL`() {
        val url = "https://repo.test/generic/devopsCollector/%2Fmanifest.json?download=true"
        val ask = AskHeartbeatResponse(
            HeartbeatResponse(AgentStatus = "IMPORT_OK", language = "zh_CN", collectorManifestUrl = url)
        )
        assertEquals(url, ask.collectorManifestUrl)
        assertTrue(ObjectMapper().writeValueAsString(ask).contains("\"collectorManifestUrl\""))
    }
}
