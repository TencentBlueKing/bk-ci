package com.tencent.devops.environment.dao

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.OS
import com.tencent.devops.environment.constant.EnvironmentMessageCode
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.environment.pojo.enums.EnvNodeType
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.conf.Settings
import org.jooq.impl.DSL
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.sql.Connection
import java.sql.DriverManager

/** 仅允许本地 MySQL 5.7 验证，所有测试表均为连接私有临时表，不修改业务表。 */
@EnabledIfEnvironmentVariable(named = "BK_CI_NODE_ENV_TEST_DB_URL", matches = ".+")
class NodeEnvironmentMembershipMysqlTest {
    private lateinit var connection: Connection
    private lateinit var context: DSLContext
    private val dao = EnvDao()

    @BeforeEach
    fun setUp() {
        val url = System.getenv("BK_CI_NODE_ENV_TEST_DB_URL")
        require(url.startsWith("jdbc:mysql://127.0.0.1:3307/"))
        connection = DriverManager.getConnection(url, "root", "root")
        context = DSL.using(connection, SQLDialect.MYSQL, Settings().withRenderSchema(false))
        require(context.fetchValue("SELECT VERSION()").toString().startsWith("5.7."))
        context.execute("SET SESSION sql_mode = 'ONLY_FULL_GROUP_BY,STRICT_TRANS_TABLES,NO_ENGINE_SUBSTITUTION'")
        listOf("T_ENV", "T_ENV_NODE", "T_ENV_TAG", "T_NODE_TAGS", "T_ENV_TAG_NODE_ENABLE").forEach { name ->
            val ddl = context.fetchOne("SHOW CREATE TABLE `$name`")!!.get(1, String::class.java)
            context.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"))
        }
    }

    @AfterEach
    fun tearDown() {
        if (::connection.isInitialized) connection.close()
    }

    @Test
    fun `static and dynamic memberships are combined in ID order`() {
        env(30, "NODE")
        member(30)
        env(10, "TAG")
        rule(10, 1, 11)
        tag(1, 11)
        assertEquals(listOf(10L, 30L), query())
    }

    @Test
    fun `dynamic matching accepts any value in a key but requires every key`() {
        env(1, "TAG")
        rule(1, 1, 11)
        rule(1, 1, 12)
        rule(1, 2, 21)
        tag(1, 11)
        assertEquals(emptyList<Long>(), query())
        tag(1, 12)
        assertEquals(emptyList<Long>(), query())
        tag(2, 21)
        assertEquals(listOf(1L), query())
    }

    @Test
    fun `empty rules and nodes without tags do not match`() {
        env(1, "TAG")
        env(2, "TAG")
        rule(2, 1, 11)
        assertEquals(emptyList<Long>(), query())
        tag(1, 11)
        assertEquals(listOf(2L), query())
    }

    @Test
    fun `internal negative tags work and key mismatches do not match`() {
        env(1, "TAG")
        rule(1, -1, -2)
        rule(1, -2, -4)
        tag(-1, -2)
        tag(-2, -4)
        env(2, "TAG")
        rule(2, 99, -2)
        assertEquals(listOf(1L), query())
    }

    @Test
    fun `deleted wrong-type and stale relationships are excluded`() {
        env(1, "NODE", deleted = true)
        member(1)
        env(2, "TAG", deleted = true)
        rule(2, 1, 11)
        tag(1, 11)
        env(3, "NODE", envType = "CREATE")
        member(3)
        env(4, "TAG")
        member(4)
        env(5, "NODE")
        rule(5, 1, 11)
        member(999)
        assertEquals(emptyList<Long>(), query())
    }

    @Test
    fun `all relationship tables are isolated by project`() {
        env(1, "NODE", project = "other")
        member(1, project = "other")
        env(2, "NODE")
        member(2, project = "other")
        env(3, "TAG")
        rule(3, 1, 11, project = "other")
        tag(1, 11)
        env(4, "TAG")
        rule(4, 1, 12)
        tag(1, 12, project = "other")
        env(5, "TAG", project = "other")
        rule(5, 1, 11, project = "other")
        assertEquals(emptyList<Long>(), query())
    }

    @Test
    fun `disabled nodes retain both kinds of environment membership`() {
        env(1, "NODE")
        member(1, enabled = false)
        env(2, "TAG")
        rule(2, 1, 11)
        tag(1, 11)
        context.execute(
            "INSERT INTO T_ENV_TAG_NODE_ENABLE (PROJECT_ID, ENV_ID, NODE_ID, ENABLE_NODE) VALUES ('project',2,100,0)"
        )
        assertEquals(listOf(1L, 2L), query())
    }

