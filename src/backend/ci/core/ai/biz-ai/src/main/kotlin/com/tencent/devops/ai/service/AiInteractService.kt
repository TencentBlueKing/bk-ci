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

package com.tencent.devops.ai.service

import com.tencent.devops.ai.constant.AiMessageCode
import com.tencent.devops.ai.constant.AiInteractAgentMode
import com.tencent.devops.ai.constant.AiInteractCardStatus
import com.tencent.devops.ai.constant.AiInteractCardType
import com.tencent.devops.ai.constant.AiInteractConstants
import com.tencent.devops.ai.constant.AiInteractDecisionMode
import com.tencent.devops.ai.constant.AiInteractDirection
import com.tencent.devops.ai.constant.AiInteractEventType
import com.tencent.devops.ai.constant.AiInteractPresentationMode
import com.tencent.devops.ai.constant.AiInteractRiskLevel
import com.tencent.devops.ai.constant.AiInteractSessionStatus
import com.tencent.devops.ai.dao.AiInteractCardDao
import com.tencent.devops.ai.dao.AiInteractEventDao
import com.tencent.devops.ai.dao.AiInteractSessionDao
import com.tencent.devops.ai.pojo.AiInteractAttachmentPreviewVO
import com.tencent.devops.ai.pojo.AiInteractAttachmentVO
import com.tencent.devops.ai.pojo.AiInteractBuildPendingVO
import com.tencent.devops.ai.pojo.AiInteractCardSubmitReq
import com.tencent.devops.ai.pojo.AiInteractCardSubmitResp
import com.tencent.devops.ai.pojo.AiInteractCardVO
import com.tencent.devops.ai.pojo.AiInteractEventReportReq
import com.tencent.devops.ai.pojo.AiInteractEventReportResp
import com.tencent.devops.ai.pojo.AiInteractEventVO
import com.tencent.devops.ai.pojo.AiInteractHeartbeatResp
import com.tencent.devops.ai.pojo.AiInteractPendingStepVO
import com.tencent.devops.ai.pojo.AiInteractSessionDetailVO
import com.tencent.devops.ai.pojo.AiInteractSessionRegisterReq
import com.tencent.devops.ai.pojo.AiInteractSessionRegisterResp
import com.tencent.devops.ai.pojo.AiInteractSteerReq
import com.tencent.devops.ai.pojo.AiInteractStopReq
import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.ai.pojo.AiInteractSummaryMetric
import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.pipeline.pojo.element.Element
import com.tencent.devops.common.pipeline.pojo.element.ElementAiGovernance
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.service.config.CommonConfig
import com.tencent.devops.common.service.utils.HomeHostUtil
import com.tencent.devops.model.ai.tables.records.TAiInteractCardRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractEventRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractSessionRecord
import com.tencent.devops.process.api.service.ServicePipelinePermissionResource
import com.tencent.devops.process.api.service.ServicePipelineTaskResource
import com.tencent.devops.process.engine.pojo.PipelineBuildTask
import jakarta.servlet.http.HttpServletResponse
import java.io.InputStream
import org.glassfish.jersey.server.ChunkedOutput
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * 交互式 AI 插件通道核心服务（bkci-interact.v1）。
 *
 * 独立落在 ai 模块（devops_ci_ai 库），不修改 process 引擎状态与超时链路。
 */
