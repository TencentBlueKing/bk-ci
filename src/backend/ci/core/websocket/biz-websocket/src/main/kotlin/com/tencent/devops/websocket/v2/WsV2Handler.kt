package com.tencent.devops.websocket.v2

import com.fasterxml.jackson.core.JsonProcessingException
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.websocket.v2.WsInvalidation
import com.tencent.devops.common.websocket.v2.WsTopic
import com.tencent.devops.common.websocket.v2.WsV2Properties
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator
import org.springframework.web.socket.handler.TextWebSocketHandler
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class WsV2Handler(
    private val properties: WsV2Properties,
    private val broker: WsSubscriptionBroker,
    private val authorizer: WsTopicAuthorizer,
    private val metrics: WsV2Instrumentation = WsV2Instrumentation.NONE
) : TextWebSocketHandler() {
    private data class Subscription(val topic: WsTopic, val generation: String)
    private data class Target(val connectionId: String, val topic: String)
    private class Connection(val userId: String, val socket: WebSocketSession, nextAuthAt: Long) {
        val subscriptions = linkedMapOf<String, Subscription>()
        val dirty = linkedMapOf<String, WsInvalidation>()
        val input = ArrayDeque<() -> Unit>()
        val output = ArrayDeque<TextMessage>()
        val closed = AtomicBoolean(false)
        val authorizing = AtomicBoolean(false)
        var reading = false
        var writing = false
        var outputBytes = 0
        @Volatile var writeStarted = 0L
        @Volatile var lastSeen = System.currentTimeMillis()
        @Volatile var lastPing = lastSeen
        @Volatile var nextAuthorizationAt = nextAuthAt
        var authorizationFailures = 0
        var rateWindow = lastSeen
        var operationCount = 0
    }

    private val mapper = JsonUtil.getObjectMapper(false)
    private val connections = ConcurrentHashMap<String, Connection>()
    private val routes = ConcurrentHashMap<String, MutableSet<Target>>()
    private val workers = ThreadPoolExecutor(
        properties.workerThreads, properties.workerThreads, 60L, TimeUnit.SECONDS,
        ArrayBlockingQueue(properties.taskCapacity),
        { runnable -> Thread(runnable, "websocket-v2-worker").apply { isDaemon = true } }
    )
    private val senders = ThreadPoolExecutor(
        properties.workerThreads, properties.workerThreads, 60L, TimeUnit.SECONDS,
        ArrayBlockingQueue(properties.taskCapacity),
        { runnable -> Thread(runnable, "websocket-v2-sender").apply { isDaemon = true } }
    )
    private val timer = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "websocket-v2-timer").apply { isDaemon = true }
    }
    @Volatile private var epoch = UUID.randomUUID().toString()
    @Volatile private var stopping = false

    init {
        properties.validate()
        broker.listen(::invalidate, ::reset)
        timer.scheduleWithFixedDelay(
            ::tickSafely,
            properties.mergeWindowMs,
            properties.mergeWindowMs,
            TimeUnit.MILLISECONDS
        )
    }

    override fun afterConnectionEstablished(session: WebSocketSession) {
        val userId = session.attributes[USER_ATTRIBUTE] as? String
        val state = if (userId != null) Connection(
            userId,
            ConcurrentWebSocketSessionDecorator(session, properties.sendTimeoutMs, properties.maxPendingBytes),
            nextAuthorizationDeadline(System.currentTimeMillis())
        ) else null
        synchronized(connections) {
            val reason = when {
                state == null -> "unauthenticated"
                stopping -> "stopping"
                !broker.ready -> "broker_down"
                connections.size >= properties.maxConnections -> "capacity"
                else -> null
            }
            if (reason != null) {
                metrics.connectionRejected(reason)
                session.close(CloseStatus(1013, "Try again later"))
                return
            }
            connections[session.id] = requireNotNull(state)
        }
        session.textMessageSizeLimit = properties.maxFrameBytes
        send(requireNotNull(state), mapOf(
            "op" to "hello", "connectionId" to session.id, "epoch" to epoch,
            "heartbeatInterval" to properties.heartbeatMs,
            "limits" to mapOf("topics" to properties.maxTopics, "batch" to properties.maxBatchSize)
        ))
    }

    override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
        val state = connections[session.id] ?: return
        if (message.payloadLength > properties.maxFrameBytes) {
            close(state, CloseStatus.TOO_BIG_TO_PROCESS, "policy")
            return
        }
        state.lastSeen = System.currentTimeMillis()
        synchronized(state) {
            if (state.lastSeen - state.rateWindow > 1000) {
                state.rateWindow = state.lastSeen
                state.operationCount = 0
            }
            if (++state.operationCount > 64) {
                close(state, CloseStatus.POLICY_VIOLATION, "policy")
                return
            }
        }
        submitInput(state) { process(state, message.payload) }
    }

    override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
        connections[session.id]?.let { close(it, status, "client") }
    }

    override fun handleTransportError(session: WebSocketSession, exception: Throwable) {
        connections[session.id]?.let { close(it, CloseStatus.SERVER_ERROR, "transport") }
    }

    private fun process(state: Connection, payload: String) {
        val frame = try {
            mapper.readTree(payload)
        } catch (exception: JsonProcessingException) {
            throw IllegalArgumentException("INVALID_FRAME", exception)
        }
        require(frame != null && frame.isObject && frame.path("v").asInt() == 2) { "INVALID_FRAME" }
        when (frame.path("op").asText()) {
            "ping" -> send(state, mapOf("op" to "pong", "nonce" to frame.path("nonce").asText().take(128)))
            "pong" -> Unit
            "sub", "unsub" -> {
                val requestId = frame.path("requestId").asText()
                val generation = frame.path("generation").asText()
                require(requestId.length in 1..128 && generation.length in 1..128) { "INVALID_REQUEST" }
                val values = frame.path("topics")
                require(values.isArray && values.size() in 1..properties.maxBatchSize) { "INVALID_TOPICS" }
                require(values.all { it.isTextual && it.asText().length <= 600 }) { "INVALID_TOPICS" }
                val topics = values.map { it.asText() }.toSet()
                if (frame.path("op").asText() == "unsub") {
                    val removedKeys = linkedMapOf<String, Int>()
                    synchronized(state) {
                        topics.forEach { value ->
                            if (state.subscriptions[value]?.generation == generation) {
                                removeSubscriptionLocked(state, value, removedKeys)
                            }
                        }
                    }
                    unbindQuietly(removedKeys)
                    send(state, mapOf("op" to "unsub_ack", "requestId" to requestId, "generation" to generation))
                } else {
                    subscribe(state, topics, requestId, generation)
                }
            }
            else -> throw IllegalArgumentException("UNKNOWN_OPERATION")
        }
    }

    private class SubscribePlan {
        val accepted = mutableListOf<String>()
        val rejected = linkedMapOf<String, String>()
        val pendingBind = mutableListOf<Pair<String, WsTopic>>()
        val removedKeys = linkedMapOf<String, Int>()
    }

    private fun subscribe(state: Connection, values: Set<String>, requestId: String, generation: String) {
        val parsed = values.mapNotNull(WsTopic::parse).associateBy { it.value }
        val permitted = authorizer.authorize(state.userId, parsed.values)
        val plan = SubscribePlan()
        synchronized(state) {
            if (state.closed.get()) return
            classifySubscriptions(state, values, parsed, permitted, generation, plan)
        }
        unbindQuietly(plan.removedKeys)
        if (plan.pendingBind.isNotEmpty() && !bindAndCommit(state, plan, generation)) return
        send(
            state,
            mapOf(
                "op" to "sub_ack", "requestId" to requestId, "generation" to generation,
                "accepted" to plan.accepted, "rejected" to plan.rejected, "epoch" to epoch
            )
        )
    }

    private fun classifySubscriptions(
        state: Connection,
        values: Set<String>,
        parsed: Map<String, WsTopic>,
        permitted: Set<String>,
        generation: String,
        plan: SubscribePlan
    ) {
        var projectedCount = state.subscriptions.size
        values.forEach { value ->
            projectedCount = classifySubscription(
                state, value, parsed[value], permitted, generation, projectedCount, plan
            )
        }
    }

    private fun classifySubscription(
        state: Connection,
        value: String,
        topic: WsTopic?,
        permitted: Set<String>,
        generation: String,
        projectedCount: Int,
        plan: SubscribePlan
    ): Int {
        if (topic == null) {
            plan.rejected[value] = "INVALID_TOPIC"
            return projectedCount
        }
        if (value !in permitted) {
            plan.rejected[value] = "FORBIDDEN"
            if (removeSubscriptionLocked(state, value, plan.removedKeys)) {
                return state.subscriptions.size + plan.pendingBind.size
            }
            return projectedCount
        }
        if (value in state.subscriptions) {
            state.subscriptions[value] = Subscription(topic, generation)
            plan.accepted.add(value)
            return projectedCount
        }
        if (projectedCount >= properties.maxTopics) {
            plan.rejected[value] = "TOPIC_LIMIT"
            return projectedCount
        }
        plan.pendingBind.add(value to topic)
        return projectedCount + 1
    }

    private fun bindAndCommit(state: Connection, plan: SubscribePlan, generation: String): Boolean {
        val boundTopics = bindPending(plan)
        if (boundTopics.isEmpty()) return true
        val rollbackKeys = linkedMapOf<String, Int>()
        synchronized(state) {
            if (state.closed.get()) {
                accumulateRoutingKeys(boundTopics.map { it.second }, rollbackKeys)
            } else {
                commitBoundTopics(state, boundTopics, generation, plan.accepted)
            }
        }
        if (rollbackKeys.isEmpty()) return true
        unbindQuietly(rollbackKeys)
        return false
    }

    private fun bindPending(plan: SubscribePlan): List<Pair<String, WsTopic>> {
        val boundTopics = mutableListOf<Pair<String, WsTopic>>()
        if (bindBatch(plan, boundTopics)) return boundTopics
        plan.pendingBind.forEach { (value, topic) -> bindOne(plan, boundTopics, value, topic) }
        return boundTopics
    }

    private fun bindBatch(plan: SubscribePlan, boundTopics: MutableList<Pair<String, WsTopic>>): Boolean {
        val keyCounts = countRoutingKeys(plan.pendingBind.map { it.second })
        return try {
            broker.bindBatch(keyCounts)
            boundTopics.addAll(plan.pendingBind)
            true
        } catch (exception: IllegalArgumentException) {
            false
        } catch (exception: Exception) {
            metrics.overload("broker_down")
            plan.pendingBind.forEach { (value, _) -> plan.rejected[value] = "UNAVAILABLE" }
            true
        }
    }

    private fun bindOne(
        plan: SubscribePlan,
        boundTopics: MutableList<Pair<String, WsTopic>>,
        value: String,
        topic: WsTopic
    ) {
        try {
            broker.bind(topic.routingKeys())
            boundTopics.add(value to topic)
        } catch (exception: IllegalArgumentException) {
            metrics.overload("binding_limit")
            plan.rejected[value] = "UNAVAILABLE"
        } catch (exception: Exception) {
            metrics.overload("broker_down")
            plan.rejected[value] = "UNAVAILABLE"
        }
    }

    private fun commitBoundTopics(
        state: Connection,
        boundTopics: List<Pair<String, WsTopic>>,
        generation: String,
        accepted: MutableList<String>
    ) {
        boundTopics.forEach { (value, topic) ->
            registerTopicRoutes(state, value, topic)
            state.subscriptions[value] = Subscription(topic, generation)
            accepted.add(value)
        }
    }

    private fun registerTopicRoutes(state: Connection, value: String, topic: WsTopic) {
        topic.routingKeys().forEach { key ->
            routes.computeIfAbsent(key) { ConcurrentHashMap.newKeySet() }.add(Target(state.socket.id, value))
        }
    }

    private fun removeSubscriptionLocked(
        state: Connection,
        value: String,
        removedKeys: MutableMap<String, Int>
    ): Boolean {
        val removed = state.subscriptions.remove(value) ?: return false
        state.dirty.remove(value)
        removed.topic.routingKeys().forEach { key ->
            routes.computeIfPresent(key) { _, targets ->
                targets.remove(Target(state.socket.id, value))
                targets.takeIf { it.isNotEmpty() }
            }
            removedKeys[key] = (removedKeys[key] ?: 0) + 1
        }
        return true
    }

    private fun countRoutingKeys(topics: Collection<WsTopic>): Map<String, Int> {
        val counts = linkedMapOf<String, Int>()
        accumulateRoutingKeys(topics, counts)
        return counts
    }

    private fun accumulateRoutingKeys(topics: Collection<WsTopic>, target: MutableMap<String, Int>) {
        topics.forEach { topic ->
            topic.routingKeys().forEach { key ->
                target[key] = (target[key] ?: 0) + 1
            }
        }
    }

    private fun unbindQuietly(keyCounts: Map<String, Int>) {
        if (keyCounts.isEmpty()) return
        try {
            broker.unbindAsync(keyCounts)
        } catch (exception: Exception) {
            logger.debug("Websocket v2 unbind failed", exception)
        }
    }

    private fun nextAuthorizationDeadline(now: Long): Long {
        val ttl = properties.authorizationTtlMs
        val jitterBound = (ttl / 5).coerceAtLeast(1L)
        return now + ttl + ThreadLocalRandom.current().nextLong(jitterBound)
    }

    private fun invalidate(key: String, event: WsInvalidation) {
        routes[key]?.forEach { target ->
            val state = connections[target.connectionId] ?: return@forEach
            synchronized(state) {
                if (target.topic in state.subscriptions && !state.closed.get()) state.dirty[target.topic] = event
            }
        }
    }

    private fun reset() {
        epoch = UUID.randomUUID().toString()
        connections.values.forEach { state ->
            send(state, mapOf("op" to "resync_required", "epoch" to epoch, "reason" to "BROKER_RECOVERY"))
        }
    }

    private fun tickSafely() {
        try {
            val now = System.currentTimeMillis()
            connections.values.forEach { state -> maintain(state, now) }
        } catch (exception: Exception) {
            logger.warn("Websocket v2 maintenance failed", exception)
        }
    }

    private fun maintain(state: Connection, now: Long) {
        if (closeIfStale(state, now) || ping(state, now)) return
        pendingFrames(state).forEach { send(state, it) }
        if (now >= state.nextAuthorizationAt &&
            state.authorizing.compareAndSet(false, true)
        ) {
            submitInput(state) { reauthorize(state) }
        }
    }

    private fun closeIfStale(state: Connection, now: Long): Boolean {
        val stale = now - state.lastSeen > properties.heartbeatMs * 2
        val sendTimedOut = state.writeStarted > 0 && now - state.writeStarted > properties.sendTimeoutMs
        if (!stale && !sendTimedOut) return false
        val reason = if (sendTimedOut) "send_timeout" else "heartbeat"
        close(state, CloseStatus.SESSION_NOT_RELIABLE, reason)
        return true
    }

    private fun ping(state: Connection, now: Long): Boolean {
        if (now - state.lastPing < properties.heartbeatMs) return false
        state.lastPing = now
        send(state, mapOf("op" to "ping", "nonce" to now.toString()))
        if (broker.ready) return false
        close(state, CloseStatus.SERVICE_RESTARTED, "broker_down")
        return true
    }

    private fun pendingFrames(state: Connection): List<Map<String, Any>> {
        return synchronized(state) {
            val pending = state.dirty.mapNotNull { (topic, event) -> frame(state, topic, event) }
            state.dirty.clear()
            pending
        }
    }

    private fun frame(state: Connection, topic: String, event: WsInvalidation): Map<String, Any>? {
        val subscription = state.subscriptions[topic] ?: return null
        return mapOf(
            "op" to "invalidate",
            "topic" to topic,
            "generation" to subscription.generation,
            "eventId" to event.eventId,
            "emittedAt" to event.emittedAt,
            "epoch" to epoch
        )
    }

    private fun reauthorize(state: Connection) {
        try {
            val topics = synchronized(state) { state.subscriptions.values.map { it.topic } }
            if (topics.isEmpty()) {
                state.authorizationFailures = 0
                state.nextAuthorizationAt = nextAuthorizationDeadline(System.currentTimeMillis())
                return
            }
            val allowed = try {
                authorizer.authorize(state.userId, topics)
            } catch (exception: Exception) {
                state.authorizationFailures++
                if (state.authorizationFailures >= MAX_REAUTH_FAILURES) {
                    throw exception
                }
                logger.warn(
                    "Websocket v2 reauthorization transient failure " +
                        "(${state.authorizationFailures}/$MAX_REAUTH_FAILURES) for user=${state.userId}",
                    exception
                )
                state.nextAuthorizationAt = System.currentTimeMillis() +
                    properties.authorizationTtlMs.coerceAtMost(REAUTH_RETRY_DELAY_MS)
                return
            }
            state.authorizationFailures = 0
            val removedKeys = linkedMapOf<String, Int>()
            val revoked = mutableListOf<String>()
            synchronized(state) {
                topics.filter { it.value !in allowed }.forEach {
                    if (removeSubscriptionLocked(state, it.value, removedKeys)) {
                        revoked.add(it.value)
                    }
                }
            }
            unbindQuietly(removedKeys)
            revoked.forEach { topic ->
                send(state, mapOf("op" to "error", "code" to "FORBIDDEN", "topic" to topic))
            }
            state.nextAuthorizationAt = nextAuthorizationDeadline(System.currentTimeMillis())
        } finally {
            state.authorizing.set(false)
        }
    }

    private fun submitInput(state: Connection, action: () -> Unit) {
        synchronized(state) {
            if (state.closed.get()) return
            if (state.input.size >= 32) {
                metrics.overload("input_queue")
                close(state, CloseStatus(1013, "Try again later"), "overload")
                return
            }
            state.input.addLast(action)
            if (state.reading) return
            state.reading = true
        }
        execute(state) {
            while (!state.closed.get()) {
                val action = synchronized(state) {
                    state.input.pollFirst() ?: run { state.reading = false; return@execute }
                }
                try {
                    action()
                } catch (exception: IllegalArgumentException) {
                    send(state, mapOf("op" to "error", "code" to "INVALID_REQUEST"))
                    close(state, CloseStatus.POLICY_VIOLATION, "policy")
                } catch (exception: Exception) {
                    logger.warn("Websocket v2 request failed", exception)
                    close(state, CloseStatus.SERVER_ERROR, "server")
                }
            }
        }
    }

    private fun send(state: Connection, fields: Map<String, Any>) {
        val message = TextMessage(mapper.writeValueAsString(fields + ("v" to 2)))
        synchronized(state) {
            if (state.closed.get()) return
            if (state.output.size >= properties.maxPendingFrames ||
                state.outputBytes + message.payloadLength > properties.maxPendingBytes
            ) {
                metrics.overload("output_queue")
                close(state, CloseStatus(1013, "Try again later"), "overload")
                return
            }
            state.output.addLast(message)
            if (fields["op"] == "invalidate") metrics.invalidationsSent(1)
            state.outputBytes += message.payloadLength
            if (state.writing) return
            state.writing = true
        }
        execute(state, sending = true) {
            while (!state.closed.get()) {
                val next = synchronized(state) {
                    val item = state.output.pollFirst() ?: run { state.writing = false; return@execute }
                    state.outputBytes -= item.payloadLength
                    item
                }
                val started = System.nanoTime()
                try {
                    state.writeStarted = System.currentTimeMillis()
                    state.socket.sendMessage(next)
                    metrics.sendCompleted(System.nanoTime() - started, true)
                } catch (exception: Exception) {
                    metrics.sendCompleted(System.nanoTime() - started, false)
                    close(state, CloseStatus.SESSION_NOT_RELIABLE, "send_failed")
                } finally {
                    state.writeStarted = 0
                }
            }
        }
    }

    private fun execute(state: Connection, sending: Boolean = false, action: () -> Unit) {
        try {
            (if (sending) senders else workers).execute(action)
        } catch (exception: RejectedExecutionException) {
            metrics.overload(if (sending) "sender_queue" else "worker_queue")
            close(state, CloseStatus(1013, "Try again later"), "overload")
        }
    }

    private fun close(state: Connection, status: CloseStatus, reason: String) {
        if (!state.closed.compareAndSet(false, true)) return
        metrics.connectionClosed(reason)
        connections.remove(state.socket.id, state)
        val removedKeys = linkedMapOf<String, Int>()
        synchronized(state) {
            state.subscriptions.keys.toList().forEach { removeSubscriptionLocked(state, it, removedKeys) }
            state.input.clear()
            state.output.clear()
            state.dirty.clear()
        }
        unbindQuietly(removedKeys)
        try {
            if (state.socket.isOpen) state.socket.close(status)
        } catch (exception: Exception) {
            logger.debug("Websocket v2 close failed", exception)
        }
    }

    @PreDestroy
    fun shutdown() {
        stopping = true
        timer.shutdownNow()
        connections.values.toList().forEach { close(it, CloseStatus.SERVICE_RESTARTED, "stopping") }
        workers.shutdownNow()
        senders.shutdownNow()
    }

    fun connectionCount(): Int = connections.size

    fun routeCount(): Int = routes.size

    fun workerActiveCount(): Int = workers.activeCount

    fun workerQueueSize(): Int = workers.queue.size

    fun senderActiveCount(): Int = senders.activeCount

    fun senderQueueSize(): Int = senders.queue.size

    fun pendingFrameCount(): Int = connections.values.sumOf { synchronized(it) { it.output.size } }

    fun pendingByteCount(): Int = connections.values.sumOf { synchronized(it) { it.outputBytes } }

    fun dirtyTopicCount(): Int = connections.values.sumOf { synchronized(it) { it.dirty.size } }

    fun slowWriteCount(): Int = connections.values.count { it.writeStarted > 0L }

    companion object {
        const val USER_ATTRIBUTE = "bk.websocket.v2.user"
        private const val MAX_REAUTH_FAILURES = 3
        private const val REAUTH_RETRY_DELAY_MS = 10_000L
        private val logger = LoggerFactory.getLogger(WsV2Handler::class.java)
    }
}
