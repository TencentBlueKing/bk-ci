package com.tencent.devops.environment.dao

import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.model.environment.tables.TEnvironmentThirdpartyAgent
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ThirdPartyAgentDaoTest {
    private val context: DSLContext = mockk()
    private val dao = ThirdPartyAgentDao()

    @Test
    fun `empty node IDs return no agents without accessing the database`() {
        assertTrue(dao.getAgentsByNodeIdsOrEmpty(context, emptyList(), "project").isEmpty())
        verify { context wasNot Called }
    }

    @Test
    fun `non-empty node IDs delegate to the existing project-scoped query`() {
        val spy = spyk(dao)
        val nodeIds = listOf(1L, 2L)
        val records = DSL.using(SQLDialect.MYSQL).newResult(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT)
        records.add(TEnvironmentThirdpartyAgentRecord().apply {
            nodeId = 1L
            projectId = "project"
        })
        every { spy.getAgentsByNodeIds(context, nodeIds, "project") } returns records

        assertSame(records, spy.getAgentsByNodeIdsOrEmpty(context, nodeIds, "project"))

        verify(exactly = 1) { spy.getAgentsByNodeIds(context, nodeIds, "project") }
        verify { context wasNot Called }
    }

    @Test
    fun `legacy query still rejects empty node IDs`() {
        assertThrows(IllegalArgumentException::class.java) {
            dao.getAgentsByNodeIds(context, emptyList(), "project")
        }
        verify { context wasNot Called }
    }

    @Test
    fun `ordinary property changes keep the original update API`() {
        val record = TEnvironmentThirdpartyAgentRecord().apply {
            id = 1L
            agentType = "BUILD"
            changed(false)
            agentProps = "{}"
        }
        every { context.executeUpdate(record) } returns 1

        dao.saveAgent(context, record, preserveSource = false)

        verify(exactly = 1) { context.executeUpdate(record) }
        verify(exactly = 0) { context.update(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) }
    }

    @Test
    fun `creative update without changed properties does not use source JSON SQL`() {
        val record = TEnvironmentThirdpartyAgentRecord().apply {
            id = 1L
            agentType = "CREATE"
            changed(false)
            masterVersion = "new-version"
        }
        every { context.executeUpdate(record) } returns 1

        dao.saveAgent(context, record, preserveSource = true)

        verify(exactly = 1) { context.executeUpdate(record) }
        verify(exactly = 0) { context.update(TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT) }
    }
}
