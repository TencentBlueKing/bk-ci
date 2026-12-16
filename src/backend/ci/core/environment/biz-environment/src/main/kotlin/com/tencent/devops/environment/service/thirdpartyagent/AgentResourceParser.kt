package com.tencent.devops.environment.service.thirdpartyagent

import com.fasterxml.jackson.databind.JsonNode
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.environment.pojo.AgentResourceSnapshot
import com.tencent.devops.environment.utils.NumberUtils
import java.math.BigDecimal
import java.math.RoundingMode

/** Never derive available memory from free memory, or select the largest disk. */
object AgentResourceParser {
    private val WHITESPACE = Regex("\\s+")
    /**
     * 单核 tag 形态校验：仅认可标准 telegraf 默认 per-core 采集配置上报的单核标识
     * - Linux/macOS: cpu0, cpu1, ...
     * - Windows win_cpu: 0, 1, ... 或 NUMA 逻辑核形态 0,0 / 0,1
     * 避免 cpu-total / _Total 或带端口的自定义 instance（如 127.0.0.1:9100）被误计为 CPU 核数。
     * 注意：回退计数依赖 telegraf 默认的 per-core 采集配置；若采集端修改了聚合粒度，去重数量语义会随之变化。
     */
    private val PER_CORE_TAG_PATTERN = Regex("^(cpu\\d+|\\d+(,\\d+)?)$")

    data class NodeHostSpec(
        val ncpus: Int?,
        val memTotalBytes: Long?,
        val memTotalNum: BigDecimal?,
        val memTotalDisplay: String?
    ) {
        companion object {
            fun fromRaw(ncpus: Int?, memTotalBytes: Double?): NodeHostSpec? {
                val validCpus = ncpus?.takeIf { it > 0 }
                val validBytes = memTotalBytes?.takeIf { it.isFinite() && it > 0.0 }
                val display = validBytes?.let { NumberUtils.byteToString(it).trim() }
                val num = display?.let(::parseDisplayNumber)
                val bytesLong = validBytes?.toLong()?.takeIf { it > 0L }
                if (validCpus == null && bytesLong == null) {
                    return null
                }
                return NodeHostSpec(
                    ncpus = validCpus,
                    memTotalBytes = bytesLong,
                    memTotalNum = num,
                    memTotalDisplay = display
                )
            }

            fun parseDisplayNumber(display: String?): BigDecimal? {
                if (display.isNullOrBlank()) return null
                val token = display.trim().split(WHITESPACE).firstOrNull() ?: return null
                val value = token.toBigDecimalOrNull() ?: return null
                if (value <= BigDecimal.ZERO) return null
                return value.setScale(1, RoundingMode.HALF_UP)
            }

            /**
             * 解析内存筛选数值（仅允许纯正数，不含单位），与 [parseDisplayNumber] 及
             * T_NODE_SPEC.MEM_TOTAL_NUM 落库（decimal(10,1) + HALF_UP）保持同一舍入规则。
             */
            fun parseMemFilterNum(raw: String?): BigDecimal? {
                if (raw.isNullOrBlank()) return null
                val value = raw.trim().toBigDecimalOrNull() ?: return null
                if (value <= BigDecimal.ZERO) return null
                val scaled = value.setScale(1, RoundingMode.HALF_UP)
                if (scaled <= BigDecimal.ZERO) return null
                return scaled
            }
        }
    }

    fun parse(data: String, workDir: String?, now: Long = System.currentTimeMillis()): AgentResourceSnapshot =
        parseWithSpec(data, workDir, now).first

    fun parseWithSpec(
        data: String,
        workDir: String?,
        now: Long = System.currentTimeMillis()
    ): Pair<AgentResourceSnapshot, NodeHostSpec?> {
        val root = JsonUtil.getObjectMapper().readTree(data)
        val metrics = if (root.has("metrics")) root.path("metrics").toList() else listOf(root)
        val maxSeconds = (now + AgentResourceSnapshot.MAX_FUTURE_SKEW_MILLIS) / 1000
        val valid = validMetrics(metrics, now, maxSeconds)
        val cpu = latestCpuMetric(valid)
        val memory = latestMetric(valid, "mem")
        val disk = matchedDiskMetric(valid, workDir)
        fun number(metric: JsonNode?, vararg keys: String): Double? = keys.firstNotNullOfOrNull { key ->
            metric?.path("fields")?.get(key)?.takeIf(JsonNode::isNumber)?.asDouble()?.takeIf(Double::isFinite)
        }
        fun ratio(metric: JsonNode?, key: String): Double? {
            val total = number(metric, "total")?.takeIf { it > 0 } ?: return null
            return number(metric, key)?.let { 100 * it / total }
        }
        fun percentage(value: Double?) = value?.takeIf { it.isFinite() && it in 0.0..100.0 }
        fun time(metric: JsonNode?, value: Double?) =
            value?.let { metric?.path("timestamp")?.asLong()?.times(1000) }
        val cpuValue = percentage(number(cpu, "idle", "usage_idle", "Percent_Idle_Time"))
        val memoryValue = percentage(number(memory, "available_percent") ?: ratio(memory, "available"))
        val diskValue = percentage(ratio(disk, "free"))
        val snapshot = AgentResourceSnapshot(
            cpuValue, time(cpu, cpuValue), memoryValue, time(memory, memoryValue), diskValue, time(disk, diskValue)
        )
        val ncpus = extractNcpus(valid, ::number)
        val memTotalBytes = number(memory, "total")
        val hostSpec = NodeHostSpec.fromRaw(ncpus, memTotalBytes)
        return snapshot to hostSpec
    }

