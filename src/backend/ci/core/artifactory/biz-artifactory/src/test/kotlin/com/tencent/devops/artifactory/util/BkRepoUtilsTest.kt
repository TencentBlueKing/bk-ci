package com.tencent.devops.artifactory.util

import com.tencent.devops.artifactory.constant.normalizeBkRepoPlatformProjectId
import com.tencent.devops.common.service.tenant.TenantUtils
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BkRepoUtilsTest {

    @AfterEach
    fun tearDown() {
        setBkrepoProjectPrefix("")
    }

    @Test
    fun `parseArtifactoryInfo keeps platform project id unchanged when prefix is blank`() {
        setBkrepoProjectPrefix("")

        val info = BkRepoUtils.parseArtifactoryInfo("/bk-store/plugin/demo/checkout/1.0.0/checkout.jar")
        assertEquals("bk-store", info.projectId)
        assertEquals("plugin", info.repoName)
        assertEquals("/demo/checkout/1.0.0/checkout.jar", info.artifactUri)
        assertEquals("checkout.jar", info.fileName)
    }

    @Test
    fun `parseArtifactoryInfo normalizes unprefixed platform project id when prefix is set`() {
        setBkrepoProjectPrefix("system")

        val pluginInfo = BkRepoUtils.parseArtifactoryInfo("/bk-store/plugin/demo/checkout/1.0.0/checkout.jar")
        assertEquals("system.bk-store", pluginInfo.projectId)
        assertEquals("plugin", pluginInfo.repoName)
        assertEquals("/demo/checkout/1.0.0/checkout.jar", pluginInfo.artifactUri)
        assertEquals("checkout.jar", pluginInfo.fileName)

        val prefixedInfo = BkRepoUtils.parseArtifactoryInfo("/system.bk-store/plugin/demo/checkout/1.0.0/checkout.jar")
        assertEquals("system.bk-store", prefixedInfo.projectId)
        assertEquals("/demo/checkout/1.0.0/checkout.jar", prefixedInfo.artifactUri)

        assertEquals("system.devops", BkRepoUtils.parseArtifactoryInfo("/devops/custom/a/b.txt").projectId)
        assertEquals("system.bkcdn", BkRepoUtils.parseArtifactoryInfo("/bkcdn/static/a/b.png").projectId)
    }

    @Test
    fun `normalizeBkRepoPlatformProjectId leaves non-platform and prefixed projects unchanged`() {
        setBkrepoProjectPrefix("system")

        assertEquals("system.bk-store", normalizeBkRepoPlatformProjectId("bk-store"))
        assertEquals("system.bk-store", normalizeBkRepoPlatformProjectId("system.bk-store"))
        assertEquals("system.demo", normalizeBkRepoPlatformProjectId("system.demo"))
        assertEquals("demo", normalizeBkRepoPlatformProjectId("demo"))
    }

    private fun setBkrepoProjectPrefix(prefix: String) {
        val field = TenantUtils::class.java.getDeclaredField("bkrepoProjectPrefix")
        field.isAccessible = true
        field.set(null, prefix)
    }
}
