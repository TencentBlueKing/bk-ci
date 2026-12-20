package com.tencent.devops.auth.provider.rbac.service

import com.tencent.bk.sdk.iam.service.v2.V2ManagerService
import com.tencent.devops.auth.dao.AuthItsmCallbackDao
import com.tencent.devops.auth.pojo.AuthResourceInfo
import com.tencent.devops.auth.pojo.ItsmCallBackInfo
import com.tencent.devops.auth.provider.rbac.pojo.event.AuthItsmCallbackEvent
import com.tencent.devops.auth.service.iam.PermissionResourceGroupService
import com.tencent.devops.common.api.exception.OperationException
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.auth.utils.IamGroupUtils
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.event.dispatcher.trace.TraceEventDispatcher
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.model.auth.tables.records.TAuthItsmCallbackRecord
import com.tencent.devops.project.api.service.ServiceProjectApprovalResource
import com.tencent.devops.project.api.service.ServiceProjectResource
import com.tencent.devops.project.pojo.ProjectVO
import com.tencent.devops.project.pojo.Result
import com.tencent.devops.project.pojo.enums.ProjectApproveStatus
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import org.jooq.DSLContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class ItsmCreateCallbackServiceTest {

    companion object {
        private const val PROJECT_CODE = "demo"
        private const val PROJECT_NAME = "Demo"
        private const val TICKET_SN = "SN1"
        private const val CALLBACK_ID = "callback-1"
        private const val APPLICANT = "alice"
        private const val APPROVER = "reviewer"
        private const val OPERATOR = "op-admin"
        private const val EXISTING_MANAGER_ID = 41
        private const val NEW_MANAGER_ID = 42
        private const val STATUS_FINISHED = "FINISHED"
    }

    private val client = mockk<Client>()
    private val dslContext = mockk<DSLContext>()
    private val authItsmCallbackDao = mockk<AuthItsmCallbackDao>()
    private val permissionGradeManagerService = mockk<PermissionGradeManagerService>(relaxUnitFun = true)
    private val authResourceService = mockk<AuthResourceService>(relaxUnitFun = true)
    private val itsmService = mockk<ItsmService>(relaxUnitFun = true)
    private val redisOperation = mockk<RedisOperation>(relaxed = true)
    private val traceEventDispatcher = mockk<TraceEventDispatcher>(relaxUnitFun = true)
    private val serviceProjectResource = mockk<ServiceProjectResource>()
    private val serviceProjectApprovalResource = mockk<ServiceProjectApprovalResource>()

    private val callbackService = ItsmCreateCallbackService(
        client = client,
        dslContext = dslContext,
        authItsmCallbackDao = authItsmCallbackDao,
        permissionGradeManagerService = permissionGradeManagerService,
        authResourceService = authResourceService,
        itsmService = itsmService,
        redisOperation = redisOperation,
        traceEventDispatcher = traceEventDispatcher
    )
    private val callbackIngress = RbacPermissionItsmCallbackService(
        traceEventDispatcher = traceEventDispatcher,
        itsmCreateCallbackService = callbackService,
        itsmService = itsmService
    )

    private val projectResourceType = AuthResourceType.PROJECT.value
    private val redisStore = mutableMapOf<String, String>()
    private val callbackRecord = TAuthItsmCallbackRecord().apply {
        sn = TICKET_SN
        callbackId = CALLBACK_ID
        englishName = PROJECT_CODE
        applicant = APPLICANT
        createTime = LocalDateTime.now()
    }
    private var currentProjectStatus = ProjectApproveStatus.CREATE_PENDING.status
    private val projectInfo = mockk<ProjectVO> {
        every { englishName } returns PROJECT_CODE
        every { projectName } returns PROJECT_NAME
        every { creator } returns APPLICANT
        every { approvalStatus } answers { currentProjectStatus }
    }

    @BeforeEach
    fun setUp() {
        every { redisOperation.getKeyByRedisName(any()) } answers { firstArg() }
        every { redisOperation.setNxEx(any(), any(), any(), true) } returns true
        every { redisOperation.execute<Long>(any(), any(), any(), isRedisLock = true) } returns 1L
        every { redisOperation.get(any()) } answers { redisStore[firstArg<String>()] }
        every { redisOperation.set(any(), any(), any()) } answers { redisStore[firstArg()] = secondArg() }
        every { redisOperation.delete(any<String>()) } answers { redisStore.remove(firstArg<String>()) != null }

        every { authItsmCallbackDao.getCallbackBySn(dslContext, TICKET_SN) } returns callbackRecord
        every { authItsmCallbackDao.getCallbackByEnglishName(dslContext, PROJECT_CODE) } returns callbackRecord
        every { authItsmCallbackDao.updateCallbackBySn(dslContext, TICKET_SN, APPROVER, any()) } returns 1

        every { client.get(ServiceProjectResource::class) } returns serviceProjectResource
        every { client.get(ServiceProjectApprovalResource::class) } returns serviceProjectApprovalResource
        every { serviceProjectResource.get(PROJECT_CODE) } returns Result(projectInfo)
        every {
            serviceProjectApprovalResource.createApproved(PROJECT_CODE, APPLICANT, APPROVER)
        } answers {
            currentProjectStatus = ProjectApproveStatus.APPROVED.status
            Result(true)
        }

        every { itsmService.getItsmTicketStatus(TICKET_SN) } returns STATUS_FINISHED
        every { authResourceService.getOrNull(PROJECT_CODE, projectResourceType, PROJECT_CODE) } returns null
        every {
            authResourceService.create(
                userId = APPLICANT,
                projectCode = PROJECT_CODE,
                resourceType = projectResourceType,
                resourceCode = PROJECT_CODE,
                resourceName = PROJECT_NAME,
                iamResourceCode = PROJECT_CODE,
                enable = true,
                relationId = any()
            )
        } returns 1
        every {
            permissionGradeManagerService.handleItsmCreateCallback(TICKET_SN, CALLBACK_ID, STATUS_FINISHED)
        } returns NEW_MANAGER_ID
        every {
            permissionGradeManagerService.modifyGradeManager(any(), PROJECT_CODE, PROJECT_NAME, true)
        } returns true
    }

    private fun buildCallbackInfo(
        approveResult: String = "True",
        token: String = "valid-token",
        currentStatus: String = STATUS_FINISHED
    ) = ItsmCallBackInfo(
        title = "create-project",
        currentStatus = currentStatus,
        sn = TICKET_SN,
        ticketUrl = "https://itsm.example.com/$TICKET_SN",
        updateAt = "2026-12-14 10:00:00",
        updatedBy = APPROVER,
        approveResult = approveResult,
        token = token,
        lastApprover = APPROVER
    )

    private fun mockExistingLocalBinding(managerId: Int = EXISTING_MANAGER_ID) {
        val localResource = mockk<AuthResourceInfo> {
            every { createUser } returns APPLICANT
            every { resourceName } returns PROJECT_NAME
            every { iamResourceCode } returns PROJECT_CODE
            every { relationId } returns managerId.toString()
            every { createTime } returns callbackRecord.createTime
        }
        every { authResourceService.getOrNull(PROJECT_CODE, projectResourceType, PROJECT_CODE) } returns localResource
    }

    private fun replay(confirm: Boolean = true, deleteManagerId: Int? = null) =
        callbackService.replayCreateCallback(
            operator = OPERATOR,
            projectCode = PROJECT_CODE,
            sn = TICKET_SN,
            confirm = confirm,
            deleteManagerId = deleteManagerId
        )

    @Test
    @DisplayName("仅验签通过的回调才缓存审批结果，且进入 MQ 前会脱敏 token")
    fun shouldCacheOnlyVerifiedCallbackAndStripTokenBeforeDispatch() {
        every { itsmService.verifyItsmToken("bad-token") } throws IllegalStateException("invalid token")

        assertThrows(IllegalStateException::class.java) {
            callbackIngress.createProjectCallBack(buildCallbackInfo(token = "bad-token"))
        }
        assertTrue(redisStore.isEmpty())

        callbackIngress.createProjectCallBack(buildCallbackInfo())

        val dispatchedEvent = slot<AuthItsmCallbackEvent>()
        verify(exactly = 1) { traceEventDispatcher.dispatch(capture(dispatchedEvent)) }
        assertEquals("", dispatchedEvent.captured.itsmCallBackInfo.token)
        assertEquals(listOf(APPROVER), redisStore.values.toList())
    }

    @Test
    @DisplayName("仅有 FINISHED 或审批驳回记录时，禁止重放和删除")
    fun shouldRejectReplayWithoutVerifiedApproval() {
        // 无验签缓存且 DB 未记录通过
        assertThrows(IllegalArgumentException::class.java) { replay(deleteManagerId = EXISTING_MANAGER_ID) }

        // 验签缓存为驳回
        callbackService.cacheVerifiedCallbackResult(buildCallbackInfo(approveResult = "False"))
        assertThrows(IllegalArgumentException::class.java) { replay() }

        // DB 已标记驳回
        callbackService.cacheVerifiedCallbackResult(buildCallbackInfo(approveResult = "True"))
        callbackRecord.approveResult = false
        assertThrows(IllegalArgumentException::class.java) { replay() }

        verify {
            listOf(
                permissionGradeManagerService,
                authResourceService,
                serviceProjectApprovalResource
            ) wasNot Called
        }
    }

    @Test
    @DisplayName("项目不匹配、非最新单、非待审批或工单未结束时，禁止重放")
    fun shouldRejectReplayWhenProjectOrTicketPreconditionsFail() {
        callbackService.cacheVerifiedCallbackResult(buildCallbackInfo())

        // 项目不匹配
        assertThrows(IllegalArgumentException::class.java) {
            callbackService.replayCreateCallback(OPERATOR, "other-project", TICKET_SN, true, null)
        }

        // 非最新单
        every { authItsmCallbackDao.getCallbackByEnglishName(dslContext, PROJECT_CODE) } returns null
        assertThrows(IllegalArgumentException::class.java) { replay() }
        every { authItsmCallbackDao.getCallbackByEnglishName(dslContext, PROJECT_CODE) } returns callbackRecord

        // 项目已不是 CREATE_PENDING
        currentProjectStatus = ProjectApproveStatus.APPROVED.status
        assertThrows(IllegalArgumentException::class.java) { replay() }
        currentProjectStatus = ProjectApproveStatus.CREATE_PENDING.status

        // ITSM 工单未结束
        every { itsmService.getItsmTicketStatus(TICKET_SN) } returns "RUNNING"
        assertThrows(IllegalArgumentException::class.java) { replay() }

        verify {
            listOf(
                permissionGradeManagerService,
                authResourceService,
                serviceProjectApprovalResource
            ) wasNot Called
        }
    }

    @Test
    @DisplayName("预演模式或 deleteManagerId 校验不通过时，不产生任何写操作")
    fun shouldNotMutateOnPreviewOrInvalidDeleteTarget() {
        callbackService.cacheVerifiedCallbackResult(buildCallbackInfo())
        mockExistingLocalBinding()

        val previewResult = replay(confirm = false)
        assertFalse(previewResult.executed)
        assertFalse(previewResult.cleanedDirtyData)
        assertEquals(EXISTING_MANAGER_ID, previewResult.existingGradeManagerId)
        assertEquals(EXISTING_MANAGER_ID, previewResult.finalGradeManagerId)
        assertTrue(previewResult.hasLocalResourceBinding)

        assertThrows(IllegalArgumentException::class.java) { replay(deleteManagerId = 999) }

        every {
            permissionGradeManagerService.verifyProjectManager(EXISTING_MANAGER_ID, PROJECT_NAME, APPLICANT)
        } throws IllegalStateException("manager mismatch")
        assertThrows(IllegalStateException::class.java) { replay(deleteManagerId = EXISTING_MANAGER_ID) }

        verify(exactly = 0) {
            authResourceService.delete(any(), any(), any())
            permissionGradeManagerService.deleteGradeManager(any())
            permissionGradeManagerService.handleItsmCreateCallback(any(), any(), any())
            serviceProjectApprovalResource.createApproved(any(), any(), any())
        }
    }

    @Test
    @DisplayName("确认清理脏数据后，按顺序完成删本地、删 IAM、重放回调并最后更新终态")
    fun shouldCleanDirtyManagerThenReplayInOrder() {
        callbackService.cacheVerifiedCallbackResult(buildCallbackInfo())
        mockExistingLocalBinding()

        val replayResult = replay(confirm = true, deleteManagerId = EXISTING_MANAGER_ID)

        assertTrue(replayResult.executed)
        assertTrue(replayResult.cleanedDirtyData)
        assertEquals(EXISTING_MANAGER_ID, replayResult.existingGradeManagerId)
        assertEquals(NEW_MANAGER_ID, replayResult.finalGradeManagerId)
        verifyOrder {
            permissionGradeManagerService.verifyProjectManager(EXISTING_MANAGER_ID, PROJECT_NAME, APPLICANT)
            authResourceService.delete(PROJECT_CODE, projectResourceType, PROJECT_CODE)
            permissionGradeManagerService.deleteGradeManager(EXISTING_MANAGER_ID.toString())
            permissionGradeManagerService.handleItsmCreateCallback(TICKET_SN, CALLBACK_ID, STATUS_FINISHED)
            permissionGradeManagerService.modifyGradeManager(
                gradeManagerId = NEW_MANAGER_ID.toString(),
                projectCode = PROJECT_CODE,
                projectName = PROJECT_NAME,
                registerMonitorPermission = true
            )
            authResourceService.create(
                APPLICANT, PROJECT_CODE, projectResourceType, PROJECT_CODE, PROJECT_NAME, PROJECT_CODE, true,
                NEW_MANAGER_ID.toString()
            )
            traceEventDispatcher.dispatch(any())
            serviceProjectApprovalResource.createApproved(PROJECT_CODE, APPLICANT, APPROVER)
            authItsmCallbackDao.updateCallbackBySn(dslContext, TICKET_SN, APPROVER, true)
        }
        // 已流转为 APPROVED 后再次重放应被拒绝
        assertThrows(IllegalArgumentException::class.java) { replay(deleteManagerId = EXISTING_MANAGER_ID) }
    }

    @Test
    @DisplayName("历史终态单据但项目仍卡在审批中时，OP 重放复用已有绑定，不重复调用 IAM 回调")
    fun shouldReuseExistingBindingForLegacyTerminalRow() {
        callbackRecord.approveResult = true
        callbackRecord.approver = APPROVER
        mockExistingLocalBinding()

        // 正常消费应跳过终态单据
        callbackService.handleCreateCallback(buildCallbackInfo())
        // OP 重放应直接复用绑定并补齐项目审批通过
        val replayResult = replay(confirm = true)

        assertTrue(replayResult.executed)
        assertFalse(replayResult.cleanedDirtyData)
        assertEquals(EXISTING_MANAGER_ID, replayResult.finalGradeManagerId)
        verify(exactly = 1) { serviceProjectApprovalResource.createApproved(PROJECT_CODE, APPLICANT, APPROVER) }
        verify(exactly = 0) {
            permissionGradeManagerService.handleItsmCreateCallback(any(), any(), any())
            permissionGradeManagerService.deleteGradeManager(any())
            authItsmCallbackDao.updateCallbackBySn(any(), any(), any(), any())
            traceEventDispatcher.dispatch(any())
        }
    }

    @Test
    @DisplayName("IAM 创建成功但后续修改失败时，保留缓存的分级管理员 ID 供人工重放复用")
    fun shouldPreserveIamRoleIdForManualReplayWhenDownstreamFails() {
        callbackService.cacheVerifiedCallbackResult(buildCallbackInfo())
        every {
            permissionGradeManagerService.modifyGradeManager(
                gradeManagerId = NEW_MANAGER_ID.toString(),
                projectCode = PROJECT_CODE,
                projectName = PROJECT_NAME,
                registerMonitorPermission = true
            )
        } throws IllegalStateException("iam modify timeout")

        assertThrows(IllegalStateException::class.java) {
            callbackService.handleCreateCallback(buildCallbackInfo())
        }
        verify(exactly = 0) { authItsmCallbackDao.updateCallbackBySn(any(), any(), any(), any()) }

        // 恢复后人工重放：直接复用已创建的 roleId，不重复调 IAM 回调
        every {
            permissionGradeManagerService.modifyGradeManager(
                gradeManagerId = NEW_MANAGER_ID.toString(),
                projectCode = PROJECT_CODE,
                projectName = PROJECT_NAME,
                registerMonitorPermission = true
            )
        } returns true
        val replayResult = replay(confirm = true)

        assertEquals(NEW_MANAGER_ID, replayResult.finalGradeManagerId)
        verify(exactly = 1) {
            permissionGradeManagerService.handleItsmCreateCallback(TICKET_SN, CALLBACK_ID, STATUS_FINISHED)
        }
        verify { permissionGradeManagerService.verifyProjectManager(NEW_MANAGER_ID, PROJECT_NAME, APPLICANT) }
    }

    @Test
    @DisplayName("删除 IAM 分级管理员失败时，立即中止且不继续重放")
    fun shouldStopBeforeReplayWhenIamDeleteFails() {
        callbackService.cacheVerifiedCallbackResult(buildCallbackInfo())
        mockExistingLocalBinding()
        every {
            permissionGradeManagerService.deleteGradeManager(EXISTING_MANAGER_ID.toString())
        } throws IllegalStateException("iam delete failed")

        assertThrows(IllegalStateException::class.java) { replay(deleteManagerId = EXISTING_MANAGER_ID) }

        verify(exactly = 0) {
            permissionGradeManagerService.handleItsmCreateCallback(any(), any(), any())
            serviceProjectApprovalResource.createApproved(any(), any(), any())
            authItsmCallbackDao.updateCallbackBySn(any(), any(), any(), any())
        }
    }

    @Test
    @DisplayName("项目审批接口返回业务失败或未实际流转为 APPROVED 时，不标记回调终态")
    fun shouldNotMarkTerminalWhenProjectApprovalFailsOrNoOps() {
        callbackService.cacheVerifiedCallbackResult(buildCallbackInfo())
        mockExistingLocalBinding()
        every {
            serviceProjectApprovalResource.createApproved(any(), any(), any())
        } returns Result(code = 1) andThen Result(true)

        // 第一次：返回业务错误码
        assertThrows(IllegalStateException::class.java) { replay() }
        // 第二次：返回 true 但项目状态未变更
        assertThrows(IllegalStateException::class.java) { replay() }

        verify(exactly = 0) { authItsmCallbackDao.updateCallbackBySn(any(), any(), any(), any()) }
    }

    @Test
    @DisplayName("获取单号分布式锁失败时，拒绝并发修复")
    fun shouldRejectConcurrentReplayWhenTicketLockIsBusy() {
        every { redisOperation.setNxEx(any(), any(), any(), true) } returns false

        assertThrows(OperationException::class.java) { replay() }
        verify {
            listOf(
                permissionGradeManagerService,
                authResourceService,
                serviceProjectApprovalResource
            ) wasNot Called
        }
    }

    @Test
    @DisplayName("正常审批驳回流程应取消 IAM 申请、通知项目驳回并更新终态")
    fun shouldHandleNormalRejectionFlow() {
        every { permissionGradeManagerService.rejectCancelApplication(CALLBACK_ID) } returns true
        every {
            serviceProjectApprovalResource.createRejectOrRevoke(PROJECT_CODE, STATUS_FINISHED, APPLICANT, APPROVER)
        } returns Result(true)

        callbackService.handleCreateCallback(buildCallbackInfo(approveResult = "False"))

        verifyOrder {
            permissionGradeManagerService.rejectCancelApplication(CALLBACK_ID)
            serviceProjectApprovalResource.createRejectOrRevoke(PROJECT_CODE, STATUS_FINISHED, APPLICANT, APPROVER)
            authItsmCallbackDao.updateCallbackBySn(dslContext, TICKET_SN, APPROVER, false)
        }
        verify(exactly = 0) { permissionGradeManagerService.handleItsmCreateCallback(any(), any(), any()) }
    }

    @Test
    @DisplayName("项目更新审批通过回调应依次更新 IAM、通知项目生效并标记终态")
    fun shouldHandleUpdateApprovedCallback() {
        currentProjectStatus = ProjectApproveStatus.UPDATE_PENDING.status
        every {
            serviceProjectApprovalResource.updateApproved(PROJECT_CODE, APPLICANT, APPROVER)
        } returns Result(true)

        callbackService.handleUpdateCallback(buildCallbackInfo(approveResult = "True"))

        verifyOrder {
            permissionGradeManagerService.handleItsmUpdateCallback(
                userId = APPLICANT,
                projectCode = PROJECT_CODE,
                projectName = PROJECT_NAME,
                sn = TICKET_SN,
                callBackId = CALLBACK_ID,
                currentStatus = STATUS_FINISHED
            )
            serviceProjectApprovalResource.updateApproved(PROJECT_CODE, APPLICANT, APPROVER)
            authItsmCallbackDao.updateCallbackBySn(dslContext, TICKET_SN, APPROVER, true)
        }
    }

    @Test
    @DisplayName("项目更新审批驳回或项目已为 APPROVED 状态时的处理")
    fun shouldHandleUpdateRejectionAndSkipAlreadyApprovedProject() {
        // 已是 APPROVED 状态时跳过
        currentProjectStatus = ProjectApproveStatus.APPROVED.status
        callbackService.handleUpdateCallback(buildCallbackInfo(approveResult = "True"))
        verify { listOf(permissionGradeManagerService, serviceProjectApprovalResource) wasNot Called }

        // UPDATE_PENDING 驳回时正常取消 IAM 申请并通知项目驳回
        currentProjectStatus = ProjectApproveStatus.UPDATE_PENDING.status
        every { permissionGradeManagerService.rejectCancelApplication(CALLBACK_ID) } returns true
        every {
            serviceProjectApprovalResource.updateRejectOrRevoke(PROJECT_CODE, STATUS_FINISHED, APPLICANT, APPROVER)
        } returns Result(true)

        callbackService.handleUpdateCallback(buildCallbackInfo(approveResult = "False"))

        verifyOrder {
            permissionGradeManagerService.rejectCancelApplication(CALLBACK_ID)
            serviceProjectApprovalResource.updateRejectOrRevoke(PROJECT_CODE, STATUS_FINISHED, APPLICANT, APPROVER)
            authItsmCallbackDao.updateCallbackBySn(dslContext, TICKET_SN, APPROVER, false)
        }
    }

    @Test
    @DisplayName("分级管理员归属校验应校验 ID/名称/申请人，且跳过已失效的延迟建组消息")
    fun shouldVerifyManagerOwnershipAndSkipStaleGroupCreateEvent() {
        val iamV2ManagerService = mockk<V2ManagerService>(relaxed = true)
        val resourceGroupService = mockk<PermissionResourceGroupService>()
        val gradeManagerService = PermissionGradeManagerService(
            client = client,
            iamV2ManagerService = iamV2ManagerService,
            iamConfiguration = mockk(),
            authMonitorSpaceDao = mockk(),
            authItsmCallbackDao = authItsmCallbackDao,
            dslContext = dslContext,
            authResourceService = authResourceService,
            authResourceGroupConfigDao = mockk(),
            traceEventDispatcher = traceEventDispatcher,
            itsmService = itsmService,
            authAuthorizationScopesService = mockk(),
            permissionResourceGroupService = resourceGroupService,
            resourceGroupSyncService = mockk(),
            deptService = mockk()
        )
        every { iamV2ManagerService.getGradeManagerDetail(EXISTING_MANAGER_ID.toString()).id } returns
            EXISTING_MANAGER_ID.toString()
        every { iamV2ManagerService.getGradeManagerDetail(EXISTING_MANAGER_ID.toString()).name } returns
            IamGroupUtils.buildGradeManagerName(PROJECT_NAME)
        every { iamV2ManagerService.getGradeManagerDetail(EXISTING_MANAGER_ID.toString()).members } returns
            listOf(APPLICANT)

        gradeManagerService.verifyProjectManager(EXISTING_MANAGER_ID, PROJECT_NAME, APPLICANT)
        assertThrows(IllegalStateException::class.java) {
            gradeManagerService.verifyProjectManager(EXISTING_MANAGER_ID, "OtherProject", APPLICANT)
        }
        assertThrows(IllegalStateException::class.java) {
            gradeManagerService.verifyProjectManager(EXISTING_MANAGER_ID, PROJECT_NAME, "bob")
        }

        // 当前绑定已切到 41，收到旧 managerId=40 的延迟建组消息时应直接跳过
        mockExistingLocalBinding(managerId = EXISTING_MANAGER_ID)
        gradeManagerService.createGradeDefaultGroup(
            gradeManagerId = 40,
            userId = APPLICANT,
            projectCode = PROJECT_CODE,
            projectName = PROJECT_NAME,
            itsmSn = TICKET_SN
        )
        verify { resourceGroupService wasNot Called }
    }
}
