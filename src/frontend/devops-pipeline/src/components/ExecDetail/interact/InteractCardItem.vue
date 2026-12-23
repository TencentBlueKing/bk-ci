<template>
    <div :class="['interact-card', `risk-${riskClass}`, `status-${statusClass}`]">
        <!-- 卡片顶栏：待决策浅橙 / 已决策浅灰 -->
        <header
            :class="[
                'interact-card-header',
                isPending ? 'header-pending' : 'header-resolved',
                { 'is-collapsed': isCollapsed }
            ]"
        >
            <div class="header-left">
                <span
                    v-if="shouldShowStatusBadge"
                    :class="['status-pill', `status-${statusClass}`]"
                >
                    {{ statusLabel }}
                </span>
                <span
                    v-if="decisionModeLabel"
                    :class="['mode-pill', { 'is-resolved': !isPending }]"
                >
                    {{ decisionModeLabel }}
                </span>
                <span
                    class="card-title"
                    :title="card.title"
                >
                    {{ card.title }}
                </span>
            </div>

            <div class="header-right">
                <template v-if="isPending">
                    <span
                        v-if="countdownText"
                        :class="['countdown-meta', { 'is-urgent': isUrgentCountdown }]"
                    >
                        <i class="devops-icon icon-clock" />
                        <span>{{ countdownText }}</span>
                    </span>
                    <span
                        v-if="countdownText && roundDisplay.current"
                        class="header-divider"
                    />
                    <span
                        v-if="roundDisplay.current"
                        class="round-meta"
                    >
                        <span>{{ roundDisplay.current }}</span>
                        <span
                            v-if="roundDisplay.max"
                            class="round-meta-max"
                        >
                            / {{ roundDisplay.max }}
                        </span>
                    </span>
                    <span
                        v-if="countdownText || roundDisplay.current"
                        class="header-divider"
                    />
                </template>
                <template v-else-if="resolvedRoundCount > 0">
                    <div class="resolved-round-select-wrap">
                        <select
                            v-if="resolvedRounds.length > 1"
                            class="resolved-round-select"
                            :value="resolvedSelectValue"
                            @change="handleRoundSelectChange"
                        >
                            <option
                                v-for="round in resolvedRounds"
                                :key="round"
                                :value="String(round)"
                            >
                                第 {{ round }} 轮
                            </option>
                            <option value="ALL">
                                全部轮次
                            </option>
                        </select>
                        <span
                            v-else
                            class="resolved-round-static"
                        >
                            <span>第 {{ Number(card.roundNo) || 1 }} 轮</span>
                            <i class="devops-icon icon-angle-down" />
                        </span>
                    </div>
                    <span class="header-divider" />
                    <span class="round-total-meta">共 {{ resolvedRoundCount }} 轮</span>
                    <span class="header-divider" />
                </template>

                <button
                    type="button"
                    class="collapse-btn"
                    @click="isCollapsed = !isCollapsed"
                >
                    <i :class="['devops-icon', isCollapsed ? 'icon-angle-down' : 'icon-angle-up']" />
                    <span>{{ isCollapsed ? '展开' : '收起' }}</span>
                </button>
            </div>
        </header>

        <!-- 卡片主体 -->
        <div
            v-show="!isCollapsed"
            class="interact-card-body"
        >
            <!-- AI 问题描述 -->
            <div
                v-if="card.description"
                class="question-block"
            >
                <div class="question-label">AI 的问题：</div>
                <InteractMarkdown
                    class="card-description"
                    :content="card.description"
                />
            </div>

            <!-- 高风险提示 -->
            <div
                v-if="isHighRisk && isPending"
                class="high-risk-banner"
            >
                <i class="devops-icon icon-exclamation-triangle-shape" />
                <span>高风险操作：仅支持在平台内显式审批，提交前请再次确认影响范围。</span>
            </div>

            <!-- CONFIRM 影响范围 -->
            <div
                v-if="card.cardType === 'CONFIRM' && impactSummary"
                class="impact-box"
            >
                <div class="impact-label">影响范围：</div>
                <ul
                    v-if="impactLines.length > 1"
                    class="impact-list"
                >
                    <li
                        v-for="(line, idx) in impactLines"
                        :key="idx"
                        v-text="line"
                    />
                </ul>
                <div
                    v-else
                    class="impact-text"
                    v-text="impactSummary"
                />
            </div>

            <!-- 附件条（单文档待决 PLAN_REVIEW 在下方计划框内突出展示） -->
            <div
                v-if="cardAttachments.length && !(isSingleDocPlanReview && isPending)"
                class="attachment-strip"
            >
                <template v-for="(att, idx) in cardAttachments">
                    <div
                        v-if="att.kind === 'LINK'"
                        :key="att.id || `link-${idx}`"
                        class="attachment-row is-link"
                    >
                        <span class="att-kind-tag kind-link">LINK</span>
                        <a
                            v-if="isValidLink(att.url)"
                            class="att-link-anchor"
                            :href="att.url"
                            target="_blank"
                            rel="noopener noreferrer"
                        >
                            {{ att.name || att.url }}
                            <i class="devops-icon icon-jump-link" />
                        </a>
                        <span
                            v-else
                            class="att-invalid-link"
                        >
                            {{ att.name || '外链' }}（非安全 https:// 链接已拦截）
                        </span>
                    </div>

                    <div
                        v-else
                        :key="att.id || `file-${idx}`"
                        :class="['attachment-row', { 'is-clickable': att.previewable }]"
                        @click="handleAttachmentClick(att)"
                    >
                        <span :class="['att-kind-tag', `kind-${String(att.kind || 'binary').toLowerCase()}`]">
                            {{ attachmentKindTag(att.kind) }}
                        </span>
                        <span
                            class="att-name"
                            :title="att.name"
                        >
                            {{ att.name }}
                        </span>
                        <span
                            v-if="att.size !== undefined && att.size !== null"
                            class="att-size"
                        >
                            {{ formatSize(att.size) }}
                        </span>
                        <div class="att-actions">
                            <button
                                v-if="att.previewable"
                                type="button"
                                class="att-action-btn"
                                @click.stop="$emit('preview-attachment', att)"
                            >
                                预览
                            </button>
                            <a
                                v-if="downloadUrl(att)"
                                class="att-action-btn"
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

            <!-- ==================== 待决策态控件 ==================== -->
            <template v-if="isPending">
                <!-- 1. SINGLE_CHOICE -->
                <div
                    v-if="card.cardType === 'SINGLE_CHOICE'"
                    class="card-control-section"
                >
                    <div class="option-grid">
                        <div
                            v-for="opt in choiceOptions"
                            :key="opt.id"
                            :class="['option-card', {
                                'is-selected': selectedId === opt.id,
                                'is-disabled': !canSubmit
                            }]"
                            @click="selectOption(opt.id)"
                        >
                            <div class="option-card-head">
                                <span
                                    class="radio-circle"
                                    :class="{ checked: selectedId === opt.id }"
                                />
                                <span class="option-label">{{ opt.label }}</span>
                                <span
                                    v-if="opt.recommended"
                                    class="recommend-tag"
                                >
                                    推荐
                                </span>
                            </div>
                            <p
                                v-if="opt.desc"
                                class="option-desc"
                                v-text="opt.desc"
                            />
                        </div>
                    </div>

                    <div
                        v-if="allowCustomNote"
                        class="note-field"
                    >
                        <div class="field-label">补充说明（可选）</div>
                        <div class="textarea-wrap">
                            <bk-input
                                v-model="customNote"
                                type="textarea"
                                :rows="2"
                                :maxlength="100"
                                show-word-limit
                                :disabled="!canSubmit"
                                :placeholder="defaultNotePlaceholder"
                            />
                        </div>
                    </div>
                </div>

                <!-- 2. CONFIRM -->
                <div
                    v-else-if="card.cardType === 'CONFIRM'"
                    class="card-control-section"
                >
                    <div class="option-grid">
                        <div
                            :class="['option-card', {
                                'is-selected': confirmChoice === 'APPROVE',
                                'is-disabled': !canSubmit
                            }]"
                            @click="selectConfirmChoice('APPROVE')"
                        >
                            <div class="option-card-head">
                                <span
                                    class="radio-circle"
                                    :class="{ checked: confirmChoice === 'APPROVE' }"
                                />
                                <span class="option-label">{{ confirmLabel }}</span>
                            </div>
                            <p class="option-desc">{{ confirmDesc }}</p>
                        </div>

                        <div
                            :class="['option-card', {
                                'is-selected': confirmChoice === 'REJECT',
                                'is-danger-selected': confirmChoice === 'REJECT' && isHighRisk,
                                'is-disabled': !canSubmit
                            }]"
                            @click="selectConfirmChoice('REJECT')"
                        >
                            <div class="option-card-head">
                                <span
                                    class="radio-circle"
                                    :class="{ checked: confirmChoice === 'REJECT' }"
                                />
                                <span class="option-label">{{ rejectLabel }}</span>
                            </div>
                            <p class="option-desc">{{ rejectDesc }}</p>
                        </div>
                    </div>

                    <div class="note-field">
                        <div class="field-label">
                            {{ confirmNoteLabel }}
                        </div>
                        <div class="textarea-wrap">
                            <bk-input
                                v-model="confirmNote"
                                type="textarea"
                                :rows="2"
                                :maxlength="100"
                                show-word-limit
                                :disabled="!canSubmit"
                                :placeholder="confirmNotePlaceholder"
                            />
                        </div>
                    </div>
                </div>

                <!-- 3. FREE_TEXT -->
                <div
                    v-else-if="card.cardType === 'FREE_TEXT'"
                    class="card-control-section"
                >
                    <div class="textarea-wrap">
                        <bk-input
                            v-model="freeText"
                            :type="isSensitive ? 'password' : 'textarea'"
                            :rows="isSensitive ? undefined : 3"
                            :maxlength="freeTextMaxLength"
                            :show-word-limit="!isSensitive"
                            :disabled="!canSubmit"
                            :placeholder="freeTextPlaceholder"
                        />
                    </div>
                </div>

                <!-- 4. PLAN_REVIEW -->
                <div
                    v-else-if="card.cardType === 'PLAN_REVIEW'"
                    class="card-control-section"
                >
                    <!-- 单文档审阅模式 -->
                    <template v-if="isSingleDocPlanReview">
                        <div class="single-doc-box">
                            <div
                                v-if="cardAttachments.length"
                                class="single-doc-files"
                            >
                                <template v-for="(att, idx) in cardAttachments">
                                    <a
                                        v-if="att.kind === 'LINK' && isValidLink(att.url)"
                                        :key="att.id || `plan-link-${idx}`"
                                        class="plan-file-chip"
                                        :href="att.url"
                                        target="_blank"
                                        rel="noopener noreferrer"
                                    >
                                        <i class="devops-icon icon-chain plan-file-icon" />
                                        <span class="plan-file-name">{{ att.name || att.url }}</span>
                                        <i class="devops-icon icon-jump-link plan-file-extra-icon" />
                                    </a>
                                    <div
                                        v-else-if="att.kind !== 'LINK'"
                                        :key="att.id || `plan-file-${idx}`"
                                        class="plan-file-chip"
                                        @click="handleAttachmentClick(att)"
                                    >
                                        <i class="devops-icon icon-file plan-file-icon" />
                                        <span
                                            class="plan-file-name"
                                            :title="att.name"
                                        >
                                            {{ att.name }}
                                        </span>
                                        <a
                                            v-if="downloadUrl(att)"
                                            class="plan-file-download-link"
                                            :href="downloadUrl(att)"
                                            :download="att.name || ''"
                                            title="下载"
                                            @click.stop
                                        >
                                            <i class="devops-icon icon-download" />
                                        </a>
                                    </div>
                                </template>
                            </div>

                            <label :class="['single-doc-confirm-row', { 'is-disabled': !canSubmit }]">
                                <input
                                    type="checkbox"
                                    class="plan-checkbox"
                                    :value="singleDocItemId"
                                    v-model="checkedIds"
                                    :disabled="!canSubmit"
                                />
                                <span>{{ singleDocConfirmTitle }}</span>
                            </label>
                        </div>

                        <div class="note-field">
                            <div class="field-label">补充说明（可选）</div>
                            <div class="textarea-wrap">
                                <bk-input
                                    v-model="planNote"
                                    type="textarea"
                                    :rows="2"
                                    :maxlength="100"
                                    show-word-limit
                                    :disabled="!canSubmit"
                                    :placeholder="defaultNotePlaceholder"
                                />
                            </div>
                        </div>
                    </template>

                    <!-- 多项计划审阅模式 -->
                    <template v-else>
                        <div class="plan-list">
                            <label
                                v-for="item in planItems"
                                :key="item.id"
                                :class="['plan-item', {
                                    'is-high-risk': item.highRisk,
                                    'is-disabled': !canSubmit
                                }]"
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
                                        <span
                                            v-if="item.highRisk"
                                            class="risk-pill risk-high"
                                        >
                                            高危项
                                        </span>
                                    </div>
                                    <p
                                        v-if="item.detail"
                                        class="plan-item-detail"
                                        v-text="item.detail"
                                    />
                                </div>
                            </label>
                        </div>

                        <div class="note-field">
                            <div class="field-label">补充说明（可选）</div>
                            <div class="textarea-wrap">
                                <bk-input
                                    v-model="planNote"
                                    type="textarea"
                                    :rows="2"
                                    :maxlength="200"
                                    show-word-limit
                                    :disabled="!canSubmit"
                                    placeholder="可选：对执行计划的补充要求或修改意见"
                                />
                            </div>
                        </div>
                    </template>
                </div>

                <!-- 可折叠 AI 推理过程 -->
                <div
                    v-if="card.reasoning"
                    class="reasoning-section"
                >
                    <button
                        type="button"
                        class="reasoning-toggle"
                        @click="showReasoning = !showReasoning"
                    >
                        <i
                            :class="[
                                'devops-icon toggle-arrow',
                                showReasoning ? 'icon-down-shape' : 'icon-right-shape'
                            ]"
                        />
                        <span>{{ showReasoning ? '收起 AI 推理过程' : '查看 AI 推理过程' }}</span>
                    </button>
                    <InteractMarkdown
                        v-if="showReasoning"
                        class="reasoning-box"
                        :content="card.reasoning"
                    />
                </div>

                <!-- 底部提交栏 -->
                <div class="card-actions">
                    <template v-if="card.cardType === 'SINGLE_CHOICE'">
                        <bk-button
                            theme="primary"
                            size="small"
                            class="submit-card-btn"
                            :loading="submitting"
                            :disabled="!canSubmitSingleChoice"
                            @click="submitSingleChoice"
                        >
                            提交本项
                        </bk-button>
                        <span
                            v-if="!canSubmitSingleChoice && canSubmit"
                            class="submit-hint"
                        >
                            请先选择方案
                        </span>
                    </template>

                    <template v-else-if="card.cardType === 'CONFIRM'">
                        <bk-button
                            :theme="confirmSubmitTheme"
                            size="small"
                            class="submit-card-btn"
                            :loading="submitting"
                            :disabled="!canSubmitConfirm"
                            @click="submitConfirm"
                        >
                            {{ confirmSubmitText }}
                        </bk-button>
                        <span
                            v-if="!canSubmitConfirm && canSubmit"
                            class="submit-hint"
                        >
                            {{ confirmDisabledHint }}
                        </span>
                    </template>

                    <template v-else-if="card.cardType === 'FREE_TEXT'">
                        <bk-button
                            theme="primary"
                            size="small"
                            class="submit-card-btn"
                            :loading="submitting"
                            :disabled="!canSubmitFreeText"
                            @click="submitFreeText('REPLY')"
                        >
                            {{ allowFinishChat ? '发送回复' : '提交本项' }}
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
                        <span
                            v-if="!canSubmitFreeText && canSubmit"
                            class="submit-hint"
                        >
                            请先输入答案
                        </span>
                    </template>

                    <template v-else-if="card.cardType === 'PLAN_REVIEW'">
                        <bk-button
                            theme="primary"
                            size="small"
                            class="submit-card-btn"
                            :loading="submitting"
                            :disabled="!canSubmitPlan"
                            @click="submitPlanReview"
                        >
                            {{ planSubmitText }}
                        </bk-button>
                        <span
                            v-if="!canSubmitPlan && canSubmit"
                            class="submit-hint"
                        >
                            请先确认计划
                        </span>
                    </template>
                </div>
            </template>

            <!-- ==================== 已决策 / 终态只读视图 ==================== -->
            <template v-else>
                <div class="resolved-result-row">
                    <span :class="['resolved-badge', `tone-${resolvedBadgeTone}`]">
                        <i :class="['devops-icon badge-icon', resolvedBadgeIcon]" />
                        <span class="badge-primary">{{ resolvedPrimaryText }}</span>
                        <span
                            v-if="card.operator"
                            class="badge-operator"
                        >
                            {{ card.operator }}
                        </span>
                    </span>
                </div>

                <!-- 多项 PLAN_REVIEW 只读明细 -->
                <div
                    v-if="card.cardType === 'PLAN_REVIEW' && !isSingleDocPlanReview && planItems.length"
                    class="resolved-plan-items"
                >
                    <div
                        v-for="item in planItems"
                        :key="item.id"
                        class="resolved-plan-item"
                    >
                        <span
                            :class="[
                                'check-mark',
                                isItemCheckedInAnswer(item.id) ? 'is-checked' : 'is-unchecked'
                            ]"
                        >
                            <i
                                v-if="isItemCheckedInAnswer(item.id)"
                                class="devops-icon icon-check-1"
                            />
                            <span v-else>—</span>
                        </span>
                        <span class="resolved-plan-title">{{ item.title }}</span>
                    </div>
                </div>

                <!-- FREE_TEXT 回答内容 -->
                <div
                    v-if="card.cardType === 'FREE_TEXT' && resolvedFreeTextContent"
                    class="resolved-free-text"
                    v-text="resolvedFreeTextContent"
                />

                <!-- 补充说明 -->
                <div
                    v-if="resolvedNoteText"
                    class="resolved-note-line"
                >
                    <span class="resolved-note-label">补充说明：</span>
                    <span class="resolved-note-value">{{ resolvedNoteText }}</span>
                </div>

                <!-- 已决策态保留 AI 推理过程可折叠查看 -->
                <div
                    v-if="card.reasoning"
                    class="reasoning-section is-resolved"
                >
                    <button
                        type="button"
                        class="reasoning-toggle"
                        @click="showReasoning = !showReasoning"
                    >
                        <i
                            :class="[
                                'devops-icon toggle-arrow',
                                showReasoning ? 'icon-down-shape' : 'icon-right-shape'
                            ]"
                        />
                        <span>{{ showReasoning ? '收起 AI 推理过程' : '查看 AI 推理过程' }}</span>
                    </button>
                    <InteractMarkdown
                        v-if="showReasoning"
                        class="reasoning-box"
                        :content="card.reasoning"
                    />
                </div>
            </template>
        </div>
    </div>
