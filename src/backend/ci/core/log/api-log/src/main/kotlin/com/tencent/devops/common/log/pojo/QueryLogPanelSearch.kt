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

@Schema(title = "日志面板关键字流式切片检索结果")
data class QueryLogPanelSearch(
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
    @get:Schema(title = "检索关键词", required = true)
    val keyword: String = "",
    @get:Schema(title = "命中的日志行，按 lineNo 升序", required = true)
    val matches: List<LogPanelLine> = emptyList(),
    @get:Schema(title = "本次切片扫描的总行数", required = true)
    val scannedLines: Long = 0,
    @get:Schema(title = "是否还有未扫描的后续日志（可带 nextCursorLineNo 续扫）", required = true)
    val hasMore: Boolean = false,
    @get:Schema(title = "下一次续扫起始游标 lineNo（不含）", required = false)
    val nextCursorLineNo: Long? = null,
    @get:Schema(title = "是否触发扫描行数/命中条数/耗时上限", required = true)
    val truncated: Boolean = false
)
