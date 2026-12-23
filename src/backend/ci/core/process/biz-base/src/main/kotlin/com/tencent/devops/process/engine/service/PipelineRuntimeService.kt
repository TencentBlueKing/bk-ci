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

package com.tencent.devops.process.engine.service

import com.fasterxml.jackson.module.kotlin.readValue
import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.common.api.constant.BUILD_QUEUE
import com.tencent.devops.common.api.constant.SYSTEM
import com.tencent.devops.common.api.enums.BuildReviewType
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.ErrorInfo
import com.tencent.devops.common.api.pojo.ErrorType
import com.tencent.devops.common.api.util.DateTimeUtil
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.api.util.timestampmilli
import com.tencent.devops.common.archive.pojo.ArtifactQualityMetadataAnalytics
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.db.pojo.ARCHIVE_SHARDING_DSL_CONTEXT
import com.tencent.devops.common.event.dispatcher.pipeline.PipelineEventDispatcher
import com.tencent.devops.common.event.enums.ActionType
import com.tencent.devops.common.event.pojo.pipeline.PipelineBuildCancelBroadCastEvent
import com.tencent.devops.common.event.pojo.pipeline.PipelineBuildQueueBroadCastEvent
import com.tencent.devops.common.event.pojo.pipeline.PipelineBuildReviewBroadCastEvent
import com.tencent.devops.common.log.utils.BuildLogPrinter
import com.tencent.devops.common.pipeline.EnvReplacementParser
import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.container.Container
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.container.TriggerContainer
import com.tencent.devops.common.pipeline.container.VMBuildContainer
import com.tencent.devops.common.pipeline.enums.BuildRecordTimeStamp
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.pipeline.pojo.BuildEndInfo
import com.tencent.devops.common.pipeline.enums.EnvControlTaskType
import com.tencent.devops.common.pipeline.enums.StageRunCondition
import com.tencent.devops.common.pipeline.enums.StartType
import com.tencent.devops.common.pipeline.extend.ModelCheckPlugin
import com.tencent.devops.common.pipeline.option.StageControlOption
import com.tencent.devops.common.pipeline.pojo.BuildParameters
import com.tencent.devops.common.pipeline.pojo.PipelineBuildQuery
import com.tencent.devops.common.pipeline.pojo.element.agent.ManualReviewUserTaskElement
import com.tencent.devops.common.pipeline.pojo.element.atom.ManualReviewParam
import com.tencent.devops.common.pipeline.pojo.element.quality.QualityGateInElement
import com.tencent.devops.common.pipeline.pojo.element.quality.QualityGateOutElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.enums.CodeType
import com.tencent.devops.common.pipeline.pojo.time.BuildRecordTimeCost
import com.tencent.devops.common.pipeline.pojo.time.BuildTimestampType
import com.tencent.devops.common.pipeline.type.agent.ThirdPartyAgentDispatch
import com.tencent.devops.common.pipeline.utils.ElementUtils
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.service.utils.CommonUtils
import com.tencent.devops.common.service.utils.LogUtils
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.common.websocket.enum.RefreshType
import com.tencent.devops.environment.api.ServiceNodeResource
import com.tencent.devops.environment.pojo.NodeWithPermission
import com.tencent.devops.model.process.tables.records.TPipelineBuildSummaryRecord
import com.tencent.devops.model.process.tables.records.TPipelineInfoRecord
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.dao.record.BuildRecordContainerDao
import com.tencent.devops.process.dao.record.BuildRecordModelDao
import com.tencent.devops.process.dao.record.BuildRecordStageDao
import com.tencent.devops.process.engine.common.BS_CANCEL_BUILD_SOURCE
import com.tencent.devops.process.engine.common.BuildTimeCostUtils.criticalPathCost
import com.tencent.devops.process.engine.common.BS_MANUAL_ACTION
import com.tencent.devops.process.engine.common.BS_MANUAL_ACTION_DESC
import com.tencent.devops.process.engine.common.BS_MANUAL_ACTION_PARAMS
import com.tencent.devops.process.engine.common.BS_MANUAL_ACTION_SUGGEST
import com.tencent.devops.process.engine.common.BS_MANUAL_ACTION_USERID
import com.tencent.devops.process.engine.common.Timeout
import com.tencent.devops.process.engine.control.CancelTaskSignalService
import com.tencent.devops.process.engine.control.lock.BuildIdLock
import com.tencent.devops.process.engine.control.lock.PipelineBuildNumAliasLock
import com.tencent.devops.process.engine.dao.PipelineBuildDao
import com.tencent.devops.process.engine.dao.PipelineBuildSummaryDao
import com.tencent.devops.process.engine.dao.PipelineInfoDao
import com.tencent.devops.process.engine.dao.PipelineResourceDao
import com.tencent.devops.process.engine.dao.PipelineResourceVersionDao
import com.tencent.devops.process.engine.dao.PipelineTriggerReviewDao
import com.tencent.devops.process.engine.pojo.AgentReuseMutexTree
import com.tencent.devops.process.engine.pojo.BuildInfo
import com.tencent.devops.process.pojo.ConcurrencyQueueBuild
import com.tencent.devops.process.engine.pojo.ConcurrencyGroupBuild
import com.tencent.devops.process.engine.pojo.BuildRetryInfo
import com.tencent.devops.process.engine.pojo.LatestRunningBuild
import com.tencent.devops.process.engine.pojo.PipelineBuildContainer
import com.tencent.devops.process.engine.pojo.PipelineBuildStage
import com.tencent.devops.process.engine.pojo.PipelineBuildStageControlOption
import com.tencent.devops.process.engine.pojo.PipelineBuildTask
import com.tencent.devops.process.engine.pojo.PipelineFilterParam
import com.tencent.devops.process.engine.pojo.builds.BuildHistoryQueryParam
import com.tencent.devops.process.engine.pojo.builds.CompleteTask
import com.tencent.devops.process.engine.pojo.event.PipelineBuildAtomTaskEvent
import com.tencent.devops.process.engine.pojo.event.PipelineBuildCancelEvent
import com.tencent.devops.process.engine.pojo.event.PipelineBuildContainerEvent
import com.tencent.devops.process.engine.pojo.event.PipelineBuildMonitorEvent
import com.tencent.devops.process.engine.pojo.event.PipelineBuildNotifyEvent
import com.tencent.devops.process.engine.pojo.event.PipelineBuildStageEvent
import com.tencent.devops.process.engine.pojo.event.PipelineBuildStartEvent
import com.tencent.devops.process.engine.pojo.event.PipelineBuildWebSocketPushEvent
import com.tencent.devops.process.engine.pojo.event.PipelineContainerAgentHeartBeatEvent
import com.tencent.devops.process.engine.service.record.PipelineBuildRecordService
import com.tencent.devops.process.engine.service.record.TaskBuildRecordService
import com.tencent.devops.process.engine.service.rule.PipelineRuleService
import com.tencent.devops.process.engine.utils.ContainerUtils
import com.tencent.devops.process.engine.utils.PipelineUtils
import com.tencent.devops.process.enums.HistorySearchType
import com.tencent.devops.process.pojo.BuildBasicInfo
import com.tencent.devops.process.pojo.BuildHistory
import com.tencent.devops.process.pojo.BuildId
import com.tencent.devops.process.pojo.BuildStageStatus
import com.tencent.devops.process.pojo.LightBuildHistory
import com.tencent.devops.process.pojo.PipelineBuildMaterial
import com.tencent.devops.process.pojo.PipelineNotifyTemplateEnum
import com.tencent.devops.process.pojo.PipelineSortType
import com.tencent.devops.process.pojo.ReviewParam
import com.tencent.devops.process.pojo.app.StartBuildContext
import com.tencent.devops.process.pojo.pipeline.PipelineLatestBuild
import com.tencent.devops.process.pojo.pipeline.enums.PipelineRuleBusCodeEnum
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordContainer
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordContainer.Companion.addRecords
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordModel
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordStage
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordStage.Companion.addRecords
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordTask
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordTask.Companion.addRecords
import com.tencent.devops.process.service.BuildVariableService
import com.tencent.devops.process.service.SubPipelineStatusService
import com.tencent.devops.process.service.StageTagService
import com.tencent.devops.process.util.BuildMsgUtils
import com.tencent.devops.process.util.TaskUtils
import com.tencent.devops.process.utils.DependOnUtils
import com.tencent.devops.process.utils.PIPELINE_BUILD_NUM
import com.tencent.devops.process.utils.PIPELINE_BUILD_NUM_ALIAS
import com.tencent.devops.process.utils.PIPELINE_BUILD_REMARK
import com.tencent.devops.process.utils.PIPELINE_NAME
import com.tencent.devops.process.utils.PIPELINE_RETRY_COUNT
import com.tencent.devops.process.utils.PIPELINE_START_TASK_ID
import com.tencent.devops.process.utils.PipelineVarUtil
import org.jooq.DSLContext
import org.jooq.Result
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlin.collections.forEach

/**
 * 流水线运行时相关的服务
 * @version 1.0
 */
