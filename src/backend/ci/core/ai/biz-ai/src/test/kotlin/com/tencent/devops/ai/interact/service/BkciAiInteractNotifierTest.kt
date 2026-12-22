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

import com.tencent.devops.ai.interact.constant.AiInteractRiskLevel
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.notify.enums.NotifyType
import com.tencent.devops.model.ai.tables.records.TAiInteractCardRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractSessionRecord
import com.tencent.devops.notify.api.service.ServiceNotifyMessageTemplateResource
import com.tencent.devops.notify.pojo.SendNotifyMessageTemplateRequest
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class BkciAiInteractNotifierTest {

    private val client = mockk<Client>()
    private val templateResource = mockk<ServiceNotifyMessageTemplateResource>(relaxed = true)
    private lateinit var notifier: BkciAiInteractNotifier

    @BeforeEach
    fun setUp() {
        every { client.get(ServiceNotifyMessageTemplateResource::class) } returns templateResource
        every { templateResource.sendNotifyMessageByTemplate(any()) } returns Result(true)
        notifier = BkciAiInteractNotifier(client)
    }

    @Test
    fun `should send waiting template to approvers and normalize rtx to wework`() {
        val reqSlot = slot<SendNotifyMessageTemplateRequest>()
        every { templateResource.sendNotifyMessageByTemplate(capture(reqSlot)) } returns Result(true)

        val session = buildSession(
            approversJson = """["alice","bob"]""",
            notifyChannels = "WEWORK,RTX,EMAIL"
        )
        val card = buildCard(title = "确认发布生产环境", riskLevel = AiInteractRiskLevel.HIGH.name)

        notifier.notify(
            session = session,
            roundNo = 2,
            cards = listOf(card),
            stage = AiInteractNotifyStage.WAITING_ENTER,
            decisionUrl = "https://devops.example.com/decision/1"
        )

        verify(exactly = 1) { templateResource.sendNotifyMessageByTemplate(any()) }
        val req = reqSlot.captured
        assertEquals(BkciAiInteractNotifier.TEMPLATE_WAITING, req.templateCode)
        assertEquals(setOf("alice", "bob"), req.receivers)
        assertEquals(setOf(NotifyType.WEWORK.name, NotifyType.EMAIL.name), req.notifyType)
        assertEquals("Knot", req.titleParams?.get("taskName"))
        assertEquals("2", req.titleParams?.get("roundNo"))
        assertEquals("HIGH", req.bodyParams?.get("riskLevel"))
        assertEquals("确认发布生产环境", req.bodyParams?.get("cardSummary"))
        assertEquals("https://devops.example.com/decision/1", req.bodyParams?.get("decisionUrl"))
    }

    @Test
    fun `should fallback to creator and send reminder template with remainingTime`() {
        val reqSlot = slot<SendNotifyMessageTemplateRequest>()
        every { templateResource.sendNotifyMessageByTemplate(capture(reqSlot)) } returns Result(true)

        val session = buildSession(
            approversJson = null,
            creator = "greysonfang",
            notifyChannels = "WEWORK,WECHAT,WEWORK_GROUP"
        )
        val card = buildCard(title = "请选择方案", riskLevel = AiInteractRiskLevel.MEDIUM.name)

        notifier.notify(
            session = session,
            roundNo = 1,
            cards = listOf(card),
            stage = AiInteractNotifyStage.REMAINING_30_PCT,
            decisionUrl = "https://devops.example.com/decision/2"
        )

        verify(exactly = 1) { templateResource.sendNotifyMessageByTemplate(any()) }
        val req = reqSlot.captured
        assertEquals(BkciAiInteractNotifier.TEMPLATE_REMINDER, req.templateCode)
        assertEquals(setOf("greysonfang"), req.receivers)
        assertEquals(
            setOf(NotifyType.WEWORK.name, NotifyType.WECHAT.name, NotifyType.WEWORK_GROUP.name),
            req.notifyType
        )
        assertNotNull(req.titleParams?.get("remainingTime"))
        assertNotNull(req.bodyParams?.get("remainingTime"))
        assertEquals("MEDIUM", req.bodyParams?.get("riskLevel"))
    }

    @Test
    fun `should send timeout template on TIMEOUT_FAILED`() {
        val reqSlot = slot<SendNotifyMessageTemplateRequest>()
        every { templateResource.sendNotifyMessageByTemplate(capture(reqSlot)) } returns Result(true)

        val session = buildSession(approversJson = """["alice"]""", notifyChannels = "WEWORK")
        val card = buildCard(title = "审批卡片", riskLevel = AiInteractRiskLevel.LOW.name)

        notifier.notify(
            session = session,
            roundNo = 3,
            cards = listOf(card),
            stage = AiInteractNotifyStage.TIMEOUT_FAILED,
            decisionUrl = "https://devops.example.com/decision/3"
        )

        verify(exactly = 1) { templateResource.sendNotifyMessageByTemplate(any()) }
        assertEquals(BkciAiInteractNotifier.TEMPLATE_TIMEOUT, reqSlot.captured.templateCode)
    }

    @Test
    fun `should skip sending when no approvers and creator is system`() {
        val session = buildSession(approversJson = null, creator = "system", notifyChannels = "WEWORK")
        val card = buildCard(title = "测试卡片", riskLevel = AiInteractRiskLevel.LOW.name)

        notifier.notify(
            session = session,
            roundNo = 1,
            cards = listOf(card),
            stage = AiInteractNotifyStage.WAITING_ENTER,
            decisionUrl = "https://devops.example.com/decision/4"
        )

        verify(exactly = 0) { templateResource.sendNotifyMessageByTemplate(any()) }
    }

    private fun buildSession(
        approversJson: String?,
        creator: String = "greysonfang",
        notifyChannels: String = "WEWORK"
    ): TAiInteractSessionRecord {
        return TAiInteractSessionRecord().apply {
            this.sessionId = "ais-1"
            this.projectId = "proj-1"
            this.pipelineId = "p-1"
            this.buildId = "b-1"
            this.taskId = "e-1"
            this.taskName = "Knot"
            this.executeCount = 1
            this.approversJson = approversJson
            this.notifyChannels = notifyChannels
            this.creator = creator
        }
    }

    private fun buildCard(
        title: String,
        riskLevel: String
    ): TAiInteractCardRecord {
        return TAiInteractCardRecord().apply {
            this.id = "c-1"
            this.sessionId = "ais-1"
            this.cardKey = "card-1"
            this.roundNo = 1
            this.title = title
            this.riskLevel = riskLevel
            this.expireAt = LocalDateTime.now().plusMinutes(30)
        }
    }
}
