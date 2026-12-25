package com.tencent.devops.common.redis.health

import org.springframework.boot.actuate.health.AbstractHealthIndicator
import org.springframework.boot.actuate.health.Health
import org.springframework.data.redis.connection.RedisConnectionFactory

class RedisProxyHealthIndicator(private val connectionFactory: RedisConnectionFactory) :
    AbstractHealthIndicator("Redis proxy health check failed") {

    override fun doHealthCheck(builder: Health.Builder) {
        val info = connectionFactory.connection.use { it.serverCommands().info("server") }
        check(!info.isNullOrEmpty()) { "Redis proxy returned empty INFO SERVER" }
        // Proxy 返回自身的 Version，而不是后端 Redis 的 redis_version。
        builder.up()
            .withDetail("mode", info.getProperty("RedisMode", "unknown"))
            .withDetail("version", info.getProperty("Version", "unknown"))
    }
}
