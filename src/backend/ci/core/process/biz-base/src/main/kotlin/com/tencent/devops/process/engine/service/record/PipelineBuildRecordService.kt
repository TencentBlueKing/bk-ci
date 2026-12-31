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

package com.tencent.devops.process.engine.service.record

import com.fasterxml.jackson.core.type.TypeReference
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.ErrorInfo
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.api.util.Watcher
import com.tencent.devops.common.api.util.timestampmilli
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.db.pojo.ARCHIVE_SHARDING_DSL_CONTEXT
import com.tencent.devops.common.event.dispatcher.pipeline.PipelineEventDispatcher
import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.container.Container
import com.tencent.devops.common.pipeline.container.NormalContainer
import com.tencent.devops.common.pipeline.container.VMBuildContainer
import com.tencent.devops.common.pipeline.enums.BuildEndCategory
import com.tencent.devops.common.pipeline.enums.BuildEndType
import com.tencent.devops.common.pipeline.enums.BuildRecordTimeStamp
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.enums.StartType
import com.tencent.devops.common.pipeline.pojo.BuildEndInfo
import com.tencent.devops.common.pipeline.pojo.BuildFormProperty
import com.tencent.devops.common.pipeline.pojo.EndPosition
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.time.BuildRecordTimeCost
import com.tencent.devops.common.pipeline.pojo.time.BuildTimestampType
import com.tencent.devops.common.pipeline.utils.BuildEndPositionCollector
import com.tencent.devops.common.pipeline.utils.ModelUtils
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.service.utils.CommonUtils
import com.tencent.devops.common.service.utils.LogUtils
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.constant.ProcessMessageCode.BK_CI_DEFAULT_WEBHOOK_TRIGGER_ALIAS
import com.tencent.devops.process.dao.BuildDetailDao
import com.tencent.devops.process.dao.record.BuildRecordContainerDao
import com.tencent.devops.process.dao.record.BuildRecordModelDao
import com.tencent.devops.process.dao.record.BuildRecordStageDao
import com.tencent.devops.process.dao.record.BuildRecordTaskDao
import com.tencent.devops.process.dao.record.BuildRecordVarPath
import com.tencent.devops.process.engine.atom.AtomUtils
import com.tencent.devops.process.engine.common.BuildTimeCostUtils.generateBuildTimeCost
import com.tencent.devops.process.engine.dao.PipelineBuildDao
import com.tencent.devops.process.engine.dao.PipelineBuildSummaryDao
import com.tencent.devops.process.engine.dao.PipelineBuildVarDao
import com.tencent.devops.process.engine.dao.PipelineResourceDao
import com.tencent.devops.process.engine.dao.PipelineResourceDraftVersionDao
import com.tencent.devops.process.engine.dao.PipelineResourceVersionDao
import com.tencent.devops.process.engine.dao.PipelineTriggerReviewDao
import com.tencent.devops.process.engine.pojo.BuildInfo
import com.tencent.devops.process.engine.service.PipelineArtifactQualityService
import com.tencent.devops.process.engine.service.PipelineInfoService
import com.tencent.devops.process.engine.service.PipelineRepositoryService
import com.tencent.devops.process.engine.utils.ContainerUtils
import com.tencent.devops.process.pojo.BatchFetchRecordResp
import com.tencent.devops.process.pojo.BuildStageStatus
import com.tencent.devops.process.pojo.pipeline.ModelRecord
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordContainer
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordModel
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordStage
import com.tencent.devops.process.pojo.pipeline.record.BuildRecordTask
import com.tencent.devops.process.pojo.task.PipelineFailTaskDetail
import com.tencent.devops.process.service.StageTagService
import com.tencent.devops.process.service.record.PipelineRecordModelService
import com.tencent.devops.process.util.BuildMsgUtils
import com.tencent.devops.process.utils.BuildVarOverflowUtils
import com.tencent.devops.process.utils.PipelineVarUtil
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import javax.ws.rs.core.Response

