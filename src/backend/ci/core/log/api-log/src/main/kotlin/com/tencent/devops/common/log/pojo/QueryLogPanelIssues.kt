/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 */

package com.tencent.devops.common.log.pojo

import com.tencent.devops.common.log.pojo.enums.LogStatus
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "日志面板全局关键行分布结果")
data class QueryLogPanelIssues(
    @get:Schema(title = "构建ID", required = true)
    val buildId: String,
    @get:Schema(title = "该维度是否已写完", required = true)
    val finished: Boolean,
    @get:Schema(title = "构建级日志是否已被清理", required = true)
    val cleaned: Boolean,
    @get:Schema(title = "查询状态码，复用 LogStatus", required = true)
    val status: Int = LogStatus.SUCCEED.status,
    @get:Schema(title = "状态说明", required = false)
    val message: String? = null,
    @get:Schema(title = "命中的关键行总数", required = true)
    val totalCount: Long = 0,
    @get:Schema(title = "本批中 ERROR 行数", required = true)
    val errorCount: Int = 0,
    @get:Schema(title = "本批中 WARN 行数", required = true)
    val warnCount: Int = 0,
    @get:Schema(title = "是否因超过返回上限被截断", required = true)
    val truncated: Boolean = false,
    @get:Schema(title = "关键行列表，按 lineNo 升序", required = true)
    val issues: List<LogPanelIssueLine> = emptyList()
)
