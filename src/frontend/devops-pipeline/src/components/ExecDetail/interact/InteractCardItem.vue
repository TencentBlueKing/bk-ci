<template>
    <div :class="['interact-card', `risk-${riskClass}`, `status-${statusClass}`]">
        <header class="interact-card-header">
            <div class="card-title-row">
                <span v-if="showRiskBadge" :class="['risk-badge', `risk-${riskClass}`]">{{ riskLabel }}</span>
                <span class="type-badge">{{ typeLabel }}</span>
                <span class="card-title">{{ card.title }}</span>
            </div>
            <div class="card-meta">
                <span v-if="isPending && countdownText" class="countdown-tag">
                    {{ countdownText }}
                </span>
                <span :class="['status-tag', `status-${statusClass}`]">{{ statusLabel }}</span>
            </div>
        </header>

        <p v-if="card.description" class="card-description">{{ card.description }}</p>

        <div v-if="isHighRisk && isPending" class="high-risk-banner">
            <i class="devops-icon icon-exclamation-triangle-shape" />
            <span>高风险操作：仅支持在平台内显式审批，提交前请再次确认影响范围。</span>
        </div>

        <!-- 1. SINGLE_CHOICE -->
        <div v-if="card.cardType === 'SINGLE_CHOICE'" class="card-body">
            <div class="choice-list">
                <div
                    v-for="opt in choiceOptions"
                    :key="opt.id"
                    :class="['choice-option', {
                        'is-selected': selectedId === opt.id,
                        'is-disabled': !canSubmit
                    }]"
                    @click="selectOption(opt.id)"
                >
                    <div class="choice-option-head">
                        <span class="radio-dot" :class="{ checked: selectedId === opt.id }" />
                        <span class="choice-label">{{ opt.label }}</span>
                        <span v-if="opt.recommended" class="recommend-tag">推荐</span>
                    </div>
                    <p v-if="opt.desc" class="choice-desc">{{ opt.desc }}</p>
                </div>
            </div>
            <div v-if="allowCustomNote && isPending" class="field-block">
                <bk-input
                    v-model="customNote"
                    type="textarea"
                    :rows="2"
                    :disabled="!canSubmit"
                    placeholder="可选：补充说明或注意事项"
                />
            </div>
            <div v-if="!isPending && card.answer && card.answer.customNote" class="resolved-note">
                补充说明：{{ card.answer.customNote }}
            </div>
            <div v-if="isPending" class="card-actions">
                <bk-button
                    theme="primary"
                    size="small"
                    :loading="submitting"
                    :disabled="!canSubmit || !selectedId"
                    @click="submitSingleChoice"
                >
                    确认选择
                </bk-button>
            </div>
        </div>

        <!-- 2. CONFIRM -->
        <div v-else-if="card.cardType === 'CONFIRM'" class="card-body">
            <div v-if="impactSummary" class="impact-box">
                <span class="impact-label">影响范围：</span>
                <span class="impact-text">{{ impactSummary }}</span>
            </div>

            <template v-if="isPending">
                <div class="field-block">
                    <bk-input
                        v-model="confirmNote"
                        type="textarea"
                        :rows="2"
                        :disabled="!canSubmit"
                        :placeholder="confirmNotePlaceholder"
                    />
                </div>
                <div class="card-actions">
                    <bk-button
                        :theme="isHighRisk ? 'danger' : 'primary'"
                        size="small"
                        :loading="submitting"
                        :disabled="!canSubmit"
                        @click="handleConfirmClick('APPROVE')"
                    >
                        {{ confirmLabel }}
                    </bk-button>
                    <bk-button
                        v-if="allowRevise"
                        theme="default"
                        size="small"
                        :loading="submitting"
                        :disabled="!canSubmit"
                        @click="handleConfirmClick('REVISE')"
                    >
                        修改意见
                    </bk-button>
                    <bk-button
                        theme="default"
                        size="small"
                        :loading="submitting"
                        :disabled="!canSubmit"
                        @click="handleConfirmClick('REJECT')"
                    >
                        {{ rejectLabel }}
                    </bk-button>
                </div>
            </template>

            <div v-else class="resolved-summary">
                <span>审批结果：<strong>{{ resolvedDecisionLabel }}</strong></span>
                <span v-if="card.answer && card.answer.note" class="resolved-note-inline">
                    （{{ card.answer.note }}）
                </span>
            </div>
        </div>

        <!-- 3. FREE_TEXT -->
        <div v-else-if="card.cardType === 'FREE_TEXT'" class="card-body">
            <template v-if="isPending">
                <bk-input
                    v-model="freeText"
                    :type="isSensitive ? 'password' : 'textarea'"
                    :rows="isSensitive ? undefined : 3"
                    :maxlength="freeTextMaxLength"
                    :disabled="!canSubmit"
                    :placeholder="freeTextPlaceholder"
                />
                <div class="field-counter">
                    <span>{{ freeText.length }} / {{ freeTextMaxLength }}</span>
                </div>
                <div class="card-actions">
                    <bk-button
                        theme="primary"
                        size="small"
                        :loading="submitting"
                        :disabled="!canSubmit || (freeTextRequired && !freeText.trim())"
                        @click="submitFreeText('REPLY')"
                    >
                        {{ isChatCard ? '发送回复' : '提交内容' }}
                    </bk-button>
                    <bk-button
                        v-if="allowFinishChat"
                        theme="default"
                        size="small"
                        :loading="submitting"
                        :disabled="!canSubmit"
                        @click="submitFreeText('FINISH')"
                    >
                        结束对话
                    </bk-button>
                </div>
            </template>
            <div v-else class="resolved-summary">
                <template v-if="isFinishedChatAnswer">
                    <span>已结束对话</span>
                    <span v-if="card.answer && card.answer.text" class="resolved-note-inline">
                        （{{ resolvedFreeText }}）
                    </span>
                </template>
                <template v-else>
                    <span>{{ isChatCard ? '已回复：' : '已提交内容：' }}</span>
                    <span class="resolved-text">{{ resolvedFreeText }}</span>
                </template>
            </div>
        </div>

        <!-- 4. PLAN_REVIEW -->
        <div v-else-if="card.cardType === 'PLAN_REVIEW'" class="card-body">
            <div class="plan-list">
                <label
                    v-for="item in planItems"
                    :key="item.id"
                    :class="['plan-item', { 'is-high-risk': item.highRisk, 'is-disabled': !canSubmit }]"
                >
                    <input
                        type="checkbox"
                        class="plan-checkbox"
                        :value="item.id"
                        v-model="checkedIds"
                        :disabled="!canSubmit"
                    />
                    <div class="plan-item-content">
                        <div class="plan-item-head">
                            <span class="plan-item-title">{{ item.title }}</span>
                            <span v-if="item.highRisk" class="risk-badge risk-high">高危项</span>
                        </div>
                        <p v-if="item.detail" class="plan-item-detail">{{ item.detail }}</p>
                    </div>
                </label>
            </div>
            <div v-if="isPending" class="field-block">
                <bk-input
                    v-model="planNote"
                    type="textarea"
                    :rows="2"
                    :disabled="!canSubmit"
                    placeholder="可选：对执行计划的补充要求"
                />
            </div>
            <div v-else-if="card.answer && card.answer.note" class="resolved-note">
                补充要求：{{ card.answer.note }}
            </div>
            <div v-if="isPending" class="card-actions">
                <bk-button
                    theme="primary"
                    size="small"
                    :loading="submitting"
                    :disabled="!canSubmit"
                    @click="submitPlanReview"
                >
                    确认计划（已选 {{ checkedIds.length }}/{{ planItems.length }} 项）
                </bk-button>
            </div>
        </div>

        <footer v-if="!isPending" class="interact-card-footer">
            <span v-if="card.operator">处理人：{{ card.operator }}</span>
            <span v-if="card.resolvedTimeEpochMs">时间：{{ formatTime(card.resolvedTimeEpochMs) }}</span>
        </footer>
    </div>
