package com.tencent.devops.environment.service.thirdpartyagent

import com.fasterxml.jackson.core.JsonProcessingException
import com.tencent.devops.common.api.exception.InvalidParamException
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_RESOURCE_REMAINING_EMPTY
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_RESOURCE_REMAINING_INVALID
import com.tencent.devops.environment.pojo.AgentResourceSnapshot
import com.tencent.devops.environment.pojo.ResourceRemaining
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class AgentResourceParserTest {
    private val now = 1_800_000_000_000L
    private fun metric(name: String, fields: String, tags: String = "{}", time: Long = now / 1000) =
        """{"name":"$name","timestamp":$time,"fields":$fields,"tags":$tags}"""
    private fun parse(vararg data: String, path: String? = "/data/agent") =
        AgentResourceParser.parse("""{"metrics":[${data.joinToString(",")}]}""", path, now)

    @Test
    fun `whole CPU available memory and containing disk are selected`() {
        val data = parse(
            metric("cpu_detail", """{"idle":20}""", """{"cpu":"cpu-total"}"""),
            metric("cpu_detail", """{"idle":99}""", """{"cpu":"cpu0"}"""),
            metric("mem", """{"available":40,"total":100,"free":1}"""),
            metric("disk", """{"total":1000,"free":900}""", """{"path":"/"}"""),
            metric("disk", """{"total":100,"free":8}""", """{"path":"/data"}"""),
            metric("disk", """{"total":999999,"free":999999}""", """{"path":"/other"}""")
        )
        assertEquals(20.0, data.cpu)
        assertEquals(40.0, data.memory)
        assertEquals(8.0, data.disk)
    }

    @Test
    fun `unknown disk path is not replaced by largest disk and free memory is not available memory`() {
        val data = parse(metric("mem", """{"free":80,"total":100}"""),
            metric("disk", """{"free":80,"total":100}""", """{"path":"/"}"""), path = null)
        assertNull(data.memory)
        assertNull(data.disk)
    }

    @Test
    fun `expiry boundary future timestamps and partial metrics`() {
        val maxSkewSeconds = AgentResourceSnapshot.MAX_FUTURE_SKEW_MILLIS / 1000
        assertEquals(50.0, parse(metric("mem", """{"available_percent":50}""", time = now / 1000 - 180)).memory)
        assertNull(parse(metric("mem", """{"available_percent":50}""", time = now / 1000 - 181)).memory)
        assertEquals(
            50.0,
            parse(metric("mem", """{"available_percent":50}""", time = now / 1000 + maxSkewSeconds)).memory
        )
        assertNull(
            parse(metric("mem", """{"available_percent":50}""", time = now / 1000 + maxSkewSeconds + 1)).memory
        )
        assertEquals(
            50.0,
            AgentResourceSnapshot.fresh(50.0, now + AgentResourceSnapshot.MAX_FUTURE_SKEW_MILLIS, now)
        )
        assertNull(
            AgentResourceSnapshot.fresh(50.0, now + AgentResourceSnapshot.MAX_FUTURE_SKEW_MILLIS + 1, now)
        )
        assertNull(parse(metric("mem", """{"available_percent":101}""")).memory)
        assertNull(AgentResourceSnapshot.fresh(Double.NaN, now, now))
    }

    @Test
    fun `single metric and legacy core format are accepted`() {
        val result = AgentResourceParser.parse(
            metric("cpu", """{"usage_idle":30}""", """{"cpu":"cpu-total"}"""), null, now
        )
        assertEquals(30.0, result.cpu)
        assertNull(result.memory)
    }

    @Test
    fun `threshold JSON requires an integer that fits in an Int`() {
        val mapper = JsonUtil.getObjectMapper()
        for (value in listOf("1.5", "\"20\"", "4294967297")) {
            assertThrows(JsonProcessingException::class.java) {
                mapper.readValue("""{"cpu":$value}""", ResourceRemaining::class.java)
            }
        }
    }

    @Test
    fun `threshold range validation returns the business error after deserialization`() {
        val mapper = JsonUtil.getObjectMapper()
        for (field in listOf("cpu", "memory", "disk")) {
            for (value in listOf(-1, 0, 100)) {
                val threshold = mapper.readValue("""{"$field":$value}""", ResourceRemaining::class.java)
                val error = assertThrows(InvalidParamException::class.java) { threshold.validate() }
                assertEquals(ERROR_ENV_RESOURCE_REMAINING_INVALID, error.errorCode)
            }
            for (value in listOf(1, 99)) {
                mapper.readValue("""{"$field":$value}""", ResourceRemaining::class.java).validate()
            }
        }
        val empty = assertThrows(InvalidParamException::class.java) { ResourceRemaining().validate() }
        assertEquals(ERROR_ENV_RESOURCE_REMAINING_EMPTY, empty.errorCode)
    }

    @Test
    fun `windows drive tag with leading backslash matches windows agent install path`() {
        val data = parse(
            metric("disk", """{"total":100,"free":25}""", """{"path":"\\C:"}"""),
            metric("disk", """{"total":100,"free":90}""", """{"path":"\\D:"}"""),
            metric("disk", """{"total":100,"free":99}""", """{"path":"/"}"""),
            path = """C:\bkci\agent"""
        )
        assertEquals(25.0, data.disk)

        val lowerCaseWorkDir = parse(
            metric("disk", """{"total":100,"free":42}""", """{"path":"\\C:"}"""),
            path = "c:/agent"
        )
        assertEquals(42.0, lowerCaseWorkDir.disk)

        val driveRootWorkDir = parse(
            metric("disk", """{"total":100,"free":18}""", """{"path":"\\C:"}"""),
            path = """C:\"""
        )
        assertEquals(18.0, driveRootWorkDir.disk)

        val subMount = parse(
            metric("disk", """{"total":100,"free":80}""", """{"path":"\\C:"}"""),
            metric("disk", """{"total":100,"free":12}""", """{"path":"C:\\data"}"""),
            path = """C:\data\agent"""
        )
        assertEquals(12.0, subMount.disk)

        val unmatchedDrive = parse(
            metric("disk", """{"total":100,"free":50}""", """{"path":"\\C:"}"""),
            metric("disk", """{"total":100,"free":99}""", """{"path":"/"}"""),
            path = """D:\bkci\agent"""
        )
        assertNull(unmatchedDrive.disk)
    }

    @Test
    fun `latest valid load or system cpu count takes priority over per core fallback`() {
        val metrics = listOf(
            metric("load", """{"n_cpus":8}"""),
            metric("system", """{"n_cpus":4}""", time = now / 1000 - 1),
            metric("system", """{"n_cpus":0}"""),
            metric("cpu_detail", """{"idle":99}""", """{"cpu":"cpu0"}""")
        )
        val (_, spec) = AgentResourceParser.parseWithSpec(
            """{"metrics":[${metrics.joinToString(",")}]}""", "/data/agent", now
        )
        assertEquals(8, spec?.ncpus)
    }

    @Test
    fun `parseWithSpec extracts ncpus from system or per-core fallback and formats total memory`() {
        val withSystem = AgentResourceParser.parseWithSpec(
            """{"metrics":[${
                listOf(
                    metric("system", """{"n_cpus":8}"""),
                    metric("mem", """{"total":17179869184,"available":8589934592}""")
                ).joinToString(",")
            }]}""",
            "/data/agent",
            now
        )
        assertEquals(8, withSystem.second?.ncpus)
        assertEquals(17179869184L, withSystem.second?.memTotalBytes)
        assertEquals("16.0 GB", withSystem.second?.memTotalDisplay)
        assertEquals("16.0", withSystem.second?.memTotalNum?.toPlainString())

        val perCoreFallback = AgentResourceParser.parseWithSpec(
            """{"metrics":[${
                listOf(
                    metric("cpu_detail", """{"idle":20}""", """{"cpu":"cpu-total"}"""),
                    metric("cpu_detail", """{"idle":20}""", """{"cpu":"cpu0"}"""),
                    metric("cpu_detail", """{"idle":20}""", """{"cpu":"cpu1"}""")
                ).joinToString(",")
            }]}""",
            "/data/agent",
            now
        )
        assertEquals(2, perCoreFallback.second?.ncpus)
        assertNull(perCoreFallback.second?.memTotalBytes)
    }

    @Test
    fun `extractNcpus fallback handles multi-core linux and windows tags and ignores malformed instance tags`() {
        // system 缺失 + Linux 多核 cpu tag（含重复样本与 cpu-total）
        val linuxMultiCore = AgentResourceParser.parseWithSpec(
            """{"metrics":[${
                listOf(
                    metric("cpu", """{"usage_idle":10}""", """{"cpu":"cpu-total"}"""),
                    metric("cpu", """{"usage_idle":10}""", """{"cpu":"cpu0"}"""),
                    metric("cpu", """{"usage_idle":20}""", """{"cpu":"cpu1"}"""),
                    metric("cpu", """{"usage_idle":30}""", """{"cpu":"cpu2"}"""),
                    metric("cpu", """{"usage_idle":40}""", """{"cpu":"cpu3"}"""),
                    metric("cpu", """{"usage_idle":50}""", """{"cpu":"cpu0"}""")
                ).joinToString(",")
            }]}""",
            "/data/agent",
            now
        )
        assertEquals(4, linuxMultiCore.second?.ncpus)

        // system 缺失 + Windows win_cpu instance tag（纯数字与 NUMA 形态，排除 _Total）
        val windowsMultiCore = AgentResourceParser.parseWithSpec(
            """{"metrics":[${
                listOf(
                    metric("win_cpu", """{"Percent_Idle_Time":80}""", """{"instance":"_Total"}"""),
                    metric("win_cpu", """{"Percent_Idle_Time":80}""", """{"instance":"0,0"}"""),
                    metric("win_cpu", """{"Percent_Idle_Time":80}""", """{"instance":"0,1"}"""),
                    metric("win_cpu", """{"Percent_Idle_Time":80}""", """{"instance":"0,2"}""")
                ).joinToString(",")
            }]}""",
            """C:\agent""",
            now
        )
        assertEquals(3, windowsMultiCore.second?.ncpus)

        // system 缺失 + 非标准 instance tag（如带端口 host:port），不应误算为 CPU 核数
        val malformedInstance = AgentResourceParser.parseWithSpec(
            """{"metrics":[${
                listOf(
                    metric("win_cpu", """{"Percent_Idle_Time":80}""", """{"instance":"127.0.0.1:9100"}"""),
                    metric("cpu", """{"usage_idle":80}""", """{"instance":"node-a:8080"}""")
                ).joinToString(",")
            }]}""",
            "/data/agent",
            now
        )
        assertNull(malformedInstance.second)
    }

    @Test
    fun `parseMemFilterNum matches T_NODE_SPEC HALF_UP 1-decimal rounding`() {
        assertEquals("16.0", AgentResourceParser.NodeHostSpec.parseMemFilterNum("16")?.toPlainString())
        assertEquals("16.5", AgentResourceParser.NodeHostSpec.parseMemFilterNum("16.5")?.toPlainString())
        assertEquals("16.1", AgentResourceParser.NodeHostSpec.parseMemFilterNum("16.05")?.toPlainString())
        assertEquals("16.5", AgentResourceParser.NodeHostSpec.parseMemFilterNum("16.49")?.toPlainString())
        assertNull(AgentResourceParser.NodeHostSpec.parseMemFilterNum(null))
        assertNull(AgentResourceParser.NodeHostSpec.parseMemFilterNum(" "))
        assertNull(AgentResourceParser.NodeHostSpec.parseMemFilterNum("0"))
        assertNull(AgentResourceParser.NodeHostSpec.parseMemFilterNum("-16"))
        assertNull(AgentResourceParser.NodeHostSpec.parseMemFilterNum("0.01"))
        assertNull(AgentResourceParser.NodeHostSpec.parseMemFilterNum("16 GB"))
    }
}
