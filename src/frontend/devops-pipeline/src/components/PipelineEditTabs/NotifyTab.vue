<template>
    <constraint-wraper
        :classify="CLASSIFY_ENUM.SETTING"
        field="notices"
        show-label
        :show-constraint-area-bg="false"
        :space-between="false"
    >
        <template v-slot:constraint-area="{ props: { isOverride, toggleConstraint } }">
            <bk-card
                v-for="card in notifyList"
                :key="card.type"
                :is-collapse="true"
                :collapse-icons="icons"
                :border="false"
                class="notify-item"
            >
                <div
                    slot="header"
                    class="item-header"
                >
                    <span class="notify-title">{{ card.name }}</span>
                    <bk-link
                        v-if="editable || isOverride"
                        theme="primary"
                        icon="bk-icon icon-plus"
                        @click.stop="handleEdit(card.type, -1)"
                    >
                        {{ $t('newui.addNotice') }}
                    </bk-link>
                </div>
                <div class="item-content-area">
                    <div
                        v-for="(item, index) in getRenderInfo(card.type)"
                        :key="index"
                        class="item-content"
                    >
                        <div
                            v-if="editable || isOverride"
                            class="operate-icons"
                        >
                            <bk-popover
                                :disabled="isOverride"
                                ref="noticeEditPopover"
                                transfer
                            >
                                <bk-button
                                    text
                                    class="devops-icon icon-edit"
                                    :disabled="!(editable || isOverride)"
                                    @click="handleEdit(card.type, index)"
                                ></bk-button>
                                <div slot="content">
                                    <span>{{ $t('constraintConfTips') }}</span>
                                    <a
                                        class="text-link"
                                        @click="toggleConstraint($refs.noticeEditPopover?.[index]?.instance)"
                                    >{{ $t('unfollow') }}</a>
                                </div>
                            </bk-popover>
                            <bk-popover
                                :disabled="!(editable || isOverride)"
                                placement="bottom-start"
                                theme="project-manage-more-dot-menu light"
                                trigger="click"
                                :arrow="false"
                                :distance="0"
                            >
                                <span
                                    :class="['notices-more-menu-trigger', { 'notices-more-is-disabled': !(editable || isOverride) }]"
                                >
                                    <i
                                        class="devops-icon icon-more"
                                    ></i>
                                </span>
                                <ul
                                    class="setting-menu-list"
                                    slot="content"
                                >
                                    <li
                                        @click="handleDelete(card.type, index)"
                                        style="padding: 0 2px;cursor: pointer;"
                                    >
                                        {{ $t('delete') }}
                                    </li>
                                </ul>
                            </bk-popover>
                        </div>
                    
                        <div
                            class="item-info"
                            v-for="field in renderFields"
                            :key="field.col"
                        >
                            <div class="info-label">
                                {{ field.label }}
                            </div>
                            <div class="info-content">
                                <template v-if="field.col === 'users'">
                                    <template v-if="splitNotifyTokens(item.users).length">
                                        <span
                                            v-for="(token, idx) in splitNotifyTokens(item.users)"
                                            :key="`${idx}-${token}`"
                                        >
                                            <bk-user-display-name
                                                v-if="isPlainUserId(token)"
                                                :user-id="token"
                                            />
                                            <template v-else>{{ token }}</template>
                                            <template v-if="idx < splitNotifyTokens(item.users).length - 1">,</template>
                                        </span>
                                    </template>
                                    <span v-else>--</span>
                                </template>
                                <template v-else>
                                    {{ getShowContent(field.col, item[field.col]) }}
                                </template>
                            </div>
                        </div>
                    
                        <div
                            class="item-info"
                            v-if="item.wechatGroupFlag && item.wechatGroup && item.types && item.types.includes('WEWORK')"
                        >
                            <div class="info-label">
                                {{ $t('weChatGroupID') }}
                            </div>
                            <div class="info-content">
                                {{ item.wechatGroup }}
                            </div>
                        </div>
                    </div>
                </div>
            </bk-card>
        
            <bk-sideslider
                quick-close
                :width="640"
                :title="slideTitle"
                :is-show.sync="showSlider"
                ext-cls="edit-notify-container"
            >
                <div
                    class="edit-notify-content"
                    slot="content"
                >
                    <notify-setting
                        ref="notifySettingTab"
                        :project-group-and-users="projectGroupAndUsers"
                        :subscription="sliderEditItem"
                        :update-subscription="updateEditItem"
                    />
                </div>
                <div
                    class="edit-notify-footer"
                    slot="footer"
                >
                    <bk-button
                        theme="primary"
                        @click="handleSaveNotify"
                    >
                        {{ $t('confirm') }}
                    </bk-button>
                    <bk-button
                        style="margin-left: 4px;"
                        @click="hideSlider"
                    >
                        {{ $t('cancel') }}
                    </bk-button>
                </div>
            </bk-sideslider>
        </template>
    </constraint-wraper>
