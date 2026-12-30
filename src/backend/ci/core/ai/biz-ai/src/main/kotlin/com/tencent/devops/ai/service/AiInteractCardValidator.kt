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
import com.tencent.devops.ai.constant.AiInteractCardType
import com.tencent.devops.ai.constant.AiInteractConfirmDecision
import com.tencent.devops.ai.constant.AiInteractConstants
import com.tencent.devops.ai.constant.AiInteractRiskLevel
import com.tencent.devops.ai.pojo.AiInteractCardSpec
import com.tencent.devops.common.api.exception.ErrorCodeException
import org.springframework.stereotype.Component

/**
 * 卡片 Schema 校验归一化与审批答复强校验器。
 *
 * - 强制 PLAN_REVIEW 的 highRisk 项默认不勾选
 * - 拒绝 raw HTML / script 注入
 * - 强制高危 CONFIRM 卡仅接受 PLATFORM_CARD 通道的显式 APPROVE / REJECT
 */
@Component
class AiInteractCardValidator {

    fun validateAndNormalizeCards(cards: List<AiInteractCardSpec>): List<AiInteractCardSpec> {
        if (cards.isEmpty() || cards.size > AiInteractConstants.MAX_CARDS_PER_ROUND) {
            throw invalidSchema("Cards size must be between 1 and ${AiInteractConstants.MAX_CARDS_PER_ROUND}")
        }
        val seenIds = mutableSetOf<String>()
        return cards.map { card ->
            val cardId = card.cardId.trim()
            if (cardId.isBlank() || cardId.length > 64) {
                throw invalidSchema("cardId must be non-blank and <= 64 chars")
            }
            if (!seenIds.add(cardId)) {
                throw invalidSchema("Duplicate cardId in same round: $cardId")
            }
            val title = card.title.trim()
            if (title.isBlank() || title.length > 255) {
                throw invalidSchema("title must be non-blank and <= 255 chars: $cardId")
            }
            rejectDangerousHtml(title, "title")
            card.description?.let { rejectDangerousHtml(it, "description") }
            val reasoning = card.reasoning?.trim()?.takeIf { it.isNotBlank() }
                ?.also { rejectDangerousHtml(it, "reasoning") }
            val hasAttachments = !card.attachments.isNullOrEmpty()

            val normalizedSchema = when (card.cardType) {
                AiInteractCardType.SINGLE_CHOICE -> normalizeSingleChoiceSchema(card.schema)
                AiInteractCardType.CONFIRM -> normalizeConfirmSchema(card.schema, card.riskLevel)
                AiInteractCardType.FREE_TEXT -> normalizeFreeTextSchema(card.schema)
                AiInteractCardType.PLAN_REVIEW -> normalizePlanReviewSchema(card.schema, hasAttachments)
            }
            card.copy(cardId = cardId, title = title, reasoning = reasoning, schema = normalizedSchema)
        }
    }

