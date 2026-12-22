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

package com.tencent.devops.ai.interact.service

import com.tencent.devops.ai.interact.constant.AiInteractDirection
import com.tencent.devops.ai.interact.constant.AiInteractSessionStatus
import com.tencent.devops.ai.interact.dao.AiInteractEventDao
import com.tencent.devops.ai.interact.dao.AiInteractSessionDao
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.model.ai.tables.records.TAiInteractEventRecord
import jakarta.annotation.PreDestroy
import org.glassfish.jersey.server.ChunkedOutput
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component
import java.io.IOException
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 交互通道 SSE 推送中枢（多 Pod Redis Pub/Sub + 15s keepalive + DB 游标兜底）。
 *
 * - 任何 Pod 写完 DB 事件后发轻量 Redis Pub/Sub 唤醒信号（含本地直推零延迟）；
 * - 订阅者每次被唤醒及每 15s 保活心跳时均按 SEQ > lastSentSeq 从 DB 增量拉取并顺序写出，
 *   既支持 Last-Event-ID 断点续传，也彻底防止 Redis Pub/Sub 丢包导致 Agent 永久死等。
 */
@Component
class AiInteractStreamHub private constructor(
    private val dslContext: DSLContext,
    private val sessionDao: AiInteractSessionDao,
    private val eventDao: AiInteractEventDao,
    private val pubSubRedisTemplate: StringRedisTemplate?
) {

    @Autowired
    constructor(
        dslContext: DSLContext,
        sessionDao: AiInteractSessionDao,
        eventDao: AiInteractEventDao,
        redisConnectionFactoryProvider: ObjectProvider<RedisConnectionFactory>
    ) : this(
        dslContext = dslContext,
        sessionDao = sessionDao,
        eventDao = eventDao,
        pubSubRedisTemplate = redisConnectionFactoryProvider.ifAvailable?.let { StringRedisTemplate(it) }
    )

    internal constructor(
        dslContext: DSLContext,
        sessionDao: AiInteractSessionDao,
        eventDao: AiInteractEventDao,
        pubSubRedisTemplate: StringRedisTemplate?,
        forTest: Boolean
    ) : this(dslContext, sessionDao, eventDao, pubSubRedisTemplate)

    @Value("\${ai.interact.sse.keepalive-sec:15}")
    private var keepaliveSec: Long = 15L

    private val subscribersBySession = ConcurrentHashMap<String, ConcurrentHashMap<String, StreamSubscriber>>()

    private val scheduler = Executors.newScheduledThreadPool(4) { runnable ->
        Thread(runnable, "ai-interact-sse-${UUID.randomUUID().toString().take(8)}").apply {
            isDaemon = true
        }
    }

    private val pushExecutor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "ai-interact-push-${UUID.randomUUID().toString().take(8)}").apply {
            isDaemon = true
        }
    }

    @PreDestroy
    fun shutdown() {
        subscribersBySession.values.forEach { map ->
            map.values.forEach { it.closeQuietly() }
        }
        subscribersBySession.clear()
        scheduler.shutdownNow()
        pushExecutor.shutdownNow()
    }

    /**
     * 事件落库后触发：先广播 Redis Pub/Sub 通知所有 Pod，同时唤醒本地订阅者。
     */
    fun publishNotify(sessionId: String, seq: Long) {
        try {
            pubSubRedisTemplate?.convertAndSend("$CHANNEL_PREFIX$sessionId", seq.toString())
        } catch (e: Exception) {
            logger.warn(
                "[AiInteractStream] Redis Pub/Sub publish failed (DB cursor fallback active): " +
                    "sessionId={}, seq={}, error={}",
                sessionId, seq, e.message
            )
        }
        // 本地直接调度一次拉取，避免等 Redis 往返或 Redis 短暂不可用时同 Pod 延迟
        onNotify(sessionId)
    }

    /**
     * 收到 Redis Pub/Sub 跨 Pod 通知或本地唤醒信号。
     */
    fun onNotify(sessionId: String) {
        val subs = subscribersBySession[sessionId]?.values ?: return
        subs.forEach { subscriber ->
            if (!subscriber.closed.get()) {
                pushExecutor.execute { drainAndCheckTerminal(subscriber) }
            }
        }
    }

    /**
     * 打开 SSE 长连接：支持 Agent 下行流（directionFilter=DOWN）和前端 UI 流（directionFilter=null）。
     */
    fun openStream(
        sessionId: String,
        directionFilter: AiInteractDirection?,
        lastEventIdHeader: String?
    ): ChunkedOutput<String> {
        val output = ChunkedOutput<String>(String::class.java)
        val initialSeq = lastEventIdHeader?.trim()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val subId = UUID.randomUUID().toString().replace("-", "")
        val subscriber = StreamSubscriber(
            id = subId,
            sessionId = sessionId,
            directionFilter = directionFilter,
            output = output,
            lastSentSeq = AtomicLong(initialSeq)
        )
        subscribersBySession
            .computeIfAbsent(sessionId) { ConcurrentHashMap() }[subId] = subscriber

        pushExecutor.execute {
            if (!writeChunk(subscriber, ": connected\n\n")) {
                unregister(subscriber)
                return@execute
            }
            if (drainAndCheckTerminal(subscriber)) {
                return@execute
            }
            val period = keepaliveSec.coerceIn(5L, 60L)
            subscriber.keepaliveTask = scheduler.scheduleAtFixedRate(
                { keepaliveAndFallbackDrain(subscriber) },
                period,
                period,
                TimeUnit.SECONDS
            )
        }
        return output
    }

    private fun keepaliveAndFallbackDrain(subscriber: StreamSubscriber) {
        if (subscriber.closed.get()) {
            unregister(subscriber)
            return
        }
        // DB 游标兜底：先核对 DB 是否有 Pub/Sub 遗漏的事件，再写保活注释
        if (drainAndCheckTerminal(subscriber)) {
            return
        }
        if (!writeChunk(subscriber, ": keepalive\n\n")) {
            unregister(subscriber)
        }
    }

    /**
     * 按 SEQ > lastSentSeq 顺序从 DB 拉取事件写入 SSE；
     * 若会话已终态且无剩余事件则关闭连接。返回 true 表示连接已关闭。
     */
    internal fun drainAndCheckTerminal(subscriber: StreamSubscriber): Boolean {
        if (subscriber.closed.get()) {
            return true
        }
        synchronized(subscriber.writeLock) {
            if (subscriber.closed.get()) {
                return true
            }
            try {
                while (true) {
                    val afterSeq = subscriber.lastSentSeq.get()
                    val records = eventDao.listAfterSeq(
                        dslContext = dslContext,
                        sessionId = subscriber.sessionId,
                        afterSeq = afterSeq,
                        direction = subscriber.directionFilter,
                        limit = DRAIN_BATCH_SIZE
                    )
                    if (records.isEmpty()) {
                        break
                    }
                    for (record in records) {
                        val frame = encodeSseFrame(record)
                        if (!writeRawUnsafe(subscriber, frame)) {
                            unregister(subscriber)
                            return true
                        }
                        subscriber.lastSentSeq.set(record.seq)
                    }
                    if (records.size < DRAIN_BATCH_SIZE) {
                        break
                    }
                }
                val session = sessionDao.getById(dslContext, subscriber.sessionId)
                val status = session?.status?.let {
                    runCatching { AiInteractSessionStatus.valueOf(it) }.getOrNull()
                }
                if (session == null || status == null || status.isTerminal()) {
                    // 终态且已把 DB 事件全部吐完，优雅关闭 SSE
                    unregister(subscriber)
                    return true
                }
            } catch (e: Exception) {
                logger.warn(
                    "[AiInteractStream] Drain events error: sessionId={}, subId={}, error={}",
                    subscriber.sessionId, subscriber.id, e.message
                )
            }
            return false
        }
    }

    private fun writeChunk(subscriber: StreamSubscriber, chunk: String): Boolean {
        synchronized(subscriber.writeLock) {
            return writeRawUnsafe(subscriber, chunk)
        }
    }

    private fun writeRawUnsafe(subscriber: StreamSubscriber, chunk: String): Boolean {
        if (subscriber.closed.get() || subscriber.output.isClosed) {
            return false
        }
        return try {
            subscriber.output.write(chunk)
            true
        } catch (e: IOException) {
            logger.debug(
                "[AiInteractStream] Client disconnected: sessionId={}, subId={}, msg={}",
                subscriber.sessionId, subscriber.id, e.message
            )
            false
        } catch (e: Exception) {
            logger.debug(
                "[AiInteractStream] Write chunk failed: sessionId={}, subId={}, msg={}",
                subscriber.sessionId, subscriber.id, e.message
            )
            false
        }
    }

    private fun unregister(subscriber: StreamSubscriber) {
        subscriber.closeQuietly()
        subscribersBySession[subscriber.sessionId]?.let { map ->
            map.remove(subscriber.id)
            if (map.isEmpty()) {
                subscribersBySession.remove(subscriber.sessionId, map)
            }
        }
    }

    private fun encodeSseFrame(record: TAiInteractEventRecord): String {
        val payloadMap = runCatching {
            JsonUtil.toMap(record.payloadJson)
        }.getOrDefault(emptyMap<String, Any?>())
        val envelope = linkedMapOf<String, Any?>(
            "seq" to record.seq,
            "sessionId" to record.sessionId,
            "direction" to record.direction,
            "eventType" to record.eventType,
            "payload" to payloadMap,
            "operator" to record.operator,
            "createdTimeEpochMs" to record.createdTime
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        )
        val dataJson = JsonUtil.toJson(envelope, formatted = false)
        return "id: ${record.seq}\nevent: ${record.eventType}\ndata: $dataJson\n\n"
    }

    internal class StreamSubscriber(
        val id: String,
        val sessionId: String,
        val directionFilter: AiInteractDirection?,
        val output: ChunkedOutput<String>,
        val lastSentSeq: AtomicLong,
        val closed: AtomicBoolean = AtomicBoolean(false),
        val writeLock: Any = Any(),
        @Volatile var keepaliveTask: ScheduledFuture<*>? = null
    ) {
        fun closeQuietly() {
            if (closed.compareAndSet(false, true)) {
                keepaliveTask?.cancel(false)
                keepaliveTask = null
                runCatching {
                    if (!output.isClosed) {
                        output.close()
                    }
                }
            }
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(AiInteractStreamHub::class.java)
        const val CHANNEL_PREFIX = "bkci:interact:notify:"
        const val CHANNEL_PATTERN = "bkci:interact:notify:*"
        private const val DRAIN_BATCH_SIZE = 200
    }
}
