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

package com.tencent.devops.process.api

import com.tencent.bk.audit.annotations.AuditEntry
import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.ParamBlankException
import com.tencent.devops.common.api.pojo.BuildHistoryPage
import com.tencent.devops.common.api.pojo.ErrorType
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.api.pojo.SimpleResult
import com.tencent.devops.common.api.util.PageUtil
import com.tencent.devops.common.auth.api.ActionId
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthProjectApi
import com.tencent.devops.common.auth.code.PipelineAuthServiceCode
import com.tencent.devops.common.pipeline.enums.BuildRecordTimeStamp
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.pipeline.enums.StartType
import com.tencent.devops.common.pipeline.pojo.BuildFormProperty
import com.tencent.devops.common.pipeline.pojo.BuildFormValue
import com.tencent.devops.common.pipeline.pojo.PipelineBuildQuery
import com.tencent.devops.common.pipeline.pojo.StageReviewRequest
import com.tencent.devops.common.pipeline.pojo.time.BuildTimestampType
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.process.api.service.ServiceBuildResource
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.engine.pojo.BuildInfo
import com.tencent.devops.process.engine.pojo.builds.BuildHistoryQueryParam
import com.tencent.devops.process.engine.service.MutexGroupQueryService
import com.tencent.devops.process.engine.service.PipelineRuntimeService
import com.tencent.devops.process.engine.service.record.ContainerBuildRecordService
import com.tencent.devops.process.engine.service.record.PipelineBuildRecordService
import com.tencent.devops.process.engine.service.vmbuild.EngineVMBuildService
import com.tencent.devops.process.pojo.BatchFetchBuildRecordData
import com.tencent.devops.process.pojo.BatchFetchContainerRecordData
import com.tencent.devops.process.pojo.BatchFetchContainerRecordResp
import com.tencent.devops.process.pojo.BatchFetchRecordResp
import com.tencent.devops.process.pojo.BuildBasicInfo
import com.tencent.devops.process.pojo.BuildHistory
import com.tencent.devops.process.pojo.BuildHistoryRemark
import com.tencent.devops.process.pojo.BuildHistoryVariables
import com.tencent.devops.process.pojo.BuildHistoryWithVars
import com.tencent.devops.process.pojo.BuildId
import com.tencent.devops.process.pojo.BuildManualStartupInfo
import com.tencent.devops.process.pojo.BuildTaskPauseInfo
import com.tencent.devops.process.pojo.LightBuildHistory
import com.tencent.devops.process.pojo.MutexGroupTaskInfo
import com.tencent.devops.process.pojo.ReviewParam
import com.tencent.devops.process.pojo.StageQualityRequest
import com.tencent.devops.process.pojo.VmInfo
import com.tencent.devops.process.pojo.pipeline.BuildDetailSimple
import com.tencent.devops.process.pojo.pipeline.ModelDetail
import com.tencent.devops.process.pojo.pipeline.ModelRecord
import com.tencent.devops.process.pojo.pipeline.PipelineLatestBuild
import com.tencent.devops.process.pojo.pipeline.SubPipelineBuildLocateResult
import com.tencent.devops.process.pojo.task.PipelineFailTaskDetail
import com.tencent.devops.process.service.builds.PipelineBuildFacadeService
import com.tencent.devops.process.service.builds.PipelineBuildMaintainFacadeService
import com.tencent.devops.process.service.builds.PipelinePauseBuildFacadeService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired

