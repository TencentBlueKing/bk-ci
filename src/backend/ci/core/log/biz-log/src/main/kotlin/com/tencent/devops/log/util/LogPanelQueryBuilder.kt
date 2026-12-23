/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 */

package com.tencent.devops.log.util

import com.tencent.devops.common.log.constant.LogMessageCode.LOG_INDEX_HAS_BEEN_CLEANED
import com.tencent.devops.common.log.pojo.LogPanelLine
import com.tencent.devops.common.log.pojo.enums.LogPanelLevel
import com.tencent.devops.common.log.pojo.enums.LogStatus
import com.tencent.devops.common.log.pojo.enums.LogType
import com.tencent.devops.common.web.utils.I18nUtil

object LogPanelQueryBuilder {

    const val DEFAULT_PAGE_SIZE = 1000
    const val MAX_PAGE_SIZE = 1000
    const val BACKFILL_MAX = 1000
    const val DEFAULT_MIDDLE_HALF_WINDOW = 500
    const val DEFAULT_ISSUES_LIMIT = 500
    const val MAX_ISSUES_LIMIT = 2000
    const val ISSUE_PREVIEW_MAX_LEN = 200
    const val MAX_KEYWORD_LENGTH = 128

    /** 运行中 after 回看窗口：覆盖 ES refresh / bulk 可见性延迟，默认 15s */
    const val DEFAULT_LOOKBACK_MS = 15_000L
    const val MAX_LOOKBACK_MS = 60_000L

    fun normalizePageSize(pageSize: Int?): Int {
        val size = pageSize ?: DEFAULT_PAGE_SIZE
        return size.coerceIn(1, MAX_PAGE_SIZE)
    }

    /**
     * 归一化 middle 锚点上下文窗口大小，保证 before + after 不超过 [MAX_PAGE_SIZE]。
     */
    fun normalizeMiddleWindow(before: Int?, after: Int?): Pair<Int, Int> {
        val b = (before ?: DEFAULT_MIDDLE_HALF_WINDOW).coerceIn(0, MAX_PAGE_SIZE)
        val remaining = (MAX_PAGE_SIZE - b).coerceAtLeast(0)
        val a = (after ?: DEFAULT_MIDDLE_HALF_WINDOW).coerceIn(0, remaining)
        return if (b == 0 && a == 0) 1 to 0 else b to a
    }

    fun normalizeIssuesLimit(limit: Int?): Int {
        val size = limit ?: DEFAULT_ISSUES_LIMIT
        return size.coerceIn(1, MAX_ISSUES_LIMIT)
    }

    fun truncatePreview(message: String, maxLen: Int = ISSUE_PREVIEW_MAX_LEN): String {
        val singleLine = message.replace('\r', ' ').replace('\n', ' ').trim()
        return if (singleLine.length <= maxLen) singleLine else singleLine.substring(0, maxLen)
    }

    /**
     * 格式化紧凑流单行协议：`lineNo\ttimestamp\tlevel\tmessage\n`。
     * 将 message 中的换行与制表符转义，确保客户端按 \n 切分即可 1:1 还原行记录。
     */
    fun formatStreamLine(line: LogPanelLine): String {
        val safeMsg = line.message
            .replace("\\", "\\\\")
            .replace("\t", "\\t")
            .replace("\r", "\\r")
            .replace("\n", "\\n")
        return "${line.lineNo}\t${line.timestamp}\t${line.level}\t$safeMsg\n"
    }

    /**
     * 构造行文本匹配函数；正则模式限制长度以规避 ReDoS。
     */
    fun buildLineMatcher(
        keyword: String,
        ignoreCase: Boolean,
        regex: Boolean
    ): (String) -> Boolean {
        if (keyword.length > MAX_KEYWORD_LENGTH) {
            throw IllegalArgumentException("keyword length exceeds limit $MAX_KEYWORD_LENGTH")
        }
        if (!regex) {
            return { message -> message.contains(keyword, ignoreCase = ignoreCase) }
        }
        val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
        val compiled = Regex(keyword, options)
        return { message -> compiled.containsMatchIn(message) }
    }

    fun normalizeLookbackMs(lookbackMs: Long?): Long {
        val window = lookbackMs ?: DEFAULT_LOOKBACK_MS
        return window.coerceIn(0L, MAX_LOOKBACK_MS)
    }

    /**
     * 运行中 ES 近实时：后写的 lineNo 可能先可搜。after 若只查 lineNo > cursor，
     * 游标会跨过尚未 refresh 的行，后续永远拉不回来。
     * lineNo 是构建全局号，按插件过滤后本来就不连续，不能用“号段空洞”当缺失。
     * 回填范围：cursor 之前、且 timestamp >= sinceTimestamp - lookback。
     * 按 lineNo 降序取靠近游标的 [BACKFILL_MAX] 条，再交给前端按 lineNo 合并。
     */
    data class AfterLookback(
        val cursorLineNo: Long,
        val backfillFromTimestamp: Long?
    ) {
        val enabled: Boolean get() = backfillFromTimestamp != null
    }

    fun resolveAfterLookback(
        cursorLineNo: Long,
        sinceTimestamp: Long?,
        lookbackMs: Long?
    ): AfterLookback {
        val window = normalizeLookbackMs(lookbackMs)
        if (window <= 0L || sinceTimestamp == null || sinceTimestamp <= 0L) {
            return AfterLookback(cursorLineNo = cursorLineNo, backfillFromTimestamp = null)
        }
        return AfterLookback(
            cursorLineNo = cursorLineNo,
            backfillFromTimestamp = (sinceTimestamp - window).coerceAtLeast(0L)
        )
    }

    /**
     * 与 ES 回填查询一致：按 lineNo 降序保留最靠近游标的 [limit] 条，再按 lineNo 升序返回。
     * 排序键与游标键统一使用 lineNo，避免多容器并发写入时因 timestamp 交错导致漏行或重复。
     */
    fun selectBackfillNearCursor(
        lines: List<LogPanelLine>,
        limit: Int = BACKFILL_MAX
    ): List<LogPanelLine> {
        if (limit <= 0 || lines.isEmpty()) {
            return emptyList()
        }
        val nearest = if (lines.size <= limit) {
            lines
        } else {
            lines.sortedByDescending { it.lineNo }.take(limit)
        }
        return nearest.sortedBy { it.lineNo }
    }

    fun mergeByLineNo(primary: List<LogPanelLine>): List<LogPanelLine> {
        if (primary.size <= 1) return primary
        return primary
            .associateBy { it.lineNo }
            .values
            .sortedBy { it.lineNo }
    }

    fun esLogTypeNames(levels: List<LogPanelLevel>): List<String> =
        levels.map { it.toEsLogType().name }.distinct()

    fun includeAllTypes(levels: List<LogPanelLevel>): Boolean =
        LogPanelLevel.entries.all { it in levels }

    fun levelFromEs(logType: String?): String = when (logType) {
        LogType.WARN.name -> LogPanelLevel.WARN.name
        LogType.ERROR.name -> LogPanelLevel.ERROR.name
        LogType.DEBUG.name -> LogPanelLevel.DEBUG.name
        else -> LogPanelLevel.INFO.name
    }

    fun isCleanedStatus(status: Int): Boolean =
        status == LogStatus.CLEAN.status || status == LogStatus.CLOSED.status

    fun cleanedMessage(
        status: Int,
        messageProvider: () -> String = { I18nUtil.getCodeLanMessage(LOG_INDEX_HAS_BEEN_CLEANED) }
    ): String? = if (isCleanedStatus(status)) messageProvider() else null
}
