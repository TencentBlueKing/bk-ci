package com.tencent.devops.artifactory.constant

import com.tencent.devops.common.service.tenant.TenantUtils
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ArtifactoryConstantsTest {

    @AfterEach
    fun tearDown() {
        setBkrepoProjectPrefix("")
    }

    @Test
    fun `normalizeBkRepoPlatformProjectId keeps project id when prefix is blank`() {
        setBkrepoProjectPrefix("")

        assertEquals("bk-store", normalizeBkRepoPlatformProjectId("bk-store"))
        assertEquals("devops", normalizeBkRepoPlatformProjectId("devops"))
        assertEquals("bkcdn", normalizeBkRepoPlatformProjectId("bkcdn"))
        assertEquals("demo", normalizeBkRepoPlatformProjectId("demo"))
    }

    @Test
    fun `normalizeBkRepoPlatformProjectId prefixes only unprefixed platform projects`() {
        setBkrepoProjectPrefix("system")

        assertEquals("system.bk-store", normalizeBkRepoPlatformProjectId("bk-store"))
        assertEquals("system.devops", normalizeBkRepoPlatformProjectId("devops"))
        assertEquals("system.bkcdn", normalizeBkRepoPlatformProjectId("bkcdn"))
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