</template>

<script>
    import InteractMarkdown from './InteractMarkdown.vue'
    import {
        formatFileSize,
        getAttachmentDownloadUrl,
        isSafeHttpsUrl
    } from './api'

    const DECISION_MODE_MAP = {
        RUNTIME: '运行中决策',
        GATE: '闸门决策'
    }
    const STATUS_LABEL_MAP = {
        PENDING: '待决策',
        RESOLVED: '已决策',
        EXPIRED: '已超时',
        CANCELED: '已取消'
    }
    const KIND_TAG_MAP = {
        MARKDOWN: 'MD',
        TEXT: 'TXT',
        CODE: 'CODE',
        DIFF: 'DIFF',
        IMAGE: 'IMG',
        BINARY: 'FILE',
        LINK: 'LINK'
    }
    const DEFAULT_NOTE_PLACEHOLDER = '可补充约束说明你的意图；若都不合适，可不作选择，只在此说明，AI 会据此重新分析'

    export default {
        name: 'InteractCardItem',
        components: {
            InteractMarkdown
        },
        props: {
            card: {
                type: Object,
                required: true
            },
            sessionId: {
                type: String,
                default: ''
            },
            maxRounds: {
                type: Number,
                default: 0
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
            },
            showStatusBadge: {
                type: Boolean,
                default: true
            },
            resolvedRounds: {
                type: Array,
                default: () => []
            },
            selectedRound: {
                type: [Number, String],
                default: ''
            }
        },
        data () {
            return {
                isCollapsed: false,
                showReasoning: false,
                initializedKey: '',
                lastSyncedStatus: '',
                expiredNotifiedKey: '',
                selectedId: '',
                customNote: '',
                confirmChoice: '',
                confirmNote: '',
                freeText: '',
                checkedIds: [],
                planNote: '',
                defaultNotePlaceholder: DEFAULT_NOTE_PLACEHOLDER
            }
        },
        computed: {
            cardIdentityKey () {
                return `${this.sessionId || ''}:${this.card?.cardId || ''}`
            },
            schema () {
                return this.card.schema || {}
            },
            isPending () {
                return this.card.status === 'PENDING'
            },
            isHighRisk () {
                return this.card.riskLevel === 'HIGH'
            },
            isExpiredCountdown () {
                return this.isPending && this.remainSeconds === 0
            },
            canSubmit () {
                return this.isPending && !this.isExpiredCountdown && this.canOperate && !this.submitting
            },
            shouldShowStatusBadge () {
                if (this.isPending) return true
                if (this.card.status !== 'RESOLVED') return true
                return this.showStatusBadge
            },
            riskClass () {
                return String(this.card.riskLevel || 'LOW').toLowerCase()
            },
            statusClass () {
                return String(this.card.status || 'PENDING').toLowerCase()
            },
            decisionModeLabel () {
                return DECISION_MODE_MAP[this.card.decisionMode] || ''
            },
            statusLabel () {
                return STATUS_LABEL_MAP[this.card.status] || this.card.status
            },
            remainSeconds () {
                if (!this.isPending || !this.card.expireAtEpochMs) return -1
                return Math.max(0, Math.floor((this.card.expireAtEpochMs - this.nowMs) / 1000))
            },
            isUrgentCountdown () {
                return this.remainSeconds >= 0 && this.remainSeconds <= 60
            },
            countdownText () {
                if (this.remainSeconds < 0) return ''
                if (this.remainSeconds <= 0) return '已超时，正在同步'
                const hours = Math.floor(this.remainSeconds / 3600)
                const mins = Math.floor((this.remainSeconds % 3600) / 60)
                const secs = this.remainSeconds % 60
                const pad = n => String(n).padStart(2, '0')
                if (hours > 0) return `剩余 ${hours}:${pad(mins)}:${pad(secs)}`
                return `剩余 ${pad(mins)}:${pad(secs)}`
            },
            roundDisplay () {
                const roundNo = Number(this.card.roundNo)
                if (!roundNo) return { current: '', max: '' }
                return {
                    current: `第 ${roundNo} 轮`,
                    max: this.maxRounds > 0 ? `最多 ${this.maxRounds} 轮` : ''
                }
            },
            resolvedRoundCount () {
                if (this.resolvedRounds.length > 0) return this.resolvedRounds.length
                return Number(this.card.roundNo) > 0 ? 1 : 0
            },
            resolvedSelectValue () {
                if (this.selectedRound === 'ALL') return 'ALL'
                if (this.selectedRound) return String(this.selectedRound)
                return String(Number(this.card.roundNo) || 1)
            },
            cardAttachments () {
                return Array.isArray(this.card.attachments) ? this.card.attachments : []
            },
            choiceOptions () {
                return Array.isArray(this.schema.options) ? this.schema.options : []
            },
            allowCustomNote () {
                return Boolean(this.schema.allowCustomNote)
            },
            canSubmitSingleChoice () {
                if (!this.canSubmit) return false
                if (this.selectedId) return true
                return this.allowCustomNote && Boolean(this.customNote.trim())
            },
            confirmLabel () {
                return this.schema.confirmLabel || '同意'
            },
            rejectLabel () {
                return this.schema.rejectLabel || '跳过'
            },
            confirmDesc () {
                return this.schema.confirmDesc || '同意并按此方案继续执行'
            },
            rejectDesc () {
                return this.schema.rejectDesc || '保持当前不变，跳过该变更'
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
            impactLines () {
                return String(this.impactSummary)
                    .split(/\r?\n/)
                    .map(line => line.trim())
                    .filter(Boolean)
            },
            confirmNoteLabel () {
                if (this.requireReasonOnReject && this.confirmChoice === 'REJECT') {
                    return '拒绝原因（必填）'
                }
                return '补充说明（可选）'
            },
            confirmNotePlaceholder () {
                if (this.requireReasonOnReject) {
                    return '拒绝时必须填写原因；也可补充约束说明你的意图'
                }
                if (this.allowRevise) {
                    return DEFAULT_NOTE_PLACEHOLDER
                }
                return '可选：填写审批备注或注意事项'
            },
            canSubmitConfirm () {
                if (!this.canSubmit) return false
                const note = this.confirmNote.trim()
                if (this.confirmChoice === 'APPROVE') return true
                if (this.confirmChoice === 'REJECT') {
                    return !this.requireReasonOnReject || Boolean(note)
                }
                return this.allowRevise && Boolean(note)
            },
            confirmSubmitText () {
                if (!this.confirmChoice && this.allowRevise && this.confirmNote.trim()) {
                    return '提交修改意见'
                }
                return '提交本项'
            },
            confirmSubmitTheme () {
                if (this.isHighRisk && this.confirmChoice === 'APPROVE') return 'danger'
                return 'primary'
            },
            confirmDisabledHint () {
                const needRejectReason = this.confirmChoice === 'REJECT'
                    && this.requireReasonOnReject
                    && !this.confirmNote.trim()
                if (needRejectReason) {
                    return '拒绝该操作必须填写原因'
                }
                return `请先选择${this.confirmLabel}或${this.rejectLabel}`
            },
            freeTextPlaceholder () {
                if (this.schema.placeholder) return this.schema.placeholder
                return '请输入你的想法'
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
            canSubmitFreeText () {
                if (!this.canSubmit) return false
                return !this.freeTextRequired || Boolean(this.freeText.trim())
            },
            planItems () {
                return Array.isArray(this.schema.items) ? this.schema.items : []
            },
            isSingleDocPlanReview () {
                return this.card.cardType === 'PLAN_REVIEW' && Boolean(this.schema.singleDocConfirm)
            },
            singleDocItem () {
                return this.planItems[0] || { id: 'confirm-plan', title: '确认执行计划' }
            },
            singleDocItemId () {
                return this.singleDocItem.id || 'confirm-plan'
            },
            singleDocConfirmTitle () {
                return this.singleDocItem.title || '确认执行计划'
            },
            canSubmitPlan () {
                if (!this.canSubmit) return false
                if (this.isSingleDocPlanReview) {
                    return this.checkedIds.length > 0 || Boolean(this.planNote.trim())
                }
                return true
            },
            planSubmitText () {
                if (this.isSingleDocPlanReview) return '提交本项'
                return `提交本项（已选 ${this.checkedIds.length}/${this.planItems.length} 项）`
            },
            resolvedBadgeTone () {
                if (this.card.status === 'EXPIRED' || this.card.status === 'CANCELED') return 'muted'
                const ans = this.card.answer || {}
                if (this.card.cardType === 'CONFIRM') {
                    if (ans.decision === 'APPROVE') return 'success'
                    if (ans.decision === 'REJECT') return 'danger'
                    return 'info'
                }
                if (this.card.cardType === 'SINGLE_CHOICE') {
                    return ans.selectedId ? 'success' : 'info'
                }
                if (this.card.cardType === 'PLAN_REVIEW') {
                    if (this.isSingleDocPlanReview) {
                        const checked = Array.isArray(ans.checkedIds) && ans.checkedIds.length > 0
                        return checked || ans.approved ? 'success' : 'info'
                    }
                    return 'success'
                }
                return 'success'
            },
            resolvedBadgeIcon () {
                if (this.resolvedBadgeTone === 'success') return 'icon-check-1'
                if (this.resolvedBadgeTone === 'danger') return 'icon-close'
                if (this.resolvedBadgeTone === 'info') return 'icon-retry'
                return 'icon-circle-shape'
            },
            resolvedPrimaryText () {
                if (this.card.status === 'EXPIRED') return '等待已超时'
                if (this.card.status === 'CANCELED') return '任务已取消'
                const ans = this.card.answer || {}
                if (this.card.cardType === 'CONFIRM') {
                    if (ans.decision === 'APPROVE') return this.confirmLabel
                    if (ans.decision === 'REJECT') return this.rejectLabel
                    if (ans.decision === 'REVISE') return '已提交修改意见'
                    return ans.decision || '已处理'
                }
                if (this.card.cardType === 'SINGLE_CHOICE') {
                    if (!ans.selectedId) return '已提交补充说明（待重新分析）'
                    const matched = this.choiceOptions.find(opt => opt.id === ans.selectedId)
                    return matched ? matched.label : ans.selectedId
                }
                if (this.card.cardType === 'PLAN_REVIEW') {
                    if (this.isSingleDocPlanReview) {
                        const checked = Array.isArray(ans.checkedIds) && ans.checkedIds.length > 0
                        return checked || ans.approved ? '已确认执行计划' : '已退回重新分析'
                    }
                    const count = Array.isArray(ans.checkedIds) ? ans.checkedIds.length : 0
                    return `已确认计划（${count}/${this.planItems.length} 项）`
                }
                if (this.card.cardType === 'FREE_TEXT') {
                    if (ans.action === 'FINISH') return '已结束对话'
                    return '已提交回复'
                }
                return '已处理'
            },
            resolvedFreeTextContent () {
                if (this.card.cardType !== 'FREE_TEXT') return ''
                const raw = this.card.answer?.text
                if (!raw) return ''
                return this.isSensitive ? '******（敏感信息已隐藏）' : raw
            },
            resolvedNoteText () {
                const ans = this.card.answer || {}
                if (this.card.cardType === 'SINGLE_CHOICE') return ans.customNote || ''
                if (this.card.cardType === 'CONFIRM') return ans.note || ''
                if (this.card.cardType === 'PLAN_REVIEW') return ans.note || ''
                return ''
            }
        },
        watch: {
            card: {
                immediate: true,
                handler () {
                    this.syncFromCard()
                }
            },
            sessionId () {
                this.syncFromCard()
            },
            isExpiredCountdown: {
                immediate: true,
                handler (expired) {
                    if (expired && this.expiredNotifiedKey !== this.cardIdentityKey) {
                        this.expiredNotifiedKey = this.cardIdentityKey
                        this.$emit('expired', this.card.cardId)
                    }
                }
            }
        },
        methods: {
            handleRoundSelectChange (event) {
                const raw = event?.target?.value
                if (!raw) return
                this.$emit('select-round', raw === 'ALL' ? 'ALL' : Number(raw))
            },
            syncFromCard () {
                const key = this.cardIdentityKey
                const status = this.card?.status || ''
                const isNewCard = this.initializedKey !== key
                const transitionedToResolved = this.lastSyncedStatus === 'PENDING' && status !== 'PENDING'
                const ans = this.card?.answer || {}

                if (isNewCard) {
                    this.initializedKey = key
                    this.expiredNotifiedKey = ''
                    this.selectedId = ''
                    this.customNote = ''
                    this.confirmChoice = ''
                    this.confirmNote = ''
                    this.freeText = ''
                    this.checkedIds = []
                    this.planNote = ''
                }

                if (isNewCard || transitionedToResolved || !this.isPending) {
                    if (this.card.cardType === 'SINGLE_CHOICE') {
                        if (ans.selectedId !== undefined) {
                            this.selectedId = ans.selectedId || ''
                        } else if (isNewCard && this.isPending) {
                            const rec = this.choiceOptions.find(opt => opt.recommended)
                            this.selectedId = rec ? rec.id : ''
                        }
                        if (ans.customNote !== undefined) this.customNote = ans.customNote || ''
                    } else if (this.card.cardType === 'CONFIRM') {
                        if (ans.decision !== undefined) this.confirmChoice = ans.decision || ''
                        if (ans.note !== undefined) this.confirmNote = ans.note || ''
                    } else if (this.card.cardType === 'PLAN_REVIEW') {
                        if (Array.isArray(ans.checkedIds)) {
                            this.checkedIds = [...ans.checkedIds]
                        } else if (isNewCard && this.isPending) {
                            if (this.isSingleDocPlanReview) {
                                this.checkedIds = []
                            } else {
                                this.checkedIds = this.planItems
                                    .filter(item => !item.highRisk && item.defaultChecked !== false)
                                    .map(item => item.id)
                            }
                        }
                        if (ans.note !== undefined) this.planNote = ans.note || ''
                    } else if (this.card.cardType === 'FREE_TEXT' && ans.text !== undefined) {
                        this.freeText = ans.text || ''
                    }
                }

                this.lastSyncedStatus = status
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
                if (!this.sessionId || !att?.id) return ''
                return getAttachmentDownloadUrl(this.sessionId, att.id)
            },
            handleAttachmentClick (att) {
                if (!att || att.kind === 'LINK') return
                this.$emit('preview-attachment', att)
            },
            selectOption (id) {
                if (!this.canSubmit) return
                if (this.selectedId === id && this.allowCustomNote) {
                    this.selectedId = ''
                    return
                }
                this.selectedId = id
            },
            selectConfirmChoice (choice) {
                if (!this.canSubmit) return
                if (this.confirmChoice === choice && this.allowRevise) {
                    this.confirmChoice = ''
                    return
                }
                this.confirmChoice = choice
            },
            submitSingleChoice () {
                if (!this.canSubmitSingleChoice) return
                const note = this.customNote.trim()
                const answer = { selectedId: this.selectedId || '' }
                if (this.allowCustomNote && note) {
                    answer.customNote = note
                }
                this.emitSubmit(answer)
            },
            submitConfirm () {
                if (!this.canSubmitConfirm) return
                const note = this.confirmNote.trim()
                const decision = this.confirmChoice || (this.allowRevise && note ? 'REVISE' : '')
                if (!decision) return
                const doSubmit = () => {
                    if (!this.canSubmit) return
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
                if (!this.canSubmit) return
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
                if (!this.canSubmitPlan) return
                const selectedHighRisk = this.planItems.filter(
                    item => item.highRisk && this.checkedIds.includes(item.id)
                )
                const doSubmit = () => {
                    if (!this.canSubmit) return
                    const answer = { checkedIds: [...this.checkedIds] }
                    const note = this.planNote.trim()
                    if (note) answer.note = note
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
            isItemCheckedInAnswer (itemId) {
                const checked = this.card.answer?.checkedIds
                return Array.isArray(checked) && checked.includes(itemId)
            },
            emitSubmit (answer) {
                this.$emit('submit', {
                    cardId: this.card.cardId,
                    answer
                })
            }
        }
    }
</script>

<style lang="scss" scoped>
    .interact-card {
        background: #ffffff;
        border: 1px solid #eaebf0;
        border-radius: 4px;
        margin-bottom: 14px;
        color: #313238;
        overflow: hidden;
        box-shadow: 0 1px 2px rgba(25, 25, 41, 0.04);

        &.risk-high.status-pending {
            border-color: #f59c9c;
            box-shadow: 0 0 0 1px rgba(234, 54, 54, 0.12);
        }
    }
    .interact-card-header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        min-height: 40px;
        padding: 8px 16px;
        flex-wrap: wrap;

        &.header-pending {
            background: #feefd8;
            border-bottom: 1px solid #f6e2c1;
        }
        &.header-resolved {
            background: #f0f1f5;
            border-bottom: 1px solid #e6e8ee;
        }
        &.is-collapsed {
            border-bottom-color: transparent;
        }
    }
    .header-left {
        display: flex;
        align-items: center;
        gap: 8px;
        min-width: 0;
        flex: 1;
        flex-wrap: wrap;
    }
    .status-pill {
        display: inline-flex;
        align-items: center;
        font-size: 12px;
        line-height: 20px;
        padding: 0 7px;
        border-radius: 2px;
        font-weight: 600;
        flex-shrink: 0;

        &.status-pending {
            background: #ff9c01;
            color: #ffffff;
        }
        &.status-resolved {
            background: #979ba5;
            color: #ffffff;
        }
        &.status-expired,
        &.status-canceled {
            background: #c4c6cc;
            color: #ffffff;
        }
    }
    .mode-pill {
        display: inline-flex;
        align-items: center;
        font-size: 12px;
        line-height: 20px;
        padding: 0 7px;
        border-radius: 2px;
        background: rgba(255, 255, 255, 0.72);
        color: #63656e;
        flex-shrink: 0;

        &.is-resolved {
            background: #e2e4ea;
            color: #63656e;
        }
    }
    .risk-pill {
        font-size: 11px;
        line-height: 18px;
        padding: 0 6px;
        border-radius: 2px;
        font-weight: 600;
        flex-shrink: 0;
        &.risk-high {
            background: #ffeded;
            color: #ea3636;
        }
    }
    .card-title {
        font-size: 14px;
        font-weight: 700;
        line-height: 22px;
        color: #313238;
        word-break: break-word;
    }
    .header-right {
        display: flex;
        align-items: center;
        gap: 10px;
        flex-shrink: 0;
        font-size: 12px;
        color: #63656e;
    }
    .header-divider {
        width: 1px;
        height: 12px;
        background: #dcdee5;
        flex-shrink: 0;
    }
    .countdown-meta {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        color: #63656e;
        font-variant-numeric: tabular-nums;
        &.is-urgent {
            color: #ea3636;
            font-weight: 600;
        }
    }
    .round-meta {
        color: #63656e;
        white-space: nowrap;
        .round-meta-max {
            color: #979ba5;
        }
    }
    .resolved-round-select-wrap {
        display: inline-flex;
        align-items: center;
    }
    .resolved-round-select {
        height: 24px;
        padding: 0 8px;
        border-radius: 2px;
        border: 1px solid #dcdee5;
        background: #ffffff;
        color: #313238;
        font-size: 12px;
        cursor: pointer;
        outline: none;
        &:focus {
            border-color: #3a84ff;
        }
    }
    .resolved-round-static {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        height: 24px;
        padding: 0 8px;
        border-radius: 2px;
        border: 1px solid #dcdee5;
        background: #ffffff;
        color: #63656e;
        font-size: 12px;
        .devops-icon {
            font-size: 12px;
            color: #979ba5;
        }
    }
    .round-total-meta {
        color: #63656e;
        white-space: nowrap;
    }
    .collapse-btn {
        display: inline-flex;
        align-items: center;
        gap: 3px;
        border: 0;
        background: transparent;
        color: #3a84ff;
        font-size: 12px;
        cursor: pointer;
        padding: 0;
        white-space: nowrap;
        &:hover {
            color: #5594ff;
        }
    }
    .interact-card-body {
        padding: 16px 20px 18px;
    }
    .question-block {
        margin-bottom: 14px;
    }
    .question-label {
        font-size: 12px;
        line-height: 20px;
        color: #979ba5;
        margin-bottom: 4px;
    }
    .card-description {
        margin: 0;
        font-size: 13px;
        line-height: 22px;
        color: #313238;
    }
    .high-risk-banner {
        display: flex;
        align-items: center;
        gap: 8px;
        padding: 8px 12px;
        margin-bottom: 12px;
        border-radius: 4px;
        background: #fff0f0;
        border: 1px solid #ffcccc;
        color: #ea3636;
        font-size: 12px;
    }
    .impact-box {
        padding: 8px 12px;
        margin-bottom: 12px;
        border-radius: 4px;
        background: #fff9ef;
        border: 1px solid #ffe4ba;
        border-left: 3px solid #ff9c01;
        font-size: 12px;
        line-height: 1.5;
        .impact-label {
            color: #e57c00;
            font-weight: 600;
            margin-bottom: 2px;
        }
        .impact-text {
            color: #313238;
            white-space: pre-wrap;
        }
        .impact-list {
            margin: 4px 0 0;
            padding-left: 18px;
            color: #313238;
            li {
                list-style-type: disc;
                list-style-position: outside;
            }
        }
    }
    .attachment-strip {
        display: flex;
        flex-direction: column;
        gap: 8px;
        margin-bottom: 14px;
    }
    .attachment-row {
        display: flex;
        align-items: center;
        gap: 10px;
        padding: 10px 14px;
        border-radius: 4px;
        background: #f5f7fa;
        border: 1px solid #eaebf0;
        font-size: 13px;
        &.is-clickable {
            cursor: pointer;
            transition: border-color 0.15s, background-color 0.15s;
            &:hover {
                border-color: #3a84ff;
                background: #f0f5ff;
            }
        }
    }
    .att-kind-tag {
        font-size: 11px;
        font-weight: 600;
        padding: 2px 7px;
        border-radius: 3px;
        flex-shrink: 0;
        background: #eaebf0;
        color: #63656e;
        &.kind-markdown { background: #e1ecff; color: #3a84ff; }
        &.kind-code { background: #e4faf0; color: #14a568; }
        &.kind-diff { background: #fff3e1; color: #e57c00; }
        &.kind-image { background: #f3e8ff; color: #7c3aed; }
        &.kind-link { background: #e1ecff; color: #3a84ff; }
    }
    .att-name {
        color: #313238;
        font-weight: 500;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
        flex: 1;
        min-width: 0;
    }
    .att-size {
        color: #979ba5;
        font-size: 12px;
        flex-shrink: 0;
    }
    .att-actions {
        display: flex;
        align-items: center;
        gap: 8px;
        flex-shrink: 0;
    }
    .att-action-btn {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        height: 24px;
        padding: 0 10px;
        border-radius: 3px;
        border: 1px solid #a3c5fd;
        background: #ffffff;
        color: #3a84ff;
        font-size: 12px;
        font-weight: 500;
        cursor: pointer;
        text-decoration: none;
        transition: background-color 0.15s, border-color 0.15s, color 0.15s;
        &:hover {
            background: #3a84ff;
            border-color: #3a84ff;
            color: #ffffff;
            text-decoration: none;
        }
    }
    .att-link-anchor {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        color: #3a84ff;
        text-decoration: none;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
        &:hover {
            text-decoration: underline;
        }
    }
    .att-invalid-link {
        color: #979ba5;
        font-size: 12px;
    }
    .card-control-section {
        margin-bottom: 12px;
    }
    .option-grid {
        display: grid;
        grid-template-columns: repeat(2, minmax(0, 1fr));
        gap: 12px;
        margin-bottom: 14px;
    }
    .option-card {
        padding: 12px 14px;
        border-radius: 4px;
        border: 1px solid transparent;
        background: #f5f7fa;
        cursor: pointer;
        transition: border-color 0.15s, background-color 0.15s;

        &:hover:not(.is-disabled) {
            border-color: #a3c5fd;
            background: #f0f5ff;
        }
        &.is-selected {
            border-color: #3a84ff;
            background: #f0f5ff;
        }
        &.is-danger-selected {
            border-color: #ea3636;
            background: #fff5f5;
        }
        &.is-disabled {
            cursor: default;
            opacity: 0.75;
        }
    }
    .option-card-head {
        display: flex;
        align-items: center;
        gap: 8px;
    }
    .radio-circle {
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
    .option-label {
        font-size: 13px;
        font-weight: 500;
        line-height: 20px;
        color: #313238;
        word-break: break-word;
    }
    .recommend-tag {
        font-size: 10px;
        padding: 0 5px;
        border-radius: 2px;
        background: #e1ecff;
        color: #3a84ff;
        flex-shrink: 0;
    }
    .option-desc {
        margin: 4px 0 0 22px;
        font-size: 12px;
        line-height: 18px;
        color: #979ba5;
        white-space: pre-wrap;
    }
    .note-field {
        margin-bottom: 10px;
    }
    .field-label {
        font-size: 12px;
        line-height: 20px;
        color: #63656e;
        margin-bottom: 6px;
    }
    .textarea-wrap {
        position: relative;
        ::v-deep .bk-form-textarea {
            border-color: #dcdee5;
            border-radius: 2px;
            font-size: 12px;
            color: #313238;
            &::placeholder {
                color: #c4c6cc;
            }
        }
    }
    .single-doc-box {
        padding: 14px 16px;
        margin-bottom: 14px;
        border-radius: 4px;
        background: #f5f7fa;
    }
    .single-doc-files {
        display: flex;
        flex-wrap: wrap;
        gap: 10px;
        margin-bottom: 12px;
    }
    .plan-file-chip {
        display: inline-flex;
        align-items: center;
        gap: 8px;
        min-width: 180px;
        padding: 10px 14px;
        border-radius: 4px;
        border: 1px solid #dcdee5;
        background: #ffffff;
        color: #313238;
        font-size: 13px;
        cursor: pointer;
        text-decoration: none;
        transition: border-color 0.15s, box-shadow 0.15s;

        &:hover {
            border-color: #3a84ff;
            box-shadow: 0 1px 4px rgba(58, 132, 255, 0.12);
        }
    }
    .plan-file-icon {
        font-size: 15px;
        color: #63656e;
        flex-shrink: 0;
    }
    .plan-file-extra-icon {
        font-size: 12px;
        color: #979ba5;
        flex-shrink: 0;
    }
    .plan-file-name {
        font-weight: 500;
        max-width: 280px;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
    .plan-file-download-link {
        margin-left: auto;
        color: #979ba5;
        font-size: 13px;
        text-decoration: none;
        &:hover {
            color: #3a84ff;
        }
    }
    .single-doc-confirm-row {
        display: inline-flex;
        align-items: center;
        gap: 8px;
        font-size: 12px;
        line-height: 20px;
        color: #313238;
        cursor: pointer;
        &.is-disabled {
            cursor: default;
            opacity: 0.7;
        }
    }
    .plan-list {
        display: flex;
        flex-direction: column;
        gap: 8px;
        margin-bottom: 14px;
    }
    .plan-item {
        display: flex;
        align-items: flex-start;
        gap: 10px;
        padding: 10px 12px;
        border-radius: 4px;
        border: 1px solid transparent;
        background: #f5f7fa;
        cursor: pointer;
        &.is-high-risk {
            border-color: #f5b5b5;
            background: #fffafa;
        }
        &.is-disabled {
            cursor: default;
            opacity: 0.75;
        }
    }
    .plan-checkbox {
        margin: 0;
        width: 14px;
        height: 14px;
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
    .reasoning-section {
        margin-bottom: 14px;
        &.is-resolved {
            margin-top: 12px;
            margin-bottom: 0;
        }
    }
    .reasoning-toggle {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        border: 0;
        background: transparent;
        color: #3a84ff;
        font-size: 12px;
        line-height: 20px;
        padding: 0;
        cursor: pointer;
        &:hover {
            color: #5594ff;
        }
    }
    .toggle-arrow {
        font-size: 11px;
        width: 10px;
        display: inline-block;
    }
    .reasoning-box {
        margin-top: 8px;
        padding: 10px 12px;
        border-radius: 4px;
        background: #f5f7fa;
        border-left: 3px solid #3a84ff;
        font-size: 12px;
        line-height: 1.6;
        color: #63656e;
        word-break: break-word;
    }
    .card-actions {
        display: flex;
        align-items: center;
        gap: 12px;
        margin-top: 4px;
        flex-wrap: wrap;

        ::v-deep .submit-card-btn.bk-button.is-disabled {
            background-color: #dcdee5;
            border-color: #dcdee5;
            color: #ffffff;
        }
    }
    .submit-hint {
        font-size: 12px;
        color: #979ba5;
    }
    .resolved-result-row {
        display: flex;
        align-items: center;
        gap: 12px;
        flex-wrap: wrap;
    }
    .resolved-badge {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        padding: 4px 10px;
        border-radius: 3px;
        font-size: 12px;
        line-height: 20px;

        &.tone-success {
            background: #e8f8ee;
            .badge-icon { color: #2dcb56; }
            .badge-primary { color: #313238; font-weight: 500; }
        }
        &.tone-danger {
            background: #ffeded;
            .badge-icon { color: #ea3636; }
            .badge-primary { color: #ea3636; font-weight: 500; }
        }
        &.tone-info {
            background: #e1ecff;
            .badge-icon { color: #3a84ff; }
            .badge-primary { color: #3a84ff; font-weight: 500; }
        }
        &.tone-muted {
            background: #f0f1f5;
            .badge-icon { color: #979ba5; }
            .badge-primary { color: #63656e; font-weight: 500; }
        }
    }
    .badge-icon {
        font-weight: 700;
    }
    .badge-operator {
        margin-left: 4px;
        color: #979ba5;
        font-weight: 400;
    }
    .resolved-plan-items {
        margin-top: 10px;
        padding: 8px 10px;
        border-radius: 4px;
        background: #f5f7fa;
        display: flex;
        flex-direction: column;
        gap: 4px;
    }
    .resolved-plan-item {
        display: flex;
        align-items: center;
        gap: 6px;
        font-size: 12px;
        color: #313238;
    }
    .check-mark {
        font-weight: 700;
        &.is-checked { color: #2dcb56; }
        &.is-unchecked { color: #c4c6cc; }
    }
    .resolved-free-text {
        margin-top: 10px;
        padding: 8px 10px;
        border-radius: 4px;
        background: #f5f7fa;
        color: #313238;
        font-size: 12px;
        line-height: 1.6;
        white-space: pre-wrap;
        word-break: break-word;
    }
    .resolved-note-line {
        margin-top: 10px;
        font-size: 12px;
        line-height: 20px;
        color: #63656e;
        word-break: break-word;
        .resolved-note-label { color: #979ba5; }
        .resolved-note-value { color: #313238; white-space: pre-wrap; }
    }
    @media (max-width: 560px) {
        .option-grid {
            grid-template-columns: 1fr;
        }
    }
</style>