    @Test
    fun `creative environments enforce OS and colleague kind in both membership modes`() {
        // base + 8 为未设置系统的创作环境：不再按项目类型推断，任何节点都不匹配
        listOf("NODE", "TAG").forEachIndexed { index, mode ->
            val base = index * 10L
            listOf(null, "REMOTEDEV", "IEG_IMATE", "CLOUD_DESKTOP_NODE", "DEVCLOUD", "UNKNOWN").forEachIndexed {
                    sourceIndex, source ->
                val id = base + sourceIndex + 1
                env(id, mode, envType = "CREATE", os = "WINDOWS", source = source)
                if (mode == "NODE") member(id) else rule(id, 1, 11)
            }
            env(base + 7, mode, envType = "CREATE", os = "LINUX", source = "IEG_IMATE")
            env(base + 8, mode, envType = "CREATE", os = null, source = "IEG_IMATE")
            if (mode == "NODE") {
                member(base + 7)
                member(base + 8)
            } else {
                rule(base + 7, 1, 11)
                rule(base + 8, 1, 11)
            }
        }
        tag(1, 11)
        assertEquals(listOf(1L, 3L, 11L, 13L), query(NodeType.CREATE))
        assertEquals(query(NodeType.CREATE), query(NodeType.CREATE, AgentPropsSource.IEG_IMATE))
        assertEquals(listOf(1L, 4L, 11L, 14L), query(NodeType.CREATE, AgentPropsSource.CLOUD_DESKTOP_NODE))
        assertEquals(listOf(1L, 11L), query(NodeType.CREATE, AgentPropsSource.DEVCLOUD))
    }

    @Test
    fun `non-creative node kinds keep their environment type mapping`() {
        listOf("DEV", "TEST", "PROD", "BUILD", "DEVX", "CREATE").forEachIndexed { index, type ->
            env(index + 1L, "NODE", envType = type)
            member(index + 1L)
        }
        assertEquals(listOf(1L, 2L, 3L), query(NodeType.CMDB))
        assertEquals(listOf(4L), query())
        assertEquals(listOf(5L), query(NodeType.DEVX))
        assertEquals(emptyList<Long>(), query(NodeType.UNKNOWN))
    }

    @Test
    fun `environment subtype persists and filters with its own enum`() {
        CreateEnvType.values().forEach { type ->
            val id = dao.create(
                context, "user", "project", type.name, "", "CREATE",
                EnvNodeType.NODE, "{}",
                OS.WINDOWS, type
            )
            assertEquals(type.name, dao.get(context, "project", id).nodeSource)
            assertEquals(listOf(id), dao.list(context, "project", nodeSource = type).map { it.envId })
        }
    }

    @Test
    fun `creative environment count groups by environment subtype`() {
        listOf(null, "IEG_IMATE", "IEG_IMATE", "CLOUD_DESKTOP_NODE").forEachIndexed { index, source ->
            env(index + 1L, "NODE", envType = "CREATE", source = source)
        }
        env(10, "NODE", envType = "CREATE", project = "other", source = "CLOUD_DESKTOP_NODE")
        env(11, "NODE", envType = "BUILD", source = "IEG_IMATE")
        assertEquals(
            mapOf(null to 1, "IEG_IMATE" to 2, "CLOUD_DESKTOP_NODE" to 1),
            dao.fetchCreateEnvSourceCount(context, "project")
        )
        assertEquals(emptyMap<String?, Int>(), dao.fetchCreateEnvSourceCount(context, "empty"))
    }

    @Test
    fun `creative environment cannot be created without OS while other types still can`() {
        val error = assertThrows(ErrorCodeException::class.java) {
            dao.create(context, "user", "project", "no-os", "", "CREATE", EnvNodeType.NODE, "{}", null)
        }
        assertEquals(EnvironmentMessageCode.ERROR_CREATE_ENV_OS_REQUIRED, error.errorCode)
        assertEquals(0, context.fetchCount(context.selectFrom("T_ENV")))
        val id = dao.create(context, "user", "project", "build", "", "BUILD", EnvNodeType.NODE, "{}", null)
        assertEquals(null, dao.get(context, "project", id).os)
    }

    private fun query(type: NodeType = NodeType.THIRDPARTY, source: AgentPropsSource = AgentPropsSource.REMOTEDEV) =
        dao.fetchEnvMembershipsByNode(context, "project", 100, type, "WINDOWS", source)

    private fun env(
        id: Long,
        mode: String,
        project: String = "project",
        envType: String = "BUILD",
        deleted: Boolean = false,
        os: String? = null,
        source: String? = null
    ) {
        context.execute(
            "INSERT INTO T_ENV (ENV_ID,PROJECT_ID,ENV_NAME,ENV_DESC,ENV_TYPE,ENV_VARS," +
                "CREATED_USER,UPDATED_USER,IS_DELETED,ENV_NODE_TYPE,OS,NODE_SOURCE) " +
                "VALUES (?,?,?,'',?,'{}','test','test',?,?,?,?)",
            id, project, "env-$id", envType, deleted, mode, os, source
        )
    }

    private fun member(env: Long, project: String = "project", enabled: Boolean = true) {
        context.execute(
            "INSERT INTO T_ENV_NODE (ENV_ID,NODE_ID,PROJECT_ID,ENABLE_NODE) VALUES (?,100,?,?)", env, project, enabled
        )
    }

    private fun rule(env: Long, key: Long, value: Long, project: String = "project") {
        context.execute(
            "INSERT INTO T_ENV_TAG (PROJECT_ID,ENV_ID,TAG_KEY_ID,TAG_VALUE_ID) VALUES (?,?,?,?)",
            project, env, key, value
        )
    }

    private fun tag(key: Long, value: Long, project: String = "project") {
        context.execute(
            "INSERT INTO T_NODE_TAGS (PROJECT_ID,NODE_ID,TAG_KEY_ID,TAG_VALUE_ID) VALUES (?,100,?,?)",
            project, key, value
        )
    }
}
