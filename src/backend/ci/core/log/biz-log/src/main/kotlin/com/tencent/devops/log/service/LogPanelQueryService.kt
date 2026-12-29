/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 */

package com.tencent.devops.log.service

import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.log.pojo.LogPanelLine
import com.tencent.devops.common.log.pojo.QueryLogPanel
import com.tencent.devops.common.log.pojo.QueryLogPanelIssues
import com.tencent.devops.common.log.pojo.QueryLogPanelSearch
import com.tencent.devops.common.log.pojo.enums.LogPanelLevel
import com.tencent.devops.common.log.pojo.enums.LogStatus
import com.tencent.devops.log.dao.LogPanelEsDao
import com.tencent.devops.log.util.LogPanelQueryBuilder
import jakarta.ws.rs.core.Response
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service

@Service
class LogPanelQueryService(
    private val buildLogQueryService: BuildLogQueryService,
    private val logPanelEsDao: ObjectProvider<LogPanelEsDao>,
    private val logService: LogService
) {
    fun latest(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        pageSize: Int?,
        archiveFlag: Boolean?
    ): Result<QueryLogPanel> {
        authorize(userId, projectId, pipelineId, buildId, archiveFlag)
        return Result(
            query(
                buildId = buildId,
                tag = tag,
                subTag = subTag,
                jobId = jobId,
                executeCount = executeCount,
                levels = levels,
                pageSize = pageSize,
                direction = LogPanelEsDao.Direction.LATEST,
                cursorLineNo = null,
                sinceTimestamp = null,
                lookbackMs = null
            )
        )
    }

    fun before(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        endLineNo: Long,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        pageSize: Int?,
        archiveFlag: Boolean?
    ): Result<QueryLogPanel> {
        authorize(userId, projectId, pipelineId, buildId, archiveFlag)
        return Result(
            query(
                buildId = buildId,
                tag = tag,
                subTag = subTag,
                jobId = jobId,
                executeCount = executeCount,
                levels = levels,
                pageSize = pageSize,
                direction = LogPanelEsDao.Direction.BEFORE,
                cursorLineNo = endLineNo,
                sinceTimestamp = null,
                lookbackMs = null
            )
        )
    }

    fun after(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        startLineNo: Long,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        pageSize: Int?,
        archiveFlag: Boolean?,
        sinceTimestamp: Long? = null,
        lookbackMs: Long? = null
    ): Result<QueryLogPanel> {
        authorize(userId, projectId, pipelineId, buildId, archiveFlag)
        return Result(
            query(
                buildId = buildId,
                tag = tag,
                subTag = subTag,
                jobId = jobId,
                executeCount = executeCount,
                levels = levels,
                pageSize = pageSize,
                direction = LogPanelEsDao.Direction.AFTER,
                cursorLineNo = startLineNo,
                sinceTimestamp = sinceTimestamp,
                lookbackMs = lookbackMs
            )
        )
    }

    fun middle(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        lineNo: Long?,
        before: Int?,
        after: Int?,
        startLineNo: Long?,
        endLineNo: Long?,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        archiveFlag: Boolean?
    ): Result<QueryLogPanel> {
        authorize(userId, projectId, pipelineId, buildId, archiveFlag)
        val parsedLevels = LogPanelLevel.parseList(levels)
        val dao = logPanelEsDao.getIfAvailable()
        if (dao != null) {
            return Result(
                dao.queryMiddle(
                    buildId = buildId,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = jobId,
                    executeCount = executeCount,
                    levels = parsedLevels,
                    lineNo = lineNo,
                    before = before,
                    after = after,
                    startLineNo = startLineNo,
                    endLineNo = endLineNo
                )
            )
        }
        return Result(
            fallbackMiddle(
                buildId = buildId,
                tag = tag,
                subTag = subTag,
                jobId = jobId,
                executeCount = executeCount,
                levels = parsedLevels,
                lineNo = lineNo,
                before = before,
                after = after,
                startLineNo = startLineNo,
                endLineNo = endLineNo
            )
        )
    }

    fun issues(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        limit: Int?,
        archiveFlag: Boolean?
    ): Result<QueryLogPanelIssues> {
        authorize(userId, projectId, pipelineId, buildId, archiveFlag)
        val parsedLevels = if (levels.isNullOrBlank()) {
            ISSUE_DEFAULT_LEVELS
        } else {
            LogPanelLevel.parseList(levels)
        }
        val normalizedLimit = LogPanelQueryBuilder.normalizeIssuesLimit(limit)
        val dao = logPanelEsDao.getIfAvailable()
            ?: return Result(
                QueryLogPanelIssues(
                    buildId = buildId,
                    finished = true,
                    cleaned = false,
                    status = LogStatus.EMPTY.status
                )
            )
        return Result(
            dao.queryIssues(
                buildId = buildId,
                tag = tag,
                subTag = subTag,
                containerHashId = jobId,
                executeCount = executeCount,
                levels = parsedLevels,
                limit = normalizedLimit
            )
        )
    }

    fun search(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        keyword: String,
        ignoreCase: Boolean,
        regex: Boolean,
        cursorLineNo: Long?,
        maxMatches: Int?,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        archiveFlag: Boolean?
    ): Result<QueryLogPanelSearch> {
        authorize(userId, projectId, pipelineId, buildId, archiveFlag)
        val parsedLevels = LogPanelLevel.parseList(levels)
        val dao = logPanelEsDao.getIfAvailable()
            ?: return Result(
                QueryLogPanelSearch(
                    buildId = buildId,
                    finished = true,
                    cleaned = false,
                    status = LogStatus.FAIL.status,
                    message = "Log panel search requires elasticsearch storage",
                    keyword = keyword
                )
            )
        return Result(
            dao.searchLogs(
                buildId = buildId,
                tag = tag,
                subTag = subTag,
                containerHashId = jobId,
                executeCount = executeCount,
                levels = parsedLevels,
                keyword = keyword,
                ignoreCase = ignoreCase,
                regex = regex,
                cursorLineNo = cursorLineNo,
                maxMatches = maxMatches
            )
        )
    }

    fun stream(
        userId: String,
        acceptEncoding: String?,
        projectId: String,
        pipelineId: String,
        buildId: String,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        maxLines: Long?,
        archiveFlag: Boolean?
    ): Response {
        authorize(userId, projectId, pipelineId, buildId, archiveFlag)
        val parsedLevels = LogPanelLevel.parseList(levels)
        val dao = logPanelEsDao.getIfAvailable()
            ?: return Response.status(Response.Status.NOT_IMPLEMENTED).build()
        val acceptGzip = acceptEncoding?.contains("gzip", ignoreCase = true) == true
        return dao.streamLogs(
            buildId = buildId,
            tag = tag,
            subTag = subTag,
            containerHashId = jobId,
            executeCount = executeCount,
            levels = parsedLevels,
            maxLines = maxLines,
            acceptGzip = acceptGzip
        )
    }

    private fun fallbackMiddle(
        buildId: String,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: List<LogPanelLevel>,
        lineNo: Long?,
        before: Int?,
        after: Int?,
        startLineNo: Long?,
        endLineNo: Long?
    ): QueryLogPanel {
        val debug = LogPanelLevel.DEBUG in levels
        val singleType = levels.singleOrNull()?.toEsLogType()
        val (start, end) = if (lineNo != null) {
            val (b, a) = LogPanelQueryBuilder.normalizeMiddleWindow(before, after)
            (lineNo - b).coerceAtLeast(1L) to (lineNo + a)
        } else {
            val s = (startLineNo ?: 1L).coerceAtLeast(1L)
            val e = (endLineNo ?: (s + LogPanelQueryBuilder.MAX_PAGE_SIZE - 1)).coerceAtLeast(s)
            s to e
        }
        val result = logService.queryLogsBetweenLines(
            buildId = buildId,
            num = LogPanelQueryBuilder.MAX_PAGE_SIZE,
            fromStart = true,
            start = start,
            end = end,
            debug = debug,
            logType = singleType,
            tag = tag,
            subTag = subTag,
            containerHashId = jobId,
            executeCount = executeCount,
            jobId = null,
            stepId = null
        )
        val cleaned = LogPanelQueryBuilder.isCleanedStatus(result.status)
        val lines = result.logs.map { line ->
            LogPanelLine(
                lineNo = line.lineNo,
                timestamp = line.timestamp,
                message = line.message,
                level = LogPanelLevel.INFO.name,
                tag = line.tag,
                subTag = line.subTag,
                executeCount = line.executeCount
            )
        }
        val first = lines.firstOrNull()?.lineNo
        val last = lines.lastOrNull()?.lineNo
        return QueryLogPanel(
            buildId = buildId,
            finished = result.finished,
            cleaned = cleaned,
            status = result.status,
            message = LogPanelQueryBuilder.cleanedMessage(result.status) ?: result.message,
            subTags = result.subTags,
            logs = lines,
            startLineNo = first,
            endLineNo = last,
            matchedTotal = 0L,
            hasBefore = first != null && first > 1L,
            hasAfter = !result.finished || (result.hasMore == true),
            levels = levels.map { it.name }
        )
    }

    companion object {
        private val ISSUE_DEFAULT_LEVELS = listOf(LogPanelLevel.ERROR, LogPanelLevel.WARN)
    }

    private fun authorize(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        archiveFlag: Boolean?
    ) {
        buildLogQueryService.checkViewPermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            archiveFlag = archiveFlag
        )
    }

    private fun query(
        buildId: String,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        pageSize: Int?,
        direction: LogPanelEsDao.Direction,
        cursorLineNo: Long?,
        sinceTimestamp: Long?,
        lookbackMs: Long?
    ): QueryLogPanel {
        val parsedLevels = LogPanelLevel.parseList(levels)
        val size = LogPanelQueryBuilder.normalizePageSize(pageSize)
        val dao = logPanelEsDao.getIfAvailable()
        return if (dao != null) {
            dao.query(
                buildId = buildId,
                tag = tag,
                subTag = subTag,
                containerHashId = jobId,
                executeCount = executeCount,
                levels = parsedLevels,
                pageSize = size,
                direction = direction,
                cursorLineNo = cursorLineNo,
                sinceTimestamp = sinceTimestamp,
                lookbackMs = lookbackMs
            )
        } else {
            fallback(
                buildId, tag, subTag, jobId, executeCount, parsedLevels, size, direction,
                cursorLineNo, sinceTimestamp, lookbackMs
            )
        }
    }

    /**
     * Lucene / 无 ES 客户端时走存量 LogService，不改写路径。
     * 多级别无法精确表达时退化为 debug=false（INFO/WARN/ERROR）。
     */
    private fun fallback(
        buildId: String,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: List<LogPanelLevel>,
        pageSize: Int,
        direction: LogPanelEsDao.Direction,
        cursorLineNo: Long?,
        sinceTimestamp: Long?,
        lookbackMs: Long?
    ): QueryLogPanel {
        val debug = LogPanelLevel.DEBUG in levels
        val singleType = levels.singleOrNull()?.toEsLogType()
        val result = when (direction) {
            LogPanelEsDao.Direction.LATEST -> logService.getBottomLogs(
                pipelineId = "",
                buildId = buildId,
                debug = debug,
                logType = singleType,
                tag = tag,
                subTag = subTag,
                containerHashId = jobId,
                executeCount = executeCount,
                size = pageSize,
                jobId = null,
                stepId = null
            )
            LogPanelEsDao.Direction.BEFORE -> logService.queryLogsBeforeLine(
                buildId = buildId,
                end = (cursorLineNo ?: 1L) - 1,
                debug = debug,
                logType = singleType,
                size = pageSize,
                tag = tag,
                subTag = subTag,
                containerHashId = jobId,
                executeCount = executeCount,
                jobId = null,
                stepId = null
            )
            LogPanelEsDao.Direction.AFTER -> logService.queryLogsAfterLine(
                buildId = buildId,
                start = (cursorLineNo ?: 0L) + 1,
                debug = debug,
                logType = singleType,
                tag = tag,
                subTag = subTag,
                containerHashId = jobId,
                executeCount = executeCount,
                jobId = null,
                stepId = null
            )
        }
        val cleaned = result.status == LogStatus.CLEAN.status || result.status == LogStatus.CLOSED.status
        val lines = result.logs.takeLast(pageSize).map { line ->
            LogPanelLine(
                lineNo = line.lineNo,
                timestamp = line.timestamp,
                message = line.message,
                level = LogPanelLevel.INFO.name,
                tag = line.tag,
                subTag = line.subTag,
                executeCount = line.executeCount
            )
        }
        val more = result.hasMore == true
        val matchedTotal = if (direction == LogPanelEsDao.Direction.LATEST && !more) {
            lines.size.toLong()
        } else {
            0L
        }
        return QueryLogPanel(
            buildId = buildId,
            finished = result.finished,
            cleaned = cleaned,
            status = result.status,
            message = LogPanelQueryBuilder.cleanedMessage(result.status) ?: result.message,
            subTags = result.subTags,
            logs = lines,
            startLineNo = lines.firstOrNull()?.lineNo,
            endLineNo = lines.lastOrNull()?.lineNo,
            matchedTotal = matchedTotal,
            hasBefore = direction != LogPanelEsDao.Direction.AFTER && more,
            hasAfter = direction != LogPanelEsDao.Direction.BEFORE && (more || !result.finished),
            levels = levels.map { it.name }
        )
    }
}