@Suppress(
    "LongParameterList",
    "ComplexMethod",
    "ReturnCount",
    "NestedBlockDepth",
    "LongMethod"
)
@Service
class PipelineBuildRecordService @Autowired constructor(
    private val pipelineRepositoryService: PipelineRepositoryService,
    private val pipelineBuildSummaryDao: PipelineBuildSummaryDao,
    private val pipelineTriggerReviewDao: PipelineTriggerReviewDao,
    private val dslContext: DSLContext,
    private val recordModelDao: BuildRecordModelDao,
    private val recordStageDao: BuildRecordStageDao,
    private val recordContainerDao: BuildRecordContainerDao,
    private val recordTaskDao: BuildRecordTaskDao,
    private val pipelineBuildVarDao: PipelineBuildVarDao,
    private val buildDetailDao: BuildDetailDao,
    private val client: Client,
    private val pipelineInfoService: PipelineInfoService,
    private val pipelineArtifactQualityService: PipelineArtifactQualityService,
    recordModelService: PipelineRecordModelService,
    pipelineResourceDao: PipelineResourceDao,
    pipelineBuildDao: PipelineBuildDao,
    pipelineResourceVersionDao: PipelineResourceVersionDao,
    redisOperation: RedisOperation,
    stageTagService: StageTagService,
    pipelineEventDispatcher: PipelineEventDispatcher,
    pipelineResourceDraftVersionDao: PipelineResourceDraftVersionDao
) : BaseBuildRecordService(
    dslContext = dslContext,
    buildRecordModelDao = recordModelDao,
    stageTagService = stageTagService,
    pipelineEventDispatcher = pipelineEventDispatcher,
    redisOperation = redisOperation,
    recordModelService = recordModelService,
    pipelineResourceDao = pipelineResourceDao,
    pipelineBuildDao = pipelineBuildDao,
    pipelineResourceVersionDao = pipelineResourceVersionDao,
    pipelineResourceDraftVersionDao = pipelineResourceDraftVersionDao
) {

    @Value("\${pipeline.build.retry.limit_days:21}")
    private var retryLimitDays: Int = 0

    companion object {
        val logger = LoggerFactory.getLogger(PipelineBuildRecordService::class.java)!!

        /** 单次执行快照进 `MODEL_VAR` 的大变量引用串条数上限。 */
        const val LARGE_VARIABLES_MAX = 200

        // 取消原因的短期缓存键前缀，键内包含执行次数以区分重试轮次
        private const val CANCEL_REASON_KEY_PREFIX = "pipeline:build:cancelReason"

        // 缓存有效期，需覆盖父构建取消到子流水线级联取消之间的消息投递与消费耗时
        private const val CANCEL_REASON_EXPIRE_SECONDS = 1800L
    }

    fun batchSave(
        transactionContext: DSLContext?,
        model: BuildRecordModel?,
        stageList: List<BuildRecordStage>?,
        containerList: List<BuildRecordContainer>?,
        taskList: List<BuildRecordTask>?
    ) {
        val dsl = transactionContext ?: dslContext
        model?.let { recordModelDao.createRecord(dsl, model) }
        stageList?.let { recordStageDao.batchSave(dsl, stageList) }
        containerList?.let { recordContainerDao.batchSave(dsl, containerList) }
        taskList?.let { recordTaskDao.batchSave(dsl, taskList) }
    }

    private fun checkPassDays(startTime: Long?): Boolean {
        if (retryLimitDays < 0 || startTime == null) {
            return true
        }
        return (System.currentTimeMillis() - startTime) < TimeUnit.DAYS.toMillis(retryLimitDays.toLong())
    }

    /**
     * 查询ModelRecord
     * @param projectId: 项目Id
     * @param pipelineId: 流水线Id
     * @param buildId: 构建Id
     * @param refreshStatus: 是否刷新状态
     * @param executeCount: 执行次数
     * @param archiveFlag: 归档标识
     */
    fun getBuildRecord(
        projectId: String,
        pipelineId: String,
        buildId: String,
        refreshStatus: Boolean = true,
        executeCount: Int? = null,
        encryptedFlag: Boolean? = false,
        archiveFlag: Boolean? = false
    ): ModelRecord? {
        val queryDslContext = CommonUtils.getJooqDslContext(archiveFlag, ARCHIVE_SHARDING_DSL_CONTEXT)
        val buildInfo = pipelineBuildDao.getBuildInfo(
            dslContext = queryDslContext,
            projectId = projectId,
            buildId = buildId
        ) ?: throw ErrorCodeException(
            statusCode = Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
            params = arrayOf(buildId)
        )
        if (projectId != buildInfo.projectId || pipelineId != buildInfo.pipelineId) {
            throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_PIPELINE_EXISTS_BY_ID,
                params = arrayOf(pipelineId)
            )
        }
        return getBuildRecord(
            buildInfo = buildInfo,
            executeCount = executeCount,
            refreshStatus = refreshStatus,
            encryptedFlag = encryptedFlag,
            archiveFlag = archiveFlag
        )
    }

    /**
     * 查询ModelRecord
     * @param buildInfo: 构建信息
     * @param executeCount: 查询的执行次数
     * @param refreshStatus: 是否刷新状态
     */
    fun getBuildRecord(
        userId: String? = null,
        buildInfo: BuildInfo,
        executeCount: Int?,
        refreshStatus: Boolean = true,
        encryptedFlag: Boolean? = false,
        archiveFlag: Boolean? = false
    ): ModelRecord? {
        // 直接取构建记录数据，防止接口传错
        val projectId = buildInfo.projectId
        val pipelineId = buildInfo.pipelineId
        val buildId = buildInfo.buildId
        logger.info("[$$buildId|$projectId|QUERY_BUILD_RECORD|$refreshStatus|executeCount=$executeCount")
        val watcher = Watcher(id = "getBuildRecord#$buildId")

        // 如果请求的次数为空或者为负数则填补为最新的次数，旧数据直接按第一次查询
        var fixedExecuteCount = fixedExecuteCount(
            projectId = projectId,
            buildId = buildId,
            executeCount = executeCount,
            buildInfo = buildInfo
        )
        watcher.start("buildRecordModel")
        val queryDslContext = CommonUtils.getJooqDslContext(archiveFlag, ARCHIVE_SHARDING_DSL_CONTEXT)
        val buildRecordModel = recordModelDao.getRecord(
            dslContext = queryDslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            executeCount = fixedExecuteCount
        )
        watcher.start("genRecordModel")
        val version = buildInfo.version
        val model = if (buildRecordModel != null) {
            val record = getRecordModel(
                projectId = projectId, pipelineId = pipelineId,
                version = version, buildId = buildId,
                fixedExecuteCount = fixedExecuteCount,
                buildRecordModel = buildRecordModel,
                queryDslContext = queryDslContext,
                debug = buildInfo.debug
            )
            if (record == null) fixedExecuteCount = buildInfo.executeCount
            record
        } else {
            null
        } ?: run {
            logger.warn(
                "RECORD|turn to detail($buildId)|executeCount=$executeCount|" +
                    "fixedExecuteCount=$fixedExecuteCount"
            )
            watcher.start("getDetailModel")
            val record = buildDetailDao.get(queryDslContext, projectId, buildId) ?: return null
            val detail = JsonUtil.to(record.model, Model::class.java)
            fixDetailTimeCost(buildInfo, detail)
            detail
        }
        watcher.start("getPipelineInfo")
        val pipelineInfo = pipelineRepositoryService.getPipelineInfo(
            projectId = projectId, pipelineId = buildInfo.pipelineId, queryDslContext = queryDslContext
        ) ?: return null

        val buildSummaryRecord = pipelineBuildSummaryDao.get(
            dslContext = queryDslContext,
            projectId = projectId,
            pipelineId = buildInfo.pipelineId
        )
        val elementSensitiveParamInfos = if (encryptedFlag == true) {
            AtomUtils.getModelElementSensitiveParamInfos(projectId, model, client)
        } else {
            null
        }
        // 判断需要刷新状态，目前只会改变canRetry & canSkip 状态
        // #7983 仅当查看最新一次执行记录时可以选择重试
        if (refreshStatus && fixedExecuteCount == buildInfo.executeCount && archiveFlag != true) {
            // #4245 仅当在有限时间内并已经失败或者取消(终态)的构建上可尝试重试或跳过
            // #6400 无需流水线是终态就可以进行task重试
            if (checkPassDays(buildInfo.startTime)) {
                ModelUtils.refreshCanRetry(model)
            }
        }
        watcher.start("fixModel")
        val triggerContainer = model.getTriggerContainer()
        triggerContainer.buildNo?.apply {
            currentBuildNo = if (buildInfo.debug) {
                buildSummaryRecord?.debugBuildNo
            } else {
                buildSummaryRecord?.buildNo
            } ?: buildNo
        }
        val params = triggerContainer.params
        val newParams = ArrayList<BuildFormProperty>(params.size)
        params.forEach {
            // 变量名从旧转新: 兼容从旧入口写入的数据转到新的流水线运行
            val newVarName = PipelineVarUtil.oldVarToNewVar(it.id)
            if (!newVarName.isNullOrBlank()) newParams.add(it.copy(id = newVarName)) else newParams.add(it)
        }
        triggerContainer.params = newParams

        // #4531 兼容历史构建的页面显示
        model.stages.forEach { stage ->
            stage.resetBuildOption()
            // #4518 兼容历史构建的containerId作为日志JobId，发布后新产生的groupContainers无需校准
            stage.containers.forEach { container ->
                fixContainerDetail(container)
                container.fetchGroupContainers()?.forEach { groupContainer ->
                    fixContainerDetail(groupContainer)
                }
                elementSensitiveParamInfos?.let {
                    container.elements.forEach { e ->
                        pipelineInfoService.transferSensitiveParam(e, elementSensitiveParamInfos)
                    }
                }
            }
            stage.elapsed = stage.elapsed ?: stage.timeCost?.totalCost
        }
        val triggerReviewers = pipelineTriggerReviewDao.getTriggerReviewers(
            dslContext = queryDslContext,
            projectId = projectId,
            pipelineId = pipelineInfo.pipelineId,
            buildId = buildId
        )
        watcher.start("startUserList")

        val recordList = getRecordInfo(
            pipelineId = pipelineInfo.pipelineId,
            projectId = projectId,
            buildId = buildId,
            queryDslContext = queryDslContext
        )
        watcher.start("parseTriggerInfo")
        val triggerInfo = if (buildInfo.trigger == StartType.WEB_HOOK.name) {
            val classType = triggerContainer.elements
                .find { it.status == BuildStatus.SUCCEED.name }
                ?.getClassType()
            val alias = classType?.let {
                I18nUtil.getCodeLanMessage(messageCode = "$it.alias", defaultMessage = "")
            }
            if (alias.isNullOrBlank()) {
                I18nUtil.getCodeLanMessage(messageCode = BK_CI_DEFAULT_WEBHOOK_TRIGGER_ALIAS)
            } else {
                alias
            }
        } else {
            StartType.toReadableString(
                buildInfo.trigger,
                buildInfo.channelCode,
                I18nUtil.getLanguage(I18nUtil.getRequestUserId())
            )
        }
        val queueTime = buildRecordModel?.queueTime?.timestampmilli() ?: buildInfo.queueTime
        val startTime = buildRecordModel?.startTime?.timestampmilli()
        val endTime = buildRecordModel?.endTime?.timestampmilli()
        val queueTimeCost = startTime?.let { it - queueTime } ?: endTime?.let { it - queueTime }
        val versionChange = run {
            if (buildInfo.buildNum == 1 || buildInfo.versionChange == false || buildInfo.debug) {
                return@run false // 返回 run 块的结果
            }

            if (buildInfo.versionChange == true) {
                return@run true
            }

            val prevBuildInfo = pipelineBuildDao.getBuildByBuildNum(
                dslContext = CommonUtils.getJooqDslContext(archiveFlag, ARCHIVE_SHARDING_DSL_CONTEXT),
                projectId = projectId,
                pipelineId = pipelineId,
                buildNum = buildInfo.buildNum - 1,
                debugVersion = null
            )

            prevBuildInfo != null && prevBuildInfo.version != buildInfo.version
        }
        watcher.start("buildEndInfo")
        // 构建运行总时长：从构建开始到结束，未结束时按当前时刻计算；排队中未启动的构建为空
        // 需在apply块外计算，避免块内endTime被BuildEndInfo.endTime属性遮蔽
        val buildRunCostTime = startTime?.let { (endTime ?: System.currentTimeMillis()) - it }
        // 合成终态必须与页面状态标签同源取记录表状态：详情记录先落终态、构建历史表随后才更新，
        // 若用滞后的 buildInfo.status，构建结束瞬间推送的详情会因状态还是运行中而合成不出来（#13477）
        val recordStatus = buildRecordModel?.status?.let { BuildStatus.parse(it) } ?: buildInfo.status
        // Job 超时、心跳会在运行中先把成因写入 modelVar，但那只结束当前 Job / 构建机，
        // 构建本身还在跑。运行中把这份取消卡片返回去，页面就会「状态：运行中 / 卡片：已取消」。
        // STAGE_SUCCESS 不在 isFinish() 里，但是阶段准入挂起/驳回的终态，已落库的卡片必须保留。
        // 其余运行中状态不读这份提前落库的详情；阶段准入审核仍由 synthesizeEndInfo 合成。
        // 失败/取消位置只在要对齐已落库卡片时才扫模型。运行中详情、以及没有落库的成功构建用不上。
        // 没有落库时的现算由 synthesize 按状态再扫，避免每次轮询都先空扫两遍。
        val storedRaw = if (recordStatus.isFinish() || recordStatus == BuildStatus.STAGE_SUCCESS) {
            parseBuildEndInfo(buildRecordModel?.modelVar)
        } else {
            null
        }
        val modelFailPositions = if (storedRaw != null) {
            BuildEndPositionCollector.collectFailPositions(model)
        } else {
            emptyList()
        }
        val modelCancelPositions = if (storedRaw != null) {
            BuildEndPositionCollector.collectCancelPositions(model)
        } else {
            emptyList()
        }
        val storedEndInfo = storedRaw
            ?.alignedTo(
                status = recordStatus,
                model = model,
                modelFailPositions = modelFailPositions,
                modelCancelPositions = modelCancelPositions,
                latestStatusAtEnd = { pos -> latestStatusAtEnd(pos, model) }
            )
            ?.withoutMatrixGroupShells(model)
            ?.refineUserCancelCount()
        val buildEndInfo = (
            storedEndInfo ?: synthesizeEndInfo(
                status = recordStatus,
                model = model,
                buildEndTime = endTime,
                cancelUser = buildRecordModel?.cancelUser
            )
            )?.apply {
            totalCostTime = buildRunCostTime
            // 与 endType 恒定同类；读取侧会先按最终状态对齐，避免取消提前落库与失败终态错配
            endCategory = endType.category
            reasonCode?.let { code ->
                reason = I18nUtil.getCodeLanMessage(
                    messageCode = code,
                    params = reasonParams?.toTypedArray(),
                    defaultMessage = reason
                )
            }
            reason = BuildEndPositionCollector.toDisplayReason(reason)
            endTypeDesc = translateEndType(endType)
            positions?.forEach { pos ->
                val status = BuildStatus.parse(pos.statusAtEnd)
                pos.statusAtEndDesc = pauseTerminatedStatusDesc(pos, model, status)
                    ?: I18nUtil.getCodeLanMessage(
                        messageCode = "buildStatus.${status.statusName}",
                        defaultMessage = pos.statusAtEnd
                    )
                pos.endTypeDesc = pos.endType?.let { translateEndType(it) }
                pos.reasonCode?.let { code ->
                    pos.reason = I18nUtil.getCodeLanMessage(
                        messageCode = code,
                        params = pos.reasonParams?.toTypedArray(),
                        defaultMessage = pos.reason
                    )
                }
                pos.reason = BuildEndPositionCollector.toDisplayReason(pos.reason)
                pos.errorMsg = BuildEndPositionCollector.toDisplayReason(
                    raw = pos.errorMsg,
                    maxLength = BuildEndPositionCollector.ERROR_MSG_MAX
                )
            }
        }
        LogUtils.printCostTimeWE(watcher)
        return ModelRecord(
            id = buildInfo.buildId,
            pipelineId = buildInfo.pipelineId,
            pipelineName = model.name,
            userId = buildInfo.startUser,
            triggerUser = buildInfo.triggerUser,
            trigger = triggerInfo,
            queueTime = queueTime,
            startTime = startTime,
            queueTimeCost = queueTimeCost,
            endTime = endTime,
            status = buildRecordModel?.status ?: buildInfo.status.name,
            model = model,
            currentTimestamp = System.currentTimeMillis(),
            buildNum = buildInfo.buildNum,
            cancelUserId = buildRecordModel?.cancelUser,
            curVersion = buildInfo.version,
            curVersionName = buildInfo.versionName,
            latestVersion = pipelineInfo.version,
            latestBuildNum = if (buildInfo.debug) {
                buildSummaryRecord?.debugBuildNum
            } else {
                buildSummaryRecord?.buildNum
            } ?: -1,
            lastModifyUser = pipelineInfo.lastModifyUser,
            executeTime = buildInfo.executeTime, // 只为兼容接口，该字段不准确
            errorInfoList = buildRecordModel?.errorInfoList,
            stageStatus = buildInfo.stageStatus,
            triggerReviewers = triggerReviewers,
            executeCount = fixedExecuteCount,
            startUserList = recordList.map { it.startUser },
            buildMsg = BuildMsgUtils.getBuildMsg(
                buildMsg = buildInfo.buildMsg,
                startType = StartType.toStartType(buildInfo.trigger),
                channelCode = buildInfo.channelCode
            ),
            material = buildInfo.material,
            remark = buildInfo.remark,
            debug = buildInfo.debug,
            webhookInfo = buildInfo.webhookInfo,
            templateInfo = pipelineInfo.templateInfo,
            recordList = recordList,
            artifactQuality = pipelineArtifactQualityService.buildArtifactQuality(
                userId = userId ?: buildInfo.startUser,
                projectId = projectId,
                artifactQualityList = buildInfo.artifactQualityList
            ),
            versionChange = versionChange,
            buildEndInfo = buildEndInfo
        )
    }

    private fun parseBuildEndInfo(modelVar: Map<String, Any>?): BuildEndInfo? {
        return modelVar?.get(BuildEndInfo.MODEL_VAR_KEY)?.let {
            JsonUtil.anyToOrNull(it, object : TypeReference<BuildEndInfo>() {})
        }
    }

    /**
     * 取消落库时拍下的是当时的中间态（如 PAUSE），构建真正结束后插件可能已被置为失败/终止。
     * 读取对齐时用模型里的当前状态刷新位置，避免卡片写「暂停执行」、编排图画失败。
     */
    private fun latestStatusAtEnd(pos: EndPosition, model: Model): String? {
        val stage = model.stages.firstOrNull { it.id == pos.stageId } ?: return null
        if (pos.containerId.isBlank()) return stage.status
        val containers = stage.containers.flatMap { container ->
            listOf(container) + (container.fetchGroupContainers() ?: emptyList())
        }
        val container = containers.firstOrNull {
            it.id == pos.containerId || it.containerId == pos.containerId
        } ?: return null
        if (pos.taskId.isNullOrBlank()) return container.status
        return container.elements.firstOrNull { it.id == pos.taskId }?.status
    }

    /**
     * 落库缺失时按最终状态从模型合成终态详情。
     * 普通成功本来就不落库；失败/取消若写入侧漏记（执行前暂停终止、互斥组抢锁失败），
     * 读取侧也必须给出卡片，否则前端打不开详情。
     *
     * RUNNING 期间的暂停/审核/红线归运行态 pendingItems，终态合成只处理已结束状态，
     * 以及阶段准入挂起后的 STAGE_SUCCESS。
     */
    private fun synthesizeEndInfo(
        status: BuildStatus,
        model: Model,
        buildEndTime: Long?,
        cancelUser: String?
    ): BuildEndInfo? {
        // 阶段准入挂起后记录状态是 STAGE_SUCCESS，它不在 isFinish() 里。
        // 只有模型里仍有 REVIEWING 才合成「审核中」。最后一组同意或驳回后构建会继续跑，
        // 这时再退化成「执行成功」，推送会闪出一张成功卡片。
        if (status == BuildStatus.STAGE_SUCCESS) {
            return synthesizeStageReviewingEndInfo(model)
        }
        // 未结束且不是阶段挂起：暂停、插件审核、红线走运行态，这里不合成终态卡片。
        if (!status.isFinish()) {
            return null
        }
        return when (BuildEndCategory.of(status)) {
            BuildEndCategory.SUCCESS -> successEndInfo(buildEndTime)
            BuildEndCategory.FAIL -> synthesizeFailEndInfo(model, buildEndTime)
            BuildEndCategory.CANCEL -> synthesizeCancelEndInfo(model, buildEndTime, cancelUser)
            BuildEndCategory.TIMEOUT -> BuildEndInfo(
                endType = BuildEndType.TIMEOUT_QUEUE,
                endTime = buildEndTime
            )
            else -> null
        }
    }

    private fun synthesizeFailEndInfo(model: Model, buildEndTime: Long?): BuildEndInfo {
        val positions = BuildEndPositionCollector.collectFailPositions(model)
        return BuildEndInfo(
            endType = BuildEndPositionCollector.aggregateFailEndType(positions),
            endTime = buildEndTime
        ).withPositions(positions)
    }

    /**
     * 取消链路漏写时的兜底：有取消人按用户取消，否则按系统取消。
     * 位置从模型里仍停在取消/终止/暂停的用户插件还原。
     */
    private fun synthesizeCancelEndInfo(
        model: Model,
        buildEndTime: Long?,
        cancelUser: String?
    ): BuildEndInfo {
        val positions = BuildEndPositionCollector.collectCancelPositions(model)
        // update() 在没有取消人时会写入 System，表示系统取消，不是真实操作人。
        // 阶段准入驳回走的就是这条路径，不能展示成「用户取消」。
        val hasUser = !cancelUser.isNullOrBlank() && cancelUser != BuildEndInfo.SYSTEM_CANCEL_USER
        val info = if (hasUser) {
            BuildEndInfo(
                endType = BuildEndType.CANCEL_USER,
                operator = cancelUser,
                reasonCode = ProcessMessageCode.BK_BUILD_CANCEL_USER_MANUAL,
                endTime = buildEndTime
            )
        } else {
            BuildEndInfo(
                endType = BuildEndType.CANCEL_SYSTEM,
                endTime = buildEndTime
            )
        }
        if (positions.isEmpty()) return info
        info.withPositions(positions)
        if (hasUser) {
            info.withReason(
                reasonCode = ProcessMessageCode.BK_BUILD_CANCEL_USER_IN_FLIGHT_STOPPED,
                reasonParams = listOf(positions.size.toString())
            )
        }
        return info
    }

    /**
     * 用户取消文案里的「N 处在途」必须跟卡片位置数一致。
     * 读取侧可能补进了取消落库之后才置为取消的插件。
     */
    private fun BuildEndInfo.refineUserCancelCount(): BuildEndInfo {
        if (endType != BuildEndType.CANCEL_USER || positionCount <= 0) return this
        if (reasonCode != ProcessMessageCode.BK_BUILD_CANCEL_USER_MANUAL &&
            reasonCode != ProcessMessageCode.BK_BUILD_CANCEL_USER_IN_FLIGHT_STOPPED
        ) {
            return this
        }
        return withReason(
            reasonCode = ProcessMessageCode.BK_BUILD_CANCEL_USER_IN_FLIGHT_STOPPED,
            reasonParams = listOf(positionCount.toString())
        )
    }

    /**
     * 执行前暂停被终止时，编排图展示「暂停/终止」，卡片不要只写泛化的「取消」。
     */
    private fun pauseTerminatedStatusDesc(pos: EndPosition, model: Model, status: BuildStatus): String? {
        if (!status.isCancel() && !status.isPause() && !status.isTerminate()) return null
        val pauseTerminated = pos.reasonCode == BuildEndPositionCollector.REASON_PAUSE_TERMINATED ||
            findModelElement(pos, model)?.additionalOptions?.pauseBeforeExec == true
        if (!pauseTerminated) return null
        return I18nUtil.getCodeLanMessage(
            messageCode = ProcessMessageCode.BK_BUILD_END_STATUS_PAUSE_TERMINATED
        )
    }

    private fun findModelElement(pos: EndPosition, model: Model): Element? {
        val taskId = pos.taskId?.takeIf { it.isNotBlank() } ?: return null
        val stage = model.stages.firstOrNull { it.id == pos.stageId } ?: return null
        val containers = stage.containers.flatMap { container ->
            listOf(container) + (container.fetchGroupContainers() ?: emptyList())
        }
        val container = containers.firstOrNull {
            it.id == pos.containerId || it.containerId == pos.containerId
        } ?: return null
        return container.elements.firstOrNull { it.id == taskId }
    }

    /**
     * 合成而非落库，因此终态时间必须取构建自身的结束时间，
     * 不能用工厂方法里的当前时刻——否则每次读取都会算出一个不同的「结束时间」。
     */
    private fun successEndInfo(buildEndTime: Long?) = BuildEndInfo(
        endType = BuildEndType.SUCCESS,
        endTime = buildEndTime
    )

    /**
     * 合成「阶段准入审核中」终态详情：构建挂起在审核环节时不会走构建结束流程，
     * 无从在写入侧落库，因此读取时按阶段的审核状态还原出审核位置与已等待时长。
     *
     * 详情页不展示触发器阶段（Model 中的第一个 Stage），位置编码从 1 开始，与失败位置口径一致。
     */
    private fun synthesizeStageReviewingEndInfo(model: Model): BuildEndInfo? {
        model.stages.forEachIndexed { stageIndex, stage ->
            if (stageIndex == 0) return@forEachIndexed
            val stageId = stage.id ?: return@forEachIndexed
            val check = listOfNotNull(stage.checkIn, stage.checkOut)
                .firstOrNull { it.status == BuildStatus.REVIEWING.name } ?: return@forEachIndexed
            val group = check.groupToReview() ?: return@forEachIndexed
            val groupSeq = check.reviewGroups?.indexOf(group)?.takeIf { it >= 0 }?.plus(1)
            val position = EndPosition(
                position = "$stageIndex",
                componentPath = stage.name.orEmpty(),
                statusAtEnd = BuildStatus.REVIEWING.name,
                endType = BuildEndType.SUCCESS_STAGE_REVIEWING,
                stageId = stageId,
                containerId = "",
                reviewGroupSeq = groupSeq,
                reviewGroupName = group.name,
                reviewers = group.reviewers.takeIf { it.isNotEmpty() }
            )
            return BuildEndInfo(
                endType = BuildEndType.SUCCESS_STAGE_REVIEWING,
                // 构建挂起在审核环节，尚无结束时间；已等待时长自阶段暂停进入审核（stagePause 写入 startEpoch）起算
                waitCostTime = stage.startEpoch?.let { System.currentTimeMillis() - it }
            ).withPositions(listOf(position))
        }
        return null
    }

    private fun translateEndType(endType: BuildEndType): String = I18nUtil.getCodeLanMessage(
        messageCode = "buildEndType.${endType.displayName}",
        defaultMessage = endType.displayName
    )

    fun getRecordInfo(pipelineId: String, projectId: String, buildId: String, queryDslContext: DSLContext? = null) =
        recordModelDao.getRecordInfoList(
            dslContext = queryDslContext ?: dslContext,
            pipelineId = pipelineId,
            projectId = projectId,
            buildId = buildId
        )

    private fun fixContainerDetail(container: Container) {
        container.containerHashId = container.containerHashId ?: container.containerId
        container.containerId = container.id
        var elementElapsed = 0L
        container.elements.forEach { element ->
            element.timeCost?.executeCost?.let {
                element.elapsed = it
                elementElapsed += it
            }
            element.additionalOptions?.let {
                if (it.timeoutVar.isNullOrBlank()) it.timeoutVar = it.timeout.toString()
            }
        }
        if (container is NormalContainer) {
            container.jobControlOption?.let {
                if (it.timeoutVar.isNullOrBlank()) it.timeoutVar = it.timeout.toString()
            }
            container.mutexGroup?.let {
                if (it.timeoutVar.isNullOrBlank()) it.timeoutVar = it.timeout.toString()
            }
        } else if (container is VMBuildContainer) {
            container.jobControlOption?.let {
                if (it.timeoutVar.isNullOrBlank()) it.timeoutVar = it.timeout.toString()
            }
            container.mutexGroup?.let {
                if (it.timeoutVar.isNullOrBlank()) it.timeoutVar = it.timeout.toString()
            }
        }
        container.elementElapsed = container.elementElapsed ?: elementElapsed
        container.systemElapsed = container.systemElapsed ?: container.timeCost?.systemCost
    }

    private fun fixDetailTimeCost(buildInfo: BuildInfo, detail: Model) {
        if (buildInfo.status.isFinish()) {
            val queueCost = buildInfo.startTime?.let { startTime ->
                (startTime - buildInfo.queueTime).let {
                    if (it >= 0) it else null
                }
            } ?: 0
            detail.timeCost = BuildRecordTimeCost(
                systemCost = 0,
                executeCost = buildInfo.executeTime,
                waitCost = 0,
                queueCost = queueCost,
                totalCost = buildInfo.executeTime + queueCost
            )
        }
        detail.stages.forEach nextStage@{ stage ->
            if (!hasTimeCost(stage.status)) return@nextStage
            stage.containers.forEach nextContainer@{ container ->
                if (!hasTimeCost(container.status)) return@nextContainer
                container.timeCost = BuildRecordTimeCost(
                    systemCost = container.systemElapsed ?: 0,
                    executeCost = container.elementElapsed ?: 0,
                    totalCost = (container.systemElapsed ?: 0) + (container.elementElapsed ?: 0)
                )
                container.elements.forEach nextElement@{ element ->
                    if (!hasTimeCost(element.status)) return@nextElement
                    element.timeCost = BuildRecordTimeCost(
                        executeCost = element.elapsed ?: 0,
                        totalCost = element.elapsed ?: 0
                    )
                }
            }
        }
    }

    private fun hasTimeCost(status: String?) =
        BuildStatus.parse(status).isFinish() &&
            !BuildStatus.parse(status).isSkip()

    /**
     * 把本次执行结束时变量表里还在的大变量引用串快照进即将写回的 `MODEL_VAR`。
     *
     * 变量表是分区表、只留最近约四周，且每个 key 只有当前值；构建记录留存更久，
     * 所以回显要靠这份快照，不能靠变量表。存的是引用串不是正文，文件在制品库里。
     *
     * 不按执行次数筛：重试只重跑失败的部分，上一次执行产出、这次没被覆盖的值
     * 同样是本次执行结束时的状态。每次执行各有一行记录，互不覆盖。
     *
     * 只在构建结束、取消这两处本来就要整段写 `MODEL_VAR` 的地方调用：不额外加锁，
     * 不多一次更新，构建运行期间的状态刷新完全不受影响。条数超过 [LARGE_VARIABLES_MAX]
     * 时只留前面的并告警——`MODEL_VAR` 每次看构建详情都会整列读出，不能无上限地涨。
     */
    private fun appendPipelineLargeVariables(
        modelVar: MutableMap<String, Any>,
        dsl: DSLContext,
        projectId: String,
        buildId: String
    ) {
        val refs = try {
            pipelineBuildVarDao.getOverflowVars(
                dslContext = dsl,
                projectId = projectId,
                buildId = buildId,
                referencePrefix = BuildVarOverflowUtils.OVERFLOW_PREFIX,
                limit = LARGE_VARIABLES_MAX + 1
            )
        } catch (ignored: Exception) {
            // 快照只是回显增强，查不到不能影响构建收尾
            logger.warn("ENGINE|$buildId|LARGE_VAR|read overflow variables failed", ignored)
            return
        }
        if (refs.isEmpty()) return
        if (refs.size > LARGE_VARIABLES_MAX) {
            logger.warn("ENGINE|$buildId|LARGE_VAR|too many references, keep $LARGE_VARIABLES_MAX")
        }
        modelVar[BuildRecordVarPath.BK_LARGE_VARIABLES] = refs.entries
            .take(LARGE_VARIABLES_MAX)
            .associate { it.key to it.value }
    }

    fun buildCancel(
        projectId: String,
        pipelineId: String,
        buildId: String,
        buildStatus: BuildStatus,
        cancelUser: String,
        executeCount: Int,
        buildEndInfo: BuildEndInfo? = null
    ) {
        logger.info("[$buildId]|BUILD_CANCEL|cancelUser=$cancelUser|buildStatus=$buildStatus")
        var startUser: String? = null
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            val recordModel = recordModelDao.getRecord(
                context, projectId, pipelineId, buildId, executeCount
            ) ?: run {
                logger.warn(
                    "ENGINE|$buildId|buildEnd| get model($buildId) record failed."
                )
                return@transaction
            }
            val now = LocalDateTime.now()
            val runningStatusSet = enumValues<BuildStatus>().filter { it.isRunning() }.toSet()
            val recordStages = recordStageDao.getRecords(
                context, projectId, pipelineId, buildId, executeCount
            )
            // 第1层循环：刷新运行中stage状态
            recordStages.forEach nextStage@{ stage ->
                if (!BuildStatus.parse(stage.status).isRunning()) return@nextStage
                stage.status = buildStatus.name
                // 终止后状态不再是运行中，随后的 buildEnd 按运行中过滤会漏掉这些记录，必须在这里补结束时间
                if (stage.endTime == null) { stage.endTime = now }
                // 第2层循环：刷新stage下运行中的container状态（包括矩阵）
                val recordContainers = recordContainerDao.getRecords(
                    dslContext = context, projectId = projectId,
                    pipelineId = pipelineId, buildId = buildId,
                    executeCount = executeCount, stageId = stage.stageId,
                    matrixGroupId = null, buildStatusSet = runningStatusSet
                )
                recordContainers.forEach nextContainer@{ container ->
                    val status = BuildStatus.parse(container.status)
                    val recordTasks = recordTaskDao.getRecords(
                        dslContext = context, projectId = projectId, pipelineId = pipelineId,
                        buildId = buildId, executeCount = executeCount, containerId = container.containerId
                    )
                    // #3138 状态实时刷新
                    val refreshFlag = status.isRunning() && recordTasks[0].status.isNullOrBlank() &&
                        container.containPostTaskFlag != true
                    if (status == BuildStatus.PREPARE_ENV || refreshFlag) {
                        val containerName = container.containerVar[Container::name.name] as String?
                        if (!containerName.isNullOrBlank()) {
                            container.containerVar[Container::name.name] =
                                ContainerUtils.getClearedQueueContainerName(containerName)
                        }
                    }
                    container.status = buildStatus.name
                    if (container.endTime == null) { container.endTime = now }
                    // 第3层循环：刷新container下运行中的task状态
                    recordTasks.forEach nextTask@{ task ->
                        if (!BuildStatus.parse(task.status).isRunning()) {
                            return@nextTask
                        }
                        task.status = buildStatus.name
                        if (task.endTime == null) { task.endTime = now }
                    }
                    recordTaskDao.batchSave(context, recordTasks)
                }
                recordContainerDao.batchSave(context, recordContainers)
            }
            recordStageDao.batchSave(context, recordStages)

            val modelVar = mutableMapOf<String, Any>()
            modelVar[Model::timeCost.name] = recordModel.generateBuildTimeCost(recordStages)
            buildEndInfo?.let { modelVar[BuildEndInfo.MODEL_VAR_KEY] = it }
            appendPipelineLargeVariables(modelVar, context, projectId, buildId)
            recordModelDao.updateRecord(
                context, projectId, pipelineId, buildId, executeCount, buildStatus,
                recordModel.modelVar.plus(modelVar), null, LocalDateTime.now(),
                null, cancelUser, null
            )
            startUser = recordModel.startUser
        }
        // 事务提交后再推送，否则推送侧回查可能读到尚未提交的运行中状态
        startUser?.let {
            pipelineRecordChangeEvent(
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                startUser = it,
                executeCount = executeCount
            )
        }
    }

    fun buildEnd(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int,
        buildStatus: BuildStatus,
        errorInfoList: List<ErrorInfo>?,
        errorMsg: String?
    ): Triple<Model, List<BuildStageStatus>, BuildRecordTimeCost?> {
        logger.info("[$buildId]|BUILD_END|buildStatus=$buildStatus")
        var timeCost: BuildRecordTimeCost? = null
        val recordModel = recordModelDao.getRecord(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            executeCount = executeCount
        ) ?: run {
            logger.warn(
                "ENGINE|$buildId|buildEnd| get model($buildId) record failed."
            )
            throw ErrorCodeException(
                statusCode = Response.Status.NOT_FOUND.statusCode,
                errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
                params = arrayOf(buildId)
            )
        }
        var allStageStatus: List<BuildStageStatus> = emptyList()
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            val now = LocalDateTime.now()
            val runningStatusSet = enumValues<BuildStatus>().filter { it.isRunning() }.toSet()
            // 刷新运行中stage状态，取出所有stage记录还需用于耗时计算
            val recordStages = recordStageDao.getRecords(
                context, projectId, pipelineId, buildId, executeCount
            )
            recordStages.forEach nextStage@{ stage ->
                if (!BuildStatus.parse(stage.status).isRunning()) return@nextStage
                stage.status = buildStatus.name
                if (stage.endTime == null) { stage.endTime = now }
            }
            // 刷新运行中的container状态
            val recordContainers = recordContainerDao.getRecords(
                dslContext = context, projectId = projectId,
                pipelineId = pipelineId, buildId = buildId,
                executeCount = executeCount, stageId = null,
                matrixGroupId = null, buildStatusSet = runningStatusSet
            )
            recordContainers.forEach nextContainer@{ container ->
                container.status = buildStatus.name
                if (container.endTime == null) { container.endTime = now }
                val containerName = container.containerVar[Container::name.name] as String?
                if (!containerName.isNullOrBlank()) {
                    container.containerVar[Container::name.name] =
                        ContainerUtils.getClearedQueueContainerName(containerName)
                }
            }
            // 刷新运行中的task状态
            val recordTasks = recordTaskDao.getRecords(
                context, projectId, pipelineId, buildId, executeCount, null, runningStatusSet
            )
            recordTasks.forEach nextTask@{ task ->
                task.status = buildStatus.name
                if (task.endTime == null) { task.endTime = now }
            }
            recordTaskDao.batchSave(context, recordTasks)
            recordContainerDao.batchSave(context, recordContainers)
            recordStageDao.batchSave(context, recordStages)

            val modelVar = mutableMapOf<String, Any>()
            timeCost = recordModel.generateBuildTimeCost(recordStages)
            timeCost?.let { modelVar[Model::timeCost.name] = it }
            appendPipelineLargeVariables(modelVar, context, projectId, buildId)
            recordModelDao.updateRecord(
                context, projectId, pipelineId, buildId, executeCount, buildStatus,
                recordModel.modelVar.plus(modelVar), null, LocalDateTime.now(),
                errorInfoList, null, null
            )
            val allRecordStages = recordStageDao.getLatestRecords(
                dslContext = context,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                executeCount = executeCount
            )
            allStageStatus = fetchHistoryStageStatus(
                recordStages = allRecordStages, buildStatus = buildStatus, errorMsg = errorMsg
            )
        }
        // 事务提交后再推送，否则推送侧回查可能读到尚未提交的运行中状态
        pipelineRecordChangeEvent(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            startUser = recordModel.startUser,
            executeCount = executeCount
        )
        val model = getRecordModel(
            projectId = projectId,
            pipelineId = pipelineId,
            version = recordModel.resourceVersion,
            buildId = buildId,
            executeCount = executeCount
        ) ?: throw ErrorCodeException(
            statusCode = jakarta.ws.rs.core.Response.Status.NOT_FOUND.statusCode,
            errorCode = ProcessMessageCode.ERROR_NO_BUILD_EXISTS_BY_ID,
            params = arrayOf(buildId)
        )
        return Triple(model, allStageStatus, timeCost)
    }

    fun updateBuildCancelUser(
        projectId: String,
        buildId: String,
        executeCount: Int,
        cancelUserId: String
    ) {
        recordModelDao.updateBuildCancelUser(
            dslContext = dslContext,
            projectId = projectId,
            buildId = buildId,
            executeCount = executeCount,
            cancelUser = cancelUserId
        )
    }

    fun saveBuildEndInfo(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int,
        buildEndInfo: BuildEndInfo
    ) {
        var startUser: String? = null
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            val recordModel = recordModelDao.getRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, executeCount = executeCount
            ) ?: run {
                logger.warn("ENGINE|$buildId|saveBuildEndInfo| get record failed.")
                return@transaction
            }
            val modelVar = recordModel.modelVar.toMutableMap()
            modelVar[BuildEndInfo.MODEL_VAR_KEY] = buildEndInfo
            recordModelDao.updateRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, executeCount = executeCount, cancelUser = null,
                modelVar = modelVar, buildStatus = null,
                startTime = null, endTime = null, errorInfoList = null,
                timestamps = null
            )
            startUser = recordModel.startUser
        }
        notifyBuildEndInfoSaved(projectId, pipelineId, buildId, executeCount, startUser)
    }

    /**
     * 清除已落库的终态详情，供运行中重试复用同一执行次数的记录行时调用。
     * 不派发记录变更推送——调用方在重试流程中随后就会刷新记录并推送。
     */
    fun clearBuildEndInfo(
        transactionContext: DSLContext?,
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int
    ) {
        val context = transactionContext ?: dslContext
        val recordModel = recordModelDao.getRecord(
            dslContext = context, projectId = projectId, pipelineId = pipelineId,
            buildId = buildId, executeCount = executeCount
        ) ?: return
        if (!recordModel.modelVar.containsKey(BuildEndInfo.MODEL_VAR_KEY)) return
        recordModelDao.updateRecord(
            dslContext = context, projectId = projectId, pipelineId = pipelineId,
            buildId = buildId, executeCount = executeCount, cancelUser = null,
            modelVar = recordModel.modelVar.minus(BuildEndInfo.MODEL_VAR_KEY), buildStatus = null,
            startTime = null, endTime = null, errorInfoList = null,
            timestamps = null
        )
    }

    /**
     * 构建结束时写入终态详情：已有详情且大类与最终状态同类则保留
     * （用户取消、Job 超时等更早更精确的成因）；大类冲突则覆盖。
     *
     * 典型错配：取消链路在暂停插件处提前写入 CANCEL_USER，随后 ActionType.END
     * 把构建收成失败，IfAbsent 会让页面出现「状态：失败 / 卡片：用户取消」。
     */
    fun saveBuildEndInfoIfCompatible(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int,
        buildEndInfo: BuildEndInfo,
        buildStatus: BuildStatus
    ) {
        var startUser: String? = null
        var saved = false
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            val recordModel = recordModelDao.getRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, executeCount = executeCount
            ) ?: run {
                logger.warn("ENGINE|$buildId|saveBuildEndInfoIfCompatible| get record failed.")
                return@transaction
            }
            val existing = parseBuildEndInfo(recordModel.modelVar)
            if (existing != null && existing.matchesBuildStatus(buildStatus)) {
                return@transaction
            }
            val toSave = buildEndInfo.preserveSystemCause(existing)
            val modelVar = recordModel.modelVar.toMutableMap()
            modelVar[BuildEndInfo.MODEL_VAR_KEY] = toSave
            recordModelDao.updateRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, executeCount = executeCount, cancelUser = null,
                modelVar = modelVar, buildStatus = null,
                startTime = null, endTime = null, errorInfoList = null,
                timestamps = null
            )
            startUser = recordModel.startUser
            saved = true
            if (existing != null) {
                logger.info(
                    "ENGINE|$buildId|saveBuildEndInfoIfCompatible| overwrite " +
                        "${existing.endType} by ${toSave.endType} status=$buildStatus"
                )
            }
        }
        if (saved) {
            notifyBuildEndInfoSaved(projectId, pipelineId, buildId, executeCount, startUser)
        }
    }

    /**
     * 解析器无需落库（取消/普通成功）时，清掉与最终状态不同类的残留详情。
     * 例如运行中重试未清干净的系统取消、准入审核改道后仍留下的 CANCEL_USER。
     */
    fun clearBuildEndInfoIfIncompatible(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int,
        buildStatus: BuildStatus
    ) {
        val recordModel = recordModelDao.getRecord(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            executeCount = executeCount
        ) ?: return
        val existing = parseBuildEndInfo(recordModel.modelVar) ?: return
        if (existing.matchesBuildStatus(buildStatus)) return
        logger.info(
            "ENGINE|$buildId|clearBuildEndInfoIfIncompatible| drop ${existing.endType} status=$buildStatus"
        )
        clearBuildEndInfo(
            transactionContext = null,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            executeCount = executeCount
        )
        notifyBuildEndInfoSaved(projectId, pipelineId, buildId, executeCount, recordModel.startUser)
    }

    /**
     * Job 超时会先后打到多个容器。已有取消卡片时把模型里的暂停/取消插件并进去，
     * 不覆盖用户取消，也不把失败卡片改回取消。
     */
    fun saveCancelInfoMergingPositions(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int,
        buildEndInfo: BuildEndInfo
    ) {
        var startUser: String? = null
        var saved = false
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            val recordModel = recordModelDao.getRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, executeCount = executeCount
            ) ?: run {
                logger.warn("ENGINE|$buildId|saveCancelInfoMergingPositions| get record failed.")
                return@transaction
            }
            val existing = parseBuildEndInfo(recordModel.modelVar)
            val beforeTasks = existing?.positions?.map { it.taskId to it.statusAtEnd }
            val beforeReason = existing?.reasonCode
            val toSave = when {
                existing == null -> buildEndInfo
                existing.endType.category != BuildEndCategory.CANCEL -> return@transaction
                existing.endType == BuildEndType.CANCEL_USER ->
                    existing.mergeCancelSnapshot(buildEndInfo.positions.orEmpty())
                else -> existing.mergeCancelSnapshot(buildEndInfo.positions.orEmpty()).apply {
                    if (reasonCode.isNullOrBlank() && !buildEndInfo.reasonCode.isNullOrBlank()) {
                        withReason(buildEndInfo.reasonCode!!, buildEndInfo.reasonParams)
                    }
                }
            }
            if (existing != null &&
                beforeReason == toSave.reasonCode &&
                beforeTasks == toSave.positions?.map { it.taskId to it.statusAtEnd }
            ) {
                return@transaction
            }
            val modelVar = recordModel.modelVar.toMutableMap()
            modelVar[BuildEndInfo.MODEL_VAR_KEY] = toSave
            recordModelDao.updateRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, executeCount = executeCount, cancelUser = null,
                modelVar = modelVar, buildStatus = null,
                startTime = null, endTime = null, errorInfoList = null,
                timestamps = null
            )
            startUser = recordModel.startUser
            saved = true
        }
        if (saved) {
            notifyBuildEndInfoSaved(projectId, pipelineId, buildId, executeCount, startUser)
        }
    }

    /**
     * 仅在buildEndInfo尚未存在时保存，避免覆盖用户主动取消等高优先级信息。
     * 适用于心跳超时、排队超时等系统级场景。
     */
    fun saveBuildEndInfoIfAbsent(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int,
        buildEndInfo: BuildEndInfo
    ) {
        var startUser: String? = null
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            val recordModel = recordModelDao.getRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, executeCount = executeCount
            ) ?: run {
                logger.warn("ENGINE|$buildId|saveBuildEndInfoIfAbsent| get record failed.")
                return@transaction
            }
            if (recordModel.modelVar.containsKey(BuildEndInfo.MODEL_VAR_KEY)) {
                return@transaction
            }
            val modelVar = recordModel.modelVar.toMutableMap()
            modelVar[BuildEndInfo.MODEL_VAR_KEY] = buildEndInfo
            recordModelDao.updateRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, executeCount = executeCount, cancelUser = null,
                modelVar = modelVar, buildStatus = null,
                startTime = null, endTime = null, errorInfoList = null,
                timestamps = null
            )
            startUser = recordModel.startUser
        }
        notifyBuildEndInfoSaved(projectId, pipelineId, buildId, executeCount, startUser)
    }

    /**
     * 终态详情是在构建结束的记录更新之后才落库的，此时前端已收到上一次记录变更推送并拉走了
     * 不含终态详情的数据。因此保存成功后需再推送一次，否则页面要等用户手动刷新才能看到详情。
     * 事务提交后再派发，避免推送侧回查到旧数据。
     */
    private fun notifyBuildEndInfoSaved(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int,
        startUser: String?
    ) {
        if (startUser == null) return
        pipelineRecordChangeEvent(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            startUser = startUser,
            executeCount = executeCount
        )
    }

    fun getBuildCancelUser(
        projectId: String,
        buildId: String,
        executeCount: Int
    ): String? {
        return recordModelDao.getBuildCancelUser(
            dslContext = dslContext,
            projectId = projectId,
            buildId = buildId,
            executeCount = executeCount
        )
    }

    /**
     * 父构建取消子构建时要继续传递的操作人。
     * 取消人在取消入口里先于取消事件同步落库，这里只查取消人列，不整行读 MODEL_VAR 解析终态详情。
     * 系统取消没有真人操作，取消人列是 [BuildEndInfo.SYSTEM_CANCEL_USER] 占位或空，此时不往下传。
     */
    fun getInheritedCancelOperator(
        projectId: String,
        buildId: String,
        executeCount: Int
    ): String? {
        return BuildEndInfo.confirmedOperator(
            getBuildCancelUser(projectId = projectId, buildId = buildId, executeCount = executeCount)
        )
    }

    /**
     * 缓存构建本次取消动作的原因码，有效期为 [CANCEL_REASON_EXPIRE_SECONDS] 秒。
     * 级联取消子流水线发生在父构建终态落库之前，子构建据此读取父构建的取消动作。
     *
     * @param reasonCode 终态原因国际化标识，由调用方保证非空
     */
    fun saveBuildCancelReasonCode(
        projectId: String,
        buildId: String,
        executeCount: Int,
        reasonCode: String
    ) {
        redisOperation.set(
            key = "$CANCEL_REASON_KEY_PREFIX:$projectId:$buildId:$executeCount",
            value = reasonCode,
            expiredInSecond = CANCEL_REASON_EXPIRE_SECONDS
        )
    }

    /**
     * 读取构建的取消原因码。
     * 优先读取短期缓存，未命中或已过期时读取已落库的终态详情。
     *
     * @return 终态原因国际化标识，两处来源均无值时返回 null
     */
    fun getBuildCancelReasonCode(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int
    ): String? {
        redisOperation.get("$CANCEL_REASON_KEY_PREFIX:$projectId:$buildId:$executeCount")
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        val record = recordModelDao.getRecord(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            executeCount = executeCount
        ) ?: return null
        return parseBuildEndInfo(record.modelVar)?.reasonCode
    }

    fun updateModelRecord(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int,
        modelVar: Map<String, Any>,
        buildStatus: BuildStatus?,
        startTime: LocalDateTime?,
        endTime: LocalDateTime?,
        timestamps: Map<BuildTimestampType, BuildRecordTimeStamp>? = null
    ) {
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            val recordModel = recordModelDao.getRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, executeCount = executeCount
            ) ?: run {
                logger.warn(
                    "ENGINE|$buildId|updateModelByMap| get record failed."
                )
                return@transaction
            }

            recordModelDao.updateRecord(
                dslContext = context, projectId = projectId, pipelineId = pipelineId,
                buildId = buildId, executeCount = executeCount, cancelUser = null,
                modelVar = recordModel.modelVar.plus(modelVar), buildStatus = buildStatus,
                // 起始时间只写一次。局部重试建记录时已继承上一轮起始时间，这里再写会把流水线起点刷成现在
                startTime = if (recordModel.startTime == null) startTime else null,
                endTime = endTime, errorInfoList = null,
                timestamps = timestamps?.let { mergeTimestamps(timestamps, recordModel.timestamps) }
            )
        }
    }

    fun getPipelineIdByBuildId(projectId: String, buildId: String): String? {
        return pipelineBuildDao.getBuildInfo(
            dslContext = dslContext,
            projectId = projectId,
            buildId = buildId
        )?.pipelineId
    }

    fun getBuildFailedTasks(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int?
    ): List<PipelineFailTaskDetail> {
        val buildRecord = getBuildRecord(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            executeCount = executeCount
        )
        val errorInfoList = buildRecord?.errorInfoList?.takeIf { it.isNotEmpty() } ?: return listOf()
        val stageIds = errorInfoList.mapNotNull { it.stageId }.toSet()
        val containerIds = errorInfoList.mapNotNull { it.containerId }.toSet()
        val stageNameMap = mutableMapOf<String, String>()
        val containerNameMap = mutableMapOf<String, String>()
        buildRecord.model.stages.forEach stageForeach@{ stage ->
            val stageId = stage.id?.takeIf { it in stageIds } ?: return@stageForeach
            stageNameMap[stageId] = stage.name ?: ""
            stage.containers.forEach containerForeach@{ container ->
                val containerId = container.id?.takeIf { it in containerIds } ?: return@containerForeach
                containerNameMap[containerId] = container.name ?: ""
            }
        }
        return errorInfoList.map {
            PipelineFailTaskDetail(
                stepId = it.stageId ?: "",
                taskId = it.taskId,
                taskName = it.taskName,
                jobId = it.containerId ?: "",
                jobName = containerNameMap[it.containerId],
                stageName = stageNameMap[it.stageId],
                errorMsg = it.errorMsg,
                matrixFlag = it.matrixFlag ?: false
            )
        }
    }

    fun batchFetchRecord(
        buildIdList: List<String>,
        executeCount: Int?
    ): List<BatchFetchRecordResp> {
        return recordModelDao.batchFetchRecord(dslContext, buildIdList, executeCount).map {
            BatchFetchRecordResp(
                startUser = it.startUser,
                buildId = it.buildId,
                status = it.status,
                executeCount = it.executeCount,
                startTime = it.startTime,
                endTime = it.endTime
            )
        }
    }
}
