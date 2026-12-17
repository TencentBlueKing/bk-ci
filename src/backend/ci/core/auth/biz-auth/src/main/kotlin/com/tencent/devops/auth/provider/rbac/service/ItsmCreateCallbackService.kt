package com.tencent.devops.auth.provider.rbac.service

import com.tencent.devops.auth.constant.AuthMessageCode
import com.tencent.devops.auth.dao.AuthItsmCallbackDao
import com.tencent.devops.auth.pojo.AuthResourceInfo
import com.tencent.devops.auth.pojo.ItsmCallBackInfo
import com.tencent.devops.auth.pojo.vo.ItsmCreateCallbackReplayVO
import com.tencent.devops.auth.provider.rbac.pojo.event.AuthResourceGroupCreateEvent
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.OperationException
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.event.dispatcher.trace.TraceEventDispatcher
import com.tencent.devops.common.redis.RedisLock
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.service.tenant.TenantUtils
import com.tencent.devops.model.auth.tables.records.TAuthItsmCallbackRecord
import com.tencent.devops.project.api.service.ServiceProjectApprovalResource
import com.tencent.devops.project.api.service.ServiceProjectResource
import com.tencent.devops.project.pojo.ProjectVO
import com.tencent.devops.project.pojo.enums.ProjectApproveStatus
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

/**
 * 项目创建与更新 ITSM 审批回调处理及 OP 人工补偿服务。
 */
