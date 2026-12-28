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

package com.tencent.devops.worker.common.task.script

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScriptTaskErrorMsgTest {

    @Test
    fun buildScriptFailErrorMsgPreservesClosingAnchorTagUnderMaxLength() {
        val header = "Script command execution failed with exit code(1) \nError message tracking:\n"
        val repeatedBody = (1..200).joinToString("\n") { "w: warning line number $it with some compiler output" }
        val tailMarker = "\nBUILD FAILED in 3m 2s\n"
        val cause = header + repeatedBody + tailMarker
        val failTip = "\u001b[1;31m这个问题也许可以从" +
            "<a target=\"_blank\" href=\"https://example.com/faq\">BASH_FAQ</a>" +
            "中找到答案\u001b[m\n" +
            "========问题排查Tips========\n1. 根据错误日志排查"

        val result = ScriptTask.buildScriptFailErrorMsg(cause, failTip, maxLength = 4000)

        assertTrue(result.length <= 4000, "result length ${result.length} should not exceed 4000")
        assertTrue(result.startsWith(header))
        assertTrue(result.contains("BUILD FAILED in 3m 2s"))
        assertTrue(result.endsWith(failTip), "tail FAQ anchor and tips must remain intact")
    }

    @Test
    fun buildScriptFailErrorMsgDoesNotTruncateShortMessage() {
        val cause = "Script command execution failed with exit code(1) \nError message tracking:\nboom\n"
        val failTip = "check <a href=\"https://example.com/faq\">BASH_FAQ</a>"
        assertEquals(cause + failTip, ScriptTask.buildScriptFailErrorMsg(cause, failTip, maxLength = 4000))
    }

    @Test
    fun buildScriptFailErrorMsgHandlesLongCauseWithoutTrackingHeader() {
        val cause = "E".repeat(4500)
        val failTip = "<a href=\"https://example.com/faq\">BASH_FAQ</a>"
        val result = ScriptTask.buildScriptFailErrorMsg(cause, failTip, maxLength = 4000)
        assertEquals(4000, result.length)
        assertTrue(result.endsWith(failTip))
    }
}