</template>

<script>
    import ConstraintWraper from '@/components/ConstraintWraper.vue'
    import NotifySetting from '@/components/pipelineSetting/NotifySetting'
    import { CLASSIFY_ENUM } from '@/hook/useTemplateConstraint'
    import { deepCopy } from '@/utils/util'
    import { mapGetters, mapActions } from 'vuex'

    export default {
        name: 'notify-tab',
        components: {
            NotifySetting,
            ConstraintWraper
        },
        
        props: {
            editable: {
                type: Boolean,
                default: true
            },
            successSubscriptionList: Array,
            failSubscriptionList: Array,
            cancelSubscriptionList: Array,
            publishSubscriptionList: Array,
            updateSubscription: Function
        },
        data () {
            return {
                CLASSIFY_ENUM,
                showSlider: false,
                sliderEditItem: {},
                editType: '', // 当前编辑通知类型，成功或失败
                editIndex: -1, // 当前编辑哪一项通知， -1表示新增
                icons: ['icon-right-shape', 'icon-down-shape'],
                projectGroupAndUsers: [],
                notifyList: [
                    {
                        type: 'successSubscriptionList',
                        name: this.$t('settings.whenSuc')
                    },
                    {
                        type: 'failSubscriptionList',
                        name: this.$t('settings.whenFail')
                    },
                    {
                        type: 'cancelSubscriptionList',
                        name: this.$t('settings.whenCancel')
                    },
                    {
                        type: 'publishSubscriptionList',
                        name: this.$t('settings.whenPublish')
                    }
                ],
                renderFields: [
                    {
                        col: 'types',
                        label: this.$t('settings.noticeType')
                    },
                    {
                        col: 'groups',
                        label: this.$t('settings.noticeGroup')
                    },
                    {
                        col: 'users',
                        label: this.$t('settings.additionUser')
                    },
                    {
                        col: 'content',
                        label: this.$t('settings.noticeContent')
                    }
                ],
                notifyTypeMap: {
                    EMAIL: this.$t('settings.emailNotice'),
                    WEWORK: this.$t('settings.rtxNotice'),
                    RTX: this.$t('settings.rtxNotice'),
                    WEWORK_GROUP: this.$t('settings.weworkGroup'),
                    VOICE: this.$t('settings.voice'),
                    WECHAT: this.$t('settings.wechatNotice'),
                    SMS: this.$t('settings.smsNotice')
                }
            }
        },
        computed: {
            ...mapGetters('atom', [
                'isTemplate'
            ]),
            defaultSuc () {
                return {
                    types: [],
                    groups: [],
                    users: '${{ci.actor}}',
                    wechatGroupFlag: false,
                    wechatGroup: '',
                    wechatGroupMarkdownFlag: false,
                    detailFlag: false,
                    content: this.$t('settings.defaultSuc')
                }
            },
            defaultFail () {
                return {
                    types: [],
                    groups: [],
                    users: '${{ci.actor}}',
                    wechatGroupFlag: false,
                    wechatGroup: '',
                    wechatGroupMarkdownFlag: false,
                    detailFlag: false,
                    content: this.$t('settings.defaultFail')
                }
            },
            defaultCancel () {
                return {
                    types: [],
                    groups: [],
                    users: '${{ci.actor}}',
                    wechatGroupFlag: false,
                    wechatGroup: '',
                    wechatGroupMarkdownFlag: false,
                    detailFlag: false,
                    content: this.$t('settings.defaultCancel')
                }
            },
            defaultPublish () {
                return {
                    types: [],
                    groups: [],
                    users: '${{ci.pipeline_owner}}',
                    wechatGroupFlag: false,
                    wechatGroup: '',
                    wechatGroupMarkdownFlag: false,
                    detailFlag: false,
                    content: this.$t('settings.defaultPublish')
                }
            },
            slideTitle () {
                const actionType = this.editIndex > -1 ? this.$t('newui.editNotice') : this.$t('newui.addNotice')
                const nameMap = {
                    successSubscriptionList: this.$t('settings.whenSuc'),
                    failSubscriptionList: this.$t('settings.whenFail'),
                    cancelSubscriptionList: this.$t('settings.whenCancel'),
                    publishSubscriptionList: this.$t('settings.whenPublish')
                }
                return actionType + ' - ' + (nameMap[this.editType] || '')
            }
        },
        async created () {
            this.projectGroupAndUsers = (await this.requestProjectGroupAndUsers(this.$route.params)) || []
        },
        methods: {
            ...mapActions('pipelines', [
                'requestProjectGroupAndUsers'
            ]),
            getRenderInfo (type) {
                return this[type]
            },
            splitNotifyTokens (val) {
                if (!val || val === '--') {
                    return []
                }
                return String(val).split(/[,;；，]/).map(s => s.trim()).filter(Boolean)
            },
            isPlainUserId (token) {
                return Boolean(token) && !/\$\{\{/.test(token) && !token.startsWith('$')
            },
            getShowContent (col, val) {
                let res = ''
                if (col === 'types') {
                    const showTypes = val.map(item => this.notifyTypeMap[item] || item)
                    return showTypes.join(',')
                } else if (col === 'groups') {
                    res = val.join(',')
                } else {
                    res = val
                }
                res = res || '--'
                return res
            },
            handleDelete (type, index) {
                const newList = [...this[type]]
                newList.splice(index, 1)
                this.updateSubscription(type, newList)
            },
            handleEdit (type, index) {
                this.showSlider = true
                this.editType = type
                this.editIndex = index
                if (index > -1 && this[type][index]) {
                    this.sliderEditItem = deepCopy(this[type][index])
                } else {
                    const defaultMap = {
                        successSubscriptionList: this.defaultSuc,
                        failSubscriptionList: this.defaultFail,
                        cancelSubscriptionList: this.defaultCancel,
                        publishSubscriptionList: this.defaultPublish
                    }
                    this.sliderEditItem = deepCopy(defaultMap[type] || this.defaultSuc)
                    if (this.isTemplate) {
                        this.sliderEditItem.detailFlag = true
                    }
                }
            },
            handleSaveNotify () {
                this.$refs?.notifySettingTab?.$refs?.notifyForm?.validate().then(() => {
                    const newList = [...this[this.editType]]
                    if (this.editIndex > -1) {
                        newList[this.editIndex] = this.sliderEditItem
                    } else {
                        newList.push(this.sliderEditItem)
                    }
                    this.updateSubscription(this.editType, newList)
                    this.hideSlider()
                })
            },
            updateEditItem (name, value) {
                Object.assign(this.sliderEditItem, { [name]: value })
                console.log(this.sliderEditItem, 'editing')
            },
            hideSlider () {
                this.showSlider = false
                this.editType = ''
                this.editIndex = -1
                this.sliderEditItem = {}
            }
        }
    }
</script>

<style lang="scss">
    .notify-item {
        margin-bottom: 8px;
        box-shadow: none;
        &:hover {
            box-shadow: none;
        }
        .bk-card-head {
            background-color: #F5F7FA;
            height: 40px;
        }
        .bk-card-body {
            padding: 16px 24px 0;
        }
        .item-header {
            height: 40px;
            display: flex;
            justify-content: space-between;
            align-items: center;
            font-size: 14px;
        }
        .item-content-area {
            display: flex;
            flex-wrap: wrap;
            .item-content {
                position: relative;
                width: 600px;
                border: 1px solid #DCDEE5;
                padding: 24px 24px 8px;
                margin-bottom: 16px;
                margin-right: 140px;
                .operate-icons {
                    .notices-more-menu-trigger.notices-more-is-disabled {
                        cursor: not-allowed;
                        color: #C4C6CC;
                    }
                    position: absolute;
                    top: 10px;
                    right: 10px;
                    display: flex;
                    align-items: center;
                    font-size: 16px;
                }
                .item-info {
                    display: flex;
                    font-size: 12px;
                    margin-bottom: 16px;
                    .info-label {
                        width: 100px;
                        color: #979BA5;
                    }
                    .info-content {
                        flex: 1;
                        color: #63656E;
                        word-break: break-all;
                    }
                }
            }
        }
    }
    .edit-notify-container {
        z-index: 2010;
        .edit-notify-content {
            padding: 20px 24px;
        }
        .bk-sideslider-footer {
            position: absolute;
            bottom: 0;
            .edit-notify-footer {
                margin-left: 24px;
            }
        }
    }

    @media screen and (max-width: 1496px) { /*当屏幕尺寸小于1496px时，应用下面的CSS样式*/
        .item-content {
            width: 520px !important;
            &:nth-child(odd) {
                margin-right: 80px !important;
            }
        }
    }

</style>
