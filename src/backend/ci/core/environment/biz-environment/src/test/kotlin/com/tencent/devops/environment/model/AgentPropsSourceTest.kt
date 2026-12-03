package com.tencent.devops.environment.model

import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AgentPropsSourceTest {
    @Test
    fun `personal and team digital colleagues share the same kind`() {
        assertEquals(CreateEnvType.IEG_IMATE, AgentPropsSource.REMOTEDEV.toEnvType())
        assertTrue(AgentPropsSource.REMOTEDEV.matchesSource(AgentPropsSource.IEG_IMATE))
        assertTrue(AgentPropsSource.IEG_IMATE.matchesSource(AgentPropsSource.REMOTEDEV))
        assertFalse(AgentPropsSource.REMOTEDEV.matchesSource(AgentPropsSource.CLOUD_DESKTOP_NODE))
        assertFalse(AgentPropsSource.CLOUD_DESKTOP_NODE.matchesSource(AgentPropsSource.IEG_IMATE))
        assertFalse(AgentPropsSource.REMOTEDEV.matchesSource(null))
    }

    @Test
    fun `devcloud retains exact filtering without entering new environment kinds`() {
        assertTrue(AgentPropsSource.DEVCLOUD.matchesSource(AgentPropsSource.DEVCLOUD))
        assertFalse(AgentPropsSource.DEVCLOUD.matchesSource(AgentPropsSource.IEG_IMATE))
        assertNull(AgentPropsSource.DEVCLOUD.toEnvType())
        assertEquals(
            listOf(CreateEnvType.IEG_IMATE, CreateEnvType.CLOUD_DESKTOP_NODE),
            CreateEnvType.values().toList()
        )
    }

    @Test
    fun `explicit source takes precedence even when unrelated props are missing`() {
        AgentPropsSource.values().forEach { source ->
            assertEquals(source, AgentProps.getSourceFromRecord("""{"source":"${source.name}"}"""))
        }
    }

    @Test
    fun `legacy missing or invalid sources fall back to remotedev`() {
        listOf(null, "", "{}", "null", "invalid", """{"source":"UNKNOWN"}""").forEach { props ->
            assertEquals(AgentPropsSource.REMOTEDEV, AgentProps.getSourceFromRecord(props))
        }
    }
}
