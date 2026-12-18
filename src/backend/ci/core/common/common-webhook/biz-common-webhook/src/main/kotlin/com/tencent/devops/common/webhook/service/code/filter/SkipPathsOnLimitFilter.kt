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
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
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

import com.tencent.devops.common.webhook.pojo.code.MATCH_PATHS
import com.tencent.devops.scm.pojo.PushLineThresholdStatus
import org.slf4j.LoggerFactory

/**
 * 路径过滤器的包装：原路径规则通过，或者开启开关且按事件类型确认变更行数达到阈值时通过路径这一项。
 *
 * 只有原路径不通过才会惰性查询行数；豁免时不产生虚构的命中路径，也不改变其他过滤条件。
 */
class SkipPathsOnLimitFilter(
    private val delegate: WebhookFilter,
    private val enabled: Boolean,
    private val statusProvider: () -> PushLineThresholdStatus
) : WebhookFilter {

    override fun doFilter(response: WebhookFilterResponse): Boolean {
        val pathMatched = delegate.doFilter(response)
        if (!shouldBypass(enabled, pathMatched, statusProvider)) {
            return pathMatched
        }
        clearPathResult(response)
        return true
    }

    companion object {
        private val logger = LoggerFactory.getLogger(SkipPathsOnLimitFilter::class.java)

        fun shouldBypass(
            enabled: Boolean,
            delegateMatched: Boolean,
            statusProvider: () -> PushLineThresholdStatus
        ): Boolean {
            if (!enabled || delegateMatched) {
                return false
            }
            return try {
                statusProvider() == PushLineThresholdStatus.REACHED
            } catch (ignore: Exception) {
                logger.warn("fail to check skip paths on limit", ignore)
                false
            }
        }

        fun clearPathResult(response: WebhookFilterResponse) {
            response.failedReason = null
            response.params.remove(MATCH_PATHS)
        }
    }
}
