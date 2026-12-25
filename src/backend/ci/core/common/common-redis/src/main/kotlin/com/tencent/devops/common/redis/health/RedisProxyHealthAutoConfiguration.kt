package com.tencent.devops.common.redis.health

import org.springframework.boot.actuate.autoconfigure.data.redis.RedisHealthContributorAutoConfiguration
import org.springframework.boot.actuate.autoconfigure.data.redis.RedisReactiveHealthContributorAutoConfiguration
import org.springframework.boot.actuate.autoconfigure.health.ConditionalOnEnabledHealthIndicator
import org.springframework.boot.actuate.health.AbstractHealthIndicator
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.data.redis.connection.RedisConnectionFactory

@AutoConfiguration(
    after = [RedisAutoConfiguration::class],
    before = [RedisHealthContributorAutoConfiguration::class, RedisReactiveHealthContributorAutoConfiguration::class]
)
@ConditionalOnClass(AbstractHealthIndicator::class, ConditionalOnEnabledHealthIndicator::class)
@ConditionalOnBean(RedisConnectionFactory::class)
@ConditionalOnProperty(prefix = "spring.data.redis", name = ["proxy"], havingValue = "true")
class RedisProxyHealthAutoConfiguration {

    @Bean
    @ConditionalOnEnabledHealthIndicator("redis")
    @ConditionalOnMissingBean(name = ["redisHealthIndicator", "redisHealthContributor"])
    fun redisHealthIndicator(redisConnectionFactory: RedisConnectionFactory) =
        RedisProxyHealthIndicator(redisConnectionFactory)
}
