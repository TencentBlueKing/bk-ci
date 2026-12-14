package com.tencent.devops.dispatch.dao

import com.tencent.devops.dispatch.pojo.enums.PipelineTaskStatus
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.jooq.tools.jdbc.MockConnection
import org.jooq.tools.jdbc.MockResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ThirdPartyAgentDockerDebugDaoTest {
    private val dao = ThirdPartyAgentDockerDebugDao()

    @Test
    fun claimRequiresTheQueuedTaskAndReturnsWhetherItWasUpdated() {
        var affected = 0
        val db = DSL.using(MockConnection { query ->
            val where = query.sql().lowercase().substringAfter(" where ")
            for (field in listOf("id", "agent_id", "status")) {
                assertTrue(where.contains("`$field` = ?"), where)
            }
            assertEquals(PipelineTaskStatus.RUNNING.status, query.bindings().first())
            assertEquals(listOf(7L, "agent", PipelineTaskStatus.QUEUE.status), query.bindings().takeLast(3))
            arrayOf(MockResult(affected))
        }, SQLDialect.MYSQL)

        assertFalse(dao.claimQueueDebug(db, 7L, "agent"))
        affected = 1
        assertTrue(dao.claimQueueDebug(db, 7L, "agent"))
    }

    @Test
    fun timeoutAndCallbackCannotOverwriteTerminalStates() {
        val db = DSL.using(MockConnection { query ->
            val where = query.sql().lowercase().substringAfter(" where ")
            if (where.contains("`agent_id`")) {
                assertTrue(where.contains("`status` = ?"), where)
                assertEquals(listOf(7L, "agent", PipelineTaskStatus.RUNNING.status), query.bindings().takeLast(3))
            } else {
                assertTrue(where.contains("`status` in"), where)
                assertEquals(
                    listOf(7L, PipelineTaskStatus.QUEUE.status, PipelineTaskStatus.RUNNING.status),
                    query.bindings().takeLast(3)
                )
            }
            arrayOf(MockResult(0))
        }, SQLDialect.MYSQL)

        assertFalse(dao.timeoutDebug(db, 7L, "timeout"))
        dao.finishDebug(db, 7L, "agent", true, "url", null)
        dao.finishDebug(db, 7L, "agent", false, "", "failed")
    }
}
