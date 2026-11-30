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

import org.slf4j.LoggerFactory

/**
 * 面向一组用户的精确匹配过滤器。
 *
 * 「任一命中」的判定必须由单个过滤器承载：WebhookFilterChain 是短路 AND，
 * 若为每个用户各生成一个过滤器，则「任一命中即匹配」会被误变成「全部命中才匹配」。
 */
class UsersFilter(
    private val pipelineId: String,
    // 本次参与判定的用户登录名列表，保留原始顺序用于失败原因展示
    private val triggerOnUsers: List<String>,
    private val includedUsers: List<String>,
    private val excludedUsers: List<String>,
    // 包含过滤失败原因，入参为当前用户展示串
    private val includedFailedReason: (String) -> String,
    // 排除过滤失败原因，入参为命中的被排除用户
    private val excludedFailedReason: (String) -> String,
    private val filterName: String = "users"
) : WebhookFilter {

    companion object {
        private val logger = LoggerFactory.getLogger(UsersFilter::class.java)
        // 当前无用户时的展示占位，避免失败原因渲染成「当前处理人[]不匹配」
        private const val NO_USER_DISPLAY = "-"
    }

    override fun doFilter(response: WebhookFilterResponse): Boolean {
        logger.info(
            "$pipelineId|triggerOnUsers:$triggerOnUsers|includedUsers:$includedUsers" +
                "|excludedUsers:$excludedUsers|$filterName filter"
        )
        if (includedUsers.isEmpty() && excludedUsers.isEmpty()) {
            return true
        }
        val users = triggerOnUsers.toSet()
        val excludedUser = excludedUsers.firstOrNull { it in users }
        if (excludedUser != null) {
            response.failedReason = excludedFailedReason(excludedUser)
            return false
        }
        if (includedUsers.isEmpty()) {
            return true
        }
        if (includedUsers.any { it in users }) {
            return true
        }
        response.failedReason = includedFailedReason(displayUsers())
        return false
    }

    private fun displayUsers(): String {
        val display = triggerOnUsers.distinct().joinToString(",")
        return display.ifEmpty { NO_USER_DISPLAY }
    }
}
