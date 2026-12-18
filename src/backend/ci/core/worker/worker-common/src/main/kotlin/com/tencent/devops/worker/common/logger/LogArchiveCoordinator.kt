/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of
 * the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.worker.common.logger

import com.tencent.devops.common.log.pojo.TaskBuildLogProperty
import com.tencent.devops.common.log.pojo.enums.LogStorageMode
import com.tencent.devops.common.service.utils.ZipUtil
import com.tencent.devops.worker.common.LOG_FILE_LENGTH_LIMIT
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.slf4j.LoggerFactory

/**
 * 插件级日志异步归档协调器：
 * - 单个插件结束且处于 [LogStorageMode.LOCAL] 时即提交到后台单线程队列压缩上传，无需硬等整次 Job 结束；
 * - 懒获取并复用 Job 级制品库上传 token；
 * - 归档完成后立即同步单个插件状态（ARCHIVED / ARCHIVE_FAILED）并清理已归档临时文件；
 * - Job 结束时 [finishAll] 兜底提交剩余 LOCAL 插件并等待所有异步归档收敛，幂等防重入。
 */
internal class LogArchiveCoordinator(
    private val tokenSupplier: () -> String?,
    private val uploader: (zipFile: File, destFullPath: String, token: String?) -> Unit,
    private val onArchiveFailed: (TaskBuildLogProperty, String) -> Unit,
    private val onStatusSync: (TaskBuildLogProperty) -> Unit,
    private val maxZipSizeBytes: Long = LOG_FILE_LENGTH_LIMIT.toLong(),
    private val awaitTimeoutMs: Long = DEFAULT_AWAIT_TIMEOUT_MS,
    private val executorFactory: () -> ExecutorService = {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "worker-log-archive").apply { isDaemon = true }
        }
    }
) {

    companion object {
        private val logger = LoggerFactory.getLogger(LogArchiveCoordinator::class.java)
        const val DEFAULT_AWAIT_TIMEOUT_MS = 300_000L
    }

    private val stateLock = Any()
    private val tokenLock = Any()
    private val finishLatch = CountDownLatch(1)
    private val submittedFutures = ConcurrentHashMap<String, Future<*>>()
    private val submittedProperties = ConcurrentHashMap<String, TaskBuildLogProperty>()

    @Volatile
    private var archiveExecutor: ExecutorService? = null

    @Volatile
    private var cachedToken: String? = null

    @Volatile
    private var hasCachedToken: Boolean = false

    @Volatile
    private var finished: Boolean = false

    /**
     * 若插件处于 LOCAL 状态，则在插件结束时立刻进入异步归档：
     * - 临时文件已丢失时直接标记 ARCHIVE_FAILED，不入队；
     * - 文件存在时同步切换为 ARCHIVING 并投递到后台队列。
     * 返回 true 表示已成功投递异步归档。
     */
    fun submitIfLocal(property: TaskBuildLogProperty): Boolean {
        synchronized(stateLock) {
            if (finished || property.logStorageMode != LogStorageMode.LOCAL) {
                return false
            }
            if (submittedFutures.containsKey(property.elementId)) {
                return false
            }
            if (!property.logFile.exists()) {
                logger.warn(
                    "Cancel archiving task[${property.elementId}] build log " +
                        "file(${property.logFile.absolutePath}) which not exists"
                )
                onArchiveFailed(property, "local log file does not exist")
                return false
            }
            property.logStorageMode = LogStorageMode.ARCHIVING
            submittedProperties[property.elementId] = property
            val executor = getOrCreateExecutorLocked()
            submittedFutures[property.elementId] = executor.submit {
                archiveSingleTask(property)
            }
            return true
        }
    }

    /**
     * Job 结束时调用：补提交剩余未入队的 LOCAL 插件（例如 stop() 排空失败才降级的任务），
     * 并等待全部异步归档任务完成或超时。多次调用安全幂等。
     */
    fun finishAll(allProperties: Collection<TaskBuildLogProperty>) {
        val shouldRun = synchronized(stateLock) {
            if (finished) {
                false
            } else {
                allProperties.forEach { property ->
                    if (property.logStorageMode == LogStorageMode.LOCAL &&
                        !submittedFutures.containsKey(property.elementId)
                    ) {
                        if (!property.logFile.exists()) {
                            logger.warn(
                                "Cancel archiving task[${property.elementId}] build log " +
                                    "file(${property.logFile.absolutePath}) which not exists"
                            )
                            onArchiveFailed(property, "local log file does not exist")
                            syncStatusSafely(property)
                        } else {
                            property.logStorageMode = LogStorageMode.ARCHIVING
                            submittedProperties[property.elementId] = property
                            val executor = getOrCreateExecutorLocked()
                            submittedFutures[property.elementId] = executor.submit {
                                archiveSingleTask(property)
                            }
                        }
                    }
                }
                finished = true
                true
            }
        }
        if (!shouldRun) {
            try {
                finishLatch.await(awaitTimeoutMs, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            return
        }

        try {
            awaitAllSubmitted()
            shutdownExecutor()
        } finally {
            finishLatch.countDown()
        }
    }

    private fun getOrCreateExecutorLocked(): ExecutorService {
        return archiveExecutor ?: executorFactory().also { archiveExecutor = it }
    }

    private fun archiveSingleTask(property: TaskBuildLogProperty) {
        val elementId = property.elementId
        var zipLog: File? = null
        try {
            if (!property.logFile.exists()) {
                logger.warn(
                    "Cancel archiving task[$elementId] build log " +
                        "file(${property.logFile.absolutePath}) which not exists"
                )
                onArchiveFailed(property, "local log file does not exist")
                syncStatusSafely(property)
                return
            }

            zipLog = ZipUtil.zipDir(property.logFile, property.logFile.absolutePath + ".zip")
            val zipLength = zipLog.length()
            if (zipLength > maxZipSizeBytes) {
                logger.warn(
                    "Cancel archiving task[$elementId] build log " +
                        "file(${property.logFile.absolutePath}), length(${property.logFile.length()})"
                )
                deleteQuietly(zipLog)
                onArchiveFailed(property, "zip size $zipLength exceeds $maxZipSizeBytes")
                syncStatusSafely(property)
                return
            }

            val destFullPath = property.childZipPath
            if (destFullPath.isNullOrBlank()) {
                deleteQuietly(zipLog)
                onArchiveFailed(property, "missing archive target path")
                syncStatusSafely(property)
                return
            }

            val token = getOrFetchToken()
            logger.info("Archive task[$elementId] build log file(${property.logFile.absolutePath})")
            uploader(zipLog, destFullPath, token)
            property.logStorageMode = LogStorageMode.ARCHIVED
            syncStatusSafely(property)
            deleteQuietly(zipLog)
            deleteQuietly(property.logFile)
        } catch (ignored: Throwable) {
            logger.error("archiveLogFile| task[$elementId] failed", ignored)
            deleteQuietly(zipLog)
            onArchiveFailed(property, ignored.message ?: ignored.javaClass.simpleName)
            syncStatusSafely(property)
        }
    }

    private fun getOrFetchToken(): String? {
        if (hasCachedToken) {
            return cachedToken
        }
        synchronized(tokenLock) {
            if (!hasCachedToken) {
                cachedToken = tokenSupplier()
                hasCachedToken = true
            }
            return cachedToken
        }
    }

    private fun awaitAllSubmitted() {
        val deadline = System.currentTimeMillis() + awaitTimeoutMs
        submittedFutures.forEach { (elementId, future) ->
            val remainingMs = (deadline - System.currentTimeMillis()).coerceAtLeast(0L)
            try {
                future.get(remainingMs, TimeUnit.MILLISECONDS)
            } catch (timeout: TimeoutException) {
                logger.warn("Archive task[$elementId] timed out after ${awaitTimeoutMs}ms", timeout)
                future.cancel(true)
                markPendingTaskFailed(elementId, "archive timed out")
            } catch (interrupted: InterruptedException) {
                logger.warn("Waiting for archive task[$elementId] interrupted", interrupted)
                Thread.currentThread().interrupt()
                future.cancel(true)
                markPendingTaskFailed(elementId, "archive interrupted")
            } catch (ignored: Exception) {
                logger.warn("Archive task[$elementId] terminated with error", ignored)
                markPendingTaskFailed(elementId, ignored.message ?: ignored.javaClass.simpleName)
            }
        }
    }

    private fun markPendingTaskFailed(elementId: String, reason: String) {
        val property = submittedProperties[elementId] ?: return
        if (property.logStorageMode == LogStorageMode.LOCAL ||
            property.logStorageMode == LogStorageMode.ARCHIVING
        ) {
            onArchiveFailed(property, reason)
            syncStatusSafely(property)
        }
    }

    private fun syncStatusSafely(property: TaskBuildLogProperty) {
        try {
            onStatusSync(property)
        } catch (ignored: Exception) {
            logger.warn(
                "Fail to sync log mode[${property.logStorageMode}] for Task[${property.elementId}]",
                ignored
            )
        }
    }

    private fun shutdownExecutor() {
        val executor = synchronized(stateLock) {
            val current = archiveExecutor
            archiveExecutor = null
            current
        }
        executor?.shutdownNow()
    }

    private fun deleteQuietly(file: File?) {
        if (file == null || !file.exists()) {
            return
        }
        try {
            file.delete()
        } catch (_: Exception) {
            // ignore temp file cleanup error
        }
    }
}