    fun validateAnswer(
        cardType: AiInteractCardType,
        riskLevel: AiInteractRiskLevel,
        schema: Map<String, Any?>,
        answer: Map<String, Any?>,
        channel: String
    ): Map<String, Any?> {
        // 高危卡片一律强制走平台原生卡片通道，禁止外部 iframe/聊天文本通道直通
        if (riskLevel == AiInteractRiskLevel.HIGH &&
            channel != AiInteractConstants.CHANNEL_PLATFORM_CARD
        ) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_HIGH_RISK_APPROVAL_REQUIRED,
                defaultMessage = "High risk card must be submitted via platform native card"
            )
        }
        return when (cardType) {
            AiInteractCardType.SINGLE_CHOICE -> validateSingleChoiceAnswer(schema, answer)
            AiInteractCardType.CONFIRM -> validateConfirmAnswer(riskLevel, schema, answer)
            AiInteractCardType.FREE_TEXT -> validateFreeTextAnswer(schema, answer)
            AiInteractCardType.PLAN_REVIEW -> validatePlanReviewAnswer(schema, answer)
        }
    }

    fun normalizeSummaryMetrics(
        metrics: List<com.tencent.devops.ai.pojo.AiInteractSummaryMetric>?
    ): List<com.tencent.devops.ai.pojo.AiInteractSummaryMetric> {
        if (metrics.isNullOrEmpty()) return emptyList()
        if (metrics.size > AiInteractConstants.MAX_SUMMARY_METRICS) {
            throw invalidSchema("summaryMetrics cannot exceed ${AiInteractConstants.MAX_SUMMARY_METRICS} items")
        }
        return metrics.map { metric ->
            val label = metric.label.trim()
            val value = metric.value.trim()
            if (label.isBlank() || label.length > 64 || value.isBlank() || value.length > 64) {
                throw invalidSchema("summaryMetric label and value must be non-blank (<= 64 chars)")
            }
            rejectDangerousHtml(label, "summaryMetric.label")
            rejectDangerousHtml(value, "summaryMetric.value")
            val tone = metric.tone?.trim()?.lowercase()?.takeIf {
                it in setOf("default", "success", "warning", "danger")
            }
            metric.copy(label = label, value = value, tone = tone)
        }
    }

    private fun normalizeSingleChoiceSchema(schema: Map<String, Any?>): Map<String, Any?> {
        val rawOptions = schema["options"] as? List<*>
            ?: throw invalidSchema("SINGLE_CHOICE requires non-empty options")
        if (rawOptions.isEmpty()) {
            throw invalidSchema("SINGLE_CHOICE options cannot be empty")
        }
        val optionIds = mutableSetOf<String>()
        val normalizedOptions = rawOptions.map { item ->
            val map = item as? Map<*, *>
                ?: throw invalidSchema("SINGLE_CHOICE option must be an object")
            val id = (map["id"] as? String)?.trim().orEmpty()
            val label = (map["label"] as? String)?.trim().orEmpty()
            if (id.isBlank() || label.isBlank()) {
                throw invalidSchema("SINGLE_CHOICE option requires non-blank id and label")
            }
            if (!optionIds.add(id)) {
                throw invalidSchema("Duplicate option id in SINGLE_CHOICE: $id")
            }
            val desc = (map["desc"] as? String)?.also { rejectDangerousHtml(it, "option.desc") }
            val recommended = map["recommended"] as? Boolean ?: false
            linkedMapOf<String, Any?>(
                "id" to id,
                "label" to label,
                "desc" to desc,
                "recommended" to recommended
            )
        }
        val allowCustomNote = schema["allowCustomNote"] as? Boolean ?: false
        return linkedMapOf(
            "options" to normalizedOptions,
            "allowCustomNote" to allowCustomNote
        )
    }

    private fun normalizeConfirmSchema(
        schema: Map<String, Any?>,
        riskLevel: AiInteractRiskLevel
    ): Map<String, Any?> {
        val confirmLabel = (schema["confirmLabel"] as? String)?.trim()
            ?.takeIf { it.isNotBlank() } ?: "确认执行"
        val rejectLabel = (schema["rejectLabel"] as? String)?.trim()
            ?.takeIf { it.isNotBlank() } ?: "拒绝"
        val requireReasonOnReject = schema["requireReasonOnReject"] as? Boolean ?: false
        // 高危卡强制关闭 REVISE，只允许显式 APPROVE / REJECT
        val allowRevise = if (riskLevel == AiInteractRiskLevel.HIGH) {
            false
        } else {
            schema["allowRevise"] as? Boolean ?: true
        }
        val impactSummary = (schema["impactSummary"] as? String)
            ?.also { rejectDangerousHtml(it, "impactSummary") }
        return linkedMapOf(
            "confirmLabel" to confirmLabel,
            "rejectLabel" to rejectLabel,
            "requireReasonOnReject" to requireReasonOnReject,
            "allowRevise" to allowRevise,
            "impactSummary" to impactSummary
        )
    }

    private fun normalizeFreeTextSchema(schema: Map<String, Any?>): Map<String, Any?> {
        val placeholder = (schema["placeholder"] as? String) ?: ""
        val required = schema["required"] as? Boolean ?: true
        val maxLength = ((schema["maxLength"] as? Number)?.toInt() ?: 4000)
            .coerceIn(1, 20000)
        val sensitive = schema["sensitive"] as? Boolean ?: false
        val allowFinish = schema["allowFinish"] as? Boolean ?: false
        return linkedMapOf(
            "placeholder" to placeholder,
            "required" to required,
            "maxLength" to maxLength,
            "sensitive" to sensitive,
            "allowFinish" to allowFinish
        )
    }

    private fun normalizePlanReviewSchema(
        schema: Map<String, Any?>,
        hasAttachments: Boolean = false
    ): Map<String, Any?> {
        val rawItems = schema["items"] as? List<*>
        if (rawItems.isNullOrEmpty()) {
            if (!hasAttachments) {
                throw invalidSchema("PLAN_REVIEW requires non-empty items or attachments")
            }
            val confirmTitle = (schema["confirmLabel"] as? String)?.trim()
                ?.takeIf { it.isNotBlank() } ?: AiInteractConstants.DEFAULT_PLAN_CONFIRM_TITLE
            return linkedMapOf(
                "singleDocConfirm" to true,
                "items" to listOf(
                    linkedMapOf<String, Any?>(
                        "id" to AiInteractConstants.DEFAULT_PLAN_CONFIRM_ITEM_ID,
                        "title" to confirmTitle,
                        "detail" to null,
                        "highRisk" to false,
                        "defaultChecked" to false
                    )
                )
            )
        }
        val itemIds = mutableSetOf<String>()
        val normalizedItems = rawItems.map { item ->
            val map = item as? Map<*, *>
                ?: throw invalidSchema("PLAN_REVIEW item must be an object")
            val id = (map["id"] as? String)?.trim().orEmpty()
            val title = (map["title"] as? String)?.trim().orEmpty()
            if (id.isBlank() || title.isBlank()) {
                throw invalidSchema("PLAN_REVIEW item requires non-blank id and title")
            }
            if (!itemIds.add(id)) {
                throw invalidSchema("Duplicate item id in PLAN_REVIEW: $id")
            }
            val detail = (map["detail"] as? String)?.also { rejectDangerousHtml(it, "item.detail") }
            val highRisk = map["highRisk"] as? Boolean ?: false
            // 核心安全约束：高风险变更项服务端强制默认不勾选
            val defaultChecked = if (highRisk) {
                false
            } else {
                map["defaultChecked"] as? Boolean ?: true
            }
            linkedMapOf<String, Any?>(
                "id" to id,
                "title" to title,
                "detail" to detail,
                "highRisk" to highRisk,
                "defaultChecked" to defaultChecked
            )
        }
        return linkedMapOf("items" to normalizedItems)
    }

    private fun validateSingleChoiceAnswer(
        schema: Map<String, Any?>,
        answer: Map<String, Any?>
    ): Map<String, Any?> {
        val selectedId = (answer["selectedId"] as? String)?.trim().orEmpty()
        val customNote = (answer["customNote"] as? String)?.trim()
        val allowCustomNote = schema["allowCustomNote"] as? Boolean ?: false
        if (selectedId.isBlank()) {
            // 对齐 Figma：若选项均不合适且允许补充说明，支持不选选项仅填说明让 AI 重新分析
            if (allowCustomNote && !customNote.isNullOrBlank()) {
                return linkedMapOf<String, Any?>(
                    "selectedId" to "",
                    "customNote" to customNote
                )
            }
            throw invalidAnswer("SINGLE_CHOICE answer requires non-blank selectedId")
        }
        val validIds = extractIds(schema["options"])
        if (selectedId !in validIds) {
            throw invalidAnswer("selectedId '$selectedId' is not in options")
        }
        if (!customNote.isNullOrBlank() && !allowCustomNote) {
            throw invalidAnswer("customNote is not allowed for this SINGLE_CHOICE card")
        }
        return linkedMapOf<String, Any?>("selectedId" to selectedId).apply {
            if (!customNote.isNullOrBlank()) {
                put("customNote", customNote)
            }
        }
    }

    private fun validateConfirmAnswer(
        riskLevel: AiInteractRiskLevel,
        schema: Map<String, Any?>,
        answer: Map<String, Any?>
    ): Map<String, Any?> {
        val rawDecision = (answer["decision"] as? String)?.trim()?.uppercase().orEmpty()
        val decision = runCatching { AiInteractConfirmDecision.valueOf(rawDecision) }.getOrNull()
            ?: throw invalidAnswer("CONFIRM answer requires decision in APPROVE/REJECT/REVISE")
        val note = (answer["note"] as? String)?.trim()

        if (riskLevel == AiInteractRiskLevel.HIGH &&
            decision == AiInteractConfirmDecision.REVISE
        ) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_HIGH_RISK_APPROVAL_REQUIRED,
                defaultMessage = "High risk CONFIRM card only accepts explicit APPROVE or REJECT"
            )
        }
        if (decision == AiInteractConfirmDecision.REVISE) {
            val allowRevise = schema["allowRevise"] as? Boolean ?: true
            if (!allowRevise) {
                throw invalidAnswer("REVISE is disabled for this CONFIRM card")
            }
            if (note.isNullOrBlank()) {
                throw invalidAnswer("REVISE requires non-blank note")
            }
        }
        val requireReasonOnReject = schema["requireReasonOnReject"] as? Boolean ?: false
        if (decision == AiInteractConfirmDecision.REJECT &&
            requireReasonOnReject &&
            note.isNullOrBlank()
        ) {
            throw invalidAnswer("REJECT requires non-blank note")
        }
        return linkedMapOf<String, Any?>("decision" to decision.name).apply {
            if (!note.isNullOrBlank()) {
                put("note", note)
            }
        }
    }

    private fun validateFreeTextAnswer(
        schema: Map<String, Any?>,
        answer: Map<String, Any?>
    ): Map<String, Any?> {
        val text = (answer["text"] as? String) ?: ""
        val rawAction = (answer["action"] as? String)?.trim()?.uppercase().orEmpty()
        val allowFinish = schema["allowFinish"] as? Boolean ?: false
        if (rawAction.isNotEmpty() && rawAction != "REPLY" && rawAction != "FINISH") {
            throw invalidAnswer("FREE_TEXT action must be REPLY or FINISH")
        }
        if (rawAction == "FINISH" && !allowFinish) {
            throw invalidAnswer("FINISH action is not enabled for this FREE_TEXT card")
        }
        val required = schema["required"] as? Boolean ?: true
        val maxLength = (schema["maxLength"] as? Number)?.toInt() ?: 4000
        if (rawAction != "FINISH" && required && text.isBlank()) {
            throw invalidAnswer("FREE_TEXT answer requires non-blank text")
        }
        if (text.length > maxLength) {
            throw invalidAnswer("FREE_TEXT text length exceeds maxLength=$maxLength")
        }
        return linkedMapOf<String, Any?>("text" to text).apply {
            if (rawAction.isNotEmpty()) {
                put("action", rawAction)
            }
        }
    }

    private fun validatePlanReviewAnswer(
        schema: Map<String, Any?>,
        answer: Map<String, Any?>
    ): Map<String, Any?> {
        val rawChecked = answer["checkedIds"] as? List<*>
            ?: throw invalidAnswer("PLAN_REVIEW answer requires checkedIds array")
        val validIds = extractIds(schema["items"])
        val checkedIds = rawChecked.map {
            val id = (it as? String)?.trim().orEmpty()
            if (id !in validIds) {
                throw invalidAnswer("checkedId '$id' is not in PLAN_REVIEW items")
            }
            id
        }.distinct()
        val note = (answer["note"] as? String)?.trim()
        val singleDocConfirm = schema["singleDocConfirm"] as? Boolean ?: false
        if (singleDocConfirm && checkedIds.isEmpty() && note.isNullOrBlank()) {
            throw invalidAnswer("Single-document PLAN_REVIEW requires confirmation checkbox or non-blank note")
        }
        return linkedMapOf<String, Any?>("checkedIds" to checkedIds).apply {
            if (singleDocConfirm) {
                put("approved", checkedIds.contains(AiInteractConstants.DEFAULT_PLAN_CONFIRM_ITEM_ID))
            }
            if (!note.isNullOrBlank()) {
                put("note", note)
            }
        }
    }

    private fun extractIds(rawList: Any?): Set<String> {
        val list = rawList as? List<*> ?: return emptySet()
        return list.mapNotNull { item ->
            ((item as? Map<*, *>)?.get("id") as? String)?.trim()?.takeIf { it.isNotBlank() }
        }.toSet()
    }

    private fun rejectDangerousHtml(text: String, field: String) {
        if (DANGEROUS_HTML_REGEX.containsMatchIn(text)) {
            throw invalidSchema("Raw HTML/script tag is not allowed in $field")
        }
    }

    private fun invalidSchema(message: String) = ErrorCodeException(
        errorCode = AiMessageCode.INTERACT_CARD_SCHEMA_INVALID,
        params = arrayOf(message),
        defaultMessage = message
    )

    private fun invalidAnswer(message: String) = ErrorCodeException(
        errorCode = AiMessageCode.INTERACT_CARD_ANSWER_INVALID,
        params = arrayOf(message),
        defaultMessage = message
    )

    companion object {
        private val DANGEROUS_HTML_REGEX = Regex(
            pattern = "<\\s*(script|iframe|object|embed|svg|form)\\b|javascript:",
            option = RegexOption.IGNORE_CASE
        )
    }
}
