/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 */

package com.tencent.devops.log.dao

import com.tencent.devops.common.es.ESClient
import com.tencent.devops.common.es.client.LogClient
import com.tencent.devops.common.log.constant.LogMessageCode.LOG_INDEX_HAS_BEEN_CLEANED
import com.tencent.devops.common.log.pojo.LogPanelIssueLine
import com.tencent.devops.common.log.pojo.LogPanelLine
import com.tencent.devops.common.log.pojo.QueryLogPanel
import com.tencent.devops.common.log.pojo.QueryLogPanelIssues
import com.tencent.devops.common.log.pojo.QueryLogPanelSearch
import com.tencent.devops.common.log.pojo.enums.LogPanelLevel
import com.tencent.devops.common.log.pojo.enums.LogStatus
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.log.configuration.LogESOptimizationProperties
import com.tencent.devops.log.configuration.LogPanelSearchProperties
import com.tencent.devops.log.service.IndexService
import com.tencent.devops.log.service.LogStatusService
import com.tencent.devops.log.service.LogTagService
import com.tencent.devops.log.util.LogPanelQueryBuilder
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.StreamingOutput
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream
import org.elasticsearch.ElasticsearchStatusException
import org.elasticsearch.action.search.SearchRequest
import org.elasticsearch.action.search.SearchResponse
import org.elasticsearch.client.RequestOptions
import org.elasticsearch.client.indices.GetIndexRequest
import org.elasticsearch.core.TimeValue
import org.elasticsearch.index.query.BoolQueryBuilder
import org.elasticsearch.index.query.QueryBuilders
import org.elasticsearch.search.builder.SearchSourceBuilder
import org.elasticsearch.search.sort.SortOrder
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Repository

