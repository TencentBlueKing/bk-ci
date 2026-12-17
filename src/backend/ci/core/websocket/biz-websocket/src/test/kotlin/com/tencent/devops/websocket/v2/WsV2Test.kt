package com.tencent.devops.websocket.v2

import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_ORIGINAL_HOST
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_USER_ID
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.websocket.v2.WsInvalidation
import com.tencent.devops.common.websocket.v2.WsTopic
import com.tencent.devops.common.websocket.v2.WsV2Properties
import com.tencent.devops.common.websocket.v2.WsV2PublishMetrics
import com.tencent.devops.websocket.servcie.LegacySessionRegistry
import com.tencent.devops.websocket.servcie.WebsocketService
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.ObjectProvider
import org.springframework.http.HttpHeaders
import org.springframework.http.server.ServerHttpRequest
import org.springframework.http.server.ServerHttpResponse
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketHandler
import org.springframework.web.socket.WebSocketMessage
import org.springframework.web.socket.WebSocketSession
import java.util.concurrent.CopyOnWriteArrayList

class WsV2Test {
    @Test
    fun `managed session cleanup delegates locking to registry`() {
        val redis = mockk<RedisOperation>()
        val registry = mockk<LegacySessionRegistry>()
        every { registry.isManaged("session") } returns true
        every { registry.logout("session", "user") } returns true
        WebsocketService(redis, mockk(), mockk(), registry).clearUserSession("user", "session", null)
        verify(exactly = 1) { registry.logout("session", "user") }
        verify { redis wasNot Called }
    }

    @Test
    fun `topics validate resource identifiers and attempts`() {
        assertNotNull(WsTopic.parse("ps:project:p-1"))
        assertNotNull(WsTopic.parse("pr:project:p-1:b-1:latest"))
        assertEquals(2, WsTopic.parse("pr:project:p-1:b-1:attempt:2")?.executeCount)
        listOf("ps:p:*", "ps:p:p:extra", "pr:p:p:b:attempt:0", "pr:p:p:b:attempt:01",
            "pr:p:p:b:attempt:-1", "pr:p:p:b:attempt:2147483648", "notify:other:user").forEach {
            assertNull(WsTopic.parse(it), it)
        }
        val latest = WsTopic.parse("pr:p:p:b:latest")!!
        val attempt = WsTopic.parse("pr:p:p:b:attempt:2")!!
        assertEquals(1, latest.routingKeys().intersect(attempt.routingKeys()).size)
        assertFalse(WsTopic.routingKey("ps:p:a") == WsTopic.routingKey("ps:p:b"))
    }

    @Test
    fun `handshake requires identity and explicit valid origin`() {
        val properties = WsV2Properties().apply { allowedOrigins = listOf("https://ci.example.test") }
        val interceptor = WsV2HandshakeInterceptor(properties)
        val headers = HttpHeaders()
        val request = mockk<ServerHttpRequest>()
        every { request.headers } returns headers
        val response = mockk<ServerHttpResponse>(relaxed = true)
        val handler = mockk<WebSocketHandler>()
        assertFalse(interceptor.beforeHandshake(request, response, handler, mutableMapOf()))
        headers.set(AUTH_HEADER_DEVOPS_USER_ID, "test-user")
        headers.origin = "https://untrusted.example.test"
        assertFalse(interceptor.beforeHandshake(request, response, handler, mutableMapOf()))
        headers.origin = "https://ci.example.test"
        val attributes = mutableMapOf<String, Any>()
        assertTrue(interceptor.beforeHandshake(request, response, handler, attributes))
        assertEquals("test-user", attributes[WsV2Handler.USER_ATTRIBUTE])
    }

