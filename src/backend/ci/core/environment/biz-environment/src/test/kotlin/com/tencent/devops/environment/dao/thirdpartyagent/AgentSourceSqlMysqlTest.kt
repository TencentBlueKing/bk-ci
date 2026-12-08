package com.tencent.devops.environment.dao.thirdpartyagent

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.environment.model.AgentProps
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import com.tencent.devops.model.environment.tables.TEnvironmentThirdpartyAgent
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.conf.Settings
import org.jooq.impl.DSL
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.sql.Connection
import java.sql.DriverManager

/** 本地 MySQL 5.7 校验 SQL 来源表达式与 Kotlin 解析规则逐条一致；只写连接私有临时表。 */
@EnabledIfEnvironmentVariable(named = "BK_CI_NODE_ENV_TEST_DB_URL", matches = ".+")
class AgentSourceSqlMysqlTest {
    private lateinit var connection: Connection
    private lateinit var context: DSLContext
    private val dao = ThirdPartyAgentDao()
    private val table = TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT

    // 覆盖合法来源、大小写不符、未知值、非字符串、缺失、JSON null、空串、非法 JSON 和非对象 JSON
    private val propsCases = AgentPropsSource.values().map { """{"source":"${it.name}"}""" } + listOf(
        """{"source":"remotedev"}""", """{"source":"UNKNOWN"}""", """{"source":1}""", """{"source":null}""",
        """{"source":{"a":1}}""", """{"arch":"x86"}""", "[1]", "", "not-json", null
    )
    // OS 列不允许为空，用空串覆盖无法识别系统的情况
    private val osCases = listOf("LINUX", "WINDOWS", "MACOS", "linux", "")

    @BeforeEach
    fun setUp() {
        val url = System.getenv("BK_CI_NODE_ENV_TEST_DB_URL")
        require(url.startsWith("jdbc:mysql://127.0.0.1:3307/"))
        connection = DriverManager.getConnection(url, "root", "root")
        context = DSL.using(connection, SQLDialect.MYSQL, Settings().withRenderSchema(false))
        require(context.fetchValue("SELECT VERSION()").toString().startsWith("5.7."))
        // 只调整测试连接，允许用例未涉及的必填字段使用隐式默认值
        context.execute("SET SESSION sql_mode = ''")
        val ddl = context.fetchOne("SHOW CREATE TABLE `T_ENVIRONMENT_THIRDPARTY_AGENT`")!!.get(1, String::class.java)
        context.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"))
        var id = 1L
        propsCases.forEach { props ->
            osCases.forEach { os ->
                context.execute(
                    "INSERT INTO T_ENVIRONMENT_THIRDPARTY_AGENT " +
                        "(ID, PROJECT_ID, NODE_ID, AGENT_TYPE, AGENT_PROPS, OS, STATUS, CREATED_TIME) " +
                        "VALUES (?, 'project', ?, 'CREATE', ?, ?, ?, NOW())",
                    id, id + 1000, props, os, AgentStatus.IMPORT_OK.status
                )
                id++
            }
        }
    }

    @AfterEach
    fun tearDown() {
        if (::connection.isInitialized) connection.close()
    }

    @Test
    fun `sql source matches kotlin parsing for every row`() {
        val rows = context.select(table.NODE_ID, table.AGENT_PROPS, table.OS, AgentSourceSql.source).from(table).fetch()
        assertEquals(propsCases.size * osCases.size, rows.size)
        rows.forEach {
            val expected = AgentProps.getSourceFromRecord(it.value2()).name
            assertEquals(expected, it.value4(), "props=${it.value2()} os=${it.value3()}")
        }
    }

    @Test
    fun `filtering and grouping in sql agree with kotlin classification`() {
        val all = dao.fetchCreateAgent(context, "project", null)
        val bySource = all.groupBy { AgentProps.getSourceFromRecord(it.agentProps) }
        AgentPropsSource.values().forEach { source ->
            val expectedSources = source.toEnvType()?.toAgentSources() ?: setOf(source)
            val expected = all.filter {
                AgentProps.getSourceFromRecord(it.agentProps) in expectedSources
            }.map { it.nodeId }.toSet()
            assertEquals(expected, dao.fetchCreateNodeIdsBySource(context, "project", source), source.name)
            assertEquals(
                bySource[source].orEmpty().map { it.id }.toSet(),
                dao.fetchCreateAgent(context, "project", null, setOf(source)).map { it.id }.toSet(),
                source.name
            )
        }
        val counts = dao.countCreateNodeBySource(context, "project", all.map { it.nodeId })
        assertEquals(bySource.mapValues { it.value.size }, counts)
        assertEquals(emptyMap<AgentPropsSource, Int>(), dao.countCreateNodeBySource(context, "project", emptyList()))
        assertEquals(emptyList<Long>(), dao.fetchCreateAgent(context, "project", null, emptySet()).map { it.id })
    }
}
