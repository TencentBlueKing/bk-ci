<template>
    <div
        class="interact-decision-panel"
        v-bkloading="{ isLoading: initialLoading }"
    >
        <div
            v-if="!session && !initialLoading && loadError"
            :class="['interact-error', `is-${loadError.type}`]"
        >
            <p class="error-title">{{ loadErrorTitle }}</p>
            <p class="error-sub">{{ loadError.message }}</p>
            <bk-button
                size="small"
                theme="primary"
                :loading="refreshing"
                @click="loadSession(true)"
            >
                重试
            </bk-button>
        </div>

        <div
            v-else-if="!session && !initialLoading"
            class="interact-empty"
        >
            <p class="empty-title">当前步骤暂无人机交互会话</p>
            <p class="empty-sub">若该步骤正在启动中，系统会在 Agent 注册会话后自动呈现。</p>
            <bk-button
                size="small"
                @click="loadSession(true)"
            >
                重新检查
            </bk-button>
        </div>

        <template v-else-if="session">
            <!-- 顶部极简单行淡紫白渐变状态横幅 -->
            <header class="status-banner">
                <div class="banner-left">
                    <span
                        class="banner-ai-icon"
                        aria-hidden="true"
                    >
                        <svg
                            viewBox="0 0 24 24"
                            width="22"
                            height="22"
                            fill="none"
                        >
                            <defs>
                                <linearGradient
                                    id="aiSessionIconGrad"
                                    x1="0%"
                                    y1="0%"
                                    x2="100%"
                                    y2="100%"
                                >
                                    <stop
                                        offset="0%"
                                        stop-color="#6e56cf"
                                    />
                                    <stop
                                        offset="100%"
                                        stop-color="#a855f7"
                                    />
                                </linearGradient>
                            </defs>
                            <path
                                d="M12 3.2V6.2"
                                stroke="url(#aiSessionIconGrad)"
                                stroke-width="1.7"
                                stroke-linecap="round"
                            />
                            <circle
                                cx="12"
                                cy="2.6"
                                r="1.2"
                                fill="url(#aiSessionIconGrad)"
                            />
                            <rect
                                x="4.5"
                                y="6.5"
                                width="15"
                                height="12"
                                rx="4"
                                stroke="url(#aiSessionIconGrad)"
                                stroke-width="1.7"
                            />
                            <path
                                d="M2.5 11.2V13.8M21.5 11.2V13.8"
                                stroke="url(#aiSessionIconGrad)"
                                stroke-width="1.7"
                                stroke-linecap="round"
                            />
                            <circle
                                cx="9.2"
                                cy="11.6"
                                r="1.15"
                                fill="url(#aiSessionIconGrad)"
                            />
                            <circle
                                cx="14.8"
                                cy="11.6"
                                r="1.15"
                                fill="url(#aiSessionIconGrad)"
                            />
                            <path
                                d="M9.6 15.1C10.3 15.8 11.1 16.1 12 16.1C12.9 16.1 13.7 15.8 14.4 15.1"
                                stroke="url(#aiSessionIconGrad)"
                                stroke-width="1.5"
                                stroke-linecap="round"
                            />
                            <path
                                d="M19.5 15.2L20.1 17L21.9 17.6L20.1 18.2
                                    L19.5 20L18.9 18.2L17.1 17.6L18.9 17L19.5 15.2Z"
                                fill="#a855f7"
                            />
                        </svg>
                    </span>
                    <span class="banner-primary-text">{{ bannerTitle }}</span>
                    <template v-if="bannerSecondaryText">
                        <span class="banner-divider" />
                        <span class="banner-secondary-text">{{ bannerSecondaryText }}</span>
                    </template>
                </div>

                <div
                    v-if="safeEmbedUrl"
                    class="banner-right"
                >
                    <a
                        class="external-link-btn"
                        :href="safeEmbedUrl"
                        target="_blank"
                        rel="noopener noreferrer"
                    >
                        外链工作台
                    </a>
                </div>
            </header>

            <!-- 刷新失败错误提示 -->
            <div
                v-if="loadError"
                class="load-error-banner"
            >
                <span>{{ loadError.message }}</span>
                <bk-button
                    text
                    size="small"
                    theme="primary"
                    :loading="refreshing"
                    @click="loadSession(true)"
                >
                    重试
                </bk-button>
            </div>

            <!-- 无权限只读提示 -->
            <div
                v-if="!session.canOperate && pendingCards.length"
                class="readonly-tip"
            >
                {{ readonlyTipText }}
            </div>

            <!-- 主滚动区 -->
            <div
                ref="scrollBody"
                class="panel-scroll-body"
            >
                <!-- 独立一行左对齐本轮决策进度条（位于横幅正下方、卡片列表正上方） -->
                <div
                    v-if="showRoundProgress"
                    class="round-progress-row"
                >
                    <span class="progress-text">
                        已决策 {{ currentRoundResolvedCount }}/{{ currentRoundTotalCount }}
                    </span>
                    <div class="progress-track">
                        <div
                            class="progress-fill"
                            :style="{ width: `${roundProgressPercent}%` }"
                        />
                    </div>
                </div>

                <!-- 执行摘要卡片 -->
                <section
                    v-if="showExecutionSummary"
                    class="summary-section"
                >
                    <div class="summary-header">
                        <div class="summary-title-group">
                            <h4 class="section-heading">执行摘要</h4>
                            <span class="agent-report-pill">由 AI Agent 上报</span>
                        </div>
                        <div
                            v-if="primaryReportAttachment || isInlinePlainSummary"
                            class="summary-inline-report"
                        >
                            <template v-if="primaryReportAttachment">
                                <span>已生成 </span>
                                <a
                                    v-if="primaryReportAttachment.kind === 'LINK'
                                        && isValidLink(primaryReportAttachment.url)"
                                    class="quick-att-link"
                                    :href="primaryReportAttachment.url"
                                    target="_blank"
                                    rel="noopener noreferrer"
                                >
                                    {{ primaryReportAttachment.name || primaryReportAttachment.url }}
                                </a>
                                <button
                                    v-else-if="primaryReportAttachment.kind !== 'LINK'"
                                    type="button"
                                    class="quick-att-link"
                                    @click="openAttachmentPreview(primaryReportAttachment)"
                                >
                                    {{ primaryReportAttachment.name }}
                                </button>
                                <span v-if="isInlinePlainSummary">，{{ inlineSummaryText }}</span>
                            </template>
                            <span v-else-if="isInlinePlainSummary">{{ inlineSummaryText }}</span>
                        </div>
                    </div>

                    <!-- KPI 指标卡网格 -->
                    <div
                        v-if="summaryMetrics.length"
                        class="metrics-grid"
                        :style="metricsGridStyle"
                    >
                        <div
                            v-for="(metric, idx) in summaryMetrics"
                            :key="`${metric.label}-${idx}`"
                            class="metric-tile"
                        >
                            <div :class="['metric-value', `tone-${metricTone(metric.tone)}`]">
                                {{ metric.value }}
                            </div>
                            <div
                                class="metric-label"
                                :title="metric.label"
                            >
                                {{ metric.label }}
                            </div>
                        </div>
                    </div>

                    <InteractMarkdown
                        v-if="session.summary && !isInlinePlainSummary"
                        class="summary-text"
                        :content="session.summary"
                    />

                    <!-- 多产物附件列表（单有效报告已内联展示在摘要顶栏） -->
                    <div
                        v-if="showFullSummaryAttachments"
                        class="summary-attachments"
                    >
                        <template v-for="(att, idx) in summaryAttachments">
                            <div
                                v-if="att.kind === 'LINK'"
                                :key="att.id || `sum-link-${idx}`"
                                class="summary-att-row"
                            >
                                <span class="att-badge kind-link">LINK</span>
                                <a
                                    v-if="isValidLink(att.url)"
                                    class="summary-att-link"
                                    :href="att.url"
                                    target="_blank"
                                    rel="noopener noreferrer"
                                >
                                    {{ att.name || att.url }}
                                </a>
                                <span
                                    v-else
                                    class="summary-att-invalid"
                                >
                                    {{ att.name || '外链' }}（非安全 https:// 链接已拦截）
                                </span>
                            </div>

                            <div
                                v-else
                                :key="att.id || `sum-file-${idx}`"
                                class="summary-att-row is-clickable"
                                @click="openAttachmentPreview(att)"
                            >
                                <span :class="['att-badge', `kind-${String(att.kind || 'binary').toLowerCase()}`]">
                                    {{ attachmentKindTag(att.kind) }}
                                </span>
                                <span
                                    class="summary-att-name"
                                    :title="att.name"
                                >
                                    {{ att.name }}
                                </span>
                                <span
                                    v-if="att.size !== undefined && att.size !== null"
                                    class="summary-att-size"
                                >
                                    {{ formatSize(att.size) }}
                                </span>
                                <div class="summary-att-actions">
                                    <button
                                        v-if="att.previewable"
                                        type="button"
                                        class="att-text-btn"
                                        @click.stop="openAttachmentPreview(att)"
                                    >
                                        预览
                                    </button>
                                    <a
                                        v-if="downloadUrl(att)"
                                        class="att-text-btn"
                                        :href="downloadUrl(att)"
                                        :download="att.name || ''"
                                        @click.stop
                                    >
                                        下载
                                    </a>
                                </div>
                            </div>
                        </template>
                    </div>
                </section>

                <!-- 待决策卡片列表 -->
                <section
                    v-if="pendingCards.length"
                    class="panel-section"
                >
                    <InteractCardItem
                        v-for="card in pendingCards"
                        :key="card.cardId"
                        :card="card"
                        :session-id="session.sessionId"
                        :max-rounds="Number(session.maxRounds) || 0"
                        :can-operate="session.canOperate"
                        :submitting="submittingCardId === card.cardId"
                        :now-ms="nowMs"
                        @submit="handleSubmitCard"
                        @expired="handleCardExpired"
                        @preview-attachment="openAttachmentPreview"
                    />
                </section>

                <!-- 决策记录（已决策卡片） -->
                <section
                    v-if="resolvedCards.length"
                    class="panel-section"
                >
                    <div
                        v-if="!isSessionActive || !pendingCards.length"
                        class="section-bar"
                    >
                        <h4 class="section-heading">
                            决策记录
                            <span class="heading-count">（共 {{ resolvedCards.length }} 项）</span>
                        </h4>
                    </div>

                    <InteractCardItem
                        v-for="card in filteredResolvedCards"
                        :key="card.cardId"
                        :card="card"
                        :session-id="session.sessionId"
                        :max-rounds="Number(session.maxRounds) || 0"
                        :can-operate="false"
                        :now-ms="nowMs"
                        :show-status-badge="isSessionActive"
                        :resolved-rounds="resolvedRounds"
                        :selected-round="selectedResolvedRound"
                        @select-round="handleSelectResolvedRound"
                        @preview-attachment="openAttachmentPreview"
                    />
                </section>

                <!-- 实时交互动态（无卡片无摘要时默认展开；有卡片或结果时仅底部轻量折叠入口） -->
                <section
                    v-if="!hasCardsOrSummary || timelineEvents.length"
                    :class="['panel-section', 'timeline-section', { 'is-subtle': hasCardsOrSummary }]"
                >
                    <div
                        v-if="!hasCardsOrSummary"
                        class="section-bar is-clickable"
                        @click="toggleTimeline"
                    >
                        <h4 class="section-heading">
                            实时交互动态
                            <span class="heading-count">（{{ timelineEvents.length }}）</span>
                        </h4>
                        <span class="toggle-hint">{{ showTimeline ? '收起' : '展开' }}</span>
                    </div>
                    <button
                        v-else
                        type="button"
                        class="timeline-subtle-toggle"
                        @click="toggleTimeline"
                    >
                        <span>{{ showTimeline ? '▾' : '▸' }}</span>
                        <span>{{ showTimeline ? '收起实时交互动态' : `查看实时交互动态（${timelineEvents.length}）` }}</span>
                    </button>

                    <template v-if="showTimeline">
                        <div
                            v-if="!timelineEvents.length"
                            class="timeline-empty"
                        >
                            暂无事件，等待 Agent 上报进展...
                        </div>
                        <ul
                            v-else
                            class="timeline-list"
                        >
                            <li
                                v-for="ev in timelineEvents"
                                :key="ev.seq"
                                :class="['timeline-item', `ev-${ev.eventType}`]"
                            >
                                <span class="ev-time">{{ formatTime(ev.createdTimeEpochMs) }}</span>
                                <span class="ev-tag">{{ eventLabel(ev) }}</span>
                                <span
                                    v-if="ev.eventType === 'done' && ev.payload && ev.payload.status"
                                    :class="['ev-status-tag', `is-${String(ev.payload.status).toLowerCase()}`]"
                                >
                                    {{ ev.payload.status }}
                                </span>
                                <InteractMarkdown
                                    v-if="isMarkdownEvent(ev)"
                                    class="ev-text ev-markdown"
                                    :content="eventSummary(ev)"
                                />
                                <span
                                    v-else
                                    class="ev-text"
                                    v-text="eventSummary(ev)"
                                />
                            </li>
                        </ul>
                    </template>
                </section>
            </div>

            <!-- 底部吸底操作栏（终止任务 + 按需补充指引） -->
            <footer
                v-if="isSessionActive && session.canOperate"
                class="panel-footer"
            >
                <div
                    v-if="showSteerBar"
                    class="steer-row"
                >
                    <bk-input
                        v-model="steerText"
                        class="steer-input"
                        :disabled="sendingSteer"
                        placeholder="发送补充指引给 Agent（Enter 发送，不中断当前任务）"
                        @enter="handleSendSteer"
                    />
                    <bk-button
                        theme="primary"
                        size="small"
                        :loading="sendingSteer"
                        :disabled="!steerText.trim()"
                        @click="handleSendSteer"
                    >
                        发送指引
                    </bk-button>
                </div>

                <div class="stop-action-row">
                    <bk-button
                        size="small"
                        theme="danger"
                        class="stop-task-btn"
                        :outline="true"
                        :loading="stopping"
                        @click="handleStopSession"
                    >
                        终止任务
                    </bk-button>
                    <span class="stop-hint">
                        终止后，未决策的任务将不再执行，已完成的决策会保留在结果页
                    </span>
                    <button
                        v-if="pendingCards.length"
                        type="button"
                        class="steer-toggle-btn"
                        @click="showSteerInput = !showSteerInput"
                    >
                        {{ showSteerInput ? '收起指引' : '补充指引' }}
                    </button>
                </div>
            </footer>
        </template>

        <!-- 居中 bk-dialog 附件预览弹窗 -->
        <InteractAttachmentDialog
            :visible="previewVisible"
            :session-id="session ? session.sessionId : ''"
            :attachment="previewAttachmentItem"
            @close="closeAttachmentPreview"
        />
    </div>
