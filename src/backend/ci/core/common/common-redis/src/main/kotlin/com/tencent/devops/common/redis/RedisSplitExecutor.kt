package com.tencent.devops.common.redis

import com.tencent.devops.common.redis.properties.RedisSplitProperties
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Metrics
import io.micrometer.core.instrument.util.NamedThreadFactory
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionHandler
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.RedisTemplate

class RedisSplitExecutor(
    slaveRedisTemplate: RedisTemplate<String, String>?,
    redisSplitProperties: RedisSplitProperties,
    meterRegistry: MeterRegistry = Metrics.globalRegistry
) : AutoCloseable {
    private val target = slaveRedisTemplate?.takeIf {
        redisSplitProperties.mode == RedisSplitProperties.Mode.DOUBLE_WRITE_SLAVE
    }

    private val writeSuccess by lazy { meterRegistry.counter(DOUBLE_WRITE, "result", "success") }
    private val writeFailure by lazy { meterRegistry.counter(DOUBLE_WRITE, "result", "failure") }
    private val writeRejected by lazy { meterRegistry.counter(DOUBLE_WRITE, "result", "rejected") }
    private val readMatch by lazy { meterRegistry.counter(SHADOW_READ, "result", "match") }
    private val readMismatch by lazy { meterRegistry.counter(SHADOW_READ, "result", "mismatch") }
    private val readError by lazy { meterRegistry.counter(SHADOW_READ, "result", "error") }
    private val readRejected by lazy { meterRegistry.counter(SHADOW_READ, "result", "rejected") }

    private val writePool = lazy {
        createPool("redis-double-write") { task, pool ->
            // 拒绝次数单独统计，调用线程执行后仍记录实际写入结果。
            writeRejected.increment()
            if (!pool.isShutdown) task.run()
        }
    }

    // 影子读不占用双写线程，队列满时只记录未完成的比对，不阻塞业务线程。
    private val shadowReadPool = lazy {
        createPool("redis-shadow-read") { _, _ -> readRejected.increment() }
    }

    fun write(action: (RedisTemplate<String, String>) -> Unit) {
        val template = target ?: return
        writePool.value.execute {
            try {
                action(template)
                writeSuccess.increment()
            } catch (e: Exception) {
                writeFailure.increment()
                logger.error("Redis double write failed", e)
            }
        }
    }

    fun shadowRead(
        key: String,
        value: String?,
        hashKey: String? = null,
        read: (RedisTemplate<String, String>) -> String?
    ) {
        val template = target ?: return
        shadowReadPool.value.execute {
            try {
                val slaveValue = read(template)
                if (slaveValue == value) {
                    readMatch.increment()
                } else {
                    readMismatch.increment()
                    val reason = when {
                        value == null -> "MASTER_MISSING"
                        slaveValue == null -> "SLAVE_MISSING"
                        else -> "VALUE_DIFFERENT"
                    }
                    logger.warn("Redis shadow mismatch|${logKey(key, hashKey)}|reason=$reason")
                }
            } catch (e: Exception) {
                readError.increment()
                logger.error("Redis shadow read failed|${logKey(key, hashKey)}|error=${e.javaClass.simpleName}")
            }
        }
    }

    private fun logKey(key: String, hashKey: String?): String {
        val safeKey = maskKey(key)
        if (hashKey == null) return "key=$safeKey"
        val safeField = if (SENSITIVE_PREFIX.containsMatchIn(key)) "***" else maskKey(hashKey)
        return "key=$safeKey|hashKey=$safeField"
    }

    private fun maskKey(key: String): String {
        val prefix = SENSITIVE_PREFIX.find(key)
        val text = if (prefix == null) key else key.take(prefix.range.last + 1) + "***"
        return text.replace(LOG_DELIMITER, "_")
    }

    private fun createPool(name: String, handler: RejectedExecutionHandler): ThreadPoolExecutor {
        val factory = NamedThreadFactory(name)
        return ThreadPoolExecutor(5, 5, 60L, TimeUnit.SECONDS, LinkedBlockingQueue(1024), factory, handler)
    }

    override fun close() {
        if (writePool.isInitialized()) writePool.value.shutdown()
        if (shadowReadPool.isInitialized()) shadowReadPool.value.shutdown()
    }

    companion object {
        private const val DOUBLE_WRITE = "redis_double_write_total"
        private const val SHADOW_READ = "redis_shadow_read_total"
        // 登录、会话和构建鉴权的 Key 会拼接凭证，日志只保留业务前缀。
        private val SENSITIVE_PREFIX = Regex(
            "bk:login:third:key:|WebSocket:sessionId:(page|user):key:|third_party_agent_|plugin_agent_|" +
                "docker_build_key_|lock:tpa:batch:rate:|(?:token|secret(?:Key)?|password|sessionId)[:=]",
            RegexOption.IGNORE_CASE
        )
        private val LOG_DELIMITER = Regex("[\\r\\n|]")
        private val logger = LoggerFactory.getLogger(RedisSplitExecutor::class.java)
    }
}