@Suppress(
    "LongParameterList",
    "LargeClass",
    "TooManyFunctions",
    "MagicNumber",
    "ComplexMethod",
    "LongMethod",
    "ReturnCount",
    "NestedBlockDepth"
)
@Service
class PipelineRuntimeService @Autowired constructor(
    private val pipelineEventDispatcher: PipelineEventDispatcher,
    private val stageTagService: StageTagService,
    private val dslContext: DSLContext,
    private val pipelineInfoDao: PipelineInfoDao,
    private val pipelineBuildDao: PipelineBuildDao,
    private val pipelineTriggerReviewDao: PipelineTriggerReviewDao,
    private val pipelineBuildSummaryDao: PipelineBuildSummaryDao,
    private val pipelineResourceVersionDao: PipelineResourceVersionDao,
    private val pipelineResourceDao: PipelineResourceDao,
    private val pipelineStageService: PipelineStageService,
    private val pipelineContainerService: PipelineContainerService,
    private val pipelineTaskService: PipelineTaskService,
    private val recordModelDao: BuildRecordModelDao,
    private val recordStageDao: BuildRecordStageDao,
    private val recordContainerDao: BuildRecordContainerDao,
    private val buildVariableService: BuildVariableService,
    private val pipelineSettingService: PipelineSettingService,
    private val modelCheckPlugin: ModelCheckPlugin,
    private val pipelineBuildRecordService: PipelineBuildRecordService,
    private val taskBuildRecordService: TaskBuildRecordService,
    private val pipelineRuleService: PipelineRuleService,
    private val buildLogPrinter: BuildLogPrinter,
    private val redisOperation: RedisOperation,
    private val repositoryVersionService: PipelineRepositoryVersionService,
    private val pipelineArtifactQualityService: PipelineArtifactQualityService,
    private val client: Client,
    private val pipelineTriggerResourceService: PipelineTriggerResourceService,
    private val cancelTaskSignalService: CancelTaskSignalService
) {
    companion object {
        private val logger = LoggerFactory.getLogger(PipelineRuntimeService::class.java)
        private const val TRIGGER_STAGE = "stage-1"
        private const val TAG = "startVM-0"
        private const val JOB_ID = "0"
        private const val BUILD_REMARK_MAX_LENGTH = 4096
        private const val NODE_INFO_CACHE_MAX_SIZE = 5000
        private const val NODE_INFO_CACHE_EXPIRE_MINUTES = 30L

        /**
         * #13581 需要写入 Job 取消标记的状态：Agent 已经在领任务或马上会领任务。
         */
        private val JOB_CANCEL_FLAG_STATUS_SET = setOf(
            BuildStatus.QUEUE_CACHE,
            BuildStatus.PREPARE_ENV,
            BuildStatus.RUNNING
        )
    }

    private data class NodeDisplayInfo(val name: String, val ip: String?)

    private val nodeInfoCache: Cache<String, NodeDisplayInfo> = Caffeine.newBuilder()
        .maximumSize(NODE_INFO_CACHE_MAX_SIZE.toLong())
        .expireAfterWrite(NODE_INFO_CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES)
        .build<String, NodeDisplayInfo>()

    fun cancelPendingTask(projectId: String, pipelineId: String, userId: String) {
        val runningBuilds = pipelineBuildDao.getBuildTasksByStatus(
            dslContext = dslContext, projectId = projectId, pipelineId = pipelineId,
            statusSet = setOf(
                BuildStatus.RUNNING, BuildStatus.REVIEWING,
                BuildStatus.QUEUE, BuildStatus.PREPARE_ENV,
                BuildStatus.UNEXEC, BuildStatus.QUEUE_CACHE,
                BuildStatus.STAGE_SUCCESS
            )
        )

        for (build in runningBuilds) {
            if (build != null) {
                pipelineEventDispatcher.dispatch(
                    PipelineBuildCancelEvent(
                        source = "deletePipelineBuilds",
                        projectId = projectId,
                        pipelineId = pipelineId,
                        userId = userId,
                        buildId = build.buildId,
                        status = BuildStatus.TERMINATE,
                        executeCount = build.executeCount,
                        buildEndInfo = BuildEndInfo.ofCancelSystem(
                            reasonCode = ProcessMessageCode.BK_BUILD_CANCEL_SYSTEM_PIPELINE_DELETED
                        )
                    )
                )
            }
        }
    }

    fun getBuildInfo(projectId: String, buildId: String, queryDslContext: DSLContext? = null): BuildInfo? {
        return pipelineBuildDao.getBuildInfo(queryDslContext ?: dslContext, projectId, buildId)
    }

    fun getBuildInfo(projectId: String, pipelineId: String, buildId: String): BuildInfo? {
        return pipelineBuildDao.getBuildInfo(dslContext, projectId, pipelineId, buildId)
    }

    fun getRunningBuildCount(
        projectId: String,
        pipelineId: String
    ): Int {
        return pipelineBuildDao.countAllBuildWithStatus(dslContext, projectId, pipelineId, setOf(BuildStatus.RUNNING))
    }

    /** 根据状态信息获取并发组构建列表 */
    fun getBuildInfoListByConcurrencyGroup(
        projectId: String,
        concurrencyGroup: String,
        status: List<BuildStatus>,
        excludeBuildId: String? = null
    ): List<ConcurrencyGroupBuild> {
        return pipelineBuildDao.getBuildTasksByConcurrencyGroup(
            dslContext = dslContext,
            projectId = projectId,
            concurrencyGroup = concurrencyGroup,
            statusSet = status,
            excludeBuildId = excludeBuildId
        )
    }

    fun getBuildInfoListByConcurrencyGroupNull(
        projectId: String,
        pipelineId: String,
        status: List<BuildStatus>,
        excludeBuildId: String? = null
    ): List<ConcurrencyGroupBuild> {
        return pipelineBuildDao.getBuildTasksByConcurrencyGroupNull(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            statusSet = status,
            excludeBuildId = excludeBuildId
        )
    }

    fun getUserBuildInfo(projectId: String, buildId: String): BuildInfo? {
        return pipelineBuildDao.getUserBuildInfo(dslContext, projectId, buildId)
    }

    fun listConcurrencyQueueCards(
        projectId: String,
        concurrencyGroup: String? = null,
        nullGroupPipelineId: String? = null,
        status: List<BuildStatus>,
        beforeQueueTime: Long? = null,
        beforePipelineId: String? = null,
        beforeBuildNum: Int? = null,
        excludeBuildId: String? = null,
        limit: Int,
        orderByStartTime: Boolean = false
    ): List<ConcurrencyQueueBuild> {
        return pipelineBuildDao.listConcurrencyQueueCards(
            dslContext = dslContext,
            projectId = projectId,
            concurrencyGroup = concurrencyGroup,
            nullGroupPipelineId = nullGroupPipelineId,
            statusSet = status,
            beforeQueueTime = beforeQueueTime,
            beforePipelineId = beforePipelineId,
            beforeBuildNum = beforeBuildNum,
            excludeBuildId = excludeBuildId,
            limit = limit,
            orderByStartTime = orderByStartTime
        )
    }

    fun countConcurrencyQueueCards(
        projectId: String,
        concurrencyGroup: String,
        status: List<BuildStatus>,
        beforeQueueTime: Long,
        beforePipelineId: String,
        beforeBuildNum: Int,
        excludeBuildId: String?
    ): Int {
        return pipelineBuildDao.countConcurrencyQueueCards(
            dslContext = dslContext,
            projectId = projectId,
            concurrencyGroup = concurrencyGroup,
            statusSet = status,
            beforeQueueTime = beforeQueueTime,
            beforePipelineId = beforePipelineId,
            beforeBuildNum = beforeBuildNum,
            excludeBuildId = excludeBuildId
        )
    }

    fun getBuildNoByByPair(buildIds: Set<String>, projectId: String?): MutableMap<String, String> {
        val result = mutableMapOf<String, String>()
        val buildInfoList = pipelineBuildDao.listBuildInfoByBuildIds(
            dslContext = dslContext,
            buildIds = buildIds,
            projectId = projectId
        )
        buildInfoList.forEach {
            result[it.buildId] = it.buildNum.toString()
        }
        return result
    }

    fun getBuildSummaryRecord(projectId: String, pipelineId: String): TPipelineBuildSummaryRecord? {
        return pipelineBuildSummaryDao.get(dslContext, projectId, pipelineId)
    }

    fun getBuildPipelineRecords(
        projectId: String,
        channelCode: ChannelCode,
        pipelineIds: Collection<String>? = null,
        sortType: PipelineSortType? = null,
        favorPipelines: List<String> = emptyList(),
        authPipelines: List<String> = emptyList(),
        viewId: String? = null,
        pipelineFilterParamList: List<PipelineFilterParam>? = null,
        permissionFlag: Boolean? = null,
        page: Int? = null,
        pageSize: Int? = null
    ): Result<TPipelineInfoRecord> {
        return pipelineBuildSummaryDao.listPipelineInfoBuildSummary(
            dslContext = dslContext,
            projectId = projectId,
            channelCode = channelCode,
            sortType = sortType,
            pipelineIds = pipelineIds,
            favorPipelines = favorPipelines,
            authPipelines = authPipelines,
            viewId = viewId,
            pipelineFilterParamList = pipelineFilterParamList,
            permissionFlag = permissionFlag,
            page = page,
            pageSize = pageSize,
            userId = null
        )
    }

    fun getLatestBuild(projectId: String, pipelineIds: List<String>): Map<String, PipelineLatestBuild> {
        val records = pipelineBuildSummaryDao.listSummaryByPipelineIds(dslContext, pipelineIds, projectId)
        val ret = mutableMapOf<String, PipelineLatestBuild>()
        records.forEach {
            val status = it.latestStatus
            val pipelineId = it.pipelineId
            ret[pipelineId] = PipelineLatestBuild(
                buildId = it.latestBuildId ?: "",
                startUser = it.latestStartUser ?: "",
                startTime = DateTimeUtil.toDateTime(it.latestStartTime),
                endTime = DateTimeUtil.toDateTime(it.latestEndTime),
                status = if (status != null) BuildStatus.entries[status].name else null
            )
        }

        return ret
    }

    fun listPipelineBuildHistory(
        projectId: String,
        pipelineId: String,
        offset: Int,
        limit: Int,
        updateTimeDesc: Boolean? = null
    ): List<BuildHistory> {
        val currentTimestamp = System.currentTimeMillis()
        // 限制最大一次拉1000，防止攻击
        val list = pipelineBuildDao.listPipelineBuildInfo(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            offset = offset,
            limit = if (limit < 0) 1000 else limit,
            updateTimeDesc = updateTimeDesc
        )
        val hashIdToInfo = getNodeInfoByHashIds(
            projectId = projectId,
            userId = null,
            hashIds = list.mapNotNull { it.nodeHashId }.filter { it.isNotBlank() }.toSet()
        )
        val result = mutableListOf<BuildHistory>()
        var prevBuildVersion: Int? = null
        list.reversed().forEach {
            val nodeInfo = it.nodeHashId?.let { hashId -> hashIdToInfo[hashId] }
            result.add(
                genBuildHistory(
                    buildInfo = it,
                    currentTimestamp = currentTimestamp,
                    prevBuildVersion = prevBuildVersion,
                    nodeName = nodeInfo?.name,
                    nodeIp = nodeInfo?.ip
                )
            )
            prevBuildVersion = it.version
        }
        return result.reversed()
    }

    fun listPipelineBuildHistory(
        userId: String? = null,
        offset: Int,
        limit: Int,
        queryParam: BuildHistoryQueryParam,
        updateTimeDesc: Boolean? = null,
        queryDslContext: DSLContext? = null
    ): List<BuildHistory> {
        val currentTimestamp = System.currentTimeMillis()
        // 限制最大一次拉1000，防止攻击
        val list = pipelineBuildDao.listPipelineBuildInfo(
            dslContext = queryDslContext ?: dslContext,
            queryParam = queryParam,
            offset = offset,
            limit = if (limit < 0) {
                1000
            } else limit,
            updateTimeDesc = updateTimeDesc
        )
        val hashIdToInfo = getNodeInfoByHashIds(
            projectId = queryParam.projectId,
            userId = userId,
            hashIds = list.mapNotNull { it.nodeHashId }.filter { it.isNotBlank() }.toSet()
        )
        val result = mutableListOf<BuildHistory>()
        var prevBuildVersion: Int? = null
        // 提取通用触发事件标识
        val triggerEventInfo = pipelineTriggerResourceService.getTriggerEventInfo(list)
        list.reversed().forEach { buildInfo ->
            val artifactQuality = pipelineArtifactQualityService.buildArtifactQuality(
                userId = userId,
                projectId = queryParam.projectId,
                artifactQualityList = buildInfo.artifactQualityList
            )
            val nodeInfo = buildInfo.nodeHashId?.let { hashIdToInfo[it] }
            result.add(
                genBuildHistory(
                    buildInfo = buildInfo,
                    currentTimestamp = currentTimestamp,
                    artifactQuality = artifactQuality,
                    prevBuildVersion = prevBuildVersion,
                    nodeName = nodeInfo?.name,
                    nodeIp = nodeInfo?.ip,
                    triggerEventInfo = triggerEventInfo
                )
            )
            prevBuildVersion = buildInfo.version
        }
        return result.reversed()
    }

    fun updateBuildRemark(projectId: String, pipelineId: String, buildId: String, remark: String?) {
        if (!remark.isNullOrEmpty() && remark.length >= BUILD_REMARK_MAX_LENGTH) {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_BUILD_REMARK_MAX_LENGTH,
                params = arrayOf(BUILD_REMARK_MAX_LENGTH.toString())
            )
        }
        pipelineBuildDao.updateBuildRemark(dslContext, projectId, pipelineId, buildId, remark)
    }

    fun getHistoryConditionRepo(
        projectId: String,
        pipelineId: String,
        debugVersion: Int?,
        search: String?,
        type: HistorySearchType? = HistorySearchType.MATERIAL
    ): List<String> {
        val aliasNames = when (type) {
            HistorySearchType.MATERIAL -> {
                val history = pipelineBuildDao.listHistorySearchOptions(
                    dslContext = dslContext,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    debugVersion = debugVersion,
                    type = type
                )
                val materialObjList = mutableListOf<PipelineBuildMaterial>()
                history.forEach {
                    if (!it.material.isNullOrEmpty()) {
                        materialObjList.addAll(it.material!!)
                    }
                }
                materialObjList.filter { !it.aliasName.isNullOrBlank() }
                    .map { it.aliasName!! }
                    .distinct()
            }

            HistorySearchType.TRIGGER -> {
                val history = pipelineBuildDao.listHistorySearchOptions(
                    dslContext = dslContext,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    debugVersion = debugVersion,
                    type = type
                )
                history.filter { it.webhookInfo != null && !it.webhookInfo!!.webhookAliasName.isNullOrBlank() }
                    .map { it.webhookInfo!!.webhookAliasName!! }
                    .distinct()
            }

            else -> emptyList()
        }
        return if (search.isNullOrBlank()) {
            aliasNames
        } else {
            aliasNames.filter { it.contains(search) }
        }
    }

    fun getHistoryConditionBranch(
        projectId: String,
        pipelineId: String,
        aliasList: List<String>?,
        debugVersion: Int? = null,
        search: String?,
        type: HistorySearchType? = HistorySearchType.MATERIAL
    ): List<String> {
        val branchNames = when (type) {
            HistorySearchType.MATERIAL -> {
                val history = pipelineBuildDao.listHistorySearchOptions(
                    dslContext = dslContext,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    debugVersion = debugVersion,
                    type = type
                )
                val materialObjList = mutableListOf<PipelineBuildMaterial>()
                history.forEach {
                    if (!it.material.isNullOrEmpty()) {
                        materialObjList.addAll(it.material!!)
                    }
                }
                val aliasNames = if (!aliasList.isNullOrEmpty() && aliasList.first().isNotBlank()) {
                    aliasList
                } else {
                    materialObjList.map { it.aliasName }
                }

                val result = mutableListOf<String>()
                aliasNames.distinct().forEach { alias ->
                    val branchNames = materialObjList.filter {
                        it.aliasName == alias && !it.branchName.isNullOrBlank()
                    }.map { it.branchName!! }.distinct()
                    result.addAll(branchNames)
                }
                result.distinct()
            }

            HistorySearchType.TRIGGER -> {
                val history = pipelineBuildDao.listHistorySearchOptions(
                    dslContext = dslContext,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    debugVersion = debugVersion,
                    type = type
                )
                val webhookInfoList = history.filter { it.webhookInfo != null }.map { it.webhookInfo!! }
                val aliasNames = if (!aliasList.isNullOrEmpty() && aliasList.first().isNotBlank()) {
                    aliasList
                } else {
                    webhookInfoList.map { it.webhookAliasName }
                }
                val result = mutableListOf<String>()
                aliasNames.distinct().forEach { alias ->
                    val branchNames = webhookInfoList.filter {
                        it.webhookAliasName == alias && !it.webhookBranch.isNullOrBlank()
                    }.map { it.webhookBranch!! }.distinct()
                    result.addAll(branchNames)
                }
                result.distinct()
            }

            else -> emptyList()
        }
        return if (search.isNullOrBlank()) {
            branchNames
        } else {
            branchNames.filter { it.contains(search) }
        }
    }

    private fun getNodeInfoByHashIds(
        projectId: String,
        userId: String?,
        hashIds: Set<String>
    ): Map<String, NodeDisplayInfo> {
        if (hashIds.isEmpty()) return emptyMap()
        val cached = hashIds.mapNotNull { hashId ->
            nodeInfoCache.getIfPresent(cacheKey(projectId, hashId))?.let { hashId to it }
        }.toMap()
        val missedIds = hashIds - cached.keys
        if (missedIds.isEmpty()) return cached
        val effectiveUserId = userId ?: I18nUtil.getRequestUserId() ?: SYSTEM
        val result = client.get(ServiceNodeResource::class).listByHashIds(
            userId = effectiveUserId,
            projectId = projectId,
            nodeHashIds = missedIds.toList(),
            checkPermission = false
        )
        val nodes = result.data ?: return cached
        val freshMap = nodes
            .filter {
                it.nodeHashId.isNotBlank() && getNodeDisplayName(it).isNotBlank()
            }
            .associate { node ->
                val info = NodeDisplayInfo(
                    name = getNodeDisplayName(node),
                    ip = node.ip.takeIf { it.isNotBlank() }
                )
                nodeInfoCache.put(cacheKey(projectId, node.nodeHashId), info)
                node.nodeHashId to info
            }
        return cached + freshMap
    }

    private fun getNodeDisplayName(node: NodeWithPermission): String {
        return node.displayName?.takeIf { it.isNotBlank() } ?: node.name
    }

    private fun cacheKey(projectId: String, nodeHashId: String) = "$projectId:$nodeHashId"

    private fun genBuildHistory(
        buildInfo: BuildInfo,
        currentTimestamp: Long,
        artifactQuality: Map<String, List<ArtifactQualityMetadataAnalytics>>? = null,
        prevBuildVersion: Int? = null,
        nodeName: String? = null,
        nodeIp: String? = null,
        triggerEventInfo: Map<String, String> = mapOf()
    ): BuildHistory {
        return with(buildInfo) {
            val startType = StartType.toStartType(trigger)
            BuildHistory(
                id = buildId,
                userId = triggerUser ?: startUser,
                trigger = if (trigger == StartType.TRIGGER_EVENT.name) { // 通用事件触发需根据事件类型匹配
                    triggerEventInfo[triggerEventType] ?: ""
                } else { // 基础触发
                    StartType.toReadableString(
                        type = trigger,
                        channelCode = channelCode,
                        language = I18nUtil.getLanguage(I18nUtil.getRequestUserId()),
                        webhookType = webhookType
                    )
                },
                buildNum = buildNum,
                pipelineVersion = version,
                pipelineVersionName = versionName,
                startTime = startTime ?: 0L,
                endTime = endTime,
                status = status.name,
                stageStatus = stageStatus,
                currentTimestamp = currentTimestamp,
                material = material,
                queueTime = queueTime,
                artifactList = artifactList,
                artifactQuality = artifactQuality,
                remark = remark,
                // 调试历史把未开始的 startTime 兜成 0。排队中被取消时不能用结束时间去减 0，否则耗时变成时间戳。
                totalTime = if ((startTime ?: 0L) > 0L && (endTime ?: 0L) > 0L) {
                    (endTime!! - startTime!!).takeIf { it > 0 }
                } else null,
                executeTime = executeTime,
                buildParameters = buildParameters,
                webHookType = transferWebhookType(webhookType),
                webhookInfo = webhookInfo,
                startType = StartType.transform(trigger, webhookType),
                recommendVersion = recommendVersion,
                retry = executeCount?.let { it > 1 } == true,
                errorInfoList = errorInfoList,
                buildMsg = BuildMsgUtils.getBuildMsg(buildMsg, startType = startType, channelCode = channelCode),
                buildNumAlias = buildNumAlias,
                updateTime = updateTime ?: endTime ?: 0L, // 防止空异常
                concurrencyGroup = concurrencyGroup,
                executeCount = executeCount,
                versionChange = (versionChange ?: false) || (prevBuildVersion != null && version != prevBuildVersion),
                nodeName = nodeName,
                nodeIp = nodeIp
            )
        }
    }

    fun getBuildHistoryByBuildNum(
        projectId: String,
        pipelineId: String,
        buildNum: Int?,
        statusSet: Set<BuildStatus>?,
        debug: Boolean? = false
    ): BuildHistory? {
        val record = pipelineBuildDao.getBuildInfoByBuildNum(
            dslContext, projectId, pipelineId, buildNum, statusSet, debug ?: false
        )
        return if (record != null) {
            genBuildHistory(record, System.currentTimeMillis())
        } else {
            null
        }
    }

    fun getBuildBasicInfoByIds(buildIds: Set<String>): Map<String, BuildBasicInfo> {
        val records = pipelineBuildDao.listBuildInfoByBuildIdsOnly(dslContext = dslContext, buildIds = buildIds)
        val result = mutableMapOf<String, BuildBasicInfo>()
        if (records.isEmpty()) {
            return result
        }

        buildIds.forEach { buildId ->
            result[buildId] = BuildBasicInfo(buildId, "", "", 0, null)
        }
        records.forEach {
            with(it) {
                result[it.buildId] = BuildBasicInfo(buildId, projectId, pipelineId, version, status)
            }
        }
        return result
    }

    fun getBuildHistoryById(projectId: String, buildId: String): BuildHistory? {
        val record = pipelineBuildDao.getBuildInfo(dslContext, projectId, buildId) ?: return null
        val currentTimestamp = System.currentTimeMillis()
        return genBuildHistory(record, currentTimestamp)
    }

    fun getStartUser(projectId: String, buildId: String): String? {
        return pipelineBuildDao.getStartUser(dslContext, projectId, buildId)
    }

    fun getBuildHistoryByIds(
        buildIds: Set<String>,
        startBeginTime: String? = null,
        endBeginTime: String? = null,
        projectId: String? = null
    ): List<BuildHistory> {
        val records = pipelineBuildDao.listBuildInfoByBuildIds(
            dslContext = dslContext,
            buildIds = buildIds,
            startBeginTime = startBeginTime,
            endBeginTime = endBeginTime,
            projectId = projectId
        )
        val result = mutableListOf<BuildHistory>()
        if (records.isEmpty()) {
            return result
        }
        val currentTimestamp = System.currentTimeMillis()
        val historyBuildIds = mutableListOf<String>()
        records.forEach {
            val buildId = it.buildId
            if (historyBuildIds.contains(buildId)) {
                return@forEach
            }
            historyBuildIds.add(buildId)
            result.add(genBuildHistory(it, currentTimestamp))
        }
        return result
    }

    fun cancelBuild(
        projectId: String,
        pipelineId: String,
        buildId: String,
        userId: String,
        executeCount: Int,
        buildStatus: BuildStatus,
        terminateFlag: Boolean = false,
        buildEndInfo: BuildEndInfo? = null
    ): Boolean {
        logger.info("[$buildId]|SHUTDOWN_BUILD|userId=$userId|status=$buildStatus|terminateFlag=$terminateFlag")
        // 心跳监控沿用历史范围，查询结果同时用于 #13581 打取消标记
        val statusSet = setOf(
            BuildStatus.QUEUE,
            BuildStatus.QUEUE_CACHE,
            BuildStatus.DEPENDENT_WAITING,
            BuildStatus.LOOP_WAITING,
            BuildStatus.PREPARE_ENV,
            BuildStatus.RUNNING
        )
        val containers = pipelineContainerService.listContainers(
            projectId = projectId,
            buildId = buildId,
            statusSet = statusSet
        )
        // #13581 先同步给运行中的 Job 打取消标记，再发异步取消事件。
        // Agent 认领插件是 HTTP 同步路径，若等 MQ 落地再标记，快插件已经切到下一步。
        // QUEUE / DEPENDENT_WAITING / LOOP_WAITING 尚未真正运行，不写标，避免同 buildId 重试误命中残留 Key。
        containers.forEach { container ->
            if (container.status in JOB_CANCEL_FLAG_STATUS_SET) {
                TaskUtils.markJobCancelFlag(
                    redisOperation = redisOperation,
                    buildId = buildId,
                    containerId = container.containerId
                )
            }
        }
        // 只把真人操作人记成取消人。系统取消的 userId 往往是构建启动人或新构建的触发人，
        // 父级联再拿这个值往下传，就会把子流水线的权限代持人显示成取消人。
        BuildEndInfo.inheritedCancelOperator(buildEndInfo, userId)?.let { cancelUserId ->
            pipelineBuildRecordService.updateBuildCancelUser(
                projectId = projectId,
                buildId = buildId,
                executeCount = executeCount,
                cancelUserId = cancelUserId
            )
        }
        // 终态详情在停止在途任务之后才落库，这里先缓存取消原因供级联取消的子构建读取；
        // 缓存失败时子构建降级为不还原父取消原因，不阻断取消事件派发
        buildEndInfo?.reasonCode?.takeIf { it.isNotBlank() }?.let { reasonCode ->
            runCatching {
                pipelineBuildRecordService.saveBuildCancelReasonCode(
                    projectId = projectId,
                    buildId = buildId,
                    executeCount = executeCount,
                    reasonCode = reasonCode
                )
            }.onFailure {
                logger.warn("[$buildId]|save cancel reason code failed|$reasonCode", it)
            }
        }
        // 发送取消事件
        val actionType = if (terminateFlag) ActionType.TERMINATE else ActionType.END
        // 发送取消事件
        pipelineEventDispatcher.dispatch(
            PipelineBuildCancelEvent(
                source = javaClass.simpleName,
                projectId = projectId,
                pipelineId = pipelineId,
                userId = userId,
                buildId = buildId,
                status = buildStatus,
                actionType = actionType,
                executeCount = executeCount,
                buildEndInfo = buildEndInfo
            ),
            PipelineBuildCancelBroadCastEvent(
                source = "cancelBuild",
                projectId = projectId,
                pipelineId = pipelineId,
                userId = userId,
                buildId = buildId,
                actionType = actionType
            )
        )
        // 给未结束的job发送心跳监控事件
        containers.forEach { container ->
            pipelineEventDispatcher.dispatch(
                PipelineContainerAgentHeartBeatEvent(
                    source = BS_CANCEL_BUILD_SOURCE,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    userId = userId,
                    buildId = buildId,
                    containerId = container.containerId,
                    executeCount = container.executeCount,
                    delayMills = 20000
                )
            )
        }
        return true
    }

    /**
     * Stage/矩阵「仅重试失败 Job」时，若模型上的矩阵父壳缺 groupContainers，
     * 用 DB 子容器判断是否仍有 [BuildStatus.isRetryFailedContainerTarget] 目标，
     * 避免误跳过父壳导致矩阵不重跑。口径与 prepareMatrixGroupRetry / 普通 Job 一致。
     */
    private fun hasRetryableMatrixChildrenInDb(
        container: Container,
        lastTimeBuildContainers: List<PipelineBuildContainer>,
        stageId: String? = null
    ): Boolean {
        // 不强制要求模型上 matrixGroupFlag：详情回放/历史模型偶发丢旗标时，
        // 仍能靠 DB 父壳/子 Job 反查到组键，避免父壳 SUCCEED 被 RETRY_SKIP_SUC_JOB。
        val groupId = pipelineContainerService.resolveMatrixGroupDbId(
            matrixContainer = container,
            lastTimeBuildContainers = lastTimeBuildContainers,
            stageId = stageId
        )
        if (groupId != null) {
            return lastTimeBuildContainers.any { child ->
                child.matrixGroupId == groupId && child.status.isRetryFailedContainerTarget()
            }
        }
        // 组键仍解析失败：模型标明矩阵，或 DB 能认出这就是矩阵父壳时，都不能当普通成功 Job 跳过。
        if (container.matrixGroupFlag == true) {
            return true
        }
        return lastTimeBuildContainers.any { db ->
            db.matrixGroupFlag == true && (
                db.containerId == container.id ||
                    db.containerId == container.containerId ||
                    (!db.containerHashId.isNullOrBlank() && db.containerHashId == container.containerHashId) ||
                    (!container.jobId.isNullOrBlank() && db.jobId == container.jobId)
                )
        }
    }

    /**
     * 初始化Stage内Job的dependOn映射：
     * 插件/Stage重试与运行中重试沿用上次持久化的映射，运行中重试据此判断需要刷新的Job；
     * 构建/重新构建按启动参数预算并校验循环依赖，最终以Stage启动时DependOnStageCmd重算的结果为准
     */
    private fun initStageDependOn(
        stage: Stage,
        context: StartBuildContext,
        lastTimeBuildContainers: List<PipelineBuildContainer>
    ) {
        if (!context.retryStartTaskId.isNullOrBlank()) {
            val dbDependOn = lastTimeBuildContainers.filter { it.stageId == stage.id }
                .associate { it.containerId to it.controlOption.jobControlOption.dependOnContainerId2JobIds }
            stage.containers.forEach { c ->
                val jobControlOption = when (c) {
                    is VMBuildContainer -> c.jobControlOption
                    is NormalContainer -> c.jobControlOption
                    else -> null
                } ?: return@forEach
                jobControlOption.dependOnContainerId2JobIds = dbDependOn[c.id]
            }
            return
        }
        if (stage.containers.any { DependOnUtils.enableDependOn(it) }) {
            DependOnUtils.initDependOn(stage = stage, params = context.variables)
        }
    }

    fun startBuild(fullModel: Model, context: StartBuildContext): BuildId {
        buildLogPrinter.startLog(
            buildId = context.buildId,
            tag = null,
            containerHashId = null,
            executeCount = context.executeCount,
            projectId = context.projectId,
            pipelineId = context.pipelineId
        )

        val defaultStageTagId by lazy { stageTagService.getDefaultStageTag().data?.id }
        context.watcher.start("read_old_data")
        val lastTimeBuildTasks = pipelineTaskService.listByBuildId(context.projectId, context.buildId)
        val lastTimeBuildContainers = pipelineContainerService.listByBuildId(context.projectId, context.buildId)
        val lastTimeBuildStages = pipelineStageService.listStages(context.projectId, context.buildId)
        // 同 buildId 重试时先清掉上一轮取消集合，避免新一轮领取误命中旧 Key。
        if (lastTimeBuildContainers.isNotEmpty()) {
            val containerIds = lastTimeBuildContainers.map { it.containerId }
            TaskUtils.clearBuildJobCancelFlags(
                redisOperation = redisOperation,
                buildId = context.buildId,
                containerIds = containerIds
            )
            cancelTaskSignalService.clearCancelSignals(
                buildId = context.buildId,
                containerIds = containerIds
            )
        }

        val buildInfo = pipelineBuildDao.getBuildInfo(dslContext, context.projectId, context.buildId)
        context.watcher.stop()
        // # 7983 由于container需要使用名称动态展示状态，Record需要特殊保存
        val buildTaskList = mutableListOf<PipelineBuildTask>()
        val buildContainersWithDetail = mutableListOf<Pair<PipelineBuildContainer, Container>>()
        val buildStages = ArrayList<PipelineBuildStage>(fullModel.stages.size)

        val stageBuildRecords = mutableListOf<BuildRecordStage>()
        val containerBuildRecords = mutableListOf<BuildRecordContainer>()
        val taskBuildRecords = mutableListOf<BuildRecordTask>()

        val updateExistsTask: MutableList<PipelineBuildTask> = mutableListOf()
        val updateExistsStage: MutableList<PipelineBuildStage> = ArrayList(fullModel.stages.size)
        val updateExistsContainerWithDetail: MutableList<Pair<PipelineBuildContainer, Container>> = mutableListOf()

//        var buildNoType: BuildNoType? = null
        // --- 第1层循环：Stage遍历处理 ---
        var afterRetryStage = false
        // #10082 针对构建容器的第三方构建机组装复用互斥信息
        val agentReuseMutexTree = AgentReuseMutexTree(context.executeCount, mutableListOf())
        // #13577 复用链上的 Job 必须按原流程启动构建机，而 rewriteModel 要等所有 Job 准备完才回写
        // reusedInfo，所以这里先从编排里把复用关系的两端都收集出来，供 Job 准备阶段判断。
        context.agentReuseJobIds = collectAgentReuseJobIds(fullModel, context.variables)
        fullModel.stages.forEachIndexed nextStage@{ index, stage ->
            // 先标记是否已到达重试目标 Stage，后续跳过/禁止重置 checkIn 都依赖该标记
            if (context.isRetryTargetStage(stage)) {
                context.reachedRetryTargetStage = true
            }
            // 运行中重试,如果不是重试插件的stage，则不处理
            if (context.shouldSkipRefreshWhenRetryRunning(stage)) {
                logger.info("${context.buildId}|EXECUTE|#${stage.id!!}|${stage.status}|NOT_RUNNING_STAGE")
                context.containerSeq += stage.containers.size // Job跳过计数也需要增加
                return@nextStage
            }
            context.needUpdateStage = stage.finally // final stage 每次重试都会参与执行检查

            // #2318 Stage 失败重试 / 任务级局部重试：前序已完成 Stage 整段跳过，禁止刷新以免清空 checkIn 再次审核
            if (context.needSkipWhenStageFailRetry(stage) || stage.stageControlOption?.enable == false) {
                logger.info("[${context.buildId}|EXECUTE|#${stage.id!!}|${stage.status}|NOT_EXECUTE_STAGE")
                context.containerSeq += stage.containers.size // Job跳过计数也需要增加
                if (index == 0) {
                    stage.containers.forEach {
                        if (it is TriggerContainer) {
                            it.status = BuildStatus.RUNNING.name
                            it.name = ContainerUtils.getQueuingWaitName(it.name, context.startBuildStatus)
                        }
                    }
                    stage.executeCount?.let { count -> stage.executeCount = count + 1 }
                }
                // record表需要记录被跳过的记录
                if (stage.stageControlOption?.enable == false) {
                    stageBuildRecords.addRecords(
                        stage = stage,
                        context = context,
                        stageIndex = index,
                        buildStatus = BuildStatus.SKIP,
                        containerBuildRecords = containerBuildRecords,
                        taskBuildRecords = taskBuildRecords
                    )
                }
                return@nextStage
            }

            initStageDependOn(stage = stage, context = context, lastTimeBuildContainers = lastTimeBuildContainers)
            // --- 第2层循环：Container遍历处理 ---
            stage.containers.forEach nextContainer@{ container ->
                // 运行中重试,如果不是重试插件的container或者依赖重试插件的container,则不处理
                if (context.shouldSkipRefreshWhenRetryRunning(stage, container)) {
                    logger.info(
                        "${context.buildId}|EXECUTE|#${container.id!!}|${container.status}|NOT_RUNNING_CONTAINER"
                    )
                    context.containerSeq++
                    return@nextContainer
                }
                if (container is TriggerContainer) { // 寻找触发点
                    pipelineContainerService.setUpTriggerContainer(
                        stage = stage,
                        container = container,
                        context = context,
                        stageBuildRecords = stageBuildRecords,
                        containerBuildRecords = containerBuildRecords,
                        taskBuildRecords = taskBuildRecords
                    )
                    context.containerSeq++
                    containerBuildRecords.addRecords(
                        stageId = stage.id!!,
                        stageEnableFlag = stage.stageEnabled(),
                        container = container,
                        context = context,
                        buildStatus = null,
                        taskBuildRecords = taskBuildRecords
                    )
                    // 清理options变量
                    container.params = PipelineUtils.cleanOptions(container.params)
                    return@nextContainer
                } else if (container is NormalContainer) {
                    if (!ContainerUtils.isNormalContainerEnable(container)) {
                        context.containerSeq++
                        containerBuildRecords.addRecords(
                            stageId = stage.id!!,
                            stageEnableFlag = stage.stageEnabled(),
                            container = container,
                            context = context,
                            buildStatus = BuildStatus.SKIP,
                            taskBuildRecords = taskBuildRecords
                        )
                        return@nextContainer
                    }
                } else if (container is VMBuildContainer) {
                    if (!ContainerUtils.isVMBuildContainerEnable(container)) {
                        context.containerSeq++
                        containerBuildRecords.addRecords(
                            stageId = stage.id!!,
                            stageEnableFlag = stage.stageEnabled(),
                            container = container,
                            context = context,
                            buildStatus = BuildStatus.SKIP,
                            taskBuildRecords = taskBuildRecords
                        )
                        return@nextContainer
                    }

                    // #10082 针对构建容器的第三方构建机组装复用互斥信息
                    agentReuseMutexTree.addNode(container, index, context.variables)
                }

                modelCheckPlugin.checkJobCondition(container, stage.finally, context.variables)
                modelCheckPlugin.checkMutexGroup(container, context.variables)

                /* #13500
                    任务级局部重试：同 Stage 内已经成功/跳过的兄弟 Job 不再刷新。
                    否则 UNEXEC POST 等残留会把更高 executeCount 已跑完的 Job 重置后再下发。
                    独立于 #2318，避免改动失败/取消 Job 的跳过条件。
                 */
                if (context.needSkipCompletedContainerWhenTaskRetry(stage, container) &&
                    lastTimeBuildContainers.isNotEmpty()
                ) {
                    logger.info(
                        "[${context.buildId}|RETRY_SKIP_COMPLETED_JOB|j(${container.id!!})|${container.name}"
                    )
                    context.containerSeq++
                    return@nextContainer
                }

                /* #2318
                    原则：当存在多个失败插件时，进行失败插件重试时，一次只能对单个插件进行重试，其他失败插件不会重试，所以：
                    如果是插件失败重试，并且当前的Job状态是失败的，则检查重试的插件是不是属于该失败Job:
                    如果不属于，则表示该Job在本次重试不会被执行到，则不做处理，保持原状态, 跳过
                 */
                // 矩阵局部重试豁免：父矩阵容器不含子task，findLastTimeBuildTask 按子task id 必然找不到，
                // 若不豁免会被整体跳过，导致局部重试的子Job无法下发。矩阵父容器的重置交由 prepareMatrixGroupRetry 处理。
                if (context.needSkipContainerWhenFailRetry(stage, container) &&
                    !context.isRetryMatrixGroup(container) &&
                    lastTimeBuildContainers.isNotEmpty()
                ) {
                    if (null == pipelineContainerService.findLastTimeBuildTask(
                            lastTimeBuildTasks = lastTimeBuildTasks,
                            container = container,
                            retryStartTaskId = context.retryStartTaskId
                        )
                    ) {

                        logger.info("[${context.buildId}|RETRY_SKIP_JOB|j(${container.id!!})|${container.name}")
                        context.containerSeq++
                        return@nextContainer
                    }
                }

                /*
                    #3138 整合重试Stage下所有失败Job的功能，并对finallyStage做了特殊处理：
                    finallyStage如果不是属于重试的Stage，则需要将所有状态重置，不允许跳过
                */
                // 矩阵父壳：模型里可能缺 groupContainers，再用 DB 子容器判定是否仍有失败/取消可重试
                if (context.isRetryFailedContainer(container = container, stage = stage) &&
                    !hasRetryableMatrixChildrenInDb(container, lastTimeBuildContainers, stage.id)
                ) {
                    logger.info("[${context.buildId}|RETRY_SKIP_SUC_JOB|j(${container.containerId})|${container.name}")
                    context.containerSeq++
                    return@nextContainer
                }

                // --- 第3层循环：Element遍历处理 ---
                /*
                    #4518 整合组装Task和刷新已有Container的逻辑
                */
                pipelineContainerService.prepareBuildContainerTasks(
                    container = container,
                    context = context,
                    stage = stage,
                    buildContainers = buildContainersWithDetail,
                    buildTaskList = buildTaskList,
                    updateExistsContainer = updateExistsContainerWithDetail,
                    updateExistsTask = updateExistsTask,
                    containerBuildRecords = containerBuildRecords,
                    taskBuildRecords = taskBuildRecords,
                    lastTimeBuildTasks = lastTimeBuildTasks,
                    lastTimeBuildContainers = lastTimeBuildContainers
                )
                // 运行中重试,stage不需要更新
                if (context.retryOnRunningBuild) {
                    context.needUpdateStage = false
                }
                context.containerSeq++
            }

            // 非触发Stage填充默认参数
            var stageOption: PipelineBuildStageControlOption? = null
            var stageStatus = BuildStatus.QUEUE
            var stageStartTime: LocalDateTime? = null
            if (index != 0) {
                stageOption = PipelineBuildStageControlOption(
                    stageControlOption = stage.stageControlOption ?: StageControlOption(
                        enable = true,
                        runCondition = StageRunCondition.AFTER_LAST_FINISHED,
                        timeout = Timeout.DEFAULT_STAGE_TIMEOUT_HOURS
                    ),
                    finally = stage.finally,
                    fastKill = stage.fastKill
                )
                if (stage.name.isNullOrBlank()) stage.name = stage.id
                if (stage.tag == null) stage.tag = defaultStageTagId?.let { self -> listOf(self) }
            } else {
                stageStatus = BuildStatus.RUNNING // Stage-1 一开始就计算为启动
                stageStartTime = context.now
            }

            if (lastTimeBuildStages.isNotEmpty()) {
                // 前序 Stage 即使因 UNEXEC/CANCELED 的 post 被标脏，也禁止 resetBuildOption 清空审核组
                if (context.needUpdateStage && !context.allowResetStageReview()) {
                    logger.warn(
                        "${context.buildId}|SKIP_RESET_STAGE_REVIEW|#${stage.id}|${stage.status}|keep checkIn"
                    )
                    context.needUpdateStage = false
                }
                if (context.needUpdateStage) {
                    afterRetryStage = true
                    stage.resetBuildOption(true)
                    // 整体重跑才改起始时间；中途续上保留原起始时间，只清结束时间，结束时再写
                    val refreshStageStart = context.refreshStageRuntime(stage)
                    run findHistoryStage@{
                        lastTimeBuildStages.forEach {
                            if (it.stageId == stage.id!!) {
                                it.status = stageStatus
                                if (refreshStageStart) {
                                    it.startTime = stageStartTime
                                }
                                it.endTime = null
                                it.executeCount = context.executeCount
                                it.checkIn = stage.checkIn
                                it.checkOut = stage.checkOut
                                it.name = stage.name
                                updateExistsStage.add(it)
                                return@findHistoryStage
                            }
                        }
                    }
                }
                if (afterRetryStage) {
                    stage.executeCount?.let { count -> stage.executeCount = count + 1 }
                }
            } else {
                stage.resetBuildOption(true)
                buildStages.add(
                    PipelineBuildStage(
                        projectId = context.projectId,
                        pipelineId = context.pipelineId,
                        buildId = context.buildId,
                        stageId = stage.id!!,
                        seq = index,
                        status = stageStatus,
                        startTime = stageStartTime,
                        controlOption = stageOption,
                        checkIn = stage.checkIn,
                        checkOut = stage.checkOut,
                        stageIdForUser = stage.stageIdForUser,
                        name = stage.name
                    )
                )
            }

            // #10082 针对构建容器的第三方构建机组装复用互斥信息
            agentReuseMutexTree.checkVirtualRootAndResetJobType()
        }

        // #10082 使用互斥树节点重新回写Control和Container
        agentReuseMutexTree.rewriteModel(context, buildContainersWithDetail, fullModel, buildTaskList)

        context.pipelineParamMap[PIPELINE_START_TASK_ID] =
            BuildParameters(PIPELINE_START_TASK_ID, context.firstTaskId, readOnly = true)

        val retryInfo = if (buildInfo != null) {
            context.buildNum = buildInfo.buildNum
            BuildRetryInfo(
                status = context.startBuildStatus,
                rebuild = context.retryStartTaskId.isNullOrBlank(),
                nowTime = context.now,
                executeCount = context.executeCount,
                buildParameters = buildInfo.buildParameters?.let { self ->
                    val newList = self.toMutableList()
                    val retryCount = context.executeCount - 1
                    newList.find { it.key == PIPELINE_RETRY_COUNT }?.let { param ->
                        param.value = retryCount
                    } ?: run {
                        newList.add(BuildParameters(key = PIPELINE_RETRY_COUNT, value = retryCount)) // 不加readOnly，历史原因
                    }
                    newList
                },
                concurrencyGroup = context.concurrencyGroup,
                concurrencySubGroup = context.concurrencySubGroup,
                // 执行人要对齐到本次操作人：权限按操作人校验，插件也以操作人身份运行，
                // 记录上还写着原触发人的话，展示和实际执行身份就是脱节的。
                // 触发人则不覆盖，它代表构建因何而来，重试不改变触发来源
                startUser = context.userId
            )
        } else {
            // 自定义构建号生成, 如果是自定义构建号会有锁，放到事务外面防止影响整体事务性能
            context.genBuildNumAlias()
            null
        }

        dslContext.transaction { configuration ->
            val transactionContext = DSL.using(configuration)
            if (buildInfo != null) {
                // 运行时的重试不需要刷新重试信息
                if (!context.retryOnRunningBuild) {
                    pipelineBuildDao.updateBuildRetryInfo(
                        dslContext = transactionContext,
                        projectId = context.projectId,
                        pipelineId = context.pipelineId,
                        buildId = context.buildId,
                        retryInfo = retryInfo!!
                    )
                }
            } else {
                if (!context.debug) {
                    // 更新版本引用标识（草稿版本会是最新的版本，不会被清理，故无需处理草稿版本）。
                    // UPDATE 自身会对该版本行加写锁，天然与版本回收(deleteEarlyVersion)串行，无需额外悲观锁：
                    // - 若命中 1 行，则本事务持有该行写锁直到提交，令并发的 deleteEarlyVersion 串行等待，
                    //   待其重新判定 REFER_FLAG=true 后跳过该版本，保证本次构建正常执行；
                    // - 若命中 0 行，说明该版本不在版本表中：既可能是被并发回收(本次要修复的竞态)，
                    //   也可能是历史数据仅存于旧资源表(T_PIPELINE_RESOURCE)。此时与 getRecordModel 取模型的
                    //   兜底逻辑保持一致——仅当旧资源表也取不到该版本的 model 时，才判定为“版本已被回收且不可渲染”，
                    //   在写入任何构建记录之前抛异常回滚整个启动事务，杜绝产生无法渲染的“孤儿”构建；
                    //   否则(历史数据)保持既有行为放行，避免影响历史逻辑。
                    val affected = pipelineResourceVersionDao.updatePipelineVersionReferInfo(
                        dslContext = transactionContext,
                        projectId = context.projectId,
                        pipelineId = context.pipelineId,
                        versions = listOf(context.resourceVersion),
                        referFlag = true
                    )
                    if (affected == 0) {
                        val existInOldResource = pipelineResourceDao.getVersionModelString(
                            dslContext = transactionContext,
                            projectId = context.projectId,
                            pipelineId = context.pipelineId,
                            version = context.resourceVersion
                        ) != null
                        if (!existInOldResource) {
                            throw ErrorCodeException(
                                errorCode = ProcessMessageCode.ERROR_PIPELINE_VERSION_RECYCLED,
                                params = arrayOf(context.resourceVersion.toString())
                            )
                        }
                    }
                }
                context.watcher.start("updateBuildNum")
                // 构建号递增
                context.buildNum = pipelineBuildSummaryDao.updateBuildNum(
                    dslContext = transactionContext,
                    projectId = context.projectId,
                    pipelineId = context.pipelineId,
                    buildId = context.buildId,
                    buildNumAlias = context.buildNumAlias,
                    debug = context.debug
                )
                context.watcher.stop()
                // 创建构建记录
                pipelineBuildDao.create(dslContext = transactionContext, startBuildContext = context)
            }

            context.pipelineParamMap[PIPELINE_BUILD_NUM] = BuildParameters(
                key = PIPELINE_BUILD_NUM, value = context.buildNum.toString(), readOnly = true
            )
            if (buildInfo != null) {
                if (!context.retryOnRunningBuild) {
                    // 重试构建需要增加锁保护更新VAR表
                    context.watcher.start("startBuildBatchSetVariable")
                    buildVariableService.batchSetVariable(
                        dslContext = transactionContext,
                        projectId = context.projectId,
                        pipelineId = context.pipelineId,
                        buildId = context.buildId,
                        variables = context.pipelineParamMap
                    )
                }
            } else {
                // 全新构建不需要锁保护更新VAR表
                context.watcher.start("startBuildBatchSaveWithoutThreadSafety")
                buildVariableService.startBuildBatchSaveWithoutThreadSafety(
                    dslContext = transactionContext,
                    projectId = context.projectId,
                    pipelineId = context.pipelineId,
                    buildId = context.buildId,
                    variables = context.pipelineParamMap
                )
            }
            context.watcher.start("saveBuildRuntimeRecord")
            saveBuildRuntimeRecord(
                transactionContext = transactionContext,
                context = context,
                updateExistsStage = updateExistsStage,
                updateExistsContainer = updateExistsContainerWithDetail,
                updateExistsTask = updateExistsTask,
                buildStages = buildStages,
                buildContainers = buildContainersWithDetail,
                buildTaskList = buildTaskList,
                stageBuildRecords = stageBuildRecords,
                containerBuildRecords = containerBuildRecords,
                taskBuildRecords = taskBuildRecords
            )
            if (context.debug) repositoryVersionService.saveDebugBuildInfo(
                transactionContext = transactionContext,
                projectId = context.projectId,
                pipelineId = context.pipelineId,
                version = context.resourceVersion,
                buildId = context.buildId
            )
            context.watcher.stop()
        }

        // #8609 子流水线触发的构建在重试重新入队时，需在发出 BuildStartEvent 前将状态缓存置为 RUNNING：
        // 此时仍在子构建 BuildIdLock 保护下且尚未开始执行，严格保证 RUNNING 写入早于后续 BuildEndControl -> onFinish 终态写入，
        // 防止子构建秒级跑完后父步骤复用轮询时读到过期终态或被晚到的 RUNNING 覆盖导致死等。
        val isSubPipelineRetry =
            context.actionType == ActionType.RETRY && context.startType == StartType.PIPELINE
        if (isSubPipelineRetry && !context.retryOnRunningBuild && context.startBuildStatus.isReadyToRun()) {
            SubPipelineStatusService.markSubPipelineRunning(redisOperation, context.buildId)
        }

        when {
            context.retryOnRunningBuild -> {
                context.sendBuildStageEvent()
            }

            context.startBuildStatus.isReadyToRun() -> {
                context.sendBuildStartEvent()
            }

            context.triggerReviewers?.isNotEmpty() == true -> {
                prepareTriggerReview(
                    userId = context.userId,
                    triggerUser = context.triggerUser,
                    buildId = context.buildId,
                    pipelineId = context.pipelineId,
                    projectId = context.projectId,
                    triggerReviewers = context.triggerReviewers!!,
                    pipelineName = context.pipelineParamMap[PIPELINE_NAME]?.value?.toString() ?: context.pipelineId,
                    buildNum = context.buildNum.toString()
                )
                buildLogPrinter.addYellowLine(
                    buildId = context.buildId, message = "Waiting for the review of ${context.triggerReviewers}",
                    tag = TAG, containerHashId = JOB_ID, executeCount = 1,
                    jobId = null, stepId = TAG,
                    projectId = context.projectId,
                    pipelineId = context.pipelineId
                )
            }
        }

        LogUtils.printCostTimeWE(context.watcher, warnThreshold = 4000, errorThreshold = 8000)
        return BuildId(
            id = context.buildId,
            executeCount = context.executeCount,
            projectId = context.projectId,
            pipelineId = context.pipelineId,
            num = context.buildNum
        )
    }

    private fun StartBuildContext.genBuildNumAlias() {

        (if (!pipelineSetting?.buildNumRule.isNullOrBlank())
            PipelineBuildNumAliasLock(redisOperation = redisOperation, pipelineId = pipelineId)
        else null
            )?.use { pipelineBuildNumAliasLock ->
                watcher.start("genBuildNumAlias_lock")
                pipelineBuildNumAliasLock.lock()
                watcher.start("parsePipelineRule")
                buildNumAlias = pipelineRuleService.parsePipelineRule(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId,
                    busCode = PipelineRuleBusCodeEnum.BUILD_NUM.name,
                    ruleStr = pipelineSetting!!.buildNumRule!!
                )

                // 写自定义构建号信息
                if (!buildNumAlias.isNullOrBlank()) {
                    pipelineParamMap[PIPELINE_BUILD_NUM_ALIAS] =
                        BuildParameters(PIPELINE_BUILD_NUM_ALIAS, value = buildNumAlias!!, readOnly = true)
                }
                watcher.start("setCurrentDayBuildCount")
                // 设置流水线每日构建次数
                pipelineSettingService.setCurrentDayBuildCount(
                    transactionContext = dslContext,
                    projectId = projectId,
                    pipelineId = pipelineId
                )
                watcher.stop()
            }
    }

    private fun saveBuildRuntimeRecord(
        transactionContext: DSLContext,
        context: StartBuildContext,
        updateExistsStage: MutableList<PipelineBuildStage>,
        updateExistsContainer: MutableList<Pair<PipelineBuildContainer, Container>>,
        updateExistsTask: MutableList<PipelineBuildTask>,
        buildStages: ArrayList<PipelineBuildStage>,
        buildContainers: MutableList<Pair<PipelineBuildContainer, Container>>,
        buildTaskList: MutableList<PipelineBuildTask>,
        stageBuildRecords: MutableList<BuildRecordStage>,
        containerBuildRecords: MutableList<BuildRecordContainer>,
        taskBuildRecords: MutableList<BuildRecordTask>
    ) {
        val modelRecord = if (context.retryOnRunningBuild) {
            // 运行中重试复用同一执行次数的记录行，需清掉本次执行中已落库的终态详情
            // （Agent失联、Job超时这类入口在构建运行中就会写入），否则构建结束时的
            // IfAbsent 写入会被残留值挡住，页面展示的详情与最终状态不符
            pipelineBuildRecordService.clearBuildEndInfo(
                transactionContext = transactionContext,
                projectId = context.projectId,
                pipelineId = context.pipelineId,
                buildId = context.buildId,
                executeCount = context.executeCount
            )
            null
        } else {
            // 未指定重试起点即整条流水线重跑，起始时间留空，等触发阶段按当前时间写入。
            // 指定了起点（Stage/Job/插件续上）则继承上一轮的触发时间与起始时间，只让结束时间在本轮结束时重写。
            // 耗时不按这对起止算：本轮真正的起点记在 BUILD_CONCURRENCY_QUEUE 时间戳上，见 BuildTimeCostUtils
            val previous = if (context.retryStartTaskId.isNullOrBlank()) {
                null
            } else {
                recordModelDao.getRecord(
                    dslContext = transactionContext,
                    projectId = context.projectId,
                    pipelineId = context.pipelineId,
                    buildId = context.buildId,
                    executeCount = context.executeCount - 1
                )
            }
            BuildRecordModel(
                resourceVersion = context.resourceVersion, startUser = context.triggerUser,
                startType = context.startType.name, buildNum = context.buildNum,
                projectId = context.projectId, pipelineId = context.pipelineId,
                buildId = context.buildId, executeCount = context.executeCount,
                modelVar = mutableMapOf(), status = context.startBuildStatus.name,
                timestamps = mapOf(
                    BuildTimestampType.BUILD_CONCURRENCY_QUEUE to
                        BuildRecordTimeStamp(context.now.timestampmilli(), null)
                ),
                queueTime = previous?.queueTime ?: context.now,
                startTime = previous?.startTime
            )
        }
        // #8955 针对单独写入的插件记录可以覆盖根据build数据生成的记录
        val taskBuildRecordResult = mutableListOf<BuildRecordTask>()
        if (updateExistsTask.isNotEmpty()) {
            pipelineTaskService.batchUpdate(transactionContext, updateExistsTask)
            // #13577 失败跳过的步骤运行态已经更新，这里不再写本次执行记录。
            // addRecords 会按新的执行次数落一条记录，详情就会盖住上一次的失败结果。
            val tasksToRecord = updateExistsTask.filter { it.status != BuildStatus.SKIP }
            if (tasksToRecord.isNotEmpty()) {
                taskBuildRecordResult.addRecords(tasksToRecord.toMutableList(), context.resourceVersion)
            }
        }
        if (buildTaskList.isNotEmpty()) {
            pipelineTaskService.batchSave(transactionContext, buildTaskList)
            taskBuildRecordResult.addRecords(buildTaskList, context.resourceVersion)
        }
        taskBuildRecordResult.addAll(taskBuildRecords)
        if (updateExistsContainer.isNotEmpty()) {
            pipelineContainerService.batchUpdate(
                transactionContext, updateExistsContainer.map { it.first }
            )
            saveContainerRecords(transactionContext, updateExistsContainer, containerBuildRecords, context)
        }
        if (buildContainers.isNotEmpty()) {
            pipelineContainerService.batchSave(
                transactionContext, buildContainers.map { it.first }
            )
            saveContainerRecords(transactionContext, buildContainers, containerBuildRecords, context)
        }

        if (updateExistsStage.isNotEmpty()) {
            pipelineStageService.batchUpdate(transactionContext, updateExistsStage)
            saveStageRecords(transactionContext, updateExistsStage, stageBuildRecords, context)
        }
        if (buildStages.isNotEmpty()) {
            pipelineStageService.batchSave(transactionContext, buildStages)
            saveStageRecords(transactionContext, buildStages, stageBuildRecords, context)
        }
        pipelineBuildRecordService.batchSave(
            transactionContext, modelRecord, stageBuildRecords,
            containerBuildRecords, taskBuildRecordResult
        )
    }

    /**
     * 取上一轮记录里展示用的起始时间。
     *
     * 不能拿运行时表的起始时间当展示值：那一列每轮开跑都会被重写（Job 超时监控、运行时耗时都依赖本轮的值），
     * 续上第二次就会把展示的起点也带成上一轮的。记录表里的这个变量是一路继承下来的，取它才是最初那次的起点。
     */
    private fun inheritedStartTime(recordVar: Map<String, Any>, recordStartTime: LocalDateTime?): Long? {
        return (recordVar[Container::startTime.name] as? Number)?.toLong() ?: recordStartTime?.timestampmilli()
    }

    /**
     * 本轮续上了上一轮的 Job 时返回上一轮的记录，整体重跑、首次执行、运行中重试都返回 null。
     * 运行时表的起始时间在整体重跑时已被清空，留着值就说明是中途续上。
     */
    private fun previousContainerRecord(
        transactionContext: DSLContext,
        build: PipelineBuildContainer,
        context: StartBuildContext
    ): BuildRecordContainer? {
        if (context.retryOnRunningBuild || context.executeCount <= 1 || build.startTime == null) return null
        return recordContainerDao.getLatestRecord(
            dslContext = transactionContext, projectId = build.projectId, pipelineId = build.pipelineId,
            buildId = build.buildId, containerId = build.containerId, executeCount = context.executeCount - 1
        )
    }

    private fun saveContainerRecords(
        transactionContext: DSLContext,
        buildContainers: MutableList<Pair<PipelineBuildContainer, Container>>,
        containerBuildRecords: MutableList<BuildRecordContainer>,
        context: StartBuildContext
    ) {
        val resourceVersion = context.resourceVersion
        buildContainers.forEach { (build, detail) ->
            val containerVar = mutableMapOf<String, Any>()
            containerVar[Container::name.name] = detail.name
            containerVar[Container::startVMTaskSeq.name] = detail.startVMTaskSeq ?: 1
            detail.jobId?.let { jobId ->
                containerVar[Container::jobId.name] = jobId
            }
            build.containerHashId?.let { hashId ->
                containerVar[Container::containerHashId.name] = hashId
            }
            if (detail is VMBuildContainer) {
                detail.showBuildResource?.let {
                    containerVar[VMBuildContainer::showBuildResource.name] = it
                }
                detail.mutexGroup?.let {
                    containerVar[VMBuildContainer::mutexGroup.name] = it
                }
            } else if (detail is NormalContainer) {
                detail.mutexGroup?.let {
                    containerVar[VMBuildContainer::mutexGroup.name] = it
                }
            }
            if (detail.matrixGroupFlag == true) {
                containerVar[Container::elements.name] = detail.elements.map {
                    JsonUtil.toMutableMap(it)
                }
            }
            // 局部重试续上的 Job：记录表只留本轮的起止，否则两轮之间等人重试的空档会被算进本轮耗时；
            // 最初那次的起始时间转存到变量里，只给详情页展示
            val previous = previousContainerRecord(transactionContext, build, context)
            if (previous != null) {
                containerVar[Container::startTime.name] = inheritedStartTime(
                    recordVar = previous.containerVar, recordStartTime = previous.startTime
                ) ?: build.startTime!!.timestampmilli()
            }
            containerBuildRecords.add(
                BuildRecordContainer(
                    projectId = build.projectId, pipelineId = build.pipelineId,
                    resourceVersion = resourceVersion, buildId = build.buildId,
                    stageId = build.stageId, containerId = build.containerId,
                    containerType = build.containerType, executeCount = build.executeCount,
                    containPostTaskFlag = build.containPostTaskFlag, matrixGroupFlag = build.matrixGroupFlag,
                    matrixGroupId = build.matrixGroupId,
                    // #13577 未结束的重试保持 status 为空，详情不会提前转圈。
                    // 单步骤失败跳过的 Job 已是成功态，结束状态要写进本次记录。
                    status = build.status.takeIf { it.isFinish() }?.name,
                    // 局部重试续上：记录表只留本轮起止；失败跳过收口已是结束态，直接用运行态起止。
                    startTime = if (previous != null && !build.status.isFinish()) null else build.startTime,
                    endTime = build.endTime, timestamps = mapOf(), containerVar = containerVar
                )
            )
        }
    }

    /**
     * #13577 收集处于构建机复用链上的 jobId（复用方与被复用方都算），口径与 [AgentReuseMutexTree] 建树一致。
     * 被复用方自身的 dispatchType 看不出它被别人复用，只能反向从复用方的 value 里取。
     * value 可能是变量，两种写法都放进集合，避免解析不到时漏判。
     */
    private fun collectAgentReuseJobIds(fullModel: Model, variables: Map<String, String>): Set<String> {
        val jobIds = mutableSetOf<String>()
        fullModel.stages.forEach { stage ->
            stage.containers.forEach { container ->
                val dispatch = (container as? VMBuildContainer)?.dispatchType as? ThirdPartyAgentDispatch
                    ?: return@forEach
                if (!dispatch.agentType.isReuse()) return@forEach
                container.jobId?.let { jobIds.add(it) }
                jobIds.add(dispatch.value)
                // 这里只是为了判断“是否在复用链上”，表达式解析失败不应该影响构建启动，
                // 真正的报错留给后面的 AgentReuseMutexTree。
                runCatching { EnvReplacementParser.parse(dispatch.value, contextMap = variables) }
                    .getOrNull()?.let { jobIds.add(it) }
            }
        }
        return jobIds
    }

    private fun saveStageRecords(
        transactionContext: DSLContext,
        updateStageExistsRecord: MutableList<PipelineBuildStage>,
        stageBuildRecords: MutableList<BuildRecordStage>,
        context: StartBuildContext
    ) {
        // 与 Job 同一口径：续上的 Stage 记录表只留本轮起止，最初那次的起始时间转存到变量里给展示用
        val previousStages by lazy {
            recordStageDao.getLatestRecords(
                dslContext = transactionContext, projectId = context.projectId,
                pipelineId = context.pipelineId, buildId = context.buildId,
                executeCount = context.executeCount - 1
            ).associateBy { it.stageId }
        }
        updateStageExistsRecord.forEach { build ->
            val stageVar = mutableMapOf<String, Any>(Stage::name.name to (build.name ?: ""))
            val resumeAble = !context.retryOnRunningBuild && context.executeCount > 1 && build.startTime != null
            val previous = if (resumeAble) previousStages[build.stageId] else null
            if (previous != null) {
                stageVar[Stage::startTime.name] = inheritedStartTime(
                    recordVar = previous.stageVar, recordStartTime = previous.startTime
                ) ?: build.startTime!!.timestampmilli()
            }
            stageBuildRecords.add(
                BuildRecordStage(
                    projectId = build.projectId, pipelineId = build.pipelineId,
                    resourceVersion = context.resourceVersion, buildId = build.buildId,
                    stageId = build.stageId, stageSeq = build.seq,
                    executeCount = build.executeCount, stageVar = stageVar,
                    timestamps = mapOf(),
                    startTime = if (previous != null) null else build.startTime,
                    endTime = build.endTime
                )
            )
        }
    }

    fun approveTriggerReview(userId: String, buildInfo: BuildInfo) {
        val newBuildStatus = BuildStatus.QUEUE

        logger.info("[${buildInfo.buildId}|APPROVE_BUILD|userId($userId)|newBuildStatus=$newBuildStatus")
        val now = LocalDateTime.now()
        val executeCount = buildInfo.executeCount ?: 1
        dslContext.transaction { configuration ->
            val transactionContext = DSL.using(configuration)
            pipelineBuildDao.updateStatus(
                dslContext = transactionContext,
                projectId = buildInfo.projectId,
                buildId = buildInfo.buildId,
                oldBuildStatus = BuildStatus.TRIGGER_REVIEWING,
                newBuildStatus = newBuildStatus,
                startTime = now
            )
            recordModelDao.updateStatus(
                dslContext = transactionContext,
                projectId = buildInfo.projectId,
                buildId = buildInfo.buildId,
                buildStatus = newBuildStatus,
                executeCount = executeCount
            )
            buildLogPrinter.addYellowLine(
                buildId = buildInfo.buildId, message = "Approved by user($userId)",
                tag = TAG, containerHashId = JOB_ID, executeCount = 1,
                jobId = null, stepId = TAG,
                projectId = buildInfo.projectId,
                pipelineId = buildInfo.pipelineId
            )
            StartBuildContext.init4SendBuildStartEvent(
                userId = userId,
                buildId = buildInfo.buildId,
                pipelineId = buildInfo.pipelineId,
                projectId = buildInfo.projectId,
                resourceVersion = buildInfo.version,
                versionName = buildInfo.versionName,
                executeCount = executeCount,
                firstTaskId = buildInfo.firstTaskId,
                actionType = ActionType.START,
                startBuildStatus = BuildStatus.QUEUE,
                startType = StartType.toStartType(buildInfo.trigger),
                debug = buildInfo.debug,
                channelCode = buildInfo.channelCode
            ).apply {
                buildNoType = null // 该字段是需要遍历Model获得，不过在审核阶段为null，目前不影响功能逻辑。
            }.sendBuildStartEvent()
        }
    }

    fun disapproveTriggerReview(
        userId: String,
        buildId: String,
        pipelineId: String,
        projectId: String,
        executeCount: Int
    ) {
        val newBuildStatus = BuildStatus.FAILED
        logger.info("[$buildId|DISAPPROVE_BUILD|userId($userId)|pipelineId=$pipelineId")
        val (_, allStageStatus) = pipelineBuildRecordService.buildEnd(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            executeCount = executeCount,
            buildStatus = newBuildStatus,
            errorInfoList = null,
            errorMsg = "Rejected by $userId"
        )
        pipelineBuildDao.updateBuildStageStatus(
            dslContext = dslContext,
            projectId = projectId,
            buildId = buildId,
            stageStatus = allStageStatus,
            oldBuildStatus = BuildStatus.TRIGGER_REVIEWING,
            newBuildStatus = newBuildStatus,
            errorInfoList = listOf(
                ErrorInfo(
                    stageId = "", containerId = "",
                    taskId = "", taskName = "", atomCode = "",
                    errorType = ErrorType.USER.num, errorMsg = "Rejected by $userId in trigger review.",
                    errorCode = ProcessMessageCode.ERROR_TRIGGER_REVIEW_ABORT.toInt()
                )
            )
        )
        buildLogPrinter.addYellowLine(
            buildId = buildId, message = "Disapproved by user($userId)",
            tag = TAG, containerHashId = JOB_ID, executeCount = 1,
            jobId = null, stepId = TAG,
            projectId = projectId,
            pipelineId = pipelineId
        )
    }

    fun checkTriggerReviewer(
        userId: String,
        buildId: String,
        pipelineId: String,
        projectId: String
    ) = pipelineTriggerReviewDao.getTriggerReviewers(dslContext, projectId, pipelineId, buildId)
        ?.contains(userId) == true

    private fun StartBuildContext.sendBuildStartEvent() {
        // #8275 在发送运行或排队的开始事件时，进行排队计数+1
        pipelineBuildSummaryDao.updateQueueCount(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            queueIncrement = 1
        )
        // 将渠道标识传入事件，确保MQ消费线程中能恢复ChannelContext
        val channelCodeStr = channelCode.name
        pipelineEventDispatcher.dispatch(
            PipelineBuildStartEvent(
                source = "startBuild",
                projectId = projectId,
                pipelineId = pipelineId,
                userId = userId,
                buildId = buildId,
                taskId = firstTaskId,
                status = startBuildStatus,
                actionType = actionType,
                executeCount = executeCount,
                buildNoType = buildNoType // 该字段是需要遍历Model'获得，不过在审核阶段为null，不影响功能逻辑。
            ).apply { this.channelCode = channelCodeStr },
            // 监控事件
            PipelineBuildMonitorEvent(
                source = "startBuild",
                projectId = projectId,
                pipelineId = pipelineId,
                userId = userId,
                buildId = buildId,
                executeCount = executeCount
            ).apply { this.channelCode = channelCodeStr },
            // #3400 点启动处于DETAIL界面，以操作人视角，没有刷历史列表的必要，在buildStart真正启动时也会有HISTORY，减少负载
            PipelineBuildWebSocketPushEvent(
                source = "startBuild",
                projectId = projectId,
                pipelineId = pipelineId,
                userId = userId,
                buildId = buildId,
                // 刷新历史列表和详情页面
                refreshTypes = RefreshType.RECORD.binary
            ).apply { this.channelCode = channelCodeStr },
            // 广播构建排队事件
            PipelineBuildQueueBroadCastEvent(
                source = "startQueue",
                projectId = projectId,
                pipelineId = pipelineId,
                userId = userId,
                buildId = buildId,
                actionType = actionType,
                triggerType = startType.name
            ).apply { this.channelCode = channelCodeStr }
        )
    }

    private fun StartBuildContext.sendBuildStageEvent() {
        pipelineEventDispatcher.dispatch(
            PipelineBuildStageEvent(
                source = "runningBuildRetry|$buildId|$retryStartTaskId",
                projectId = projectId, pipelineId = pipelineId, userId = userId,
                buildId = buildId, stageId = retryTaskInStageId!!, actionType = actionType
            )
        )
        buildLogPrinter.addYellowLine(
            buildId = buildId,
            message = if (skipFailedTask) {
                "$userId skip the fail task"
            } else {
                "$userId retry fail task"
            },
            tag = retryStartTaskId!!,
            jobId = retryTaskInContainerId,
            executeCount = executeCount,
            stepId = null,
            projectId = projectId,
            pipelineId = pipelineId
        )
    }

    private fun prepareTriggerReview(
        userId: String,
        triggerUser: String,
        buildId: String,
        pipelineId: String,
        projectId: String,
        pipelineName: String,
        buildNum: String,
        triggerReviewers: List<String>
    ) {
        // #7565 如果是需要启动审核的则进入审核状态
        pipelineTriggerReviewDao.createReviewRecord(
            dslContext = dslContext,
            buildId = buildId,
            pipelineId = pipelineId,
            projectId = projectId,
            reviewers = triggerReviewers
        )
        pipelineEventDispatcher.dispatch(
            PipelineBuildReviewBroadCastEvent(
                source = "build waiting for REVIEW",
                projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, userId = userId,
                reviewType = BuildReviewType.TRIGGER_REVIEW,
                status = BuildStatus.REVIEWING.name,
                stageId = null, taskId = null
            ),
            PipelineBuildNotifyEvent(
                notifyTemplateEnum = PipelineNotifyTemplateEnum.PIPELINE_TRIGGER_REVIEW_NOTIFY_TEMPLATE.name,
                source = "build waiting for REVIEW",
                projectId = projectId, pipelineId = pipelineId,
                userId = userId, buildId = buildId,
                receivers = if (triggerReviewers.contains(triggerUser)) {
                    triggerReviewers
                } else {
                    triggerReviewers.plus(triggerUser)
                },
                titleParams = mutableMapOf(
                    "projectName" to "need to add in notifyListener",
                    "pipelineName" to pipelineName,
                    "buildNum" to buildNum
                ),
                bodyParams = mutableMapOf(
                    "projectName" to "need to add in notifyListener",
                    "pipelineName" to pipelineName,
                    "dataTime" to DateTimeUtil.formatDate(Date(), "yyyy-MM-dd HH:mm:ss"),
                    "reviewers" to triggerReviewers.joinToString(),
                    "triggerUser" to triggerUser
                ),
                position = null,
                stageId = null
            )
        )
    }

    private fun reviewParamsCheck(
        projectId: String,
        buildId: String,
        params: List<ManualReviewParam>,
        pipelineId: String,
        taskName: String,
        taskId: String
    ) {
        // feat: 检测stage审核参数与入参之间的不规范写法 #11853
        val variables = buildVariableService.getAllVariableWithType(projectId, buildId).associateBy { it.key }
        params.forEach {
            val prefix = "[$projectId][$pipelineId][$buildId][$taskId][$taskName]"
            variables[it.key]?.let { check ->
                logger.info("$prefix|11853_CHECK|TASK|reviewParams|key=${it.key}|")
                if (check.readOnly == true) {
                    logger.info("$prefix|11853_CHECK|TASK|READ_ONLY|key=${it.key}|")
                }
            }
            variables["variables.${it.key}"]?.let { check ->
                logger.info("$prefix|11853_CHECK|TASK|HAS_VARIABLES|key=${it.key}|")
                if (check.readOnly == true) {
                    logger.info("$prefix|11853_CHECK|TASK|VARIABLES_READ_ONLY|key=${it.key}|")
                }
            }
        }
    }

    /**
     * 手动审批
     */
    fun manualDealReview(taskId: String, userId: String, params: ReviewParam): Boolean {
        // # 5108 消除了人工审核非必要的事务，防止在发送MQ挂住时，导致的长时间锁定
        pipelineTaskService.getByTaskId(projectId = params.projectId, buildId = params.buildId, taskId = taskId)
            ?.run {
                if (status.isRunning()) {
                    taskParams[BS_MANUAL_ACTION] = params.status.toString()
                    taskParams[BS_MANUAL_ACTION_USERID] = userId
                    params.desc?.let { self -> taskParams[BS_MANUAL_ACTION_DESC] = self }
                    params.suggest?.let { self -> taskParams[BS_MANUAL_ACTION_SUGGEST] = self }
                    if (params.params.isNotEmpty()) {
                        taskParams[BS_MANUAL_ACTION_PARAMS] = JsonUtil.toJson(params.params, formatted = false)
                        buildVariableService.batchUpdateVariable(
                            projectId = projectId,
                            pipelineId = pipelineId,
                            buildId = buildId,
                            variables = params.params.associate { it.key to it.value.toString() }
                        )
                        reviewParamsCheck(
                            projectId = projectId,
                            buildId = buildId,
                            params = params.params,
                            pipelineId = pipelineId,
                            taskName = taskName,
                            taskId = taskId
                        )
                    }

                    taskBuildRecordService.updateTaskRecord(
                        projectId = projectId, pipelineId = pipelineId, buildId = buildId,
                        taskId = taskId, executeCount = executeCount ?: 1, buildStatus = null,
                        taskVar = mapOf(),
                        operation = "manualDealReview#$taskId",
                        timestamps = mapOf(
                            BuildTimestampType.TASK_REVIEW_PAUSE_WAITING to
                                BuildRecordTimeStamp(null, LocalDateTime.now().timestampmilli())
                        )
                    )

                    pipelineTaskService.updateTaskParam(
                        projectId = projectId,
                        buildId = buildId,
                        taskId = taskId,
                        taskParam = JsonUtil.toJson(taskParams, formatted = false)
                    )

                    pipelineEventDispatcher.dispatch(
                        PipelineBuildAtomTaskEvent(
                            source = "manualDealBuildTask",
                            projectId = projectId,
                            pipelineId = pipelineId,
                            userId = starter,
                            buildId = buildId,
                            stageId = stageId,
                            containerId = containerId,
                            containerHashId = containerHashId,
                            containerType = containerType,
                            taskId = taskId,
                            taskParam = taskParams,
                            actionType = ActionType.REFRESH,
                            executeCount = executeCount ?: 1
                        )
                    )
                    return true
                }
            }
        return false
    }

    /**
     * 认领构建任务
     */
    fun claimBuildTask(task: PipelineBuildTask, userId: String) {
        pipelineTaskService.updateTaskStatus(task = task, userId = userId, buildStatus = BuildStatus.RUNNING)
        pipelineEventDispatcher.dispatch(
            PipelineBuildWebSocketPushEvent(
                source = "updateTaskStatus",
                projectId = task.projectId,
                pipelineId = task.pipelineId,
                userId = userId,
                buildId = task.buildId,
                refreshTypes = RefreshType.STATUS.binary
            )
        )
    }

    /**
     * 完成认领构建的任务[completeTask]
     * [endBuild]表示最后一步，当前容器要结束
     */
    fun completeClaimBuildTask(
        completeTask: CompleteTask,
        endBuild: Boolean = false,
        endBuildMsg: String? = null
    ): PipelineBuildTask? {
        val buildTask = pipelineTaskService.getBuildTask(
            projectId = completeTask.projectId,
            buildId = completeTask.buildId,
            taskId = completeTask.taskId
        )
        if (buildTask != null) {
            pipelineTaskService.updateTaskStatus(
                task = buildTask,
                userId = completeTask.userId,
                buildStatus = completeTask.buildStatus,
                errorType = completeTask.errorType,
                errorCode = completeTask.errorCode,
                errorMsg = completeTask.errorMsg,
                platformCode = completeTask.platformCode,
                platformErrorCode = completeTask.platformErrorCode
            )
            // 刷新容器，下发后面的任务
            pipelineEventDispatcher.dispatch(
                PipelineBuildWebSocketPushEvent(
                    source = "updateTaskStatus",
                    projectId = buildTask.projectId,
                    pipelineId = buildTask.pipelineId,
                    userId = buildTask.starter,
                    buildId = buildTask.buildId,
                    refreshTypes = RefreshType.STATUS.binary
                ),
                PipelineBuildContainerEvent(
                    source = "completeClaimBuildTask",
                    projectId = buildTask.projectId,
                    pipelineId = buildTask.pipelineId,
                    userId = completeTask.userId,
                    buildId = buildTask.buildId,
                    stageId = buildTask.stageId,
                    containerId = buildTask.containerId,
                    containerHashId = buildTask.containerHashId,
                    containerType = buildTask.containerType,
                    actionType = if (endBuild) ActionType.END else ActionType.REFRESH,
                    errorCode = completeTask.errorCode ?: 0,
                    errorTypeName = completeTask.errorType?.getI18n(I18nUtil.getDefaultLocaleLanguage()),
                    executeCount = buildTask.executeCount,
                    reason = endBuildMsg ?: completeTask.errorMsg
                )
            )
        }
        return buildTask
    }

    fun updateBuildNo(
        projectId: String,
        pipelineId: String,
        buildNo: Int,
        debug: Boolean
    ) {
        pipelineBuildSummaryDao.updateBuildNo(dslContext, projectId, pipelineId, buildNo, debug)
    }

    fun updateExecuteCount(
        projectId: String,
        buildId: String,
        executeCount: Int
    ) {
        pipelineBuildDao.updateExecuteCount(dslContext, projectId, buildId, executeCount)
    }

    /**
     * 开始最新一次构建
     */
    fun startLatestRunningBuild(latestRunningBuild: LatestRunningBuild) {
        dslContext.transaction { configuration ->
            val transactionContext = DSL.using(configuration)
            val startTime = LocalDateTime.now()
            recordModelDao.updateStatus(
                dslContext = transactionContext,
                projectId = latestRunningBuild.projectId,
                buildId = latestRunningBuild.buildId,
                executeCount = latestRunningBuild.executeCount,
                buildStatus = BuildStatus.RUNNING
            )
            pipelineBuildDao.startBuild(
                dslContext = transactionContext,
                projectId = latestRunningBuild.projectId,
                buildId = latestRunningBuild.buildId,
                startTime = if (latestRunningBuild.executeCount == 1) startTime else null,
                debug = latestRunningBuild.debug
            )
            // debug下,不更新最近执行时间
            if (!latestRunningBuild.debug) {
                pipelineInfoDao.updateLatestStartTime(
                    dslContext = transactionContext,
                    projectId = latestRunningBuild.projectId,
                    pipelineId = latestRunningBuild.pipelineId,
                    startTime = startTime
                )
            }
            pipelineBuildSummaryDao.startLatestRunningBuild(
                dslContext = transactionContext,
                latestRunningBuild = latestRunningBuild,
                executeCount = latestRunningBuild.executeCount,
                debug = latestRunningBuild.debug
            )
        }
        pipelineEventDispatcher.dispatch(
            PipelineBuildWebSocketPushEvent(
                source = "buildStart",
                projectId = latestRunningBuild.projectId,
                pipelineId = latestRunningBuild.pipelineId,
                userId = latestRunningBuild.userId,
                buildId = latestRunningBuild.buildId,
                // 刷新历史列表、详情、状态页面
                refreshTypes = RefreshType.HISTORY.binary or
                    RefreshType.STATUS.binary or
                    RefreshType.RECORD.binary
            )
        )

        logger.info("[${latestRunningBuild.pipelineId}]|startLatestRunningBuild-${latestRunningBuild.buildId}")
    }

    /**
     * 结束构建
     * @param latestRunningBuild 最一次构建的要更新的状态信息
     * @param currentBuildStatus 当前一次构建的当前状态
     */
    fun finishLatestRunningBuild(
        latestRunningBuild: LatestRunningBuild,
        currentBuildStatus: BuildStatus,
        errorInfoList: List<ErrorInfo>?,
        timeCost: BuildRecordTimeCost?
    ) {
        if (currentBuildStatus.isReadyToRun() || currentBuildStatus.isNeverRun()) {
            // 减1,当作没执行过
            pipelineBuildSummaryDao.updateQueueCount(
                dslContext = dslContext,
                projectId = latestRunningBuild.projectId,
                pipelineId = latestRunningBuild.pipelineId,
                queueIncrement = -1
            )
        } else {
            pipelineBuildSummaryDao.finishLatestRunningBuild(
                dslContext = dslContext,
                latestRunningBuild = latestRunningBuild,
                isStageFinish = currentBuildStatus.name == BuildStatus.STAGE_SUCCESS.name,
                debug = latestRunningBuild.debug
            )
        }
        with(latestRunningBuild) {
            val executeTime = try {
                timeCost?.executeCost ?: getExecuteTime(latestRunningBuild.projectId, buildId)
            } catch (ignored: Throwable) {
                logger.warn("[$pipelineId]|getExecuteTime-$buildId exception:", ignored)
                0L
            }
            logger.info("[$pipelineId]|getExecuteTime-$buildId executeTime: $executeTime")

            val buildParameters = getBuildParametersFromStartup(projectId, buildId)
            // 修正推荐版本号过长和流水号重复更新导致的问题
            val recommendVersion = PipelineVarUtil.getRecommendVersion(buildParameters)
            logger.info("[$pipelineId]|getRecommendVersion-$buildId recommendVersion: $recommendVersion")
            val remark = buildVariableService.getVariable(projectId, pipelineId, buildId, PIPELINE_BUILD_REMARK)
            pipelineBuildDao.finishBuild(
                dslContext = dslContext,
                projectId = projectId,
                buildId = buildId,
                buildStatus = status,
                executeTime = executeTime,
                recommendVersion = recommendVersion,
                remark = remark,
                errorInfoList = errorInfoList,
                debug = debug
            )
            pipelineEventDispatcher.dispatch(
                PipelineBuildWebSocketPushEvent(
                    source = "startBuild",
                    projectId = projectId,
                    pipelineId = pipelineId,
                    userId = userId,
                    buildId = buildId,
                    // 刷新详情、状态页面
                    // #3400 在BuildEnd处会有HISTORY，历史列表此处不需要，减少负载
                    refreshTypes = RefreshType.STATUS.binary or RefreshType.RECORD.binary
                )
            )
            logger.info("[$pipelineId]|finishLatestRunningBuild-$buildId|status=$status")
        }
    }

    fun getBuildParametersFromStartup(
        projectId: String,
        buildId: String,
        queryDslContext: DSLContext? = null
    ): List<BuildParameters> {
        return try {
            val buildParameters = pipelineBuildDao.getBuildParameters(
                dslContext = queryDslContext ?: dslContext,
                projectId = projectId,
                buildId = buildId
            )
            return if (buildParameters.isNullOrEmpty()) {
                emptyList()
            } else {
                (JsonUtil.getObjectMapper().readValue(buildParameters) as List<BuildParameters>)
                    .filter { !it.key.startsWith(ElementUtils.skipPrefix) }
            }
        } catch (ignore: Exception) {
            emptyList()
        }
    }

    fun getExecuteTime(projectId: String, buildId: String): Long {
        val filter = setOf(
            EnvControlTaskType.VM.name,
            EnvControlTaskType.NORMAL.name,
            QualityGateInElement.classType,
            QualityGateOutElement.classType,
            ManualReviewUserTaskElement.classType
        )
        val executeTask = pipelineTaskService.listByBuildId(projectId, buildId)
            .filter { !filter.contains(it.taskType) }
        val stageJobTime = mutableMapOf<String, MutableMap<String, Long>>()
        executeTask.forEach { task ->
            val jobTime = stageJobTime.computeIfAbsent(task.stageId) { mutableMapOf() }
            jobTime[task.containerId] = (jobTime[task.containerId] ?: 0L) + (task.totalTime ?: 0L)
        }
        val containersByStage = pipelineContainerService.listByBuildId(projectId, buildId).groupBy { it.stageId }
        var executeTime = 0L
        stageJobTime.forEach { (stageId, jobTime) ->
            // Stage 之间串行，Stage 内按 dependOn 走关键路径：并行取最慢，串行链路相加
            executeTime += criticalPathCost(
                jobCosts = jobTime,
                dependencies = dependOnMap(containersByStage[stageId].orEmpty())
            )
        }
        return executeTime
    }

    /**
     * containerId -> 它直接依赖的 containerId。
     * 矩阵分裂后子 Job 自身通常没有 dependOn，继承矩阵组上的依赖，否则组依赖会被当成并行。
     */
    private fun dependOnMap(containers: List<PipelineBuildContainer>): Map<String, Set<String>> {
        val byId = containers.associateBy { it.containerId }
        return containers.associate { container ->
            val own = container.controlOption.jobControlOption.dependOnContainerId2JobIds?.keys ?: emptySet()
            val groupId = container.matrixGroupId
            val inherited = if (groupId.isNullOrBlank()) {
                emptySet()
            } else {
                byId[groupId]?.controlOption?.jobControlOption?.dependOnContainerId2JobIds?.keys ?: emptySet()
            }
            container.containerId to (own + inherited)
        }
    }

    fun getLastTimeBuild(projectId: String, pipelineId: String, debug: Boolean): BuildInfo? {
        return pipelineBuildDao.getLatestBuild(dslContext, projectId, pipelineId, debug)
    }

    fun getPipelineBuildHistoryCount(
        projectId: String,
        pipelineId: String,
        debugVersion: Int?
    ): Int {
        return pipelineBuildDao.count(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            debugVersion = debugVersion
        )
    }

    fun getBuilds(
        projectId: String,
        pipelineId: String?,
        buildStatus: Set<BuildStatus>?,
        debugVersion: Int?
    ): List<String> {
        return pipelineBuildDao.getBuilds(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildStatus = buildStatus,
            debugVersion = debugVersion
        )
    }

    fun getPipelineBuildHistoryCount(
        queryParam: BuildHistoryQueryParam,
        queryDslContext: DSLContext? = null
    ): Int {
        return pipelineBuildDao.count(
            dslContext = queryDslContext ?: dslContext,
            queryParam = queryParam
        )
    }

    fun getTotalBuildHistoryCount(
        projectId: String,
        pipelineId: String,
        status: List<BuildStatus>?,
        startTimeEndTime: Long? = null
    ): Int {
        val normal = pipelineBuildDao.countByStatus(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            status = status,
            startTimeEndTime = startTimeEndTime,
            onlyDebug = false
        )
        val debug = pipelineBuildDao.countByStatus(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            status = status,
            startTimeEndTime = startTimeEndTime,
            onlyDebug = true
        )
        return normal + debug
    }

    fun getAllBuildNum(projectId: String, pipelineId: String, debugVersion: Int? = null): Collection<Int> {
        return pipelineBuildDao.listPipelineBuildNum(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            debugVersion = debugVersion,
            offset = 0,
            limit = Int.MAX_VALUE
        )
    }

    // 获取流水线最后的构建号
    fun getLatestBuildId(projectId: String, pipelineId: String): String? {
        return pipelineBuildDao.getLatestBuild(dslContext, projectId, pipelineId, false)?.buildId
    }

    // 获取流水线最后完成的构建号
    fun getLatestFinishedBuildId(projectId: String, pipelineId: String): String? {
        return pipelineBuildDao.getLatestFinishedBuild(dslContext, projectId, pipelineId)?.buildId
    }

    // 获取流水线最后成功的构建号
    fun getLatestSucceededBuildId(projectId: String, pipelineId: String): String? {
        return pipelineBuildDao.getLatestSucceedBuild(dslContext, projectId, pipelineId)?.buildId
    }

    // 获取流水线最后失败的构建号
    fun getLatestFailedBuildId(projectId: String, pipelineId: String): String? {
        return pipelineBuildDao.getLatestFailedBuild(dslContext, projectId, pipelineId)?.buildId
    }

    fun getBuildIdByBuildNum(
        projectId: String,
        pipelineId: String,
        buildNum: Int,
        debugVersion: Int? = null,
        archiveFlag: Boolean? = false
    ): String? {
        return pipelineBuildDao.getBuildByBuildNum(
            dslContext = CommonUtils.getJooqDslContext(archiveFlag, ARCHIVE_SHARDING_DSL_CONTEXT),
            projectId = projectId,
            pipelineId = pipelineId,
            buildNum = buildNum,
            debugVersion = debugVersion
        )?.buildId
    }

    fun getBuildInfoByBuildNum(
        projectId: String,
        pipelineId: String,
        buildNum: Int,
        debugVersion: Int? = null,
        archiveFlag: Boolean? = false
    ): BuildInfo? {
        return pipelineBuildDao.getBuildByBuildNum(
            dslContext = CommonUtils.getJooqDslContext(archiveFlag, ARCHIVE_SHARDING_DSL_CONTEXT),
            projectId = projectId,
            pipelineId = pipelineId,
            buildNum = buildNum,
            debugVersion = debugVersion
        )
    }

    fun updateBuildVersionChangeFlag(
        projectId: String,
        pipelineId: String,
        buildId: String,
        versionChange: Boolean,
        archiveFlag: Boolean? = false
    ) {
        pipelineBuildDao.updateBuildVersionChangeFlag(
            dslContext = CommonUtils.getJooqDslContext(archiveFlag, ARCHIVE_SHARDING_DSL_CONTEXT),
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            versionChange = versionChange
        )
    }

    fun updateBuildInfoStatus2Queue(projectId: String, buildId: String, oldStatus: BuildStatus, showMsg: String) {
        pipelineBuildDao.updateBuildStageStatus(
            dslContext = dslContext,
            projectId = projectId,
            buildId = buildId,
            stageStatus = listOf(
                BuildStageStatus(
                    stageId = TRIGGER_STAGE,
                    name = TRIGGER_STAGE,
                    status = I18nUtil.getCodeLanMessage(BUILD_QUEUE),
                    showMsg = showMsg
                )
            ),
            oldBuildStatus = oldStatus,
            newBuildStatus = BuildStatus.QUEUE
        )
    }

    fun updateArtifactList(
        projectId: String,
        pipelineId: String,
        buildId: String,
        artifactListJsonString: String,
        artifactQualityList: String
    ): Boolean {
        return pipelineBuildDao.updateArtifactList(
            dslContext = dslContext,
            artifactList = artifactListJsonString,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            artifactQualityList = artifactQualityList
        ) == 1
    }

    fun updateBuildHistoryStageState(projectId: String, buildId: String, allStageStatus: List<BuildStageStatus>) {
        pipelineBuildDao.updateBuildStageStatus(
            dslContext = dslContext,
            projectId = projectId,
            buildId = buildId,
            stageStatus = allStageStatus
        )
    }

    fun updateRecommendVersion(projectId: String, buildId: String, recommendVersion: String) {
        pipelineBuildDao.updateRecommendVersion(dslContext, projectId, buildId, recommendVersion)
    }

    fun updateBuildParameters(
        projectId: String,
        pipelineId: String,
        buildId: String,
        buildParameters: Collection<BuildParameters>,
        debug: Boolean
    ): Boolean {
        return pipelineBuildDao.updateBuildParameters(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            buildParameters = buildParameters,
            debug = debug
        )
    }

    fun concurrencyCancelBuildPipeline(
        projectId: String,
        pipelineId: String,
        buildId: String,
        userId: String,
        groupName: String,
        detailUrl: String,
        reasonMessage: String? = null
    ) {
        val redisLock = BuildIdLock(redisOperation = redisOperation, buildId = buildId)
        try {
            redisLock.lock()
            val buildInfo = getBuildInfo(projectId, pipelineId, buildId)
            val tasks = pipelineTaskService.getRunningTask(projectId, buildId)
            tasks.forEach { task ->
                val taskId = task["taskId"]?.toString() ?: ""
                val stepId = task["stepId"]?.toString() ?: ""
                logger.info("build($buildId) shutdown by $userId, taskId: $taskId, status: ${task["status"] ?: ""}")
                val containerId = task["containerId"]?.toString() ?: ""
                // #7599 兼容短时间取消状态异常优化
                TaskUtils.recordCancelTaskId(
                    redisOperation = redisOperation,
                    buildId = buildId,
                    containerId = containerId,
                    taskId = taskId
                )
                buildLogPrinter.addYellowLine(
                    buildId = buildId,
                    message = reasonMessage ?: (
                        "[concurrency] Canceling since <a target='_blank' href='$detailUrl'>" +
                            "a higher priority waiting request</a> for group($groupName) exists"
                        ),
                    tag = taskId,
                    containerHashId = task["containerId"]?.toString() ?: "",
                    executeCount = task["executeCount"] as? Int ?: 1,
                    jobId = null, stepId = stepId,
                    projectId = projectId,
                    pipelineId = pipelineId
                )
            }
            if (tasks.isEmpty()) {
                buildLogPrinter.addRedLine(
                    buildId = buildId,
                    message = reasonMessage ?: (
                        "[concurrency] Canceling all since <a target='_blank' href='$detailUrl'>" +
                            "a higher priority waiting request</a> for group($groupName) exists"
                        ),
                    tag = "QueueInterceptor",
                    containerHashId = "",
                    // 重试后的构建被并发挤出时，日志要落在当前执行次数上，否则只能在第 1 次里看到
                    executeCount = buildInfo?.executeCount ?: 1,
                    jobId = null, stepId = "QueueInterceptor",
                    projectId = projectId,
                    pipelineId = pipelineId
                )
            }
            try {
                cancelBuild(
                    projectId = projectId,
                    pipelineId = pipelineId,
                    buildId = buildId,
                    userId = userId,
                    executeCount = buildInfo?.executeCount ?: 1,
                    buildStatus = BuildStatus.CANCELED,
                    buildEndInfo = BuildEndInfo.ofCancelSystem(
                            reasonCode = ProcessMessageCode.BK_BUILD_CANCEL_SYSTEM_CONCURRENCY_PRIORITY,
                            reasonParams = listOf(groupName)
                        )
                )
                logger.info("Cancel the pipeline($pipelineId) of instance($buildId) by the user($userId)")
            } catch (t: Throwable) {
                logger.warn("Fail to shutdown the build($buildId) of pipeline($pipelineId)", t)
            }
        } finally {
            redisLock.unlock()
        }
    }

    fun updateAsyncStatus(
        projectId: String,
        pipelineId: String,
        buildId: String,
        taskId: String,
        executeCount: Int,
        asyncStatus: String
    ) {
        taskBuildRecordService.updateAsyncStatus(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            taskId = taskId,
            executeCount = executeCount,
            asyncStatus = asyncStatus
        )
    }

    fun getBuildVariableService(
        projectId: String,
        pipelineId: String,
        buildId: String,
        keys: Set<String>
    ): Map<String, String> {
        return buildVariableService.getAllVariable(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            keys = keys
        )
    }

    fun transferWebhookType(webhookType: String?) = when (webhookType) {
        CodeType.SCM_GIT.name -> CodeType.GIT.name
        CodeType.SCM_SVN.name -> CodeType.SVN.name
        else -> webhookType
    }

    fun listLightPipelineBuildHistory(
        query: PipelineBuildQuery
    ): List<LightBuildHistory> {
        return pipelineBuildDao.listLightPipelineBuildInfo(
            dslContext = dslContext,
            query = query
        )
    }

    fun getLightPipelineBuildHistoryCount(
        query: PipelineBuildQuery
    ): Int {
        return pipelineBuildDao.lightPipelineBuildHistoryCount(
            dslContext = dslContext,
            query = query
        )
    }
}
