/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of
 * the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.log.service

import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.log.configuration.LogVisibilityProperties
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

internal interface LogVisibilityStore {
    fun get(key: String): String?
    fun set(key: String, value: String, ttlSeconds: Long)
    fun setIfAbsent(key: String, value: String, ttlSeconds: Long): Boolean
    fun delete(key: String)
}

private class RedisLogVisibilityStore(
    private val redisOperation: RedisOperation
) : LogVisibilityStore {
    override fun get(key: String): String? = redisOperation.get(key)

    override fun set(key: String, value: String, ttlSeconds: Long) {
        redisOperation.set(key = key, value = value, expiredInSecond = ttlSeconds)
    }

    override fun setIfAbsent(key: String, value: String, ttlSeconds: Long): Boolean {
        return redisOperation.setIfAbsent(key = key, value = value, expiredInSecond = ttlSeconds)
    }

    override fun delete(key: String) {
        redisOperation.delete(key)
    }
}

/**
 * 基于 Redis 短 TTL 与本地 Caffeine 节流的 ES 日志可见性收敛追踪器。
 *
 * - 写入侧：ES 写成功时节流记录 buildId 的最近写入时间戳 `lastWriteAt`；
 * - 结束侧：首次写入 `finished=true` 时用 `setIfAbsent` 记录作用域的 `finishAt`
 *   （避免后续仅更新 ARCHIVED 等存储模式时二次重开收敛窗口）；
 * - 查询侧：当 DB 已为 `finished=true` 时，若仍在
 *   `min(max(finishAt, lastWriteAt) + esSettleWindowMs, finishAt + esSettleMaxExtendMs)`
 *   窗口内则返回未收敛（对外 `finished=false`），超过窗口或历史构建（无 Redis key）直接返回已收敛。
 */
