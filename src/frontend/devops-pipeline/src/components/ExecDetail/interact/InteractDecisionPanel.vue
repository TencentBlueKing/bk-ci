<template>
    <div class="interact-decision-panel" v-bkloading="{ isLoading: initialLoading }">
        <div v-if="!session && !initialLoading" class="interact-empty">
            <p class="empty-title">当前步骤暂无人机交互会话</p>
            <p class="empty-sub">若该步骤正在启动中，系统会在 Agent 注册会话后自动呈现。</p>
            <bk-button size="small" @click="loadSession(true)">重新检查</bk-button>
        </div>

        <template v-else-if="session">
            <!-- 顶部状态条 -->
            <header class="session-header">
                <div class="session-status-group">
                    <span :class="['session-status-dot', `state-${sessionStateClass}`]" />
                    <span class="session-status-text">{{ sessionStatusLabel }}</span>
                    <span class="session-round-tag">
                        第 {{ displayRound }} / {{ session.maxRounds }} 轮
                    </span>
                    <span v-if="pendingCards.length" class="pending-count-pill">
                        {{ pendingCards.length }} 项待决策
                    </span>
                    <span v-if="isSessionActive" class="stream-badge" :class="`stream-${streamStatus}`">
                        {{ streamStatusLabel }}
                    </span>
                </div>
                <div class="session-actions">
                    <a
                        v-if="session.embedUrl"
                        class="external-link-btn"
                        :href="session.embedUrl"
                        target="_blank"
                        rel="noopener noreferrer"
                    >
                        打开外链工作台
                    </a>
                    <bk-button size="small" :loading="refreshing" @click="loadSession(true)">
                        刷新
                    </bk-button>
                    <bk-button
                        v-if="isSessionActive && session.canOperate"
                        size="small"
                        theme="danger"
                        :loading="stopping"
                        @click="handleStopSession"
                    >
                        中止任务
                    </bk-button>
                </div>
            </header>

            <div v-if="!session.canOperate && pendingCards.length" class="readonly-tip">
                当前账号不在审批人列表中（仅只读查看）。审批人：{{ approverText }}
            </div>

            <div v-if="session.summary" class="session-summary-box">
                <span class="summary-label">阶段总结：</span>
                <span class="summary-text">{{ session.summary }}</span>
            </div>

            <!-- 主滚动区：待决策卡片 + 执行时间线 + 历史卡片 -->
            <div ref="scrollBody" class="panel-scroll-body">
                <!-- 待决策卡片（逐卡步进展示，选完一项自动进入下一项） -->
                <section v-if="activePendingCard" class="panel-section">
                    <div class="section-header-row">
                        <h4 class="section-title">
                            <span>待决策卡片</span>
                            <span v-if="pendingCards.length > 1" class="step-progress-text">
                                第 {{ activePendingIndex + 1 }} / {{ pendingCards.length }} 项
                            </span>
                            <span v-if="currentRoundTotalCount > 1" class="round-progress-hint">
                                （本轮已完成 {{ currentRoundResolvedCount }} / {{ currentRoundTotalCount }}）
                            </span>
                        </h4>
                        <div v-if="pendingCards.length > 1" class="card-stepper-nav">
                            <bk-button
                                size="small"
                                :disabled="activePendingIndex <= 0"
                                @click="stepPendingCard(-1)"
                            >
                                上一项
                            </bk-button>
                            <bk-button
                                size="small"
                                :disabled="activePendingIndex >= pendingCards.length - 1"
                                @click="stepPendingCard(1)"
                            >
                                下一项
                            </bk-button>
                        </div>
                    </div>

                    <div v-if="pendingCards.length > 1" class="card-stepper-tabs">
                        <button
                            v-for="(item, idx) in pendingCards"
                            :key="item.cardId"
                            type="button"
                            :class="['stepper-tab', {
                                'is-active': item.cardId === activePendingCard.cardId,
                                'is-high-risk': item.riskLevel === 'HIGH'
                            }]"
                            :title="item.title"
                            @click="selectPendingCard(item.cardId, idx)"
                        >
                            <span class="stepper-index">{{ idx + 1 }}</span>
                            <span class="stepper-title">{{ item.title }}</span>
                        </button>
                    </div>

                    <InteractCardItem
                        :key="activePendingCard.cardId"
                        :card="activePendingCard"
                        :can-operate="session.canOperate"
                        :submitting="submittingCardId === activePendingCard.cardId"
                        :now-ms="nowMs"
                        @submit="handleSubmitCard"
                    />
                </section>

                <!-- 实时动态时间线 -->
                <section class="panel-section">
                    <h4 class="section-title">实时交互动态（{{ timelineEvents.length }}）</h4>
                    <div v-if="!timelineEvents.length" class="timeline-empty">
                        暂无事件，等待 Agent 上报进展...
                    </div>
                    <ul v-else class="timeline-list">
                        <li
                            v-for="ev in timelineEvents"
                            :key="ev.seq"
                            :class="['timeline-item', `ev-${ev.eventType}`]"
                        >
                            <span class="ev-time">{{ formatTime(ev.createdTimeEpochMs) }}</span>
                            <span class="ev-tag">{{ eventLabel(ev) }}</span>
                            <span class="ev-text">{{ eventSummary(ev) }}</span>
                        </li>
                    </ul>
                </section>

                <!-- 历史已决卡片 -->
                <section v-if="historyCards.length" class="panel-section">
                    <h4 class="section-title clickable" @click="showHistoryCards = !showHistoryCards">
                        <span>历史卡片记录（{{ historyCards.length }}）</span>
                        <span class="toggle-hint">{{ showHistoryCards ? '收起' : '展开' }}</span>
                    </h4>
                    <template v-if="showHistoryCards">
                        <InteractCardItem
                            v-for="card in historyCards"
                            :key="card.cardId"
                            :card="card"
                            :can-operate="false"
                            :now-ms="nowMs"
                        />
                    </template>
                </section>
            </div>

            <!-- 底部运行中插话（steer）控制栏 -->
            <footer v-if="isSessionActive && session.canOperate" class="steer-bar">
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
            </footer>
        </template>
    </div>