@Service
@Suppress("TooManyFunctions", "UnusedPrivateProperty")
class AiInteractService @Autowired constructor(
    private val dslContext: DSLContext,
    private val sessionDao: AiInteractSessionDao,
    private val cardDao: AiInteractCardDao,
    private val eventDao: AiInteractEventDao,
    private val cardValidator: AiInteractCardValidator,
    private val streamHub: AiInteractStreamHub,
    private val redisOperation: RedisOperation,
    private val client: Client,
    private val commonConfig: CommonConfig?,
    private val attachmentService: AiInteractAttachmentService,
    private val notifier: AiInteractNotifier
) {

    @Value("\${ai.interact.decision-url-template:}")
    private var decisionUrlTemplate: String = ""

    private data class PermissionCacheKey(
        val userId: String,
        val projectId: String,
        val pipelineId: String,
        val permission: AuthPermission
    )

    private val pipelinePermissionCache = Caffeine.newBuilder()
        .expireAfterWrite(PERMISSION_CACHE_TTL_SEC, TimeUnit.SECONDS)
        .maximumSize(PERMISSION_CACHE_MAX_SIZE)
        .build<PermissionCacheKey, Boolean>()

    fun registerLocalSession(
        projectId: String,
        buildId: String,
        vmSeqId: String?,
        ciTaskId: String?,
        nodeTaskId: String?,
        executeCount: Int?,
        req: AiInteractSessionRegisterReq
    ): AiInteractSessionRegisterResp {
        val taskId = resolveTaskId(ciTaskId, nodeTaskId)
        val execCount = (executeCount ?: 1).coerceAtLeast(1)
        return registerOrResumeSession(
            projectId = projectId,
            buildId = buildId,
            vmSeqId = vmSeqId.orEmpty(),
            taskId = taskId,
            executeCount = execCount,
            agentMode = AiInteractAgentMode.LOCAL,
            req = req
        )
    }

    fun heartbeat(
        sessionId: String,
        expectedBuildId: String,
        expectedVmSeqId: String?,
        expectedCiTaskId: String?,
        expectedNodeTaskId: String?
    ): AiInteractHeartbeatResp {
        val session = requireOwnedSession(
            sessionId = sessionId,
            expectedBuildId = expectedBuildId,
            expectedVmSeqId = expectedVmSeqId,
            expectedCiTaskId = expectedCiTaskId,
            expectedNodeTaskId = expectedNodeTaskId
        )
        val status = parseSessionStatus(session.status)
        if (status.isTerminal()) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                defaultMessage = "Session already in terminal state: ${session.status}"
            )
        }
        val leaseExpiresAt = LocalDateTime.now().plusSeconds(session.leaseSec.toLong())
        sessionDao.renewLease(dslContext, sessionId, leaseExpiresAt)
        return AiInteractHeartbeatResp(
            ok = true,
            protocolVersion = AiInteractConstants.PROTOCOL_VERSION,
            serverTimeEpochMs = System.currentTimeMillis()
        )
    }

    fun reportEvent(
        sessionId: String,
        expectedBuildId: String,
        expectedVmSeqId: String?,
        expectedCiTaskId: String?,
        expectedNodeTaskId: String?,
        req: AiInteractEventReportReq
    ): AiInteractEventReportResp {
        val session = requireOwnedSession(
            sessionId = sessionId,
            expectedBuildId = expectedBuildId,
            expectedVmSeqId = expectedVmSeqId,
            expectedCiTaskId = expectedCiTaskId,
            expectedNodeTaskId = expectedNodeTaskId
        )
        val currentStatus = parseSessionStatus(session.status)
        if (currentStatus.isTerminal()) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                defaultMessage = "Cannot report event on terminal session: ${session.status}"
            )
        }
        val eventType = req.eventType.trim().lowercase()
        return when (eventType) {
            AiInteractEventType.PROGRESS,
            AiInteractEventType.TOOL,
            AiInteractEventType.STEER_ACK -> handleTraceEvent(session, eventType, req)
            AiInteractEventType.CARDS -> handleCardsEvent(session, req)
            AiInteractEventType.DONE -> handleDoneEvent(session, req)
            else -> throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_CARD_SCHEMA_INVALID,
                defaultMessage = "Unsupported eventType: ${req.eventType}"
            )
        }
    }

    fun submitCard(
        userId: String,
        sessionId: String,
        cardKey: String,
        req: AiInteractCardSubmitReq
    ): AiInteractCardSubmitResp {
        val session = requireSession(sessionId)
        checkUserCanOperate(userId, session)
        val sessionStatus = parseSessionStatus(session.status)
        if (sessionStatus.isTerminal()) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                defaultMessage = "Session already ended: ${session.status}"
            )
        }
        val card = cardDao.getBySessionAndCardKey(dslContext, sessionId, cardKey)
            ?: throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_CARD_NOT_FOUND,
                defaultMessage = "Card not found: $cardKey"
            )
        val cardType = AiInteractCardType.valueOf(card.cardType)
        val riskLevel = AiInteractRiskLevel.valueOf(card.riskLevel)
        val schemaMap = runCatching { JsonUtil.toMap(card.schemaJson) }.getOrDefault(emptyMap())
        val normalizedAnswer = cardValidator.validateAnswer(
            cardType = cardType,
            riskLevel = riskLevel,
            schema = schemaMap,
            answer = req.answer,
            channel = req.channel
        )
        val answerJson = JsonUtil.toJson(normalizedAnswer, formatted = false)
        val now = LocalDateTime.now()

        var roundCompleted = false
        var latestSessionStatus = sessionStatus
        var lastSeq = 0L

        dslContext.transaction { configuration ->
            val tx = DSL.using(configuration)
            val lockedSession = requireSessionForUpdate(tx, sessionId)
            val lockedStatus = parseSessionStatus(lockedSession.status)
            if (lockedStatus.isTerminal()) {
                throw ErrorCodeException(
                    errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                    defaultMessage = "Session already ended: ${lockedSession.status}"
                )
            }
            var currentSeq = eventDao.maxSeq(tx, sessionId)
            val updated = cardDao.resolveCardAtomically(
                dslContext = tx,
                cardId = card.id,
                operator = userId,
                answerJson = answerJson,
                now = now
            )
            if (updated == 0) {
                throw buildCardConflictException(tx, sessionId, cardKey)
            }
            val resolvedSeq = ++currentSeq
            val resolvedPayload = linkedMapOf<String, Any?>(
                "cardId" to cardKey,
                "roundNo" to card.roundNo,
                "operator" to userId,
                "answer" to normalizedAnswer
            )
            eventDao.append(
                dslContext = tx,
                sessionId = sessionId,
                seq = resolvedSeq,
                direction = AiInteractDirection.DOWN,
                eventType = AiInteractEventType.CARD_RESOLVED,
                payloadJson = JsonUtil.toJson(resolvedPayload, formatted = false),
                operator = userId
            )
            lastSeq = resolvedSeq
            latestSessionStatus = lockedStatus

            val remainingPending = cardDao.countPendingInRound(tx, sessionId, card.roundNo)
            if (remainingPending == 0) {
                val resumed = sessionDao.completeRoundAndResume(tx, sessionId, card.roundNo)
                if (resumed > 0) {
                    roundCompleted = true
                    latestSessionStatus = AiInteractSessionStatus.RUNNING
                    val roundCards = cardDao.listBySessionAndRound(tx, sessionId, card.roundNo)
                    val answersByCard = linkedMapOf<String, Any?>()
                    roundCards.forEach { roundCard ->
                        answersByCard[roundCard.cardKey] = linkedMapOf<String, Any?>(
                            "cardType" to roundCard.cardType,
                            "operator" to roundCard.operator,
                            "answer" to roundCard.answerJson?.let {
                                runCatching { JsonUtil.toMap(it) }.getOrNull()
                            }
                        )
                    }
                    val roundSeq = ++currentSeq
                    val roundPayload = linkedMapOf<String, Any?>(
                        "roundNo" to card.roundNo,
                        "answers" to answersByCard
                    )
                    eventDao.append(
                        dslContext = tx,
                        sessionId = sessionId,
                        seq = roundSeq,
                        direction = AiInteractDirection.DOWN,
                        eventType = AiInteractEventType.ROUND_COMPLETED,
                        payloadJson = JsonUtil.toJson(roundPayload, formatted = false),
                        operator = userId
                    )
                    lastSeq = roundSeq
                }
            }
        }

        if (lastSeq > 0L) {
            streamHub.publishNotify(sessionId, lastSeq)
        }
        return AiInteractCardSubmitResp(
            cardId = cardKey,
            status = AiInteractCardStatus.RESOLVED,
            operator = userId,
            resolvedTimeEpochMs = toEpochMs(now),
            roundCompleted = roundCompleted,
            sessionStatus = latestSessionStatus
        )
    }

    fun steerSession(
        userId: String,
        sessionId: String,
        req: AiInteractSteerReq
    ): Long {
        val message = req.message.trim()
        if (message.isBlank()) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_CARD_ANSWER_INVALID,
                defaultMessage = "Steer message cannot be blank"
            )
        }
        val session = requireSession(sessionId)
        checkUserCanOperate(userId, session)
        val status = parseSessionStatus(session.status)
        if (status.isTerminal()) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                defaultMessage = "Cannot steer terminal session: ${session.status}"
            )
        }
        val payload = linkedMapOf<String, Any?>(
            "message" to message,
            "operator" to userId
        )
        val payloadJson = JsonUtil.toJson(payload, formatted = false)
        var seq = 0L
        dslContext.transaction { configuration ->
            val tx = DSL.using(configuration)
            val lockedSession = requireSessionForUpdate(tx, sessionId)
            val lockedStatus = parseSessionStatus(lockedSession.status)
            if (lockedStatus.isTerminal()) {
                throw ErrorCodeException(
                    errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                    defaultMessage = "Cannot steer terminal session: ${lockedSession.status}"
                )
            }
            seq = eventDao.maxSeq(tx, sessionId) + 1L
            eventDao.append(
                dslContext = tx,
                sessionId = sessionId,
                seq = seq,
                direction = AiInteractDirection.DOWN,
                eventType = AiInteractEventType.STEER,
                payloadJson = payloadJson,
                operator = userId
            )
        }
        streamHub.publishNotify(sessionId, seq)
        return seq
    }

    fun stopSession(
        userId: String,
        sessionId: String,
        req: AiInteractStopReq?
    ): Boolean {
        val session = requireSession(sessionId)
        checkUserCanOperate(userId, session)
        val reason = req?.reason?.trim()?.takeIf { it.isNotBlank() } ?: "Stopped by $userId"
        return terminateSession(
            session = session,
            targetStatus = AiInteractSessionStatus.CANCELED,
            cardStatus = AiInteractCardStatus.CANCELED,
            eventType = AiInteractEventType.STOP,
            reason = reason,
            operator = userId
        )
    }

    fun getBuildPending(
        userId: String,
        buildId: String
    ): AiInteractBuildPendingVO {
        val waitingSessions = sessionDao.listByBuildAndStatuses(
            dslContext = dslContext,
            buildId = buildId,
            statuses = listOf(AiInteractSessionStatus.WAITING.name)
        )
        if (waitingSessions.isEmpty()) {
            return AiInteractBuildPendingVO(buildId = buildId, pendingCount = 0, steps = emptyList())
        }
        waitingSessions
            .map { it.projectId to it.pipelineId }
            .distinct()
            .forEach { (projectId, pipelineId) ->
                checkPipelinePermission(userId, projectId, pipelineId, AuthPermission.VIEW)
            }

        // 按 taskId 只保留最大 executeCount，彻底隔离历史重试会话
        val latestByTask = linkedMapOf<String, TAiInteractSessionRecord>()
        waitingSessions.forEach { record ->
            val existing = latestByTask[record.taskId]
            if (existing == null || record.executeCount > existing.executeCount) {
                latestByTask[record.taskId] = record
            }
        }
        val activeSessions = latestByTask.values.toList()
        val pendingCards = cardDao.listPendingBySessions(
            dslContext = dslContext,
            sessionIds = activeSessions.map { it.sessionId }
        ).groupBy { it.sessionId }

        val steps = activeSessions.mapNotNull { session ->
            val cards = pendingCards[session.sessionId].orEmpty()
            if (cards.isEmpty()) {
                return@mapNotNull null
            }
            val hasHighRisk = cards.any { it.riskLevel == AiInteractRiskLevel.HIGH.name }
            val earliestExpire = cards.minOf { toEpochMs(it.expireAt) }
            AiInteractPendingStepVO(
                sessionId = session.sessionId,
                taskId = session.taskId,
                taskName = session.taskName,
                executeCount = session.executeCount,
                currentRound = cards.first().roundNo,
                pendingCardCount = cards.size,
                hasHighRisk = hasHighRisk,
                earliestExpireAtEpochMs = earliestExpire,
                decisionUrl = buildDecisionUrl(
                    projectId = session.projectId,
                    pipelineId = session.pipelineId,
                    buildId = session.buildId,
                    taskId = session.taskId,
                    executeCount = session.executeCount,
                    sessionId = session.sessionId
                )
            )
        }
        return AiInteractBuildPendingVO(
            buildId = buildId,
            pendingCount = steps.size,
            steps = steps
        )
    }

    fun getTaskSession(
        userId: String,
        buildId: String,
        taskId: String,
        executeCount: Int?
    ): AiInteractSessionDetailVO? {
        val session = findTaskSessionRecord(buildId, taskId, executeCount) ?: return null
        checkPipelinePermission(userId, session.projectId, session.pipelineId, AuthPermission.VIEW)
        return toSessionDetailVO(userId, session)
    }

    fun getSession(
        userId: String,
        sessionId: String
    ): AiInteractSessionDetailVO {
        val session = requireSession(sessionId)
        checkPipelinePermission(userId, session.projectId, session.pipelineId, AuthPermission.VIEW)
        return toSessionDetailVO(userId, session)
    }

    fun uploadAttachment(
        sessionId: String,
        expectedBuildId: String,
        expectedVmSeqId: String?,
        expectedCiTaskId: String?,
        expectedNodeTaskId: String?,
        fileName: String?,
        kind: String?,
        idempotencyKey: String?,
        inputStream: InputStream
    ): AiInteractAttachmentVO {
        val session = requireOwnedSession(
            sessionId = sessionId,
            expectedBuildId = expectedBuildId,
            expectedVmSeqId = expectedVmSeqId,
            expectedCiTaskId = expectedCiTaskId,
            expectedNodeTaskId = expectedNodeTaskId
        )
        return attachmentService.uploadStaged(
            session = session,
            rawFileName = fileName,
            suggestedKind = kind,
            idempotencyKey = idempotencyKey,
            inputStream = inputStream
        )
    }

    fun previewAttachment(
        userId: String,
        sessionId: String,
        attachmentId: String
    ): AiInteractAttachmentPreviewVO {
        val session = requireSession(sessionId)
        checkPipelinePermission(userId, session.projectId, session.pipelineId, AuthPermission.VIEW)
        return attachmentService.previewText(session, attachmentId)
    }

    fun streamAttachmentImage(
        userId: String,
        sessionId: String,
        attachmentId: String,
        response: HttpServletResponse
    ) {
        val session = requireSession(sessionId)
        checkPipelinePermission(userId, session.projectId, session.pipelineId, AuthPermission.VIEW)
        attachmentService.streamImage(session, attachmentId, response)
    }

    fun downloadAttachment(
        userId: String,
        sessionId: String,
        attachmentId: String,
        response: HttpServletResponse
    ) {
        val session = requireSession(sessionId)
        checkPipelinePermission(userId, session.projectId, session.pipelineId, AuthPermission.VIEW)
        attachmentService.download(session, attachmentId, response)
    }

    fun openAgentStream(
        sessionId: String,
        expectedBuildId: String,
        expectedVmSeqId: String?,
        expectedCiTaskId: String?,
        expectedNodeTaskId: String?,
        lastEventId: String?
    ): ChunkedOutput<String> {
        requireOwnedSession(
            sessionId = sessionId,
            expectedBuildId = expectedBuildId,
            expectedVmSeqId = expectedVmSeqId,
            expectedCiTaskId = expectedCiTaskId,
            expectedNodeTaskId = expectedNodeTaskId
        )
        return streamHub.openStream(
            sessionId = sessionId,
            directionFilter = AiInteractDirection.DOWN,
            lastEventIdHeader = lastEventId
        )
    }

    fun openUiStream(
        userId: String,
        buildId: String,
        taskId: String,
        executeCount: Int?,
        lastEventId: String?
    ): ChunkedOutput<String> {
        val session = findTaskSessionRecord(buildId, taskId, executeCount)
            ?: throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_SESSION_NOT_FOUND,
                defaultMessage = "Interact session not found for buildId=$buildId, taskId=$taskId"
            )
        checkPipelinePermission(userId, session.projectId, session.pipelineId, AuthPermission.VIEW)
        return streamHub.openStream(
            sessionId = session.sessionId,
            directionFilter = null,
            lastEventIdHeader = lastEventId
        )
    }

    /**
     * 蓝盾构建结束（取消 / Job超时 / 正常或异常终态）时调用：
     * 关闭该构建下所有活跃交互会话、作废未决卡片并吊销远程 Token，不回写 process 引擎状态。
     */
    fun handleBuildFinished(
        buildId: String,
        buildStatus: String
    ): Int {
        val activeSessions = sessionDao.listActiveByBuild(dslContext, buildId)
        if (activeSessions.isEmpty()) {
            return 0
        }
        var closed = 0
        activeSessions.forEach { session ->
            val terminated = terminateSession(
                session = session,
                targetStatus = AiInteractSessionStatus.CANCELED,
                cardStatus = AiInteractCardStatus.CANCELED,
                eventType = AiInteractEventType.STOP,
                reason = "Pipeline build finished ($buildStatus)"
            )
            if (terminated) {
                closed++
            }
        }
        return closed
    }

    /**
     * 供超时调度器/租约回收器/流水线终态监听复用：
     * 原子将活跃会话置为终态、作废未决卡片、吊销 Token 并推送 SSE。
     */
    fun terminateSession(
        session: TAiInteractSessionRecord,
        targetStatus: AiInteractSessionStatus,
        cardStatus: AiInteractCardStatus,
        eventType: String,
        reason: String,
        operator: String? = null,
        requireLeaseExpiredBefore: LocalDateTime? = null
    ): Boolean {
        var terminated = false
        var eventSeq = 0L
        dslContext.transaction { configuration ->
            val tx = DSL.using(configuration)
            val lockedSession = sessionDao.getByIdForUpdate(tx, session.sessionId)
                ?: return@transaction
            if (parseSessionStatus(lockedSession.status).isTerminal()) {
                return@transaction
            }
            if (
                requireLeaseExpiredBefore != null &&
                lockedSession.leaseExpiresAt != null &&
                !lockedSession.leaseExpiresAt.isBefore(requireLeaseExpiredBefore)
            ) {
                return@transaction
            }
            val baseSeq = eventDao.maxSeq(tx, session.sessionId)
            val updated = sessionDao.updateStatus(
                dslContext = tx,
                sessionId = session.sessionId,
                targetStatus = targetStatus,
                expectedStatuses = listOf(
                    AiInteractSessionStatus.RUNNING.name,
                    AiInteractSessionStatus.WAITING.name
                ),
                summary = reason
            )
            if (updated > 0) {
                terminated = true
                cardDao.invalidatePendingBySession(tx, session.sessionId, cardStatus)
                eventSeq = baseSeq + 1L
                val payload = linkedMapOf<String, Any?>(
                    "reason" to reason,
                    "status" to targetStatus.name,
                    "operator" to operator
                )
                eventDao.append(
                    dslContext = tx,
                    sessionId = session.sessionId,
                    seq = eventSeq,
                    direction = AiInteractDirection.DOWN,
                    eventType = eventType,
                    payloadJson = JsonUtil.toJson(payload, formatted = false),
                    operator = operator
                )
            }
        }
        if (terminated) {
            streamHub.publishNotify(session.sessionId, eventSeq)
        }
        return terminated
    }

    private fun registerOrResumeSession(
        projectId: String,
        buildId: String,
        vmSeqId: String,
        taskId: String,
        executeCount: Int,
        agentMode: AiInteractAgentMode,
        req: AiInteractSessionRegisterReq
    ): AiInteractSessionRegisterResp {
        val stepCtx = loadStepGovernanceContext(
            projectId = projectId,
            buildId = buildId,
            taskId = taskId,
            executeCount = executeCount
        )
        val governance = stepCtx.governance
        assertInteractiveEnabled(governance)

        val leaseSec = clampLeaseSec(req.leaseSec)
        val maxRounds = (governance?.maxRounds ?: req.maxRounds)
            .coerceIn(1, AiInteractConstants.MAX_ALLOWED_ROUNDS)
        val waitTimeoutSec = (governance?.roundTimeout ?: req.waitTimeoutSec).coerceIn(
            AiInteractConstants.MIN_WAIT_TIMEOUT_SEC,
            AiInteractConstants.MAX_WAIT_TIMEOUT_SEC
        )
        val leaseExpiresAt = LocalDateTime.now().plusSeconds(leaseSec.toLong())
        val approversJson = serializeApprovers(resolveEffectiveApprovers(governance, req.approvers))
        val notifyChannels = normalizeNotifyChannels(
            resolveEffectiveNotifyChannels(governance, req.notifyChannels)
        )

        val existing = sessionDao.getByBuildTaskExec(dslContext, buildId, taskId, executeCount)
        if (existing != null) {
            val status = parseSessionStatus(existing.status)
            if (status.isTerminal()) {
                throw ErrorCodeException(
                    errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                    defaultMessage = "Session already finished for executeCount=$executeCount"
                )
            }
            sessionDao.updateMetadataOnResume(
                dslContext = dslContext,
                sessionId = existing.sessionId,
                presentationMode = req.mode.name,
                leaseSec = leaseSec,
                leaseExpiresAt = leaseExpiresAt,
                approversJson = approversJson,
                notifyChannels = notifyChannels
            )
            return AiInteractSessionRegisterResp(
                sessionId = existing.sessionId,
                protocolVersion = AiInteractConstants.PROTOCOL_VERSION,
                leaseSec = leaseSec,
                decisionUrl = buildDecisionUrl(
                    projectId = existing.projectId,
                    pipelineId = existing.pipelineId,
                    buildId = existing.buildId,
                    taskId = existing.taskId,
                    executeCount = existing.executeCount,
                    sessionId = existing.sessionId
                ),
                resumed = true,
                maxRounds = existing.maxRounds,
                waitTimeoutSec = existing.waitTimeoutSec,
                autonomy = governance?.autonomy,
                confirmHighRisk = governance?.confirmHighRisk
            )
        }

        val sessionId = "ais-${UUID.randomUUID().toString().replace("-", "").take(24)}"
        val pipelineId = stepCtx.pipelineId
        val taskName = stepCtx.taskName.trim().takeIf { it.isNotBlank() }
            ?: req.taskName?.trim().orEmpty()
        val creator = stepCtx.starter.trim().takeIf { it.isNotBlank() }
            ?: req.creator?.trim()?.takeIf { it.isNotBlank() }
            ?: "system"
        sessionDao.create(
            dslContext = dslContext,
            sessionId = sessionId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            vmSeqId = vmSeqId,
            taskId = taskId,
            taskName = taskName,
            executeCount = executeCount,
            agentMode = agentMode.name,
            presentationMode = req.mode.name,
            maxRounds = maxRounds,
            waitTimeoutSec = waitTimeoutSec,
            leaseSec = leaseSec,
            leaseExpiresAt = leaseExpiresAt,
            approversJson = approversJson,
            notifyChannels = notifyChannels,
            creator = creator
        )
        return AiInteractSessionRegisterResp(
            sessionId = sessionId,
            protocolVersion = AiInteractConstants.PROTOCOL_VERSION,
            leaseSec = leaseSec,
            decisionUrl = buildDecisionUrl(
                projectId = projectId,
                pipelineId = pipelineId,
                buildId = buildId,
                taskId = taskId,
                executeCount = executeCount,
                sessionId = sessionId
            ),
            resumed = false,
            maxRounds = maxRounds,
            waitTimeoutSec = waitTimeoutSec,
            autonomy = governance?.autonomy,
            confirmHighRisk = governance?.confirmHighRisk
        )
    }

    private data class StepGovernanceContext(
        val pipelineId: String,
        val taskName: String,
        val starter: String,
        val governance: ElementAiGovernance?
    )

    private fun loadStepGovernanceContext(
        projectId: String,
        buildId: String,
        taskId: String,
        executeCount: Int
    ): StepGovernanceContext {
        val task = fetchTaskBuildDetailWithRetry(
            projectId = projectId,
            buildId = buildId,
            taskId = taskId,
            executeCount = executeCount
        ) ?: run {
            logger.warn(
                "[AiInteract] Build task not found (fail-closed): " +
                    "projectId={}, buildId={}, taskId={}, executeCount={}",
                projectId, buildId, taskId, executeCount
            )
            throw ErrorCodeException(
                statusCode = 404,
                errorCode = AiMessageCode.INTERACT_SESSION_NOT_FOUND,
                defaultMessage = "Build task not found: buildId=$buildId, " +
                    "taskId=$taskId, executeCount=$executeCount"
            )
        }

        val pipelineId = task.pipelineId.trim()
        if (pipelineId.isBlank()) {
            logger.warn(
                "[AiInteract] Build task has blank pipelineId (fail-closed): " +
                    "projectId={}, buildId={}, taskId={}, executeCount={}",
                projectId, buildId, taskId, executeCount
            )
            throw ErrorCodeException(
                statusCode = 403,
                errorCode = AiMessageCode.INTERACT_NO_PERMISSION,
                defaultMessage = "Authoritative pipelineId is missing for task $taskId"
            )
        }

        val rawGov = task.taskParams[Element::aiGovernance.name]
        val governance = if (rawGov != null) {
            try {
                JsonUtil.toOrNull(
                    JsonUtil.toJson(rawGov, formatted = false),
                    ElementAiGovernance::class.java
                ) ?: throw IllegalStateException("Parsed Element.aiGovernance is null")
            } catch (e: Throwable) {
                logger.error(
                    "[AiInteract] Parse Element.aiGovernance failed (fail-closed): " +
                        "projectId={}, buildId={}, taskId={}",
                    projectId, buildId, taskId, e
                )
                throw ErrorCodeException(
                    statusCode = 500,
                    errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                    defaultMessage = "Invalid Element.aiGovernance configuration for task $taskId"
                )
            }
        } else {
            null
        }

        return StepGovernanceContext(
            pipelineId = pipelineId,
            taskName = task.taskName,
            starter = task.starter,
            governance = governance
        )
    }

    private fun fetchTaskBuildDetailWithRetry(
        projectId: String,
        buildId: String,
        taskId: String,
        executeCount: Int
    ): PipelineBuildTask? {
        var lastError: Throwable? = null
        for (attempt in 1..GOVERNANCE_RPC_MAX_ATTEMPTS) {
            try {
                val result = client.get(ServicePipelineTaskResource::class).getTaskBuildDetail(
                    projectId = projectId,
                    buildId = buildId,
                    taskId = taskId,
                    stepId = null,
                    executeCount = executeCount
                )
                if (result.isNotOk()) {
                    throw IllegalStateException(
                        "process getTaskBuildDetail status=${result.status}: ${result.message}"
                    )
                }
                return result.data
            } catch (e: Throwable) {
                lastError = e
                logger.warn(
                    "[AiInteract] Load step governance attempt {}/{} failed: " +
                        "projectId={}, buildId={}, taskId={}, error={}",
                    attempt, GOVERNANCE_RPC_MAX_ATTEMPTS, projectId, buildId, taskId, e.message
                )
            }
        }
        throw ErrorCodeException(
            statusCode = 503,
            errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
            defaultMessage = "Failed to load step governance from process service: " +
                "${lastError?.message}"
        )
    }

    private fun assertInteractiveEnabled(governance: ElementAiGovernance?) {
        if (governance != null && !governance.enable) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                defaultMessage = "Interactive mode is disabled for this step by Element.aiGovernance"
            )
        }
    }

    private fun resolveEffectiveApprovers(
        governance: ElementAiGovernance?,
        reqApprovers: List<String>
    ): List<String> {
        val platformApprovers = governance?.reviewUsers
            ?.flatMap { it.split(",", ";", "\n") }
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.distinct()
        return if (!platformApprovers.isNullOrEmpty()) platformApprovers else reqApprovers
    }

    private fun resolveEffectiveNotifyChannels(
        governance: ElementAiGovernance?,
        reqChannels: List<String>
    ): List<String> {
        val platformChannels = governance?.notifyChannels
            ?.map { it.trim().uppercase() }
            ?.filter { it.isNotBlank() }
            ?.distinct()
        return if (!platformChannels.isNullOrEmpty()) platformChannels else reqChannels
    }

    private fun handleTraceEvent(
        session: TAiInteractSessionRecord,
        eventType: String,
        req: AiInteractEventReportReq
    ): AiInteractEventReportResp {
        val payload = linkedMapOf<String, Any?>()
        req.message?.let { payload["message"] = it }
        req.tool?.let { payload["tool"] = it }
        req.command?.let { payload["command"] = it }
        req.status?.let { payload["status"] = it }
        req.meta?.let { payload["meta"] = it }
        val payloadJson = JsonUtil.toJson(payload, formatted = false)
        var seq = 0L
        var finalStatus = parseSessionStatus(session.status)
        dslContext.transaction { configuration ->
            val tx = DSL.using(configuration)
            val lockedSession = requireSessionForUpdate(tx, session.sessionId)
            val lockedStatus = parseSessionStatus(lockedSession.status)
            if (lockedStatus.isTerminal()) {
                throw ErrorCodeException(
                    errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                    defaultMessage = "Cannot report event on terminal session: ${lockedSession.status}"
                )
            }
            seq = eventDao.maxSeq(tx, session.sessionId) + 1L
            eventDao.append(
                dslContext = tx,
                sessionId = session.sessionId,
                seq = seq,
                direction = AiInteractDirection.UP,
                eventType = eventType,
                payloadJson = payloadJson
            )
            finalStatus = lockedStatus
        }
        streamHub.publishNotify(session.sessionId, seq)
        return AiInteractEventReportResp(
            seq = seq,
            sessionStatus = finalStatus
        )
    }

    private fun handleCardsEvent(
        session: TAiInteractSessionRecord,
        req: AiInteractEventReportReq
    ): AiInteractEventReportResp {
        val normalizedCards = cardValidator.validateAndNormalizeCards(req.cards.orEmpty())
        normalizedCards.forEach { card ->
            if (!card.attachments.isNullOrEmpty()) {
                attachmentService.validateAttachmentRefs(card.attachments)
            }
        }

        var seq = 0L
        var nextRoundNo = 0
        var expireAt = LocalDateTime.now()
        dslContext.transaction { configuration ->
            val tx = DSL.using(configuration)
            val lockedSession = requireSessionForUpdate(tx, session.sessionId)
            val baseSeq = eventDao.maxSeq(tx, session.sessionId)
            val lockedStatus = parseSessionStatus(lockedSession.status)
            if (lockedStatus != AiInteractSessionStatus.RUNNING) {
                throw ErrorCodeException(
                    errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                    defaultMessage = "Cannot emit cards when session status is ${lockedSession.status}"
                )
            }
            nextRoundNo = lockedSession.currentRound + 1
            if (nextRoundNo > lockedSession.maxRounds) {
                throw ErrorCodeException(
                    errorCode = AiMessageCode.INTERACT_MAX_ROUNDS_EXCEEDED,
                    defaultMessage = "Max interactive rounds (${lockedSession.maxRounds}) exceeded"
                )
            }
            val existingPending = cardDao.countPendingBySession(tx, session.sessionId)
            if (existingPending > 0) {
                throw ErrorCodeException(
                    errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                    defaultMessage = "Previous round still has pending cards"
                )
            }
            val roundTimeoutSec = (req.timeoutSec ?: lockedSession.waitTimeoutSec)
                .coerceIn(AiInteractConstants.MIN_WAIT_TIMEOUT_SEC, lockedSession.waitTimeoutSec)
            expireAt = LocalDateTime.now().plusSeconds(roundTimeoutSec.toLong())

            val updated = sessionDao.updateStatus(
                dslContext = tx,
                sessionId = session.sessionId,
                targetStatus = AiInteractSessionStatus.WAITING,
                expectedStatuses = listOf(AiInteractSessionStatus.RUNNING.name)
            )
            if (updated != 1) {
                throw ErrorCodeException(
                    errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                    defaultMessage = "Session ${session.sessionId} is no longer RUNNING"
                )
            }

            seq = baseSeq + 1L
            val eventCards = normalizedCards.map { card ->
                val globalId = UUID.randomUUID().toString().replace("-", "")
                cardDao.create(
                    dslContext = tx,
                    id = globalId,
                    sessionId = session.sessionId,
                    cardKey = card.cardId,
                    roundNo = nextRoundNo,
                    cardType = card.cardType.name,
                    decisionMode = card.decisionMode?.name,
                    riskLevel = card.riskLevel.name,
                    title = card.title,
                    description = card.description,
                    reasoning = card.reasoning,
                    schemaJson = JsonUtil.toJson(card.schema, formatted = false),
                    expireAt = expireAt
                )
                val boundAttachments = if (!card.attachments.isNullOrEmpty()) {
                    attachmentService.bindAttachmentsInTx(
                        tx = tx,
                        session = lockedSession,
                        refs = card.attachments,
                        cardId = globalId,
                        roundNo = nextRoundNo,
                        eventSeq = seq
                    )
                } else {
                    emptyList()
                }
                linkedMapOf<String, Any?>(
                    "cardId" to card.cardId,
                    "cardType" to card.cardType.name,
                    "decisionMode" to card.decisionMode?.name,
                    "riskLevel" to card.riskLevel.name,
                    "title" to card.title,
                    "description" to card.description,
                    "reasoning" to card.reasoning,
                    "schema" to card.schema,
                    "attachments" to boundAttachments
                )
            }
            val payload = linkedMapOf<String, Any?>(
                "roundNo" to nextRoundNo,
                "expireAtEpochMs" to toEpochMs(expireAt),
                "cards" to eventCards
            )
            eventDao.append(
                dslContext = tx,
                sessionId = session.sessionId,
                seq = seq,
                direction = AiInteractDirection.UP,
                eventType = AiInteractEventType.CARDS,
                payloadJson = JsonUtil.toJson(payload, formatted = false)
            )
        }
        streamHub.publishNotify(session.sessionId, seq)
        notifyWaitingEnter(session, nextRoundNo)
        return AiInteractEventReportResp(
            seq = seq,
            roundNo = nextRoundNo,
            sessionStatus = AiInteractSessionStatus.WAITING,
            expireAtEpochMs = toEpochMs(expireAt)
        )
    }

    private fun notifyWaitingEnter(session: TAiInteractSessionRecord, roundNo: Int) {
        runCatching {
            val advanced = cardDao.advanceNotifyStage(
                dslContext = dslContext,
                sessionId = session.sessionId,
                roundNo = roundNo,
                expectedStage = 0,
                targetStage = AiInteractNotifyStage.WAITING_ENTER.code
            )
            if (advanced <= 0) return
            val cards = cardDao.listBySessionAndRound(dslContext, session.sessionId, roundNo)
            if (cards.isEmpty()) return
            val decisionUrl = buildDecisionUrl(
                projectId = session.projectId,
                pipelineId = session.pipelineId,
                buildId = session.buildId,
                taskId = session.taskId,
                executeCount = session.executeCount,
                sessionId = session.sessionId
            )
            notifier.notify(
                session = session,
                roundNo = roundNo,
                cards = cards,
                stage = AiInteractNotifyStage.WAITING_ENTER,
                decisionUrl = decisionUrl
            )
        }.onFailure { ex ->
            logger.warn(
                "Failed to send WAITING_ENTER notify: sessionId={}, roundNo={}, err={}",
                session.sessionId, roundNo, ex.message
            )
        }
    }

    private fun handleDoneEvent(
        session: TAiInteractSessionRecord,
        req: AiInteractEventReportReq
    ): AiInteractEventReportResp {
        val targetStatus = if (req.status.equals("FAILED", ignoreCase = true)) {
            AiInteractSessionStatus.FAILED
        } else {
            AiInteractSessionStatus.SUCCEEDED
        }
        val summaryMetrics = cardValidator.normalizeSummaryMetrics(req.summaryMetrics)
        if (!req.attachments.isNullOrEmpty()) {
            attachmentService.validateAttachmentRefs(req.attachments)
        }
        var seq = 0L
        dslContext.transaction { configuration ->
            val tx = DSL.using(configuration)
            val lockedSession = requireSessionForUpdate(tx, session.sessionId)
            val baseSeq = eventDao.maxSeq(tx, session.sessionId)
            val lockedStatus = parseSessionStatus(lockedSession.status)
            if (lockedStatus.isTerminal()) {
                throw ErrorCodeException(
                    errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                    defaultMessage = "Cannot report done on terminal session: ${lockedSession.status}"
                )
            }
            val updated = sessionDao.updateStatus(
                dslContext = tx,
                sessionId = session.sessionId,
                targetStatus = targetStatus,
                expectedStatuses = listOf(
                    AiInteractSessionStatus.RUNNING.name,
                    AiInteractSessionStatus.WAITING.name
                ),
                summary = req.summary
            )
            if (updated != 1) {
                throw ErrorCodeException(
                    errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                    defaultMessage = "Session ${session.sessionId} already terminated"
                )
            }
            cardDao.invalidatePendingBySession(tx, session.sessionId, AiInteractCardStatus.CANCELED)
            seq = baseSeq + 1L
            val boundAttachments = if (!req.attachments.isNullOrEmpty()) {
                attachmentService.bindAttachmentsInTx(
                    tx = tx,
                    session = lockedSession,
                    refs = req.attachments,
                    cardId = null,
                    roundNo = null,
                    eventSeq = seq
                )
            } else {
                emptyList()
            }
            val payload = linkedMapOf<String, Any?>(
                "status" to targetStatus.name,
                "summary" to req.summary,
                "outputs" to req.outputs
            ).apply {
                if (summaryMetrics.isNotEmpty()) {
                    put("summaryMetrics", summaryMetrics)
                }
                if (boundAttachments.isNotEmpty()) {
                    put("attachments", boundAttachments)
                }
            }
            eventDao.append(
                dslContext = tx,
                sessionId = session.sessionId,
                seq = seq,
                direction = AiInteractDirection.UP,
                eventType = AiInteractEventType.DONE,
                payloadJson = JsonUtil.toJson(payload, formatted = false)
            )
        }
        streamHub.publishNotify(session.sessionId, seq)
        return AiInteractEventReportResp(
            seq = seq,
            sessionStatus = targetStatus
        )
    }

    private fun buildCardConflictException(
        tx: DSLContext,
        sessionId: String,
        cardKey: String
    ): ErrorCodeException {
        val latest = cardDao.getBySessionAndCardKey(tx, sessionId, cardKey)
        return when (latest?.status) {
            AiInteractCardStatus.RESOLVED.name -> ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_CARD_ALREADY_RESOLVED,
                defaultMessage = "Card already resolved by ${latest.operator ?: "another user"}",
                params = arrayOf(latest.operator.orEmpty())
            )
            else -> ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_CARD_EXPIRED,
                defaultMessage = "Card is no longer pending (status=${latest?.status})"
            )
        }
    }

    private fun requireSessionForUpdate(
        tx: DSLContext,
        sessionId: String
    ): TAiInteractSessionRecord {
        return sessionDao.getByIdForUpdate(tx, sessionId)
            ?: throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_SESSION_NOT_FOUND,
                defaultMessage = "Interact session not found: $sessionId"
            )
    }

    private fun checkUserCanOperate(userId: String, session: TAiInteractSessionRecord) {
        checkPipelinePermission(
            userId = userId,
            projectId = session.projectId,
            pipelineId = session.pipelineId,
            permission = AuthPermission.VIEW
        )
        val approvers = parseApprovers(session.approversJson)
        if (approvers.isNotEmpty()) {
            if (userId !in approvers) {
                throw ErrorCodeException(
                    statusCode = 403,
                    errorCode = AiMessageCode.INTERACT_NO_PERMISSION,
                    defaultMessage = "User $userId is not in configured approvers"
                )
            }
        } else {
            checkPipelinePermission(
                userId = userId,
                projectId = session.projectId,
                pipelineId = session.pipelineId,
                permission = AuthPermission.EXECUTE
            )
        }
    }

    private fun checkPipelinePermission(
        userId: String,
        projectId: String,
        pipelineId: String,
        permission: AuthPermission
    ) {
        if (!hasPipelinePermission(userId, projectId, pipelineId, permission)) {
            throw ErrorCodeException(
                statusCode = 403,
                errorCode = AiMessageCode.INTERACT_NO_PERMISSION,
                defaultMessage = "User $userId lacks ${permission.name} permission on pipeline " +
                    "$projectId/$pipelineId"
            )
        }
    }

    private fun hasPipelinePermission(
        userId: String,
        projectId: String,
        pipelineId: String,
        permission: AuthPermission
    ): Boolean {
        val normalizedPipelineId = pipelineId.trim()
        if (normalizedPipelineId.isBlank()) {
            logger.warn(
                "[AiInteract] Reject permission check with blank pipelineId (fail-closed): " +
                    "userId={}, projectId={}, permission={}",
                userId, projectId, permission
            )
            return false
        }
        val cacheKey = PermissionCacheKey(
            userId = userId,
            projectId = projectId,
            pipelineId = normalizedPipelineId,
            permission = permission
        )
        pipelinePermissionCache.getIfPresent(cacheKey)?.let { return it }
        val allowed = try {
            val result = client.get(ServicePipelinePermissionResource::class)
                .checkPipelinePermission(
                    userId = userId,
                    projectId = projectId,
                    pipelineId = normalizedPipelineId,
                    permission = permission
                )
            if (result.isNotOk()) {
                throw IllegalStateException(
                    "Permission RPC returned status=${result.status}: ${result.message}"
                )
            }
            result.data ?: false
        } catch (e: Exception) {
            logger.warn(
                "[AiInteract] Check pipeline permission failed: userId={}, projectId={}, " +
                    "pipelineId={}, permission={}, error={}",
                userId, projectId, normalizedPipelineId, permission, e.message
            )
            throw ErrorCodeException(
                statusCode = 503,
                errorCode = CommonMessageCode.SYSTEM_ERROR,
                defaultMessage = "Permission service is temporarily unavailable"
            )
        }
        pipelinePermissionCache.put(cacheKey, allowed)
        return allowed
    }

    private fun findTaskSessionRecord(
        buildId: String,
        taskId: String,
        executeCount: Int?
    ): TAiInteractSessionRecord? {
        return if (executeCount != null && executeCount > 0) {
            sessionDao.getByBuildTaskExec(dslContext, buildId, taskId, executeCount)
        } else {
            sessionDao.getLatestByBuildTask(dslContext, buildId, taskId)
        }
    }

    private fun requireSession(sessionId: String): TAiInteractSessionRecord {
        return sessionDao.getById(dslContext, sessionId)
            ?: throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_SESSION_NOT_FOUND,
                defaultMessage = "Interact session not found: $sessionId"
            )
    }

    private fun requireOwnedSession(
        sessionId: String,
        expectedBuildId: String,
        expectedVmSeqId: String?,
        expectedCiTaskId: String?,
        expectedNodeTaskId: String?
    ): TAiInteractSessionRecord {
        val session = requireSession(sessionId)
        if (session.buildId != expectedBuildId) {
            throw ErrorCodeException(
                statusCode = 403,
                errorCode = AiMessageCode.INTERACT_NO_PERMISSION,
                defaultMessage = "Session $sessionId does not belong to build $expectedBuildId"
            )
        }
        val resolvedTaskId = resolveTaskId(expectedCiTaskId, expectedNodeTaskId)
        if (session.taskId != resolvedTaskId) {
            throw ErrorCodeException(
                statusCode = 403,
                errorCode = AiMessageCode.INTERACT_NO_PERMISSION,
                defaultMessage = "Session $sessionId does not belong to task $resolvedTaskId"
            )
        }
        val sessionVmSeqId = session.vmSeqId.trim()
        val requestVmSeqId = expectedVmSeqId?.trim().orEmpty()
        if (sessionVmSeqId.isNotBlank() && requestVmSeqId != sessionVmSeqId) {
            throw ErrorCodeException(
                statusCode = 403,
                errorCode = AiMessageCode.INTERACT_NO_PERMISSION,
                defaultMessage = "Session $sessionId does not belong to vmSeqId $requestVmSeqId"
            )
        }
        return session
    }

    private data class SessionDetailSnapshot(
        val session: TAiInteractSessionRecord,
        val attachmentsByCard: Map<String, List<AiInteractAttachmentVO>>,
        val summaryAttachments: List<AiInteractAttachmentVO>,
        val cards: List<TAiInteractCardRecord>,
        val events: List<TAiInteractEventRecord>
    )

    private fun toSessionDetailVO(
        userId: String,
        session: TAiInteractSessionRecord
    ): AiInteractSessionDetailVO {
        val snapshot = dslContext.transactionResult { configuration ->
            val tx = DSL.using(configuration)
            val latestSession = sessionDao.getById(tx, session.sessionId) ?: session
            val (attachmentsByCard, summaryAttachments) = attachmentService.listBoundGrouped(
                sessionId = latestSession.sessionId,
                dslContext = tx
            )
            val cardRecords = cardDao.listBySession(tx, latestSession.sessionId)
            val eventRecords = eventDao.listBySession(tx, latestSession.sessionId)
            SessionDetailSnapshot(
                session = latestSession,
                attachmentsByCard = attachmentsByCard,
                summaryAttachments = summaryAttachments,
                cards = cardRecords,
                events = eventRecords
            )
        }
        val currentSession = snapshot.session
        val approvers = parseApprovers(currentSession.approversJson)
        val canOperate = if (approvers.isNotEmpty()) {
            userId in approvers
        } else {
            runCatching {
                hasPipelinePermission(
                    userId = userId,
                    projectId = currentSession.projectId,
                    pipelineId = currentSession.pipelineId,
                    permission = AuthPermission.EXECUTE
                )
            }.getOrDefault(false)
        }
        val cards = snapshot.cards.map {
            toCardVO(it, snapshot.attachmentsByCard[it.id].orEmpty())
        }
        val events = snapshot.events.map { toEventVO(it) }
        val summaryMetrics = extractSummaryMetrics(events)
        return AiInteractSessionDetailVO(
            sessionId = currentSession.sessionId,
            projectId = currentSession.projectId,
            pipelineId = currentSession.pipelineId,
            buildId = currentSession.buildId,
            vmSeqId = currentSession.vmSeqId,
            taskId = currentSession.taskId,
            taskName = currentSession.taskName,
            executeCount = currentSession.executeCount,
            agentMode = AiInteractAgentMode.valueOf(currentSession.agentMode),
            presentationMode = AiInteractPresentationMode.valueOf(currentSession.presentationMode),
            status = parseSessionStatus(currentSession.status),
            currentRound = currentSession.currentRound,
            maxRounds = currentSession.maxRounds,
            waitTimeoutSec = currentSession.waitTimeoutSec,
            leaseExpiresAtEpochMs = toEpochMs(currentSession.leaseExpiresAt),
            approvers = approvers,
            canOperate = canOperate,
            summary = currentSession.summary,
            summaryMetrics = summaryMetrics,
            summaryAttachments = snapshot.summaryAttachments,
            decisionUrl = buildDecisionUrl(
                projectId = currentSession.projectId,
                pipelineId = currentSession.pipelineId,
                buildId = currentSession.buildId,
                taskId = currentSession.taskId,
                executeCount = currentSession.executeCount,
                sessionId = currentSession.sessionId
            ),
            cards = cards,
            events = events,
            createdTimeEpochMs = toEpochMs(currentSession.createdTime),
            updatedTimeEpochMs = toEpochMs(currentSession.updatedTime)
        )
    }

    private fun extractSummaryMetrics(events: List<AiInteractEventVO>): List<AiInteractSummaryMetric> {
        val doneEvent = events.lastOrNull { it.eventType == AiInteractEventType.DONE } ?: return emptyList()
        val raw = doneEvent.payload["summaryMetrics"] as? List<*> ?: return emptyList()
        return raw.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val label = (map["label"] as? String)?.trim().orEmpty()
            val value = (map["value"] as? String)?.trim().orEmpty()
            if (label.isBlank() || value.isBlank()) return@mapNotNull null
            AiInteractSummaryMetric(
                label = label,
                value = value,
                tone = (map["tone"] as? String)?.trim()?.takeIf { it.isNotBlank() }
            )
        }
    }

    private fun toCardVO(
        record: TAiInteractCardRecord,
        attachments: List<AiInteractAttachmentVO> = emptyList()
    ): AiInteractCardVO {
        val decisionMode = record.decisionMode?.let {
            runCatching { AiInteractDecisionMode.valueOf(it) }.getOrNull()
        }
        return AiInteractCardVO(
            id = record.id,
            cardId = record.cardKey,
            roundNo = record.roundNo,
            cardType = AiInteractCardType.valueOf(record.cardType),
            decisionMode = decisionMode,
            riskLevel = AiInteractRiskLevel.valueOf(record.riskLevel),
            title = record.title,
            description = record.description,
            reasoning = record.reasoning,
            schema = runCatching { JsonUtil.toMap(record.schemaJson) }.getOrDefault(emptyMap()),
            attachments = attachments,
            status = AiInteractCardStatus.valueOf(record.status),
            operator = record.operator,
            answer = record.answerJson?.let { runCatching { JsonUtil.toMap(it) }.getOrNull() },
            expireAtEpochMs = toEpochMs(record.expireAt),
            resolvedTimeEpochMs = record.resolvedTime?.let { toEpochMs(it) },
            createdTimeEpochMs = toEpochMs(record.createdTime)
        )
    }

    private fun toEventVO(record: TAiInteractEventRecord): AiInteractEventVO {
        return AiInteractEventVO(
            seq = record.seq,
            direction = AiInteractDirection.valueOf(record.direction),
            eventType = record.eventType,
            payload = runCatching { JsonUtil.toMap(record.payloadJson) }.getOrDefault(emptyMap()),
            operator = record.operator,
            createdTimeEpochMs = toEpochMs(record.createdTime)
        )
    }

    fun buildDecisionUrl(
        projectId: String,
        pipelineId: String,
        buildId: String,
        taskId: String,
        executeCount: Int,
        sessionId: String
    ): String {
        val host = resolveHostBaseUrl()
        if (decisionUrlTemplate.isNotBlank()) {
            return decisionUrlTemplate
                .replace("{host}", host)
                .replace("{projectId}", projectId)
                .replace("{pipelineId}", pipelineId)
                .replace("{buildId}", buildId)
                .replace("{taskId}", taskId)
                .replace("{executeCount}", executeCount.toString())
                .replace("{sessionId}", sessionId)
        }
        return if (pipelineId.isNotBlank()) {
            "$host/console/pipeline/$projectId/$pipelineId/detail/$buildId/" +
                "executeDetail?taskId=$taskId&executeCount=$executeCount&tab=decision"
        } else {
            "$host/ai/api/user/interact/v1/sessions/$sessionId"
        }
    }

    private fun resolveHostBaseUrl(): String {
        val raw = commonConfig?.devopsHostGateway?.takeIf { it.isNotBlank() }
        return if (raw != null) HomeHostUtil.getHost(raw) else ""
    }

    private fun resolveTaskId(ciTaskId: String?, nodeTaskId: String?): String {
        val ci = ciTaskId?.trim()?.takeIf { it.isNotBlank() }
        val node = nodeTaskId?.trim()?.takeIf { it.isNotBlank() }
        if (ci != null && node != null && ci != node) {
            throw ErrorCodeException(
                statusCode = 403,
                errorCode = AiMessageCode.INTERACT_NO_PERMISSION,
                defaultMessage = "Mismatched taskId headers: ciTaskId=$ci, nodeTaskId=$node"
            )
        }
        return ci ?: node ?: throw ErrorCodeException(
            errorCode = AiMessageCode.INTERACT_TASK_ID_REQUIRED,
            defaultMessage = "Missing taskId header (X-DEVOPS-CI-TASK-ID or X-DEVOPS-TASK-ID)"
        )
    }

    private fun clampLeaseSec(leaseSec: Int): Int =
        leaseSec.coerceIn(AiInteractConstants.MIN_LEASE_SEC, AiInteractConstants.MAX_LEASE_SEC)

    private fun serializeApprovers(approvers: List<String>): String? {
        val cleaned = approvers.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        return if (cleaned.isEmpty()) null else JsonUtil.toJson(cleaned, formatted = false)
    }

    private fun parseApprovers(approversJson: String?): List<String> {
        if (approversJson.isNullOrBlank()) return emptyList()
        return runCatching {
            JsonUtil.to<List<String>>(approversJson)
        }.getOrDefault(emptyList())
    }

    private fun normalizeNotifyChannels(channels: List<String>): String {
        val cleaned = channels.map { it.trim().uppercase() }.filter { it.isNotBlank() }.distinct()
        return if (cleaned.isEmpty()) "WEWORK" else cleaned.joinToString(",")
    }

    private fun parseSessionStatus(raw: String): AiInteractSessionStatus =
        runCatching { AiInteractSessionStatus.valueOf(raw) }.getOrDefault(AiInteractSessionStatus.FAILED)

    private fun toEpochMs(time: LocalDateTime): Long =
        time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    companion object {
        private val logger = LoggerFactory.getLogger(AiInteractService::class.java)
        private const val PERMISSION_CACHE_TTL_SEC = 30L
        private const val PERMISSION_CACHE_MAX_SIZE = 10_000L
        private const val GOVERNANCE_RPC_MAX_ATTEMPTS = 2
    }
}
