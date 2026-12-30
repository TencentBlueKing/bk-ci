<template>
    <div class="pending-manual-items-alert-wrap">
        <div class="pending-manual-items-alert-bar">
            <bk-popover
                ref="pendingPopover"
                class="pending-manual-items-popover-trigger"
                placement="bottom-start"
                theme="light"
                :width="560"
                :disabled="isSingleDirectAiDecision"
                ext-cls="pending-manual-items-popover"
                :tippy-options="tippyOptions"
            >
                <div
                    class="pending-manual-items-alert"
                    @click.stop="handleAlertClick"
                >
                    <span class="pending-manual-items-alert-main">
                        <i class="devops-icon icon-exclamation"></i>
                        <span>{{ $t('details.pendingManualCount', [pendingItemCount]) }}</span>
                    </span>
                    <i class="devops-icon icon-list pending-manual-items-alert-icon"></i>
                </div>
                <div
                    slot="content"
                    class="pending-manual-items-popover-content"
                >
                    <div class="pmi-header">
                        <span class="pmi-title">{{ $t('details.pendingManual') }}</span>
                        <span class="pmi-count">{{ pendingItemCount }}</span>
                        <i
                            class="devops-icon icon-close pmi-close"
                            @click.stop="hidePendingPopover"
                        />
                    </div>
                    <ul class="pmi-list">
                        <li
                            v-for="row in pendingRows"
                            :key="row.key"
                            class="pmi-item"
                        >
                            <div class="pmi-item-head">
                                <span class="pmi-item-icon">
                                    <logo
                                        :name="row.config.logoName"
                                        size="14"
                                    />
                                </span>
                                <span
                                    v-bk-overflow-tips
                                    class="pmi-item-type"
                                >{{ row.item.itemTypeDesc }}</span>
                                <span
                                    v-if="row.handlerText"
                                    v-bk-overflow-tips
                                    class="pmi-item-handler"
                                >{{ row.handlerText }}</span>
                            </div>
                            <div class="pmi-item-body">
                                <bk-tag
                                    v-if="row.item.position"
                                    class="pmi-position-tag"
                                >
                                    {{ row.item.position }}
                                </bk-tag>
                                <span
                                    v-bk-overflow-tips
                                    class="pmi-item-path"
                                >{{ row.path }}</span>
                                <bk-button
                                    text
                                    theme="primary"
                                    class="pmi-item-action"
                                    @click.stop="handleAction(row.item, row.config.action)"
                                >
                                    {{ $t(row.config.actionLabelKey) }}
                                </bk-button>
                            </div>
                        </li>
                    </ul>
                </div>
            </bk-popover>
        </div>
    </div>
</template>

