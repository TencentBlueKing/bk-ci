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
                if (read(template) == value) {
                    readMatch.increment()
                } else {
                    readMismatch.increment()
                    logger.warn("Redis shadow mismatch|keyHash=${key.hashCode()}|fieldHash=${hashKey?.hashCode()}")
                }
            } catch (e: Exception) {
                readError.increment()
                logger.error("Redis shadow read failed|keyHash=${key.hashCode()}|error=${e.javaClass.simpleName}")
            }
        }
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
        private val logger = LoggerFactory.getLogger(RedisSplitExecutor::class.java)
    }
}
