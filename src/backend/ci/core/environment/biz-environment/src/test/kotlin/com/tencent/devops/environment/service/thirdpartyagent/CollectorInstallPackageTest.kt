package com.tencent.devops.environment.service.thirdpartyagent

import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.SecurityUtil
import com.tencent.devops.common.service.Profile
import com.tencent.devops.common.service.config.CommonConfig
import com.tencent.devops.common.service.env.Env
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.service.AgentUrlService
import com.tencent.devops.environment.service.slave.SlaveGatewayService
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import jakarta.ws.rs.core.StreamingOutput
import org.jooq.DSLContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.test.util.ReflectionTestUtils
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import java.util.zip.ZipInputStream

class CollectorInstallPackageTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `batch ZIP renders the agent gateway manifest URL`() {
        writePropertiesTemplate()

        val dsl = mockk<DSLContext>()
        val dao = mockk<ThirdPartyAgentDao>()
        val urls = mockk<AgentUrlService>()
        val profile = mockk<Profile>()
        val common = mockk<CommonConfig>()
        val gateways = mockk<SlaveGatewayService>()
        val record = TEnvironmentThirdpartyAgentRecord().apply {
            id = 123L
            projectId = "fixture"
            os = "WINDOWS"
            secretKey = "encrypted-fixture"
        }
        val manifest = "https://repo.example.test/collector/manifest.json?channel=inner&v=1"
        every { dao.getAgent(dsl, 123L) } returns record
        every { urls.genAgentUrl(record) } returns "https://repo.example.test/agent.zip"
        every { urls.genGateway(record) } returns "https://gateway.example.test"
        every { urls.genFileGateway(record) } returns "https://gateway.example.test"
        every { profile.getEnv() } returns Env.TEST
        every { common.devopsDefaultLocaleLanguage } returns "zh_CN"
        every { gateways.getCollectorManifestUrl("https://gateway.example.test") } returns manifest
        mockkObject(SecurityUtil)
        try {
            every { SecurityUtil.decrypt("encrypted-fixture") } returns "fixture-secret"
            val service = DownloadAgentInstallService(dsl, dao, urls, profile, common, gateways)
            ReflectionTestUtils.setField(service, "agentPackage", directory.toString())
            val response = service.downloadInstallAgentBatchFile(HashUtil.encodeLongId(123L))
            val bytes = ByteArrayOutputStream()
            (response.entity as StreamingOutput).write(bytes)
            val contents = mutableMapOf<String, ByteArray>()
            ZipInputStream(ByteArrayInputStream(bytes.toByteArray())).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    contents[entry.name] = zip.readBytes()
                }
            }
            val text = contents.getValue(".agent.properties").toString(Charsets.UTF_8)
            assertFalse(text.contains("##agentCollectorManifestUrl##"))
            val properties = Properties().apply { load(text.reader()) }
            assertEquals(manifest, properties.getProperty("devops.agent.collector.manifest.url"))
        } finally {
            unmockkObject(SecurityUtil)
        }
    }

    @Test
    fun `agent ZIP ships devopsCollector next to devopsAgent only when packaged`() {
        writePropertiesTemplate()

        for (name in listOf(
            "jar/worker-agent.jar", "jre/windows/jre.zip", "jre/windows/jdk17.zip",
            "upgrade/devopsAgent.exe", "upgrade/devopsDaemon.exe", "upgrade/upgrader.exe"
        )) {
            Files.createDirectories(directory.resolve(name).parent)
            Files.write(directory.resolve(name), name.toByteArray())
        }
        val dsl = mockk<DSLContext>()
        val urls = mockk<AgentUrlService>()
        val profile = mockk<Profile>()
        val gateways = mockk<SlaveGatewayService>()
        val record = TEnvironmentThirdpartyAgentRecord().apply {
            id = 123L
            projectId = "fixture"
            os = "WINDOWS"
            secretKey = "encrypted-fixture"
        }
        every { urls.genAgentUrl(record) } returns "https://repo.example.test/agent.zip"
        every { urls.genGateway(record) } returns "https://gateway.example.test"
        every { urls.genFileGateway(record) } returns "https://gateway.example.test"
        every { profile.getEnv() } returns Env.TEST
        every { gateways.getCollectorManifestUrl(any()) } returns null
        val common = mockk<CommonConfig>()
        every { common.devopsDefaultLocaleLanguage } returns "zh_CN"
        mockkObject(SecurityUtil)
        try {
            every { SecurityUtil.decrypt("encrypted-fixture") } returns "fixture-secret"
            val service = DownloadAgentInstallService(dsl, mockk(), urls, profile, common, gateways)
            ReflectionTestUtils.setField(service, "agentPackage", directory.toString())
            fun entries(): Map<String, ByteArray> {
                val bytes = ByteArrayOutputStream()
                (service.downloadGoAgent("agent", record, null).entity as StreamingOutput).write(bytes)
                val contents = mutableMapOf<String, ByteArray>()
                ZipInputStream(ByteArrayInputStream(bytes.toByteArray())).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        contents[entry.name] = zip.readBytes()
                    }
                }
                return contents
            }
            assertFalse(entries().containsKey("devopsCollector.exe"), "missing collector must be skipped")

            Files.write(directory.resolve("upgrade/devopsCollector.exe"), "collector".toByteArray())
            val withCollector = entries()
            assertEquals("collector", withCollector.getValue("devopsCollector.exe").toString(Charsets.UTF_8))
            assertTrue(withCollector.containsKey("devopsAgent.exe"))
        } finally {
            unmockkObject(SecurityUtil)
        }
    }

    // Mirrors the collector lines of support-files/agent-package/config/.agent.properties.
    private fun writePropertiesTemplate() {
        Files.createDirectories(directory.resolve("config"))
        Files.write(
            directory.resolve("config/.agent.properties"),
            listOf(
                "devops.project.id=##projectId##",
                "devops.agent.id=##agentId##",
                "devops.agent.collectorOn=##agentCollectorOn##",
                "devops.agent.collector.manifest.url=##agentCollectorManifestUrl##"
            )
        )
    }
}
