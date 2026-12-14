package com.tencent.devops.environment.service

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.environment.dao.DockerConfigDao
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.EnvNodeDao
import com.tencent.devops.environment.dao.EnvOperateLogDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.NodeSpecDao
import com.tencent.devops.environment.dao.thirdpartyagent.AgentResourceSnapshotDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.model.EnvNode
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.AgentDockerConfig
import com.tencent.devops.environment.pojo.AgentResourceSnapshot
import com.tencent.devops.environment.pojo.BatchDockerConfigRequest
import com.tencent.devops.environment.pojo.DockerConfigRequest
import com.tencent.devops.environment.pojo.DockerConfigScope
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.resources.UserDockerConfigResourceImpl
import com.tencent.devops.environment.service.thirdpartyagent.AgentResourceParser
import com.tencent.devops.environment.service.thirdpartyagent.AgentResourceParser.NodeHostSpec
import com.tencent.devops.model.environment.tables.TAgentResourceSnapshot.T_AGENT_RESOURCE_SNAPSHOT
import com.tencent.devops.model.environment.tables.TEnvOperateLog.T_ENV_OPERATE_LOG
import io.mockk.every
import io.mockk.mockk
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.conf.Settings
import org.jooq.impl.DSL
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.sql.Connection
import java.sql.DriverManager
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.measureNanoTime

