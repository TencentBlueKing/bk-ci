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

package com.tencent.devops.ai.pojo

import com.tencent.devops.ai.constant.AiInteractAgentMode
import com.tencent.devops.ai.constant.AiInteractAttachmentKind
import com.tencent.devops.ai.constant.AiInteractCardStatus
import com.tencent.devops.ai.constant.AiInteractCardType
import com.tencent.devops.ai.constant.AiInteractConstants
import com.tencent.devops.ai.constant.AiInteractDecisionMode
import com.tencent.devops.ai.constant.AiInteractDirection
import com.tencent.devops.ai.constant.AiInteractPresentationMode
import com.tencent.devops.ai.constant.AiInteractRiskLevel
import com.tencent.devops.ai.constant.AiInteractSessionStatus
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "交互会话注册请求")
data class AiInteractSessionRegisterReq(
    @get:Schema(title = "流水线ID（可选，服务端可反查补齐）")
    val pipelineId: String? = null,
    @get:Schema(title = "步骤名称（用于通知和界面展示）")
    val taskName: String? = null,
    @get:Schema(title = "展示形态：FORM/CHAT")
    val mode: AiInteractPresentationMode = AiInteractPresentationMode.FORM,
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
    val resumed: Boolean = false,
    @get:Schema(title = "平台最终生效的最大交互轮次")
    val maxRounds: Int = AiInteractConstants.DEFAULT_MAX_ROUNDS,
    @get:Schema(title = "平台最终生效的单轮等待超时秒数（可供SDK做断网保底）")
    val waitTimeoutSec: Int = AiInteractConstants.DEFAULT_WAIT_TIMEOUT_SEC,
    @get:Schema(title = "AI 自主程度偏好（仅 fixed 接入生效）")
    val autonomy: String? = null,
    @get:Schema(title = "高风险操作前是否要求回调确认（仅 fixed 接入生效）")
    val confirmHighRisk: Boolean? = null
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

@Schema(title = "交互附件引用（上报卡片或 done 事件时传入）")
data class AiInteractAttachmentRef(
    @get:Schema(title = "已上传的文件附件ID（文件附件必填，外链可空）")
    val id: String? = null,
    @get:Schema(title = "展示名称或外链标题（外链必填，文件附件可选覆盖展示名）")
    val name: String? = null,
    @get:Schema(title = "外部安全链接（仅 kind=LINK 必填，必须 https://）")
    val url: String? = null,
    @get:Schema(title = "附件类型（外链传 LINK；文件附件由服务端自动识别）")
    val kind: AiInteractAttachmentKind? = null
)

@Schema(title = "交互附件视图对象")
data class AiInteractAttachmentVO(
    val id: String,
    val name: String,
    val kind: AiInteractAttachmentKind,
    val mimeType: String,
    val size: Long,
    val sha256: String = "",
    val url: String? = null,
    val previewable: Boolean = false
)

@Schema(title = "文本类附件按需预览响应")
data class AiInteractAttachmentPreviewVO(
    val id: String,
    val name: String,
    val kind: AiInteractAttachmentKind,
    val mimeType: String,
    val size: Long,
    val content: String,
    val truncated: Boolean = false
)

@Schema(title = "执行摘要 KPI 指标项（done 事件由 Agent 上报）")
data class AiInteractSummaryMetric(
    @get:Schema(title = "指标名称，如 升级模块 / Breaking Change", required = true)
    val label: String,
    @get:Schema(title = "指标数值，如 3 / 128/128 / 7m 28s", required = true)
    val value: String,
    @get:Schema(title = "语义色调：default / success / warning / danger")
    val tone: String? = null
)

@Schema(title = "标准卡片声明")
data class AiInteractCardSpec(
    @get:Schema(title = "Agent侧卡片ID（会话内唯一，如 card-r1-1）", required = true)
    val cardId: String,
    @get:Schema(title = "卡片类型", required = true)
    val cardType: AiInteractCardType,
    @get:Schema(title = "决策类型标签：RUNTIME(运行中决策)/GATE(阀门决策)")
    val decisionMode: AiInteractDecisionMode? = null,
    @get:Schema(title = "风险等级")
    val riskLevel: AiInteractRiskLevel = AiInteractRiskLevel.LOW,
    @get:Schema(title = "卡片标题", required = true)
    val title: String,
    @get:Schema(title = "上下文摘要（Markdown纯文本子集，禁止HTML）")
    val description: String? = null,
    @get:Schema(title = "AI推理过程说明（卡片内可折叠查看）")
    val reasoning: String? = null,
    @get:Schema(title = "卡片顶层附件列表（文件传 id，外链传 name+url+kind=LINK，最多5个）")
    val attachments: List<AiInteractAttachmentRef>? = null,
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
    val outputs: Map<String, Any?>? = null,
    @get:Schema(title = "执行摘要 KPI 指标卡（done 事件，最多8项）")
    val summaryMetrics: List<AiInteractSummaryMetric>? = null,
    @get:Schema(title = "终态产物附件列表（done 事件，最多5个）")
    val attachments: List<AiInteractAttachmentRef>? = null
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
    val decisionMode: AiInteractDecisionMode? = null,
    val riskLevel: AiInteractRiskLevel,
    val title: String,
    val description: String? = null,
    val reasoning: String? = null,
    val attachments: List<AiInteractAttachmentVO> = emptyList(),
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
    val status: AiInteractSessionStatus,
    val currentRound: Int,
    val maxRounds: Int,
    val waitTimeoutSec: Int,
    val leaseExpiresAtEpochMs: Long,
    val approvers: List<String>,
    val canOperate: Boolean,
    val summary: String? = null,
    val summaryMetrics: List<AiInteractSummaryMetric> = emptyList(),
    val summaryAttachments: List<AiInteractAttachmentVO> = emptyList(),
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
