package com.tencent.devops.worker.common.logger

import com.tencent.devops.common.log.pojo.TaskBuildLogProperty
import com.tencent.devops.common.log.pojo.enums.LogStorageMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class LogArchiveCoordinatorTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun submitIfLocalArchivesAsyncReusesTokenAndCleansFiles() {
        val tokenCalls = AtomicInteger(0)
        val uploaded = CopyOnWriteArrayList<String>()
        val synced = CopyOnWriteArrayList<Pair<String, LogStorageMode>>()

        val coordinator = LogArchiveCoordinator(
            tokenSupplier = {
                tokenCalls.incrementAndGet()
                "token-1"
            },
            uploader = { zipLog, destPath, token ->
                assertTrue(zipLog.exists())
                assertEquals("token-1", token)
                uploaded.add(destPath)
            },
            onArchiveFailed = { property, _ ->
                property.logStorageMode = LogStorageMode.ARCHIVE_FAILED
            },
            onStatusSync = { property ->
                synced.add(property.elementId to property.logStorageMode)
            }
        )

        val prop1 = newProperty("task-1", "hello log 1\n")
        val prop2 = newProperty("task-2", "hello log 2\n")

        assertTrue(coordinator.submitIfLocal(prop1))
        assertTrue(coordinator.submitIfLocal(prop2))
        // 重复提交同一插件保持幂等
        assertFalse(coordinator.submitIfLocal(prop1))

        coordinator.finishAll(listOf(prop1, prop2))

        assertEquals(1, tokenCalls.get())
        assertEquals(LogStorageMode.ARCHIVED, prop1.logStorageMode)
        assertEquals(LogStorageMode.ARCHIVED, prop2.logStorageMode)
        assertEquals(listOf("/task-1.zip", "/task-2.zip"), uploaded)
        assertEquals(
            listOf("task-1" to LogStorageMode.ARCHIVED, "task-2" to LogStorageMode.ARCHIVED),
            synced
        )
        assertFalse(prop1.logFile.exists())
        assertFalse(File(prop1.logFile.absolutePath + ".zip").exists())
        assertFalse(prop2.logFile.exists())
        assertFalse(File(prop2.logFile.absolutePath + ".zip").exists())
    }

    @Test
    fun submitIfLocalMarksMissingFileArchiveFailedImmediately() {
        val tokenCalls = AtomicInteger(0)
        val failedReasons = CopyOnWriteArrayList<String>()
        val coordinator = LogArchiveCoordinator(
            tokenSupplier = {
                tokenCalls.incrementAndGet()
                "token"
            },
            uploader = { _, _, _ -> },
            onArchiveFailed = { property, reason ->
                property.logStorageMode = LogStorageMode.ARCHIVE_FAILED
                failedReasons.add(reason)
            },
            onStatusSync = {}
        )

        val missingFile = tempDir.resolve("missing.log").toFile()
        val prop = TaskBuildLogProperty(
            elementId = "task-missing",
            childPath = "/missing.log",
            childZipPath = "/missing.zip",
            logFile = missingFile,
            logStorageMode = LogStorageMode.LOCAL
        )

        assertFalse(coordinator.submitIfLocal(prop))
        assertEquals(LogStorageMode.ARCHIVE_FAILED, prop.logStorageMode)
        assertEquals(0, tokenCalls.get())
        assertEquals(1, failedReasons.size)
        coordinator.finishAll(listOf(prop))
    }

    @Test
    fun oversizedZipMarksArchiveFailedAndDeletesZip() {
        val failedReasons = CopyOnWriteArrayList<String>()
        val coordinator = LogArchiveCoordinator(
            tokenSupplier = { "token" },
            uploader = { _, _, _ ->
                throw AssertionError("uploader should not be called for oversized zip")
            },
            onArchiveFailed = { property, reason ->
                property.logStorageMode = LogStorageMode.ARCHIVE_FAILED
                failedReasons.add(reason)
            },
            onStatusSync = {},
            maxZipSizeBytes = 10L
        )

        val prop = newProperty("task-big", "line-content-exceeding-ten-bytes\n".repeat(5))
        assertTrue(coordinator.submitIfLocal(prop))
        coordinator.finishAll(listOf(prop))

        assertEquals(LogStorageMode.ARCHIVE_FAILED, prop.logStorageMode)
        assertEquals(1, failedReasons.size)
        assertTrue(failedReasons[0].contains("exceeds 10"))
        assertFalse(File(prop.logFile.absolutePath + ".zip").exists())
    }

    @Test
    fun failedTaskDoesNotBlockSubsequentTasksAndRetriesToken() {
        val tokenCalls = AtomicInteger(0)
        val coordinator = LogArchiveCoordinator(
            tokenSupplier = {
                val count = tokenCalls.incrementAndGet()
                if (count == 1) {
                    throw RuntimeException("temporary token error")
                }
                "token-2"
            },
            uploader = { _, destPath, _ ->
                if (destPath == "/task-fail.zip") {
                    throw RuntimeException("upload failed")
                }
            },
            onArchiveFailed = { property, _ ->
                property.logStorageMode = LogStorageMode.ARCHIVE_FAILED
            },
            onStatusSync = {}
        )

        val prop1 = newProperty("task-token-fail", "log 1")
        val prop2 = newProperty("task-fail", "log 2")
        val prop3 = newProperty("task-ok", "log 3")

        assertTrue(coordinator.submitIfLocal(prop1))
        assertTrue(coordinator.submitIfLocal(prop2))
        assertTrue(coordinator.submitIfLocal(prop3))
        coordinator.finishAll(listOf(prop1, prop2, prop3))

        assertEquals(2, tokenCalls.get())
        assertEquals(LogStorageMode.ARCHIVE_FAILED, prop1.logStorageMode)
        assertEquals(LogStorageMode.ARCHIVE_FAILED, prop2.logStorageMode)
        assertEquals(LogStorageMode.ARCHIVED, prop3.logStorageMode)
        assertFalse(prop3.logFile.exists())
    }

    @Test
    fun finishAllArchivesRemainingLocalTasksAndIsIdempotent() {
        val uploaded = CopyOnWriteArrayList<String>()
        val coordinator = LogArchiveCoordinator(
            tokenSupplier = { "token" },
            uploader = { _, destPath, _ -> uploaded.add(destPath) },
            onArchiveFailed = { property, _ ->
                property.logStorageMode = LogStorageMode.ARCHIVE_FAILED
            },
            onStatusSync = {}
        )

        val prop = newProperty("task-late", "late local log")
        // 模拟插件结束前尚未提交、在 stop() 兜底阶段才切成 LOCAL 的场景
        coordinator.finishAll(listOf(prop))
        // 二次调用（如 Heartbeat 与 Runner 并发兜底）保持幂等
        coordinator.finishAll(listOf(prop))

        assertEquals(LogStorageMode.ARCHIVED, prop.logStorageMode)
        assertEquals(listOf("/task-late.zip"), uploaded)
        assertFalse(coordinator.submitIfLocal(newProperty("task-after-finish", "ignored")))
    }

    @Test
    fun finishAllMarksTimedOutArchivingTaskAsFailed() {
        val uploadStarted = CountDownLatch(1)
        val releaseUpload = CountDownLatch(1)
        val coordinator = LogArchiveCoordinator(
            tokenSupplier = { "token" },
            uploader = { _, _, _ ->
                uploadStarted.countDown()
                releaseUpload.await(5, TimeUnit.SECONDS)
            },
            onArchiveFailed = { property, _ ->
                property.logStorageMode = LogStorageMode.ARCHIVE_FAILED
            },
            onStatusSync = {},
            awaitTimeoutMs = 150L
        )

        val prop = newProperty("task-slow", "slow log")
        assertTrue(coordinator.submitIfLocal(prop))
        assertTrue(uploadStarted.await(2, TimeUnit.SECONDS))

        coordinator.finishAll(listOf(prop))
        releaseUpload.countDown()

        assertEquals(LogStorageMode.ARCHIVE_FAILED, prop.logStorageMode)
    }

    private fun newProperty(elementId: String, content: String): TaskBuildLogProperty {
        val file = tempDir.resolve("$elementId.log").toFile()
        file.writeText(content)
        return TaskBuildLogProperty(
            elementId = elementId,
            childPath = "/$elementId.log",
            childZipPath = "/$elementId.zip",
            logFile = file,
            logStorageMode = LogStorageMode.LOCAL
        )
    }
}
