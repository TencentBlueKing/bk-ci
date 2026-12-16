package com.tencent.devops.environment.client

import com.tencent.devops.environment.model.AgentHostInfo
import com.tencent.devops.environment.utils.NumberUtils
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.influxdb.InfluxDB
import org.influxdb.InfluxDBFactory
import org.influxdb.dto.Query
import org.influxdb.dto.QueryResult
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class InfluxdbClientTest {
    private val db = mockk<InfluxDB>()
    private lateinit var client: InfluxdbClient

    @BeforeEach
    fun setUp() {
        mockkStatic(InfluxDBFactory::class)
        every { InfluxDBFactory.connect("") } returns db
        client = InfluxdbClient()
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(InfluxDBFactory::class)
    }

    @Test
    fun `one request groups all metrics by agent and retains original time window`() {
        val queries = mutableListOf<Query>()
        every { db.query(capture(queries)) } returns response(
            mapOf("agentB" to 16.0, "agentA" to "4", "notRequested" to 64.0),
            mapOf("agentA" to 2147483648.0, "agentB" to 4294967296.0),
            mapOf("agentB" to 8589934592.0, "agentA" to 1073741824.0)
        )

        val result = client.queryHostInfos(listOf("agentA", "agentB", "agentA"))

        assertEquals(setOf("agentA", "agentB"), result.keys)
        assertEquals(info(4, 2147483648.0, 1073741824.0), result["agentA"])
        assertEquals(info(16, 4294967296.0, 8589934592.0), result["agentB"])
        val query = queries.single()
        assertEquals("agentMetrix", query.database)
        assertEquals(listOf("agentA", "agentB"), query.agentIds())
        val statements = query.command.split("; ")
        assertEquals(3, statements.size)
        assertTrue(statements[0].startsWith("SELECT last(\"n_cpus\") FROM \"system\""))
        assertTrue(statements[1].startsWith("SELECT last(\"total\") FROM \"mem\""))
        assertTrue(statements[2].startsWith("SELECT max(\"total\") FROM \"disk\""))
        statements.forEach {
            assertTrue(it.contains("time >= now() - 7d AND time <= now() - 30s"))
            assertTrue(it.endsWith("GROUP BY \"agentId\""))
        }
    }

    @Test
    fun `batch and single queries share cache in both directions`() {
        val queries = mutableListOf<Query>()
        every { db.query(capture(queries)) } returnsMany listOf(complete(listOf("agentA")), complete(listOf("agentB")))

        val single = client.queryHostInfo("agentA")
        val batch = client.queryHostInfos(listOf("agentA", "agentB"))

        assertEquals(single, batch["agentA"])
        assertEquals(batch["agentB"], client.queryHostInfo("agentB"))
        assertEquals(batch, client.queryHostInfos(listOf("agentA", "agentB")))
        assertEquals(2, queries.size)
        assertEquals(listOf("agentB"), queries[1].agentIds())
    }

    @Test
    fun `large lists are queried in bounded batches and cached`() {
        val queries = mutableListOf<Query>()
        every { db.query(capture(queries)) } answers { complete(firstArg<Query>().agentIds()) }
        val ids = (1..201).map { "agent$it" }

        val result = client.queryHostInfos(ids)

        assertEquals(ids.toSet(), result.keys)
        assertEquals(listOf(100, 100, 1), queries.map { it.agentIds().size })
        assertEquals(result, client.queryHostInfos(ids))
        assertEquals(3, queries.size)
    }

    @Test
    fun `empty or invalid IDs never query influxdb`() {
        assertTrue(client.queryHostInfos(emptyList()).isEmpty())
        assertTrue(client.queryHostInfos(listOf("", "agent.*", "a|b", "a/b", "a\"b")).isEmpty())
        verify(exactly = 0) { InfluxDBFactory.connect(any<String>()) }
        verify(exactly = 0) { db.query(any<Query>()) }
    }

    @Test
    fun `invalid IDs cannot broaden the batch regex`() {
        val queries = mutableListOf<Query>()
        every { db.query(capture(queries)) } returns complete(listOf("agentA"))

        assertEquals(setOf("agentA"), client.queryHostInfos(listOf("agentA", "a|b", ".*")).keys)
        assertEquals(listOf("agentA"), queries.single().agentIds())
    }

    @Test
    fun `failed batch does not discard cached hosts or prevent later batches`() {
        every { db.query(any<Query>()) } answers {
            val ids = firstArg<Query>().agentIds()
            if (ids.first() == "agent1") throw IllegalStateException("monitor unavailable")
            complete(ids)
        }
        client.queryHostInfos(listOf("cached"))
        val result = client.queryHostInfos(listOf("cached") + (1..101).map { "agent$it" })

        assertEquals(setOf("cached", "agent101"), result.keys)
        every { db.query(any<Query>()) } returns complete(listOf("agent1"))
        assertEquals("8", client.queryHostInfos(listOf("agent1"))["agent1"]?.nCpus)
    }

    @Test
    fun `connection failure preserves already cached hosts`() {
        every { db.query(any<Query>()) } returns complete(listOf("cached"))
        client.queryHostInfos(listOf("cached"))
        every { db.query(any<Query>()) } throws IllegalStateException("connection lost")

        assertEquals(setOf("cached"), client.queryHostInfos(listOf("cached", "new")).keys)
    }

    @Test
    fun `unconfigured influxdb degrades to no host information`() {
        every { InfluxDBFactory.connect("") } throws IllegalArgumentException("empty URL")

        assertTrue(client.queryHostInfos(listOf("agentA")).isEmpty())
        verify(exactly = 0) { db.query(any<Query>()) }
    }

    @Test
    fun `top level statement errors and truncated responses are not cached`() {
        val failures = listOf(
            complete(listOf("agentA")).apply { error = "query failed" },
            QueryResult().apply { results = List(4) { QueryResult.Result() } },
            QueryResult().apply { results = listOf(QueryResult.Result().apply { error = "statement failed" }) },
            QueryResult().apply { results = emptyList() },
            QueryResult()
        )
        failures.forEach { failure ->
            every { db.query(any<Query>()) } returns failure
            assertTrue(client.queryHostInfos(listOf("agentA")).isEmpty())
        }
        val statementFailure = complete(listOf("agentA"))
        statementFailure.results[1].error = "mem query failed"
        every { db.query(any<Query>()) } returns statementFailure
        assertTrue(client.queryHostInfos(listOf("agentA")).isEmpty())
        every { db.query(any<Query>()) } returns complete(listOf("agentA"))
        assertEquals("8", client.queryHostInfos(listOf("agentA"))["agentA"]?.nCpus)
    }

    @Test
    fun `missing or malformed metrics do not hide other metrics or poison cache`() {
        every { db.query(any<Query>()) } returns response(
            mapOf("agentA" to "invalid", "agentB" to 4.0),
            mapOf("agentA" to 2147483648.0, "agentB" to null),
            mapOf("agentA" to Double.NaN, "agentB" to -1.0)
        )
        val result = client.queryHostInfos(listOf("agentA", "agentB", "missing"))

        assertEquals(AgentHostInfo("0", NumberUtils.byteToString(2147483648.0), "0"), result["agentA"])
        assertEquals(AgentHostInfo("4", "0", "0"), result["agentB"])
        assertEquals(AgentHostInfo("0", "0", "0"), result["missing"])
        every { db.query(any<Query>()) } returns complete(listOf("agentA", "agentB", "missing"))
        val recovered = client.queryHostInfos(listOf("agentA", "agentB", "missing"))
        assertTrue(recovered.values.all { it.nCpus == "8" })
        assertFalse(recovered.values.any { it.memTotal == "0" })
        verify(exactly = 2) { db.query(any<Query>()) }
    }

    private fun Query.agentIds(): List<String> = command.substringAfter("/^(").substringBefore(")$/").split("|")

    private fun info(cpus: Int, memory: Double, disk: Double) =
        AgentHostInfo(cpus.toString(), NumberUtils.byteToString(memory), NumberUtils.byteToString(disk))

    private fun complete(ids: List<String>) = response(
        ids.associateWith { 8.0 },
        ids.associateWith { 2147483648.0 },
        ids.associateWith { 1073741824.0 }
    )

    private fun response(
        cpus: Map<String, Any?>,
        memory: Map<String, Any?>,
        disk: Map<String, Any?>
    ) = QueryResult().apply {
        results = listOf(cpus, memory, disk).map { metrics ->
            QueryResult.Result().apply {
                series = metrics.map { (id, value) ->
                    QueryResult.Series().apply {
                        tags = mapOf("agentId" to id)
                        columns = listOf("time", "value")
                        values = listOf(listOf("2026-11-02T00:00:00Z", value))
                    }
                }
            }
        }
    }
}
