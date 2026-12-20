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

package com.tencent.devops.log.service.impl

import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.log.constant.Constants
import com.tencent.devops.common.log.constant.LogMessageCode
import com.tencent.devops.common.log.pojo.EndPageQueryLogs
import com.tencent.devops.common.log.pojo.PageQueryLogs
import com.tencent.devops.common.log.pojo.QueryLogs
import com.tencent.devops.common.log.pojo.enums.LogStatus
import com.tencent.devops.common.log.pojo.enums.LogType
import com.tencent.devops.common.log.pojo.message.LogMessage
import com.tencent.devops.common.log.pojo.message.LogMessageWithLineNo
import com.tencent.devops.common.log.utils.BuildLogPrinter
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.log.event.LogOriginEvent
import com.tencent.devops.log.event.LogStatusEvent
import com.tencent.devops.log.event.LogStorageEvent
import com.tencent.devops.log.jmx.LogStorageBean
import com.tencent.devops.log.lucene.LuceneClient
import com.tencent.devops.log.lucene.LuceneLogQuery
import com.tencent.devops.log.service.BuildLogPrintService
import com.tencent.devops.log.service.IndexService
import com.tencent.devops.log.service.LogService
import com.tencent.devops.log.service.LogStatusService
import com.tencent.devops.log.service.LogTagService
import com.tencent.devops.log.util.LogDownloadHeader
import com.tencent.devops.log.util.LuceneIndexUtils
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import java.util.concurrent.TimeUnit
import org.slf4j.LoggerFactory
import kotlin.math.ceil

