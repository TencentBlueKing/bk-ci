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

package com.tencent.devops.log.util

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

object IndexNameUtils {

    fun getIndexName(): String {
        val formatter = DateTimeFormatter.ofPattern(LOG_INDEX_DATE_FORMAT)
        return LOG_INDEX_PREFIX + formatter.format(LocalDateTime.now())
    }

    fun getNextIndexName(): String {
        val formatter = DateTimeFormatter.ofPattern(LOG_INDEX_DATE_FORMAT)
        return LOG_INDEX_PREFIX + formatter.format(LocalDateTime.now().plusDays(1))
    }

    fun isValidDate(date: String?): Boolean {
        if (date.isNullOrBlank()) return false
        return DATE_REGEX.matches(date.trim())
    }

    /**
     * 按日期开关判断目标索引是否应启用 routing = buildId。
     * 仅当 [routingStartDate] 为合法 yyyy-MM-dd 且 [indexName] 为标准 log-yyyy-MM-dd，
     * 并且索引日期 >= [routingStartDate] 时返回 true，确保历史索引与非标准索引保持原行为。
     */
    fun shouldUseRouting(indexName: String?, routingStartDate: String?): Boolean {
        val start = routingStartDate?.trim()
        val idx = indexName?.trim()
        if (start.isNullOrBlank() || idx.isNullOrBlank()) return false
        if (!DATE_REGEX.matches(start)) return false
        if (!idx.startsWith(LOG_INDEX_PREFIX)) return false
        val indexDate = idx.removePrefix(LOG_INDEX_PREFIX)
        if (!DATE_REGEX.matches(indexDate)) return false
        return indexDate >= start
    }

    const val LOG_INDEX_PREFIX = "log-"
    private const val LOG_INDEX_DATE_FORMAT = "yyyy-MM-dd"
    private val DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
}
