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

package com.tencent.devops.ai.interact.config

import com.tencent.devops.ai.interact.service.AiInteractService
import com.tencent.devops.common.event.annotation.EventConsumer
import com.tencent.devops.common.event.pojo.pipeline.PipelineBuildFinishBroadCastEvent
import com.tencent.devops.common.stream.ScsConsumerBuilder
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.AutoConfigureOrder
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.scheduling.annotation.EnableScheduling

/**
 * 交互式 AI 插件通道事件消费与定时巡检配置。
 *
 * 订阅蓝盾构建结束广播：当流水线被取消或 Job 先超时结束时，
 * 立即关闭对应活跃交互会话、作废未决卡片并吊销远程 Token，零修改 process 引擎。
 */
@Configuration
@EnableScheduling
@ConditionalOnWebApplication
@AutoConfigureOrder(Ordered.LOWEST_PRECEDENCE)
class AiInteractMQConfiguration {

    @EventConsumer
    fun aiInteractBuildFinishConsumer(
        @Autowired aiInteractService: AiInteractService
    ) = ScsConsumerBuilder.build<PipelineBuildFinishBroadCastEvent> { event ->
        try {
            val closed = aiInteractService.handleBuildFinished(
                buildId = event.buildId,
                buildStatus = event.status
            )
            if (closed > 0) {
                logger.info(
                    "[AiInteractMQ] Closed {} active interact session(s) on build finish: " +
                        "buildId={}, status={}",
                    closed, event.buildId, event.status
                )
            }
        } catch (e: Exception) {
            logger.warn(
                "[AiInteractMQ] Failed to cleanup interact sessions on build finish: " +
                    "buildId={}, error={}",
                event.buildId, e.message
            )
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(AiInteractMQConfiguration::class.java)
    }
}
