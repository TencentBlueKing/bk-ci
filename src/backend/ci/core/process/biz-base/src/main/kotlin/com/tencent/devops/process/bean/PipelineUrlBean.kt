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

package com.tencent.devops.process.bean

import com.tencent.devops.common.pipeline.enums.ChannelCode
import java.util.concurrent.TimeUnit

interface PipelineUrlBean {

    companion object {
        const val DEFAULT_SHORT_URL_DAYS = 15
        val DEFAULT_SHORT_URL_TTL = TimeUnit.DAYS.toSeconds(DEFAULT_SHORT_URL_DAYS.toLong()).toInt()
    }

    /**
     * 生成构建详情访问链接
     * @param ttl 短链有效期（秒），默认 15 天。
     */
    @Suppress("LongParameterList")
    fun genBuildDetailUrl(
        projectCode: String,
        pipelineId: String,
        buildId: String,
        position: String?,
        stageId: String?,
        needShortUrl: Boolean = true,
        channelCode: ChannelCode? = null,
        ttl: Int = DEFAULT_SHORT_URL_TTL
    ): String

    /**
     * 生成手机侧的构建详情访问链接
     */
    fun genAppBuildDetailUrl(
        projectCode: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode? = null
    ): String

    /**
     * 生成构建stage审核/人工审核快捷访问链接
     */
    @Suppress("LongParameterList")
    fun genBuildReviewUrl(
        projectCode: String,
        pipelineId: String,
        buildId: String,
        stageSeq: Int?,
        taskId: String?,
        needShortUrl: Boolean = true,
        channelCode: ChannelCode? = null
    ): String
}
