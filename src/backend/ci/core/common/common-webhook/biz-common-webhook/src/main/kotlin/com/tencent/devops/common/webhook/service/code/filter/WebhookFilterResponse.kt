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

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.api.util.JsonUtil

/**
 * webhook过滤器返回结果
 */
data class WebhookFilterResponse(
    val params: MutableMap<String, String> = mutableMapOf(),
    // 过滤失败原因
    var failedReason: String? = null
) {
    fun addParam(key: String, value: String) {
        params[key] = value
    }

    /**
     * 设置过滤失败原因,沿用调用方传入的国际化code,参数统一使用过滤时确定的值
     */
    fun failed(reason: String, vararg reasonParams: String) {
        failedReason = if (reason.isBlank()) {
            reason
        } else {
            runCatching {
                I18Variable(
                    code = JsonUtil.to(reason, I18Variable::class.java).code,
                    params = reasonParams.toList()
                ).toJsonStr()
            }.getOrDefault(reason)
        }
    }

    companion object {
        fun joinParam(values: Collection<String>) = values.joinToString(", ")
    }
}