</template>

<script>
    import InteractAttachmentDialog from './InteractAttachmentDialog.vue'
    import InteractCardItem from './InteractCardItem.vue'
    import InteractMarkdown from './InteractMarkdown.vue'
    import {
        formatFileSize,
        getAttachmentDownloadUrl,
        getTaskInteractSession,
        isSafeHttpsUrl,
        sendInteractSteer,
        stopInteractSession,
        submitInteractCard,
        subscribeTaskUiStream
    } from './api'

    const ACTIVE_STATES = ['RUNNING', 'WAITING']
    const EVENT_LABELS = {
        progress: '进展',
        tool: '工具',
        cards: '发起决策',
        cards_asked: '发起决策',
        card_resolved: '已审批',
        round_completed: '本轮完成',
        steer: '补充指引',
        stop: '已中止',
        done: '结束',
        timeout: '超时',
        lease_expired: '租约过期',
        external_link: '外链'
    }
    const REFRESH_TRIGGER_EVENTS = [
        'cards',
        'cards_asked',
        'card_resolved',
        'round_completed',
        'done',
        'stop',
        'timeout',
        'lease_expired',
        'external_link'
    ]
    const KIND_TAG_MAP = {
        MARKDOWN: 'MD',
        TEXT: 'TXT',
        CODE: 'CODE',
        DIFF: 'DIFF',
        IMAGE: 'IMG',
        BINARY: 'FILE',
        LINK: 'LINK'
    }
    const MAX_UNAVAILABLE_RETRIES = 3

    function extractErrorCode (err) {
        const candidates = [
            err?.httpStatus,
            err?.status,
            err?.response?.status,
            err?.code
        ]
        for (const val of candidates) {
            const num = Number(val)
            if (Number.isFinite(num) && num > 0) return num
        }
        return 0
    }

    function classifyLoadError (err) {
        const code = extractErrorCode(err)
        if (code === 403 || code === 401) {
            return {
                code,
                type: 'forbidden',
                message: err?.message
                    || (code === 401 ? '登录态已失效，请重新登录后重试' : '当前账号无权查看该交互会话')
            }
        }
        if (code === 503 || code === 502 || code === 504) {
            return {
                code,
                type: 'unavailable',
                message: err?.message || 'AI 交互服务暂时不可用，请稍后重试'
            }
        }
        return {
            code,
            type: 'error',
            message: err?.message || '加载人机交互会话失败，请稍后重试'
        }
    }

    export default {
        name: 'InteractDecisionPanel',
        components: {
            InteractAttachmentDialog,
            InteractCardItem,
            InteractMarkdown
        },
        props: {
            buildId: {
                type: String,
                default: ''
            },
            taskId: {
                type: String,
                default: ''
            },
            executeCount: {
                type: [Number, String],
                default: 1
            },
            elementStatus: {
                type: String,
                default: ''
            }
        },
        data () {
            return {
                session: null,
                initialLoading: false,
                refreshing: false,
                loadError: null,
                unavailableRetryCount: 0,
                submittingCardId: '',
                steerText: '',
                showSteerInput: false,
                sendingSteer: false,
                stopping: false,
                selectedResolvedRound: null,
                showTimeline: false,
                timelineTouched: false,
                previewVisible: false,
                previewAttachmentItem: null,
                streamStatus: 'idle',
                nowMs: Date.now(),
                closeStream: null,
                probeTimer: null,
                clockTimer: null,
                stopConfirmInstance: null,
                isDestroyed: false,
                contextGeneration: 0,
                requestSeq: 0
            }
        },
        computed: {
            contextKey () {
                return `${this.buildId || ''}|${this.taskId || ''}|${this.executeCount || ''}`
            },
            isTaskRunning () {
                return ['RUNNING', 'PREPARE_ENV', 'QUEUE'].includes(this.elementStatus)
            },
            isSessionActive () {
                return Boolean(this.session && ACTIVE_STATES.includes(this.session.status))
            },
            safeEmbedUrl () {
                const url = this.session?.embedUrl
                return isSafeHttpsUrl(url) ? url : ''
            },
            pendingCards () {
                return (this.session?.cards || []).filter(c => c.status === 'PENDING')
            },
            resolvedCards () {
                return (this.session?.cards || []).filter(c => c.status !== 'PENDING')
            },
            displayRound () {
                const base = Number(this.session?.currentRound) || 0
                return this.pendingCards.reduce(
                    (max, card) => Math.max(max, Number(card.roundNo) || 0),
                    base
                )
            },
            currentRoundCards () {
                const cards = this.session?.cards || []
                const round = this.displayRound
                if (!round) return []
                return cards.filter(c => Number(c.roundNo) === round)
            },
            currentRoundTotalCount () {
                return this.currentRoundCards.length
            },
            currentRoundResolvedCount () {
                return this.currentRoundCards.filter(c => c.status !== 'PENDING').length
            },
            roundProgressPercent () {
                if (!this.currentRoundTotalCount) return 0
                return Math.min(
                    100,
                    Math.round((this.currentRoundResolvedCount / this.currentRoundTotalCount) * 100)
                )
            },
            showRoundProgress () {
                return this.isSessionActive && this.currentRoundTotalCount > 0
            },
            resolvedRounds () {
                const set = new Set()
                this.resolvedCards.forEach(c => {
                    const r = Number(c.roundNo)
                    if (Number.isFinite(r) && r > 0) set.add(r)
                })
                return Array.from(set).sort((a, b) => a - b)
            },
            filteredResolvedCards () {
                if (!this.resolvedCards.length) return []
                if (this.selectedResolvedRound === 'ALL' || !this.selectedResolvedRound) {
                    return this.resolvedCards
                }
                const targetRound = Number(this.selectedResolvedRound)
                return this.resolvedCards.filter(c => Number(c.roundNo) === targetRound)
            },
            summaryMetrics () {
                return Array.isArray(this.session?.summaryMetrics) ? this.session.summaryMetrics : []
            },
            metricsGridStyle () {
                const count = this.summaryMetrics.length
                if (count > 0 && count <= 5) {
                    return { gridTemplateColumns: `repeat(${count}, minmax(0, 1fr))` }
                }
                return {}
            },
            summaryAttachments () {
                return Array.isArray(this.session?.summaryAttachments) ? this.session.summaryAttachments : []
            },
            primaryReportAttachment () {
                if (!this.summaryAttachments.length) return null
                const first = this.summaryAttachments[0]
                if (first.kind === 'LINK' && !this.isValidLink(first.url)) return null
                return first
            },
            inlineSummaryText () {
                return String(this.session?.summary || '').trim()
            },
            isInlinePlainSummary () {
                const text = this.inlineSummaryText
                if (!text || text.length > 60) return false
                if (/[\r\n]/.test(text)) return false
                return !/[#`*[\]|>]/.test(text)
            },
            showFullSummaryAttachments () {
                if (!this.summaryAttachments.length) return false
                if (this.summaryAttachments.length === 1 && this.primaryReportAttachment) return false
                return true
            },
            showExecutionSummary () {
                if (!this.session) return false
                return Boolean(
                    this.session.summary
                        || this.summaryMetrics.length
                        || this.summaryAttachments.length
                )
            },
            hasCardsOrSummary () {
                return Boolean(
                    this.pendingCards.length
                        || this.resolvedCards.length
                        || this.showExecutionSummary
                )
            },
            showSteerBar () {
                return !this.pendingCards.length || this.showSteerInput
            },
            bannerTone () {
                const status = this.session?.status
                if (status === 'WAITING' || this.pendingCards.length > 0) return 'waiting'
                if (status === 'RUNNING') return 'running'
                if (status === 'SUCCEEDED') return 'succeeded'
                if (status === 'CANCELED') return 'canceled'
                if (status === 'FAILED' || status === 'LEASE_EXPIRED') return 'failed'
                return 'running'
            },
            bannerTitle () {
                const map = {
                    waiting: 'AI 执行中，需要你决策',
                    running: 'AI 执行中',
                    succeeded: 'AI 执行已完成',
                    failed: this.session?.status === 'LEASE_EXPIRED' ? 'AI 会话等待超时' : 'AI 执行失败',
                    canceled: 'AI 执行已终止'
                }
                return map[this.bannerTone] || 'AI 执行中'
            },
            bannerSecondaryText () {
                if (this.bannerTone === 'waiting') {
                    const count = this.currentRoundTotalCount || this.pendingCards.length
                    return `共 ${count} 项任务，待你决策完，AI 会继续执行后续步骤`
                }
                if (this.bannerTone === 'running') {
                    if (this.displayRound > 0 && Number(this.session?.maxRounds) > 0) {
                        return `第 ${this.displayRound} / ${this.session.maxRounds} 轮`
                    }
                    return '正在执行后续步骤'
                }
                if (!this.isSessionActive && this.totalDurationText) {
                    return `总耗时 ${this.totalDurationText}`
                }
                return ''
            },
            totalDurationText () {
                const start = Number(this.session?.createdTimeEpochMs)
                const end = Number(this.session?.updatedTimeEpochMs)
                if (!Number.isFinite(start) || !Number.isFinite(end) || end <= start) return ''
                return this.formatDuration(end - start)
            },
            readonlyTipText () {
                const list = this.session?.approvers || []
                if (list.length) {
                    return `当前账号不在审批人列表中（仅只读查看）。审批人：${list.join(', ')}`
                }
                return '当前账号缺少流水线执行权限（仅只读查看），决策需具备流水线执行权限'
            },
            loadErrorTitle () {
                if (this.loadError?.type === 'forbidden') return '无权限查看交互会话'
                if (this.loadError?.type === 'unavailable') return 'AI 交互服务暂不可用'
                return '加载交互会话失败'
            },
            pendingCount () {
                return this.pendingCards.length
            },
            timelineEvents () {
                const events = this.session?.events || []
                return [...events].sort((a, b) => (a.seq || 0) - (b.seq || 0))
            }
        },
        watch: {
            contextKey: {
                immediate: true,
                handler () {
                    this.resetAndLoad()
                }
            },
            pendingCount: {
                immediate: true,
                handler () {
                    this.syncClockTimer()
                }
            },
            isTaskRunning (running) {
                if (running && !this.session && this.loadError?.type !== 'forbidden') {
                    this.scheduleProbe()
                }
            },
            resolvedRounds: {
                immediate: true,
                handler (rounds, oldRounds) {
                    if (!rounds.length) {
                        this.selectedResolvedRound = null
                        return
                    }
                    const latestRound = rounds[rounds.length - 1]
                    const prevLatestRound = Array.isArray(oldRounds) && oldRounds.length
                        ? oldRounds[oldRounds.length - 1]
                        : 0
                    if (
                        this.selectedResolvedRound !== 'ALL'
                        && (!rounds.includes(Number(this.selectedResolvedRound)) || latestRound > prevLatestRound)
                    ) {
                        this.selectedResolvedRound = latestRound
                    }
                }
            }
        },
        beforeDestroy () {
            this.isDestroyed = true
            this.contextGeneration += 1
            this.requestSeq += 1
            this.closeStopConfirm()
            this.teardownTimersAndStream()
            this.stopClockTimer()
        },
        methods: {
            handleSelectResolvedRound (round) {
                this.selectedResolvedRound = round
            },
            isCurrentContext (gen) {
                return !this.isDestroyed && gen === this.contextGeneration
            },
            syncClockTimer () {
                const shouldRun = !this.isDestroyed && this.pendingCards.length > 0
                if (shouldRun && !this.clockTimer) {
                    this.nowMs = Date.now()
                    this.clockTimer = setInterval(() => {
                        if (this.isDestroyed) {
                            this.stopClockTimer()
                            return
                        }
                        this.nowMs = Date.now()
                    }, 1000)
                } else if (!shouldRun && this.clockTimer) {
                    this.stopClockTimer()
                }
            },
            stopClockTimer () {
                if (this.clockTimer) {
                    clearInterval(this.clockTimer)
                    this.clockTimer = null
                }
            },
            closeStopConfirm () {
                if (this.stopConfirmInstance) {
                    this.stopConfirmInstance.close?.()
                    this.stopConfirmInstance = null
                }
            },
            teardownTimersAndStream () {
                if (this.closeStream) {
                    this.closeStream()
                    this.closeStream = null
                }
                if (this.probeTimer) {
                    clearTimeout(this.probeTimer)
                    this.probeTimer = null
                }
                this.streamStatus = 'idle'
            },
            resetContext () {
                this.contextGeneration += 1
                this.requestSeq += 1
                this.closeStopConfirm()
                this.teardownTimersAndStream()
                this.stopClockTimer()
                this.session = null
                this.initialLoading = false
                this.refreshing = false
                this.loadError = null
                this.unavailableRetryCount = 0
                this.steerText = ''
                this.showSteerInput = false
                this.sendingSteer = false
                this.stopping = false
                this.submittingCardId = ''
                this.selectedResolvedRound = null
                this.showTimeline = false
                this.timelineTouched = false
                this.previewVisible = false
                this.previewAttachmentItem = null
            },
            resetAndLoad () {
                this.resetContext()
                if (!this.buildId || !this.taskId) {
                    this.$emit('toggle', false)
                    this.$emit('pending-change', 0)
                    this.$emit('complete')
                    return
                }
                this.loadSession(false)
            },
            async loadSession (manual = false) {
                const gen = this.contextGeneration
                const seq = ++this.requestSeq
                if (manual) {
                    this.refreshing = true
                    this.unavailableRetryCount = 0
                    this.loadError = null
                } else if (!this.session) {
                    this.initialLoading = true
                }

                try {
                    const detail = await getTaskInteractSession(
                        this.buildId,
                        this.taskId,
                        this.executeCount
                    )
                    if (!this.isCurrentContext(gen) || seq !== this.requestSeq) return
                    this.loadError = null
                    this.unavailableRetryCount = 0
                    this.applySession(detail, gen)
                } catch (err) {
                    if (!this.isCurrentContext(gen) || seq !== this.requestSeq) return
                    const code = extractErrorCode(err)
                    if (code === 404 && !this.session) {
                        this.loadError = null
                        this.$emit('toggle', false)
                        this.$emit('pending-change', 0)
                        if (this.isTaskRunning) this.scheduleProbe()
                        return
                    }
                    const errorInfo = classifyLoadError(err)
                    this.loadError = errorInfo
                    if (!this.session) {
                        this.$emit('toggle', true)
                        this.$emit('pending-change', 0)
                        if (errorInfo.type === 'forbidden') {
                            this.teardownTimersAndStream()
                        } else if (
                            (errorInfo.type === 'unavailable' || this.isTaskRunning)
                            && this.unavailableRetryCount < MAX_UNAVAILABLE_RETRIES
                        ) {
                            this.unavailableRetryCount += 1
                            this.scheduleProbe(4000 * this.unavailableRetryCount)
                        } else {
                            this.teardownTimersAndStream()
                        }
                    } else if (manual) {
                        this.$bkMessage?.({
                            theme: 'error',
                            message: errorInfo.message
                        })
                    }
                } finally {
                    if (this.isCurrentContext(gen) && seq === this.requestSeq) {
                        this.initialLoading = false
                        this.refreshing = false
                        this.$emit('complete')
                    }
                }
            },
            applySession (detail, gen = this.contextGeneration) {
                if (!this.isCurrentContext(gen)) return
                this.session = detail
                const hasSession = Boolean(detail && detail.sessionId)
                const cards = hasSession ? (detail.cards || []) : []
                const pendingCount = cards.filter(c => c.status === 'PENDING').length
                this.$emit('toggle', hasSession)
                this.$emit('pending-change', pendingCount)

                if (hasSession && !this.timelineTouched) {
                    const hasCards = cards.length > 0
                    const hasSummary = Boolean(
                        detail.summary
                            || (detail.summaryMetrics && detail.summaryMetrics.length)
                            || (detail.summaryAttachments && detail.summaryAttachments.length)
                    )
                    this.showTimeline = !hasCards && !hasSummary
                }

                if (hasSession && ACTIVE_STATES.includes(detail.status)) {
                    this.ensureStreamSubscribed(detail, gen)
                } else {
                    this.teardownTimersAndStream()
                    if (!hasSession && this.isTaskRunning) {
                        this.scheduleProbe()
                    }
                }
            },
            scheduleProbe (delayMs = 4000) {
                if (this.isDestroyed || this.probeTimer || this.session) return
                if (this.loadError?.type === 'forbidden') return
                if (!this.isTaskRunning && this.loadError?.type !== 'unavailable') return
                const gen = this.contextGeneration
                this.probeTimer = setTimeout(() => {
                    this.probeTimer = null
                    if (!this.isCurrentContext(gen) || this.session) return
                    if (this.loadError?.type === 'forbidden') return
                    if (this.isTaskRunning || this.loadError?.type === 'unavailable') {
                        this.loadSession(false)
                    }
                }, delayMs)
            },
            ensureStreamSubscribed (detail, gen = this.contextGeneration) {
                if (!this.isCurrentContext(gen) || this.closeStream) return
                const lastSeq = (detail.events || []).reduce(
                    (max, ev) => Math.max(max, Number(ev.seq) || 0),
                    0
                )
                this.closeStream = subscribeTaskUiStream({
                    buildId: this.buildId,
                    taskId: this.taskId,
                    executeCount: this.executeCount,
                    projectId: this.$route?.params?.projectId,
                    initialLastEventId: lastSeq,
                    onStatusChange: status => {
                        if (!this.isCurrentContext(gen)) return
                        const prev = this.streamStatus
                        this.streamStatus = status
                        if (status === 'closed' || status === 'disconnected') {
                            this.closeStream = null
                        }
                        if (status === 'connected' && prev === 'reconnecting') {
                            this.loadSession(false)
                        }
                    },
                    onPermanentClose: () => {
                        if (!this.isCurrentContext(gen)) return
                        this.closeStream = null
                        this.streamStatus = 'disconnected'
                    },
                    onEvent: msg => {
                        if (!this.isCurrentContext(gen)) return
                        this.handleStreamEvent(msg, gen)
                    }
                })
            },
            handleStreamEvent (msg, gen = this.contextGeneration) {
                if (!this.isCurrentContext(gen)) return
                const payload = msg?.data
                if (!payload || typeof payload !== 'object' || !this.session) return
                const seq = Number(payload.seq || msg.id)
                if (Number.isFinite(seq) && seq > 0) {
                    const exists = (this.session.events || []).some(ev => ev.seq === seq)
                    if (!exists) {
                        this.session.events = [
                            ...(this.session.events || []),
                            {
                                seq,
                                direction: payload.direction || 'UP',
                                eventType: payload.eventType || msg.event || 'progress',
                                payload: payload.payload || {},
                                operator: payload.operator || null,
                                createdTimeEpochMs: payload.createdTimeEpochMs || Date.now()
                            }
                        ]
                    }
                }
                const evType = payload.eventType || msg.event
                if (REFRESH_TRIGGER_EVENTS.includes(evType)) {
                    this.loadSession(false).then(() => {
                        if (!this.isCurrentContext(gen)) return
                        if ((evType === 'cards' || evType === 'cards_asked') && this.$refs.scrollBody) {
                            this.$refs.scrollBody.scrollTop = 0
                        }
                    })
                }
            },
            handleCardExpired () {
                if (this.isDestroyed || this.initialLoading || this.refreshing) return
                this.loadSession(false)
                this.$emit('session-change')
            },
            openAttachmentPreview (att) {
                if (!att) return
                if (att.kind === 'LINK') {
                    if (isSafeHttpsUrl(att.url)) {
                        window.open(att.url, '_blank', 'noopener,noreferrer')
                    }
                    return
                }
                this.previewAttachmentItem = att
                this.previewVisible = true
            },
            closeAttachmentPreview () {
                this.previewVisible = false
            },
            toggleTimeline () {
                this.timelineTouched = true
                this.showTimeline = !this.showTimeline
            },
            isValidLink (url) {
                return isSafeHttpsUrl(url)
            },
            formatSize (bytes) {
                return formatFileSize(bytes)
            },
            attachmentKindTag (kind) {
                const key = String(kind || 'BINARY').toUpperCase()
                return KIND_TAG_MAP[key] || 'FILE'
            },
            downloadUrl (att) {
                if (!this.session?.sessionId || !att?.id) return ''
                return getAttachmentDownloadUrl(this.session.sessionId, att.id)
            },
            metricTone (tone) {
                const val = String(tone || 'default').toLowerCase()
                return ['default', 'success', 'warning', 'danger'].includes(val) ? val : 'default'
            },
            async handleSubmitCard ({ cardId, answer }) {
                if (!this.session || this.submittingCardId) return
                const gen = this.contextGeneration
                const targetSessionId = this.session.sessionId
                const remainingBefore = this.pendingCards.filter(c => c.cardId !== cardId).length
                this.submittingCardId = cardId
                try {
                    await submitInteractCard(targetSessionId, cardId, answer)
                    if (!this.isCurrentContext(gen)) return
                    this.$bkMessage?.({
                        theme: 'success',
                        message: remainingBefore > 0
                            ? `已提交，还有 ${remainingBefore} 项待决策`
                            : '全部决策已提交，正在唤醒 Agent'
                    })
                    this.$emit('session-change')
                    await this.loadSession(false)
                } catch (err) {
                    if (!this.isCurrentContext(gen)) return
                    const isConflict = extractErrorCode(err) === 409
                    this.$bkMessage?.({
                        theme: isConflict ? 'warning' : 'error',
                        message: err?.message
                            || (isConflict ? '该决策已被处理或已超时，正在同步最新状态' : '提交决策失败')
                    })
                    if (isConflict) {
                        this.$emit('session-change')
                        await this.loadSession(false)
                    }
                } finally {
                    if (this.isCurrentContext(gen)) {
                        this.submittingCardId = ''
                    }
                }
            },
            async handleSendSteer () {
                const message = this.steerText.trim()
                if (!this.session || !message || this.sendingSteer) return
                const gen = this.contextGeneration
                const targetSessionId = this.session.sessionId
                this.sendingSteer = true
                try {
                    await sendInteractSteer(targetSessionId, message)
                    if (!this.isCurrentContext(gen)) return
                    this.steerText = ''
                    this.$bkMessage?.({ theme: 'success', message: '补充指引已发送' })
                    await this.loadSession(false)
                } catch (err) {
                    if (!this.isCurrentContext(gen)) return
                    this.$bkMessage?.({
                        theme: 'error',
                        message: err?.message || '发送补充指引失败'
                    })
                } finally {
                    if (this.isCurrentContext(gen)) {
                        this.sendingSteer = false
                    }
                }
            },
            handleStopSession () {
                if (!this.session || this.stopping) return
                const targetSessionId = this.session?.sessionId
                const targetGen = this.contextGeneration
                if (!targetSessionId) return
                const doStop = async () => {
                    this.stopConfirmInstance = null
                    if (
                        !this.isCurrentContext(targetGen)
                        || targetSessionId !== this.session?.sessionId
                        || this.stopping
                    ) {
                        return
                    }
                    this.stopping = true
                    try {
                        await stopInteractSession(targetSessionId, '用户在决策面板手动中止')
                        if (!this.isCurrentContext(targetGen)) return
                        this.$bkMessage?.({ theme: 'success', message: '已发送终止指令' })
                        this.$emit('session-change')
                        await this.loadSession(false)
                    } catch (err) {
                        if (!this.isCurrentContext(targetGen)) return
                        this.$bkMessage?.({
                            theme: 'error',
                            message: err?.message || '终止任务失败'
                        })
                    } finally {
                        if (this.isCurrentContext(targetGen)) {
                            this.stopping = false
                        }
                    }
                }
                this.closeStopConfirm()
                if (this.$bkInfo) {
                    this.stopConfirmInstance = this.$bkInfo({
                        type: 'warning',
                        title: '确认终止任务',
                        subTitle: '终止后，未决策的任务将不再执行，已完成的决策会保留在结果页。',
                        confirmFn: doStop,
                        cancelFn: () => {
                            this.stopConfirmInstance = null
                        },
                        closeFn: () => {
                            this.stopConfirmInstance = null
                        }
                    })
                } else {
                    doStop()
                }
            },
            eventLabel (ev) {
                return EVENT_LABELS[ev.eventType] || ev.eventType || '事件'
            },
            isMarkdownEvent (ev) {
                return ev && (ev.eventType === 'progress' || ev.eventType === 'done')
            },
            eventSummary (ev) {
                const p = ev.payload || {}
                if (ev.eventType === 'progress') {
                    const pct = typeof p.percent === 'number' ? ` (${p.percent}%)` : ''
                    return `${p.message || p.step || ''}${pct}`
                }
                if (ev.eventType === 'tool') {
                    return `${p.tool || 'tool'} ${p.status || ''} ${p.summary || ''}`.trim()
                }
                if (ev.eventType === 'steer') {
                    const who = ev.operator ? `[${ev.operator}] ` : ''
                    return `${who}${p.message || ''}`
                }
                if (ev.eventType === 'cards' || ev.eventType === 'cards_asked') {
                    const count = Array.isArray(p.cards) ? p.cards.length : (p.cardCount || '')
                    return `发起第 ${p.roundNo || ''} 轮决策，共 ${count} 张卡片`
                }
                if (ev.eventType === 'card_resolved') {
                    return `${ev.operator || ''} 完成了卡片 ${p.cardId || ''}`
                }
                if (ev.eventType === 'round_completed') {
                    return `第 ${p.roundNo || ''} 轮决策全部完成，恢复执行`
                }
                if (ev.eventType === 'done') {
                    return p.summary || (!p.status ? 'DONE' : '')
                }
                if (ev.eventType === 'stop') {
                    return `${ev.operator || '系统'} 终止了会话${p.reason ? `：${p.reason}` : ''}`
                }
                if (ev.eventType === 'external_link') {
                    return p.embedUrl || '更新外链地址'
                }
                return p.message || p.summary || p.reason || JSON.stringify(p)
            },
            formatTime (epochMs) {
                if (!epochMs) return ''
                const d = new Date(epochMs)
                const pad = n => String(n).padStart(2, '0')
                return `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
            },
            formatDuration (ms) {
                const totalSec = Math.max(0, Math.floor(ms / 1000))
                const h = Math.floor(totalSec / 3600)
                const m = Math.floor((totalSec % 3600) / 60)
                const s = totalSec % 60
                if (h > 0) return `${h}h ${m}m ${s}s`
                if (m > 0) return `${m}m ${s}s`
                return `${s}s`
            }
        }
    }
</script>

<style lang="scss" scoped>
    .interact-decision-panel {
        height: 100%;
        min-height: 0;
        display: flex;
        flex-direction: column;
        background: #f5f7fa;
        color: #313238;
        font-size: 13px;
        box-sizing: border-box;
    }
    .interact-empty,
    .interact-error {
        flex: 1;
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: 8px;
        padding: 24px;
        text-align: center;
        color: #979ba5;
        .empty-title,
        .error-title {
            font-size: 14px;
            color: #313238;
            font-weight: 500;
            margin: 0;
        }
        .empty-sub,
        .error-sub {
            font-size: 12px;
            margin: 0 0 8px;
            max-width: 420px;
        }
    }
    .interact-error.is-forbidden .error-title {
        color: #ea3636;
    }
    .load-error-banner {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        padding: 8px 24px;
        background: #ffeded;
        color: #ea3636;
        font-size: 12px;
        border-bottom: 1px solid #ffcccc;
        flex-shrink: 0;
    }
    .status-banner {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        min-height: 44px;
        padding: 10px 24px;
        background: linear-gradient(
            90deg,
            #f3e8ff 0%,
            #f8f5ff 36%,
            #ffffff 78%,
            #ffffff 100%
        );
        border-bottom: 1px solid #eaebf0;
        flex-shrink: 0;
    }
    .banner-left {
        display: flex;
        align-items: center;
        gap: 10px;
        min-width: 0;
        flex: 1;
        flex-wrap: wrap;
    }
    .banner-ai-icon {
        width: 22px;
        height: 22px;
        display: inline-flex;
        align-items: center;
        justify-content: center;
        flex-shrink: 0;
    }
    .banner-primary-text {
        font-size: 14px;
        font-weight: 700;
        line-height: 22px;
        color: #313238;
        white-space: nowrap;
    }
    .banner-divider {
        width: 1px;
        height: 12px;
        background: #dcdee5;
        flex-shrink: 0;
    }
    .banner-secondary-text {
        font-size: 12px;
        line-height: 20px;
        color: #979ba5;
    }
    .banner-right {
        display: flex;
        align-items: center;
        gap: 10px;
        flex-shrink: 0;
    }
    .external-link-btn {
        font-size: 12px;
        color: #3a84ff;
        text-decoration: none;
        &:hover {
            text-decoration: underline;
        }
    }
    .readonly-tip {
        padding: 8px 24px;
        background: #fff3e1;
        color: #b86200;
        font-size: 12px;
        border-bottom: 1px solid #ffd699;
        flex-shrink: 0;
    }
    .panel-scroll-body {
        flex: 1;
        min-height: 0;
        overflow-y: auto;
        padding: 16px 24px 20px;
    }
    .round-progress-row {
        display: flex;
        align-items: center;
        gap: 10px;
        margin-bottom: 12px;
    }
    .progress-text {
        font-size: 13px;
        font-weight: 700;
        line-height: 20px;
        color: #313238;
        white-space: nowrap;
    }
    .progress-track {
        width: 96px;
        height: 4px;
        border-radius: 2px;
        background: #eaebf0;
        overflow: hidden;
    }
    .progress-fill {
        height: 100%;
        border-radius: 2px;
        background: #3a84ff;
        transition: width 0.25s ease;
    }
    .panel-section {
        margin-bottom: 18px;
        &:last-child {
            margin-bottom: 0;
        }
    }
    .summary-section {
        margin-bottom: 20px;
    }
    .summary-header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        margin-bottom: 12px;
        flex-wrap: wrap;
    }
    .summary-title-group {
        display: flex;
        align-items: center;
        gap: 8px;
    }
    .section-heading {
        margin: 0;
        font-size: 14px;
        font-weight: 700;
        line-height: 22px;
        color: #313238;
    }
    .heading-count {
        font-size: 13px;
        font-weight: 400;
        color: #979ba5;
    }
    .agent-report-pill {
        display: inline-flex;
        align-items: center;
        font-size: 12px;
        line-height: 20px;
        padding: 0 8px;
        border-radius: 10px;
        background: #f0f5ff;
        border: 1px solid #a3c5fd;
        color: #3a84ff;
    }
    .summary-inline-report {
        font-size: 12px;
        line-height: 20px;
        color: #979ba5;
    }
    .quick-att-link {
        border: 0;
        background: transparent;
        padding: 0;
        color: #3a84ff;
        font-size: 12px;
        cursor: pointer;
        text-decoration: none;
        &:hover {
            text-decoration: underline;
        }
    }
    .metrics-grid {
        display: grid;
        grid-template-columns: repeat(auto-fit, minmax(136px, 1fr));
        gap: 12px;
        margin-bottom: 12px;
    }
    .metric-tile {
        background: #ffffff;
        border: 1px solid #eaebf0;
        border-radius: 4px;
        padding: 18px 12px 16px;
        text-align: center;
        box-shadow: 0 1px 2px rgba(25, 25, 41, 0.03);
    }
    .metric-value {
        font-size: 20px;
        font-weight: 700;
        line-height: 28px;
        margin-bottom: 6px;
        word-break: break-word;
        &.tone-default { color: #313238; }
        &.tone-success { color: #2dcb56; }
        &.tone-warning { color: #ff9c01; }
        &.tone-danger { color: #ea3636; }
    }
    .metric-label {
        font-size: 12px;
        line-height: 18px;
        color: #979ba5;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
    .summary-text {
        margin: 0 0 12px;
        padding: 10px 14px;
        border-radius: 4px;
        background: #ffffff;
        border: 1px solid #eaebf0;
        font-size: 12px;
        line-height: 1.6;
        color: #63656e;
    }
    .summary-attachments {
        display: flex;
        flex-direction: column;
        gap: 6px;
    }
    .summary-att-row {
        display: flex;
        align-items: center;
        gap: 8px;
        padding: 7px 12px;
        border-radius: 4px;
        background: #ffffff;
        border: 1px solid #eaebf0;
        font-size: 12px;
        &.is-clickable {
            cursor: pointer;
            transition: border-color 0.15s, background-color 0.15s;
            &:hover {
                border-color: #3a84ff;
                background: #f5f9ff;
            }
        }
    }
    .att-badge {
        font-size: 10px;
        font-weight: 600;
        padding: 1px 5px;
        border-radius: 2px;
        flex-shrink: 0;
        background: #f0f1f5;
        color: #63656e;
        &.kind-markdown { background: #e1ecff; color: #3a84ff; }
        &.kind-code { background: #e4faf0; color: #14a568; }
        &.kind-diff { background: #fff3e1; color: #e57c00; }
        &.kind-image { background: #f3e8ff; color: #7c3aed; }
        &.kind-link { background: #e1ecff; color: #3a84ff; }
    }
    .summary-att-name {
        flex: 1;
        min-width: 0;
        color: #313238;
        font-weight: 500;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
    .summary-att-size {
        color: #979ba5;
        font-size: 11px;
        flex-shrink: 0;
    }
    .summary-att-actions {
        display: flex;
        align-items: center;
        gap: 10px;
        flex-shrink: 0;
    }
    .att-text-btn {
        border: 0;
        background: transparent;
        padding: 0;
        color: #3a84ff;
        font-size: 12px;
        cursor: pointer;
        text-decoration: none;
        &:hover {
            text-decoration: underline;
        }
    }
    .summary-att-link {
        color: #3a84ff;
        text-decoration: none;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
        &:hover {
            text-decoration: underline;
        }
    }
    .summary-att-invalid {
        color: #979ba5;
    }
    .section-bar {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        margin-bottom: 12px;
        flex-wrap: wrap;
        &.is-clickable {
            cursor: pointer;
        }
    }
    .toggle-hint {
        font-size: 12px;
        color: #3a84ff;
    }
    .timeline-section.is-subtle {
        margin-top: 8px;
    }
    .timeline-subtle-toggle {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        border: 0;
        background: transparent;
        padding: 0;
        margin-bottom: 8px;
        color: #979ba5;
        font-size: 12px;
        cursor: pointer;
        &:hover {
            color: #3a84ff;
        }
    }
    .timeline-empty {
        font-size: 12px;
        color: #979ba5;
        padding: 12px 14px;
        background: #ffffff;
        border: 1px solid #eaebf0;
        border-radius: 4px;
    }
    .timeline-list {
        list-style: none;
        padding: 0;
        margin: 0;
        display: flex;
        flex-direction: column;
        gap: 6px;
    }
    .timeline-item {
        display: flex;
        align-items: flex-start;
        gap: 8px;
        padding: 7px 12px;
        border-radius: 4px;
        background: #ffffff;
        border: 1px solid #eaebf0;
        font-size: 12px;
        line-height: 1.5;
        &.ev-steer { border-left: 3px solid #3a84ff; }
        &.ev-cards,
        &.ev-cards_asked { border-left: 3px solid #ff9c01; }
        &.ev-card_resolved,
        &.ev-round_completed { border-left: 3px solid #2dcb56; }
        &.ev-stop,
        &.ev-timeout,
        &.ev-lease_expired { border-left: 3px solid #ea3636; }
    }
    .ev-time {
        color: #979ba5;
        font-family: monospace;
        flex-shrink: 0;
    }
    .ev-tag {
        padding: 0 6px;
        border-radius: 3px;
        background: #f0f1f5;
        color: #63656e;
        flex-shrink: 0;
    }
    .ev-status-tag {
        padding: 0 6px;
        border-radius: 3px;
        background: #f0f1f5;
        color: #63656e;
        font-weight: 600;
        flex-shrink: 0;
        &.is-succeeded { background: #e4faf0; color: #14a568; }
        &.is-failed,
        &.is-lease_expired { background: #ffeded; color: #ea3636; }
    }
    .ev-text {
        flex: 1;
        min-width: 0;
        color: #313238;
        word-break: break-word;
        white-space: pre-wrap;
    }
    .ev-markdown {
        white-space: normal;
        overflow-x: auto;
    }
    .panel-footer {
        display: flex;
        flex-direction: column;
        gap: 10px;
        padding: 12px 24px;
        background: #ffffff;
        border-top: 1px solid #eaebf0;
        flex-shrink: 0;
    }
    .steer-row {
        display: flex;
        align-items: center;
        gap: 10px;
        .steer-input {
            flex: 1;
        }
    }
    .stop-action-row {
        display: flex;
        align-items: center;
        gap: 12px;
        flex-wrap: wrap;
    }
    .stop-task-btn {
        min-width: 78px;
    }
    .stop-hint {
        font-size: 12px;
        color: #979ba5;
    }
    .steer-toggle-btn {
        margin-left: auto;
        border: 0;
        background: transparent;
        padding: 0;
        font-size: 12px;
        color: #979ba5;
        cursor: pointer;
        &:hover {
            color: #3a84ff;
        }
    }
    @media (max-width: 760px) {
        .metrics-grid {
            grid-template-columns: repeat(auto-fit, minmax(120px, 1fr)) !important;
        }
    }
</style>
