package com.tencent.devops.worker.common.logger

import com.tencent.devops.common.log.pojo.enums.LogStorageMode
import com.tencent.devops.common.log.pojo.message.LogMessage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LoggerUploadBatchTest {

    @Test
    fun utf8LengthCountsAsciiChineseAndEmoji() {
        assertEquals(5, LoggerUploadBatch.utf8Length("hello"))
        assertEquals(6, LoggerUploadBatch.utf8Length("你好"))
        assertEquals(4, LoggerUploadBatch.utf8Length("😀"))
    }

    @Test
    fun nextChunkEndStopsByCount() {
        val messages = messages(6, "x")
        assertEquals(2, LoggerUploadBatch.nextChunkEnd(messages, 0, maxCount = 2, maxBytes = 1024))
        assertEquals(4, LoggerUploadBatch.nextChunkEnd(messages, 2, maxCount = 2, maxBytes = 1024))
        assertEquals(6, LoggerUploadBatch.nextChunkEnd(messages, 4, maxCount = 3, maxBytes = 1024))
    }

    @Test
    fun nextChunkEndStopsByBytes() {
        val payload = "a".repeat(100)
        val perLine = LoggerUploadBatch.estimateBytes(payload)
        val messages = messages(10, payload)
        val end = LoggerUploadBatch.nextChunkEnd(messages, 0, maxCount = 500, maxBytes = perLine * 3 + 10)
        assertEquals(3, end)
    }

    @Test
    fun nextChunkEndKeepsOversizedFirstLine() {
        val huge = "b".repeat(LoggerUploadBatch.MAX_BYTES)
        val messages = listOf(log(huge), log("tail"))
        assertEquals(1, LoggerUploadBatch.nextChunkEnd(messages, 0, maxCount = 500))
    }

    @Test
    fun parseRecognizesArchivingAndArchiveFailed() {
        assertEquals(LogStorageMode.ARCHIVING, LogStorageMode.parse("ARCHIVING"))
        assertEquals(LogStorageMode.ARCHIVE_FAILED, LogStorageMode.parse("ARCHIVE_FAILED"))
        assertEquals(LogStorageMode.UPLOAD, LogStorageMode.parse("UNKNOWN"))
    }

    @Test
    fun nextChunkEndAtOrPastEnd() {
        val messages = messages(2, "ok")
        assertEquals(2, LoggerUploadBatch.nextChunkEnd(messages, 2))
        assertEquals(0, LoggerUploadBatch.nextChunkEnd(emptyList(), 0))
    }

    @Test
    fun retryBackoffGrowsExponentiallyAndCaps() {
        assertEquals(0L, LoggerUploadBatch.retryBackoffMs(0))
        assertEquals(500L, LoggerUploadBatch.retryBackoffMs(1))
        assertEquals(1_000L, LoggerUploadBatch.retryBackoffMs(2))
        assertEquals(2_000L, LoggerUploadBatch.retryBackoffMs(3))
        assertEquals(4_000L, LoggerUploadBatch.retryBackoffMs(4))
        assertEquals(5_000L, LoggerUploadBatch.retryBackoffMs(5))
        assertEquals(5_000L, LoggerUploadBatch.retryBackoffMs(20))
    }

    @Test
    fun sanitizeArchiveFailureReasonRedactsHeadersAndTokens() {
        val raw = "upload failed: Request{method=PUT, url=https://example.com/generic/temporary/upload" +
            "?token=abc123secret, headers=[X-DEVOPS-AGENT-SECRET-KEY:super-secret, X-DEVOPS-BUILD-ID:b-1]}"
        val sanitized = LoggerUploadBatch.sanitizeArchiveFailureReason(raw)
        assertFalse(sanitized.contains("abc123secret"))
        assertFalse(sanitized.contains("super-secret"))
        assertTrue(sanitized.contains("https://example.com/generic/temporary/upload?<redacted>"))
        assertTrue(sanitized.contains("headers=[<redacted>]"))
    }

    private fun messages(count: Int, message: String): List<LogMessage> {
        return List(count) { log(message) }
    }

    private fun log(message: String) = LogMessage(message = message, timestamp = 1L)
}
