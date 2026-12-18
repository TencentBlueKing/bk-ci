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

package com.tencent.devops.log.configuration

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/**
 * ES 日志可见性收敛窗口配置。
 *
 * 当构建或插件刚收到 finished=true 信号时，最近写入的日志可能仍处于 ES
 * refresh_interval（通常 3s）或副本同步不可见窗口内。
 * 在收敛窗口内对外保持 finished=false，引导前端继续轮询拉取尾部日志，
 * 避免提前收到 finished=true 停拉导致尾部日志缺失。
 */
@Component
class LogVisibilityProperties {

    @Value("\${log.storage.type:elasticsearch}")
    var storageType: String = "elasticsearch"

    /**
     * 最近一次写入或完成信号之后需要等待的 ES 可见性收敛窗口（毫秒）。
     * <= 0 表示关闭收敛延迟。
     */
    @Value("\${log.visibility.esSettleWindowMs:5000}")
    var esSettleWindowMs: Long = 5000L

    /**
     * 从首次收到 finished=true 起算的最大延长上限（毫秒），
     * 防止同构建其他并行 Job 持续写日志导致已结束插件长时间不收敛。
     */
    @Value("\${log.visibility.esSettleMaxExtendMs:15000}")
    var esSettleMaxExtendMs: Long = 15000L

    /**
     * 单节点记录构建最近写入时间的本地节流间隔（毫秒），降低高吞吐场景 Redis 写压力。
     */
    @Value("\${log.visibility.lastWriteThrottleMs:500}")
    var lastWriteThrottleMs: Long = 500L

    /**
     * Redis 临时状态键的过期时间（秒），历史构建无对应 key，查询零延迟。
     */
    @Value("\${log.visibility.keyTtlSeconds:60}")
    var keyTtlSeconds: Long = 60L
}
