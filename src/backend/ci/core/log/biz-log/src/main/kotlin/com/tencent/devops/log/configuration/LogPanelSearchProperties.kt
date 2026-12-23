/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 */

package com.tencent.devops.log.configuration

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/**
 * 日志面板检索（/search）与紧凑流（/stream）保护阈值配置。
 * 用于防止超大日志扫描压垮无状态 biz-log 节点或 ES 热节点。
 */
@Component
class LogPanelSearchProperties {

    /**
     * 单次 /search 请求允许扫描的最大日志行数。
     */
    @Value("\${log.panel.search.maxScanLines:200000}")
    var maxScanLines: Long = 200_000L

    /**
     * 单次 /search 请求允许返回的最大命中行数。
     */
    @Value("\${log.panel.search.maxMatches:200}")
    var maxMatches: Int = 200

    /**
     * 单次 /search 请求的最大扫描耗时（毫秒）。
     */
    @Value("\${log.panel.search.timeoutMs:15000}")
    var timeoutMs: Long = 15_000L

    /**
     * 单 Pod 同时允许执行的 /search 与 /stream 并发上限；<= 0 时临时熔断。
     */
    @Value("\${log.panel.search.maxConcurrent:8}")
    var maxConcurrent: Int = 8

    /**
     * /search 与 /stream 使用 search_after 拉取时的单批大小。
     */
    @Value("\${log.panel.search.batchSize:2000}")
    var batchSize: Int = 2000

    /**
     * /stream 紧凑日志流允许导出的最大行数上限（面向中小日志本地 Worker 检索）。
     */
    @Value("\${log.panel.stream.maxLines:100000}")
    var streamMaxLines: Long = 100_000L
}
