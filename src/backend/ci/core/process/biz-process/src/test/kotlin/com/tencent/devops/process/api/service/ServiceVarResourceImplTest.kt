package com.tencent.devops.process.api.service

import com.tencent.devops.process.engine.dao.PipelineBuildVarDao
import com.tencent.devops.process.pojo.SetContextVarData
import com.tencent.devops.process.service.BuildVariableService
import com.tencent.devops.process.service.PipelineVarOverflowConfig
import io.mockk.mockk
import io.mockk.verify
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.jooq.tools.jdbc.MockConnection
import org.jooq.tools.jdbc.MockResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ServiceVarResourceImplTest {
    private val agentKey = "jobs.root.job.container.agent_id"
    private val envKey = "jobs.root.job.container.env_id"
    private val data = SetContextVarData(
        "project", "pipeline", "build", agentKey, "first",
        readOnly = true, rewriteReadOnly = true, agentEnvId = 27L
    )

    @Test
    fun rootAndRetryReplaceOnlyTheSelectedJobsReadOnlyPairUnderBuildLock() {
        val operations = mutableListOf<String>()
        val ctx = DSL.using(SQLDialect.MYSQL)
        val buildId = DSL.field("BUILD_ID", String::class.java)
        val build = ctx.newResult(buildId).apply { add(ctx.newRecord(buildId).values("build")) }
        val writes = mutableListOf<List<Any?>>()
        val dsl = DSL.using(
            MockConnection { query ->
                val sql = query.sql().lowercase()
                operations.add(sql.substringBefore(" "))
                when {
                    sql.startsWith("select") -> {
                        assertTrue(sql.contains("t_pipeline_build_history") && sql.endsWith("for update"), sql)
                        assertEquals(listOf("build", "project"), query.bindings().toList())
                        arrayOf(MockResult(1, build))
                    }
                    sql.startsWith("delete") -> {
                        assertEquals(listOf("build", "project", agentKey, envKey), query.bindings().toList())
                        arrayOf(MockResult(2))
                    }
                    else -> {
                        assertTrue(sql.startsWith("insert") && sql.contains("read_only"), sql)
                        writes.add(query.bindings().toList())
                        arrayOf(MockResult(2))
                    }
                }
            },
            SQLDialect.MYSQL
        )
        val variables = BuildVariableService(
            dsl, PipelineBuildVarDao(), mockk(), mockk(), PipelineVarOverflowConfig(), mockk(relaxed = true)
        )
        val resource = ServiceVarResourceImpl(variables, mockk(), mockk())
        resource.setContextVar(data)
        resource.setContextVar(data.copy(contextVal = "second", agentEnvId = 42L))

        fun bindings(agent: String, env: String) = listOf(
            "project", "pipeline", "build", agentKey, agent, true,
            "project", "pipeline", "build", envKey, env, true
        )
        assertEquals(List(2) { listOf("select", "delete", "insert") }.flatten(), operations)
        assertEquals(listOf(bindings("first", "27"), bindings("second", "42")), writes)
    }

    @Test
    fun ordinaryContextAndNonOverwritingRequestsKeepTheirOriginalRules() {
        val variables = mockk<BuildVariableService>(relaxUnitFun = true)
        val resource = ServiceVarResourceImpl(variables, mockk(), mockk())
        val alias = "jobs.root.job.container.node_alias"
        resource.setContextVar(data.copy(contextName = alias, agentEnvId = null))
        resource.setContextVar(data.copy(rewriteReadOnly = false))
        verify(exactly = 1) { variables.setVariable("project", "pipeline", "build", alias, "first", true, true) }
        verify(exactly = 1) { variables.setVariable("project", "pipeline", "build", agentKey, "first", true, false) }
        verify(exactly = 0) { variables.setAgentReuseContext(any(), any(), any(), any(), any(), any()) }
    }
}
