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
import com.tencent.devops.common.webhook.pojo.code.WebHookParams
import com.tencent.devops.common.webhook.service.code.pojo.WebhookMatchResult
import com.tencent.devops.scm.api.pojo.webhook.Webhook

/**
 * scm webhook事件处理器
 *
 * 每个实现负责一类webhook事件：先 [support] 判定是否受理，
 * 再分别提供事件描述、事件主体、匹配评估和事件输出。
 */
interface ScmHookHandler {

    /**
     * 支持的webhook类型
     */
    fun support(webhook: Webhook): Boolean

    fun getEventDesc(webhook: Webhook): I18Variable

    /**
     * 事件主体, 与事件描述中展示的ID保持一致
     */
    fun getEventSubject(webhook: Webhook): String?

    /**
     * 评估webhook事件是否触发
     * @param eventId 触发事件ID, 第三方过滤器读取事件的原始请求体
     */
    fun evaluate(
        projectId: String,
        pipelineId: String,
        webHookParams: WebHookParams,
        webhook: Webhook,
        eventId: Long? = null
    ): WebhookMatchResult

    /**
     * 带运行时上下文的评估；默认转发到原接口，只有需要的 handler 才覆写。
     */
    fun evaluate(
        projectId: String,
        pipelineId: String,
        webHookParams: WebHookParams,
        webhook: Webhook,
        eventId: Long?,
        context: ScmHookMatchContext
    ): WebhookMatchResult = evaluate(projectId, pipelineId, webHookParams, webhook, eventId)

    /**
     * 事件输出变量, 不包含提供者扩展的变量[Webhook.extras]
     */
    fun outputs(webhook: Webhook): Map<String, Any>
}
