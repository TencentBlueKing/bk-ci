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

package com.tencent.devops.ai.interact.service

import com.tencent.devops.ai.constant.AiMessageCode
import com.tencent.devops.ai.interact.constant.AiInteractAgentMode
import com.tencent.devops.ai.interact.constant.AiInteractCardStatus
import com.tencent.devops.ai.interact.constant.AiInteractCardType
import com.tencent.devops.ai.interact.constant.AiInteractConstants
import com.tencent.devops.ai.interact.constant.AiInteractDirection
import com.tencent.devops.ai.interact.constant.AiInteractEventType
import com.tencent.devops.ai.interact.constant.AiInteractPresentationMode
import com.tencent.devops.ai.interact.constant.AiInteractRiskLevel
import com.tencent.devops.ai.interact.constant.AiInteractSessionStatus
import com.tencent.devops.ai.interact.dao.AiInteractCardDao
import com.tencent.devops.ai.interact.dao.AiInteractEventDao
import com.tencent.devops.ai.interact.dao.AiInteractSessionDao
import com.tencent.devops.ai.interact.pojo.AiInteractBuildPendingVO
import com.tencent.devops.ai.interact.pojo.AiInteractCardSubmitReq
import com.tencent.devops.ai.interact.pojo.AiInteractCardSubmitResp
import com.tencent.devops.ai.interact.pojo.AiInteractCardVO
import com.tencent.devops.ai.interact.pojo.AiInteractEventReportReq
import com.tencent.devops.ai.interact.pojo.AiInteractEventReportResp
import com.tencent.devops.ai.interact.pojo.AiInteractEventVO
import com.tencent.devops.ai.interact.pojo.AiInteractHeartbeatResp
import com.tencent.devops.ai.interact.pojo.AiInteractPendingStepVO
import com.tencent.devops.ai.interact.pojo.AiInteractRemoteTokenResp
import com.tencent.devops.ai.interact.pojo.AiInteractSessionDetailVO
import com.tencent.devops.ai.interact.pojo.AiInteractSessionRegisterReq
import com.tencent.devops.ai.interact.pojo.AiInteractSessionRegisterResp
import com.tencent.devops.ai.interact.pojo.AiInteractSteerReq
import com.tencent.devops.ai.interact.pojo.AiInteractStopReq
import com.tencent.devops.auth.api.service.ServiceProjectAuthResource
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.service.config.CommonConfig
import com.tencent.devops.common.service.utils.HomeHostUtil
import com.tencent.devops.model.ai.tables.records.TAiInteractCardRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractEventRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractSessionRecord
import org.glassfish.jersey.server.ChunkedOutput
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Base64
import java.util.UUID

/**
 * 交互式 AI 插件通道核心服务（bkci-interact.v1）。
 *
 * 独立落在 ai 模块（devops_ci_ai 库），不修改 process 引擎状态与超时链路。
 */
