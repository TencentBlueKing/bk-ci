<template>
    <div class="ai-governance-section">
        <header
            :class="['ai-governance-header', { 'is-clickable': form.enable }]"
            @click="handleHeaderClick"
        >
            <div class="header-left">
                <i
                    :class="[
                        'devops-icon icon-down-shape header-arrow',
                        { 'is-collapsed': !form.enable || !isExpanded }
                    ]"
                />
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
                                <i :class="['devops-icon channel-icon', ch.icon]" />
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
                    { id: 'EMAIL', icon: 'icon-email-shape', label: this.$t('aiGovernance.channelEmail') },
                    { id: 'VOICE', icon: 'icon-mobile', label: this.$t('aiGovernance.channelVoice') },
                    { id: 'WEWORK', icon: 'icon-wework', label: this.$t('aiGovernance.channelWework') },
                    { id: 'WEWORK_GROUP', icon: 'icon-dialogue', label: this.$t('aiGovernance.channelWeworkGroup') }
                ]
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
            display: inline-block;
            font-size: 12px;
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
            font-size: 14px;
            line-height: 1;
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