@Repository
@ConditionalOnProperty(prefix = "log.storage", name = ["type"], havingValue = "elasticsearch")
class LogPanelEsDao @Autowired constructor(
    private val logClient: LogClient,
    private val indexService: IndexService,
    private val logStatusService: LogStatusService,
    private val logTagService: LogTagService,
    private val optimizationProperties: LogESOptimizationProperties = LogESOptimizationProperties(),
    private val searchProperties: LogPanelSearchProperties = LogPanelSearchProperties()
) {
    enum class Direction { LATEST, BEFORE, AFTER }

    internal enum class TotalHitsMode { EXACT, UP_TO_PLUS_ONE, NONE }

    private val activeScans = AtomicInteger(0)

    fun query(
        buildId: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        levels: List<LogPanelLevel>,
        pageSize: Int,
        direction: Direction,
        cursorLineNo: Long?,
        sinceTimestamp: Long? = null,
        lookbackMs: Long? = null
    ): QueryLogPanel {
        val finished = isFinished(buildId, tag, subTag, containerHashId, executeCount)
        val subTags = tag?.let { logTagService.getSubTags(buildId, it) }
        val levelNames = levels.map { it.name }
        val indexName = indexService.getBuildIndexName(buildId)
        if (indexName.isNullOrBlank() || !indexExists(buildId, indexName)) {
            return cleanedPanel(buildId, subTags, levelNames)
        }
        return try {
            search(
                buildId = buildId,
                indexName = indexName,
                tag = tag,
                subTag = subTag,
                containerHashId = containerHashId,
                executeCount = executeCount,
                levels = levels,
                pageSize = pageSize,
                direction = direction,
                cursorLineNo = cursorLineNo,
                sinceTimestamp = sinceTimestamp,
                lookbackMs = lookbackMs,
                finished = finished,
                subTags = subTags
            )
        } catch (e: ElasticsearchStatusException) {
            handleEsStatus(buildId, finished, subTags, levelNames, e)
        } catch (ignore: Throwable) {
            logger.warn("Log panel query failed. buildId=$buildId", ignore)
            failedPanel(buildId, subTags, levelNames, ignore.message)
        }
    }

    /**
     * 任意行号上下文定位 / 区间加载（复用 middle 语义，解除串行向上翻页限制）：
     * - 传入 [lineNo] 时以该行为锚点向前取 [before] 行、向后取 [after] 行；
     * - 未传 [lineNo] 时按 [startLineNo]..[endLineNo] 区间升序返回（最多 [LogPanelQueryBuilder.MAX_PAGE_SIZE] 行）。
     */
    fun queryMiddle(
        buildId: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        levels: List<LogPanelLevel>,
        lineNo: Long?,
        before: Int?,
        after: Int?,
        startLineNo: Long?,
        endLineNo: Long?
    ): QueryLogPanel {
        val finished = isFinished(buildId, tag, subTag, containerHashId, executeCount)
        val subTags = tag?.let { logTagService.getSubTags(buildId, it) }
        val levelNames = levels.map { it.name }
        val indexName = indexService.getBuildIndexName(buildId)
        if (indexName.isNullOrBlank() || !indexExists(buildId, indexName)) {
            return cleanedPanel(buildId, subTags, levelNames)
        }
        return try {
            if (lineNo != null) {
                searchAroundAnchor(
                    buildId = buildId,
                    indexName = indexName,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = containerHashId,
                    executeCount = executeCount,
                    levels = levels,
                    anchorLineNo = lineNo,
                    before = before,
                    after = after,
                    finished = finished,
                    subTags = subTags
                )
            } else {
                searchRange(
                    buildId = buildId,
                    indexName = indexName,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = containerHashId,
                    executeCount = executeCount,
                    levels = levels,
                    startLineNo = startLineNo,
                    endLineNo = endLineNo,
                    finished = finished,
                    subTags = subTags
                )
            }
        } catch (e: ElasticsearchStatusException) {
            handleEsStatus(buildId, finished, subTags, levelNames, e)
        } catch (ignore: Throwable) {
            logger.warn("Log panel middle query failed. buildId=$buildId", ignore)
            failedPanel(buildId, subTags, levelNames, ignore.message)
        }
    }

    /**
     * 基于已有 logType 倒排索引查询全局 ERROR/WARN 关键行分布与预览摘要。
     */
    fun queryIssues(
        buildId: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        levels: List<LogPanelLevel>,
        limit: Int
    ): QueryLogPanelIssues {
        val finished = isFinished(buildId, tag, subTag, containerHashId, executeCount)
        val indexName = indexService.getBuildIndexName(buildId)
        if (indexName.isNullOrBlank() || !indexExists(buildId, indexName)) {
            return QueryLogPanelIssues(
                buildId = buildId,
                finished = true,
                cleaned = true,
                status = LogStatus.CLEAN.status,
                message = LogPanelQueryBuilder.cleanedMessage(LogStatus.CLEAN.status)
                    ?: I18nUtil.getCodeLanMessage(LOG_INDEX_HAS_BEEN_CLEANED)
            )
        }
        return try {
            val filter = buildBaseFilter(buildId, tag, subTag, containerHashId, executeCount, levels)
            val (lines, total) = executeSearch(
                buildId = buildId,
                indexName = indexName,
                query = filter,
                pageSize = limit,
                desc = false,
                totalHitsMode = TotalHitsMode.EXACT
            )
            var errorCount = 0
            var warnCount = 0
            val issues = lines.map { line ->
                when (line.level) {
                    LogPanelLevel.ERROR.name -> errorCount++
                    LogPanelLevel.WARN.name -> warnCount++
                }
                LogPanelIssueLine(
                    lineNo = line.lineNo,
                    timestamp = line.timestamp,
                    level = line.level,
                    tag = line.tag,
                    subTag = line.subTag,
                    messagePreview = LogPanelQueryBuilder.truncatePreview(line.message)
                )
            }
            QueryLogPanelIssues(
                buildId = buildId,
                finished = finished,
                cleaned = false,
                status = if (issues.isEmpty()) LogStatus.EMPTY.status else LogStatus.SUCCEED.status,
                totalCount = total,
                errorCount = errorCount,
                warnCount = warnCount,
                truncated = total > issues.size,
                issues = issues
            )
        } catch (e: ElasticsearchStatusException) {
            val closed = e.toString().contains("index_closed_exception")
            val status = if (closed) LogStatus.CLOSED else LogStatus.FAIL
            QueryLogPanelIssues(
                buildId = buildId,
                finished = true,
                cleaned = closed,
                status = status.status,
                message = LogPanelQueryBuilder.cleanedMessage(status.status) ?: e.message
            )
        } catch (ignore: Throwable) {
            logger.warn("Log panel issues query failed. buildId=$buildId", ignore)
            QueryLogPanelIssues(
                buildId = buildId,
                finished = true,
                cleaned = false,
                status = LogStatus.FAIL.status,
                message = ignore.message
            )
        }
    }

    /**
     * 基于 search_after 的无状态流式切片关键字检索：
     * 不依赖 message 倒排索引、不使用 ES scroll / script_query，受并发/行数/命中数/超时四重保护。
     */
    fun searchLogs(
        buildId: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        levels: List<LogPanelLevel>,
        keyword: String,
        ignoreCase: Boolean,
        regex: Boolean,
        cursorLineNo: Long?,
        maxMatches: Int?
    ): QueryLogPanelSearch {
        val finished = isFinished(buildId, tag, subTag, containerHashId, executeCount)
        if (keyword.isEmpty()) {
            return QueryLogPanelSearch(
                buildId = buildId,
                finished = finished,
                cleaned = false,
                status = LogStatus.FAIL.status,
                message = "keyword must not be empty",
                keyword = keyword
            )
        }
        val matcher = try {
            LogPanelQueryBuilder.buildLineMatcher(keyword, ignoreCase, regex)
        } catch (e: Exception) {
            return QueryLogPanelSearch(
                buildId = buildId,
                finished = finished,
                cleaned = false,
                status = LogStatus.FAIL.status,
                message = e.message,
                keyword = keyword
            )
        }
        val indexName = indexService.getBuildIndexName(buildId)
        if (indexName.isNullOrBlank() || !indexExists(buildId, indexName)) {
            return QueryLogPanelSearch(
                buildId = buildId,
                finished = true,
                cleaned = true,
                status = LogStatus.CLEAN.status,
                message = LogPanelQueryBuilder.cleanedMessage(LogStatus.CLEAN.status)
                    ?: I18nUtil.getCodeLanMessage(LOG_INDEX_HAS_BEEN_CLEANED),
                keyword = keyword
            )
        }
        if (!tryAcquireScanSlot()) {
            return QueryLogPanelSearch(
                buildId = buildId,
                finished = finished,
                cleaned = false,
                status = LogStatus.FAIL.status,
                message = "Too many concurrent log searches, please retry later",
                keyword = keyword
            )
        }
        try {
            return scanWithSearchAfter(
                buildId = buildId,
                indexName = indexName,
                tag = tag,
                subTag = subTag,
                containerHashId = containerHashId,
                executeCount = executeCount,
                levels = levels,
                keyword = keyword,
                matcher = matcher,
                cursorLineNo = cursorLineNo,
                matchLimit = (maxMatches ?: searchProperties.maxMatches)
                    .coerceIn(1, searchProperties.maxMatches.coerceAtLeast(1)),
                finished = finished
            )
        } catch (e: ElasticsearchStatusException) {
            val closed = e.toString().contains("index_closed_exception")
            val status = if (closed) LogStatus.CLOSED else LogStatus.FAIL
            return QueryLogPanelSearch(
                buildId = buildId,
                finished = true,
                cleaned = closed,
                status = status.status,
                message = LogPanelQueryBuilder.cleanedMessage(status.status) ?: e.message,
                keyword = keyword
            )
        } catch (ignore: Throwable) {
            logger.warn("Log panel search failed. buildId=$buildId", ignore)
            return QueryLogPanelSearch(
                buildId = buildId,
                finished = true,
                cleaned = false,
                status = LogStatus.FAIL.status,
                message = ignore.message,
                keyword = keyword
            )
        } finally {
            releaseScanSlot()
        }
    }

    /**
     * 面向中小日志的高压缩比紧凑日志流（供前端 Web Worker 本地检索），使用 search_after + 并发与行数上限保护。
     */
    fun streamLogs(
        buildId: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        levels: List<LogPanelLevel>,
        maxLines: Long?,
        acceptGzip: Boolean
    ): Response {
        val indexName = indexService.getBuildIndexName(buildId)
        if (indexName.isNullOrBlank() || !indexExists(buildId, indexName)) {
            return Response.status(Response.Status.NOT_FOUND).build()
        }
        val effectiveLimit = (maxLines ?: searchProperties.streamMaxLines)
            .coerceIn(1L, searchProperties.streamMaxLines.coerceAtLeast(1L))
        val batchSize = searchProperties.batchSize.coerceIn(100, MAX_SCAN_BATCH_SIZE)
        val filter = buildBaseFilter(buildId, tag, subTag, containerHashId, executeCount, levels)
        val client = logClient.hashClient(buildId)
        if (!tryAcquireScanSlot()) {
            return Response.status(Response.Status.TOO_MANY_REQUESTS)
                .entity("Too many concurrent log streams, please retry later")
                .build()
        }
        val streamingOutput = StreamingOutput { rawOut ->
            try {
                writeCompactStream(
                    rawOut = rawOut,
                    acceptGzip = acceptGzip,
                    client = client,
                    buildId = buildId,
                    indexName = indexName,
                    filter = filter,
                    batchSize = batchSize,
                    effectiveLimit = effectiveLimit
                )
            } finally {
                releaseScanSlot()
            }
        }
        val builder = Response.ok(streamingOutput, MediaType.TEXT_PLAIN + ";charset=utf-8")
            .header("Cache-Control", "no-cache")
            .header("X-Log-Stream-Limit", effectiveLimit)
        if (acceptGzip) {
            builder.header("Content-Encoding", "gzip")
        }
        return builder.build()
    }

    private fun writeCompactStream(
        rawOut: OutputStream,
        acceptGzip: Boolean,
        client: ESClient,
        buildId: String,
        indexName: String,
        filter: BoolQueryBuilder,
        batchSize: Int,
        effectiveLimit: Long
    ) {
        val out: OutputStream = if (acceptGzip) {
            GZIPOutputStream(BufferedOutputStream(rawOut, STREAM_BUFFER_BYTES))
        } else {
            BufferedOutputStream(rawOut, STREAM_BUFFER_BYTES)
        }
        out.use { stream ->
            var lastLineNo: Long? = null
            var exported = 0L
            val deadline = System.currentTimeMillis() + searchProperties.timeoutMs.coerceAtLeast(1000L)
            while (exported < effectiveLimit && System.currentTimeMillis() < deadline) {
                val remain = (effectiveLimit - exported).coerceAtMost(batchSize.toLong()).toInt()
                val source = buildSearchAfterSource(filter, remain, lastLineNo)
                val request = buildSearchRequest(indexName, buildId, client.clusterName, source)
                val response = executeRawSearch(client, request)
                val hits = response.hits.hits
                if (hits.isEmpty()) {
                    break
                }
                val sb = StringBuilder(hits.size * 128)
                for (hit in hits) {
                    val line = parseHit(hit.sourceAsMap)
                    sb.append(LogPanelQueryBuilder.formatStreamLine(line))
                    lastLineNo = line.lineNo
                    exported++
                }
                stream.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
                stream.flush()
                if (hits.size < remain) {
                    break
                }
            }
        }
    }

    private fun scanWithSearchAfter(
        buildId: String,
        indexName: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        levels: List<LogPanelLevel>,
        keyword: String,
        matcher: (String) -> Boolean,
        cursorLineNo: Long?,
        matchLimit: Int,
        finished: Boolean
    ): QueryLogPanelSearch {
        val filter = buildBaseFilter(buildId, tag, subTag, containerHashId, executeCount, levels)
        val client = logClient.hashClient(buildId)
        val maxScan = searchProperties.maxScanLines.coerceAtLeast(1L)
        val batchSize = searchProperties.batchSize.coerceIn(100, MAX_SCAN_BATCH_SIZE)
        val deadline = System.currentTimeMillis() + searchProperties.timeoutMs.coerceAtLeast(1000L)

        var lastLineNo = cursorLineNo
        var scanned = 0L
        var exhausted = false
        var truncated = false
        val matches = mutableListOf<LogPanelLine>()

        while (scanned < maxScan && matches.size < matchLimit) {
            if (System.currentTimeMillis() >= deadline) {
                truncated = true
                break
            }
            val remainScan = (maxScan - scanned).coerceAtMost(batchSize.toLong()).toInt()
            val source = buildSearchAfterSource(filter, remainScan, lastLineNo)
            val request = buildSearchRequest(indexName, buildId, client.clusterName, source)
            val response = executeRawSearch(client, request)
            val hits = response.hits.hits
            if (hits.isEmpty()) {
                exhausted = true
                break
            }
            for (hit in hits) {
                val line = parseHit(hit.sourceAsMap)
                lastLineNo = line.lineNo
                scanned++
                if (matcher(line.message)) {
                    matches.add(line)
                    if (matches.size >= matchLimit) {
                        truncated = true
                        break
                    }
                }
            }
            if (!truncated && hits.size < remainScan) {
                exhausted = true
                break
            }
        }
        if (!exhausted && scanned >= maxScan) {
            truncated = true
        }
        val hasMore = !exhausted && lastLineNo != null
        return QueryLogPanelSearch(
            buildId = buildId,
            finished = finished,
            cleaned = false,
            status = LogStatus.SUCCEED.status,
            keyword = keyword,
            matches = matches,
            scannedLines = scanned,
            hasMore = hasMore,
            nextCursorLineNo = if (hasMore) lastLineNo else null,
            truncated = truncated
        )
    }

    private fun search(
        buildId: String,
        indexName: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        levels: List<LogPanelLevel>,
        pageSize: Int,
        direction: Direction,
        cursorLineNo: Long?,
        sinceTimestamp: Long?,
        lookbackMs: Long?,
        finished: Boolean,
        subTags: List<String>?
    ): QueryLogPanel {
        val filter = buildBaseFilter(buildId, tag, subTag, containerHashId, executeCount, levels)
        when (direction) {
            Direction.BEFORE -> filter.filter(QueryBuilders.rangeQuery("lineNo").lt(cursorLineNo ?: 0))
            Direction.AFTER -> filter.filter(QueryBuilders.rangeQuery("lineNo").gt(cursorLineNo ?: 0))
            Direction.LATEST -> Unit
        }
        val desc = direction != Direction.AFTER
        val primaryTotalHitsMode = if (direction == Direction.LATEST) {
            TotalHitsMode.EXACT
        } else {
            TotalHitsMode.UP_TO_PLUS_ONE
        }
        val (lines, total) = executeSearch(buildId, indexName, filter, pageSize, desc, primaryTotalHitsMode)
        var merged = lines
        if (direction == Direction.AFTER) {
            val lookback = LogPanelQueryBuilder.resolveAfterLookback(
                cursorLineNo = cursorLineNo ?: 0L,
                sinceTimestamp = sinceTimestamp,
                lookbackMs = lookbackMs
            )
            if (lookback.enabled) {
                val backfillQuery = buildBaseFilter(
                    buildId, tag, subTag, containerHashId, executeCount, levels
                )
                backfillQuery.filter(QueryBuilders.rangeQuery("lineNo").lte(lookback.cursorLineNo))
                backfillQuery.filter(QueryBuilders.rangeQuery("timestamp").gte(lookback.backfillFromTimestamp))
                // 降序截断等价于 selectBackfillNearCursor：留下时间窗里靠近游标的一页；无需精确总条数。
                val (backfill, _) = executeSearch(
                    buildId = buildId,
                    indexName = indexName,
                    query = backfillQuery,
                    pageSize = LogPanelQueryBuilder.BACKFILL_MAX,
                    desc = true,
                    totalHitsMode = TotalHitsMode.NONE
                )
                merged = LogPanelQueryBuilder.mergeByLineNo(backfill + lines)
            }
        }
        val moreInDir = total > lines.size
        val startLineNo = merged.firstOrNull()?.lineNo
        val endLineNo = merged.lastOrNull()?.lineNo
        val hasBefore = when (direction) {
            Direction.AFTER -> true
            Direction.BEFORE, Direction.LATEST -> moreInDir
        } && merged.isNotEmpty()
        val hasAfter = when (direction) {
            Direction.BEFORE -> true
            Direction.AFTER -> moreInDir || !finished
            Direction.LATEST -> !finished
        }
        val empty = merged.isEmpty() && direction == Direction.LATEST
        val matchedTotal = if (direction == Direction.LATEST) total else 0L
        return QueryLogPanel(
            buildId = buildId,
            finished = finished,
            cleaned = false,
            status = if (empty) LogStatus.EMPTY.status else LogStatus.SUCCEED.status,
            subTags = subTags,
            logs = merged,
            startLineNo = startLineNo,
            endLineNo = endLineNo,
            matchedTotal = matchedTotal,
            hasBefore = hasBefore && startLineNo != null,
            hasAfter = hasAfter,
            levels = levels.map { it.name }
        )
    }

    private fun searchAroundAnchor(
        buildId: String,
        indexName: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        levels: List<LogPanelLevel>,
        anchorLineNo: Long,
        before: Int?,
        after: Int?,
        finished: Boolean,
        subTags: List<String>?
    ): QueryLogPanel {
        val (beforeSize, afterSize) = LogPanelQueryBuilder.normalizeMiddleWindow(before, after)
        val beforeLines: List<LogPanelLine>
        val hasBefore: Boolean
        if (beforeSize > 0) {
            val beforeFilter = buildBaseFilter(buildId, tag, subTag, containerHashId, executeCount, levels)
                .filter(QueryBuilders.rangeQuery("lineNo").lte(anchorLineNo))
            val (lines, total) = executeSearch(
                buildId = buildId,
                indexName = indexName,
                query = beforeFilter,
                pageSize = beforeSize,
                desc = true,
                totalHitsMode = TotalHitsMode.UP_TO_PLUS_ONE
            )
            beforeLines = lines
            hasBefore = total > lines.size
        } else {
            beforeLines = emptyList()
            hasBefore = anchorLineNo > 1L
        }

        val afterLines: List<LogPanelLine>
        val hasAfter: Boolean
        if (afterSize > 0) {
            val afterFilter = buildBaseFilter(buildId, tag, subTag, containerHashId, executeCount, levels)
                .filter(QueryBuilders.rangeQuery("lineNo").gt(anchorLineNo))
            val (lines, total) = executeSearch(
                buildId = buildId,
                indexName = indexName,
                query = afterFilter,
                pageSize = afterSize,
                desc = false,
                totalHitsMode = TotalHitsMode.UP_TO_PLUS_ONE
            )
            afterLines = lines
            hasAfter = total > lines.size || !finished
        } else {
            afterLines = emptyList()
            hasAfter = !finished
        }

        val merged = LogPanelQueryBuilder.mergeByLineNo(beforeLines + afterLines)
        val startLineNo = merged.firstOrNull()?.lineNo
        val endLineNo = merged.lastOrNull()?.lineNo
        return QueryLogPanel(
            buildId = buildId,
            finished = finished,
            cleaned = false,
            status = if (merged.isEmpty()) LogStatus.EMPTY.status else LogStatus.SUCCEED.status,
            subTags = subTags,
            logs = merged,
            startLineNo = startLineNo,
            endLineNo = endLineNo,
            matchedTotal = 0L,
            hasBefore = hasBefore && startLineNo != null,
            hasAfter = hasAfter,
            levels = levels.map { it.name }
        )
    }

    private fun searchRange(
        buildId: String,
        indexName: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        levels: List<LogPanelLevel>,
        startLineNo: Long?,
        endLineNo: Long?,
        finished: Boolean,
        subTags: List<String>?
    ): QueryLogPanel {
        val filter = buildBaseFilter(buildId, tag, subTag, containerHashId, executeCount, levels)
        val range = QueryBuilders.rangeQuery("lineNo")
        if (startLineNo != null) range.gte(startLineNo)
        if (endLineNo != null) range.lte(endLineNo)
        if (startLineNo != null || endLineNo != null) {
            filter.filter(range)
        }
        val (lines, total) = executeSearch(
            buildId = buildId,
            indexName = indexName,
            query = filter,
            pageSize = LogPanelQueryBuilder.MAX_PAGE_SIZE,
            desc = false,
            totalHitsMode = TotalHitsMode.UP_TO_PLUS_ONE
        )
        val firstLineNo = lines.firstOrNull()?.lineNo
        val lastLineNo = lines.lastOrNull()?.lineNo
        return QueryLogPanel(
            buildId = buildId,
            finished = finished,
            cleaned = false,
            status = if (lines.isEmpty()) LogStatus.EMPTY.status else LogStatus.SUCCEED.status,
            subTags = subTags,
            logs = lines,
            startLineNo = firstLineNo,
            endLineNo = lastLineNo,
            matchedTotal = 0L,
            hasBefore = firstLineNo != null && firstLineNo > 1L,
            hasAfter = total > lines.size || !finished || endLineNo != null,
            levels = levels.map { it.name }
        )
    }

    private fun executeSearch(
        buildId: String,
        indexName: String,
        query: BoolQueryBuilder,
        pageSize: Int,
        desc: Boolean,
        totalHitsMode: TotalHitsMode
    ): Pair<List<LogPanelLine>, Long> {
        val source = buildSearchSource(query, pageSize, desc, totalHitsMode)
        val client = logClient.hashClient(buildId)
        val request = buildSearchRequest(indexName, buildId, client.clusterName, source)
        val response = executeRawSearch(client, request)
        val lines = response.hits.hits.map { parseHit(it.sourceAsMap) }.toMutableList()
        if (desc) lines.reverse()
        val total = response.hits.totalHits?.value ?: lines.size.toLong()
        return lines to total
    }

    private fun executeRawSearch(client: ESClient, request: SearchRequest): SearchResponse {
        return try {
            client.restClient.search(request, RequestOptions.DEFAULT)
        } catch (ignore: IOException) {
            client.restClient.search(request, RequestOptions.DEFAULT)
        }
    }

    internal fun buildSearchRequest(
        indexName: String,
        buildId: String,
        clusterName: String?,
        source: SearchSourceBuilder
    ): SearchRequest = buildSearchRequest(
        indexName = indexName,
        buildId = buildId,
        clusterName = clusterName,
        source = source,
        optimizationProperties = optimizationProperties
    )

    private fun parseHit(src: Map<String, Any>): LogPanelLine {
        return LogPanelLine(
            lineNo = src["lineNo"].toString().toLong(),
            timestamp = src["timestamp"].toString().toLong(),
            message = src["message"]?.toString() ?: "",
            level = LogPanelQueryBuilder.levelFromEs(src["logType"]?.toString()),
            tag = src["tag"]?.toString() ?: "",
            subTag = src["subTag"]?.toString() ?: "",
            executeCount = src["executeCount"]?.toString()?.toInt() ?: 1
        )
    }

    private fun isFinished(
        buildId: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?
    ): Boolean = logStatusService.isFinish(
        buildId = buildId,
        tag = tag,
        subTag = subTag,
        containerHashId = containerHashId,
        executeCount = executeCount,
        jobId = null,
        stepId = null
    )

    private fun cleanedPanel(
        buildId: String,
        subTags: List<String>?,
        levelNames: List<String>
    ): QueryLogPanel = QueryLogPanel(
        buildId = buildId,
        finished = true,
        cleaned = true,
        status = LogStatus.CLEAN.status,
        message = LogPanelQueryBuilder.cleanedMessage(LogStatus.CLEAN.status)
            ?: I18nUtil.getCodeLanMessage(LOG_INDEX_HAS_BEEN_CLEANED),
        subTags = subTags,
        levels = levelNames
    )

    private fun failedPanel(
        buildId: String,
        subTags: List<String>?,
        levelNames: List<String>,
        message: String?
    ): QueryLogPanel = QueryLogPanel(
        buildId = buildId,
        finished = true,
        cleaned = false,
        status = LogStatus.FAIL.status,
        message = message,
        subTags = subTags,
        levels = levelNames
    )

    private fun handleEsStatus(
        buildId: String,
        finished: Boolean,
        subTags: List<String>?,
        levels: List<String>,
        e: ElasticsearchStatusException
    ): QueryLogPanel {
        val closed = e.toString().contains("index_closed_exception")
        val status = if (closed) LogStatus.CLOSED else LogStatus.FAIL
        if (closed) {
            logger.warn("[$buildId] log panel index closed", e)
        } else {
            logger.warn("[$buildId] log panel ES status error", e)
        }
        return QueryLogPanel(
            buildId = buildId,
            finished = true,
            cleaned = closed,
            status = status.status,
            message = LogPanelQueryBuilder.cleanedMessage(status.status) ?: e.message,
            subTags = subTags,
            levels = levels
        )
    }

    private fun indexExists(buildId: String, index: String): Boolean {
        val request = GetIndexRequest(index)
        request.setTimeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS))
        return logClient.hashClient(buildId).restClient.indices().exists(request, RequestOptions.DEFAULT)
    }

    private fun tryAcquireScanSlot(): Boolean {
        val limit = searchProperties.maxConcurrent
        if (limit <= 0) return false
        while (true) {
            val current = activeScans.get()
            if (current >= limit) return false
            if (activeScans.compareAndSet(current, current + 1)) return true
        }
    }

    private fun releaseScanSlot() {
        activeScans.decrementAndGet()
    }

    companion object {
        private val logger = LoggerFactory.getLogger(LogPanelEsDao::class.java)
        private const val SEARCH_TIMEOUT_SECONDS = 60L
        private const val MAX_SCAN_BATCH_SIZE = 5000
        private const val STREAM_BUFFER_BYTES = 16 * 1024

        private fun routingPreference(buildId: String): String =
            if (buildId.startsWith("_")) "b_$buildId" else buildId

        internal fun buildBaseFilter(
            buildId: String,
            tag: String?,
            subTag: String?,
            containerHashId: String?,
            executeCount: Int?,
            levels: List<LogPanelLevel>
        ): BoolQueryBuilder {
            val boolQuery = QueryBuilders.boolQuery()
                .filter(QueryBuilders.termQuery("buildId", buildId))
                .filter(QueryBuilders.termQuery("executeCount", executeCount ?: 1))
            if (!tag.isNullOrBlank()) {
                boolQuery.filter(QueryBuilders.termQuery("tag", tag))
            }
            if (!subTag.isNullOrBlank()) {
                boolQuery.filter(QueryBuilders.termQuery("subTag", subTag))
            }
            if (!containerHashId.isNullOrBlank()) {
                boolQuery.filter(QueryBuilders.termQuery("containerHashId", containerHashId))
            }
            if (!LogPanelQueryBuilder.includeAllTypes(levels)) {
                boolQuery.filter(QueryBuilders.termsQuery("logType", LogPanelQueryBuilder.esLogTypeNames(levels)))
            }
            return boolQuery
        }

        internal fun buildSearchSource(
            query: BoolQueryBuilder,
            pageSize: Int,
            desc: Boolean,
            totalHitsMode: TotalHitsMode
        ): SearchSourceBuilder {
            val order = if (desc) SortOrder.DESC else SortOrder.ASC
            val source = SearchSourceBuilder()
                .query(query)
                .docValueField("lineNo")
                .docValueField("timestamp")
                .size(pageSize)
                .timeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS))
                .sort("lineNo", order)
            when (totalHitsMode) {
                TotalHitsMode.EXACT -> source.trackTotalHits(true)
                TotalHitsMode.UP_TO_PLUS_ONE -> source.trackTotalHitsUpTo(pageSize + 1)
                TotalHitsMode.NONE -> source.trackTotalHits(false)
            }
            return source
        }

        internal fun buildSearchAfterSource(
            query: BoolQueryBuilder,
            batchSize: Int,
            cursorLineNo: Long?
        ): SearchSourceBuilder {
            val source = SearchSourceBuilder()
                .query(query)
                .docValueField("lineNo")
                .docValueField("timestamp")
                .size(batchSize)
                .trackTotalHits(false)
                .timeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS))
                .sort("lineNo", SortOrder.ASC)
            if (cursorLineNo != null) {
                source.searchAfter(arrayOf(cursorLineNo))
            }
            return source
        }

        internal fun buildSearchRequest(
            indexName: String,
            buildId: String,
            clusterName: String?,
            source: SearchSourceBuilder,
            optimizationProperties: LogESOptimizationProperties
        ): SearchRequest {
            val request = SearchRequest(indexName)
                .preference(routingPreference(buildId))
                .source(source)
            if (optimizationProperties.shouldUseRouting(clusterName, indexName)) {
                request.routing(buildId)
            }
            return request
        }
    }
}