@Service
@Suppress("TooManyFunctions")
class AiInteractService @Autowired constructor(
    private val dslContext: DSLContext,
    private val sessionDao: AiInteractSessionDao,
    private val cardDao: AiInteractCardDao,
    private val eventDao: AiInteractEventDao,
    private val cardValidator: AiInteractCardValidator,
    private val streamHub: AiInteractStreamHub,
    private val redisOperation: RedisOperation,
    private val client: Client,
    private val commonConfig: CommonConfig?
) {

    @Value("\${ai.interact.decision-url-template:}")
    private var decisionUrlTemplate: String = ""

    private val secureRandom = SecureRandom()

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
            req = req,
            tokenHash = null
        )
    }

    fun issueRemoteToken(
        projectId: String,
        buildId: String,
        vmSeqId: String?,
        ciTaskId: String?,
        nodeTaskId: String?,
        executeCount: Int?,
        req: AiInteractSessionRegisterReq
    ): AiInteractRemoteTokenResp {
        val taskId = resolveTaskId(ciTaskId, nodeTaskId)
        val execCount = (executeCount ?: 1).coerceAtLeast(1)
        val rawToken = generateRandomToken()
        val tokenHash = sha256Hex(rawToken)
        val regResp = registerOrResumeSession(
            projectId = projectId,
            buildId = buildId,
            vmSeqId = vmSeqId.orEmpty(),
            taskId = taskId,
            executeCount = execCount,
            agentMode = AiInteractAgentMode.REMOTE,
            req = req,
            tokenHash = tokenHash
        )
        val ttlSec = req.waitTimeoutSec
            .coerceIn(AiInteractConstants.MIN_WAIT_TIMEOUT_SEC, AiInteractConstants.MAX_WAIT_TIMEOUT_SEC)
            .toLong()
        redisOperation.set(
            key = remoteTokenKey(tokenHash),
            value = regResp.sessionId,
            expiredInSecond = ttlSec
        )
        return AiInteractRemoteTokenResp(
            sessionToken = rawToken,
            expiresAtEpochMs = System.currentTimeMillis() + ttlSec * 1000L
        )
    }

    fun verifyRemoteToken(
        authorization: String,
        expectedSessionId: String? = null
    ): TAiInteractSessionRecord {
        val rawToken = authorization.trim()
            .takeIf { it.startsWith(AiInteractConstants.BEARER_PREFIX, ignoreCase = true) }
            ?.substring(AiInteractConstants.BEARER_PREFIX.length)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: throw invalidToken("Missing Bearer sessionToken")
        val tokenHash = sha256Hex(rawToken)
        val sessionId = redisOperation.get(remoteTokenKey(tokenHash))
            ?: throw invalidToken("sessionToken expired or revoked")
        if (expectedSessionId != null && expectedSessionId != sessionId) {
            throw invalidToken("sessionToken does not match sessionId")
        }
        val session = sessionDao.getById(dslContext, sessionId)
            ?: throw invalidToken("Session not found for token")
        if (session.tokenHash != tokenHash) {
            throw invalidToken("sessionToken has been revoked")
        }
        val status = parseSessionStatus(session.status)
        if (status.isTerminal()) {
            revokeRemoteToken(session)
            throw invalidToken("Session already ended")
        }
        return session
    }

    fun registerRemoteSession(
        authorization: String,
        req: AiInteractSessionRegisterReq
    ): AiInteractSessionRegisterResp {
        val session = verifyRemoteToken(authorization)
        val leaseSec = clampLeaseSec(req.leaseSec)
        val leaseExpiresAt = LocalDateTime.now().plusSeconds(leaseSec.toLong())
        val approversJson = serializeApprovers(req.approvers)
        val notifyChannels = normalizeNotifyChannels(req.notifyChannels)
        sessionDao.updateMetadataOnResume(
            dslContext = dslContext,
            sessionId = session.sessionId,
            presentationMode = req.mode.name,
            embedUrl = req.embedUrl,
            leaseSec = leaseSec,
            leaseExpiresAt = leaseExpiresAt,
            approversJson = approversJson,
            notifyChannels = notifyChannels,
            tokenHash = session.tokenHash
        )
        return AiInteractSessionRegisterResp(
            sessionId = session.sessionId,
            protocolVersion = AiInteractConstants.PROTOCOL_VERSION,
            leaseSec = leaseSec,
            decisionUrl = buildDecisionUrl(
                projectId = session.projectId,
                pipelineId = session.pipelineId,
                buildId = session.buildId,
                taskId = session.taskId,
                executeCount = session.executeCount,
                sessionId = session.sessionId
            ),
            resumed = true
        )
    }

    fun heartbeat(
        sessionId: String,
        expectedBuildId: String
    ): AiInteractHeartbeatResp {
        val session = requireOwnedSession(sessionId, expectedBuildId)
        val status = parseSessionStatus(session.status)
        if (status.isTerminal()) {
            throw ErrorCodeException(
                statusCode = 409,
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
        req: AiInteractEventReportReq
    ): AiInteractEventReportResp {
        val session = requireOwnedSession(sessionId, expectedBuildId)
        val currentStatus = parseSessionStatus(session.status)
        if (currentStatus.isTerminal()) {
            throw ErrorCodeException(
                statusCode = 409,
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
                statusCode = 400,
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
                statusCode = 409,
                errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                defaultMessage = "Session already ended: ${session.status}"
            )
        }
        val card = cardDao.getBySessionAndCardKey(dslContext, sessionId, cardKey)
            ?: throw ErrorCodeException(
                statusCode = 404,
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
            val resolvedSeq = nextSeq(tx, sessionId)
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
                    val roundSeq = nextSeq(tx, sessionId)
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
                statusCode = 400,
                errorCode = AiMessageCode.INTERACT_CARD_ANSWER_INVALID,
                defaultMessage = "Steer message cannot be blank"
            )
        }
        val session = requireSession(sessionId)
        checkUserCanOperate(userId, session)
        val status = parseSessionStatus(session.status)
        if (status.isTerminal()) {
            throw ErrorCodeException(
                statusCode = 409,
                errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                defaultMessage = "Cannot steer terminal session: ${session.status}"
            )
        }
        val seq = nextSeq(dslContext, sessionId)
        val payload = linkedMapOf<String, Any?>(
            "message" to message,
            "operator" to userId
        )
        eventDao.append(
            dslContext = dslContext,
            sessionId = sessionId,
            seq = seq,
            direction = AiInteractDirection.DOWN,
            eventType = AiInteractEventType.STEER,
            payloadJson = JsonUtil.toJson(payload, formatted = false),
            operator = userId
        )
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
        val projectId = waitingSessions.first().projectId
        checkProjectMember(userId, projectId)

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
        checkProjectMember(userId, session.projectId)
        return toSessionDetailVO(userId, session)
    }

    fun getSession(
        userId: String,
        sessionId: String
    ): AiInteractSessionDetailVO {
        val session = requireSession(sessionId)
        checkProjectMember(userId, session.projectId)
        return toSessionDetailVO(userId, session)
    }

    fun openAgentStream(
        sessionId: String,
        expectedBuildId: String,
        lastEventId: String?
    ): ChunkedOutput<String> {
        requireOwnedSession(sessionId, expectedBuildId)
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
                statusCode = 404,
                errorCode = AiMessageCode.INTERACT_SESSION_NOT_FOUND,
                defaultMessage = "Interact session not found for buildId=$buildId, taskId=$taskId"
            )
        checkProjectMember(userId, session.projectId)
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
        operator: String? = null
    ): Boolean {
        var terminated = false
        var eventSeq = 0L
        dslContext.transaction { configuration ->
            val tx = DSL.using(configuration)
            val updated = sessionDao.updateStatus(
                dslContext = tx,
                sessionId = session.sessionId,
                targetStatus = targetStatus,
                expectedStatuses = listOf(
                    AiInteractSessionStatus.RUNNING.name,
                    AiInteractSessionStatus.WAITING.name
                ),
                summary = reason,
                clearToken = true
            )
            if (updated > 0) {
                terminated = true
                cardDao.invalidatePendingBySession(tx, session.sessionId, cardStatus)
                eventSeq = nextSeq(tx, session.sessionId)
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
            revokeRemoteToken(session)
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
        req: AiInteractSessionRegisterReq,
        tokenHash: String?
    ): AiInteractSessionRegisterResp {
        val leaseSec = clampLeaseSec(req.leaseSec)
        val maxRounds = req.maxRounds.coerceIn(1, AiInteractConstants.MAX_ALLOWED_ROUNDS)
        val waitTimeoutSec = req.waitTimeoutSec.coerceIn(
            AiInteractConstants.MIN_WAIT_TIMEOUT_SEC,
            AiInteractConstants.MAX_WAIT_TIMEOUT_SEC
        )
        val leaseExpiresAt = LocalDateTime.now().plusSeconds(leaseSec.toLong())
        val approversJson = serializeApprovers(req.approvers)
        val notifyChannels = normalizeNotifyChannels(req.notifyChannels)

        val existing = sessionDao.getByBuildTaskExec(dslContext, buildId, taskId, executeCount)
        if (existing != null) {
            val status = parseSessionStatus(existing.status)
            if (status.isTerminal()) {
                throw ErrorCodeException(
                    statusCode = 409,
                    errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                    defaultMessage = "Session already finished for executeCount=$executeCount"
                )
            }
            if (tokenHash != null && existing.tokenHash != null && existing.tokenHash != tokenHash) {
                redisOperation.delete(remoteTokenKey(existing.tokenHash))
            }
            sessionDao.updateMetadataOnResume(
                dslContext = dslContext,
                sessionId = existing.sessionId,
                presentationMode = req.mode.name,
                embedUrl = req.embedUrl,
                leaseSec = leaseSec,
                leaseExpiresAt = leaseExpiresAt,
                approversJson = approversJson,
                notifyChannels = notifyChannels,
                tokenHash = tokenHash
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
                resumed = true
            )
        }

        val sessionId = "ais-${UUID.randomUUID().toString().replace("-", "").take(24)}"
        val pipelineId = req.pipelineId.orEmpty()
        sessionDao.create(
            dslContext = dslContext,
            sessionId = sessionId,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            vmSeqId = vmSeqId,
            taskId = taskId,
            taskName = req.taskName?.trim().orEmpty(),
            executeCount = executeCount,
            agentMode = agentMode.name,
            presentationMode = req.mode.name,
            embedUrl = req.embedUrl,
            maxRounds = maxRounds,
            waitTimeoutSec = waitTimeoutSec,
            leaseSec = leaseSec,
            leaseExpiresAt = leaseExpiresAt,
            approversJson = approversJson,
            notifyChannels = notifyChannels,
            tokenHash = tokenHash,
            creator = req.creator?.trim()?.takeIf { it.isNotBlank() } ?: "system"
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
            resumed = false
        )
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
        val seq = nextSeq(dslContext, session.sessionId)
        eventDao.append(
            dslContext = dslContext,
            sessionId = session.sessionId,
            seq = seq,
            direction = AiInteractDirection.UP,
            eventType = eventType,
            payloadJson = JsonUtil.toJson(payload, formatted = false)
        )
        streamHub.publishNotify(session.sessionId, seq)
        return AiInteractEventReportResp(
            seq = seq,
            sessionStatus = parseSessionStatus(session.status)
        )
    }

    private fun handleCardsEvent(
        session: TAiInteractSessionRecord,
        req: AiInteractEventReportReq
    ): AiInteractEventReportResp {
        val normalizedCards = cardValidator.validateAndNormalizeCards(req.cards.orEmpty())
        val nextRoundNo = session.currentRound + 1
        if (nextRoundNo > session.maxRounds) {
            throw ErrorCodeException(
                statusCode = 400,
                errorCode = AiMessageCode.INTERACT_MAX_ROUNDS_EXCEEDED,
                defaultMessage = "Max interactive rounds (${session.maxRounds}) exceeded"
            )
        }
        val existingPending = cardDao.countPendingBySession(dslContext, session.sessionId)
        if (existingPending > 0) {
            throw ErrorCodeException(
                statusCode = 409,
                errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                defaultMessage = "Previous round still has pending cards"
            )
        }
        val roundTimeoutSec = (req.timeoutSec ?: session.waitTimeoutSec)
            .coerceIn(AiInteractConstants.MIN_WAIT_TIMEOUT_SEC, session.waitTimeoutSec)
        val expireAt = LocalDateTime.now().plusSeconds(roundTimeoutSec.toLong())

        var seq = 0L
        dslContext.transaction { configuration ->
            val tx = DSL.using(configuration)
            normalizedCards.forEach { card ->
                val globalId = UUID.randomUUID().toString().replace("-", "")
                cardDao.create(
                    dslContext = tx,
                    id = globalId,
                    sessionId = session.sessionId,
                    cardKey = card.cardId,
                    roundNo = nextRoundNo,
                    cardType = card.cardType.name,
                    riskLevel = card.riskLevel.name,
                    title = card.title,
                    description = card.description,
                    schemaJson = JsonUtil.toJson(card.schema, formatted = false),
                    expireAt = expireAt
                )
            }
            sessionDao.updateStatus(
                dslContext = tx,
                sessionId = session.sessionId,
                targetStatus = AiInteractSessionStatus.WAITING,
                expectedStatuses = listOf(AiInteractSessionStatus.RUNNING.name)
            )
            seq = nextSeq(tx, session.sessionId)
            val payload = linkedMapOf<String, Any?>(
                "roundNo" to nextRoundNo,
                "expireAtEpochMs" to toEpochMs(expireAt),
                "cards" to normalizedCards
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
        return AiInteractEventReportResp(
            seq = seq,
            roundNo = nextRoundNo,
            sessionStatus = AiInteractSessionStatus.WAITING,
            expireAtEpochMs = toEpochMs(expireAt)
        )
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
        var seq = 0L
        dslContext.transaction { configuration ->
            val tx = DSL.using(configuration)
            sessionDao.updateStatus(
                dslContext = tx,
                sessionId = session.sessionId,
                targetStatus = targetStatus,
                summary = req.summary,
                clearToken = true
            )
            cardDao.invalidatePendingBySession(tx, session.sessionId, AiInteractCardStatus.CANCELED)
            seq = nextSeq(tx, session.sessionId)
            val payload = linkedMapOf<String, Any?>(
                "status" to targetStatus.name,
                "summary" to req.summary,
                "outputs" to req.outputs
            )
            eventDao.append(
                dslContext = tx,
                sessionId = session.sessionId,
                seq = seq,
                direction = AiInteractDirection.UP,
                eventType = AiInteractEventType.DONE,
                payloadJson = JsonUtil.toJson(payload, formatted = false)
            )
        }
        revokeRemoteToken(session)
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
                statusCode = 409,
                errorCode = AiMessageCode.INTERACT_CARD_ALREADY_RESOLVED,
                defaultMessage = "Card already resolved by ${latest.operator ?: "another user"}",
                params = arrayOf(latest.operator.orEmpty())
            )
            else -> ErrorCodeException(
                statusCode = 409,
                errorCode = AiMessageCode.INTERACT_CARD_EXPIRED,
                defaultMessage = "Card is no longer pending (status=${latest?.status})"
            )
        }
    }

    private fun nextSeq(tx: DSLContext, sessionId: String): Long {
        val redisKey = seqRedisKey(sessionId)
        val next = runCatching { redisOperation.increment(redisKey, 1L) }.getOrNull()
        if (next != null && next > 0L) {
            if (next == 1L) {
                val dbMax = eventDao.maxSeq(tx, sessionId)
                if (dbMax >= next) {
                    val synced = dbMax + 1L
                    runCatching {
                        redisOperation.set(redisKey, synced.toString(), SEQ_KEY_TTL_SEC)
                    }
                    return synced
                }
            }
            runCatching { redisOperation.expire(redisKey, SEQ_KEY_TTL_SEC) }
            return next
        }
        return eventDao.maxSeq(tx, sessionId) + 1L
    }

    private fun checkUserCanOperate(userId: String, session: TAiInteractSessionRecord) {
        checkProjectMember(userId, session.projectId)
        val approvers = parseApprovers(session.approversJson)
        if (approvers.isNotEmpty() && userId !in approvers) {
            throw ErrorCodeException(
                statusCode = 403,
                errorCode = AiMessageCode.INTERACT_NO_PERMISSION,
                defaultMessage = "User $userId is not in configured approvers"
            )
        }
    }

    private fun checkProjectMember(userId: String, projectId: String) {
        val isMember = try {
            client.get(ServiceProjectAuthResource::class)
                .isProjectMember(userId = userId, projectCode = projectId).data ?: false
        } catch (e: Exception) {
            logger.warn(
                "[AiInteract] Check project member failed: userId={}, projectId={}, error={}",
                userId, projectId, e.message
            )
            throw ErrorCodeException(
                statusCode = 503,
                errorCode = AiMessageCode.INTERACT_NO_PERMISSION,
                defaultMessage = "Permission service is temporarily unavailable"
            )
        }
        if (!isMember) {
            throw ErrorCodeException(
                statusCode = 403,
                errorCode = AiMessageCode.INTERACT_NO_PERMISSION,
                defaultMessage = "User $userId is not a member of project $projectId"
            )
        }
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
                statusCode = 404,
                errorCode = AiMessageCode.INTERACT_SESSION_NOT_FOUND,
                defaultMessage = "Interact session not found: $sessionId"
            )
    }

    private fun requireOwnedSession(
        sessionId: String,
        expectedBuildId: String
    ): TAiInteractSessionRecord {
        val session = requireSession(sessionId)
        if (session.buildId != expectedBuildId) {
            throw ErrorCodeException(
                statusCode = 403,
                errorCode = AiMessageCode.INTERACT_NO_PERMISSION,
                defaultMessage = "Session $sessionId does not belong to build $expectedBuildId"
            )
        }
        return session
    }

    private fun toSessionDetailVO(
        userId: String,
        session: TAiInteractSessionRecord
    ): AiInteractSessionDetailVO {
        val approvers = parseApprovers(session.approversJson)
        val canOperate = approvers.isEmpty() || userId in approvers
        val cards = cardDao.listBySession(dslContext, session.sessionId).map { toCardVO(it) }
        val events = eventDao.listBySession(dslContext, session.sessionId).map { toEventVO(it) }
        return AiInteractSessionDetailVO(
            sessionId = session.sessionId,
            projectId = session.projectId,
            pipelineId = session.pipelineId,
            buildId = session.buildId,
            vmSeqId = session.vmSeqId,
            taskId = session.taskId,
            taskName = session.taskName,
            executeCount = session.executeCount,
            agentMode = AiInteractAgentMode.valueOf(session.agentMode),
            presentationMode = AiInteractPresentationMode.valueOf(session.presentationMode),
            embedUrl = session.embedUrl,
            status = parseSessionStatus(session.status),
            currentRound = session.currentRound,
            maxRounds = session.maxRounds,
            waitTimeoutSec = session.waitTimeoutSec,
            leaseExpiresAtEpochMs = toEpochMs(session.leaseExpiresAt),
            approvers = approvers,
            canOperate = canOperate,
            summary = session.summary,
            decisionUrl = buildDecisionUrl(
                projectId = session.projectId,
                pipelineId = session.pipelineId,
                buildId = session.buildId,
                taskId = session.taskId,
                executeCount = session.executeCount,
                sessionId = session.sessionId
            ),
            cards = cards,
            events = events,
            createdTimeEpochMs = toEpochMs(session.createdTime),
            updatedTimeEpochMs = toEpochMs(session.updatedTime)
        )
    }

    private fun toCardVO(record: TAiInteractCardRecord): AiInteractCardVO {
        return AiInteractCardVO(
            id = record.id,
            cardId = record.cardKey,
            roundNo = record.roundNo,
            cardType = AiInteractCardType.valueOf(record.cardType),
            riskLevel = AiInteractRiskLevel.valueOf(record.riskLevel),
            title = record.title,
            description = record.description,
            schema = runCatching { JsonUtil.toMap(record.schemaJson) }.getOrDefault(emptyMap()),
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
        return ciTaskId?.trim()?.takeIf { it.isNotBlank() }
            ?: nodeTaskId?.trim()?.takeIf { it.isNotBlank() }
            ?: throw ErrorCodeException(
                statusCode = 400,
                errorCode = AiMessageCode.INTERACT_TASK_ID_REQUIRED,
                defaultMessage = "Missing taskId header (X-DEVOPS-CI-TASK-ID or X-DEVOPS-TASK-ID)"
            )
    }

    private fun revokeRemoteToken(session: TAiInteractSessionRecord) {
        session.tokenHash?.takeIf { it.isNotBlank() }?.let { hash ->
            runCatching { redisOperation.delete(remoteTokenKey(hash)) }
        }
    }

    private fun generateRandomToken(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun sha256Hex(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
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

    private fun invalidToken(message: String) = ErrorCodeException(
        statusCode = 401,
        errorCode = AiMessageCode.INTERACT_TOKEN_INVALID,
        defaultMessage = message
    )

    private fun remoteTokenKey(tokenHash: String) = "bkci:interact:token:$tokenHash"

    private fun seqRedisKey(sessionId: String) = "bkci:interact:seq:$sessionId"

    companion object {
        private val logger = LoggerFactory.getLogger(AiInteractService::class.java)
        private const val SEQ_KEY_TTL_SEC = 86400L * 7
    }
}