    private fun validMetrics(metrics: List<JsonNode>, now: Long, maxSeconds: Long): List<JsonNode> = metrics.filter {
        val seconds = it.path("timestamp").takeIf { value ->
            value.isIntegralNumber && value.canConvertToLong()
        }?.asLong()
        seconds != null && seconds > 0 && seconds <= maxSeconds &&
            now - seconds * 1000 <= AgentResourceSnapshot.MAX_AGE_MILLIS
    }

    private fun latestCpuMetric(valid: List<JsonNode>): JsonNode? = valid.filter {
        it.path("name").asText() in setOf("cpu", "cpu_detail", "win_cpu") &&
            (it.path("tags").path("cpu").asText() == "cpu-total" ||
                it.path("tags").path("instance").asText() in setOf("_Total", "cpu-total"))
    }.maxByOrNull { it.path("timestamp").asLong() }

    private fun latestMetric(valid: List<JsonNode>, name: String): JsonNode? = valid.filter {
        it.path("name").asText() == name
    }.maxByOrNull { it.path("timestamp").asLong() }

    private fun matchedDiskMetric(valid: List<JsonNode>, workDir: String?): JsonNode? {
        val path = workDir?.let(::normalizePath)
        if (path.isNullOrBlank()) {
            return null
        }
        val isWindowsPath = isWindowsDrivePath(path)
        return valid.mapNotNull { metric ->
            if (metric.path("name").asText() != "disk") return@mapNotNull null
            val mount = normalizePath(metric.path("tags").path("path").asText())
            if (mount.isBlank()) return@mapNotNull null
            val matched = if (mount == "/") {
                path.startsWith("/")
            } else {
                path.equals(mount, isWindowsPath) || path.startsWith("$mount/", isWindowsPath)
            }
            if (matched) metric to mount.length else null
        }.maxWithOrNull(compareBy<Pair<JsonNode, Int>> { it.second }
            .thenBy { it.first.path("timestamp").asLong() })?.first
    }

    /**
     * 提取 CPU 核数：
     * 1. 优先取内网 load 或外部 system 指标中的 n_cpus；
     * 2. 当无有效 n_cpus 时，回退到 cpu/cpu_detail/win_cpu 的单核 tag 去重计数；
     *    该回退依赖标准 telegraf 单核 tag 形态（见 [PER_CORE_TAG_PATTERN]），不符合格式的 tag 会被忽略。
     */
    private fun extractNcpus(
        valid: List<JsonNode>,
        number: (JsonNode?, Array<out String>) -> Double?
    ): Int? {
        val reported = valid.asSequence()
            .filter {
                val name = it.path("name").asText()
                name == "system" || name == "load"
            }
            .mapNotNull { metric ->
                val count = number(metric, arrayOf("n_cpus"))?.toInt()?.takeIf { it > 0 } ?: return@mapNotNull null
                metric.path("timestamp").asLong() to count
            }
            .maxByOrNull { it.first }
        if (reported != null) return reported.second

        val perCoreTags = valid.asSequence()
            .filter { it.path("name").asText() in setOf("cpu", "cpu_detail", "win_cpu") }
            .mapNotNull { metric ->
                val tags = metric.path("tags")
                val core = tags.path("cpu").asText().ifBlank { tags.path("instance").asText() }.trim()
                core.takeIf { PER_CORE_TAG_PATTERN.matches(it) }
            }
            .toSet()
        return perCoreTags.size.takeIf { it > 0 }
    }

    private fun isWindowsDrivePath(path: String): Boolean =
        path.length >= 2 && path[0].isLetter() && path[1] == ':' && (path.length == 2 || path[2] == '/')

    private fun normalizePath(raw: String): String {
        val slash = raw.replace('\\', '/')
        if (slash == "/") return "/"
        // Agent 在 Windows 上报的磁盘 tag 形如 "\C:"，转成 "/" 后会带前导 "/"，需剥离才能匹配 "C:/..."
        val stripped = slash.trimStart('/').takeIf(::isWindowsDrivePath) ?: slash
        return stripped.trimEnd('/')
    }
}
