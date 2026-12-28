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

package com.tencent.devops.process.trigger.event

import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.common.event.annotation.Event
import com.tencent.devops.common.event.pojo.IEvent
import com.tencent.devops.common.stream.constants.StreamBinding
import com.tencent.devops.common.webhook.pojo.WebhookRequest
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

@Event(StreamBinding.SCM_HOOK_BUILD_REQUEST_EVENT)
@Schema(title = "scm webhook请求事件")
data class ScmWebhookRequestEvent(
    @get:Schema(title = "scm 代码库标识")
    val scmCode: String,
    @get:Schema(title = "scm hook请求体")
    val request: WebhookRequest,
    @get:Schema(title = "源代码提供者,如github,gitlab, 新hook URL带上后可跳过查scm配置")
    val providerCode: String? = null,
    @get:Schema(title = "代码库类型, 新hook URL带上后可跳过查scm配置")
    val scmType: ScmType? = null,
    @get:Schema(
        title = "事件请求时间," +
                "说明: T_PIPELINE_TRIGGER_EVENT是分区表,create_time是主键,在webhook灰度阶段,需要保证事件请求时间唯一"
    )
    val eventTime: LocalDateTime? = null
) : IEvent()