@Suppress("LongParameterList")
@Service
class LogVisibilityTracker internal constructor(
    private val store: LogVisibilityStore,
    private val properties: LogVisibilityProperties,
    private val clock: () -> Long
) {

    @Autowired
    constructor(
        redisOperation: RedisOperation,
        properties: LogVisibilityProperties
    ) : this(RedisLogVisibilityStore(redisOperation), properties, System::currentTimeMillis)

    companion object {
        private val logger = LoggerFactory.getLogger(LogVisibilityTracker::class.java)
        private const val STORAGE_TYPE_ES = "elasticsearch"
        private const val WRITE_KEY_PREFIX = "log:visibility:write:"
        private const val FINISH_KEY_PREFIX = "log:visibility:finish:"
        private const val THROTTLE_CACHE_MAX_SIZE = 100_000L
        private const val THROTTLE_CACHE_EXPIRE_SECONDS = 60L
    }

    private val lastWriteThrottleCache = Caffeine.newBuilder()
        .maximumSize(THROTTLE_CACHE_MAX_SIZE)
        .expireAfterWrite(THROTTLE_CACHE_EXPIRE_SECONDS, TimeUnit.SECONDS)
        .build<String, Long>()

    fun isEnabled(): Boolean {
        return properties.storageType.equals(STORAGE_TYPE_ES, ignoreCase = true) &&
            properties.esSettleWindowMs > 0L
    }

    fun recordBuildWrite(buildId: String) {
        if (!isEnabled() || buildId.isBlank()) {
            return
        }
        val now = clock()
        val throttleMs = properties.lastWriteThrottleMs
        if (throttleMs > 0L) {
            val lastRecorded = lastWriteThrottleCache.getIfPresent(buildId)
            if (lastRecorded != null && now - lastRecorded < throttleMs) {
                return
            }
            lastWriteThrottleCache.put(buildId, now)
        }
        try {
            store.set(
                key = writeKey(buildId),
                value = now.toString(),
                ttlSeconds = effectiveTtlSeconds()
            )
        } catch (ignored: Exception) {
            logger.warn("Fail to record log visibility write timestamp for build[$buildId]", ignored)
        }
    }

    fun recordFinish(
        buildId: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?,
        finish: Boolean
    ) {
        if (!isEnabled() || buildId.isBlank()) {
            return
        }
        val execCount = executeCount ?: 1
        val scopes = resolveFinishWriteScopes(
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            jobId = jobId,
            stepId = stepId
        )
        val now = clock()
        val ttl = effectiveTtlSeconds()
        scopes.forEach { scope ->
            val key = finishKey(buildId, execCount, scope)
            try {
                if (finish) {
                    store.setIfAbsent(key = key, value = now.toString(), ttlSeconds = ttl)
                } else {
                    store.delete(key)
                }
            } catch (ignored: Exception) {
                logger.warn("Fail to update log visibility finish key[$key], finish=$finish", ignored)
            }
        }
    }

    fun isFinishSettled(
        buildId: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?
    ): Boolean {
        if (!isEnabled() || buildId.isBlank()) {
            return true
        }
        val execCount = executeCount ?: 1
        val scope = resolveQueryScope(
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            jobId = jobId,
            stepId = stepId
        )
        val finishAt = readTimestampSafely(finishKey(buildId, execCount, scope)) ?: return true
        val lastWriteAt = readTimestampSafely(writeKey(buildId))
        val settleWindowMs = properties.esSettleWindowMs.coerceAtLeast(0L)
        val maxExtendMs = properties.esSettleMaxExtendMs.coerceAtLeast(settleWindowMs)
        val baseline = if (lastWriteAt != null && lastWriteAt > finishAt) lastWriteAt else finishAt
        val effectiveDeadline = minOf(baseline + settleWindowMs, finishAt + maxExtendMs)
        return clock() >= effectiveDeadline
    }

    private fun readTimestampSafely(key: String): Long? {
        return try {
            store.get(key)?.toLongOrNull()
        } catch (ignored: Exception) {
            logger.warn("Fail to read log visibility timestamp for key[$key]", ignored)
            null
        }
    }

    private fun effectiveTtlSeconds(): Long {
        val minTtl = (properties.esSettleMaxExtendMs / 1000L) + 10L
        return maxOf(properties.keyTtlSeconds, minTtl, 10L)
    }

    private fun writeKey(buildId: String): String = "$WRITE_KEY_PREFIX$buildId"

    private fun finishKey(buildId: String, executeCount: Int, scope: String): String =
        "$FINISH_KEY_PREFIX$buildId:$executeCount:$scope"

    internal fun resolveQueryScope(
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        jobId: String?,
        stepId: String?
    ): String {
        val normalizedTag = tag ?: ""
        val normalizedSubTag = subTag ?: ""
        return when {
            !containerHashId.isNullOrBlank() -> "ch:$containerHashId"
            !jobId.isNullOrBlank() -> "job:$jobId"
            !stepId.isNullOrBlank() -> "step:$stepId:$normalizedSubTag"
            else -> "tag:$normalizedTag:$normalizedSubTag"
        }
    }

    internal fun resolveFinishWriteScopes(
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        jobId: String?,
        stepId: String?
    ): List<String> {
        val normalizedTag = tag ?: ""
        val normalizedSubTag = subTag ?: ""
        val scopes = LinkedHashSet<String>()
        if (normalizedTag.isEmpty() && normalizedSubTag.isEmpty()) {
            if (!containerHashId.isNullOrBlank()) {
                scopes.add("ch:$containerHashId")
            }
            if (!jobId.isNullOrBlank()) {
                scopes.add("job:$jobId")
            }
            if (!stepId.isNullOrBlank()) {
                scopes.add("step:$stepId:")
            }
            if (scopes.isEmpty()) {
                scopes.add("tag::")
            }
        } else {
            scopes.add("tag:$normalizedTag:$normalizedSubTag")
            if (!stepId.isNullOrBlank()) {
                scopes.add("step:$stepId:$normalizedSubTag")
            }
        }
        return scopes.toList()
    }
}
