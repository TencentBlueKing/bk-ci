package com.tencent.devops.worker.common.logger

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class LocalLogFailureSummary(
    val taskId: String,
    val filePath: String,
    val failureCount: Long,
    val firstErrorSummary: String
)

/**
 * 按插件记录本地临时日志写入失败状态：
 * - 首次失败返回 true，由调用方打印一次完整堆栈；
 * - 后续失败仅累加次数，避免临时目录被系统清理后每行日志重复刷屏堆栈；
 * - 插件结束时消费汇总，统一打印一次摘要。
 */
internal class LocalLogFailureTracker {

    private class FailureEntry(
        val taskId: String,
        val filePath: String,
        val firstErrorSummary: String
    ) {
        val count = AtomicLong(1L)
    }

    private val entries = ConcurrentHashMap<String, FailureEntry>()

    fun recordFailure(key: String, taskId: String, filePath: String, error: Throwable): Boolean {
        val existing = entries[key]
        if (existing != null) {
            existing.count.incrementAndGet()
            return false
        }
        val created = FailureEntry(
            taskId = taskId,
            filePath = filePath,
            firstErrorSummary = formatError(error)
        )
        val raced = entries.putIfAbsent(key, created)
        if (raced != null) {
            raced.count.incrementAndGet()
            return false
        }
        return true
    }

    fun recordSuppressed(key: String): Boolean {
        val entry = entries[key] ?: return false
        entry.count.incrementAndGet()
        return true
    }

    fun isFailed(key: String): Boolean = entries.containsKey(key)

    fun consumeSummary(key: String): LocalLogFailureSummary? {
        val entry = entries.remove(key) ?: return null
        return LocalLogFailureSummary(
            taskId = entry.taskId,
            filePath = entry.filePath,
            failureCount = entry.count.get(),
            firstErrorSummary = entry.firstErrorSummary
        )
    }

    fun consumeAllSummaries(): List<LocalLogFailureSummary> {
        val keys = entries.keys.toList()
        return keys.mapNotNull { consumeSummary(it) }
    }

    private fun formatError(error: Throwable): String {
        val name = error.javaClass.simpleName
        val message = error.message?.trim()
        return if (message.isNullOrEmpty()) name else "$name: $message"
    }
}