    @Test
    fun `empty origins follow the forwarded public host`() {
        val properties = WsV2Properties()
        val interceptor = WsV2HandshakeInterceptor(properties)
        val headers = HttpHeaders()
        val request = mockk<ServerHttpRequest>()
        every { request.headers } returns headers
        val response = mockk<ServerHttpResponse>(relaxed = true)
        val handler = mockk<WebSocketHandler>()
        headers.set(AUTH_HEADER_DEVOPS_USER_ID, "test-user")
        headers.origin = "https://ci.example.test"
        headers.set("X-Forwarded-Proto", "https,http")
        headers.set("X-Forwarded-Host", "ci.example.test,proxy.internal")
        assertTrue(interceptor.beforeHandshake(request, response, handler, mutableMapOf()))
        headers.origin = "https://other.example.test"
        assertFalse(interceptor.beforeHandshake(request, response, handler, mutableMapOf()))
        properties.allowedOrigins = listOf("")
        headers.origin = "https://ci.example.test"
        assertTrue(interceptor.beforeHandshake(request, response, handler, mutableMapOf()))
        headers.set("X-Forwarded-Proto", "http")
        headers.set("X-Forwarded-Host", "ci.example.test:80")
        assertTrue(interceptor.beforeHandshake(request, response, handler, mutableMapOf()))
        headers.set(AUTH_HEADER_DEVOPS_ORIGINAL_HOST, "ci.example.test")
        headers.set("X-Forwarded-Host", "proxy.internal")
        assertTrue(interceptor.beforeHandshake(request, response, handler, mutableMapOf()))
        headers.origin = "https://ci.example.test:8443"
        assertFalse(interceptor.beforeHandshake(request, response, handler, mutableMapOf()))
    }

    @Test
    fun `subscriptions isolate generations and forbidden topics and release bindings`() {
        val broker = FakeBroker()
        val properties = WsV2Properties().apply { mergeWindowMs = 10 }
        val handler = WsV2Handler(properties, broker, WsTopicAuthorizer { _, topics ->
            topics.filter { it.pipelineId != "denied" }.map { it.value }.toSet()
        })
        val socket = mockk<WebSocketSession>(relaxed = true)
        val messages = CopyOnWriteArrayList<String>()
        every { socket.id } returns "connection"
        every { socket.isOpen } returns true
        every { socket.attributes } returns mutableMapOf(WsV2Handler.USER_ATTRIBUTE to "test-user")
        every { socket.sendMessage(any()) } answers {
            messages.add((firstArg<WebSocketMessage<*>>() as TextMessage).payload)
            Unit
        }
        try {
            handler.afterConnectionEstablished(socket)
            handler.handleMessage(socket, TextMessage(
                """{"v":2,"op":"sub","requestId":"r1","generation":"g1","topics":["ps:p:allowed","ps:p:denied"]}"""
            ))
            await { messages.any { it.contains("sub_ack") } }
            val ack = messages.map { JsonUtil.getObjectMapper(false).readTree(it) }
                .first { it.path("op").asText() == "sub_ack" }
            assertEquals(listOf("ps:p:allowed"), ack.path("accepted").map { it.asText() })
            assertEquals("FORBIDDEN", ack.path("rejected").path("ps:p:denied").asText())
            assertEquals(1, broker.keys.size)
            handler.handleMessage(socket, TextMessage(
                """{"v":2,"op":"unsub","requestId":"old","generation":"stale","topics":["ps:p:allowed"]}"""
            ))
            await { messages.any { it.contains("unsub_ack") } }
            assertEquals(1, broker.keys.size)
            broker.message(WsTopic.routingKey("ps:p:allowed"), WsInvalidation("ps:p:allowed"))
            await { messages.any { it.contains("invalidate") } }
            handler.afterConnectionClosed(socket, CloseStatus.NORMAL)
            assertTrue(broker.keys.isEmpty())
        } finally {
            handler.shutdown()
        }
    }

    @Test
    fun `connection limit is visible to metrics without dropping an accepted session`() {
        val properties = WsV2Properties().apply {
            maxConnections = 1
            mergeWindowMs = 60_000
        }
        val rejected = mutableListOf<String>()
        val metrics = object : WsV2Instrumentation {
            override fun connectionRejected(reason: String) {
                rejected += reason
            }
        }
        val handler = WsV2Handler(properties, FakeBroker(), WsTopicAuthorizer { _, _ -> emptySet() }, metrics)
        try {
            handler.afterConnectionEstablished(session("one"))
            handler.afterConnectionEstablished(session("two"))
            assertEquals(listOf("capacity"), rejected)
            assertEquals(1, handler.connectionCount())
        } finally {
            handler.shutdown()
        }
    }

