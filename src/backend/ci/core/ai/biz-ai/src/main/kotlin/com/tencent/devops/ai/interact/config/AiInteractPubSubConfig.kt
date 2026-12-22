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

import com.tencent.devops.ai.interact.service.AiInteractStreamHub
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.redis.connection.Message
import org.springframework.data.redis.connection.MessageListener
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.listener.PatternTopic
import org.springframework.data.redis.listener.RedisMessageListenerContainer
import java.nio.charset.StandardCharsets

/**
 * 交互式 AI 插件通道 Redis Pub/Sub 配置。
 *
 * 使用单一 PatternTopic 通配订阅全部活跃会话的唤醒频道，避免海量会话动态增删 Topic 的内存泄露风险。
 * 通过 ObjectProvider 安全获取 RedisConnectionFactory，避免 @ConditionalOnBean 在普通 @Configuration
 * 上的评估顺序问题以及与 AiInteractStreamHub 的循环依赖。
 */
@Configuration
class AiInteractPubSubConfig {

    @Bean("aiInteractRedisMessageListenerContainer")
    fun aiInteractRedisMessageListenerContainer(
        redisConnectionFactoryProvider: ObjectProvider<RedisConnectionFactory>,
        streamHub: AiInteractStreamHub
    ): RedisMessageListenerContainer? {
        val factory = redisConnectionFactoryProvider.ifAvailable ?: run {
            logger.warn("[AiInteractPubSub] RedisConnectionFactory unavailable, fallback to DB polling")
            return null
        }
        val listener = MessageListener { message: Message, _ ->
            try {
                val channel = String(message.channel, StandardCharsets.UTF_8)
                if (channel.startsWith(AiInteractStreamHub.CHANNEL_PREFIX)) {
                    val sessionId = channel.removePrefix(AiInteractStreamHub.CHANNEL_PREFIX)
                    if (sessionId.isNotBlank()) {
                        streamHub.onNotify(sessionId)
                    }
                }
            } catch (e: Exception) {
                logger.warn("[AiInteractPubSub] Handle notify message failed: {}", e.message)
            }
        }
        return RedisMessageListenerContainer().apply {
            setConnectionFactory(factory)
            addMessageListener(listener, PatternTopic(AiInteractStreamHub.CHANNEL_PATTERN))
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(AiInteractPubSubConfig::class.java)
    }
}
