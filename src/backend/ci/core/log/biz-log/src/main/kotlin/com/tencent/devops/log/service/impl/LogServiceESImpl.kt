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
import com.tencent.devops.common.api.exception.ExecuteException
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.es.client.LogClient
import com.tencent.devops.common.log.constant.LogMessageCode.LOG_INDEX_HAS_BEEN_CLEANED
import com.tencent.devops.common.log.pojo.EndPageQueryLogs
import com.tencent.devops.common.log.pojo.LogLine
import com.tencent.devops.common.log.pojo.PageQueryLogs
import com.tencent.devops.common.log.pojo.QueryLogs
import com.tencent.devops.common.log.pojo.enums.LogStatus
import com.tencent.devops.common.log.pojo.enums.LogType
import com.tencent.devops.common.log.pojo.message.LogMessage
import com.tencent.devops.common.log.pojo.message.LogMessageWithLineNo
import com.tencent.devops.common.log.utils.BuildLogPrinter
import com.tencent.devops.common.redis.RedisLock
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.common.es.ESClient
import com.tencent.devops.log.configuration.LogBulkProperties
import com.tencent.devops.log.configuration.LogESOptimizationProperties
import com.tencent.devops.log.event.LogOriginEvent
import com.tencent.devops.log.event.LogStatusEvent
import com.tencent.devops.log.event.LogStorageEvent
import com.tencent.devops.log.util.LogTrafficKey
import com.tencent.devops.log.jmx.CreateIndexBean
import com.tencent.devops.log.jmx.LogStorageBean
import com.tencent.devops.log.service.BuildLogPrintService
import com.tencent.devops.log.service.BulkOfferResult
import com.tencent.devops.log.service.IndexService
import com.tencent.devops.log.service.LogBulkAggregator
import com.tencent.devops.log.service.LogService
import com.tencent.devops.log.service.LogStatusService
import com.tencent.devops.log.service.LogStorageDegradeSwitcher
import com.tencent.devops.log.service.LogTagService
import com.tencent.devops.common.log.constant.Constants
import com.tencent.devops.log.util.ESIndexUtils
import com.tencent.devops.log.util.IndexNameUtils
import com.tencent.devops.log.util.LogDownloadHeader
import java.io.IOException
import java.sql.Date
import java.text.SimpleDateFormat
import java.util.concurrent.TimeUnit
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.StreamingOutput
import kotlin.math.ceil
import org.elasticsearch.ElasticsearchStatusException
import org.elasticsearch.action.admin.indices.open.OpenIndexRequest
import org.elasticsearch.action.bulk.BulkRequest
import org.elasticsearch.action.index.IndexRequest
import org.elasticsearch.action.search.ClearScrollRequest
import org.elasticsearch.action.search.SearchRequest
import org.elasticsearch.action.search.SearchScrollRequest
import org.elasticsearch.client.HttpAsyncResponseConsumerFactory.HeapBufferedResponseConsumerFactory
import org.elasticsearch.client.RequestOptions
import org.elasticsearch.client.core.CountRequest
import org.elasticsearch.client.indices.CreateIndexRequest
import org.elasticsearch.client.indices.GetIndexRequest
import org.elasticsearch.core.TimeValue
import org.elasticsearch.index.query.BoolQueryBuilder
import org.elasticsearch.index.query.QueryBuilders
import org.elasticsearch.search.SearchHits
import org.elasticsearch.search.builder.SearchSourceBuilder
import org.elasticsearch.search.fetch.subphase.highlight.HighlightBuilder
import org.elasticsearch.search.sort.SortOrder
import org.slf4j.LoggerFactory

