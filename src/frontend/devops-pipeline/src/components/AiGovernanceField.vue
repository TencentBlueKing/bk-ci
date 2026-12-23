<template>
    <div class="ai-governance-section">
        <header
            :class="['ai-governance-header', { 'is-clickable': form.enable }]"
            @click="handleHeaderClick"
        >
            <div class="header-left">
                <svg
                    :class="['header-arrow', { 'is-collapsed': !form.enable || !isExpanded }]"
                    viewBox="0 0 12 12"
                    width="10"
                    height="10"
                    fill="currentColor"
                    aria-hidden="true"
                >
                    <path d="M2.5 4h7L6 8.5 2.5 4z" />
                </svg>
                <span class="header-title">{{ $t('aiGovernance.title') }}</span>
                <span
                    v-if="!form.enable"
                    class="header-hint"
                >
                    {{ $t('aiGovernance.enableDesc') }}
                </span>
            </div>
            <div
                class="header-switch"
                @click.stop
            >
                <bk-switcher
                    size="small"
                    theme="primary"
                    :value="form.enable"
                    :disabled="disabled"
                    @change="handleToggleEnable"
                />
            </div>
        </header>

        <div
            v-if="form.enable"
            v-show="isExpanded"
            class="bk-form bk-form-vertical ai-governance-form"
        >
            <form-field
                class="ai-field"
                hide-colon
                :label="$t('aiGovernance.reviewUsers')"
                :desc="$t('aiGovernance.reviewUsersDesc')"
            >
                <staff-input
                    name="reviewUsers"
                    :value="form.reviewUsers"
                    :disabled="disabled"
                    :placeholder="$t('aiGovernance.reviewUsersPlaceholder')"
                    :handle-change="handleFieldChange"
                />
            </form-field>

            <form-field
                class="ai-field"
                hide-colon
                required
                :label="$t('aiGovernance.notifyChannels')"
                :desc="$t('aiGovernance.notifyChannelsDesc')"
            >
                <div class="ai-channel-inline-row">
                    <bk-checkbox-group
                        class="ai-channel-group"
                        :value="form.notifyChannels"
                        @change="(val) => handleFieldChange('notifyChannels', val)"
                    >
                        <bk-checkbox
                            v-for="ch in channelOptions"
                            :key="ch.id"
                            :value="ch.id"
                            :disabled="disabled"
                            class="ai-channel-checkbox"
                        >
                            <span class="channel-option-inner">
                                <svg
                                    class="channel-icon"
                                    viewBox="0 0 16 16"
                                    width="14"
                                    height="14"
                                    fill="currentColor"
                                    aria-hidden="true"
                                >
                                    <path :d="ch.iconPath" />
                                </svg>
                                <span>{{ ch.label }}</span>
                            </span>
                        </bk-checkbox>
                    </bk-checkbox-group>

                    <bk-input
                        class="ai-chat-id-input"
                        :value="form.chatId"
                        :disabled="disabled || !showChatId"
                        :placeholder="$t('aiGovernance.chatIdPlaceholder')"
                        @change="(val) => handleFieldChange('chatId', val)"
                    />
                </div>
            </form-field>

            <div class="ai-sub-section">
                <div class="ai-sub-section-title">
                    {{ isFixedBinding
                        ? $t('aiGovernance.fixedSectionTitle')
                        : $t('aiGovernance.genericSectionTitle') }}
                </div>

                <form-field
                    v-if="isFixedBinding"
                    class="ai-field"
                    hide-colon
                    required
                    :label="$t('aiGovernance.autonomy')"
                    :desc="$t('aiGovernance.autonomyDesc')"
                >
                    <div class="ai-autonomy-cards">
                        <div
                            v-for="opt in autonomyOptions"
                            :key="opt.id"
                            :class="[
                                'ai-autonomy-card',
                                {
                                    'is-active': form.autonomy === opt.id,
                                    'is-disabled': disabled
                                }
                            ]"
                            @click="!disabled && handleFieldChange('autonomy', opt.id)"
                        >
                            <div class="card-head">
                                <span class="radio-dot"></span>
                                <span class="card-title">{{ opt.title }}</span>
                                <span
                                    v-if="opt.recommended"
                                    class="card-badge"
                                >
                                    {{ $t('aiGovernance.recommended') }}
                                </span>
                            </div>
                            <p class="card-desc">{{ opt.desc }}</p>
                        </div>
                    </div>
                </form-field>

                <div class="ai-governance-row">
                    <form-field
                        class="ai-governance-col"
                        hide-colon
                        required
                        :label="$t('aiGovernance.maxRounds')"
                        :desc="$t('aiGovernance.maxRoundsDesc', [maxRoundsLimit])"
                    >
                        <bk-select
                            :value="form.maxRounds"
                            :clearable="false"
                            :disabled="disabled"
                            @selected="(val) => handleFieldChange('maxRounds', val)"
                        >
                            <bk-option
                                v-for="item in maxRoundsOptions"
                                :key="item.id"
                                :id="item.id"
                                :name="item.name"
                            />
                        </bk-select>
                    </form-field>

                    <form-field
                        class="ai-governance-col"
                        hide-colon
                        required
                        :label="$t('aiGovernance.roundTimeout')"
                        :desc="$t('aiGovernance.roundTimeoutDesc')"
                    >
                        <bk-select
                            :value="form.roundTimeout"
                            :clearable="false"
                            :disabled="disabled"
                            @selected="(val) => handleFieldChange('roundTimeout', val)"
                        >
                            <bk-option
                                v-for="item in roundTimeoutOptions"
                                :key="item.id"
                                :id="item.id"
                                :name="item.name"
                            />
                        </bk-select>
                    </form-field>
                </div>
            </div>
        </div>
    </div>
