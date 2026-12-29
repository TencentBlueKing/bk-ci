package com.tencent.devops.worker.common.logger

import java.io.FileNotFoundException
import java.io.IOException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LocalLogFailureTrackerTest {

    @Test
    fun firstFailureLogsOnceAndSubsequentFailuresOnlyCount() {
        val tracker = LocalLogFailureTracker()
        val key = "e-1:1"
        val path = "/tmp/build/e-1/1.log"

        assertFalse(tracker.isFailed(key))
        assertFalse(tracker.recordSuppressed(key))

        assertTrue(tracker.recordFailure(key, "e-1", path, FileNotFoundException("No such file")))
        assertTrue(tracker.isFailed(key))
        assertFalse(tracker.recordFailure(key, "e-1", path, IOException("Stream closed")))
        assertTrue(tracker.recordSuppressed(key))
        assertTrue(tracker.recordSuppressed(key))

        val summary = tracker.consumeSummary(key)
        assertNotNull(summary)
        assertEquals("e-1", summary!!.taskId)
        assertEquals(path, summary.filePath)
        assertEquals(4L, summary.failureCount)
        assertEquals("FileNotFoundException: No such file", summary.firstErrorSummary)

        assertFalse(tracker.isFailed(key))
        assertNull(tracker.consumeSummary(key))
    }

    @Test
    fun tracksTasksIndependentlyAndDrainsRemainingSummaries() {
        val tracker = LocalLogFailureTracker()
        assertTrue(tracker.recordFailure("e-1:1", "e-1", "/tmp/e-1.log", IOException("disk full")))
        assertTrue(tracker.recordFailure("e-2:1", "e-2", "/tmp/e-2.log", FileNotFoundException()))
        assertTrue(tracker.recordSuppressed("e-2:1"))

        val first = tracker.consumeSummary("e-1:1")
        assertNotNull(first)
        assertEquals(1L, first!!.failureCount)
        assertEquals("IOException: disk full", first.firstErrorSummary)

        val remaining = tracker.consumeAllSummaries()
        assertEquals(1, remaining.size)
        assertEquals("e-2", remaining[0].taskId)
        assertEquals(2L, remaining[0].failureCount)
        assertEquals("FileNotFoundException", remaining[0].firstErrorSummary)
        assertTrue(tracker.consumeAllSummaries().isEmpty())
    }
}
