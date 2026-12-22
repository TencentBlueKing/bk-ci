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

import com.fasterxml.jackson.core.type.TypeReference
import com.tencent.devops.ai.interact.constant.AiInteractRiskLevel
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.notify.enums.NotifyType
import com.tencent.devops.model.ai.tables.records.TAiInteractCardRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractSessionRecord
import com.tencent.devops.notify.api.service.ServiceNotifyMessageTemplateResource
import com.tencent.devops.notify.pojo.SendNotifyMessageTemplateRequest
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 通知阶段水位：
 * 1=进入 WAITING，2=剩余 30%，3=剩余 10%，4=超时终态。
 */
enum class AiInteractNotifyStage(val code: Int) {
    WAITING_ENTER(1),
    REMAINING_30_PCT(2),
    REMAINING_10_PCT(3),
    TIMEOUT_FAILED(4)
}

/**
 * 交互提醒通知接口。
 */
interface AiInteractNotifier {
    fun notify(
        session: TAiInteractSessionRecord,
        roundNo: Int,
        cards: List<TAiInteractCardRecord>,
        stage: AiInteractNotifyStage,
        decisionUrl: String
    )
}

/**
 * 基于蓝盾 notify 消息模板（ServiceNotifyMessageTemplateResource）实现的交互提醒通知器。
 *
 * 对应模板定义在 `support-files/i18n/notify/template_{zh_CN,en_US,ja_JP}.yaml`：
 * - [TEMPLATE_WAITING]  进入待决策
 * - [TEMPLATE_REMINDER] 剩余 30% / 10% 临期提醒
 * - [TEMPLATE_TIMEOUT]  等待超时终止
 *
 * 接收人优先取会话配置的 approvers，未配置时回退至触发人 creator（排除 system）。
 */
