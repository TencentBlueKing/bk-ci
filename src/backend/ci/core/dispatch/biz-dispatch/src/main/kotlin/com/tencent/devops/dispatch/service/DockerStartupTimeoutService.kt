package com.tencent.devops.dispatch.service

import com.github.benmanes.caffeine.cache.Caffeine
import com.github.benmanes.caffeine.cache.LoadingCache
import com.tencent.devops.common.redis.RedisOperation
import java.time.Duration
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service

@Service
class DockerStartupTimeoutService(
    // Hash 字段和值使用普通字符串，兼容已有的 Redis 项目配置。
    @Qualifier("redisStringHashOperation") private val redis: RedisOperation
) {
    // 未配置或无效的值也缓存，避免每次监控都访问 Redis。
    private val cache: LoadingCache<String, Long> = Caffeine.newBuilder()
        .maximumSize(10_000)
        .expireAfterWrite(Duration.ofMinutes(10))
        .build { projectId -> redis.hget(KEY, projectId)?.trim()?.toIntOrNull()?.toLong() ?: 0L }

    fun getMinutes(projectId: String): Long? = try {
        cache.get(projectId)?.takeIf { it > 0 }
    } catch (e: Exception) {
        logger.warn("Cannot load Docker startup timeout for project={}", projectId, e)
        null
    }

    fun update(projectId: String, minutes: Int?) {
        require(projectId.isNotBlank() && projectId == projectId.trim()) { "Invalid projectId" }
        if (minutes == null) {
            redis.hdelete(KEY, projectId)
        } else {
            require(minutes > 0) { "minutes must be positive" }
            redis.hset(KEY, projectId, minutes.toString())
        }
        cache.invalidate(projectId)
    }

    companion object {
        private const val KEY = "thirdagent.dockerStartupFailoverProjects"
        private val logger = LoggerFactory.getLogger(DockerStartupTimeoutService::class.java)
    }
}