    @Test
    fun `prometheus counters keep only bounded labels`() {
        val registry = SimpleMeterRegistry()
        val handlers = mockk<ObjectProvider<WsV2Handler>>()
        val brokers = mockk<ObjectProvider<WsSubscriptionBroker>>()
        every { handlers.getIfAvailable() } returns null
        every { brokers.getIfAvailable() } returns null
        val metrics = WsV2Metrics(registry, WsV2Properties(), handlers, brokers)
        metrics.registerGauges()
        metrics.overload("binding_limit")
        metrics.handshakeRejected("origin")
        assertEquals(0.0, registry.get("websocket_v2_connections").gauge().value())
        assertEquals(10000.0, registry.get("websocket_v2_connections_limit").gauge().value())
        assertEquals(1.0, registry.get("websocket_v2_overload_total").tag("reason", "binding_limit").counter().count())
        assertEquals(
            1.0,
            registry.get("websocket_v2_handshake_rejected_total").tag("reason", "origin").counter().count()
        )
        val publish = WsV2PublishMetrics(registry)
        publish.record { }
        assertThrows(IllegalStateException::class.java) { publish.record<Unit> { throw IllegalStateException("down") } }
        publish.nack()
        assertEquals(1.0, registry.get("websocket_v2_publish_total").tag("success", "true").counter().count())
        assertEquals(1.0, registry.get("websocket_v2_publish_total").tag("success", "false").counter().count())
        assertEquals(1.0, registry.get("websocket_v2_publish_nack_total").counter().count())
        assertEquals(0.0, registry.get("websocket_v2_publish_inflight").gauge().value())
    }

    @Test
    fun `malformed json closes with policy violation instead of server error`() {
        val closedReasons = CopyOnWriteArrayList<String>()
        val metrics = object : WsV2Instrumentation {
            override fun connectionClosed(reason: String) {
                closedReasons += reason
            }
        }
        val handler = WsV2Handler(
            WsV2Properties().apply { mergeWindowMs = 60_000 },
            FakeBroker(),
            WsTopicAuthorizer { _, _ -> emptySet() },
            metrics
        )
        val socket = session("bad-json")
        val messages = CopyOnWriteArrayList<String>()
        every { socket.sendMessage(any()) } answers {
            messages.add((firstArg<WebSocketMessage<*>>() as TextMessage).payload)
            Unit
        }
        try {
            handler.afterConnectionEstablished(socket)
            handler.handleMessage(socket, TextMessage("{not-valid-json"))
            await { closedReasons.isNotEmpty() }
            assertEquals(listOf("policy"), closedReasons)
            assertEquals(0, handler.connectionCount())
        } finally {
            handler.shutdown()
        }
    }

    @Test
    fun `batch subscribe binds once and preserves shared routing key reference counts`() {
        val broker = FakeBroker()
        val handler = WsV2Handler(
            WsV2Properties().apply { mergeWindowMs = 10 },
            broker,
            WsTopicAuthorizer { _, topics -> topics.map { it.value }.toSet() }
        )
        val socket = session("batch-sub")
        val messages = CopyOnWriteArrayList<String>()
        every { socket.sendMessage(any()) } answers {
            messages.add((firstArg<WebSocketMessage<*>>() as TextMessage).payload)
            Unit
        }
        try {
            handler.afterConnectionEstablished(socket)
            handler.handleMessage(socket, TextMessage(
                """{"v":2,"op":"sub","requestId":"r1","generation":"g1",""" +
                    """"topics":["pr:p:p1:b1:latest","pr:p:p1:b1:attempt:1"]}"""
            ))
            await { messages.any { it.contains("sub_ack") } }
            assertEquals(1, broker.batchBindCalls)
            val sharedScopeKey = WsTopic.parse("pr:p:p1:b1:latest")!!.routingKeys()
                .intersect(WsTopic.parse("pr:p:p1:b1:attempt:1")!!.routingKeys())
                .single()
            assertEquals(2, broker.refCounts[sharedScopeKey])
            handler.handleMessage(socket, TextMessage(
                """{"v":2,"op":"unsub","requestId":"r2","generation":"g1","topics":["pr:p:p1:b1:attempt:1"]}"""
            ))
            await { messages.any { it.contains("unsub_ack") } }
            assertEquals(1, broker.refCounts[sharedScopeKey])
            handler.afterConnectionClosed(socket, CloseStatus.NORMAL)
            assertTrue(broker.keys.isEmpty())
        } finally {
            handler.shutdown()
        }
    }