<script>
    import Logo from '@/components/Logo'
    import {
        PENDING_ITEM_ACTION,
        PENDING_ITEM_TYPE,
        getPendingItemConfig
    } from './buildRunningInfoConfig'

    const TIPPY_OPTIONS = {
        theme: 'light',
        interactive: true,
        arrow: true,
        trigger: 'click',
        hideOnClick: false,
        appendTo: () => document.body
    }

    export default {
        name: 'PendingManualItemsAlert',
        components: {
            Logo
        },
        props: {
            pendingItems: {
                type: Array,
                default: () => []
            },
            pendingItemCount: {
                type: Number,
                default: 0
            }
        },
        data () {
            return {
                tippyOptions: TIPPY_OPTIONS
            }
        },
        computed: {
            pendingRows () {
                return (this.pendingItems || []).map((item, index) => ({
                    item,
                    key: `${item.stageId || 's'}-${item.containerId || 'c'}-${item.taskId || index}`,
                    config: getPendingItemConfig(item.itemType),
                    path: String(item.componentPath || '').replace(/\//g, ' - '),
                    handlerText: this.formatHandlerText(item)
                }))
            },
            isSingleDirectAiDecision () {
                return (
                    this.pendingItemCount === 1
                    && this.pendingRows.length === 1
                    && this.pendingRows[0].item.itemType === PENDING_ITEM_TYPE.AI_DECISION
                )
            }
        },
        methods: {
            handleAlertClick () {
                if (this.isSingleDirectAiDecision) {
                    this.$emit('process', this.pendingRows[0].item)
                    return
                }
                this.showPendingPopover()
            },
            showPendingPopover () {
                this.$refs.pendingPopover?.showHandler()
            },
            hidePendingPopover () {
                this.$refs.pendingPopover?.hideHandler()
            },
            formatHandlerText (item) {
                if (item.itemType === PENDING_ITEM_TYPE.AI_DECISION && item.pendingMetaText) {
                    return item.pendingMetaText
                }
                const handlers = Array.isArray(item.handlers) ? item.handlers.filter(Boolean) : []
                if (handlers.length) {
                    const separator = String(this.$i18n?.locale).startsWith('zh') ? '、' : ', '
                    return `${this.$t('details.handlerLabel')}：${handlers.join(separator)}`
                }
                if (item.handlerDesc) {
                    return `${this.$t('details.handlerLabel')}：${item.handlerDesc}`
                }
                return ''
            },
            handleAction (item, action) {
                this.hidePendingPopover()
                if (action === PENDING_ITEM_ACTION.VIEW) {
                    this.$emit('highlight', item)
                    return
                }
                this.$emit('process', item)
            }
        }
    }
</script>

<style lang="scss">
@import "@/scss/mixins/ellipsis";

.pending-manual-items-popover {
    .tippy-tooltip {
        padding: 0;
        box-shadow: 0 2px 10px 0 rgba(0, 0, 0, 0.16);
    }
}

.pending-manual-items-alert-wrap {
    padding: 8px 24px 0;
    background-color: #ffffff;
}

.pending-manual-items-alert-bar {
    padding: 6px 8px;
    border-radius: 2px;
    background-color: #fdf4e8;
}

.pending-manual-items-popover-trigger {
    display: block;
    width: 100%;
    .bk-tooltip-ref {
        display: block;
        width: 100%;
    }
}

.pending-manual-items-alert {
    display: flex;
    align-items: center;
    gap: 16px;
    width: 100%;
    font-size: 12px;
    line-height: 20px;
    font-weight: 700;
    color: #e38b02;
    cursor: pointer;

    .pending-manual-items-alert-main {
        display: inline-flex;
        align-items: center;
        gap: 8px;
    }

    .devops-icon.icon-exclamation {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        width: 16px;
        height: 16px;
        font-size: 10px;
        line-height: 1;
        font-weight: 700;
        background-color: #ff9c01;
        color: #ffffff;
        border-radius: 50%;
        flex-shrink: 0;
    }

    .pending-manual-items-alert-icon {
        font-size: 14px;
        color: #699df4;
        transition: color 0.15s;
    }

    &:hover .pending-manual-items-alert-icon {
        color: #3a84ff;
    }
}

.pending-manual-items-popover-content {
    padding: 16px;
    color: #313238;
    text-align: left;

    .pmi-header {
        display: flex;
        align-items: center;
        gap: 8px;
        margin-bottom: 12px;
    }

    .pmi-title {
        font-size: 16px;
        font-weight: 700;
        line-height: 24px;
        color: #313238;
    }

    .pmi-count {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        min-width: 18px;
        height: 18px;
        padding: 0 5px;
        border-radius: 9px;
        background: #FF9C01;
        color: #fff;
        font-size: 12px;
        line-height: 18px;
    }

    .pmi-close {
        margin-left: auto;
        font-size: 14px;
        color: #979ba5;
        cursor: pointer;

        &:hover {
            color: #63656e;
        }
    }

    .pmi-list {
        margin: 0;
        padding: 0;
        list-style: none;
        display: grid;
        gap: 8px;
        padding-top: 8px;
        border-top: 1px solid #DCDEE5;
    }

    .pmi-item {
        &:not(:last-child) {
            padding-bottom: 12px;
            border-bottom: 1px solid #DCDEE5;
        }
    }

    .pmi-item-head {
        display: flex;
        align-items: center;
        gap: 8px;
        min-height: 24px;
    }

    .pmi-item-icon {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        flex-shrink: 0;
        font-size: 12px;
    }

    .pmi-item-type {
        @include ellipsis();
        flex: 1;
        min-width: 0;
        font-size: 14px;
        line-height: 22px;
        color: #313238;
        font-weight: 500;
    }

    .pmi-item-handler {
        @include ellipsis();
        flex-shrink: 0;
        max-width: 220px;
        font-size: 12px;
        line-height: 20px;
        color: #979ba5;
    }

    .pmi-item-body {
        display: flex;
        align-items: center;
        gap: 8px;
        margin-top: 8px;
        border-radius: 2px;
        background: #F5F7FA;
        overflow: hidden;
    }

    .pmi-position-tag {
        margin: 0;
        background: #EAEBF0;
        color: #4D4F56;
        height: 100%;
        padding: 4px 8px;
    }

    .pmi-item-path {
        @include ellipsis();
        flex: 1;
        min-width: 0;
        font-size: 12px;
        padding: 4px 8px;
        color: #979BA5;
    }

    .pmi-item-action {
        flex-shrink: 0;
        font-size: 12px;
        padding: 4px 8px;
    }
}
</style>