</template>

<script>
    import StaffInput from '@/components/atomFormField/StaffInput'
    import FormField from '@/components/AtomPropertyPanel/FormField'

    const DEFAULT_MAX_ROUNDS = 5
    const DEFAULT_MAX_ROUNDS_LIMIT = 10
    const DEFAULT_ROUND_TIMEOUT = 3600
    const DEFAULT_ROUND_TIMEOUT_LIMIT = 14400

    const CHANNEL_ICON_PATHS = {
        EMAIL: [
            'M2 3.5h12a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1H2a1 1 0 0 1-1-1v-7a1 1 0 0 1 1-1z',
            'm0 1.2v.2l6 3.8 6-3.8v-.2H2z',
            'm0 1.6v5.2h12V6.3L8.4 9.9a.75.75 0 0 1-.8 0L2 6.3z'
        ].join(''),
        VOICE: [
            'M4.2 2.2c.4-.3 1-.2 1.3.2l1.2 1.7c.3.4.2 1-.1 1.3l-.9.8',
            'c.5 1.3 1.5 2.3 2.8 2.8l.8-.9c.3-.3.9-.4 1.3-.1l1.7 1.2',
            'c.4.3.5.9.2 1.3l-.8 1.1c-.5.7-1.4 1-2.2.8-3.6-.9-6.4-3.7-7.3-7.3',
            '-.2-.8.1-1.7.8-2.2l1.2-.7z'
        ].join(''),
        WEWORK: [
            'M6.2 2.5C3.5 2.5 1.5 4.3 1.5 6.6c0 1.2.6 2.3 1.6 3l-.4 1.7 1.7-.9',
            'c.6.2 1.2.3 1.8.3.2 0 .4 0 .6-.1a4 4 0 0 1-.3-1.5c0-2.1 1.9-3.8 4.3-3.8h.3',
            'c-.4-1.6-2.4-2.8-4.9-2.8zm4.6 3.7c-2 0-3.7 1.4-3.7 3.1 0 1.7 1.7 3.1 3.7 3.1',
            '.5 0 1-.1 1.4-.2l1.4.7-.3-1.4c.7-.6 1.2-1.4 1.2-2.2 0-1.7-1.7-3.1-3.7-3.1z'
        ].join(''),
        WEWORK_GROUP: [
            'M8 2.2C4.4 2.2 1.5 4.5 1.5 7.4c0 1.5.8 2.8 2 3.7l-.5 2.1 2.2-1.1',
            'c.9.3 1.8.5 2.8.5 3.6 0 6.5-2.3 6.5-5.2S11.6 2.2 8 2.2z',
            'm-1.8 4a1 1 0 1 1 0 2 1 1 0 0 1 0-2zm3.6 0a1 1 0 1 1 0 2 1 1 0 0 1 0-2z'
        ].join('')
    }

    export default {
        name: 'ai-governance-field',
        components: {
            StaffInput,
            FormField
        },
        props: {
            value: {
                type: Object,
                default: null
            },
            interactiveConfig: {
                type: Object,
                default: () => ({})
            },
            disabled: Boolean
        },
        data () {
            return {
                isExpanded: true
            }
        },
        computed: {
            isFixedBinding () {
                return this.interactiveConfig?.agentBinding === 'fixed'
            },
            maxRoundsLimit () {
                const limit = Number(this.interactiveConfig?.maxRoundsLimit)
                return limit > 0 ? Math.min(limit, DEFAULT_MAX_ROUNDS_LIMIT) : DEFAULT_MAX_ROUNDS_LIMIT
            },
            roundTimeoutLimit () {
                const limit = Number(this.interactiveConfig?.roundTimeoutLimit)
                return limit >= 60
                    ? Math.min(limit, DEFAULT_ROUND_TIMEOUT_LIMIT)
                    : DEFAULT_ROUND_TIMEOUT_LIMIT
            },
            defaultMaxRounds () {
                const def = Number(this.interactiveConfig?.defaultMaxRounds) || DEFAULT_MAX_ROUNDS
                return Math.min(Math.max(def, 1), this.maxRoundsLimit)
            },
            defaultRoundTimeout () {
                const def = Number(this.interactiveConfig?.defaultRoundTimeout) || DEFAULT_ROUND_TIMEOUT
                return Math.min(Math.max(def, 60), this.roundTimeoutLimit)
            },
            form () {
                const val = this.value || {}
                return {
                    enable: Boolean(val.enable),
                    reviewUsers: Array.isArray(val.reviewUsers) ? val.reviewUsers : [],
                    notifyChannels: Array.isArray(val.notifyChannels) && val.notifyChannels.length
                        ? val.notifyChannels
                        : ['WEWORK'],
                    chatId: val.chatId || '',
                    maxRounds: Number(val.maxRounds) || this.defaultMaxRounds,
                    roundTimeout: Number(val.roundTimeout) || this.defaultRoundTimeout,
                    onTimeout: val.onTimeout || 'REJECT',
                    autonomy: val.autonomy || 'balanced',
                    confirmHighRisk: val.confirmHighRisk !== undefined ? Boolean(val.confirmHighRisk) : true
                }
            },
            showChatId () {
                return this.form.notifyChannels.includes('WEWORK_GROUP')
            },
            channelOptions () {
                return [
                    { id: 'EMAIL', label: this.$t('aiGovernance.channelEmail') },
                    { id: 'VOICE', label: this.$t('aiGovernance.channelVoice') },
                    { id: 'WEWORK', label: this.$t('aiGovernance.channelWework') },
                    { id: 'WEWORK_GROUP', label: this.$t('aiGovernance.channelWeworkGroup') }
                ].map(item => ({
                    ...item,
                    iconPath: CHANNEL_ICON_PATHS[item.id]
                }))
            },
            autonomyOptions () {
                return [
                    {
                        id: 'balanced',
                        title: this.$t('aiGovernance.autonomyBalanced'),
                        desc: this.$t('aiGovernance.autonomyBalancedDesc'),
                        recommended: true
                    },
                    {
                        id: 'high',
                        title: this.$t('aiGovernance.autonomyHigh'),
                        desc: this.$t('aiGovernance.autonomyHighDesc')
                    },
                    {
                        id: 'cautious',
                        title: this.$t('aiGovernance.autonomyCautious'),
                        desc: this.$t('aiGovernance.autonomyCautiousDesc')
                    }
                ]
            },
            maxRoundsOptions () {
                const presets = [1, 2, 3, 5, 8, 10]
                    .filter(n => n <= this.maxRoundsLimit)
                if (!presets.includes(this.maxRoundsLimit)) {
                    presets.push(this.maxRoundsLimit)
                }
                if (!presets.includes(this.form.maxRounds) && this.form.maxRounds > 0) {
                    presets.push(this.form.maxRounds)
                }
                return presets
                    .sort((a, b) => a - b)
                    .map(n => ({ id: n, name: this.$t('aiGovernance.roundsUnit', [n]) }))
            },
            roundTimeoutOptions () {
                const candidates = [
                    { id: 900, name: this.$t('aiGovernance.timeout15m') },
                    { id: 1800, name: this.$t('aiGovernance.timeout30m') },
                    { id: 3600, name: this.$t('aiGovernance.timeout1h') },
                    { id: 7200, name: this.$t('aiGovernance.timeout2h') },
                    { id: 14400, name: this.$t('aiGovernance.timeout4h') }
                ]
                return candidates.filter(c => c.id <= this.roundTimeoutLimit)
            }
        },
        methods: {
            emitNext (patch) {
                const next = {
                    enable: this.form.enable,
                    reviewUsers: this.form.reviewUsers,
                    notifyChannels: this.form.notifyChannels,
                    chatId: this.form.chatId,
                    maxRounds: this.form.maxRounds,
                    roundTimeout: this.form.roundTimeout,
                    onTimeout: 'REJECT',
                    ...(this.isFixedBinding
                        ? {
                            autonomy: this.form.autonomy,
                            confirmHighRisk: this.form.confirmHighRisk
                        }
                        : {}),
                    ...patch
                }
                if (!next.notifyChannels.includes('WEWORK_GROUP')) {
                    next.chatId = ''
                }
                this.$emit('change', 'aiGovernance', next)
            },
            handleHeaderClick () {
                if (!this.form.enable) return
                this.isExpanded = !this.isExpanded
            },
            handleToggleEnable (enabled) {
                const nextEnabled = Boolean(enabled)
                if (nextEnabled) {
                    this.isExpanded = true
                }
                this.emitNext({ enable: nextEnabled })
            },
            handleFieldChange (name, value) {
                this.emitNext({ [name]: value })
            }
        }
    }
