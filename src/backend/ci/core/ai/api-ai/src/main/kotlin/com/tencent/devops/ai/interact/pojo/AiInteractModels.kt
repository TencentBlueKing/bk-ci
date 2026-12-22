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

package com.tencent.devops.ai.interact.pojo

import com.tencent.devops.ai.interact.constant.AiInteractAgentMode
import com.tencent.devops.ai.interact.constant.AiInteractCardStatus
import com.tencent.devops.ai.interact.constant.AiInteractCardType
import com.tencent.devops.ai.interact.constant.AiInteractConstants
import com.tencent.devops.ai.interact.constant.AiInteractDirection
import com.tencent.devops.ai.interact.constant.AiInteractPresentationMode
import com.tencent.devops.ai.interact.constant.AiInteractRiskLevel
import com.tencent.devops.ai.interact.constant.AiInteractSessionStatus
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "交互会话注册请求")
data class AiInteractSessionRegisterReq(
    @get:Schema(title = "流水线ID（可选，服务端可反查补齐）")
    val pipelineId: String? = null,
    @get:Schema(title = "步骤名称（用于通知和界面展示）")
    val taskName: String? = null,
    @get:Schema(title = "展示形态：FORM/CHAT/EMBED")
    val mode: AiInteractPresentationMode = AiInteractPresentationMode.FORM,
    @get:Schema(title = "EMBED 形态嵌入页地址")
    val embedUrl: String? = null,
    @get:Schema(title = "心跳租约秒数（默认90）")
    val leaseSec: Int = AiInteractConstants.DEFAULT_LEASE_SEC,
    @get:Schema(title = "允许最大决策轮次（默认10）")
    val maxRounds: Int = AiInteractConstants.DEFAULT_MAX_ROUNDS,
    @get:Schema(title = "单轮等待超时秒数（默认3600，上限14400）")
    val waitTimeoutSec: Int = AiInteractConstants.DEFAULT_WAIT_TIMEOUT_SEC,
    @get:Schema(title = "允许审批人列表，空表示项目成员可审批")
    val approvers: List<String> = emptyList(),
    @get:Schema(title = "提醒渠道列表，如 WEWORK/EMAIL/VOICE")
    val notifyChannels: List<String> = listOf("WEWORK"),
    @get:Schema(title = "触发人/创建人")
    val creator: String? = null
)

@Schema(title = "交互会话注册响应")
data class AiInteractSessionRegisterResp(
    @get:Schema(title = "会话ID")
    val sessionId: String,
    @get:Schema(title = "协议版本")
    val protocolVersion: String = AiInteractConstants.PROTOCOL_VERSION,
    @get:Schema(title = "生效租约秒数")
    val leaseSec: Int,
    @get:Schema(title = "当前环境生成的决策页直达链接")
    val decisionUrl: String,
    @get:Schema(title = "是否为幂等复用已有会话")
    val resumed: Boolean = false
)

@Schema(title = "心跳续租响应")
data class AiInteractHeartbeatResp(
    @get:Schema(title = "续租成功标识")
    val ok: Boolean = true,
    @get:Schema(title = "协议版本握手证明")
    val protocolVersion: String = AiInteractConstants.PROTOCOL_VERSION,
    @get:Schema(title = "服务端当前时间戳（毫秒）")
    val serverTimeEpochMs: Long = System.currentTimeMillis()
)

@Schema(title = "标准卡片声明")
data class AiInteractCardSpec(
    @get:Schema(title = "Agent侧卡片ID（会话内唯一，如 card-r1-1）", required = true)
    val cardId: String,
    @get:Schema(title = "卡片类型", required = true)
    val cardType: AiInteractCardType,
    @get:Schema(title = "风险等级")
    val riskLevel: AiInteractRiskLevel = AiInteractRiskLevel.LOW,
    @get:Schema(title = "卡片标题", required = true)
    val title: String,
    @get:Schema(title = "上下文摘要（Markdown纯文本子集，禁止HTML）")
    val description: String? = null,
    @get:Schema(title = "卡片结构化Schema", required = true)
    val schema: Map<String, Any?> = emptyMap()
)

@Schema(title = "Agent 上报事件请求")
data class AiInteractEventReportReq(
    @get:Schema(title = "事件类型：progress/tool/cards/steer_ack/done", required = true)
    val eventType: String,
    @get:Schema(title = "进度或说明消息")
    val message: String? = null,
    @get:Schema(title = "工具名称（tool 事件）")
    val tool: String? = null,
    @get:Schema(title = "工具命令或参数摘要（tool 事件）")
    val command: String? = null,
    @get:Schema(title = "状态（tool/done 事件，如 SUCCEEDED/FAILED）")
    val status: String? = null,
    @get:Schema(title = "附加结构化元数据")
    val meta: Map<String, Any?>? = null,
    @get:Schema(title = "一轮卡片列表（cards 事件，1~10张）")
    val cards: List<AiInteractCardSpec>? = null,
    @get:Schema(title = "本轮自定义等待超时秒数（可选，不超过会话上限）")
    val timeoutSec: Int? = null,
    @get:Schema(title = "会话终态摘要（done 事件）")
    val summary: String? = null,
    @get:Schema(title = "终态输出（done 事件）")
    val outputs: Map<String, Any?>? = null
)