</template>

<script>
    const RISK_LABEL_MAP = {
        LOW: '低风险',
        MEDIUM: '中风险',
        HIGH: '高风险'
    }
    const TYPE_LABEL_MAP = {
        SINGLE_CHOICE: '单项决策',
        CONFIRM: '执行确认',
        FREE_TEXT: '文本输入',
        PLAN_REVIEW: '计划审查'
    }
    const STATUS_LABEL_MAP = {
        PENDING: '待决策',
        RESOLVED: '已完成',
        EXPIRED: '已超时',
        CANCELED: '已取消'
    }
    const DECISION_LABEL_MAP = {
        APPROVE: '已批准',
        REJECT: '已拒绝',
        REVISE: '需修改'
    }

    export default {
        name: 'InteractCardItem',
        props: {
            card: {
                type: Object,
                required: true
            },
            canOperate: {
                type: Boolean,
                default: false
            },
            submitting: {
                type: Boolean,
                default: false
            },
            nowMs: {
                type: Number,
                default: () => Date.now()
            }
        },
        data () {
            return {
                selectedId: '',
                customNote: '',
                confirmNote: '',
                freeText: '',
                checkedIds: [],
                planNote: ''
            }
        },
        computed: {
            schema () {
                return this.card.schema || {}
            },
            isPending () {
                return this.card.status === 'PENDING'
            },
            isHighRisk () {
                return this.card.riskLevel === 'HIGH'
            },
            canSubmit () {
                return this.isPending && this.canOperate && !this.submitting
            },
            showRiskBadge () {
                return Boolean(this.card.riskLevel && this.card.riskLevel !== 'NONE')
            },
            isChatCard () {
                return this.card.cardType === 'FREE_TEXT' && !this.showRiskBadge && !this.isSensitive
            },
            riskClass () {
                return String(this.card.riskLevel || 'LOW').toLowerCase()
            },
            statusClass () {
                return String(this.card.status || 'PENDING').toLowerCase()
            },
            riskLabel () {
                return RISK_LABEL_MAP[this.card.riskLevel] || this.card.riskLevel
            },
            typeLabel () {
                if (this.isChatCard) return '对话回复'
                return TYPE_LABEL_MAP[this.card.cardType] || this.card.cardType
            },
            statusLabel () {
                return STATUS_LABEL_MAP[this.card.status] || this.card.status
            },
            countdownText () {
                if (!this.isPending || !this.card.expireAtEpochMs) return ''
                const remainSec = Math.max(0, Math.floor((this.card.expireAtEpochMs - this.nowMs) / 1000))
                if (remainSec <= 0) return '即将超时'
                const mins = Math.floor(remainSec / 60)
                const secs = remainSec % 60
                return mins > 0 ? `剩余 ${mins}分${secs}秒` : `剩余 ${secs}秒`
            },
            choiceOptions () {
                return Array.isArray(this.schema.options) ? this.schema.options : []
            },
            allowCustomNote () {
                return Boolean(this.schema.allowCustomNote)
            },
            confirmLabel () {
                return this.schema.confirmLabel || '确认执行'
            },
            rejectLabel () {
                return this.schema.rejectLabel || '拒绝'
            },
            allowRevise () {
                if (this.isHighRisk) return false
                return this.schema.allowRevise !== false
            },
            requireReasonOnReject () {
                return Boolean(this.schema.requireReasonOnReject)
            },
            impactSummary () {
                return this.schema.impactSummary || ''
            },
            confirmNotePlaceholder () {
                if (this.requireReasonOnReject) return '拒绝或提出修改意见时请填写说明'
                return '可选：填写审批备注或修改意见'
            },
            resolvedDecisionLabel () {
                const decision = this.card.answer?.decision
                return DECISION_LABEL_MAP[decision] || decision || '-'
            },
            freeTextPlaceholder () {
                if (this.schema.placeholder) return this.schema.placeholder
                return this.isChatCard ? '请输入你想对 AI 说的话...' : '请输入内容'
            },
            freeTextRequired () {
                return this.schema.required !== false
            },
            freeTextMaxLength () {
                return Number(this.schema.maxLength) || 4000
            },
            isSensitive () {
                return Boolean(this.schema.sensitive)
            },
            allowFinishChat () {
                return Boolean(this.schema.allowFinish)
            },
            isFinishedChatAnswer () {
                return this.card.answer?.action === 'FINISH'
            },
            resolvedFreeText () {
                const raw = this.card.answer?.text
                if (!raw) return '-'
                return this.isSensitive ? '******（敏感信息已隐藏）' : raw
            },
            planItems () {
                return Array.isArray(this.schema.items) ? this.schema.items : []
            }
        },
        watch: {
            card: {
                immediate: true,
                handler () {
                    this.syncFromCard()
                }
            }
        },
        methods: {
            syncFromCard () {
                const ans = this.card.answer || {}
                if (this.card.cardType === 'SINGLE_CHOICE') {
                    if (ans.selectedId) {
                        this.selectedId = ans.selectedId
                    } else if (!this.selectedId) {
                        const rec = this.choiceOptions.find(opt => opt.recommended)
                        this.selectedId = rec ? rec.id : ''
                    }
                    if (ans.customNote) this.customNote = ans.customNote
                } else if (this.card.cardType === 'PLAN_REVIEW') {
                    if (Array.isArray(ans.checkedIds)) {
                        this.checkedIds = [...ans.checkedIds]
                    } else if (!this.checkedIds.length && this.isPending) {
                        // 高风险项服务端强制 defaultChecked=false，前端同样严格不默认勾选
                        this.checkedIds = this.planItems
                            .filter(item => !item.highRisk && item.defaultChecked !== false)
                            .map(item => item.id)
                    }
                } else if (this.card.cardType === 'FREE_TEXT' && ans.text) {
                    this.freeText = ans.text
                }
            },
            selectOption (id) {
                if (!this.canSubmit) return
                this.selectedId = id
            },
            submitSingleChoice () {
                if (!this.selectedId) return
                const answer = { selectedId: this.selectedId }
                if (this.allowCustomNote && this.customNote.trim()) {
                    answer.customNote = this.customNote.trim()
                }
                this.emitSubmit(answer)
            },
            handleConfirmClick (decision) {
                const note = this.confirmNote.trim()
                if (decision === 'REVISE' && !note) {
                    this.$bkMessage?.({ theme: 'warning', message: '请先填写修改意见' })
                    return
                }
                if (decision === 'REJECT' && this.requireReasonOnReject && !note) {
                    this.$bkMessage?.({ theme: 'warning', message: '拒绝该操作必须填写原因' })
                    return
                }
                const doSubmit = () => {
                    const answer = { decision }
                    if (note) answer.note = note
                    this.emitSubmit(answer)
                }
                if (this.isHighRisk && decision === 'APPROVE' && this.$bkInfo) {
                    this.$bkInfo({
                        type: 'warning',
                        title: '二次确认高风险操作',
                        subTitle: `确定批准「${this.card.title}」并继续执行吗？`,
                        confirmFn: doSubmit
                    })
                    return
                }
                doSubmit()
            },
            submitFreeText (action = 'REPLY') {
                const text = this.freeText
                if (action !== 'FINISH' && this.freeTextRequired && !text.trim()) {
                    this.$bkMessage?.({ theme: 'warning', message: '请输入内容后再提交' })
                    return
                }
                const answer = { text }
                if (this.allowFinishChat) {
                    answer.action = action
                }
                this.emitSubmit(answer)
            },
            submitPlanReview () {
                const selectedHighRisk = this.planItems.filter(
                    item => item.highRisk && this.checkedIds.includes(item.id)
                )
                const doSubmit = () => {
                    const answer = { checkedIds: [...this.checkedIds] }
                    if (this.planNote.trim()) answer.note = this.planNote.trim()
                    this.emitSubmit(answer)
                }
                if (selectedHighRisk.length && this.$bkInfo) {
                    this.$bkInfo({
                        type: 'warning',
                        title: '包含高危变更项',
                        subTitle: `已勾选 ${selectedHighRisk.length} 个高危项，确定按此计划继续执行？`,
                        confirmFn: doSubmit
                    })
                    return
                }
                doSubmit()
            },
            emitSubmit (answer) {
                this.$emit('submit', {
                    cardId: this.card.cardId,
                    answer
                })
            },
            formatTime (epochMs) {
                if (!epochMs) return ''
                const d = new Date(epochMs)
                const pad = n => String(n).padStart(2, '0')
                return `${pad(d.getMonth() + 1)}-${pad(d.getDate())} `
                    + `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
            }
        }
    }
</script>

<style lang="scss" scoped>
    .interact-card {
        background: #ffffff;
        border: 1px solid #dcdee5;
        border-radius: 6px;
        padding: 16px 18px;
        margin-bottom: 12px;
        color: #313238;
        box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
        &.risk-high.status-pending {
            border-color: #f59c9c;
            box-shadow: 0 0 0 1px rgba(234, 54, 54, 0.12);
        }
        &.status-resolved {
            background: #fafbfd;
        }
    }
    .interact-card-header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        margin-bottom: 10px;
    }
    .card-title-row {
        display: flex;
        align-items: center;
        gap: 8px;
        min-width: 0;
        flex-wrap: wrap;
    }
    .card-title {
        font-size: 14px;
        font-weight: 600;
        color: #313238;
    }
    .risk-badge {
        font-size: 11px;
        padding: 1px 6px;
        border-radius: 3px;
        font-weight: 600;
        &.risk-low { background: #e4faf0; color: #14a568; }
        &.risk-medium { background: #fff3e1; color: #e57c00; }
        &.risk-high { background: #ffeded; color: #ea3636; }
    }
    .type-badge {
        font-size: 11px;
        padding: 1px 6px;
        border-radius: 3px;
        background: #f0f1f5;
        color: #63656e;
    }
    .card-meta {
        display: flex;
        align-items: center;
        gap: 8px;
        flex-shrink: 0;
    }
    .countdown-tag {
        font-size: 12px;
        color: #e57c00;
        font-weight: 500;
    }
    .status-tag {
        font-size: 11px;
        padding: 1px 6px;
        border-radius: 3px;
        &.status-pending { background: #e1ecff; color: #3a84ff; }
        &.status-resolved { background: #e4faf0; color: #14a568; }
        &.status-expired,
        &.status-canceled { background: #f0f1f5; color: #979ba5; }
    }
    .card-description {
        font-size: 13px;
        line-height: 1.6;
        color: #63656e;
        margin: 0 0 12px;
        white-space: pre-wrap;
    }
    .high-risk-banner {
        display: flex;
        align-items: center;
        gap: 8px;
        padding: 8px 12px;
        margin-bottom: 10px;
        border-radius: 4px;
        background: #fff0f0;
        border: 1px solid #ffcccc;
        color: #ea3636;
        font-size: 12px;
    }
    .choice-list,
    .plan-list {
        display: flex;
        flex-direction: column;
        gap: 8px;
        margin-bottom: 10px;
    }
    .choice-option {
        padding: 10px 12px;
        border-radius: 4px;
        border: 1px solid #dcdee5;
        background: #fafbfd;
        cursor: pointer;
        transition: border-color 0.15s, background-color 0.15s;
        &:hover:not(.is-disabled) {
            border-color: #3a84ff;
            background: #f5f9ff;
        }
        &.is-selected {
            border-color: #3a84ff;
            background: #f0f5ff;
        }
        &.is-disabled { cursor: default; }
    }
    .choice-option-head {
        display: flex;
        align-items: center;
        gap: 8px;
    }
    .radio-dot {
        width: 14px;
        height: 14px;
        border-radius: 50%;
        border: 1px solid #c4c6cc;
        background: #ffffff;
        flex-shrink: 0;
        position: relative;
        &.checked {
            border-color: #3a84ff;
            &::after {
                content: '';
                position: absolute;
                left: 3px;
                top: 3px;
                width: 6px;
                height: 6px;
                border-radius: 50%;
                background: #3a84ff;
            }
        }
    }
    .choice-label {
        font-size: 13px;
        font-weight: 500;
        color: #313238;
    }
    .recommend-tag {
        font-size: 11px;
        padding: 0 5px;
        border-radius: 3px;
        background: #e1ecff;
        color: #3a84ff;
    }
    .choice-desc {
        margin: 4px 0 0 22px;
        font-size: 12px;
        color: #63656e;
        white-space: pre-wrap;
    }
    .impact-box {
        padding: 8px 12px;
        margin-bottom: 10px;
        border-radius: 4px;
        background: #fff9ef;
        border: 1px solid #ffe4ba;
        border-left: 3px solid #ff9c01;
        font-size: 12px;
        line-height: 1.5;
        .impact-label { color: #e57c00; font-weight: 600; }
        .impact-text { color: #313238; white-space: pre-wrap; }
    }
    .plan-item {
        display: flex;
        align-items: flex-start;
        gap: 10px;
        padding: 10px 12px;
        border-radius: 4px;
        border: 1px solid #dcdee5;
        background: #fafbfd;
        cursor: pointer;
        &.is-high-risk {
            border-color: #f5b5b5;
            background: #fffafa;
        }
        &.is-disabled { cursor: default; }
    }
    .plan-checkbox {
        margin-top: 3px;
        cursor: pointer;
    }
    .plan-item-content {
        flex: 1;
        min-width: 0;
    }
    .plan-item-head {
        display: flex;
        align-items: center;
        gap: 8px;
    }
    .plan-item-title {
        font-size: 13px;
        font-weight: 500;
        color: #313238;
    }
    .plan-item-detail {
        margin: 4px 0 0;
        font-size: 12px;
        color: #63656e;
        white-space: pre-wrap;
    }
    .field-block {
        margin-bottom: 10px;
    }
    .field-counter {
        text-align: right;
        font-size: 11px;
        color: #979ba5;
        margin: 4px 0 8px;
    }
    .card-actions {
        display: flex;
        align-items: center;
        gap: 8px;
        margin-top: 8px;
    }
    .resolved-summary,
    .resolved-note {
        font-size: 12px;
        color: #63656e;
        padding: 8px 10px;
        border-radius: 4px;
        background: #f5f7fa;
        border: 1px solid #eaebf0;
    }
    .resolved-text {
        white-space: pre-wrap;
        color: #313238;
    }
    .interact-card-footer {
        display: flex;
        align-items: center;
        gap: 16px;
        margin-top: 10px;
        padding-top: 8px;
        border-top: 1px dashed #dcdee5;
        font-size: 11px;
        color: #979ba5;
    }
</style>
