package com.tencent.devops.environment.service.slave

import com.tencent.devops.common.service.config.CommonConfig
import com.tencent.devops.environment.dao.slave.SlaveGatewayDao
import com.tencent.devops.environment.service.AgentUrlService
import com.tencent.devops.environment.service.thirdpartyagent.upgrade.AgentPropsScope
import com.tencent.devops.model.environment.tables.records.TEnvironmentSlaveGatewayRecord
import io.mockk.every
import io.mockk.mockk
import org.jooq.DSLContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SlaveGatewayCollectorManifestTest {
    @Test
    fun `manifest URL is read from the agent gateway row`() {
        val dsl = mockk<DSLContext>()
        val dao = mockk<SlaveGatewayDao>()
        every { dao.list(dsl) } returns listOf(
            TEnvironmentSlaveGatewayRecord().apply {
                name = "sz"
                showName = "深圳"
                gateway = "https://sz.gateway.test"
                collectorManifestUrl = "https://sz.repo.test/collector/manifest.json"
            },
            TEnvironmentSlaveGatewayRecord().apply {
                name = "sh"
                showName = "上海"
                gateway = "sh.gateway.test"
            }
        )
        val service = SlaveGatewayService(
            dsl, dao, mockk<CommonConfig>(), mockk<AgentPropsScope>(), mockk<AgentUrlService>()
        )
        val manifest = "https://sz.repo.test/collector/manifest.json"

        assertEquals(manifest, service.getCollectorManifestUrl("https://sz.gateway.test"))
        // Gateways match with or without scheme, as for zone lookup.
        assertEquals(manifest, service.getCollectorManifestUrl("sz.gateway.test"))
        assertNull(service.getCollectorManifestUrl("http://sh.gateway.test"))
        assertNull(service.getCollectorManifestUrl("unknown.gateway.test"))
        assertNull(service.getCollectorManifestUrl(null))
    }
}