</script>

<style lang="scss" scoped>
    .ai-governance-section {
        margin: 16px 0 12px;
    }

    .ai-governance-header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        height: 36px;
        padding: 0 12px;
        border-radius: 2px;
        background: #f0f1f5;
        cursor: default;
        user-select: none;

        &.is-clickable {
            cursor: pointer;
        }

        .header-left {
            display: flex;
            align-items: center;
            gap: 6px;
            min-width: 0;
        }

        .header-arrow {
            color: #63656e;
            transition: transform 0.2s ease;
            flex-shrink: 0;

            &.is-collapsed {
                transform: rotate(-90deg);
            }
        }

        .header-title {
            font-size: 13px;
            font-weight: 700;
            color: #313238;
            line-height: 20px;
            flex-shrink: 0;
        }

        .header-hint {
            margin-left: 6px;
            font-size: 12px;
            color: #979ba5;
            overflow: hidden;
            text-overflow: ellipsis;
            white-space: nowrap;
        }

        .header-switch {
            display: flex;
            align-items: center;
            flex-shrink: 0;
        }
    }

    .ai-governance-form {
        padding: 16px 0 4px;

        .ai-field {
            margin-top: 0;
            margin-bottom: 16px;

            &:last-child {
                margin-bottom: 0;
            }
        }

        ::v-deep .form-field.bk-form-item {
            .bk-label {
                display: inline-flex;
                align-items: center;
                line-height: 20px;
                margin-bottom: 6px;
                font-size: 12px;
                color: #313238;
            }

            &.is-required .bk-label::after {
                top: 0;
                right: auto;
                position: static;
                margin-left: 3px;
                order: 1;
            }

            .bk-label .bk-tooltip {
                order: 2;
                margin-left: 4px;
            }
        }

        .ai-channel-inline-row {
            display: flex;
            align-items: center;
            flex-wrap: wrap;
            gap: 10px 14px;
        }

        .ai-channel-group {
            display: inline-flex;
            align-items: center;
            flex-wrap: wrap;
            gap: 8px 16px;
            flex-shrink: 0;
        }

        .ai-channel-checkbox {
            margin-right: 0;
        }

        .channel-option-inner {
            display: inline-flex;
            align-items: center;
            gap: 4px;
            font-size: 12px;
            color: #313238;
        }

        .channel-icon {
            color: #979ba5;
            flex-shrink: 0;
        }

        .ai-chat-id-input {
            flex: 1;
            min-width: 170px;
        }

        .ai-sub-section {
            margin-top: 16px;
            padding-top: 16px;
            border-top: 1px solid #eaebf0;
        }

        .ai-sub-section-title {
            margin-bottom: 12px;
            font-size: 13px;
            font-weight: 700;
            color: #313238;
            line-height: 20px;
        }

        .ai-autonomy-cards {
            display: grid;
            grid-template-columns: repeat(3, minmax(0, 1fr));
            gap: 12px;
        }

        .ai-autonomy-card {
            padding: 12px;
            border: 1px solid transparent;
            border-radius: 2px;
            background: #f5f7fa;
            cursor: pointer;
            transition: border-color 0.15s ease, background 0.15s ease;

            &:hover:not(.is-disabled):not(.is-active) {
                background: #f0f1f5;
            }

            &.is-active {
                border-color: #3a84ff;
                background: #f0f5ff;

                .radio-dot {
                    border-color: #3a84ff;

                    &::after {
                        opacity: 1;
                    }
                }
            }

            &.is-disabled {
                cursor: not-allowed;
                opacity: 0.7;
            }

            .card-head {
                display: flex;
                align-items: center;
                gap: 6px;
                margin-bottom: 6px;
            }

            .radio-dot {
                position: relative;
                width: 14px;
                height: 14px;
                border-radius: 50%;
                border: 1px solid #979ba5;
                background: #ffffff;
                flex-shrink: 0;

                &::after {
                    content: '';
                    position: absolute;
                    top: 3px;
                    left: 3px;
                    width: 6px;
                    height: 6px;
                    border-radius: 50%;
                    background: #3a84ff;
                    opacity: 0;
                }
            }

            .card-title {
                font-size: 12px;
                font-weight: 600;
                color: #313238;
                line-height: 18px;
            }

            .card-badge {
                padding: 0 5px;
                border-radius: 2px;
                background: #e4faf0;
                color: #14a568;
                font-size: 11px;
                line-height: 18px;
            }

            .card-desc {
                margin: 0;
                padding-left: 20px;
                font-size: 12px;
                line-height: 18px;
                color: #63656e;
            }
        }

        .ai-governance-row {
            display: grid;
            grid-template-columns: repeat(2, minmax(0, 1fr));
            gap: 16px;
        }

        .ai-governance-col {
            margin-top: 0 !important;
        }
    }
</style>