@Suppress("ALL")
@RestResource
class ServiceBuildResourceImpl @Autowired constructor(
    private val pipelineBuildMaintainFacadeService: PipelineBuildMaintainFacadeService,
    private val pipelineBuildFacadeService: PipelineBuildFacadeService,
    private val engineVMBuildService: EngineVMBuildService,
    private val pipelinePauseBuildFacadeService: PipelinePauseBuildFacadeService,
    private val pipelineRuntimeService: PipelineRuntimeService,
    private val containerBuildRecordService: ContainerBuildRecordService,
    private val mutexGroupQueryService: MutexGroupQueryService,
    private val authProjectApi: AuthProjectApi,
    private val pipelineAuthServiceCode: PipelineAuthServiceCode,
    private val pipelineBuildRecordService: PipelineBuildRecordService
) : ServiceBuildResource {

    companion object {
        private val logger = LoggerFactory.getLogger(ServiceBuildResourceImpl::class.java)
        private const val MAX_BATCH_GET_BUILD_STATUS_ID_SIZE = 100
    }

    override fun getPipelineIdFromBuildId(projectId: String, buildId: String): Result<String> {
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId, it must not empty.")
        }
        return Result(
            pipelineRuntimeService.getBuildInfo(projectId, buildId)?.pipelineId
                ?: throw ParamBlankException("Invalid buildId, please check if projectId & buildId are related")
        )
    }

    override fun getPipelineVersionFromBuildId(projectId: String, buildId: String): Result<Int> {
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId, it must not empty.")
        }
        return Result(
            data = pipelineRuntimeService.getBuildInfo(projectId, buildId)?.version
                ?: throw ParamBlankException("Invalid buildId, please check if projectId & buildId are related")
        )
    }

    override fun getBuildIdFromBuildNumber(projectId: String, pipelineId: String, buildNumber: Int): Result<String> {
        if (pipelineId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            pipelineRuntimeService.getBuildHistoryByBuildNum(
                projectId = projectId,
                pipelineId = pipelineId,
                buildNum = buildNumber,
                statusSet = null
            )?.id ?: throw ParamBlankException("build not find, check projectId & pipelineId & buildNumber ")
        )
    }

    override fun setVMStatus(
        projectId: String,
        pipelineId: String,
        buildId: String,
        vmSeqId: String,
        status: BuildStatus,
        errorType: ErrorType?,
        errorCode: Int?,
        errorMsg: String?
    ): Result<Boolean> {
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            engineVMBuildService.setStartUpVMStatus(
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                vmSeqId = vmSeqId,
                buildStatus = status,
                errorType = errorType,
                errorCode = errorCode,
                errorMsg = errorMsg
            )
        )
    }

    override fun manualStartupInfo(
        userId: String,
        projectId: String,
        pipelineId: String,
        version: Int?,
        channelCode: ChannelCode,
        branch: String?
    ): Result<BuildManualStartupInfo> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        return Result(
            pipelineBuildFacadeService.buildManualStartupInfo(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                version = version,
                channelCode = channelCode,
                checkPermission = ChannelCode.isNeedAuth(channelCode),
                branch = branch
            )
        )
    }

    override fun manualSearchOptions(
        userId: String,
        projectId: String,
        pipelineId: String,
        search: String?,
        buildFormProperty: BuildFormProperty
    ): Result<List<BuildFormValue>> {
        return Result(
            pipelineBuildFacadeService.buildManualSearchOptions(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                search = search,
                property = buildFormProperty
            )
        )
    }

    override fun manualStartup(
        userId: String,
        projectId: String,
        pipelineId: String,
        values: Map<String, String>,
        channelCode: ChannelCode,
        buildNo: Int?,
        version: Int?
    ): Result<BuildId> {
        return manualStartupNew(
            userId = userId,
            startType = StartType.SERVICE,
            projectId = projectId,
            pipelineId = pipelineId,
            values = values,
            version = version,
            channelCode = channelCode,
            buildNo = buildNo
        )
    }

    override fun retry(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        taskId: String?,
        failedContainer: Boolean?,
        skipFailedTask: Boolean?,
        channelCode: ChannelCode,
        checkManualStartup: Boolean?
    ): Result<BuildId> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            pipelineBuildFacadeService.retry(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                taskId = taskId,
                failedContainer = failedContainer,
                skipFailedTask = skipFailedTask,
                isMobile = false,
                channelCode = channelCode,
                checkPermission = ChannelCode.isNeedAuth(channelCode),
                checkManualStartup = checkManualStartup ?: false
            )
        )
    }

    override fun replayByBuild(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        forceTrigger: Boolean?
    ): Result<BuildId> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            pipelineBuildFacadeService.replayBuild(
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                userId = userId,
                forceTrigger = forceTrigger ?: false
            )
        )
    }

    override fun manualShutdown(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode,
        terminateFlag: Boolean?
    ): Result<Boolean> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        pipelineBuildFacadeService.buildManualShutdown(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            channelCode = channelCode,
            checkPermission = ChannelCode.isNeedAuth(channelCode),
            terminateFlag = terminateFlag
        )
        return Result(true)
    }

    override fun serviceShutdown(
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode
    ): Result<Boolean> {
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        pipelineBuildFacadeService.serviceShutdown(projectId, pipelineId, buildId, channelCode)
        return Result(true)
    }

    override fun manualReview(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        elementId: String?,
        params: ReviewParam,
        channelCode: ChannelCode,
        stepId: String?
    ): Result<Boolean> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        if (elementId.isNullOrBlank() && stepId.isNullOrBlank()) {
            throw ParamBlankException("Invalid elementId&stepId")
        }
        pipelineBuildFacadeService.buildManualReview(
            userId = userId, projectId = projectId, pipelineId = pipelineId, buildId = buildId, elementId = elementId,
            params = params, channelCode = channelCode, checkPermission = ChannelCode.isNeedAuth(channelCode),
            stepId = stepId
        )
        return Result(true)
    }

    override fun buildTriggerReview(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        approve: Boolean,
        channelCode: ChannelCode
    ): Result<Boolean> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            pipelineBuildFacadeService.buildTriggerReview(
                userId = userId,
                buildId = buildId,
                pipelineId = pipelineId,
                projectId = projectId,
                approve = approve,
                channelCode = channelCode,
                checkPermission = ChannelCode.isNeedAuth(channelCode)
            )
        )
    }

    override fun getBuildDetail(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode
    ): Result<ModelDetail> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            pipelineBuildFacadeService.getBuildDetail(
                userId, projectId, pipelineId, buildId, channelCode,
                ChannelCode.isNeedAuth(channelCode)
            )
        )
    }

    override fun getBuildDetailSimple(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode
    ): Result<BuildDetailSimple> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            pipelineBuildFacadeService.getBuildDetailSimple(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                channelCode = channelCode,
                checkPermission = ChannelCode.isNeedAuth(channelCode)
            )
        )
    }

    override fun locateSubPipelineBuild(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        parentTaskId: String,
        parentExecuteCount: Int,
        channelCode: ChannelCode
    ): Result<SubPipelineBuildLocateResult> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        if (parentTaskId.isBlank()) {
            throw ParamBlankException("Invalid parentTaskId")
        }
        return Result(
            pipelineBuildFacadeService.locateSubPipelineBuild(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                parentTaskId = parentTaskId,
                parentExecuteCount = parentExecuteCount,
                checkPermission = ChannelCode.isNeedAuth(channelCode)
            )
        )
    }

    override fun getBuildRecordByExecuteCount(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int?,
        channelCode: ChannelCode,
        archiveFlag: Boolean?
    ): Result<ModelRecord> {
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            pipelineBuildFacadeService.getBuildRecord(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                executeCount = executeCount,
                channelCode = channelCode,
                archiveFlag = archiveFlag
            )
        )
    }

    override fun getHistoryBuild(
        userId: String,
        projectId: String,
        pipelineId: String,
        page: Int?,
        pageSize: Int?,
        channelCode: ChannelCode,
        updateTimeDesc: Boolean?,
        materialAlias: List<String>?,
        materialUrl: String?,
        materialBranch: List<String>?,
        materialCommitId: String?,
        materialCommitMessage: String?,
        status: List<BuildStatus>?,
        trigger: List<StartType>?,
        queueTimeStartTime: Long?,
        queueTimeEndTime: Long?,
        startTimeStartTime: Long?,
        startTimeEndTime: Long?,
        endTimeStartTime: Long?,
        endTimeEndTime: Long?,
        totalTimeMin: Long?,
        totalTimeMax: Long?,
        remark: String?,
        buildNoStart: Int?,
        buildNoEnd: Int?,
        buildMsg: String?,
        startUser: List<String>?,
        archiveFlag: Boolean?,
        debug: Boolean?,
        triggerAlias: List<String>?,
        triggerBranch: List<String>?,
        triggerUser: List<String>?,
        triggerEventTypes: List<String>?,
        triggerNodeHashIds: List<String>?
    ): Result<BuildHistoryPage<BuildHistory>> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        val queryParam = BuildHistoryQueryParam(
            projectId = projectId,
            pipelineId = pipelineId,
            materialAlias = materialAlias?.filter { it.isNotBlank() },
            materialUrl = materialUrl,
            materialBranch = materialBranch?.filter { it.isNotBlank() },
            materialCommitId = materialCommitId,
            materialCommitMessage = materialCommitMessage,
            // 可能出现[null] 的情况
            status = status?.filterNotNull(),
            trigger = trigger?.filterNotNull(),
            queueTimeStartTime = queueTimeStartTime,
            queueTimeEndTime = queueTimeEndTime,
            startTimeStartTime = startTimeStartTime,
            startTimeEndTime = startTimeEndTime,
            endTimeStartTime = endTimeStartTime,
            endTimeEndTime = endTimeEndTime,
            totalTimeMin = totalTimeMin,
            totalTimeMax = totalTimeMax,
            remark = remark,
            buildNoStart = buildNoStart,
            buildNoEnd = buildNoEnd,
            buildMsg = buildMsg,
            startUser = startUser?.filter { it.isNotBlank() },
            debug = debug,
            triggerAlias = triggerAlias,
            triggerBranch = triggerBranch,
            triggerUser = triggerUser,
            triggerEventTypes = triggerEventTypes,
            triggerNodeHashIds = triggerNodeHashIds
        )
        val result = pipelineBuildFacadeService.getHistoryBuild(
            userId = userId,
            page = page,
            pageSize = pageSize,
            queryParam = queryParam,
            checkPermission = ChannelCode.isNeedAuth(channelCode),
            updateTimeDesc = updateTimeDesc,
            archiveFlag = archiveFlag
        )
        return Result(result)
    }

    override fun getLightHistoryBuild(
        userId: String,
        projectId: String,
        pipelineId: String,
        page: Int,
        pageSize: Int,
        status: List<BuildStatus>?,
        startTimeFrom: String?,
        startTimeTo: String?,
        endTimeFrom: String?,
        endTimeTo: String?,
        buildNoStart: Int?,
        buildNoEnd: Int?,
        updateTimeDesc: Boolean?
    ): Result<Page<LightBuildHistory>> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        val offset = PageUtil.convertPageSizeToSQLLimit(page, pageSize).offset
        val query = PipelineBuildQuery(
            projectId = projectId,
            pipelineId = pipelineId,
            status = status?.filterNotNull(),
            startTimeFrom = startTimeFrom,
            startTimeTo = startTimeTo,
            endTimeFrom = endTimeFrom,
            endTimeTo = endTimeTo,
            offset = offset,
            limit = pageSize,
            buildNoStart = buildNoStart,
            buildNoEnd = buildNoEnd,
            updateTimeDesc = updateTimeDesc
        )
        val result = pipelineBuildFacadeService.getLightHistoryBuild(
            userId = userId,
            page = page,
            pageSize = pageSize,
            query = query
        )
        return Result(result)
    }

    override fun serviceBasic(projectId: String, buildId: String): Result<BuildBasicInfo> {
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(pipelineBuildFacadeService.serviceBuildBasicInfo(projectId, buildId))
    }

    override fun genBuildDetailUrl(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode,
        expireDays: Int?
    ): Result<String> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            pipelineBuildFacadeService.genBuildDetailUrl(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                channelCode = channelCode,
                expireDays = expireDays
            )
        )
    }

    override fun getBuildStatus(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode
    ): Result<BuildHistoryWithVars> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            pipelineBuildFacadeService.getBuildStatusWithVars(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                channelCode = channelCode,
                checkPermission = ChannelCode.isNeedAuth(channelCode)
            )
        )
    }

    /**
     * 不鉴权接口，仅供平台方调用
     */
    override fun getBuildStatusWithoutPermission(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode
    ): Result<BuildHistoryWithVars> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            pipelineBuildFacadeService.getBuildStatusWithVars(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                channelCode = channelCode,
                checkPermission = false
            )
        )
    }

    override fun getBuildDetailStatusWithoutPermission(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode
    ): Result<String> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return Result(
            pipelineBuildFacadeService.getBuildDetailStatus(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                channelCode = channelCode,
                checkPermission = false
            )
        )
    }

    override fun getBuildVars(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode
    ): Result<BuildHistoryVariables> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        return pipelineBuildFacadeService.getBuildVars(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            checkPermission = ChannelCode.isNeedAuth(channelCode)
        )
    }

    override fun getBuildVariableValue(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        channelCode: ChannelCode,
        variableNames: List<String>
    ): Result<Map<String, String>> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        if (variableNames.isEmpty()) {
            throw ParamBlankException("Invalid variableNames")
        }
        if (variableNames.size > 50) {
            throw IllegalArgumentException("The maximum number of variableNames is 50")
        }
        return Result(
            pipelineBuildFacadeService.getBuildVarsByNames(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                variableNames = variableNames,
                checkPermission = ChannelCode.isNeedAuth(channelCode)
            )
        )
    }

    override fun batchServiceBasic(buildIds: Set<String>): Result<Map<String, BuildBasicInfo>> {
        if (buildIds.isEmpty()) return Result(mapOf())
        return Result(pipelineBuildFacadeService.batchServiceBasic(buildIds))
    }

    @Deprecated("use batchGetBuildStatus instead")
    override fun getBatchBuildStatus(
        projectId: String,
        buildId: Set<String>,
        channelCode: ChannelCode,
        startBeginTime: String?,
        endBeginTime: String?
    ): Result<List<BuildHistory>> {
        if (buildId.isEmpty()) {
            return Result(listOf())
        }
        return Result(
            pipelineBuildFacadeService.getBatchBuildStatus(
                projectId = projectId,
                buildIdSet = buildId,
                channelCode = channelCode,
                startBeginTime = startBeginTime,
                endBeginTime = endBeginTime,
                checkPermission = ChannelCode.isNeedAuth(channelCode)
            )
        )
    }

    override fun batchGetBuildStatus(
        userId: String,
        projectId: String,
        pipelineId: String,
        channelCode: ChannelCode,
        startBeginTime: String?,
        endBeginTime: String?,
        buildIdSet: Set<String>
    ): Result<List<BuildHistory>> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildIdSet.size > MAX_BATCH_GET_BUILD_STATUS_ID_SIZE) {
            throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_MAX_BATCH_GET_BUILD_STATUS_ID_SIZE,
                params = arrayOf(MAX_BATCH_GET_BUILD_STATUS_ID_SIZE.toString())
            )
        }
        return Result(
            pipelineBuildFacadeService.batchGetBuildStatus(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildIdSet = buildIdSet,
                channelCode = channelCode,
                startBeginTime = startBeginTime,
                endBeginTime = endBeginTime,
                checkPermission = ChannelCode.isNeedAuth(channelCode)
            )
        )
    }

    override fun getBuilds(
        userId: String,
        projectId: String,
        pipelineId: String?,
        buildStatus: Set<BuildStatus>?,
        debugVersion: Int?,
        channelCode: ChannelCode
    ): Result<List<String>> {
        return Result(
            pipelineBuildFacadeService.getBuilds(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildStatus = buildStatus,
                debugVersion = debugVersion,
                checkPermission = ChannelCode.isNeedAuth(channelCode)
            )
        )
    }

    override fun getPipelineLatestBuildByIds(
        projectId: String,
        pipelineIds: List<String>
    ): Result<Map<String, PipelineLatestBuild>> {
        return Result(pipelineBuildFacadeService.getPipelineLatestBuildByIds(projectId, pipelineIds))
    }

    override fun saveBuildVmInfo(
        projectId: String,
        pipelineId: String,
        buildId: String,
        vmSeqId: String,
        vmInfo: VmInfo
    ): Result<Boolean> {
        pipelineBuildFacadeService.saveBuildVmInfo(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            vmSeqId = vmSeqId,
            vmInfo = vmInfo
        )
        return Result(true)
    }

    override fun getSingleHistoryBuild(
        projectId: String,
        pipelineId: String,
        buildNum: String
    ): Result<BuildHistory?> {
        val history = pipelineBuildFacadeService.getSingleHistoryBuild(
            projectId = projectId, pipelineId = pipelineId,
            buildNum = buildNum.toInt(), buildId = null
        )
        return Result(history)
    }

    override fun workerBuildFinish(
        projectId: String,
        pipelineId: String,
        buildId: String,
        vmSeqId: String,
        nodeHashId: String?,
        executeCount: Int?,
        createMode: Boolean?,
        simpleResult: SimpleResult
    ): Result<Pair<String?, Boolean>> {
        val starter = pipelineBuildFacadeService.workerBuildFinish(
            projectCode = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            vmSeqId = vmSeqId,
            nodeHashId = nodeHashId,
            executeCount = executeCount,
            createMode = createMode,
            simpleResult = simpleResult
        )
        return Result(starter)
    }

    override fun manualStartStage(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        stageId: String,
        cancel: Boolean?,
        reviewRequest: StageReviewRequest?
    ): Result<Boolean> {
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        if (stageId.isBlank()) {
            throw ParamBlankException("Invalid stageId")
        }

        pipelineBuildFacadeService.buildManualStartStage(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            stageId = stageId,
            isCancel = cancel ?: false,
            reviewRequest = reviewRequest
        )
        return Result(true)
    }

    override fun qualityTriggerStage(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        stageId: String,
        qualityRequest: StageQualityRequest
    ): Result<Boolean> {
        if (buildId.isBlank()) {
            throw ParamBlankException("Invalid buildId")
        }
        if (stageId.isBlank()) {
            throw ParamBlankException("Invalid stageId")
        }

        pipelineBuildFacadeService.qualityTriggerStage(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            stageId = stageId,
            qualityRequest = qualityRequest
        )
        return Result(true)
    }

    override fun executionPauseAtom(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        taskPauseExecute: BuildTaskPauseInfo
    ): Result<Boolean> {
        checkParam(projectId, pipelineId)
        checkUserId(userId)
        return Result(
            pipelinePauseBuildFacadeService.executePauseAtom(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                isContinue = taskPauseExecute.isContinue,
                taskId = taskPauseExecute.taskId,
                element = taskPauseExecute.element,
                stageId = taskPauseExecute.stageId,
                containerId = taskPauseExecute.containerId,
                stepId = taskPauseExecute.stepId
            )
        )
    }

    @AuditEntry(actionId = ActionId.PIPELINE_EXECUTE)
    override fun manualStartupNew(
        userId: String,
        projectId: String,
        pipelineId: String,
        values: Map<String, String>,
        channelCode: ChannelCode,
        buildNo: Int?,
        startType: StartType,
        version: Int?,
        imateSessionId: String?,
        branch: String?
    ): Result<BuildId> {
        checkUserId(userId)
        checkParam(projectId, pipelineId)
        if (buildNo != null) {
            logger.info("API|manualStartupNew|$userId|$projectId|$pipelineId|buildNo=$buildNo")
        }
        return Result(
            pipelineBuildFacadeService.buildManualStartup(
                userId = userId,
                startType = startType,
                projectId = projectId,
                pipelineId = pipelineId,
                values = values,
                channelCode = channelCode,
                buildNo = buildNo,
                version = version,
                checkPermission = ChannelCode.isNeedAuth(channelCode),
                frequencyLimit = true,
                imateSessionId = imateSessionId,
                branch = branch
            )
        )
    }

    @AuditEntry(actionId = ActionId.PIPELINE_EXECUTE)
    override fun buildRestart(userId: String, projectId: String, pipelineId: String, buildId: String): Result<String> {
        return Result(
            pipelineBuildFacadeService.buildRestart(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId
            )
        )
    }

    override fun updateRemark(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        remark: BuildHistoryRemark?
    ): Result<Boolean> {
        checkParam(projectId, pipelineId)
        pipelineBuildFacadeService.updateRemark(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            remark = remark?.remark
        )
        return Result(true)
    }

    override fun tryFinishStuckBuilds(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildIds: Set<String>
    ): Result<Boolean> {
        return Result(
            data = pipelineBuildMaintainFacadeService.tryFinishStuckBuilds(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                buildIds = buildIds
            )
        )
    }

    override fun updateContainerTimeout(
        projectId: String,
        pipelineId: String,
        buildId: String,
        containerId: String,
        executeCount: Int,
        timestamps: Map<BuildTimestampType, BuildRecordTimeStamp>
    ) {
        containerBuildRecordService.updateContainerRecord(
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            containerId = containerId,
            executeCount = executeCount,
            containerVar = emptyMap(),
            buildStatus = null,
            timestamps = timestamps
        )
    }

    override fun getLatestBuildInfo(
        projectId: String,
        pipelineId: String,
        debug: Boolean?
    ): Result<BuildInfo?> {
        return Result(
            pipelineRuntimeService.getLastTimeBuild(
                projectId = projectId,
                pipelineId = pipelineId,
                debug = debug ?: false
            )
        )
    }

    override fun getBuildFailedTasks(
        projectId: String,
        pipelineId: String,
        buildId: String,
        executeCount: Int?
    ): Result<List<PipelineFailTaskDetail>> {
        return Result(
            pipelineBuildFacadeService.getBuildFailedTasks(
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                executeCount = executeCount
            )
        )
    }

    override fun getMutexGroupTasks(
        userId: String,
        projectId: String,
        mutexGroupName: String
    ): Result<List<MutexGroupTaskInfo>> {
        checkUserId(userId)
        checkProjectVisit(userId = userId, projectId = projectId)
        return Result(
            data = mutexGroupQueryService.queryMutexGroupTasks(
                projectId = projectId,
                mutexGroupName = mutexGroupName
            )
        )
    }

    private fun checkProjectVisit(userId: String, projectId: String) {
        if (!authProjectApi.validateUserProjectPermission(
                user = userId,
                serviceCode = pipelineAuthServiceCode,
                projectCode = projectId,
                permission = AuthPermission.VISIT,
            )
        ) {
            throw ErrorCodeException(
                errorCode = CommonMessageCode.USER_NOT_HAVE_PROJECT_PERMISSIONS,
                params = arrayOf(userId, projectId),
            )
        }
    }

    override fun batchFetchBuildRecordStatus(
        channelCode: ChannelCode,
        data: BatchFetchBuildRecordData
    ): Result<List<BatchFetchRecordResp>> {
        return Result(pipelineBuildRecordService.batchFetchRecord(data.buildIds, data.executeCount))
    }

    override fun fetchContainerRecordStatus(
        channelCode: ChannelCode,
        data: BatchFetchContainerRecordData
    ): Result<List<BatchFetchContainerRecordResp>> {
        return Result(
            containerBuildRecordService.batchFetchContainerStatus(
                buildId = data.buildId,
                containerIdList = data.containerIds,
                executeCount = data.executeCount
            )
        )
    }

    private fun checkParam(projectId: String, pipelineId: String) {
        if (pipelineId.isBlank()) {
            throw ParamBlankException("Invalid pipelineId")
        }
        if (projectId.isBlank()) {
            throw ParamBlankException("Invalid projectId")
        }
    }

    private fun checkUserId(userId: String) {
        if (userId.isBlank()) {
            throw ParamBlankException("Invalid userId")
        }
    }
}
