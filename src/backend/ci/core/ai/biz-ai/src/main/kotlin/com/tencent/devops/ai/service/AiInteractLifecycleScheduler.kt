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

import com.tencent.devops.ai.constant.AiInteractCardStatus
import com.tencent.devops.ai.constant.AiInteractEventType
import com.tencent.devops.ai.constant.AiInteractSessionStatus
import com.tencent.devops.ai.dao.AiInteractCardDao
import com.tencent.devops.ai.dao.AiInteractSessionDao
import com.tencent.devops.common.redis.RedisLock
import com.tencent.devops.common.redis.RedisOperation
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime

/**
 * 交互会话生命周期定时巡检器：
 * 1. 单轮等待超时回收（推 timeout 给插件并作废未决卡）
 * 2. 心跳租约过期回收（Agent 崩溃/失联兜底，防止前端无限挂起）
 * 3. 四时点临期提醒水位推进（回调 [AiInteractNotifier] 扩展口子）
 */
@Component
class AiInteractLifecycleScheduler @Autowired constructor(
    private val dslContext: DSLContext,
    private val sessionDao: AiInteractSessionDao,
    private val cardDao: AiInteractCardDao,
    private val aiInteractService: AiInteractService,
    private val notifier: AiInteractNotifier,
    private val redisOperation: RedisOperation,
    private val attachmentService: AiInteractAttachmentService
) {

    @Scheduled(fixedDelayString = "\${ai.interact.lifecycle.scan-interval-ms:15000}")
    fun scanLifecycle() {
        val lock = RedisLock(redisOperation, SCAN_LOCK_KEY, SCAN_LOCK_TTL_SEC)
        if (!lock.tryLock()) {
            return
        }
        try {
            val now = LocalDateTime.now()
            scanExpiredCards(now)
            scanExpiredLeases(now)
            scanReminderStages(now)
            attachmentService.cleanupExpiredStaged(now)
        } catch (e: Exception) {
            logger.warn("[AiInteractLifecycle] Scan loop error: {}", e.message)
        } finally {
            lock.unlock()
        }
    }

    internal fun scanExpiredCards(now: LocalDateTime): Int {
        val expiredCards = cardDao.listExpiredPending(dslContext, now)
        if (expiredCards.isEmpty()) {
            return 0
        }
        var handledCount = 0
        val bySession = expiredCards.groupBy { it.sessionId }
        bySession.forEach { (sessionId, cards) ->
            val session = sessionDao.getById(dslContext, sessionId) ?: return@forEach
            val terminated = aiInteractService.terminateSession(
                session = session,
                targetStatus = AiInteractSessionStatus.FAILED,
                cardStatus = AiInteractCardStatus.EXPIRED,
                eventType = AiInteractEventType.TIMEOUT,
                reason = "Decision round wait timeout (${session.waitTimeoutSec}s)"
            )
            if (terminated) {
                handledCount++
                val roundNo = cards.first().roundNo
                val decisionUrl = aiInteractService.buildDecisionUrl(
                    projectId = session.projectId,
                    pipelineId = session.pipelineId,
                    buildId = session.buildId,
                    taskId = session.taskId,
                    executeCount = session.executeCount,
                    sessionId = session.sessionId
                )
                runCatching {
                    notifier.notify(
                        session = session,
                        roundNo = roundNo,
                        cards = cards,
                        stage = AiInteractNotifyStage.TIMEOUT_FAILED,
                        decisionUrl = decisionUrl
                    )
                }.onFailure {
                    logger.warn("[AiInteractLifecycle] Timeout notify failed: {}", it.message)
                }
            }
        }
        return handledCount
    }

    internal fun scanExpiredLeases(now: LocalDateTime): Int {
        val expiredSessions = sessionDao.listLeaseExpired(dslContext, now)
        if (expiredSessions.isEmpty()) {
            return 0
        }
        var handledCount = 0
        expiredSessions.forEach { session ->
            val terminated = aiInteractService.terminateSession(
                session = session,
                targetStatus = AiInteractSessionStatus.LEASE_EXPIRED,
                cardStatus = AiInteractCardStatus.EXPIRED,
                eventType = AiInteractEventType.LEASE_EXPIRED,
                reason = "Agent heartbeat lease expired (${session.leaseSec}s)",
                requireLeaseExpiredBefore = now
            )
            if (terminated) {
                handledCount++
            }
        }
        return handledCount
    }

    internal fun scanReminderStages(now: LocalDateTime): Int {
        val pendingCards = cardDao.listPendingForNotify(dslContext)
        if (pendingCards.isEmpty()) {
            return 0
        }
        var notifiedCount = 0
        val bySessionRound = pendingCards.groupBy { it.sessionId to it.roundNo }
        bySessionRound.forEach { (key, cards) ->
            val (sessionId, roundNo) = key
            val first = cards.first()
            if (!first.expireAt.isAfter(now)) {
                return@forEach
            }
            val totalSec = Duration.between(first.createdTime, first.expireAt).seconds
            if (totalSec <= 0L) {
                return@forEach
            }
            val remainingSec = Duration.between(now, first.expireAt).seconds.coerceAtLeast(0L)
            val remainingRatio = remainingSec.toDouble() / totalSec.toDouble()
            val currentStage = first.notifyStage
            val targetStage = when {
                currentStage < AiInteractNotifyStage.REMAINING_10_PCT.code &&
                    remainingRatio <= 0.10 -> AiInteractNotifyStage.REMAINING_10_PCT
                currentStage < AiInteractNotifyStage.REMAINING_30_PCT.code &&
                    remainingRatio <= 0.30 -> AiInteractNotifyStage.REMAINING_30_PCT
                currentStage < AiInteractNotifyStage.WAITING_ENTER.code ->
                    AiInteractNotifyStage.WAITING_ENTER
                else -> null
            } ?: return@forEach

            val advanced = cardDao.advanceNotifyStage(
                dslContext = dslContext,
                sessionId = sessionId,
                roundNo = roundNo,
                expectedStage = currentStage,
                targetStage = targetStage.code
            )
            if (advanced > 0) {
                val session = sessionDao.getById(dslContext, sessionId) ?: return@forEach
                val decisionUrl = aiInteractService.buildDecisionUrl(
                    projectId = session.projectId,
                    pipelineId = session.pipelineId,
                    buildId = session.buildId,
                    taskId = session.taskId,
                    executeCount = session.executeCount,
                    sessionId = session.sessionId
                )
                runCatching {
                    notifier.notify(
                        session = session,
                        roundNo = roundNo,
                        cards = cards,
                        stage = targetStage,
                        decisionUrl = decisionUrl
                    )
                    notifiedCount++
                }.onFailure {
                    logger.warn("[AiInteractLifecycle] Reminder notify failed: {}", it.message)
                }
            }
        }
        return notifiedCount
    }

    companion object {
        private val logger = LoggerFactory.getLogger(AiInteractLifecycleScheduler::class.java)
        private const val SCAN_LOCK_KEY = "bkci:interact:lifecycle:scan:lock"
        private const val SCAN_LOCK_TTL_SEC = 30L
    }
}