@Suppress("LongParameterList", "LargeClass", "TooManyFunctions", "ReturnCount")
class LogServiceLuceneImpl constructor(
    private val indexMaxSize: Int,
    private val luceneClient: LuceneClient,
    private val indexService: IndexService,
    private val logStatusService: LogStatusService,
    private val logTagService: LogTagService,
    private val logStorageBean: LogStorageBean,
    private val buildLogPrintService: BuildLogPrintService
) : LogService {

    companion object {
        private val logger = LoggerFactory.getLogger(LogServiceLuceneImpl::class.java)
        private const val INDEX_CACHE_MAX_SIZE = 100000L
        private const val INDEX_CACHE_EXPIRE_MINUTES = 30L
        private const val INDEX_STORAGE_WARN_MILLIS = 1000
    }

    private val indexCache = Caffeine.newBuilder()
        .maximumSize(INDEX_CACHE_MAX_SIZE)
        .expireAfterAccess(INDEX_CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES)
        .build<String/*BuildId*/, Boolean/*Has created the index*/>()

    override fun addLogEvent(event: LogOriginEvent) {
        val logMessage = addLineNo(event.buildId, event.logs)
        if (logMessage.isNotEmpty()) {
            buildLogPrintService.dispatchEvent(
                event = LogStorageEvent(
                    buildId = event.buildId,
                    logs = logMessage,
                    projectId = event.projectId,
                    pipelineId = event.pipelineId
                ),
                recordTraffic = false
            )
        }
    }

    override fun addBatchLogEvent(event: LogStorageEvent) {
        val currentEpoch = System.currentTimeMillis()
        var success = false
        try {
            prepareIndex(event.buildId)
            val logMessages = event.logs
            val buf = mutableListOf<LogMessageWithLineNo>()
            logMessages.forEach {
                buf.add(it)
                if (buf.size == Constants.BULK_BUFFER_SIZE) {
                    doAddMultiLines(buf, event.buildId)
                    buf.clear()
                }
            }
            if (buf.isNotEmpty()) doAddMultiLines(buf, event.buildId)
            success = true
        } finally {
            val elapse = System.currentTimeMillis() - currentEpoch
            logStorageBean.batchWrite(elapse, success)

            // #4265 当日志消息处理时间过长时打印消息内容
            if (elapse >= INDEX_STORAGE_WARN_MILLIS && event.logs.isNotEmpty()) logger.warn(
                "[${event.buildId}] addBatchLogEvent spent too much time($elapse) with tag=${event.logs.first().tag}"
            )
        }
    }

    override fun updateLogStatus(event: LogStatusEvent) {
        with(event) {
            logger.info("[$buildId|$tag|$subTag|$jobId|$executeCount|$finished] Start to update log status")
            logStatusService.finish(
                buildId = buildId,
                tag = tag,
                subTag = subTag,
                containerHashId = jobId,
                executeCount = executeCount,
                logStorageMode = logStorageMode,
                finish = finished,
                jobId = userJobId,
                stepId = stepId
            )
        }
    }

    override fun queryInitLogs(
        buildId: String,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?,
        reverse: Boolean?
    ): QueryLogs {
        return doQueryInitLogs(
            buildId = buildId,
            debug = debug,
            logType = logType,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            reverse = reverse
        )
    }

    override fun queryLogsBetweenLines(
        buildId: String,
        num: Int,
        fromStart: Boolean,
        start: Long,
        end: Long,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?
    ): QueryLogs {
        val (queryLogs, index) = getQueryLogs(
            buildId = buildId,
            containerHashId = containerHashId,
            tag = tag,
            subTag = subTag,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
        if (index.isNullOrBlank()) return queryLogs
        try {
            val page = luceneClient.search(
                index,
                luceneQuery(
                    buildId = buildId,
                    debug = debug,
                    logType = logType,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = containerHashId,
                    executeCount = executeCount,
                    jobId = jobId,
                    stepId = stepId,
                    startLineNo = start,
                    endLineNo = end,
                    size = num,
                    reverse = !fromStart
                )
            )
            if (!fromStart) {
                page.logs.reverse()
            }
            queryLogs.logs.addAll(page.logs)
        } catch (ignore: Exception) {
            logger.error("Query more logs between lines failed, buildId: $buildId", ignore)
            queryLogs.status = LogStatus.FAIL.status
        }
        return queryLogs
    }

    override fun queryLogsAfterLine(
        buildId: String,
        start: Long,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?
    ): QueryLogs {
        return doQueryLogsAfterLine(
            buildId = buildId,
            start = start,
            debug = debug,
            logType = logType,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
    }

    override fun queryLogsBeforeLine(
        buildId: String,
        end: Long,
        debug: Boolean,
        logType: LogType?,
        size: Int?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?
    ): QueryLogs {
        return doQueryLogsBeforeLine(
            buildId = buildId,
            before = end,
            debug = debug,
            logType = logType,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            executeCount = executeCount,
            size = size ?: Constants.NORMAL_MAX_LINES,
            jobId = jobId,
            stepId = stepId
        )
    }

    override fun downloadLogs(
        pipelineId: String,
        buildId: String,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        fileName: String?,
        jobId: String?,
        stepId: String?
    ): Response {
        val index = indexService.getBuildIndexName(buildId)
        if (index.isNullOrBlank()) {
            return Response.status(Response.Status.NOT_FOUND).build()
        }
        val fileStream = luceneClient.fetchDocumentsStreaming(
            index = index,
            query = luceneQuery(
                buildId = buildId,
                debug = false,
                logType = null,
                tag = tag,
                subTag = subTag,
                containerHashId = containerHashId,
                executeCount = executeCount,
                jobId = jobId,
                stepId = stepId
            )
        )
        return Response
            .ok(fileStream, MediaType.APPLICATION_OCTET_STREAM_TYPE)
            .header(
                "content-disposition",
                LogDownloadHeader.contentDisposition(fileName, pipelineId, buildId)
            )
            .header("Cache-Control", "no-cache")
            .build()
    }

    override fun getEndLogsPage(
        pipelineId: String,
        buildId: String,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        size: Int,
        jobId: String?,
        stepId: String?
    ): EndPageQueryLogs {
        val queryLogs = EndPageQueryLogs(buildId)
        try {
            val result = doGetEndLogs(
                buildId = buildId,
                debug = debug,
                logType = logType,
                tag = tag,
                subTag = subTag,
                containerHashId = containerHashId,
                executeCount = executeCount,
                size = size,
                jobId = jobId,
                stepId = stepId
            )
            queryLogs.startLineNo = result.logs.lastOrNull()?.lineNo ?: 0
            queryLogs.endLineNo = result.logs.firstOrNull()?.lineNo ?: 0
            queryLogs.logs = result.logs
        } catch (ignore: Exception) {
            logger.error("Query end logs failed because of ${ignore.javaClass}. buildId: $buildId", ignore)
            queryLogs.status = LogStatus.FAIL.status
        }
        return queryLogs
    }

    override fun getBottomLogs(
        pipelineId: String,
        buildId: String,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        size: Int?,
        jobId: String?,
        stepId: String?
    ): QueryLogs {
        val (queryLogs, index) = getQueryLogs(
            buildId = buildId,
            containerHashId = containerHashId,
            tag = tag,
            subTag = subTag,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
        if (index.isNullOrBlank()) return queryLogs
        try {
            val result = doGetEndLogs(
                buildId = buildId,
                debug = debug,
                logType = logType,
                tag = tag,
                subTag = subTag,
                containerHashId = containerHashId,
                executeCount = executeCount,
                size = size ?: Constants.NORMAL_MAX_LINES,
                jobId = jobId,
                stepId = stepId
            )
            queryLogs.logs = result.logs
        } catch (ignore: Exception) {
            logger.error("Query bottom logs failed because of ${ignore.javaClass}. buildId: $buildId", ignore)
            queryLogs.status = LogStatus.FAIL.status
        }
        return queryLogs
    }

    override fun queryInitLogsPage(
        buildId: String,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        page: Int,
        pageSize: Int,
        jobId: String?,
        stepId: String?
    ): PageQueryLogs {
        val pageResult = doQueryInitLogsPage(
            buildId = buildId,
            debug = debug,
            logType = logType,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            executeCount = executeCount,
            page = page,
            pageSize = pageSize,
            jobId = jobId,
            stepId = stepId
        )
        val index = indexService.getBuildIndexName(buildId)
        val logSize = if (index.isNullOrBlank()) {
            0L
        } else {
            luceneClient.count(
                index,
                luceneQuery(
                    buildId = buildId,
                    debug = debug,
                    logType = logType,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = containerHashId,
                    executeCount = executeCount,
                    jobId = jobId,
                    stepId = stepId
                )
            )
        }
        val totalPage = ceil((logSize + 0.0) / pageSize).toInt()
        val pageLog = Page(
            count = logSize,
            page = page,
            pageSize = pageSize,
            totalPages = totalPage,
            records = pageResult.logs
        )
        return PageQueryLogs(
            buildId = pageResult.buildId,
            finished = pageResult.finished,
            logs = pageLog,
            timeUsed = pageResult.timeUsed,
            status = pageResult.status
        )
    }

    override fun reopenIndex(buildId: String): Boolean {
        return true
    }

    private fun doQueryInitLogsPage(
        buildId: String,
        debug: Boolean,
        logType: LogType?,
        tag: String? = null,
        subTag: String? = null,
        containerHashId: String? = null,
        executeCount: Int?,
        page: Int,
        pageSize: Int,
        jobId: String?,
        stepId: String?
    ): QueryLogs {
        val (queryLogs, index) = getQueryLogs(
            buildId = buildId,
            containerHashId = containerHashId,
            tag = tag,
            subTag = subTag,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
        if (index.isNullOrBlank()) return queryLogs
        try {
            val endLineNo = pageSize.toLong() * page
            val beginLineNo = endLineNo - pageSize + 1
            val pageHits = luceneClient.search(
                index,
                luceneQuery(
                    buildId = buildId,
                    debug = debug,
                    logType = logType,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = containerHashId,
                    executeCount = executeCount,
                    jobId = jobId,
                    stepId = stepId,
                    startLineNo = beginLineNo,
                    endLineNo = endLineNo,
                    size = pageSize
                )
            )
            queryLogs.logs.addAll(pageHits.logs)
        } catch (ignore: Exception) {
            logger.error("Query init logs failed because of ${ignore.javaClass}. buildId: $buildId", ignore)
            queryLogs.status = LogStatus.FAIL.status
            queryLogs.finished = true
        }
        return queryLogs
    }

    private fun doGetEndLogs(
        buildId: String,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        size: Int,
        jobId: String?,
        stepId: String?
    ): QueryLogs {
        logger.info("[$buildId|$tag|$subTag|$containerHashId|$executeCount] doGetEndLogs")
        val (queryLogs, index) = getQueryLogs(
            buildId = buildId,
            containerHashId = containerHashId,
            tag = tag,
            subTag = subTag,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
        if (index.isNullOrBlank()) return queryLogs
        try {
            val pageHits = luceneClient.search(
                index,
                luceneQuery(
                    buildId = buildId,
                    debug = debug,
                    logType = logType,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = containerHashId,
                    executeCount = executeCount,
                    jobId = jobId,
                    stepId = stepId,
                    size = size,
                    reverse = true
                )
            )
            pageHits.logs.reverse()
            queryLogs.logs = pageHits.logs
            queryLogs.hasMore = pageHits.totalHits > pageHits.logs.size
        } catch (ignore: Exception) {
            logger.warn("Query end logs failed because of ${ignore.javaClass}. buildId: $buildId", ignore)
            queryLogs.status = LogStatus.FAIL.status
        }
        return queryLogs
    }

    private fun doQueryInitLogs(
        buildId: String,
        debug: Boolean,
        logType: LogType?,
        tag: String? = null,
        subTag: String? = null,
        containerHashId: String? = null,
        executeCount: Int?,
        jobId: String?,
        stepId: String?,
        reverse: Boolean?
    ): QueryLogs {
        val startTime = System.currentTimeMillis()
        val (queryLogs, index) = getQueryLogs(
            buildId = buildId,
            containerHashId = containerHashId,
            tag = tag,
            subTag = subTag,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
        logger.info("[$index|$buildId|$tag|$subTag|$containerHashId|$executeCount] doQueryInitLogs")
        if (index.isNullOrBlank()) return queryLogs
        try {
            val pageHits = luceneClient.search(
                index,
                luceneQuery(
                    buildId = buildId,
                    debug = debug,
                    logType = logType,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = containerHashId,
                    executeCount = executeCount,
                    jobId = jobId,
                    stepId = stepId,
                    size = Constants.NORMAL_MAX_LINES,
                    reverse = reverse == true
                )
            )
            logger.info("logs query time cost: ${System.currentTimeMillis() - startTime}")
            queryLogs.logs.addAll(pageHits.logs)
            queryLogs.hasMore = pageHits.totalHits > pageHits.logs.size
        } catch (ignore: Exception) {
            logger.error("Query init logs failed because of ${ignore.javaClass}. buildId: $buildId", ignore)
            queryLogs.status = LogStatus.FAIL.status
            queryLogs.finished = true
            queryLogs.hasMore = false
        }
        return queryLogs
    }

    private fun doQueryLogsAfterLine(
        buildId: String,
        start: Long,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?
    ): QueryLogs {
        val (moreLogs, index) = getQueryLogs(
            buildId = buildId,
            containerHashId = containerHashId,
            tag = tag,
            subTag = subTag,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
        logger.info("[$index|$buildId|$tag|$subTag|$containerHashId|$executeCount] doQueryLogsAfterLine")
        if (index.isNullOrBlank()) return moreLogs
        try {
            val startTime = System.currentTimeMillis()
            val pageHits = luceneClient.search(
                index,
                luceneQuery(
                    buildId = buildId,
                    debug = debug,
                    logType = logType,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = containerHashId,
                    executeCount = executeCount,
                    jobId = jobId,
                    stepId = stepId,
                    startLineNo = start,
                    size = Constants.NORMAL_MAX_LINES
                )
            )

            logger.info("logs query time cost: ${System.currentTimeMillis() - startTime}")
            moreLogs.logs.addAll(pageHits.logs)
            moreLogs.hasMore = pageHits.totalHits > pageHits.logs.size
        } catch (ignore: Exception) {
            logger.warn("Query after logs failed because of ${ignore.javaClass}. buildId: $buildId", ignore)
            moreLogs.status = LogStatus.FAIL.status
            moreLogs.finished = true
            moreLogs.hasMore = false
        }
        return moreLogs
    }

    private fun doQueryLogsBeforeLine(
        buildId: String,
        before: Long,
        size: Int,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?
    ): QueryLogs {
        val (queryLogs, index) = getQueryLogs(
            buildId = buildId,
            containerHashId = containerHashId,
            tag = tag,
            subTag = subTag,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
        logger.info("[$index|$buildId|$tag|$subTag|$containerHashId|$executeCount] doQueryLogsBeforeLine")
        if (index.isNullOrBlank()) return queryLogs

        try {
            val startTime = System.currentTimeMillis()
            val pageHits = luceneClient.search(
                index,
                luceneQuery(
                    buildId = buildId,
                    debug = debug,
                    logType = logType,
                    tag = tag,
                    subTag = subTag,
                    containerHashId = containerHashId,
                    executeCount = executeCount,
                    jobId = jobId,
                    stepId = stepId,
                    endLineNo = before,
                    size = size,
                    reverse = true
                )
            )
            pageHits.logs.reverse()
            logger.info("logs query time cost: ${System.currentTimeMillis() - startTime}")
            queryLogs.logs.addAll(pageHits.logs)
            queryLogs.hasMore = pageHits.totalHits > pageHits.logs.size
        } catch (ignore: Exception) {
            logger.error("Query before logs failed because of ${ignore.javaClass}. buildId: $buildId", ignore)
            queryLogs.status = LogStatus.FAIL.status
            queryLogs.finished = true
            queryLogs.hasMore = false
        }
        return queryLogs
    }

    private fun getQueryLogs(
        buildId: String,
        containerHashId: String?,
        tag: String?,
        subTag: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?
    ): Pair<QueryLogs, String?> {
        val logStatus = logStatusService.isFinish(
            buildId = buildId,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
        val indexName = indexService.getBuildIndexName(buildId)
        val subTags = tag?.let { logTagService.getSubTags(buildId, it) }
        // 行号仍是初始值时索引目录还没落下，不能当成已清理。
        // 已经写过日志但热目录和冷目录都不在，才是清理任务删掉了。
        val indexReady = !indexName.isNullOrBlank() && luceneClient.indexExists(indexName)
        val hadLogs = indexService.getLastLineNum(buildId) > 1L
        val cleaned = indexName.isNullOrBlank() || (!indexReady && hadLogs)
        val (status, msg) = if (cleaned) {
            Pair(
                LogStatus.CLEAN,
                I18nUtil.getCodeLanMessage(LogMessageCode.LOG_INDEX_HAS_BEEN_CLEANED)
            )
        } else {
            Pair(LogStatus.SUCCEED, null)
        }
        return Pair(
            QueryLogs(
                buildId = buildId,
                finished = logStatus,
                status = status.status,
                subTags = subTags,
                message = msg
            ),
            indexName
        )
    }

    private fun doAddMultiLines(logMessages: List<LogMessageWithLineNo>, buildId: String): Int {
        val startTime = System.currentTimeMillis()
        val logDocuments = logMessages.map {
            LuceneIndexUtils.getDocumentObject(buildId, it)
        }
        val lines = luceneClient.indexBatchLog(
            buildId = buildId,
            documents = logDocuments,
            deterministicId = indexService.isLineNumReliable(buildId)
        )
        val endTime = System.currentTimeMillis()
        logger.info("[$buildId] it takes ${(endTime - startTime)} ms to do add $lines lines in lucene file.")
        return lines
    }

    private fun addLineNo(buildId: String, logMessages: List<LogMessage>): List<LogMessageWithLineNo> {
        val normalizedMessages = BuildLogPrinter.expandMultilineMarkerMessages(logMessages)
        val lineNum = indexService.getAndAddLineNum(buildId, normalizedMessages.size)
        if (lineNum == null) {
            logger.error("Got null logIndex from indexService, buildId: $buildId")
            return emptyList()
        }

        if (lineNum >= indexMaxSize) {
            logger.warn("Number of build's log lines is limited, buildId: $buildId")
            return emptyList()
        }

        // 在map循环中收集需要保存的subTag，避免额外的filter循环
        val tagSubTagsMap = mutableMapOf<String, MutableSet<String>>()

        var startLineNum: Long = lineNum
        val result = normalizedMessages.map {
            // 收集非空的subTag
            if (!it.subTag.isNullOrBlank()) {
                tagSubTagsMap.getOrPut(it.tag) { mutableSetOf() }.add(it.subTag!!)
            }

            val timestamp = if (it.timestamp == 0L) {
                System.currentTimeMillis()
            } else {
                it.timestamp
            }
            LogMessageWithLineNo(
                tag = it.tag,
                subTag = it.subTag,
                containerHashId = it.containerHashId,
                message = it.message,
                timestamp = timestamp,
                logType = it.logType,
                lineNo = startLineNum++,
                executeCount = it.executeCount,
                jobId = it.jobId,
                stepId = it.stepId
            )
        }

        // 循环后统一保存subTag到缓存
        if (tagSubTagsMap.isNotEmpty()) {
            tagSubTagsMap.forEach { (tag, subTags) ->
                subTags.forEach { subTag ->
                    logTagService.saveSubTag(buildId, tag, subTag)
                }
            }
        }

        return result
    }

    private fun prepareIndex(buildId: String): Boolean {
        val index = indexService.getIndexName(buildId)
        luceneClient.ensureIndex(index)
        indexCache.put(index, true)
        return true
    }

    private fun luceneQuery(
        buildId: String,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?,
        startLineNo: Long? = null,
        endLineNo: Long? = null,
        size: Int = Constants.NORMAL_MAX_LINES,
        reverse: Boolean = false
    ): LuceneLogQuery {
        return LuceneLogQuery(
            buildId = buildId,
            debug = debug,
            logType = logType,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId,
            startLineNo = startLineNo,
            endLineNo = endLineNo,
            size = size,
            reverse = reverse
        )
    }
}