/** Opt-in localhost test: clones schema only, never modifies the source database's rows. */
@EnabledIfEnvironmentVariable(named = "BK_CI_FEATURE_TEST_URL", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AgentFeaturesMysqlTest {
    private val database = "devops_ci_feature_test_" + UUID.randomUUID().toString().replace("-", "")
    private val tables = listOf(
        "T_ENVIRONMENT_THIRDPARTY_AGENT", "T_AGENT_RESOURCE_SNAPSHOT", "T_ENV", "T_NODE",
        "T_ENV_DOCKER_CONFIG", "T_NODE_DOCKER_CONFIG", "T_NODE_SPEC", "T_NODE_TAGS",
        "T_ENV_NODE", "T_ENV_OPERATE_LOG"
    )
    private lateinit var connection: Connection
    private lateinit var context: DSLContext
    private val snapshotDao = AgentResourceSnapshotDao()
    private val configDao = DockerConfigDao()
    private val project = "feature-test"

    private fun connect(): Connection = DriverManager.getConnection(
        System.getenv("BK_CI_FEATURE_TEST_URL"),
        System.getenv("BK_CI_FEATURE_TEST_USER"),
        System.getenv("BK_CI_FEATURE_TEST_PASSWORD")
    )

    private fun dsl(c: Connection) = DSL.using(
        c, SQLDialect.MYSQL, Settings().withRenderSchema(false).withExecuteLogging(false)
    )

    @BeforeAll
    fun createIsolatedDatabase() {
        val url = System.getenv("BK_CI_FEATURE_TEST_URL")
        require(url.matches(Regex("jdbc:mysql://(127\\.0\\.0\\.1|localhost):[0-9]+/[A-Za-z0-9_]+.*")))
        connection = connect()
        val source = connection.catalog
        require(source.matches(Regex("[A-Za-z0-9_]+")))
        connection.createStatement().use { statement ->
            statement.execute("CREATE DATABASE `$database`")
            tables.forEach { table ->
                statement.execute("CREATE TABLE `$database`.`$table` LIKE `$source`.`$table`")
            }
        }
        connection.catalog = database
        context = dsl(connection)
    }

    @AfterAll
    fun removeIsolatedDatabase() {
        if (!::connection.isInitialized) return
        require(database.matches(Regex("devops_ci_feature_test_[a-f0-9]{32}")))
        connection.createStatement().use { it.execute("DROP DATABASE `$database`") }
        connection.close()
    }

    @BeforeEach
    fun resetFixtures() {
        tables.forEach { context.execute("DELETE FROM `$it`") }
    }

    private fun agent(id: Long) {
        context.execute(
            """INSERT INTO T_ENVIRONMENT_THIRDPARTY_AGENT
                (ID,PROJECT_ID,OS,STATUS,SECRET_KEY,CREATED_USER,CREATED_TIME,AGENT_INSTALL_PATH)
                VALUES (?,?,'LINUX',?,'test-only','test',NOW(),'/data/agent')""".trimIndent(),
            id, project, AgentStatus.IMPORT_OK.status
        )
    }

    private fun node(id: Long, os: String = "LINUX", type: String = "THIRDPARTY") {
        context.execute(
            """INSERT INTO T_NODE
                (NODE_ID,PROJECT_ID,NODE_IP,NODE_NAME,NODE_STATUS,NODE_TYPE,CREATED_USER,OS_NAME)
                VALUES (?,?,'127.0.0.1','test','NORMAL',?,'test',?)""".trimIndent(), id, project, type, os
        )
    }

    private fun service(tx: DSLContext = context, deny: Long? = null): DockerConfigService {
        val permissions = mockk<EnvironmentPermissionService>()
        every { permissions.checkNodePermission(any(), any(), any(), any(), any()) } answers {
            thirdArg<Long>() != deny
        }
        every { permissions.listNodeByPermission(any(), any(), any(), any()) } returns
            (1L..10L).filter { it != deny }.toSet()
        every { permissions.checkEnvPermission(any(), any(), any<Long>(), any()) } returns true
        return DockerConfigService(tx, configDao, NodeDao(), EnvDao(), permissions)
    }

    private fun saveSnapshot(id: Long, value: AgentResourceSnapshot) {
        snapshotDao.save(context, project, id, value)
    }

    @Test
    fun `static members match each environment type and removal only returns current project members`() {
        node(1)
        node(2, type = "CMDB")
        node(3)
        node(4)
        node(5)
        context.execute("UPDATE T_NODE SET DISPLAY_NAME = 'builder' WHERE NODE_ID = 1")
        context.execute("UPDATE T_NODE SET PROJECT_ID = 'other' WHERE NODE_ID = 3")
        context.execute(
            """INSERT INTO T_ENV_NODE (ENV_ID, NODE_ID, PROJECT_ID, ENABLE_NODE) VALUES
               (10, 1, ?, 0), (10, 2, ?, 1), (10, 3, ?, 1), (10, 4, 'other', 1), (10, 99, ?, 1),
               (11, 1, ?, 1), (11, 2, ?, 1), (12, 5, ?, 1)""".trimIndent(),
            project, project, project, project, project, project, project
        )
        val dao = EnvNodeDao()
        val members = dao.listStaticMembers(context, project, mapOf(10L to NodeType.THIRDPARTY, 11L to NodeType.CMDB))
        assertEquals(listOf(EnvNode(11L, 2L, true), EnvNode(10L, 1L, false)), members)

        // 类型不匹配也允许移除，非成员、跨项目节点与已失效的关联不记录名称。
        val removed = dao.listNodesForRemoval(context, project, 10L, listOf(1L, 1L, 2L, 3L, 4L, 5L, 99L))
        assertEquals(listOf(2L, 1L), removed.map { it.nodeId })
        assertEquals("builder", removed.last().displayName)
        assertEquals("127.0.0.1", removed.first().nodeIp)
    }

    @Test
    fun `log cleanup batches expired and excess rows and breaks timestamp ties per project and environment`() {
        val dao = EnvOperateLogDao()
        val service = EnvOperateLogService(context, dao)
        val now = LocalDateTime.now().withNano(0)
        with(T_ENV_OPERATE_LOG) {
            fun insert(ids: LongRange, owner: String, env: Long, time: LocalDateTime) {
                ids.chunked(200).forEach { batch ->
                    val query = context.insertInto(
                        this, ID, PROJECT_ID, ENV_ID, OPERATE_ORIGIN, OPERATE_NAME, CREATED_USER, CREATE_TIME
                    )
                    batch.forEach { query.values(it, owner, env, "WEB", "REMOVE_NODE", "test", time) }
                    query.execute()
                }
            }
            insert(1L..1L, project, 10L, now)
            insert(2L..2201L, project, 10L, now.minusDays(1))
            insert(2202L..3201L, project, 11L, now)
            insert(3202L..3203L, "other", 10L, now)
            insert(3204L..4304L, project, 12L, now.minusMonths(4))
            assertEquals(setOf(project to 10L, project to 12L), dao.listOverLimitEnvs(context, 1000).toSet())

            repeat(2) {
                service.cleanOperateLog()
                val retained = context.select(ID).from(this).orderBy(ID.asc()).fetch(ID)
                assertEquals(listOf(1L) + (1203L..3203L), retained)
                assertTrue(dao.listOverLimitEnvs(context, 1000).isEmpty())
            }
        }
    }

    @Test
    fun `out of order and partial reports merge per metric`() {
        agent(1)
        val now = System.currentTimeMillis()
        saveSnapshot(1, AgentResourceSnapshot(40.0, now - 1000, 50.0, now - 1000))
        saveSnapshot(1, AgentResourceSnapshot(10.0, now - 2000, disk = 20.0, diskTime = now))
        assertEquals(40.0, snapshotDao.list(context, listOf(1))[1]?.cpu)
        assertEquals(50.0, snapshotDao.list(context, listOf(1))[1]?.memory)
        assertEquals(20.0, snapshotDao.list(context, listOf(1))[1]?.disk)
        val after = System.currentTimeMillis() + 1
        saveSnapshot(1, AgentResourceSnapshot(80.0, after))
        assertEquals(80.0, snapshotDao.list(context, listOf(1))[1]?.cpu)
        assertEquals(20.0, snapshotDao.list(context, listOf(1))[1]?.disk)
    }

    @Test
    fun `concurrent partial reports preserve the latest value of each metric`() {
        val now = System.currentTimeMillis()
        val reports = listOf(
            AgentResourceSnapshot(14.0, now, 20.0, now - 1),
            AgentResourceSnapshot(13.0, now - 1, 21.0, now),
            AgentResourceSnapshot(disk = 30.0, diskTime = now)
        )
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(reports.size)
        try {
            val writes = reports.map { report ->
                pool.submit {
                    connect().use { c ->
                        c.catalog = database
                        val tx = dsl(c)
                        start.await(5, TimeUnit.SECONDS)
                        snapshotDao.save(tx, project, 1L, report)
                    }
                }
            }
            start.countDown()
            writes.forEach { it.get(10, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
        assertEquals(
            AgentResourceSnapshot(14.0, now, 21.0, now, 30.0, now),
            snapshotDao.list(context, listOf(1L))[1L]
        )
    }

    @Test
    fun `empty reports skip writes and equal or older samples do not extend freshness`() {
        val now = System.currentTimeMillis()
        saveSnapshot(1, AgentResourceSnapshot())
        assertEquals(0, context.fetchCount(T_AGENT_RESOURCE_SNAPSHOT))
        saveSnapshot(1, AgentResourceSnapshot(40.0, now, 50.0, now))
        with(T_AGENT_RESOURCE_SNAPSHOT) {
            context.update(this).set(UPDATED_TIME, now - 10000).where(AGENT_ID.eq(1L)).execute()
            saveSnapshot(1, AgentResourceSnapshot(10.0, now, 11.0, now - 1))
            val stored = context.selectFrom(this).where(AGENT_ID.eq(1L)).fetchSingle()
            assertEquals(now - 10000, stored.updatedTime)
            assertEquals(40.0, stored.cpuIdle)
            assertEquals(50.0, stored.memoryAvailable)
        }
    }

    @Test
    fun `snapshot cleanup is bounded and sparse defaults leave no row`() {
        val now = System.currentTimeMillis()
        with(T_AGENT_RESOURCE_SNAPSHOT) {
            context.batch((1L..1005L).map { id ->
                context.insertInto(this).set(AGENT_ID, id).set(PROJECT_ID, project).set(UPDATED_TIME, now - 181000)
            }).execute()
        }
        assertEquals(1000, snapshotDao.cleanExpired(context, now - AgentResourceSnapshot.MAX_AGE_MILLIS, 1000))
        assertEquals(5, context.fetchCount(T_AGENT_RESOURCE_SNAPSHOT))
        assertNull(snapshotDao.list(context, listOf(1001))[1001])
        configDao.save(context, DockerConfigScope.NODE, project, 1, AgentDockerConfig(), "test")
        assertTrue(configDao.list(context, DockerConfigScope.NODE, project, listOf(1)).isEmpty())
        configDao.save(context, DockerConfigScope.NODE, project, 1, AgentDockerConfig("2", "6m"), "test")
        configDao.save(context, DockerConfigScope.NODE, project, 1, AgentDockerConfig(), "test")
        assertTrue(configDao.list(context, DockerConfigScope.NODE, project, listOf(1)).isEmpty())
    }

    @Test
    fun `node transfer preserves container settings and node spec through cleanup and retry`() {
        val target = "target-project"
        node(1)
        node(2)
        val config = AgentDockerConfig("2", "512m", "podman")
        configDao.save(context, DockerConfigScope.NODE, project, 1, config, "test")
        val specDao = NodeSpecDao()
        val specService = NodeSpecService(context, specDao)
        val spec1 = NodeHostSpec.fromRaw(16, 32.0 * 1024 * 1024 * 1024)!!
        specService.saveIfChanged(project, 1L, 101L, spec1)
        val runtimeService = NodeAgentRuntimeService(context, ThirdPartyAgentDao(), specService)
        val nodes = NodeService(
            client = mockk(), dslContext = context, nodeDao = NodeDao(), dockerConfigDao = configDao,
            envDao = mockk(), envNodeDao = mockk(), thirdPartyAgentDao = ThirdPartyAgentDao(),
            thirdPartyAgentActionDao = mockk(), slaveGatewayService = mockk(),
            environmentPermissionService = mockk(relaxed = true), slaveGatewayDao = mockk(), nodeTagDao = mockk(),
            nodeTagService = mockk(), authProjectApi = mockk(), pipelineAuthServiceCode = mockk(),
            nodeAgentRuntimeService = runtimeService
        )
        for (id in listOf(1L, 2L, 1L)) {
            assertTrue(nodes.transferNode("test", project, target, HashUtil.encodeLongId(id), checkPermission = false))
        }
        assertEquals(0, configDao.deleteNodeConfigs(context, project, listOf(1L)))
        assertTrue(service().forAgents(project, listOf(1, 2)).isEmpty())
        assertEquals(mapOf(1L to config), service().forAgents(target, listOf(1, 2)))
        // 验证 T_NODE_SPEC.PROJECT_ID 已同步迁移到目标项目，且按 ncpus 筛选可立刻查到
        assertTrue(specDao.listByNodeIds(context, project, listOf(1L)).isEmpty())
        assertEquals(target, specDao.listByNodeIds(context, target, listOf(1L))[1L]?.projectId)
        val targetFiltered = NodeDao().listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = target, limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_NCPUS, collation = "DESC", tagValueIds = null, ncpus = 16
        )
        assertEquals(listOf(1L), targetFiltered.map { it.nodeId })
    }

    @Test
    fun `batch permissions are atomic and mixed OS uses independent tri state fields`() {
        node(1)
        node(2, "WINDOWS")
        node(3, type = "CREATE")
        configDao.save(context, DockerConfigScope.NODE, project, 1, AgentDockerConfig("2", "512m", "podman"), "t")
        val ids = setOf(1L, 2L, 3L).map(HashUtil::encodeLongId).toSet()
        val request = BatchDockerConfigRequest(ids, DockerConfigRequest(memory = ""))
        assertThrows(Exception::class.java) { service(deny = 2).batch("u", project, request) }
        assertEquals("512m", service().forAgents(project, listOf(1))[1]?.memory)
        val result = UserDockerConfigResourceImpl(service()).batch("u", project, request)
        assertEquals(0, result.status)
        assertEquals(1, result.data)
        assertEquals(AgentDockerConfig("2", null, "podman"), service().forAgents(project, listOf(1))[1])
        assertTrue(configDao.list(context, DockerConfigScope.NODE, project, listOf(2, 3)).isEmpty())
        assertThrows(Exception::class.java) {
            service().save("u", project, DockerConfigScope.NODE, 3, DockerConfigRequest(cpus = "1"))
        }
        service().save("u", project, DockerConfigScope.NODE, 3, DockerConfigRequest(containerRuntime = "podman"))
        assertEquals("podman", service().forAgents(project, listOf(3))[3]?.containerRuntime)
        context.execute("UPDATE T_NODE SET NODE_STATUS = 'DELETED' WHERE NODE_ID = 1")
        assertEquals(1, configDao.deleteNodeConfigs(context, project, listOf(1L)))
        assertTrue(configDao.list(context, DockerConfigScope.NODE, project, listOf(1)).isEmpty())
        assertEquals("podman", service().forAgents(project, listOf(3))[3]?.containerRuntime)
    }

    @Test
    fun `mixed config batch and scoped deletes participate in the same transaction`() {
        val prev = AgentDockerConfig("1", "128m")
        val updated = AgentDockerConfig("2", "1g", "podman")
        val configs = mapOf(1L to AgentDockerConfig(), 2L to updated, 3L to prev)
        val ids = configs.keys.toList()
        configDao.saveNodes(context, project, mapOf(1L to prev, 2L to prev), "u")
        configDao.saveNodes(context, "other", mapOf(1L to prev), "u")
        configDao.save(context, DockerConfigScope.ENV, project, 1L, prev, "u")
        configDao.saveNodes(context, project, configs, "u")
        val expected = mapOf(2L to updated, 3L to prev)
        assertEquals(expected, configDao.list(context, DockerConfigScope.NODE, project, ids))
        assertEquals(mapOf(1L to prev), configDao.list(context, DockerConfigScope.NODE, "other", ids))
        assertThrows(IllegalStateException::class.java) {
            context.transaction { cfg ->
                val tx = DSL.using(cfg)
                assertEquals(2, configDao.deleteNodeConfigs(tx, project, ids))
                assertEquals(0, configDao.deleteEnvConfig(tx, "other", 1L))
                assertEquals(1, configDao.deleteEnvConfig(tx, project, 1L))
                error("rollback")
            }
        }
        assertEquals(expected, configDao.list(context, DockerConfigScope.NODE, project, ids))
        assertEquals(mapOf(1L to prev), configDao.list(context, DockerConfigScope.ENV, project, ids))
    }

    @Test
    fun `concurrent first time partial config saves do not lose fields`() {
        node(1)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val jobs = listOf(DockerConfigRequest(cpus = "4"), DockerConfigRequest(memory = "2g")).map { request ->
                pool.submit {
                    connect().use { c ->
                        c.catalog = database
                        start.await(5, TimeUnit.SECONDS)
                        service(dsl(c)).save("u", project, DockerConfigScope.NODE, 1, request)
                    }
                }
            }
            start.countDown()
            jobs.forEach { it.get(10, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
        assertEquals(AgentDockerConfig("4", "2g"), service().forAgents(project, listOf(1))[1])
    }

    @Test
    fun `local snapshot write and batch read microbenchmark`() {
        val size = 1000L
        (1L..size).forEach { agent(it) }
        val time = System.currentTimeMillis()
        (1L..size).forEach { saveSnapshot(it, AgentResourceSnapshot(50.0, time, 60.0, time, 70.0, time)) }
        fun benchmark(name: String, repeats: Int, work: (Int) -> Unit) {
            repeat(5) { work(it) }
            val times = (0 until repeats).map { index -> measureNanoTime { work(index) } / 1_000_000.0 }.sorted()
            println(
                "FEATURE_BENCH $name repeats=$repeats p50_ms=${times[repeats / 2]} " +
                    "p95_ms=${times[repeats * 95 / 100]}"
            )
        }
        benchmark("parse_merge_upsert", 100) { index ->
            val seconds = System.currentTimeMillis() / 1000
            val value = AgentResourceParser.parse(
                """{"name":"mem","timestamp":$seconds,"fields":{"available":60,"total":100}}""",
                "/data/agent"
            ).copy(memoryTime = time + index + 1)
            saveSnapshot(index.toLong() + 1, value)
        }
        for (count in listOf(50L, 500L, 1000L)) {
            benchmark("snapshot_batch_$count", 50) {
                assertEquals(count.toInt(), snapshotDao.list(context, (1L..count).toList()).size)
            }
        }
        val explain = context.fetch(
            "EXPLAIN SELECT * FROM T_AGENT_RESOURCE_SNAPSHOT WHERE AGENT_ID IN (1,2,3) AND UPDATED_TIME >= ?",
            time - 180000
        )
        println("FEATURE_BENCH explain=$explain")
    }

    @Test
    fun `multiple IPs always use exact matching even after removing blank entries`() {
        node(1)
        node(2)
        context.execute("UPDATE T_NODE SET NODE_IP = '10.0.0.10' WHERE NODE_ID=1")
        val dao = NodeDao()
        fun check(ips: String, expected: Set<Long>) {
            val ids = listOf(1L, 2L)
            val rows = dao.listNodesWithPageLimitAndSearchCondition(
                dslContext = context, projectId = project, limit = 20, offset = 0, nodeIp = ips,
                displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
                nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
                latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = null, collation = null, tagValueIds = null, nodeIds = ids,
                includeAllNodeTypes = true, defaultOrderByNodeIdDesc = true
            )
            val count = dao.countForAuthWithSearchCondition(
                dslContext = context, projectId = project, nodeIp = ips,
                displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
                nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
                latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = null, collation = null, tagValueIds = null, nodeIds = ids, includeAllNodeTypes = true
            )
            assertEquals(expected, rows.map { it.nodeId }.toSet(), ips)
            assertEquals(expected.size, count, ips)
        }
        assertAll(
            { check("10.0.0.1", setOf(1L)) },
            { check(", ,", emptySet()) },
            { check("10.0.0.1,", emptySet()) },
            { check(" , 10.0.0.10, ", setOf(1L)) },
            { check("127.0.0.1, 10.0.0.10,127.0.0.1", setOf(1L, 2L)) }
        )
    }

    @Test
    fun `parallel filters require the same active agent for pages and counts`() {
        val dao = NodeDao()
        val ids = (1L..4L).toList()
        ids.forEach { node(it) }
        fun addAgent(id: Long, nodeId: Long, normal: Int?, docker: Int, status: AgentStatus = AgentStatus.IMPORT_OK) {
            agent(id)
            context.execute(
                """UPDATE T_ENVIRONMENT_THIRDPARTY_AGENT
                    SET NODE_ID=?, PARALLEL_TASK_COUNT=?, DOCKER_PARALLEL_TASK_COUNT=?, STATUS=? WHERE ID=?""",
                nodeId, normal, docker, status.status, id
            )
        }
        addAgent(1L, 1L, 4, 2)
        addAgent(2L, 1L, 8, 6)
        addAgent(3L, 2L, 4, 6)
        addAgent(4L, 3L, null, 0)
        addAgent(5L, 4L, 4, 6, AgentStatus.DELETE)

        fun page(normal: String?, docker: String?, candidates: List<Long>? = null) =
            dao.listNodesWithPageLimitAndSearchCondition(
                dslContext = context, projectId = project, limit = 20, offset = 0,
                nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
                nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
                latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = null, collation = null, tagValueIds = null, nodeIds = candidates,
                parallelTaskCount = normal, dockerParallelTaskCount = docker
            ).map { it.nodeId }

        assertEquals(listOf(2L), page("4", "6"))
        assertEquals(listOf(2L), page("4", "6", ids))
        assertEquals(listOf(3L), page(" default ", "0"))
        assertEquals(listOf(3L), page(null, "0", ids))
        assertTrue(page("-1", "6").isEmpty())
        assertTrue(page("4", "invalid", ids).isEmpty())
        assertEquals(
            1,
            dao.countForAuthWithSearchCondition(
                dslContext = context, projectId = project,
                nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
                nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
                latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = null, collation = null, tagValueIds = null, nodeIds = ids,
                parallelTaskCount = "4", dockerParallelTaskCount = "6"
            )
        )
    }

    @Test
    fun `node spec table supports SQL filter nulls-last sort tag exists and online busy helpers`() {
        val nodeDao = NodeDao()
        val specDao = NodeSpecDao()

        // 1: THIRDPARTY NORMAL 16核 16.0 GB；2: THIRDPARTY ABNORMAL 8核 16.5 GB
        // 3: THIRDPARTY NORMAL 无规格；4: CMDB NORMAL 无规格
        node(1L, type = "THIRDPARTY")
        context.execute(
            """INSERT INTO T_NODE (NODE_ID,PROJECT_ID,NODE_IP,NODE_NAME,NODE_STATUS,NODE_TYPE,CREATED_USER,OS_NAME)
                VALUES (2,?,'127.0.0.2','n2','ABNORMAL','THIRDPARTY','test','LINUX')""".trimIndent(),
            project
        )
        node(3L, type = "THIRDPARTY")
        node(4L, type = "CMDB")

        // 局部 upsert：先写 CPU，再只写内存，验证 COALESCE 保留 CPU
        specDao.upsert(context, project, 1L, 101L, NodeHostSpec.fromRaw(16, null)!!)
        specDao.upsert(context, project, 1L, 101L, NodeHostSpec.fromRaw(null, 16.0 * 1024 * 1024 * 1024)!!)
        val rec1 = specDao.listByNodeIds(context, project, listOf(1L))[1L]!!
        assertEquals(16, rec1.ncpus)
        assertEquals("16.0 GB", rec1.memTotalDisplay)
        assertEquals("16.0", rec1.memTotalNum.toPlainString())

        specDao.upsert(context, project, 2L, 102L, NodeHostSpec.fromRaw(8, 16.5 * 1024 * 1024 * 1024)!!)

        // 同一节点命中两个标签只返回一次，节点 2 在其他项目的标签不应命中。
        context.execute(
            """INSERT INTO T_NODE_TAGS (PROJECT_ID,NODE_ID,TAG_KEY_ID,TAG_VALUE_ID)
                VALUES (?,1,10,100),(?,1,10,101),('other-project',2,10,100)""",
            project, project
        )
        val byTags = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = null, collation = null, tagValueIds = setOf(100L, 101L)
        )
        assertEquals(listOf(1L), byTags.map { it.nodeId })
        assertEquals(
            1,
            nodeDao.countForAuthWithSearchCondition(
                dslContext = context, projectId = project,
                nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
                nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
                latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
                sortType = null, collation = null, tagValueIds = setOf(100L, 101L)
            )
        )

        // 内存精确搜 "16" 命中 16.0 GB，不命中 16.5 GB；搜 "16.49" 按 HALF_UP 舍入到 16.5 命中 node 2
        val mem16 = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = null, collation = null, tagValueIds = null, memTotal = "16"
        )
        assertEquals(listOf(1L), mem16.map { it.nodeId })

        val mem1649 = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = null, collation = null, tagValueIds = null, memTotal = "16.49"
        )
        assertEquals(listOf(2L), mem1649.map { it.nodeId })

        // 按 ncpus ASC / DESC 排序及跨有值/无值段分页，无值节点（3、4）始终排在最后
        val ascIds = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_NCPUS, collation = "ASC", tagValueIds = null
        ).map { it.nodeId }
        assertEquals(listOf(2L, 1L), ascIds.take(2))
        assertEquals(setOf(3L, 4L), ascIds.drop(2).toSet())

        val descIds = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_NCPUS, collation = "DESC", tagValueIds = null
        ).map { it.nodeId }
        assertEquals(listOf(1L, 2L), descIds.take(2))
        assertEquals(setOf(3L, 4L), descIds.drop(2).toSet())

        // 逐页按 limit=2 翻页（第 1 页全有值，第 2 页全无值；以及 offset=1 跨越边界）
        val page1 = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 2, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_NCPUS, collation = "DESC", tagValueIds = null
        ).map { it.nodeId }
        val page2 = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 2, offset = 2,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_NCPUS, collation = "DESC", tagValueIds = null
        ).map { it.nodeId }
        val crossBoundary = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 2, offset = 1,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_NCPUS, collation = "DESC", tagValueIds = null
        ).map { it.nodeId }
        assertEquals(listOf(1L, 2L), page1)
        assertEquals(setOf(3L, 4L), page2.toSet())
        assertEquals(2L, crossBoundary[0])
        assertTrue(crossBoundary[1] in setOf(3L, 4L))

        // 写入并发占用：node 1 (NORMAL) busy=1, node 2 (ABNORMAL) 历史 busy=99, node 3 (NORMAL) busy=5
        // 验证 upsertBusyTaskCounts 保留静态规格、重复写同值时不刷新 UPDATED_TIME（InnoDB no-op）、值变更时正常更新，
        // 且按 busyTaskSize 排序时离线 node 2 即使有历史占用也排在末尾
        specDao.upsertBusyTaskCounts(context, project, 1L, 101L, busyTaskSize = 1, dockerBusyTaskSize = 0)
        context.execute(
            "UPDATE T_NODE_SPEC SET UPDATED_TIME = '2020-01-01 00:00:00' WHERE PROJECT_ID = ? AND NODE_ID = 1",
            project
        )
        val oldTime = specDao.listByNodeIds(context, project, listOf(1L))[1L]!!.updatedTime
        val noopAffected = specDao.upsertBusyTaskCounts(
            context, project, 1L, 101L, busyTaskSize = 1, dockerBusyTaskSize = 0
        )
        // MySQL JDBC 默认 CLIENT_FOUND_ROWS 下，no-op 返回 1（实际变更返回 2），且 UPDATED_TIME 保持不变
        assertTrue(noopAffected < 2)
        assertEquals(oldTime, specDao.listByNodeIds(context, project, listOf(1L))[1L]!!.updatedTime)
        val changedAffected = specDao.upsertBusyTaskCounts(
            context, project, 1L, 101L, busyTaskSize = 2, dockerBusyTaskSize = 0
        )
        assertEquals(2, changedAffected)
        val updatedRec1 = specDao.listByNodeIds(context, project, listOf(1L))[1L]!!
        assertEquals(2, updatedRec1.busyTaskSize)
        assertTrue(updatedRec1.updatedTime.isAfter(oldTime))
        specDao.upsertBusyTaskCounts(context, project, 1L, 101L, busyTaskSize = 1, dockerBusyTaskSize = 0)
        specDao.upsertBusyTaskCounts(context, project, 2L, 102L, busyTaskSize = 99, dockerBusyTaskSize = 99)
        specDao.upsertBusyTaskCounts(context, project, 3L, 103L, busyTaskSize = 5, dockerBusyTaskSize = 2)
        assertEquals(16, specDao.listByNodeIds(context, project, listOf(1L))[1L]?.ncpus)
        assertEquals(1, specDao.listByNodeIds(context, project, listOf(1L))[1L]?.busyTaskSize)

        val busyDesc = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_BUSY_TASK_SIZE, collation = "DESC", tagValueIds = null
        ).map { it.nodeId }
        assertEquals(listOf(3L, 1L), busyDesc.take(2))
        assertEquals(setOf(2L, 4L), busyDesc.drop(2).toSet())

        val busyAsc = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_BUSY_TASK_SIZE, collation = "ASC", tagValueIds = null
        ).map { it.nodeId }
        assertEquals(listOf(1L, 3L), busyAsc.take(2))
        assertEquals(setOf(2L, 4L), busyAsc.drop(2).toSet())

        // 组合场景：按 ncpus=8 过滤（仅命中离线 node 2）+ 按 busyTaskSize 排序，离线 node 2 仍能从无值段完整返回
        val filteredOfflineBusy = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_BUSY_TASK_SIZE, collation = "DESC", tagValueIds = null,
            ncpus = 8
        ).map { it.nodeId }
        assertEquals(listOf(2L), filteredOfflineBusy)

        // 环境节点查询（includeAllNodeTypes=true, defaultOrderByNodeIdDesc=true）：同时涵盖 CREATE / THIRDPARTY / CMDB
        node(5L, type = "CREATE")
        specDao.upsert(context, project, 5L, 105L, NodeHostSpec.fromRaw(32, 32.0 * 1024 * 1024 * 1024)!!)
        specDao.upsertBusyTaskCounts(context, project, 5L, 105L, busyTaskSize = 3, dockerBusyTaskSize = 1)
        val envDefaultOrder = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = null, collation = null, tagValueIds = null,
            nodeIds = listOf(1L, 2L, 3L, 4L, 5L),
            includeAllNodeTypes = true, defaultOrderByNodeIdDesc = true
        ).map { it.nodeId }
        assertEquals(listOf(5L, 4L, 3L, 2L, 1L), envDefaultOrder)
        val envBusyDesc = nodeDao.listNodesWithPageLimitAndSearchCondition(
            dslContext = context, projectId = project, limit = 20, offset = 0,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = NodeAgentRuntimeService.SORT_BUSY_TASK_SIZE, collation = "DESC", tagValueIds = null,
            nodeIds = listOf(1L, 2L, 3L, 4L, 5L),
            includeAllNodeTypes = true, defaultOrderByNodeIdDesc = true
        ).map { it.nodeId }
        assertEquals(listOf(3L, 5L, 1L, 4L, 2L), envBusyDesc)
        val envCount = nodeDao.countForAuthWithSearchCondition(
            dslContext = context, projectId = project,
            nodeIp = null, displayName = null, createdUser = null, lastModifiedUser = null, keywords = null,
            nodeType = null, nodeStatus = null, agentVersion = null, osName = null,
            latestBuildPipelineId = null, latestBuildTimeStart = null, latestBuildTimeEnd = null,
            sortType = null, collation = null, tagValueIds = null,
            nodeIds = listOf(1L, 2L, 3L, 4L, 5L),
            includeAllNodeTypes = true
        )
        assertEquals(5, envCount)
    }
}