    @Test
    fun `transient reauthorization error does not immediately drop connection`() {
        val broker = FakeBroker()
        val calls = java.util.concurrent.atomic.AtomicInteger(0)
        val handler = WsV2Handler(
            WsV2Properties().apply {
                mergeWindowMs = 10
                authorizationTtlMs = 1000
            },
            broker,
            WsTopicAuthorizer { _, topics ->
                val count = calls.incrementAndGet()
                if (count == 2) throw IllegalStateException("transient rpc error")
                topics.map { it.value }.toSet()
            }
        )
        val socket = session("reauth-retry")
        val messages = CopyOnWriteArrayList<String>()
        every { socket.sendMessage(any()) } answers {
            messages.add((firstArg<WebSocketMessage<*>>() as TextMessage).payload)
            Unit
        }
        try {
            handler.afterConnectionEstablished(socket)
            handler.handleMessage(socket, TextMessage(
                """{"v":2,"op":"sub","requestId":"r1","generation":"g1","topics":["ps:p:p1"]}"""
            ))
            await { messages.any { it.contains("sub_ack") } }
            await(5_000_000_000) { calls.get() >= 3 }
            assertEquals(1, handler.connectionCount())
        } finally {
            handler.shutdown()
        }
    }

    @Test
    fun `explicit namespace overrides fallback`() {
        val properties = WsV2Properties()
        properties.namespace = "custom-ci"
        assertEquals("custom-ci", properties.namespace)
        assertEquals("custom-ci.websocket.v2.invalidate", properties.exchangeName())
    }

    private fun session(id: String): WebSocketSession {
        val socket = mockk<WebSocketSession>(relaxed = true)
        every { socket.id } returns id
        every { socket.isOpen } returns true
        every { socket.attributes } returns mutableMapOf(WsV2Handler.USER_ATTRIBUTE to "test-user")
        return socket
    }

    private fun await(timeoutNanos: Long = 3_000_000_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutNanos
        while (!condition() && System.nanoTime() < deadline) Thread.sleep(5)
        assertTrue(condition(), "Timed out waiting for websocket state")
    }

    private class FakeBroker : WsSubscriptionBroker {
        override val ready = true
        val refCounts = mutableMapOf<String, Int>()
        val keys: Set<String> get() = refCounts.keys
        var batchBindCalls = 0
        var message: (String, WsInvalidation) -> Unit = { _, _ -> }
        override fun bind(keys: Set<String>) {
            keys.forEach { refCounts[it] = (refCounts[it] ?: 0) + 1 }
        }
        override fun unbind(keys: Set<String>) {
            keys.forEach { key ->
                val remaining = (refCounts[key] ?: 0) - 1
                if (remaining > 0) refCounts[key] = remaining else refCounts.remove(key)
            }
        }
        override fun bindBatch(keyCounts: Map<String, Int>) {
            batchBindCalls++
            keyCounts.forEach { (key, delta) -> refCounts[key] = (refCounts[key] ?: 0) + delta }
        }
        override fun unbindAsync(keyCounts: Map<String, Int>) {
            keyCounts.forEach { (key, delta) ->
                val remaining = (refCounts[key] ?: 0) - delta
                if (remaining > 0) refCounts[key] = remaining else refCounts.remove(key)
            }
        }
        override fun listen(onMessage: (String, WsInvalidation) -> Unit, onReset: () -> Unit) { message = onMessage }
    }
}
