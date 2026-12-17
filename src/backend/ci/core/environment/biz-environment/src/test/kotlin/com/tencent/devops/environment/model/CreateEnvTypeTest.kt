package com.tencent.devops.environment.model

import com.fasterxml.jackson.databind.exc.InvalidFormatException
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.environment.api.UserEnvironmentResource
import com.tencent.devops.environment.api.UserNodeResource
import com.tencent.devops.environment.pojo.EnvCreateInfo
import com.tencent.devops.environment.pojo.EnvWithPermission
import com.tencent.devops.environment.pojo.NodeWithPermission
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import jakarta.ws.rs.QueryParam
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CreateEnvTypeTest {
    @Test
    fun `environment has exactly two types while nodes retain four sources`() {
        assertEquals(listOf("IEG_IMATE", "CLOUD_DESKTOP_NODE"), CreateEnvType.values().map { it.name })
        assertEquals(listOf("REMOTEDEV", "DEVCLOUD", "IEG_IMATE", "CLOUD_DESKTOP_NODE"),
            AgentPropsSource.values().map { it.name })
    }

    @Test
    fun `reverse conversion preserves both personal and team colleague sources`() {
        assertEquals(setOf(AgentPropsSource.REMOTEDEV, AgentPropsSource.IEG_IMATE),
            CreateEnvType.IEG_IMATE.toAgentSources())
        assertEquals(setOf(AgentPropsSource.CLOUD_DESKTOP_NODE), CreateEnvType.CLOUD_DESKTOP_NODE.toAgentSources())
    }

    @Test
    fun `conversion round trips for all mapped sources and leaves devcloud unmapped`() {
        AgentPropsSource.values().forEach { source ->
            val type = source.toEnvType()
            if (source == AgentPropsSource.DEVCLOUD) {
                assertNull(type)
            } else {
                assertTrue(source in type!!.toAgentSources())
                assertTrue(type.matches(source))
            }
        }
        CreateEnvType.values().forEach { type ->
            type.toAgentSources().forEach { assertEquals(type, it.toEnvType()) }
            assertFalse(type.matches(null))
            assertFalse(type.matches(AgentPropsSource.DEVCLOUD))
        }
    }

    @Test
    fun `database parser never treats node-only sources as environment types`() {
        listOf(null, "", "REMOTEDEV", "DEVCLOUD", "UNKNOWN").forEach { assertNull(CreateEnvType.parse(it)) }
        CreateEnvType.values().forEach { assertEquals(it, CreateEnvType.parse(it.name)) }
        assertEquals(AgentPropsSource.REMOTEDEV, AgentPropsSource.parse("REMOTEDEV"))
    }

    @Test
    fun `environment request accepts and serializes only environment type names`() {
        CreateEnvType.values().forEach { type ->
            val info = request("\"${type.name}\"")
            assertEquals(type, info.nodeSource)
            assertEquals(info, JsonUtil.to(JsonUtil.toJson(info), EnvCreateInfo::class.java))
        }
    }

    @Test
    fun `environment request rejects node-only and unknown sources`() {
        listOf("REMOTEDEV", "DEVCLOUD", "UNKNOWN").forEach { source ->
            assertThrows(InvalidFormatException::class.java) { request("\"$source\"") }
        }
    }

    @Test
    fun `missing and null environment types remain compatible with unrestricted legacy environments`() {
        assertNull(request("null").nodeSource)
        val json = """{"name":"env","desc":"","envType":"CREATE","source":"EXISTING","os":"WINDOWS"}"""
        assertNull(JsonUtil.to(json, EnvCreateInfo::class.java).nodeSource)
    }

    @Test
    fun `environment and node request response models expose distinct enum types`() {
        assertEquals(CreateEnvType::class.java, EnvCreateInfo::class.java.getDeclaredField("nodeSource").type)
        assertEquals(CreateEnvType::class.java, EnvWithPermission::class.java.getDeclaredField("nodeSource").type)
        assertEquals(AgentPropsSource::class.java,
            NodeWithPermission::class.java.getDeclaredField("createWorkspaceSource").type)
        assertEquals(AgentPropsSource::class.java, AgentProps::class.java.getDeclaredField("source").type)
        val environmentParameters = sourceParameterTypes(UserEnvironmentResource::class.java)
        assertEquals(listOf(CreateEnvType::class.java, CreateEnvType::class.java), environmentParameters)
        assertEquals(List(3) { AgentPropsSource::class.java }, sourceParameterTypes(UserNodeResource::class.java))
    }

    @Test
    fun `grouped node count keys retain their existing JSON representation`() {
        val counts = CreateEnvType.values().associateWith { it.toAgentSources().size }
        val json = JsonUtil.getObjectMapper().readTree(JsonUtil.toJson(counts))
        assertEquals(setOf("IEG_IMATE", "CLOUD_DESKTOP_NODE"), json.fieldNames().asSequence().toSet())
        assertEquals(2, json.path("IEG_IMATE").asInt())
        assertEquals(1, json.path("CLOUD_DESKTOP_NODE").asInt())
    }

    private fun sourceParameterTypes(type: Class<*>) = type.methods.flatMap { method ->
        method.parameters.filter { it.getAnnotation(QueryParam::class.java)?.value == "nodeSource" }.map { it.type }
    }

    private fun request(source: String): EnvCreateInfo = JsonUtil.to(
        """{"name":"env","desc":"","envType":"CREATE","source":"EXISTING","os":"WINDOWS","nodeSource":$source}""",
        EnvCreateInfo::class.java
    )
}
