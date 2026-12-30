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
import com.tencent.devops.ai.constant.AiInteractConstants
import com.tencent.devops.ai.constant.AiInteractRiskLevel
import com.tencent.devops.ai.pojo.AiInteractAttachmentRef
import com.tencent.devops.ai.pojo.AiInteractCardSpec
import com.tencent.devops.ai.pojo.AiInteractSummaryMetric
import com.tencent.devops.common.api.exception.ErrorCodeException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AiInteractCardValidatorTest {

    private val validator = AiInteractCardValidator()

    @Test
    fun `should force PLAN_REVIEW highRisk items defaultChecked to false`() {
        val cards = validator.validateAndNormalizeCards(
            listOf(
                AiInteractCardSpec(
                    cardId = "card-r1-1",
                    cardType = AiInteractCardType.PLAN_REVIEW,
                    riskLevel = AiInteractRiskLevel.MEDIUM,
                    title = "执行计划确认",
                    schema = mapOf(
                        "items" to listOf(
                            mapOf(
                                "id" to "i1",
                                "title" to "运行单测",
                                "highRisk" to false,
                                "defaultChecked" to true
                            ),
                            mapOf(
                                "id" to "i2",
                                "title" to "删表重建",
                                "highRisk" to true,
                                "defaultChecked" to true
                            )
                        )
                    )
                )
            )
        )

        @Suppress("UNCHECKED_CAST")
        val items = cards.first().schema["items"] as List<Map<String, Any?>>
        assertTrue(items[0]["defaultChecked"] as Boolean)
        assertFalse(items[1]["defaultChecked"] as Boolean)
    }

    @Test
    fun `should reject raw script tag`() {
        val xssEx = assertThrows(ErrorCodeException::class.java) {
            validator.validateAndNormalizeCards(
                listOf(
                    AiInteractCardSpec(
                        cardId = "card-xss",
                        cardType = AiInteractCardType.FREE_TEXT,
                        title = "标题 <script>alert(1)</script>",
                        schema = emptyMap()
                    )
                )
            )
        }
        assertEquals(AiMessageCode.INTERACT_CARD_SCHEMA_INVALID, xssEx.errorCode)
    }

    @Test
    fun `should block high risk CONFIRM via non-platform channel or REVISE and allow explicit APPROVE`() {
        val schema = mapOf("confirmLabel" to "确认发布", "rejectLabel" to "取消", "allowRevise" to false)

        val iframeEx = assertThrows(ErrorCodeException::class.java) {
            validator.validateAnswer(
                cardType = AiInteractCardType.CONFIRM,
                riskLevel = AiInteractRiskLevel.HIGH,
                schema = schema,
                answer = mapOf("decision" to "APPROVE"),
                channel = "EXTERNAL_CHANNEL"
            )
        }
        assertEquals(AiMessageCode.INTERACT_HIGH_RISK_APPROVAL_REQUIRED, iframeEx.errorCode)

        val reviseEx = assertThrows(ErrorCodeException::class.java) {
            validator.validateAnswer(
                cardType = AiInteractCardType.CONFIRM,
                riskLevel = AiInteractRiskLevel.HIGH,
                schema = schema,
                answer = mapOf("decision" to "REVISE", "note" to "换个方案"),
                channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
            )
        }
        assertEquals(AiMessageCode.INTERACT_HIGH_RISK_APPROVAL_REQUIRED, reviseEx.errorCode)

        val approved = validator.validateAnswer(
            cardType = AiInteractCardType.CONFIRM,
            riskLevel = AiInteractRiskLevel.HIGH,
            schema = schema,
            answer = mapOf("decision" to "approve"),
            channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
        )
        assertEquals("APPROVE", approved["decision"])
    }

    @Test
    fun `should allow non-high-risk CONFIRM REVISE with note and reject empty note`() {
        val schema = mapOf("allowRevise" to true, "requireReasonOnReject" to true)

        val ok = validator.validateAnswer(
            cardType = AiInteractCardType.CONFIRM,
            riskLevel = AiInteractRiskLevel.LOW,
            schema = schema,
            answer = mapOf("decision" to "REVISE", "note" to "请先补单测再执行"),
            channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
        )
        assertEquals("REVISE", ok["decision"])
        assertEquals("请先补单测再执行", ok["note"])

        val missingNote = assertThrows(ErrorCodeException::class.java) {
            validator.validateAnswer(
                cardType = AiInteractCardType.CONFIRM,
                riskLevel = AiInteractRiskLevel.LOW,
                schema = schema,
                answer = mapOf("decision" to "REVISE", "note" to "   "),
                channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
            )
        }
        assertEquals(AiMessageCode.INTERACT_CARD_ANSWER_INVALID, missingNote.errorCode)
    }

    @Test
    fun `should validate SINGLE_CHOICE and allow empty checkedIds in PLAN_REVIEW`() {
        val choiceSchema = mapOf(
            "options" to listOf(mapOf("id" to "opt-a", "label" to "A"), mapOf("id" to "opt-b", "label" to "B")),
            "allowCustomNote" to false
        )
        assertThrows(ErrorCodeException::class.java) {
            validator.validateAnswer(
                cardType = AiInteractCardType.SINGLE_CHOICE,
                riskLevel = AiInteractRiskLevel.LOW,
                schema = choiceSchema,
                answer = mapOf("selectedId" to "opt-unknown"),
                channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
            )
        }

        val planSchema = mapOf("items" to listOf(mapOf("id" to "step-1", "title" to "步骤1")))
        val emptyPlan = validator.validateAnswer(
            cardType = AiInteractCardType.PLAN_REVIEW,
            riskLevel = AiInteractRiskLevel.MEDIUM,
            schema = planSchema,
            answer = mapOf("checkedIds" to emptyList<String>(), "note" to "全部跳过"),
            channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
        )
        assertEquals(emptyList<String>(), emptyPlan["checkedIds"])
    }

    @Test
    fun `should support riskLevel NONE and allowFinish on FREE_TEXT chat card`() {
        val normalized = validator.validateAndNormalizeCards(
            listOf(
                AiInteractCardSpec(
                    cardId = "chat-1",
                    cardType = AiInteractCardType.FREE_TEXT,
                    riskLevel = AiInteractRiskLevel.NONE,
                    title = "需要继续补充吗？",
                    schema = mapOf("allowFinish" to true, "required" to true)
                )
            )
        )
        assertEquals(1, normalized.size)
        assertEquals(true, normalized[0].schema["allowFinish"])

        val finished = validator.validateAnswer(
            cardType = AiInteractCardType.FREE_TEXT,
            riskLevel = AiInteractRiskLevel.NONE,
            schema = normalized[0].schema,
            answer = mapOf("action" to "FINISH", "text" to ""),
            channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
        )
        assertEquals("FINISH", finished["action"])
        assertEquals("", finished["text"])

        val replied = validator.validateAnswer(
            cardType = AiInteractCardType.FREE_TEXT,
            riskLevel = AiInteractRiskLevel.NONE,
            schema = normalized[0].schema,
            answer = mapOf("action" to "REPLY", "text" to "继续聊一下方案B"),
            channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
        )
        assertEquals("REPLY", replied["action"])
        assertEquals("继续聊一下方案B", replied["text"])
    }

    @Test
    fun `should support single-document PLAN_REVIEW and note-only SINGLE_CHOICE`() {
        val cards = validator.validateAndNormalizeCards(
            listOf(
                AiInteractCardSpec(
                    cardId = "plan-doc-1",
                    cardType = AiInteractCardType.PLAN_REVIEW,
                    riskLevel = AiInteractRiskLevel.MEDIUM,
                    title = "审阅执行计划",
                    reasoning = "基于代码扫描生成变更方案",
                    attachments = listOf(AiInteractAttachmentRef(id = "att-plan-md")),
                    schema = emptyMap()
                )
            )
        )
        val schema = cards.first().schema
        assertEquals(true, schema["singleDocConfirm"])
        @Suppress("UNCHECKED_CAST")
        val items = schema["items"] as List<Map<String, Any?>>
        assertEquals(1, items.size)
        assertEquals(AiInteractConstants.DEFAULT_PLAN_CONFIRM_ITEM_ID, items[0]["id"])
        assertEquals(false, items[0]["defaultChecked"])

        val approved = validator.validateAnswer(
            cardType = AiInteractCardType.PLAN_REVIEW,
            riskLevel = AiInteractRiskLevel.MEDIUM,
            schema = schema,
            answer = mapOf("checkedIds" to listOf(AiInteractConstants.DEFAULT_PLAN_CONFIRM_ITEM_ID)),
            channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
        )
        assertEquals(true, approved["approved"])

        val rejectedWithNote = validator.validateAnswer(
            cardType = AiInteractCardType.PLAN_REVIEW,
            riskLevel = AiInteractRiskLevel.MEDIUM,
            schema = schema,
            answer = mapOf("checkedIds" to emptyList<String>(), "note" to "请补充回滚方案"),
            channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
        )
        assertEquals(false, rejectedWithNote["approved"])
        assertEquals("请补充回滚方案", rejectedWithNote["note"])

        assertThrows(ErrorCodeException::class.java) {
            validator.validateAnswer(
                cardType = AiInteractCardType.PLAN_REVIEW,
                riskLevel = AiInteractRiskLevel.MEDIUM,
                schema = schema,
                answer = mapOf("checkedIds" to emptyList<String>()),
                channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
            )
        }

        val choiceSchema = mapOf(
            "options" to listOf(mapOf("id" to "a", "label" to "A"), mapOf("id" to "b", "label" to "B")),
            "allowCustomNote" to true
        )
        val customOnly = validator.validateAnswer(
            cardType = AiInteractCardType.SINGLE_CHOICE,
            riskLevel = AiInteractRiskLevel.LOW,
            schema = choiceSchema,
            answer = mapOf("selectedId" to "", "customNote" to "都不合适，请按方案 C 重新评估"),
            channel = AiInteractConstants.CHANNEL_PLATFORM_CARD
        )
        assertEquals("", customOnly["selectedId"])
        assertEquals("都不合适，请按方案 C 重新评估", customOnly["customNote"])

        val metrics = validator.normalizeSummaryMetrics(
            listOf(AiInteractSummaryMetric(label = "决策轮次", value = "3 轮", tone = "SUCCESS"))
        )
        assertEquals(1, metrics.size)
        assertEquals("success", metrics[0].tone)
    }
}
