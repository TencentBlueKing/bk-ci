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
