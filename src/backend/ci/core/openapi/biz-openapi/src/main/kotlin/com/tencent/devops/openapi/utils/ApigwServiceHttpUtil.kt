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

package com.tencent.devops.openapi.utils

import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_JWT_TOKEN
import com.tencent.devops.common.api.auth.AUTH_HEADER_GATEWAY_TAG
import com.tencent.devops.common.api.util.OkhttpUtils
import com.tencent.devops.common.security.jwt.JwtManager
import com.tencent.devops.common.service.BkTag
import com.tencent.devops.common.service.trace.TraceTag
import com.tencent.devops.common.service.utils.SpringContextUtil
import okhttp3.Response
import org.slf4j.MDC
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

object ApigwServiceHttpUtil {

    fun doGetFromService(
        url: String,
        headers: MutableMap<String, String> = mutableMapOf()
    ): Response {
        fillServiceHeaders(headers)
        return OkhttpUtils.doGet(url, headers)
    }

    fun doLongGetFromService(
        url: String,
        headers: MutableMap<String, String> = mutableMapOf()
    ): Response {
        fillServiceHeaders(headers)
        return OkhttpUtils.doLongGet(url, headers)
    }

    private fun fillServiceHeaders(headers: MutableMap<String, String>) {
        val jwtManager = runCatching { SpringContextUtil.getBean(JwtManager::class.java) }.getOrNull()
        if (jwtManager != null && jwtManager.isSendEnable() && !headers.containsKey(AUTH_HEADER_DEVOPS_JWT_TOKEN)) {
            val jwtToken = jwtManager.getToken() ?: ""
            headers[AUTH_HEADER_DEVOPS_JWT_TOKEN] = jwtToken
        }
        if (!headers.containsKey(TraceTag.X_DEVOPS_RID)) {
            headers[TraceTag.X_DEVOPS_RID] =
                MDC.get(TraceTag.BIZID)?.ifBlank { TraceTag.buildBiz() } ?: TraceTag.buildBiz()
        }
        if (!headers.containsKey(AUTH_HEADER_GATEWAY_TAG)) {
            val bkTag = runCatching { SpringContextUtil.getBean(BkTag::class.java) }.getOrNull()
            val tag = bkTag?.getFinalTag()
            if (!tag.isNullOrBlank()) {
                headers[AUTH_HEADER_GATEWAY_TAG] = tag
            }
        }
        val languageHeaderName = "Accept-Language"
        if (!headers.containsKey(languageHeaderName)) {
            val attributes = RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes
            val language = attributes?.request?.getHeader(languageHeaderName)
            if (!language.isNullOrBlank()) {
                headers[languageHeaderName] = language
            }
        }
    }
}