</template>

<script>
    import InteractCardItem from './InteractCardItem.vue'
    import {
        getTaskInteractSession,
        sendInteractSteer,
        stopInteractSession,
        submitInteractCard,
        subscribeTaskUiStream
    } from './api'

    const ACTIVE_STATES = ['RUNNING', 'WAITING']
    const STATUS_LABELS = {
        RUNNING: 'Agent 执行中',
        WAITING: '等待人工决策',
        SUCCEEDED: '已完成',
        FAILED: '执行失败',
        CANCELED: '已中止',
        LEASE_EXPIRED: '会话租约过期'
    }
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

    export default {
        name: 'InteractDecisionPanel',
        components: {
            InteractCardItem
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
                submittingCardId: '',
                activePendingCardId: '',
                lastPendingIndex: 0,
                steerText: '',
                sendingSteer: false,
                stopping: false,
                showHistoryCards: false,
                streamStatus: 'idle',
                nowMs: Date.now(),
                closeStream: null,
                probeTimer: null,
                clockTimer: null,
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
            sessionStateClass () {
                return String(this.session?.status || 'idle').toLowerCase()
            },
            sessionStatusLabel () {
                return STATUS_LABELS[this.session?.status] || this.session?.status || '-'
            },
            streamStatusLabel () {
                const map = {
                    connected: '实时连接中',
                    reconnecting: '重连中...',
                    disconnected: '连接已断开'
                }
                return map[this.streamStatus] || ''
            },
            approverText () {
                const list = this.session?.approvers || []
                return list.length ? list.join(', ') : '未配置'
            },
            pendingCards () {
                return (this.session?.cards || []).filter(c => c.status === 'PENDING')
            },
            activePendingIndex () {
                if (!this.pendingCards.length) return -1
                const idx = this.pendingCards.findIndex(c => c.cardId === this.activePendingCardId)
                return idx >= 0 ? idx : 0
            },
            activePendingCard () {
                if (!this.pendingCards.length) return null
                return this.pendingCards[this.activePendingIndex] || this.pendingCards[0]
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
            displayRound () {
                const base = Number(this.session?.currentRound) || 0
                return this.pendingCards.reduce(
                    (max, card) => Math.max(max, Number(card.roundNo) || 0),
                    base
                )
            },
            historyCards () {
                return (this.session?.cards || []).filter(c => c.status !== 'PENDING')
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
            isTaskRunning (running) {
                if (running && !this.session) {
                    this.scheduleProbe()
                }
            },
            pendingCards: {
                immediate: true,
                handler (list) {
                    this.syncActivePendingCard(list)
                }
            }
        },
        mounted () {
            this.clockTimer = setInterval(() => {
                this.nowMs = Date.now()
            }, 1000)
        },
        beforeDestroy () {
            this.teardownTimersAndStream()
            if (this.clockTimer) {
                clearInterval(this.clockTimer)
                this.clockTimer = null
            }
        },
        methods: {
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
            resetAndLoad () {
                this.teardownTimersAndStream()
                this.session = null
                this.activePendingCardId = ''
                this.lastPendingIndex = 0
                this.showHistoryCards = false
                this.$emit('toggle', false)
                this.$emit('pending-change', 0)
                if (!this.buildId || !this.taskId) {
                    this.$emit('complete')
                    return
                }
                this.loadSession(false)
            },
            syncActivePendingCard (list = this.pendingCards) {
                if (!list || !list.length) {
                    this.activePendingCardId = ''
                    this.lastPendingIndex = 0
                    return
                }
                const existingIdx = list.findIndex(c => c.cardId === this.activePendingCardId)
                if (existingIdx >= 0) {
                    this.lastPendingIndex = existingIdx
                    return
                }
                const nextIdx = Math.min(Math.max(this.lastPendingIndex, 0), list.length - 1)
                this.lastPendingIndex = nextIdx
                this.activePendingCardId = list[nextIdx].cardId
            },
            selectPendingCard (cardId, idx) {
                this.activePendingCardId = cardId
                this.lastPendingIndex = idx
            },
            stepPendingCard (delta) {
                const total = this.pendingCards.length
                if (total <= 1) return
                const targetIdx = Math.min(total - 1, Math.max(0, this.activePendingIndex + delta))
                const target = this.pendingCards[targetIdx]
                if (target) {
                    this.selectPendingCard(target.cardId, targetIdx)
                }
            },
            async loadSession (manual = false) {
                const seq = ++this.requestSeq
                if (manual) this.refreshing = true
                else if (!this.session) this.initialLoading = true

                try {
                    const detail = await getTaskInteractSession(
                        this.buildId,
                        this.taskId,
                        this.executeCount
                    )
                    if (seq !== this.requestSeq) return
                    this.applySession(detail)
                } catch (_) {
                    if (seq !== this.requestSeq) return
                    if (!this.session) {
                        this.$emit('toggle', false)
                        this.$emit('pending-change', 0)
                        if (this.isTaskRunning) this.scheduleProbe()
                    }
                } finally {
                    if (seq === this.requestSeq) {
                        this.initialLoading = false
                        this.refreshing = false
                        this.$emit('complete')
                    }
                }
            },
            applySession (detail) {
                this.session = detail
                const hasSession = Boolean(detail && detail.sessionId)
                const pendingCount = hasSession
                    ? (detail.cards || []).filter(c => c.status === 'PENDING').length
                    : 0
                this.$emit('toggle', hasSession)
                this.$emit('pending-change', pendingCount)

                if (hasSession && ACTIVE_STATES.includes(detail.status)) {
                    this.ensureStreamSubscribed(detail)
                } else {
                    this.teardownTimersAndStream()
                    if (!hasSession && this.isTaskRunning) {
                        this.scheduleProbe()
                    }
                }
            },
            scheduleProbe () {
                if (this.probeTimer || this.session || !this.isTaskRunning) return
                this.probeTimer = setTimeout(() => {
                    this.probeTimer = null
                    if (!this.session && this.isTaskRunning) {
                        this.loadSession(false)
                    }
                }, 4000)
            },
            ensureStreamSubscribed (detail) {
                if (this.closeStream) return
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
                        const prev = this.streamStatus
                        this.streamStatus = status
                        if (status === 'connected' && prev === 'reconnecting') {
                            this.loadSession(false)
                        }
                    },
                    onEvent: msg => {
                        this.handleStreamEvent(msg)
                    }
                })
            },
            handleStreamEvent (msg) {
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
                        if ((evType === 'cards' || evType === 'cards_asked') && this.$refs.scrollBody) {
                            this.$refs.scrollBody.scrollTop = 0
                        }
                    })
                }
            },
            async handleSubmitCard ({ cardId, answer }) {
                if (!this.session || this.submittingCardId) return
                const remainingBefore = this.pendingCards.filter(c => c.cardId !== cardId).length
                this.submittingCardId = cardId
                try {
                    await submitInteractCard(this.session.sessionId, cardId, answer)
                    this.$bkMessage?.({
                        theme: 'success',
                        message: remainingBefore > 0
                            ? `已提交，已切换至下一项决策（剩余 ${remainingBefore} 项）`
                            : '全部决策已提交，正在唤醒 Agent'
                    })
                    await this.loadSession(false)
                    if (this.$refs.scrollBody) {
                        this.$refs.scrollBody.scrollTop = 0
                    }
                } catch (err) {
                    this.$bkMessage?.({
                        theme: 'error',
                        message: err?.message || '提交决策失败'
                    })
                } finally {
                    this.submittingCardId = ''
                }
            },
            async handleSendSteer () {
                const message = this.steerText.trim()
                if (!this.session || !message || this.sendingSteer) return
                this.sendingSteer = true
                try {
                    await sendInteractSteer(this.session.sessionId, message)
                    this.steerText = ''
                    this.$bkMessage?.({ theme: 'success', message: '补充指引已发送' })
                    await this.loadSession(false)
                } catch (err) {
                    this.$bkMessage?.({
                        theme: 'error',
                        message: err?.message || '发送补充指引失败'
                    })
                } finally {
                    this.sendingSteer = false
                }
            },
            handleStopSession () {
                if (!this.session || this.stopping) return
                const doStop = async () => {
                    this.stopping = true
                    try {
                        await stopInteractSession(this.session.sessionId, '用户在决策面板手动中止')
                        this.$bkMessage?.({ theme: 'success', message: '已发送中止指令' })
                        await this.loadSession(false)
                    } catch (err) {
                        this.$bkMessage?.({
                            theme: 'error',
                            message: err?.message || '中止任务失败'
                        })
                    } finally {
                        this.stopping = false
                    }
                }
                if (this.$bkInfo) {
                    this.$bkInfo({
                        type: 'warning',
                        title: '确认中止交互会话',
                        subTitle: '中止后所有待审批卡片将被取消，Agent 将收到停止信号。',
                        confirmFn: doStop
                    })
                } else {
                    doStop()
                }
            },
            eventLabel (ev) {
                return EVENT_LABELS[ev.eventType] || ev.eventType || '事件'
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
                    return `${p.status || 'DONE'}${p.summary ? `: ${p.summary}` : ''}`
                }
                if (ev.eventType === 'stop') {
                    return `${ev.operator || '系统'} 中止了会话${p.reason ? `：${p.reason}` : ''}`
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
    .interact-empty {
        flex: 1;
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: 8px;
        color: #979ba5;
        .empty-title { font-size: 14px; color: #313238; font-weight: 500; margin: 0; }
        .empty-sub { font-size: 12px; margin: 0 0 8px; }
    }
    .session-header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        padding: 12px 24px 12px 20px;
        background: #ffffff;
        border-bottom: 1px solid #dcdee5;
        flex-shrink: 0;
        flex-wrap: wrap;
    }
    .session-status-group {
        display: flex;
        align-items: center;
        gap: 10px;
        flex-wrap: wrap;
    }
    .session-status-dot {
        width: 8px;
        height: 8px;
        border-radius: 50%;
        &.state-running { background: #3a84ff; }
        &.state-waiting { background: #ff9c01; }
        &.state-succeeded { background: #2dcb56; }
        &.state-failed,
        &.state-lease_expired { background: #ea3636; }
        &.state-canceled { background: #979ba5; }
    }
    .session-status-text {
        font-weight: 600;
        color: #313238;
    }
    .session-round-tag {
        font-size: 12px;
        padding: 1px 8px;
        border-radius: 10px;
        background: #f0f1f5;
        color: #63656e;
    }
    .pending-count-pill {
        font-size: 12px;
        padding: 1px 8px;
        border-radius: 10px;
        background: #fff3e1;
        color: #e57c00;
        font-weight: 600;
    }
    .stream-badge {
        font-size: 12px;
        &.stream-connected { color: #14a568; }
        &.stream-reconnecting { color: #e57c00; }
        &.stream-disconnected { color: #979ba5; }
    }
    .session-actions {
        display: flex;
        align-items: center;
        gap: 8px;
        flex-shrink: 0;
    }
    .external-link-btn {
        font-size: 12px;
        color: #3a84ff;
        text-decoration: none;
        &:hover { text-decoration: underline; }
    }
    .readonly-tip {
        padding: 8px 20px;
        background: #fff3e1;
        color: #b86200;
        font-size: 12px;
        border-bottom: 1px solid #ffd699;
        flex-shrink: 0;
    }
    .session-summary-box {
        padding: 10px 20px;
        background: #f0f5ff;
        border-bottom: 1px solid #d6e4ff;
        font-size: 12px;
        flex-shrink: 0;
        .summary-label { color: #3a84ff; font-weight: 600; }
        .summary-text { color: #313238; white-space: pre-wrap; }
    }
    .panel-scroll-body {
        flex: 1;
        min-height: 0;
        overflow-y: auto;
        padding: 16px 20px;
    }
    .panel-section {
        margin-bottom: 18px;
    }
    .section-header-row {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        margin-bottom: 10px;
        flex-wrap: wrap;
        .section-title {
            margin: 0;
            justify-content: flex-start;
            gap: 8px;
        }
    }
    .step-progress-text {
        font-size: 12px;
        font-weight: 600;
        color: #3a84ff;
        padding: 1px 8px;
        border-radius: 10px;
        background: #e1ecff;
    }
    .round-progress-hint {
        font-size: 12px;
        font-weight: 400;
        color: #979ba5;
    }
    .card-stepper-nav {
        display: flex;
        align-items: center;
        gap: 6px;
        flex-shrink: 0;
    }
    .card-stepper-tabs {
        display: flex;
        align-items: center;
        gap: 6px;
        flex-wrap: wrap;
        margin-bottom: 10px;
    }
    .stepper-tab {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        max-width: 240px;
        padding: 4px 10px;
        border-radius: 4px;
        border: 1px solid #dcdee5;
        background: #ffffff;
        color: #63656e;
        font-size: 12px;
        cursor: pointer;
        transition: border-color 0.15s, background-color 0.15s, color 0.15s;
        &:hover {
            border-color: #3a84ff;
            color: #3a84ff;
        }
        &.is-active {
            border-color: #3a84ff;
            background: #f0f5ff;
            color: #3a84ff;
            font-weight: 600;
            .stepper-index {
                background: #3a84ff;
                color: #ffffff;
            }
        }
        &.is-high-risk {
            border-color: #f5b5b5;
            .stepper-index {
                background: #ea3636;
                color: #ffffff;
            }
        }
    }
    .stepper-index {
        width: 16px;
        height: 16px;
        line-height: 16px;
        text-align: center;
        border-radius: 50%;
        background: #f0f1f5;
        color: #63656e;
        font-size: 11px;
        flex-shrink: 0;
    }
    .stepper-title {
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
    .section-title {
        font-size: 13px;
        font-weight: 600;
        color: #313238;
        margin: 0 0 10px;
        display: flex;
        align-items: center;
        justify-content: space-between;
        &.clickable { cursor: pointer; }
        .toggle-hint { font-size: 12px; font-weight: 400; color: #3a84ff; }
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
    .ev-text {
        color: #313238;
        word-break: break-word;
        white-space: pre-wrap;
    }
    .steer-bar {
        display: flex;
        align-items: center;
        gap: 10px;
        padding: 10px 64px 10px 20px;
        background: #ffffff;
        border-top: 1px solid #dcdee5;
        flex-shrink: 0;
        .steer-input { flex: 1; }
    }
</style>
