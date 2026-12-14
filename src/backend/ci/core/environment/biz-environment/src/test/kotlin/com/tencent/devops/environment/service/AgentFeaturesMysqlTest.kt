package com.tencent.devops.environment.service

import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.environment.dao.DockerConfigDao
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.NodeSpecDao
import com.tencent.devops.environment.dao.thirdpartyagent.AgentResourceSnapshotDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.AgentDockerConfig
import com.tencent.devops.environment.pojo.AgentResourceSnapshot
import com.tencent.devops.environment.pojo.BatchDockerConfigRequest
import com.tencent.devops.environment.pojo.DockerConfigRequest
import com.tencent.devops.environment.pojo.DockerConfigScope
import com.tencent.devops.environment.resources.UserDockerConfigResourceImpl
import com.tencent.devops.environment.service.thirdpartyagent.AgentResourceParser
import com.tencent.devops.environment.service.thirdpartyagent.AgentResourceParser.NodeHostSpec
import com.tencent.devops.model.environment.tables.TAgentResourceSnapshot.T_AGENT_RESOURCE_SNAPSHOT
import io.mockk.every
import io.mockk.mockk
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.conf.Settings
import org.jooq.impl.DSL
import org.junit.jupiter.api.AfterAll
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
        "T_ENV_DOCKER_CONFIG", "T_NODE_DOCKER_CONFIG", "T_NODE_SPEC", "T_NODE_TAGS"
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
        return DockerConfigService(tx, configDao, NodeDao(), EnvDao(), permissions, mockk())
    }

    private fun saveSnapshot(id: Long, value: AgentResourceSnapshot) {
        snapshotDao.save(context, project, id, value)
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
        assertEquals(0, configDao.cleanDeletedNodeConfigs(context))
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
        assertEquals(1, configDao.cleanDeletedNodeConfigs(context))
        assertTrue(configDao.list(context, DockerConfigScope.NODE, project, listOf(1)).isEmpty())
        assertEquals("podman", service().forAgents(project, listOf(3))[3]?.containerRuntime)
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

        // 单节点挂载 2 个标签值，验证 EXISTS 不产生重复行
        context.execute(
            "INSERT INTO T_NODE_TAGS (PROJECT_ID,NODE_ID,TAG_KEY_ID,TAG_VALUE_ID) VALUES (?,1,10,100),(?,1,10,101)",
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
