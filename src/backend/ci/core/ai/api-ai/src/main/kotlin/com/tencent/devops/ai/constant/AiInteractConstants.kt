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

package com.tencent.devops.ai.constant

/**
 * 交互式 AI 插件通道（bkci-interact.v1）协议常量与枚举。
 */
object AiInteractConstants {
    const val PROTOCOL_VERSION = "bkci-interact.v1"

    /** nodejs_atom_sdk 传递的任务 ID 请求头（与 AUTH_HEADER_DEVOPS_CI_TASK_ID 双兼容） */
    const val HEADER_NODE_TASK_ID = "X-DEVOPS-TASK-ID"

    /** SSE 断点续传请求头 */
    const val HEADER_LAST_EVENT_ID = "Last-Event-ID"

    /** 附件上传幂等键请求头 */
    const val HEADER_IDEMPOTENCY_KEY = "Idempotency-Key"

    /** 交互附件独立私有 BKRepo 仓名称 */
    const val REPO_AI_INTERACT = "ai-interact"

    const val DEFAULT_LEASE_SEC = 90
    const val MIN_LEASE_SEC = 30
    const val MAX_LEASE_SEC = 300

    const val DEFAULT_WAIT_TIMEOUT_SEC = 3600
    const val MIN_WAIT_TIMEOUT_SEC = 60
    const val MAX_WAIT_TIMEOUT_SEC = 14400

    const val DEFAULT_MAX_ROUNDS = 10
    const val MAX_ALLOWED_ROUNDS = 50
    const val MAX_CARDS_PER_ROUND = 10

    const val MAX_ATTACHMENTS_PER_CARD = 5
    const val MAX_ATTACHMENT_BYTES = 10L * 1024L * 1024L
    const val MAX_SESSION_ATTACHMENT_BYTES = 50L * 1024L * 1024L
    const val MAX_TEXT_PREVIEW_BYTES = 256 * 1024
    const val MAX_SUMMARY_METRICS = 8
    const val STAGED_ATTACHMENT_TTL_HOURS = 24L
    const val BOUND_ATTACHMENT_TTL_DAYS = 30L
    const val DEFAULT_PLAN_CONFIRM_ITEM_ID = "confirm-plan"
    const val DEFAULT_PLAN_CONFIRM_TITLE = "确认执行计划"

    const val CHANNEL_PLATFORM_CARD = "PLATFORM_CARD"
}

enum class AiInteractDecisionMode {
    RUNTIME,
    GATE
}

enum class AiInteractAttachmentKind {
    MARKDOWN,
    TEXT,
    CODE,
    DIFF,
    IMAGE,
    BINARY,
    LINK
}

enum class AiInteractAttachmentStatus {
    STAGED,
    BOUND,
    EXPIRED
}

enum class AiInteractAgentMode {
    LOCAL
}

enum class AiInteractPresentationMode {
    FORM,
    CHAT
}

enum class AiInteractSessionStatus {
    RUNNING,
    WAITING,
    SUCCEEDED,
    FAILED,
    CANCELED,
    LEASE_EXPIRED;

    fun isTerminal(): Boolean =
        this == SUCCEEDED || this == FAILED || this == CANCELED || this == LEASE_EXPIRED
}

enum class AiInteractCardType {
    SINGLE_CHOICE,
    CONFIRM,
    FREE_TEXT,
    PLAN_REVIEW
}

enum class AiInteractRiskLevel {
    NONE,
    LOW,
    MEDIUM,
    HIGH
}

enum class AiInteractCardStatus {
    PENDING,
    RESOLVED,
    EXPIRED,
    CANCELED
}

enum class AiInteractConfirmDecision {
    APPROVE,
    REJECT,
    REVISE
}

enum class AiInteractDirection {
    UP,
    DOWN
}

object AiInteractEventType {
    // UP: Agent -> 平台
    const val PROGRESS = "progress"
    const val TOOL = "tool"
    const val CARDS = "cards"
    const val STEER_ACK = "steer_ack"
    const val DONE = "done"

    // DOWN: 平台 -> Agent / UI
    const val CARD_RESOLVED = "card_resolved"
    const val ROUND_COMPLETED = "round_completed"
    const val STEER = "steer"
    const val STOP = "stop"
    const val TIMEOUT = "timeout"
    const val LEASE_EXPIRED = "lease_expired"
}