@Service
@ConditionalOnProperty(prefix = "auth", name = ["idProvider"], havingValue = "rbac")
@Suppress("LongParameterList", "TooManyFunctions")
class ItsmCreateCallbackService(
    private val client: Client,
    private val dslContext: DSLContext,
    private val authItsmCallbackDao: AuthItsmCallbackDao,
    private val permissionGradeManagerService: PermissionGradeManagerService,
    private val authResourceService: AuthResourceService,
    private val itsmService: ItsmService,
    private val redisOperation: RedisOperation,
    private val traceEventDispatcher: TraceEventDispatcher
) {
    companion object {
        private val logger = LoggerFactory.getLogger(ItsmCreateCallbackService::class.java)
        private val CACHE_RETENTION_SECONDS = TimeUnit.DAYS.toSeconds(7)
        private const val TICKET_LOCK_EXPIRE_SECONDS = 180L
        private const val ITSM_STATUS_FINISHED = "FINISHED"
        private const val REDIS_KEY_PREFIX = "auth:itsm:create"
    }

    private data class ExistingGradeManagerState(
        val gradeManagerId: Int?,
        val localResource: AuthResourceInfo?
    )

    /**
     * 验签通过后缓存本次回调的审批结论（不保存 token），供失败后 OP 重放核验使用。
     * 注意：ITSM 状态 FINISHED 本身不能代表审批通过，必须以验签后的 approveResult 为准。
     */
    fun cacheVerifiedCallbackResult(itsmCallBackInfo: ItsmCallBackInfo) {
        val isApproved = itsmCallBackInfo.currentStatus == ITSM_STATUS_FINISHED &&
            itsmCallBackInfo.approveResult.toBoolean()
        val verifiedApprover = if (isApproved) itsmCallBackInfo.lastApprover else ""
        saveToRedisBestEffort(
            key = buildApproverCacheKey(itsmCallBackInfo.sn),
            value = verifiedApprover
        )
    }

    /**
     * 处理 MQ 消费到的项目创建审批回调。
     */
    fun handleCreateCallback(itsmCallBackInfo: ItsmCallBackInfo) {
        val sn = itsmCallBackInfo.sn
        val isApproved = itsmCallBackInfo.approveResult.toBoolean()

        withTicketLock(sn) { callbackRecord ->
            if (callbackRecord.approveResult != null) {
                logger.info(
                    "itsm create|sn=$sn|skip terminal callback|approveResult=${callbackRecord.approveResult}"
                )
                return@withTicketLock
            }

            val projectInfo = getProjectOrThrow(callbackRecord)
            if (projectInfo.approvalStatus != ProjectApproveStatus.CREATE_PENDING.status) {
                logger.warn(
                    "itsm create|sn=$sn|project=${callbackRecord.englishName}|" +
                        "skip non-pending project|approvalStatus=${projectInfo.approvalStatus}"
                )
                return@withTicketLock
            }

            if (isApproved) {
                executeApprovedCreateFlow(
                    callbackRecord = callbackRecord,
                    projectInfo = projectInfo,
                    approver = itsmCallBackInfo.lastApprover,
                    currentStatus = itsmCallBackInfo.currentStatus,
                    reusedGradeManagerId = null,
                    verifyProjectApprovedAfterCall = false
                )
            } else {
                executeRejectedCreateFlow(
                    callbackRecord = callbackRecord,
                    approver = itsmCallBackInfo.lastApprover,
                    currentStatus = itsmCallBackInfo.currentStatus
                )
            }
        }
    }

    /**
     * 处理 MQ 消费到的项目更新审批回调。
     */
    fun handleUpdateCallback(itsmCallBackInfo: ItsmCallBackInfo) {
        val sn = itsmCallBackInfo.sn
        val isApproved = itsmCallBackInfo.approveResult.toBoolean()

        withTicketLock(sn) { callbackRecord ->
            if (callbackRecord.approveResult != null) {
                logger.info(
                    "itsm update|sn=$sn|skip terminal callback|approveResult=${callbackRecord.approveResult}"
                )
                return@withTicketLock
            }

            val projectInfo = getProjectOrThrow(callbackRecord)
            if (projectInfo.approvalStatus == ProjectApproveStatus.APPROVED.status) {
                logger.info(
                    "itsm update|sn=$sn|project=${callbackRecord.englishName}|" +
                        "skip already approved project"
                )
                return@withTicketLock
            }

            if (isApproved) {
                executeApprovedUpdateFlow(
                    callbackRecord = callbackRecord,
                    projectInfo = projectInfo,
                    approver = itsmCallBackInfo.lastApprover,
                    currentStatus = itsmCallBackInfo.currentStatus
                )
            } else {
                executeRejectedUpdateFlow(
                    callbackRecord = callbackRecord,
                    approver = itsmCallBackInfo.lastApprover,
                    currentStatus = itsmCallBackInfo.currentStatus
                )
            }
        }
    }

    /**
     * OP 人工预演或重放已通过的项目创建审批回调。
     * - confirm=false：只做全链路核验与现状探测，不做任何变更。
     * - confirm=true 且未传 deleteManagerId：复用已核验的分级管理员或直接重放回调。
     * - confirm=true 且传入 deleteManagerId：先清理已核验的本地与 IAM 脏数据，再重新执行回调。
     */
    fun replayCreateCallback(
        operator: String,
        projectCode: String,
        sn: String,
        confirm: Boolean,
        deleteManagerId: Int?
    ): ItsmCreateCallbackReplayVO {
        require(operator.isNotBlank()) { "operator must not be blank" }
        require(projectCode.isNotBlank()) { "projectCode must not be blank" }
        require(sn.isNotBlank()) { "sn must not be blank" }

        logger.info(
            "itsm create|op=$operator|project=$projectCode|sn=$sn|" +
                "confirm=$confirm|deleteManagerId=$deleteManagerId"
        )

        return withTicketLock(sn) { callbackRecord ->
            // 1. 校验审批单与待审批项目匹配，且为该项目最新的申请单
            val projectInfo = validateProjectForReplay(
                callbackRecord = callbackRecord,
                expectedProjectCode = projectCode,
                expectedSn = sn
            )

            // 2. 校验审批通过凭据（来自验签缓存或历史数据库记录），并确认 ITSM 工单已结束
            val verifiedApprover = resolveVerifiedApprover(callbackRecord)

            // 3. 探测当前已存在的分级管理员及本地资源绑定，并校验其归属本次申请
            val existingState = inspectExistingGradeManager(
                callbackRecord = callbackRecord,
                projectName = projectInfo.projectName,
                deleteManagerId = deleteManagerId
            )

            // 仅预演时直接返回探测结果，不执行任何写操作
            if (!confirm) {
                return@withTicketLock ItsmCreateCallbackReplayVO(
                    projectCode = projectCode,
                    sn = sn,
                    executed = false,
                    existingGradeManagerId = existingState.gradeManagerId,
                    hasLocalResourceBinding = existingState.localResource != null,
                    cleanedDirtyData = false,
                    finalGradeManagerId = existingState.gradeManagerId
                )
            }

            // 4. 如显式指定清理脏数据，先清本地资源再删 IAM 分级管理员
            val cleanedDirtyData = deleteManagerId != null
            val reusedGradeManagerId = if (deleteManagerId != null) {
                cleanDirtyGradeManager(
                    callbackRecord = callbackRecord,
                    existingState = existingState,
                    deleteManagerId = deleteManagerId
                )
                null
            } else {
                existingState.gradeManagerId
            }

            // 5. 执行审批通过主流程，并校验项目最终状态确实流转为 APPROVED
            val finalGradeManagerId = executeApprovedCreateFlow(
                callbackRecord = callbackRecord,
                projectInfo = projectInfo,
                approver = verifiedApprover,
                currentStatus = ITSM_STATUS_FINISHED,
                reusedGradeManagerId = reusedGradeManagerId,
                verifyProjectApprovedAfterCall = true
            )

            ItsmCreateCallbackReplayVO(
                projectCode = projectCode,
                sn = sn,
                executed = true,
                existingGradeManagerId = existingState.gradeManagerId,
                hasLocalResourceBinding = existingState.localResource != null,
                cleanedDirtyData = cleanedDirtyData,
                finalGradeManagerId = finalGradeManagerId
            )
        }
    }

    private fun validateProjectForReplay(
        callbackRecord: TAuthItsmCallbackRecord,
        expectedProjectCode: String,
        expectedSn: String
    ): ProjectVO {
        return executeStep(callbackRecord, "op.validateProject") {
            require(callbackRecord.englishName == expectedProjectCode && callbackRecord.sn == expectedSn) {
                "Callback record does not match project=$expectedProjectCode, sn=$expectedSn"
            }

            val latestCallback = authItsmCallbackDao.getCallbackByEnglishName(
                dslContext = dslContext,
                projectCode = expectedProjectCode
            )
            require(latestCallback?.sn == expectedSn) {
                "Ticket $expectedSn is not the latest application for project $expectedProjectCode"
            }

            val projectInfo = getProjectOrThrow(callbackRecord)
            require(projectInfo.englishName == expectedProjectCode) {
                "Project englishName mismatch: expected=$expectedProjectCode, actual=${projectInfo.englishName}"
            }
            require(projectInfo.creator == callbackRecord.applicant) {
                "Project creator(${projectInfo.creator}) does not match applicant(${callbackRecord.applicant})"
            }
            require(projectInfo.approvalStatus == ProjectApproveStatus.CREATE_PENDING.status) {
                "Project $expectedProjectCode status is ${projectInfo.approvalStatus}, expected CREATE_PENDING"
            }
            projectInfo
        }
    }

    private fun resolveVerifiedApprover(callbackRecord: TAuthItsmCallbackRecord): String {
        return executeStep(callbackRecord, "op.verifyApproval") {
            require(callbackRecord.approveResult != false) {
                "Ticket ${callbackRecord.sn} was already rejected or revoked"
            }

            val cachedApprover = redisOperation.get(buildApproverCacheKey(callbackRecord.sn))
            val dbApprovedApprover = callbackRecord.approver.takeIf { callbackRecord.approveResult == true }
            val verifiedApprover = cachedApprover ?: dbApprovedApprover
            require(!verifiedApprover.isNullOrBlank()) {
                "No verified approval record found for ticket ${callbackRecord.sn}"
            }

            val currentTicketStatus = if (TenantUtils.disableEsb()) {
                itsmService.getItsmTicketStatusV2(callbackRecord.sn)
            } else {
                itsmService.getItsmTicketStatus(callbackRecord.sn)
            }
            require(currentTicketStatus == ITSM_STATUS_FINISHED) {
                "ITSM ticket ${callbackRecord.sn} status is $currentTicketStatus, expected $ITSM_STATUS_FINISHED"
            }
            verifiedApprover
        }
    }

    private fun inspectExistingGradeManager(
        callbackRecord: TAuthItsmCallbackRecord,
        projectName: String,
        deleteManagerId: Int?
    ): ExistingGradeManagerState {
        val projectCode = callbackRecord.englishName
        val projectResourceType = AuthResourceType.PROJECT.value

        val localResource = executeStep(callbackRecord, "op.lookupResource") {
            authResourceService.getOrNull(
                projectCode = projectCode,
                resourceType = projectResourceType,
                resourceCode = projectCode
            )
        }

        val gradeManagerId = executeStep(callbackRecord, "op.verifyManager") {
            val cachedManagerId = redisOperation.get(buildManagerCacheKey(callbackRecord))?.toInt()
            val boundManagerId = localResource?.let { resource ->
                validateResourceBelongsToApplication(
                    resource = resource,
                    callbackRecord = callbackRecord,
                    projectName = projectName
                )
                resource.relationId.toInt()
            }

            require(cachedManagerId == null || boundManagerId == null || cachedManagerId == boundManagerId) {
                "Conflicting IAM manager IDs: cached=$cachedManagerId, localBinding=$boundManagerId"
            }

            val resolvedManagerId = cachedManagerId ?: boundManagerId
            require(deleteManagerId == null || deleteManagerId == resolvedManagerId) {
                "deleteManagerId($deleteManagerId) does not match detected managerId($resolvedManagerId)"
            }

            if (resolvedManagerId != null) {
                require(resolvedManagerId > 0) { "Invalid IAM gradeManagerId: $resolvedManagerId" }
                permissionGradeManagerService.verifyProjectManager(
                    managerId = resolvedManagerId,
                    projectName = projectName,
                    applicant = callbackRecord.applicant,
                    tenantId = TenantUtils.iamTenantId(callbackRecord.englishName)
                )
            }
            resolvedManagerId
        }

        logger.info(
            "itsm create|sn=${callbackRecord.sn}|project=$projectCode|" +
                "detectedManagerId=$gradeManagerId|hasLocalBinding=${localResource != null}"
        )
        return ExistingGradeManagerState(
            gradeManagerId = gradeManagerId,
            localResource = localResource
        )
    }

    private fun validateResourceBelongsToApplication(
        resource: AuthResourceInfo,
        callbackRecord: TAuthItsmCallbackRecord,
        projectName: String
    ) {
        val projectCode = callbackRecord.englishName
        require(resource.createUser == callbackRecord.applicant) {
            "Local resource creator(${resource.createUser}) does not match applicant(${callbackRecord.applicant})"
        }
        require(resource.resourceName == projectName && resource.iamResourceCode == projectCode) {
            "Local resource metadata does not match project $projectCode($projectName)"
        }
        require(!resource.createTime.isBefore(callbackRecord.createTime)) {
            "Local resource was created before this ITSM application"
        }
    }

    private fun cleanDirtyGradeManager(
        callbackRecord: TAuthItsmCallbackRecord,
        existingState: ExistingGradeManagerState,
        deleteManagerId: Int
    ) {
        val projectCode = callbackRecord.englishName
        val projectResourceType = AuthResourceType.PROJECT.value
        val managerCacheKey = buildManagerCacheKey(callbackRecord)

        // 先缓存待删 ID 再删本地绑定：本地删除失败时不删 IAM；IAM 删除失败时仍可凭缓存重试
        if (existingState.localResource != null) {
            executeStep(callbackRecord, "op.deleteResource") {
                redisOperation.set(
                    key = managerCacheKey,
                    value = deleteManagerId.toString(),
                    expiredInSecond = CACHE_RETENTION_SECONDS
                )
                authResourceService.delete(
                    projectCode = projectCode,
                    resourceType = projectResourceType,
                    resourceCode = projectCode
                )
            }
        }

        executeStep(callbackRecord, "op.deleteManager:$deleteManagerId") {
            permissionGradeManagerService.deleteGradeManager(
                gradeManagerId = deleteManagerId.toString(),
                tenantId = TenantUtils.iamTenantId(projectCode)
            )
            redisOperation.delete(managerCacheKey)
        }
    }

    private fun executeApprovedCreateFlow(
        callbackRecord: TAuthItsmCallbackRecord,
        projectInfo: ProjectVO,
        approver: String,
        currentStatus: String,
        reusedGradeManagerId: Int?,
        verifyProjectApprovedAfterCall: Boolean
    ): Int {
        val projectCode = callbackRecord.englishName

        // 1. 获取或通过 IAM 回调创建分级管理员
        val gradeManagerId = reusedGradeManagerId ?: executeStep(callbackRecord, "iam.callback") {
            val createdRoleId = permissionGradeManagerService.handleItsmCreateCallback(
                sn = callbackRecord.sn,
                callBackId = callbackRecord.callbackId,
                currentStatus = currentStatus,
                tenantId = TenantUtils.iamTenantId(projectCode)
            )
            check(createdRoleId > 0) { "IAM returned invalid roleId=$createdRoleId" }
            logger.info("itsm create|sn=${callbackRecord.sn}|project=$projectCode|roleId=$createdRoleId")
            saveToRedisBestEffort(
                key = buildManagerCacheKey(callbackRecord),
                value = createdRoleId.toString()
            )
            createdRoleId
        }

        // 2. 补齐分级管理员配置、本地项目资源及默认用户组事件（已有绑定则直接复用）
        val existingBinding = if (reusedGradeManagerId != null) {
            executeStep(callbackRecord, "auth.checkBinding") {
                authResourceService.getOrNull(
                    projectCode = projectCode,
                    resourceType = AuthResourceType.PROJECT.value,
                    resourceCode = projectCode
                )
            }
        } else {
            null
        }

        if (existingBinding == null) {
            createProjectResourceAndGroups(
                callbackRecord = callbackRecord,
                projectName = projectInfo.projectName,
                gradeManagerId = gradeManagerId
            )
        } else {
            check(existingBinding.relationId == gradeManagerId.toString()) {
                "Local binding relationId(${existingBinding.relationId}) != gradeManagerId($gradeManagerId)"
            }
            logger.info(
                "itsm create|sn=${callbackRecord.sn}|project=$projectCode|" +
                    "reuse existing local binding|roleId=$gradeManagerId"
            )
        }

        // 3. 通知 project 服务把项目状态置为审批通过
        executeStep(callbackRecord, "project.approve") {
            val approvalResult = client.get(ServiceProjectApprovalResource::class).createApproved(
                projectId = projectCode,
                applicant = callbackRecord.applicant,
                approver = approver
            )
            check(approvalResult.isOk() && approvalResult.data == true) {
                "Project createApproved failed: code=${approvalResult.code}, message=${approvalResult.message}"
            }
            if (verifyProjectApprovedAfterCall) {
                val latestProject = getProjectOrThrow(callbackRecord)
                check(latestProject.approvalStatus == ProjectApproveStatus.APPROVED.status) {
                    "Project $projectCode approvalStatus is still ${latestProject.approvalStatus}, expected APPROVED"
                }
            }
        }

        // 4. 所有下游步骤成功后，再把回调表置为终态
        if (callbackRecord.approveResult == null) {
            updateCallbackResult(
                callbackRecord = callbackRecord,
                approver = approver,
                approveResult = true
            )
        }
        return gradeManagerId
    }

    private fun executeRejectedCreateFlow(
        callbackRecord: TAuthItsmCallbackRecord,
        approver: String,
        currentStatus: String
    ) {
        executeStep(callbackRecord, "iam.reject") {
            val isCancelled = permissionGradeManagerService.rejectCancelApplication(
                callBackId = callbackRecord.callbackId,
                tenantId = TenantUtils.iamTenantId(callbackRecord.englishName)
            )
            logger.info("itsm create|sn=${callbackRecord.sn}|iamCancelled=$isCancelled")
        }

        executeStep(callbackRecord, "project.reject") {
            val rejectResult = client.get(ServiceProjectApprovalResource::class).createRejectOrRevoke(
                projectId = callbackRecord.englishName,
                itsmTicketStatus = currentStatus,
                applicant = callbackRecord.applicant,
                approver = approver
            )
            check(rejectResult.isOk() && rejectResult.data == true) {
                "Project createRejectOrRevoke failed: code=${rejectResult.code}, message=${rejectResult.message}"
            }
        }

        updateCallbackResult(
            callbackRecord = callbackRecord,
            approver = approver,
            approveResult = false
        )
    }

    private fun executeApprovedUpdateFlow(
        callbackRecord: TAuthItsmCallbackRecord,
        projectInfo: ProjectVO,
        approver: String,
        currentStatus: String
    ) {
        val projectCode = callbackRecord.englishName

        executeStep(callbackRecord, "update.iam.callback") {
            permissionGradeManagerService.handleItsmUpdateCallback(
                userId = callbackRecord.applicant,
                projectCode = projectCode,
                projectName = projectInfo.projectName,
                sn = callbackRecord.sn,
                callBackId = callbackRecord.callbackId,
                currentStatus = currentStatus
            )
        }

        executeStep(callbackRecord, "update.project.approve") {
            val approvalResult = client.get(ServiceProjectApprovalResource::class).updateApproved(
                projectId = projectCode,
                applicant = callbackRecord.applicant,
                approver = approver
            )
            check(approvalResult.isOk() && approvalResult.data == true) {
                "Project updateApproved failed: code=${approvalResult.code}, message=${approvalResult.message}"
            }
        }

        updateCallbackResult(
            callbackRecord = callbackRecord,
            approver = approver,
            approveResult = true
        )
    }

    private fun executeRejectedUpdateFlow(
        callbackRecord: TAuthItsmCallbackRecord,
        approver: String,
        currentStatus: String
    ) {
        executeStep(callbackRecord, "update.iam.reject") {
            val isCancelled = permissionGradeManagerService.rejectCancelApplication(
                callBackId = callbackRecord.callbackId,
                tenantId = TenantUtils.iamTenantId(callbackRecord.englishName)
            )
            logger.info("itsm update|sn=${callbackRecord.sn}|iamCancelled=$isCancelled")
        }

        executeStep(callbackRecord, "update.project.reject") {
            val rejectResult = client.get(ServiceProjectApprovalResource::class).updateRejectOrRevoke(
                projectId = callbackRecord.englishName,
                itsmTicketStatus = currentStatus,
                applicant = callbackRecord.applicant,
                approver = approver
            )
            check(rejectResult.isOk() && rejectResult.data == true) {
                "Project updateRejectOrRevoke failed: code=${rejectResult.code}, message=${rejectResult.message}"
            }
        }

        updateCallbackResult(
            callbackRecord = callbackRecord,
            approver = approver,
            approveResult = false
        )
    }

    private fun createProjectResourceAndGroups(
        callbackRecord: TAuthItsmCallbackRecord,
        projectName: String,
        gradeManagerId: Int
    ) {
        val projectCode = callbackRecord.englishName
        val projectResourceType = AuthResourceType.PROJECT.value

        executeStep(callbackRecord, "iam.modifyManager:$gradeManagerId") {
            val updated = permissionGradeManagerService.modifyGradeManager(
                gradeManagerId = gradeManagerId.toString(),
                projectCode = projectCode,
                projectName = projectName,
                registerMonitorPermission = true
            )
            check(updated) { "modifyGradeManager returned false for gradeManagerId=$gradeManagerId" }
        }

        executeStep(callbackRecord, "auth.createResource:$gradeManagerId") {
            val insertedRows = authResourceService.create(
                userId = callbackRecord.applicant,
                projectCode = projectCode,
                resourceType = projectResourceType,
                resourceCode = projectCode,
                resourceName = projectName,
                iamResourceCode = projectCode,
                enable = true,
                relationId = gradeManagerId.toString()
            )
            check(insertedRows == 1) { "Expected 1 auth resource row inserted, actual=$insertedRows" }
        }

        executeStep(callbackRecord, "groups.dispatch:$gradeManagerId") {
            traceEventDispatcher.dispatch(
                AuthResourceGroupCreateEvent(
                    managerId = gradeManagerId,
                    userId = callbackRecord.applicant,
                    projectCode = projectCode,
                    projectName = projectName,
                    resourceType = projectResourceType,
                    resourceCode = projectCode,
                    resourceName = projectName,
                    iamResourceCode = projectCode,
                    itsmSn = callbackRecord.sn
                )
            )
        }
    }

    private fun updateCallbackResult(
        callbackRecord: TAuthItsmCallbackRecord,
        approver: String,
        approveResult: Boolean
    ) {
        executeStep(callbackRecord, "auth.finish") {
            val updatedRows = authItsmCallbackDao.updateCallbackBySn(
                dslContext = dslContext,
                sn = callbackRecord.sn,
                approver = approver,
                approveResult = approveResult
            )
            logger.info("itsm create|sn=${callbackRecord.sn}|approveResult=$approveResult|updatedRows=$updatedRows")
            check(updatedRows == 1) { "Expected 1 callback row updated, actual=$updatedRows" }
        }
    }

    private fun getProjectOrThrow(callbackRecord: TAuthItsmCallbackRecord): ProjectVO {
        return executeStep(callbackRecord, "project.get") {
            val projectResult = client.get(ServiceProjectResource::class).get(
                englishName = callbackRecord.englishName
            )
            check(projectResult.isOk()) {
                "Project lookup failed: code=${projectResult.code}, message=${projectResult.message}"
            }
            projectResult.data ?: throw OperationException(
                "Project ${callbackRecord.englishName} does not exist"
            )
        }
    }

    private fun <T> withTicketLock(sn: String, action: (TAuthItsmCallbackRecord) -> T): T {
        val lock = RedisLock(
            redisOperation = redisOperation,
            lockKey = "$REDIS_KEY_PREFIX:lock:$sn",
            expiredTimeInSeconds = TICKET_LOCK_EXPIRE_SECONDS
        )
        if (!lock.tryLock()) {
            logger.warn("itsm create|sn=$sn|step=lock|busy")
            throw OperationException("ITSM callback is currently being processed: $sn")
        }
        return lock.use {
            logger.info("itsm create|sn=$sn|step=auth.lookupTicket")
            val callbackRecord = authItsmCallbackDao.getCallbackBySn(dslContext, sn)
                ?: throw ErrorCodeException(
                    errorCode = AuthMessageCode.ERROR_ITSM_CALLBACK_APPLICATION_FAIL,
                    params = arrayOf(sn),
                    defaultMessage = "itsm application form $sn does not exist"
                )
            logger.info(
                "itsm create|sn=$sn|project=${callbackRecord.englishName}|" +
                    "callbackId=${callbackRecord.callbackId}"
            )
            action(callbackRecord)
        }
    }

    private inline fun <T> executeStep(
        callbackRecord: TAuthItsmCallbackRecord,
        stepName: String,
        action: () -> T
    ): T {
        val logPrefix = "itsm create|sn=${callbackRecord.sn}|project=${callbackRecord.englishName}|" +
            "callbackId=${callbackRecord.callbackId}|step=$stepName"
        val startNanos = System.nanoTime()
        logger.info("$logPrefix|start")
        return try {
            val result = action()
            val costMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos)
            logger.info("$logPrefix|done|costMs=$costMs")
            result
        } catch (e: Exception) {
            val costMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos)
            logger.error("$logPrefix|failed|costMs=$costMs", e)
            throw e
        }
    }

    private fun saveToRedisBestEffort(key: String, value: String) {
        try {
            redisOperation.set(
                key = key,
                value = value,
                expiredInSecond = CACHE_RETENTION_SECONDS
            )
        } catch (e: Exception) {
            logger.warn("itsm create|save replay cache failed|key=$key", e)
        }
    }

    private fun buildApproverCacheKey(sn: String) = "$REDIS_KEY_PREFIX:approver:$sn"

    private fun buildManagerCacheKey(callbackRecord: TAuthItsmCallbackRecord) =
        "$REDIS_KEY_PREFIX:manager:${callbackRecord.sn}:${callbackRecord.callbackId}"
}
