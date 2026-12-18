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

package com.tencent.devops.process.trigger.scm.handler

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.webhook.pojo.code.BK_REPO_SOURCE_WEBHOOK
import com.tencent.devops.common.webhook.pojo.code.WebHookParams
import com.tencent.devops.common.webhook.service.code.pojo.WebhookMatchResult
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

/**
 * scm webhook事件处理器管理器：按事件分流到第一个受理的 [ScmHookHandler]。
 */
@Service
class ScmHookHandlerManager @Autowired constructor(
    private val handlers: List<ScmHookHandler>
) {

    fun getEventDesc(webhook: Webhook): I18Variable {
        return getHandler(webhook).getEventDesc(webhook)
    }

    fun getEventSubject(webhook: Webhook): String? {
        return getHandler(webhook).getEventSubject(webhook)
    }

    fun evaluate(
        projectId: String,
        pipelineId: String,
        webHookParams: WebHookParams,
        webhook: Webhook,
        eventId: Long? = null,
        context: ScmHookMatchContext = ScmHookMatchContext()
    ): WebhookMatchResult {
        return getHandler(webhook).evaluate(
            projectId = projectId,
            pipelineId = pipelineId,
            webHookParams = webHookParams,
            webhook = webhook,
            eventId = eventId,
            context = context
        )
    }

    /**
     * 先输出事件通用变量, 再用提供者扩展的变量覆盖
     */
    fun outputs(webhook: Webhook): Map<String, Any> {
        val outputs = getHandler(webhook).outputs(webhook).toMutableMap()
        outputs.putAll(webhook.extras)
        return outputs.filterKeys { it != BK_REPO_SOURCE_WEBHOOK }
    }

    private fun getHandler(webhook: Webhook): ScmHookHandler {
        return handlers.find { it.support(webhook) }
            ?: throw IllegalArgumentException("no handler for ${webhook::class.simpleName}")
    }
}
