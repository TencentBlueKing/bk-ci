/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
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

import com.tencent.devops.log.util.ESIndexUtils
import com.tencent.devops.log.util.IndexNameUtils
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.stereotype.Component

/**
 * 日志 ES 索引治理与读写优化配置。
 *
 * 所有开关默认值严格保持既有行为不变，支持按集群名灰度与随时回滚：
 * - [routingStartDate] / [routingStartDateByCluster] 仅对日期 >= 切换日的索引在写与查两侧同时生效，
 *   严禁设为当天或过去日期，须至少提前一天配置为未来日期（推荐 T+2），以保障历史索引与跨天老构建兼容。
 */
@Component
@ConfigurationProperties(prefix = "log.elasticsearch.optimization")
class LogESOptimizationProperties {

    /**
     * 为 true 时建索引请求不再下发 settings，完全交由 ES 索引模板接管。
     */
    var useTemplateSettings: Boolean = false

    /**
     * 新建索引默认 codec（如 best_compression）；为空时不覆盖模板。
     */
    var indexCodec: String = ""

    /**
     * 按 ES 逻辑集群名覆盖 codec，用于多集群场景单边灰度。
     */
    var indexCodecByCluster: MutableMap<String, String> = mutableMapOf()

    /**
     * 新建索引 refresh_interval，默认 3s 与现网一致；设为空串时不覆盖模板。
     */
    var refreshInterval: String = ESIndexUtils.DEFAULT_REFRESH_INTERVAL

    /**
     * 新建索引 queries.cache.enabled，默认 false 与现网一致；设为 null 时不覆盖模板。
     */
    var queriesCacheEnabled: Boolean? = false

    /**
     * 为 true 时在新建索引 Mapping 中关闭无排序/聚合需求 keyword 字段的 doc_values。
     */
    var disableKeywordDocValues: Boolean = false

    /**
     * 索引降冷时同步设置的 refresh_interval（如 "-1"）；为空时保持仅更新冷标签的既有行为。
     */
    var coldRefreshInterval: String = ""

    /**
     * 全局启用 routing = buildId 的索引起始日期（yyyy-MM-dd）；为空表示关闭。
     */
    var routingStartDate: String = ""

    /**
     * 按 ES 逻辑集群名覆盖 routingStartDate，优先于全局 [routingStartDate]。
     */
    var routingStartDateByCluster: MutableMap<String, String> = mutableMapOf()

    fun resolveIndexCodec(clusterName: String?): String? {
        val byCluster = clusterName?.let { indexCodecByCluster[it] }?.trim()
        if (!byCluster.isNullOrBlank()) {
            return byCluster
        }
        return indexCodec.trim().ifBlank { null }
    }

    fun resolveRefreshInterval(): String? = refreshInterval.trim().ifBlank { null }

    fun resolveColdRefreshInterval(): String? = coldRefreshInterval.trim().ifBlank { null }

    fun resolveRoutingStartDate(clusterName: String?): String? {
        val byCluster = clusterName?.let { routingStartDateByCluster[it] }?.trim()
        if (!byCluster.isNullOrBlank()) {
            return byCluster
        }
        return routingStartDate.trim().ifBlank { null }
    }

    fun shouldUseRouting(clusterName: String?, indexName: String?): Boolean {
        val startDate = resolveRoutingStartDate(clusterName)
        return IndexNameUtils.shouldUseRouting(indexName, startDate)
    }
}
