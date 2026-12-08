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

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class ListFilterTest {
    private val response = WebhookFilterResponse()

    @Test
    fun includeList() {
        var listFilter = ListContainsFilter(
            pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
            filterName = "labelFilter",
            triggerOn = setOf("bugfix"),
            included = emptyList(),
            excluded = emptyList(),
            includeFailedReason = { "" },
            excludedFailedReason = { "" }
        )
        Assertions.assertTrue(listFilter.doFilter(response))

        listFilter = ListContainsFilter(
            pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
            filterName = "labelFilter",
            triggerOn = setOf("bugfix"),
            included = listOf("bugfix", "feature"),
            excluded = emptyList(),
            includeFailedReason = { "" },
            excludedFailedReason = { "" }
        )
        Assertions.assertTrue(listFilter.doFilter(response))

        listFilter = ListContainsFilter(
            pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
            filterName = "labelFilter",
            triggerOn = setOf("hotfix"),
            included = listOf("bugfix", "feature"),
            excluded = emptyList(),
            includeFailedReason = { "" },
            excludedFailedReason = { "" }
        )
        Assertions.assertFalse(listFilter.doFilter(response))
    }

    @Test
    fun excludeList() {
        var listFilter = ListContainsFilter(
            pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
            filterName = "labelFilter",
            triggerOn = setOf("bugfix"),
            included = emptyList(),
            excluded = emptyList(),
            includeFailedReason = { "" },
            excludedFailedReason = { "" }
        )
        Assertions.assertTrue(listFilter.doFilter(response))

        listFilter = ListContainsFilter(
            pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
            filterName = "labelFilter",
            triggerOn = setOf("bugfix"),
            included = emptyList(),
            excluded = listOf("bugfix", "feature"),
            includeFailedReason = { "" },
            excludedFailedReason = { "" }
        )
        Assertions.assertFalse(listFilter.doFilter(response))

        listFilter = ListContainsFilter(
            pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
            filterName = "labelFilter",
            triggerOn = setOf("hotfix"),
            included = emptyList(),
            excluded = listOf("bugfix", "feature"),
            includeFailedReason = { "" },
            excludedFailedReason = { "" }
        )
        Assertions.assertTrue(listFilter.doFilter(response))
    }

    @Test
    fun includeAndExcludeList() {
        var listFilter = ListContainsFilter(
            pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
            filterName = "labelFilter",
            triggerOn = setOf("bugfix"),
            included = listOf("bugfix"),
            excluded = listOf("feature"),
            includeFailedReason = { "" },
            excludedFailedReason = { "" }
        )
        Assertions.assertTrue(listFilter.doFilter(response))

        listFilter = ListContainsFilter(
            pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
            filterName = "labelFilter",
            triggerOn = setOf("feature"),
            included = listOf("bugfix"),
            excluded = listOf("feature"),
            includeFailedReason = { "" },
            excludedFailedReason = { "" }
        )
        Assertions.assertFalse(listFilter.doFilter(response))

        listFilter = ListContainsFilter(
            pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
            filterName = "labelFilter",
            triggerOn = setOf("hotfix"),
            included = listOf("bugfix"),
            excluded = listOf("feature"),
            includeFailedReason = { "" },
            excludedFailedReason = { "" }
        )
        Assertions.assertFalse(listFilter.doFilter(response))
    }

    private fun exactListFilter(
        triggerOn: Set<String>,
        included: List<String> = emptyList(),
        excluded: List<String> = emptyList()
    ) = ListContainsFilter(
        pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
        filterName = "issueAssignee",
        triggerOn = triggerOn,
        included = included,
        excluded = excluded,
        includeFailedReason = { "included:$it" },
        excludedFailedReason = { "excluded:$it" },
        exactMatch = true
    )

    @Test
    fun exactMatchIsLiteralAndCaseSensitive() {
        Assertions.assertTrue(exactListFilter(setOf("alice"), included = listOf("alice")).doFilter(response))
        Assertions.assertFalse(exactListFilter(setOf("alice"), included = listOf("al*")).doFilter(response))
        Assertions.assertFalse(exactListFilter(setOf("alice"), included = listOf("Alice")).doFilter(response))
        Assertions.assertFalse(exactListFilter(setOf("alice"), included = listOf(" alice ")).doFilter(response))
    }

    @Test
    fun exactMatchAnyTriggerItemPasses() {
        Assertions.assertTrue(
            exactListFilter(setOf("alice", "bob"), included = listOf("carol", "bob")).doFilter(response)
        )
        val includeResponse = WebhookFilterResponse()
        Assertions.assertFalse(
            exactListFilter(setOf("alice", "bob"), included = listOf("carol")).doFilter(includeResponse)
        )
        Assertions.assertEquals("included:", includeResponse.failedReason)
    }

    @Test
    fun exactMatchExcludeOverridesInclude() {
        val excludeResponse = WebhookFilterResponse()
        Assertions.assertFalse(
            exactListFilter(
                triggerOn = setOf("alice", "bob"),
                included = listOf("alice"),
                excluded = listOf("bob")
            ).doFilter(excludeResponse)
        )
        Assertions.assertEquals("excluded:bob", excludeResponse.failedReason)
    }

    @Test
    fun exactMatchWithoutTriggerItems() {
        Assertions.assertFalse(exactListFilter(emptySet(), included = listOf("alice")).doFilter(response))
        Assertions.assertTrue(exactListFilter(emptySet(), excluded = listOf("alice")).doFilter(response))
    }

    @Test
    fun defaultMatchStillSupportsAntPatterns() {
        val antFilter = ListContainsFilter(
            pipelineId = "p-8a49b34bfd834adda6e8dbaad01eedea",
            filterName = "labelFilter",
            triggerOn = setOf("release/1.0"),
            included = listOf("release/*"),
            excluded = emptyList(),
            includeFailedReason = { "" },
            excludedFailedReason = { "" }
        )
        Assertions.assertTrue(antFilter.doFilter(response))
    }
}
