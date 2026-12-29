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

package com.tencent.devops.log.es

import com.tencent.devops.common.es.ESAutoConfiguration
import com.tencent.devops.common.es.ESProperties
import com.tencent.devops.common.es.client.LogClient
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.log.configuration.LogBulkProperties
import com.tencent.devops.log.configuration.LogESOptimizationProperties
import com.tencent.devops.log.jmx.CreateIndexBean
import com.tencent.devops.log.jmx.LogStorageBean
import com.tencent.devops.log.service.BuildLogPrintService
import com.tencent.devops.log.service.IndexService
import com.tencent.devops.log.service.LogBulkAggregator
import com.tencent.devops.log.service.LogService
import com.tencent.devops.log.service.LogStatusService
import com.tencent.devops.log.service.LogStorageDegradeSwitcher
import com.tencent.devops.log.service.LogTagService
import com.tencent.devops.log.service.impl.LogServiceESImpl
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.AutoConfigureAfter
import org.springframework.boot.autoconfigure.AutoConfigureOrder
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered

@Suppress("ALL")
@Configuration
@ConditionalOnProperty(prefix = "log.storage", name = ["type"], havingValue = "elasticsearch")
@AutoConfigureOrder(Ordered.HIGHEST_PRECEDENCE)
@AutoConfigureAfter(ESAutoConfiguration::class)
@EnableConfigurationProperties(ESProperties::class)
class LogESAutoConfiguration {
    @Bean
    fun esLogService(
        @Autowired logESClient: LogClient,
        @Autowired indexService: IndexService,
        @Autowired logStatusService: LogStatusService,
        @Autowired logTagService: LogTagService,
        @Autowired defaultKeywords: List<String>,
        @Autowired createIndexBean: CreateIndexBean,
        @Autowired logStorageBean: LogStorageBean,
        @Autowired redisOperation: RedisOperation,
        @Autowired buildLogPrintService: BuildLogPrintService,
        @Autowired logBulkAggregator: LogBulkAggregator,
        @Autowired logStorageDegradeSwitcher: LogStorageDegradeSwitcher,
        @Autowired logBulkProperties: LogBulkProperties,
        @Autowired logESOptimizationProperties: LogESOptimizationProperties
    ): LogService {
        return LogServiceESImpl(
            logClient = logESClient,
            indexService = indexService,
            logStatusService = logStatusService,
            logTagService = logTagService,
            logStorageBean = logStorageBean,
            createIndexBean = createIndexBean,
            buildLogPrintService = buildLogPrintService,
            redisOperation = redisOperation,
            logBulkAggregator = logBulkAggregator,
            logStorageDegradeSwitcher = logStorageDegradeSwitcher,
            logBulkProperties = logBulkProperties,
            logESOptimizationProperties = logESOptimizationProperties
        )
    }
}