@Component
class BkciAiInteractNotifier @Autowired constructor(
    private val client: Client
) : AiInteractNotifier {

    override fun notify(
        session: TAiInteractSessionRecord,
        roundNo: Int,
        cards: List<TAiInteractCardRecord>,
        stage: AiInteractNotifyStage,
        decisionUrl: String
    ) {
        val receivers = resolveReceivers(session)
        if (receivers.isEmpty()) {
            logger.debug(
                "[AiInteractNotify] Skip sending due to empty receivers: sessionId={}, roundNo={}, stage={}",
                session.sessionId, roundNo, stage
            )
            return
        }
        val notifyTypes = resolveNotifyTypes(session.notifyChannels)
        if (notifyTypes.isEmpty()) {
            logger.debug(
                "[AiInteractNotify] Skip sending due to empty channels: sessionId={}, roundNo={}, stage={}",
                session.sessionId, roundNo, stage
            )
            return
        }

        val templateCode = resolveTemplateCode(stage)
        val taskName = session.taskName?.takeIf { it.isNotBlank() } ?: session.taskId
        val cardSummary = buildCardSummary(cards)
        val riskLevel = resolveHighestRiskLevel(cards)
        val remainingTime = formatRemainingTime(cards.firstOrNull()?.expireAt)
        val dataTime = LocalDateTime.now().format(DATE_TIME_FORMATTER)

        val titleParams = mutableMapOf(
            "taskName" to taskName,
            "roundNo" to roundNo.toString()
        )
        if (stage == AiInteractNotifyStage.REMAINING_30_PCT || stage == AiInteractNotifyStage.REMAINING_10_PCT) {
            titleParams["remainingTime"] = remainingTime
        }

        val bodyParams = mutableMapOf(
            "projectId" to session.projectId,
            "taskName" to taskName,
            "roundNo" to roundNo.toString(),
            "cardSummary" to cardSummary,
            "riskLevel" to riskLevel,
            "decisionUrl" to decisionUrl,
            "dataTime" to dataTime
        )
        if (stage == AiInteractNotifyStage.REMAINING_30_PCT || stage == AiInteractNotifyStage.REMAINING_10_PCT) {
            bodyParams["remainingTime"] = remainingTime
        }

        val request = SendNotifyMessageTemplateRequest(
            templateCode = templateCode,
            receivers = receivers,
            notifyType = notifyTypes,
            titleParams = titleParams,
            bodyParams = bodyParams
        )
        val result = client.get(ServiceNotifyMessageTemplateResource::class).sendNotifyMessageByTemplate(request)
        if (result.isNotOk() || result.data != true) {
            logger.warn(
                "[AiInteractNotify] Template send returned non-ok: sessionId={}, roundNo={}, stage={}, " +
                    "templateCode={}, status={}, message={}",
                session.sessionId, roundNo, stage, templateCode, result.status, result.message
            )
        } else {
            logger.info(
                "[AiInteractNotify] Sent template notify: sessionId={}, roundNo={}, stage={}, " +
                    "templateCode={}, notifyTypes={}, receivers={}",
                session.sessionId, roundNo, stage, templateCode, notifyTypes, receivers
            )
        }
    }

    private fun resolveTemplateCode(stage: AiInteractNotifyStage): String {
        return when (stage) {
            AiInteractNotifyStage.WAITING_ENTER -> TEMPLATE_WAITING
            AiInteractNotifyStage.REMAINING_30_PCT,
            AiInteractNotifyStage.REMAINING_10_PCT -> TEMPLATE_REMINDER
            AiInteractNotifyStage.TIMEOUT_FAILED -> TEMPLATE_TIMEOUT
        }
    }

    private fun resolveReceivers(session: TAiInteractSessionRecord): MutableSet<String> {
        val approvers = session.approversJson?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching {
                JsonUtil.to(raw, object : TypeReference<List<String>>() {})
            }.getOrNull()
        }.orEmpty()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toCollection(LinkedHashSet())
        if (approvers.isNotEmpty()) {
            return approvers
        }
        val creator = session.creator?.trim().orEmpty()
        return if (creator.isNotBlank() && !creator.equals("system", ignoreCase = true)) {
            linkedSetOf(creator)
        } else {
            linkedSetOf()
        }
    }

    private fun resolveNotifyTypes(rawChannels: String?): MutableSet<String> {
        val result = linkedSetOf<String>()
        rawChannels.orEmpty()
            .split(",")
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() }
            .forEach { channel ->
                when (channel) {
                    "WEWORK", "RTX" -> result.add(NotifyType.WEWORK.name)
                    "EMAIL" -> result.add(NotifyType.EMAIL.name)
                    "WECHAT" -> result.add(NotifyType.WECHAT.name)
                    "WEWORK_GROUP" -> result.add(NotifyType.WEWORK_GROUP.name)
                    else -> logger.debug("[AiInteractNotify] Ignore unsupported notify channel: {}", channel)
                }
            }
        return result
    }

    private fun buildCardSummary(cards: List<TAiInteractCardRecord>): String {
        val titles = cards.mapNotNull { it.title?.trim()?.takeIf { t -> t.isNotBlank() } }
        if (titles.isEmpty()) {
            return "-"
        }
        return if (titles.size <= MAX_SUMMARY_CARDS) {
            titles.joinToString(" / ")
        } else {
            "${titles.take(MAX_SUMMARY_CARDS).joinToString(" / ")} (+${titles.size - MAX_SUMMARY_CARDS})"
        }
    }

    private fun resolveHighestRiskLevel(cards: List<TAiInteractCardRecord>): String {
        val levels = cards.mapNotNull { it.riskLevel?.uppercase() }.toSet()
        return when {
            AiInteractRiskLevel.HIGH.name in levels -> AiInteractRiskLevel.HIGH.name
            AiInteractRiskLevel.MEDIUM.name in levels -> AiInteractRiskLevel.MEDIUM.name
            else -> AiInteractRiskLevel.LOW.name
        }
    }

    private fun formatRemainingTime(expireAt: LocalDateTime?): String {
        if (expireAt == null) return "0s"
        val sec = Duration.between(LocalDateTime.now(), expireAt).seconds.coerceAtLeast(0L)
        return when {
            sec >= SECONDS_PER_MINUTE -> "${(sec + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE}m"
            else -> "${sec}s"
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(BkciAiInteractNotifier::class.java)
        private val DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        private const val MAX_SUMMARY_CARDS = 3
        private const val SECONDS_PER_MINUTE = 60L

        const val TEMPLATE_WAITING = "AI_INTERACT_WAITING_NOTIFY_TEMPLATE"
        const val TEMPLATE_REMINDER = "AI_INTERACT_REMINDER_NOTIFY_TEMPLATE"
        const val TEMPLATE_TIMEOUT = "AI_INTERACT_TIMEOUT_NOTIFY_TEMPLATE"
    }
}
