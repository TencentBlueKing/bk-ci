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

package com.tencent.devops.common.webhook.service.code.filter

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UsersFilterTest {

    private fun filter(
        triggerOnUsers: List<String> = emptyList(),
        includedUsers: List<String> = emptyList(),
        excludedUsers: List<String> = emptyList(),
        includedFailedReason: (String) -> String = { "included:$it" },
        excludedFailedReason: (String) -> String = { "excluded:$it" }
    ) = UsersFilter(
        pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
        triggerOnUsers = triggerOnUsers,
        includedUsers = includedUsers,
        excludedUsers = excludedUsers,
        includedFailedReason = includedFailedReason,
        excludedFailedReason = excludedFailedReason,
        filterName = "issueAssignee"
    )

    @Test
    fun `no specs passes without writing a reason`() {
        val response = WebhookFilterResponse()

        assertTrue(filter(triggerOnUsers = listOf("alice", "bob")).doFilter(response))
        assertNull(response.failedReason)
    }

    @Test
    fun `any current user matching included users passes`() {
        val response = WebhookFilterResponse()

        assertTrue(
            filter(
                triggerOnUsers = listOf("alice", "bob"),
                includedUsers = listOf("carol", "bob")
            ).doFilter(response)
        )
        assertNull(response.failedReason)
    }

    @Test
    fun `no current user matching included users fails`() {
        val response = WebhookFilterResponse()

        assertFalse(
            filter(
                triggerOnUsers = listOf("alice", "bob"),
                includedUsers = listOf("carol")
            ).doFilter(response)
        )
        assertEquals("included:alice,bob", response.failedReason)
    }

    @Test
    fun `any current user matching excluded users fails`() {
        val response = WebhookFilterResponse()

        assertFalse(
            filter(
                triggerOnUsers = listOf("alice", "bob"),
                excludedUsers = listOf("carol", "bob")
            ).doFilter(response)
        )
        assertEquals("excluded:bob", response.failedReason)
    }

    @Test
    fun `excluded user overrides included user`() {
        val response = WebhookFilterResponse()

        assertFalse(
            filter(
                triggerOnUsers = listOf("alice", "bob"),
                includedUsers = listOf("alice"),
                excludedUsers = listOf("bob")
            ).doFilter(response)
        )
        assertEquals("excluded:bob", response.failedReason)
    }

    @Test
    fun `empty current users do not match included users`() {
        val response = WebhookFilterResponse()

        assertFalse(filter(includedUsers = listOf("alice")).doFilter(response))
        assertEquals("included:-", response.failedReason)
        assertFalse(response.failedReason.orEmpty().contains("[]"))
    }

    @Test
    fun `empty current users pass when only excluded users configured`() {
        val response = WebhookFilterResponse()

        assertTrue(filter(excludedUsers = listOf("alice")).doFilter(response))
        assertNull(response.failedReason)
    }

    @Test
    fun `duplicate current users are displayed once`() {
        val response = WebhookFilterResponse()

        assertFalse(
            filter(
                triggerOnUsers = listOf("alice", "alice", "bob"),
                includedUsers = listOf("carol")
            ).doFilter(response)
        )
        assertEquals("included:alice,bob", response.failedReason)
    }

    @Test
    fun `matching is exact and case sensitive`() {
        assertTrue(
            filter(
                triggerOnUsers = listOf("alice"),
                includedUsers = listOf("alice")
            ).doFilter(WebhookFilterResponse())
        )
        assertFalse(
            filter(
                triggerOnUsers = listOf("Alice"),
                includedUsers = listOf("alice")
            ).doFilter(WebhookFilterResponse())
        )
        assertFalse(
            filter(
                triggerOnUsers = listOf("alice"),
                includedUsers = listOf("al*")
            ).doFilter(WebhookFilterResponse())
        )
        assertFalse(
            filter(
                triggerOnUsers = listOf("alice"),
                includedUsers = listOf(" alice ")
            ).doFilter(WebhookFilterResponse())
        )
    }
}