@Schema(title = "Agent 上报事件响应")
data class AiInteractEventReportResp(
    @get:Schema(title = "事件序号")
    val seq: Long,
    @get:Schema(title = "卡片轮次号（仅 cards 事件返回）")
    val roundNo: Int? = null,
    @get:Schema(title = "上报后的会话状态")
    val sessionStatus: AiInteractSessionStatus,
    @get:Schema(title = "单轮截止时间戳毫秒（仅 cards 事件返回）")
    val expireAtEpochMs: Long? = null
)

@Schema(title = "审批人提交卡片作答请求")
data class AiInteractCardSubmitReq(
    @get:Schema(title = "结构化答复载荷", required = true)
    val answer: Map<String, Any?>,
    @get:Schema(title = "提交通道标识（高危卡仅允许 PLATFORM_CARD）")
    val channel: String = AiInteractConstants.CHANNEL_PLATFORM_CARD
)

@Schema(title = "审批人提交卡片作答响应")
data class AiInteractCardSubmitResp(
    @get:Schema(title = "卡片ID（cardKey）")
    val cardId: String,
    @get:Schema(title = "卡片最新状态")
    val status: AiInteractCardStatus,
    @get:Schema(title = "处理人")
    val operator: String,
    @get:Schema(title = "处理时间戳毫秒")
    val resolvedTimeEpochMs: Long,
    @get:Schema(title = "本轮所有卡片是否已全部完成")
    val roundCompleted: Boolean,
    @get:Schema(title = "会话最新状态")
    val sessionStatus: AiInteractSessionStatus
)

@Schema(title = "运行中插话请求")
data class AiInteractSteerReq(
    @get:Schema(title = "插话纠偏指令", required = true)
    val message: String
)

@Schema(title = "停止交互会话请求")
data class AiInteractStopReq(
    @get:Schema(title = "停止原因（可选）")
    val reason: String? = null
)

@Schema(title = "卡片视图对象")
data class AiInteractCardVO(
    val id: String,
    val cardId: String,
    val roundNo: Int,
    val cardType: AiInteractCardType,
    val riskLevel: AiInteractRiskLevel,
    val title: String,
    val description: String? = null,
    val schema: Map<String, Any?>,
    val status: AiInteractCardStatus,
    val operator: String? = null,
    val answer: Map<String, Any?>? = null,
    val expireAtEpochMs: Long,
    val resolvedTimeEpochMs: Long? = null,
    val createdTimeEpochMs: Long
)

@Schema(title = "事件视图对象")
data class AiInteractEventVO(
    val seq: Long,
    val direction: AiInteractDirection,
    val eventType: String,
    val payload: Map<String, Any?>,
    val operator: String? = null,
    val createdTimeEpochMs: Long
)

@Schema(title = "交互会话详情视图对象")
data class AiInteractSessionDetailVO(
    val sessionId: String,
    val projectId: String,
    val pipelineId: String,
    val buildId: String,
    val vmSeqId: String,
    val taskId: String,
    val taskName: String,
    val executeCount: Int,
    val agentMode: AiInteractAgentMode,
    val presentationMode: AiInteractPresentationMode,
    val embedUrl: String? = null,
    val status: AiInteractSessionStatus,
    val currentRound: Int,
    val maxRounds: Int,
    val waitTimeoutSec: Int,
    val leaseExpiresAtEpochMs: Long,
    val approvers: List<String>,
    val canOperate: Boolean,
    val summary: String? = null,
    val decisionUrl: String,
    val cards: List<AiInteractCardVO>,
    val events: List<AiInteractEventVO>,
    val createdTimeEpochMs: Long,
    val updatedTimeEpochMs: Long
)

@Schema(title = "构建下待决策步骤摘要")
data class AiInteractPendingStepVO(
    val sessionId: String,
    val taskId: String,
    val taskName: String,
    val executeCount: Int,
    val currentRound: Int,
    val pendingCardCount: Int,
    val hasHighRisk: Boolean,
    val earliestExpireAtEpochMs: Long,
    val decisionUrl: String
)

@Schema(title = "构建级待决策汇总响应")
data class AiInteractBuildPendingVO(
    val buildId: String,
    val pendingCount: Int,
    val steps: List<AiInteractPendingStepVO>
)

@Schema(title = "远程 Agent 短期 Token 签发请求")
data class AiInteractRemoteTokenReq(
    val projectId: String,
    val pipelineId: String = "",
    val buildId: String,
    val vmSeqId: String = "",
    val taskId: String,
    val taskName: String = "",
    val executeCount: Int = 1,
    val ttlSec: Int = 14400
)

@Schema(title = "远程 Agent 短期 Token 签发响应")
data class AiInteractRemoteTokenResp(
    val sessionToken: String,
    val expiresAtEpochMs: Long
)