@Suppress(
    "LongParameterList",
    "LargeClass",
    "TooManyFunctions",
    "NestedBlockDepth",
    "LongMethod",
    "ReturnCount",
    "ComplexMethod"
)
class LogServiceESImpl(
    private val logClient: LogClient,
    private val indexService: IndexService,
    private val logStatusService: LogStatusService,
    private val logTagService: LogTagService,
    private val createIndexBean: CreateIndexBean,
    private val logStorageBean: LogStorageBean,
    private val redisOperation: RedisOperation,
    private val buildLogPrintService: BuildLogPrintService,
    private val logBulkAggregator: LogBulkAggregator,
    private val logStorageDegradeSwitcher: LogStorageDegradeSwitcher,
    private val logBulkProperties: LogBulkProperties,
    private val logESOptimizationProperties: LogESOptimizationProperties = LogESOptimizationProperties()
) : LogService {

    companion object {
        private val logger = LoggerFactory.getLogger(LogServiceESImpl::class.java)
        private const val LONG_SEARCH_TIME: Long = 64000
        private const val SEARCH_TIMEOUT_SECONDS = 60L
        private const val SEARCH_FRAGMENT_SIZE = 100000
        private const val INDEX_CACHE_MAX_SIZE = 100000L
        private const val INDEX_CACHE_EXPIRE_MINUTES = 30L
        private const val INDEX_LOCK_EXPIRE_SECONDS = 10L
        private const val INDEX_STORAGE_WARN_MILLIS = 1000
        private const val DOC_ID_DELIMITER = "_"
    }

    /**
     * 用 buildId 作为 custom routing preference：
     *  - ES 会基于该字符串做 hash，保证同一 buildId 的多次查询稳定命中同一副本，
     *    彻底消除主副本与副本之间因复制延迟 / 段合并差异导致的"条数飘动"；
     *  - 注意 ES 5.x 之后 custom preference 不能以 `_` 开头（会被识别为预设关键字），
     *    且 `_local|customKey` 这种组合写法已不被支持，否则会触发 IllegalArgumentException。
     */
    private fun routingPreference(buildId: String): String =
        if (buildId.startsWith("_")) "b_$buildId" else buildId

    private fun newSearchRequest(
        index: String,
        buildId: String,
        clusterName: String?
    ): SearchRequest {
        val request = SearchRequest(index).preference(routingPreference(buildId))
        if (logESOptimizationProperties.shouldUseRouting(clusterName, index)) {
            request.routing(buildId)
        }
        return request
    }

    private fun newCountRequest(
        index: String,
        buildId: String,
        clusterName: String?
    ): CountRequest {
        val request = CountRequest(index).preference(routingPreference(buildId))
        if (logESOptimizationProperties.shouldUseRouting(clusterName, index)) {
            request.routing(buildId)
        }
        return request
    }

    /**
     * 统一日志排序：先按 timestamp，再按 lineNo。
     * lineNo 由 indexService 全局自增 + 写入侧幂等 _id 共同保证
     * `(buildId, executeCount, lineNo)` 唯一，所以 (timestamp, lineNo)
     * 在单次构建维度下天然稳定，不需要额外 tiebreaker。
     */
    private fun applyDefaultSort(
        source: SearchSourceBuilder,
        order: SortOrder = SortOrder.ASC
    ): SearchSourceBuilder = source.sort("timestamp", order).sort("lineNo", order)

    private val indexCache = Caffeine.newBuilder()
        .maximumSize(INDEX_CACHE_MAX_SIZE)
        .expireAfterAccess(INDEX_CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES)
        .build<String/*BuildId*/, Boolean/*Has created the index*/>()

    override fun addLogEvent(event: LogOriginEvent) {
        val logMessage = addLineNo(event.buildId, event.logs)
        if (logMessage.isEmpty()) {
            return
        }
        // 兼容开关：关闭聚合直写时，保持历史「origin → storage」双队列行为
        if (!logBulkProperties.enabled) {
            dispatchToStorage(event, logMessage)
            return
        }
        val trafficKey = LogTrafficKey.of(event.projectId, event.buildId)
        // 熔断开启时直接降级到 storage，避免继续打满 ES
        if (logStorageDegradeSwitcher.shouldDegrade(trafficKey)) {
            dispatchToStorage(event, logMessage)
            logStorageDegradeSwitcher.recordDegrade()
            logStorageBean.degradeToStorage()
            return
        }
        try {
            prepareIndex(event.buildId)
            val result = writeLogsByAggregator(event.buildId, logMessage)
            if (result.success) {
                logStorageDegradeSwitcher.recordSuccess(result.elapseMs, trafficKey)
                logStorageBean.batchWrite(result.elapseMs, true)
                logStorageBean.directWrite(true)
                return
            }
            logStorageDegradeSwitcher.recordFailure(result.elapseMs, trafficKey)
            logStorageBean.batchWrite(result.elapseMs, false)
            logStorageBean.directWrite(false)
            logger.warn(
                "[{}] Direct ES write failed, degrade to storage queue: {}",
                event.buildId,
                result.message
            )
        } catch (ignore: Exception) {
            logStorageDegradeSwitcher.recordFailure(0, trafficKey)
            logStorageBean.directWrite(false)
            logger.warn(
                "[${event.buildId}] Direct ES write exception, degrade to storage queue",
                ignore
            )
        }
        dispatchToStorage(event, logMessage)
        logStorageDegradeSwitcher.recordDegrade()
        logStorageBean.degradeToStorage()
    }

    override fun addBatchLogEvent(event: LogStorageEvent) {
        val currentEpoch = System.currentTimeMillis()
        var success = false
        try {
            prepareIndex(event.buildId)
            if (logBulkProperties.enabled) {
                val result = writeLogsByAggregator(event.buildId, event.logs)
                if (!result.success) {
                    throw ExecuteException(
                        "None of lines is inserted successfully to ES " +
                            "[${event.buildId}|${event.retryTime}] reason=${result.message}"
                    )
                }
            } else {
                val logMessages = event.logs
                val buf = mutableListOf<LogMessageWithLineNo>()
                logMessages.forEach {
                    buf.add(it)
                    if (buf.size == Constants.BULK_BUFFER_SIZE) {
                        if (doAddMultiLines(buf, event.buildId) == 0) {
                            throw ExecuteException(
                                "None of lines is inserted successfully to ES " +
                                    "[${event.buildId}|${event.retryTime}]"
                            )
                        } else {
                            buf.clear()
                        }
                    }
                }
                if (buf.isNotEmpty()) {
                    if (doAddMultiLines(buf, event.buildId) == 0) {
                        throw ExecuteException(
                            "None of lines is inserted successfully to ES [${event.buildId}|${event.retryTime}]"
                        )
                    }
                }
            }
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

    private fun dispatchToStorage(event: LogOriginEvent, logMessage: List<LogMessageWithLineNo>) {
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

    private fun writeLogsByAggregator(
        buildId: String,
        logMessages: List<LogMessageWithLineNo>
    ): BulkOfferResult {
        val index = indexService.getIndexName(buildId)
        val client = logClient.hashClient(buildId)
        val deterministicId = indexService.isLineNumReliable(buildId)
        val requests = ArrayList<IndexRequest>(logMessages.size)
        var approxBytes = 0L
        logMessages.forEach { logMessage ->
            val indexRequest = genIndexRequest(
                buildId = buildId,
                logMessage = logMessage,
                index = index,
                deterministicId = deterministicId,
                clusterName = client.clusterName
            )
            if (indexRequest != null) {
                requests.add(indexRequest)
                approxBytes += (logMessage.message.length * 2L).coerceAtLeast(64L)
            }
        }
        if (requests.isEmpty()) {
            return BulkOfferResult(success = false, elapseMs = 0, message = "no valid index requests")
        }
        val result = logBulkAggregator.offer(
            client = client,
            buildId = buildId,
            requests = requests,
            approxBytes = approxBytes,
            timeoutMs = logBulkProperties.writeTimeoutMs
        )
        // 仅在真正发生 ES 写尝试时反馈集群健康：本地背压(队列满/无有效请求)elapseMs=0 不计入，避免误熔断集群
        if (result.success || result.elapseMs > 0) {
            logClient.reportWriteResult(client.clusterName, result.success, result.elapseMs)
        }
        return result
    }

    override fun updateLogStatus(event: LogStatusEvent) {
        with(event) {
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
            val query = getQuery(
                buildId = buildId,
                debug = debug,
                logType = logType,
                tag = tag,
                subTag = subTag,
                containerHashId = containerHashId,
                executeCount = executeCount,
                jobId = jobId,
                stepId = stepId
            ).filter(QueryBuilders.rangeQuery("lineNo").gte(start).lte(end))

            val sortOrder = if (fromStart) SortOrder.ASC else SortOrder.DESC
            val client = logClient.hashClient(buildId)
            val searchRequest = newSearchRequest(index, buildId, client.clusterName)
                .source(
                    applyDefaultSort(
                        SearchSourceBuilder()
                            .query(query)
                            .highlighter(
                                HighlightBuilder().preTags("\u001b[31m").postTags("\u001b[0m")
                                    .field("message").fragmentSize(SEARCH_FRAGMENT_SIZE)
                            )
                            .docValueField("lineNo")
                            .docValueField("timestamp")
                            .size(num)
                            .timeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS)),
                        sortOrder
                    )
                )
            queryLogs.logs = searchByClient(client, searchRequest)
            if (!fromStart) {
                queryLogs.logs.reverse()
            }
//            if (queryLogs.logs.isEmpty()) queryLogs.status = LogStatus.EMPTY.status
        } catch (e: ElasticsearchStatusException) {
            handleSearchStatusException(buildId, "queryLogsBetweenLines", queryLogs, e)
        } catch (ignore: Exception) {
            logger.warn(
                "Query more logs between lines failed because of ${ignore.javaClass}. buildId: $buildId",
                ignore
            )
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
            end = end,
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
        val (_, index) = getQueryLogs(
            buildId = buildId,
            containerHashId = containerHashId,
            tag = tag,
            subTag = subTag,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
        if (index.isNullOrBlank()) return Response.status(Response.Status.NOT_FOUND).build()
        val query = getQuery(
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

        val scrollClient = logClient.hashClient(buildId)
        val searchRequest = newSearchRequest(index, buildId, scrollClient.clusterName)
            .source(
                applyDefaultSort(
                    SearchSourceBuilder()
                        .query(query)
                        .docValueField("lineNo")
                        .docValueField("timestamp")
                        .size(Constants.SCROLL_MAX_LINES)
                )
            ).scroll(TimeValue(LONG_SEARCH_TIME))

        var scrollResp = try {
            scrollClient.restClient.search(searchRequest, RequestOptions.DEFAULT)
        } catch (ignore: IOException) {
            scrollClient.restClient.search(searchRequest, genLargeSearchOptions())
        }

        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss:SSS")
        // 一边读一边流式下载
        val fileStream = StreamingOutput { output ->
            var scrollId: String? = scrollResp.scrollId
            try {
                do {
                    val sb = StringBuilder()
                    scrollResp.hits.hits.forEach { searchHit ->
                        val sourceMap = searchHit.sourceAsMap

                        val logLine = LogLine(
                            lineNo = sourceMap["lineNo"].toString().toLong(),
                            timestamp = sourceMap["timestamp"].toString().toLong(),
                            message = sourceMap["message"].toString().removePrefix("\u001b[31m")
                                .removePrefix("\u001b[1m").replace(
                                    "\u001B[m",
                                    ""
                                ).removeSuffix("\u001b[m"),
                            priority = Constants.DEFAULT_PRIORITY_NOT_DELETED,
                            containerHashId = sourceMap["containerHashId"]?.toString(),
                            stepId = sourceMap["stepId"]?.toString()
                        )
                        val dateTime = sdf.format(Date(logLine.timestamp))
                        val str = "$dateTime : ${logLine.message}" + System.lineSeparator()
                        sb.append(str)
                    }
                    output.write(sb.toString().toByteArray())
                    output.flush()
                    scrollResp = scrollClient.restClient.scroll(
                        SearchScrollRequest(scrollResp.scrollId).scroll(TimeValue(LONG_SEARCH_TIME)),
                        RequestOptions.DEFAULT
                    )
                    scrollId = scrollResp.scrollId
                } while (scrollResp.hits.hits.isNotEmpty())
            } finally {
                clearScrollQuietly(scrollClient, scrollId)
            }
        }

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
        return doGetEndLogs(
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
        var (queryLogs, index) = getQueryLogs(
            buildId = buildId,
            containerHashId = containerHashId,
            tag = tag,
            subTag = subTag,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
        if (index.isNullOrBlank()) return PageQueryLogs(
            buildId = queryLogs.buildId,
            finished = queryLogs.finished,
            timeUsed = queryLogs.timeUsed,
            logs = null,
            status = queryLogs.status
        )
        var logSize = 0L
        try {
            queryLogs = doQueryInitLogsPage(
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
            logSize = getLogSize(
                index = index,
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
//            if (queryLogs.logs.isEmpty()) queryLogs.status = LogStatus.EMPTY.status
        } catch (e: ElasticsearchStatusException) {
            handleSearchStatusException(buildId, "queryInitLogsPage", queryLogs, e)
        } catch (ignore: Throwable) {
            logger.warn("Query init logs failed because of ${ignore.javaClass}. buildId: $buildId", ignore)
            queryLogs.status = LogStatus.FAIL.status
        }

        return PageQueryLogs(
            buildId = queryLogs.buildId,
            finished = queryLogs.finished,
            logs = Page(
                count = logSize,
                page = page,
                pageSize = pageSize,
                totalPages = ceil((logSize + 0.0) / pageSize).toInt(),
                records = queryLogs.logs
            ),
            timeUsed = queryLogs.timeUsed,
            status = queryLogs.status
        )
    }

    override fun reopenIndex(buildId: String): Boolean {
        logger.info("Reopen Index - $buildId")
        val index = indexService.getIndexName(buildId)
        return openIndex(buildId, index)
    }

    private fun openIndex(buildId: String, index: String): Boolean {
        logger.info("[$buildId|$index] Start to open the index")
        return logClient.hashClient(buildId).restClient.indices()
            .open(OpenIndexRequest(index), RequestOptions.DEFAULT)
            .isAcknowledged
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

        val boolQuery = QueryBuilders.boolQuery()
        if (page != -1 && pageSize != -1) {
            val endLineNo = pageSize * page
            val beginLineNo = endLineNo - pageSize + 1
            boolQuery.filter(QueryBuilders.rangeQuery("lineNo").gte(beginLineNo).lte(endLineNo))
        }

        val query = getQuery(
            buildId = buildId,
            debug = debug,
            logType = logType,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        ).filter(boolQuery)

        val scrollClient = logClient.hashClient(buildId)
        val searchRequest = newSearchRequest(index, buildId, scrollClient.clusterName)
            .source(
                applyDefaultSort(
                    SearchSourceBuilder()
                        .query(query)
                        .docValueField("lineNo")
                        .docValueField("timestamp")
                        .size(pageSize)
                        .timeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS))
                )
            )
            .scroll(TimeValue(LONG_SEARCH_TIME))

        var searchResponse = try {
            scrollClient.restClient.search(searchRequest, RequestOptions.DEFAULT)
        } catch (ignore: IOException) {
            scrollClient.restClient.search(searchRequest, genLargeSearchOptions())
        }
        var scrollId: String? = searchResponse.scrollId
        try {
            do {
                queryLogs.logs.addAll(parseResponse(searchResponse.hits))
                searchResponse = scrollClient.restClient.scroll(
                    SearchScrollRequest(searchResponse.scrollId).scroll(TimeValue(LONG_SEARCH_TIME)),
                    RequestOptions.DEFAULT
                )
                scrollId = searchResponse.scrollId
            } while (searchResponse.hits.hits.isNotEmpty())
        } finally {
            // 显式释放 scroll context，避免在并发量大时堆积导致 ES "too many open scroll contexts"
            clearScrollQuietly(scrollClient, scrollId)
        }

//        if (queryLogs.logs.isEmpty()) queryLogs.status = LogStatus.EMPTY.status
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
            val query = getQuery(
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
            // 直接 DESC 取最后 size 条，避免老逻辑"先 count 算 start 再 ASC 搜"的两步操作，
            // 也规避了原本 scroll() 参数其实没用到、仅设置了 scroll TTL 的死代码
            val client = logClient.hashClient(buildId)
            val searchRequest = newSearchRequest(index, buildId, client.clusterName)
                .source(
                    applyDefaultSort(
                        SearchSourceBuilder()
                            .query(query)
                            .docValueField("lineNo")
                            .docValueField("timestamp")
                            .size(size)
                            .trackTotalHitsUpTo(size + 1)
                            .timeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS)),
                        SortOrder.DESC
                    )
                )
            val response = try {
                client.restClient.search(searchRequest, RequestOptions.DEFAULT)
            } catch (ignore: IOException) {
                client.restClient.search(searchRequest, genLargeSearchOptions())
            }
            val logs = parseResponse(response.hits)
            logs.reverse()
            queryLogs.logs = logs
            val totalHits = response.hits.totalHits?.value ?: logs.size.toLong()
            queryLogs.hasMore = totalHits > logs.size
            return queryLogs
        } catch (e: ElasticsearchStatusException) {
            handleSearchStatusException(buildId, "doGetEndLogs", queryLogs, e)
        } catch (ignore: Throwable) {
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
            val startTime = System.currentTimeMillis()
            val boolQueryBuilder = getQuery(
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
            logger.info(
                "[$index|$buildId|$tag|$subTag|$containerHashId|$executeCount] " +
                        "doQueryInitLogs get the query builder: $boolQueryBuilder"
            )
            val sortOrder = if (reverse == true) SortOrder.DESC else SortOrder.ASC

            // trackTotalHits 让本次 search 同时返回精确的命中总数，省掉额外的 count 请求，
            // 也保证 hasMore 的判断和 logs 来自同一时刻、同一副本，结果完全一致。
            val client = logClient.hashClient(buildId)
            val searchRequest = newSearchRequest(index, buildId, client.clusterName)
                .source(
                    applyDefaultSort(
                        SearchSourceBuilder()
                            .query(boolQueryBuilder)
                            .docValueField("lineNo")
                            .docValueField("timestamp")
                            .size(Constants.NORMAL_MAX_LINES)
                            .trackTotalHitsUpTo(Constants.NORMAL_MAX_LINES + 1)
                            .timeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS)),
                        sortOrder
                    )
                )
            val response = try {
                client.restClient.search(searchRequest, RequestOptions.DEFAULT)
            } catch (ignore: IOException) {
                client.restClient.search(searchRequest, genLargeSearchOptions())
            }
            queryLogs.logs = parseResponse(response.hits)
            val totalHits = response.hits.totalHits?.value ?: queryLogs.logs.size.toLong()
            logger.info("logs query time cost: ${System.currentTimeMillis() - startTime}")
//            if (queryLogs.logs.isEmpty()) queryLogs.status = LogStatus.EMPTY.status
            queryLogs.hasMore = totalHits > queryLogs.logs.size
        } catch (e: ElasticsearchStatusException) {
            handleSearchStatusException(buildId, "doQueryInitLogs", queryLogs, e)
        } catch (ignore: Throwable) {
            logger.warn("Query init logs failed because of ${ignore.javaClass}. buildId: $buildId", ignore)
            queryLogs.status = LogStatus.FAIL.status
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
            val startTime = System.currentTimeMillis()
            val boolQueryBuilder = getQuery(
                buildId = buildId,
                debug = debug,
                logType = logType,
                tag = tag,
                subTag = subTag,
                containerHashId = containerHashId,
                executeCount = executeCount,
                jobId = jobId,
                stepId = stepId
            ).filter(QueryBuilders.rangeQuery("lineNo").gte(start))

            logger.info(
                "[$index|$buildId|$tag|$subTag|$containerHashId|$executeCount] " +
                        "doQueryLogsAfterLine get the query builder: $boolQueryBuilder"
            )

            // after 是"从某个 lineNo 开始向后取一批日志，前端按 hasMore 自驱滚动"，
            // 不需要服务端维持 scroll 上下文；改为单次 search + trackTotalHits，
            // 避免 scroll 跨请求时副本切换 / 排序键并列 / scroll context 过期 / 失败被吞
            // 等一系列导致"条数持续变化"的问题。
            val client = logClient.hashClient(buildId)
            val searchRequest = newSearchRequest(index, buildId, client.clusterName)
                .source(
                    applyDefaultSort(
                        SearchSourceBuilder()
                            .query(boolQueryBuilder)
                            .docValueField("lineNo")
                            .docValueField("timestamp")
                            .size(Constants.NORMAL_MAX_LINES)
                            .trackTotalHitsUpTo(Constants.NORMAL_MAX_LINES + 1)
                            .timeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS))
                    )
                )

            val searchResponse = try {
                client.restClient.search(searchRequest, RequestOptions.DEFAULT)
            } catch (ignore: IOException) {
                client.restClient.search(searchRequest, genLargeSearchOptions())
            }

            queryLogs.logs = parseResponse(searchResponse.hits)
            // hasMore 直接取自本次响应的 totalHits，和 logs 同源，杜绝两次请求之间的飘移
            val totalAfter = searchResponse.hits.totalHits?.value ?: queryLogs.logs.size.toLong()
            queryLogs.hasMore = totalAfter > queryLogs.logs.size

            logger.info("logs query time cost: ${System.currentTimeMillis() - startTime}")
        } catch (e: ElasticsearchStatusException) {
            handleSearchStatusException(buildId, "doQueryLogsAfterLine", queryLogs, e)
        } catch (ignore: Throwable) {
            logger.warn("Query after logs failed because of ${ignore.javaClass}. buildId: $buildId", ignore)
            queryLogs.status = LogStatus.FAIL.status
            queryLogs.finished = true
            queryLogs.hasMore = false
        }
        return queryLogs
    }

    private fun doQueryLogsBeforeLine(
        buildId: String,
        end: Long,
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
        if (index.isNullOrBlank()) return queryLogs
        try {
            val startTime = System.currentTimeMillis()
            val boolQueryBuilder = getQuery(
                buildId = buildId,
                debug = debug,
                logType = logType,
                tag = tag,
                subTag = subTag,
                containerHashId = containerHashId,
                executeCount = executeCount,
                jobId = jobId,
                stepId = stepId
            ).filter(QueryBuilders.rangeQuery("lineNo").lte(end))
            logger.info(
                "[$index|$buildId|$tag|$subTag|$containerHashId|$executeCount] " +
                        "doQueryLogsBeforeLine get the query builder: $boolQueryBuilder"
            )

            // 直接 DESC 排序拉最后 size 条，避免"先 count 再算 start 再 ASC search"两步操作，
            // 也避免重复文档导致旧逻辑里的 start 计算误差。
            val client = logClient.hashClient(buildId)
            val searchRequest = newSearchRequest(index, buildId, client.clusterName)
                .source(
                    applyDefaultSort(
                        SearchSourceBuilder()
                            .query(boolQueryBuilder)
                            .docValueField("lineNo")
                            .docValueField("timestamp")
                            .size(size)
                            .trackTotalHitsUpTo(size + 1)
                            .timeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS)),
                        SortOrder.DESC
                    )
                )

            val response = try {
                client.restClient.search(searchRequest, RequestOptions.DEFAULT)
            } catch (ignore: IOException) {
                client.restClient.search(searchRequest, genLargeSearchOptions())
            }
            val logs = parseResponse(response.hits)
            // DESC 拉取后翻转回 ASC，返回给前端的语义保持不变
            logs.reverse()
            queryLogs.logs = logs
            val totalBefore = response.hits.totalHits?.value ?: logs.size.toLong()
            queryLogs.hasMore = totalBefore > logs.size
            logger.info("logs query time cost: ${System.currentTimeMillis() - startTime}")
        } catch (e: ElasticsearchStatusException) {
            handleSearchStatusException(buildId, "doQueryLogsBeforeLine", queryLogs, e)
        } catch (ignore: Throwable) {
            logger.warn("Query before logs failed because of ${ignore.javaClass}. buildId: $buildId", ignore)
            queryLogs.status = LogStatus.FAIL.status
            queryLogs.finished = true
            queryLogs.hasMore = false
        }
        return queryLogs
    }

    private fun searchByClient(client: ESClient, searchRequest: SearchRequest): MutableList<LogLine> {
        val searchResponse = try {
            client.restClient.search(searchRequest, RequestOptions.DEFAULT)
        } catch (ignore: IOException) {
            client.restClient.search(searchRequest, genLargeSearchOptions())
        }
        return parseResponse(searchResponse.hits)
    }

    private fun parseResponse(hits: SearchHits): MutableList<LogLine> {
        val logs = mutableListOf<LogLine>()
        hits.forEach { searchHitFields ->
            val sourceMap = searchHitFields.sourceAsMap
            val ln = sourceMap["lineNo"].toString().toLong()
            val t = sourceMap["tag"]?.toString() ?: ""
            val logLine = LogLine(
                lineNo = ln,
                timestamp = sourceMap["timestamp"].toString().toLong(),
                message = sourceMap["message"].toString(),
                priority = Constants.DEFAULT_PRIORITY_NOT_DELETED,
                tag = t,
                subTag = sourceMap["subTag"]?.toString() ?: "",
                jobId = sourceMap["jobId"]?.toString() ?: "",
                executeCount = sourceMap["executeCount"]?.toString()?.toInt() ?: 1,
                containerHashId = sourceMap["containerHashId"]?.toString() ?: "",
                stepId = sourceMap["stepId"]?.toString() ?: ""
            )
            logs.add(logLine)
        }
        return logs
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
        val finished = logStatusService.isFinish(
            buildId = buildId,
            tag = tag,
            subTag = subTag,
            containerHashId = containerHashId,
            executeCount = executeCount,
            jobId = jobId,
            stepId = stepId
        )
        val indexName = indexService.getBuildIndexName(buildId)
        val (status, msg) = if (indexName.isNullOrBlank() || !isExistIndex(buildId, indexName)) {
            Pair(
                LogStatus.CLEAN,
                I18nUtil.getCodeLanMessage(LOG_INDEX_HAS_BEEN_CLEANED)
            )
        } else {
            Pair(LogStatus.SUCCEED, null)
        }
        val subTags = tag?.let { logTagService.getSubTags(buildId, it) }
        return Pair(
            QueryLogs(
                buildId = buildId,
                finished = finished,
                status = status.status,
                subTags = subTags,
                message = msg
            ),
            indexName
        )
    }

    private fun getLogSize(
        index: String,
        buildId: String,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        start: Long? = null,
        end: Long? = null,
        jobId: String?,
        stepId: String?
    ): Long {
        val query = getQuery(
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
        if (start != null) query.filter(QueryBuilders.rangeQuery("lineNo").gte(start))
        if (end != null) query.filter(QueryBuilders.rangeQuery("lineNo").lte(end))
        val client = logClient.hashClient(buildId)
        val countRequest = newCountRequest(index, buildId, client.clusterName).query(query)
        val countResponse = client.restClient.count(countRequest, RequestOptions.DEFAULT)
        return countResponse.count
    }

    /**
     * 统一处理 ES 查询异常，避免出现"已知关键字命中状态置位，未识别异常被静默吞掉"
     * 导致前端拿到 SUCCEED + 空 logs 的假象。
     */
    private fun handleSearchStatusException(
        buildId: String,
        scenario: String,
        queryLogs: QueryLogs,
        e: ElasticsearchStatusException
    ) {
        val exString = e.toString()
        when {
            exString.contains("index_closed_exception") -> {
                logger.warn("[$buildId] Can't search because of index_closed_exception", e)
                queryLogs.status = LogStatus.CLOSED.status
            }
            exString.contains("Too Many Requests") -> {
                logger.warn("[$buildId] Too many query requests", e)
                queryLogs.status = LogStatus.FAIL.status
            }
            else -> {
                logger.warn("[$buildId][$scenario] Query failed by ElasticsearchStatusException", e)
                queryLogs.status = LogStatus.FAIL.status
            }
        }
    }

    private fun clearScrollQuietly(client: ESClient, scrollId: String?) {
        if (scrollId.isNullOrBlank()) return
        try {
            val clearRequest = ClearScrollRequest()
            clearRequest.addScrollId(scrollId)
            client.restClient.clearScroll(clearRequest, RequestOptions.DEFAULT)
        } catch (ignore: Exception) {
            logger.warn("Failed to clear scroll context [$scrollId]", ignore)
        }
    }

    private fun doAddMultiLines(logMessages: List<LogMessageWithLineNo>, buildId: String): Int {
        val currentEpoch = System.currentTimeMillis()
        val index = indexService.getIndexName(buildId)
        val bulkClient = logClient.hashClient(buildId)
        val deterministicId = indexService.isLineNumReliable(buildId)
        var lines = 0
        var bulkLines = 0
        val bulkRequest = BulkRequest()
            .timeout(TimeValue.timeValueMillis(bulkClient.requestTimeout))
        for (i in logMessages.indices) {
            val logMessage = logMessages[i]

            val indexRequest = genIndexRequest(
                buildId = buildId,
                logMessage = logMessage,
                index = index,
                deterministicId = deterministicId,
                clusterName = bulkClient.clusterName
            )
            if (indexRequest != null) {
                bulkRequest.add(indexRequest)
                lines++
            }
        }
        try {
            val bulkResponse = bulkClient.restClient.bulk(bulkRequest, RequestOptions.DEFAULT)
            bulkLines = bulkResponse.count()
            return if (bulkResponse.hasFailures()) {
                throw ExecuteException(bulkResponse.buildFailureMessage())
            } else {
                bulkLines
            }
        } catch (ignore: Exception) {
            val exString = ignore.toString()
            if (exString.contains("circuit_breaking_exception")) {
                logger.warn(
                    "$buildId|Add bulk lines failed|$exString, attempting to add index. [$logMessages]",
                    ignore
                )
                val bulkResponse = bulkClient.restClient.bulk(
                    bulkRequest.timeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS)),
                    genLargeSearchOptions()
                )
                bulkLines = bulkResponse.count()
                return if (bulkResponse.hasFailures()) {
                    logger.error(bulkResponse.buildFailureMessage())
                    0
                } else {
                    bulkLines
                }
            } else {
                logger.warn("[$buildId] Add bulk lines failed because of unknown Exception. [$logMessages]", ignore)
                throw ignore
            }
        } finally {
            if (bulkLines != lines) {
                logger.warn("[$buildId] Part of bulk lines failed, lines:$lines, bulkLines:$bulkLines")
            }
            val elapse = System.currentTimeMillis() - currentEpoch
            logStorageBean.bulkRequest(elapse, bulkLines > 0, bulkClient.clusterName)

            // #4265 当日志消息处理时间过长时打印消息内容
            if (elapse >= INDEX_STORAGE_WARN_MILLIS && logMessages.isNotEmpty()) logger.warn(
                "[$buildId] doAddMultiLines spent too much time($elapse) with tag=${logMessages.first().tag}"
            )
        }
    }

    private fun genIndexRequest(
        buildId: String,
        logMessage: LogMessageWithLineNo,
        index: String,
        deterministicId: Boolean = true,
        clusterName: String? = null
    ): IndexRequest? {
        val builder = ESIndexUtils.getDocumentObject(buildId, logMessage)
        return try {
            // 使用确定性 _id 保证 bulk 重试时的写入幂等性，避免出现同 lineNo 的重复文档；
            // 行号高水位丢失时该前提不再成立，必须让 ES 自动生成 _id，否则会覆盖历史日志
            val request = IndexRequest(index)
            if (deterministicId) {
                request.id(buildDocId(buildId, logMessage.executeCount, logMessage.lineNo))
            }
            if (logESOptimizationProperties.shouldUseRouting(clusterName, index)) {
                request.routing(buildId)
            }
            request.source(builder)
        } catch (e: IOException) {
            logger.error("[$buildId] Convert logMessage to es document failure", e)
            null
        } finally {
            builder.close()
        }
    }

    private fun buildDocId(buildId: String, executeCount: Int?, lineNo: Long): String {
        return "$buildId$DOC_ID_DELIMITER${executeCount ?: 1}$DOC_ID_DELIMITER$lineNo"
    }

    private fun addLineNo(buildId: String, logMessages: List<LogMessage>): List<LogMessageWithLineNo> {
        val normalizedMessages = BuildLogPrinter.expandMultilineMarkerMessages(logMessages)
        val lineNum = indexService.getAndAddLineNum(buildId, normalizedMessages.size)
        if (lineNum == null) {
            logger.error("Got null logIndex from indexService, buildId: $buildId")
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
        return if (!checkIndexCreate(buildId, index)) {
            createIndex(buildId, index)
            indexCache.put(index, true)
            true
        } else {
            false
        }
    }

    private fun checkIndexCreate(buildId: String, index: String): Boolean {
        if (indexCache.getIfPresent(index) == true) {
            return true
        }
        val redisLock = RedisLock(redisOperation, "LOG:index:create:lock:key:$index", INDEX_LOCK_EXPIRE_SECONDS)
        try {
            redisLock.lock()
            if (indexCache.getIfPresent(index) == true) {
                return true
            }

            // Check from ES
            if (isExistIndex(buildId, index)) {
                logger.info("[$buildId|$index] the index is already created")
                indexCache.put(index, true)
                return true
            }
            return false
        } finally {
            redisLock.unlock()
        }
    }

    private fun createIndex(buildId: String, index: String): Boolean {
        val createClient = logClient.hashClient(buildId)
        // 提前创建第二天的索引备用
        createESIndex(createClient, IndexNameUtils.getNextIndexName())
        return createESIndex(createClient, index)
    }

    private fun createESIndex(createClient: ESClient, index: String): Boolean {
        logger.info("[$index] Create index")
        var success = false
        val startEpoch = System.currentTimeMillis()
        return try {
            logger.info(
                "[${createClient.clusterName}][$index]|createIndex|: shards[${createClient.shards}]" +
                        " replicas[${createClient.replicas}] shardsPerNode[${createClient.shardsPerNode}]"
            )
            val request = CreateIndexRequest(index)
            if (!logESOptimizationProperties.useTemplateSettings) {
                request.settings(
                    ESIndexUtils.getIndexSettings(
                        shards = createClient.shards,
                        replicas = createClient.replicas,
                        shardsPerNode = createClient.shardsPerNode,
                        refreshInterval = logESOptimizationProperties.resolveRefreshInterval(),
                        queriesCacheEnabled = logESOptimizationProperties.queriesCacheEnabled,
                        codec = logESOptimizationProperties.resolveIndexCodec(createClient.clusterName)
                    )
                )
            }
            request.mapping(
                ESIndexUtils.getTypeMappings(
                    disableKeywordDocValues = logESOptimizationProperties.disableKeywordDocValues
                )
            )
            request.setTimeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS))
            val response = createClient.restClient.indices()
                .create(request, RequestOptions.DEFAULT)
            success = true
            response.isShardsAcknowledged
        } catch (e: IOException) {
            logger.error("BKSystemErrorMonitor|[${createClient.clusterName}] Create index $index failure", e)
            return false
        } finally {
            createIndexBean.execute(System.currentTimeMillis() - startEpoch, success)
        }
    }

    private fun isExistIndex(buildId: String, index: String): Boolean {
        val request = GetIndexRequest(index)
        request.setTimeout(TimeValue.timeValueSeconds(SEARCH_TIMEOUT_SECONDS))
        return logClient.hashClient(buildId).restClient.indices()
            .exists(request, RequestOptions.DEFAULT)
    }

    private fun getQuery(
        buildId: String,
        debug: Boolean,
        logType: LogType?,
        tag: String?,
        subTag: String?,
        containerHashId: String?,
        executeCount: Int?,
        jobId: String?,
        stepId: String?
    ): BoolQueryBuilder {
        val query = QueryBuilders.boolQuery()
        if (!tag.isNullOrBlank()) {
            query.filter(QueryBuilders.termQuery("tag", tag))
        }
        if (!subTag.isNullOrBlank()) {
            query.filter(QueryBuilders.termQuery("subTag", subTag))
        }
        if (!containerHashId.isNullOrBlank()) {
            query.filter(QueryBuilders.termQuery("containerHashId", containerHashId))
        }
        if (!jobId.isNullOrBlank()) {
            query.filter(QueryBuilders.termQuery("jobId", jobId))
        }
        if (!stepId.isNullOrBlank()) {
            query.filter(QueryBuilders.termQuery("stepId", stepId))
        }
        if (logType != null) {
            query.filter(QueryBuilders.termQuery("logType", logType.name))
        }
        if (!debug) {
            query.mustNot(QueryBuilders.termQuery("logType", LogType.DEBUG.name))
        }
        query.filter(QueryBuilders.termQuery("executeCount", executeCount ?: 1))
            .filter(QueryBuilders.termQuery("buildId", buildId))
        return query
    }

    private fun genLargeSearchOptions(): RequestOptions {
        val builder = RequestOptions.DEFAULT.toBuilder()
        builder.setHttpAsyncResponseConsumerFactory(
            HeapBufferedResponseConsumerFactory(Constants.RESPONSE_ENTITY_MAX_SIZE)
        )
        return builder.build()
    }
}
