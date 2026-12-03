<template>
    <div class="info-collapse-panel">
        <div
            v-for="panel in panels"
            :key="panel.name"
            class="no-animation-collapse"
        >
            <header class="pipeline-base-config-panel-header">
                {{ $t(panel.name) }}
            </header>
            <div
                class="base-info-panel-content"
            >
                <p
                    v-for="row in panel.rows"
                    :key="row.key"
                >
                    <ul
                        v-if="row.key === 'parallelConfDetail'"
                        class="parallel-conf-detail"
                    >
                        <li
                            class="parallel-conf-detail-row"
                            v-for="item in parallelSettingRows"
                            :key="item.key"
                        >
                            <label>
                                {{ $t(item.label) }}
                            </label>
                            <span>
                                {{ item.value }}
                            </span>
                        </li>
                    </ul>
                    <template v-else>
                        <label
                            v-if="row.key !== 'namingConvention'"
                            class="base-info-block-row-label"
                        >{{ $t(row.key) }}</label>
                        <bk-popover
                            v-else
                            theme="light"
                            :width="892"
                            placement="top-start"
                        >
                            <label class="base-info-block-row-label dotted">{{ $t(row.key) }}</label>
                            <div slot="content">
                                <NamingConventionTip />
                            </div>
                        </bk-popover>
                        <span class="base-info-block-row-value">
                            <template v-if="Array.isArray(row.value)">
                                <template v-if="row.value.length > 0">
                                    <bk-tag
                                        v-for="label in row.value"
                                        :key="label"
                                        class="base-info-block-row-value-label"
                                        @click="goPipelineManageList(row.key, label.id)"
                                    >
                                        {{ label.name || label }}
                                    </bk-tag>
                                </template>
                                <template v-else>
                                    --
                                </template>
                            </template>
                            <template v-else>
                                <bk-user-display-name
                                    v-if="['modificationDetail', 'creatorDetail', 'creator'].includes(row.key) && row.value"
                                    :user-id="row.value"
                                />
                                <span v-else-if="row.value">{{ row.value }}</span>
                                <time-display
                                    v-else-if="row.timeValue"
                                    :value="row.timeValue"
                                />
                                <span v-else>--</span>
                                <span
                                    v-if="row.value && row.timeValue"
                                    class="base-info-block-row-value-gray"
                                > | <time-display :value="row.timeValue" /></span>
                                <span
                                    v-else-if="row.grayDesc"
                                    class="base-info-block-row-value-gray"
                                >{{ row.grayDesc }}</span>
                            </template>
                        </span>
                    </template>
                </p>
            </div>
        </div>
    </div>
</template>
<script>
    import NamingConventionTip from '@/components/namingConventionTip.vue'
    import { BUILD_CANCEL_POLICY_DEFAULT } from '@/store/constants'
    import TimeDisplay from '../../../../common-lib/time-display'
    import { mapActions, mapGetters, mapState } from 'vuex'

    export default {
        components: {
            NamingConventionTip,
            TimeDisplay
        },
        props: {
            basicInfo: {
                type: Object,
                required: true
            }
        },
        data () {
            return {
                activeName: ['baseInfo', 'executeConfig'],
                namingStyle: {
                    CLASSIC: this.$t('CLASSIC'),
                    CONSTRAINED: this.$t('CONSTRAINED')
                },
                currentGroups: []
            }
        },
        computed: {
            ...mapGetters('atom', [
                'isTemplate'
            ]),
            ...mapState('pipelines', [
                'allPipelineGroup'
            ]),
            panels () {
                return [{
                    name: 'baseInfo',
                    rows: this.baseInfoRows
                }, {
                    name: 'executeConfig',
                    rows: this.executeConfRows
                }]
            },
            baseInfoRows () {
                const { basicInfo } = this
                const { inheritedDialect, projectDialect, pipelineDialect } = basicInfo?.pipelineAsCodeSettings ?? {}
                const namingConvention = inheritedDialect ? this.namingStyle[projectDialect] : this.namingStyle[pipelineDialect]
                const groupList = this.allPipelineGroup.length ? this.allPipelineGroup : this.currentGroups
                const viewNameList = groupList?.filter(item => basicInfo?.viewNames?.includes(item.name) ?? false)
                return this.isTemplate
                    ? [
                        {
                            key: 'name',
                            value: basicInfo?.pipelineName
                        },
                        {
                            key: 'desc',
                            value: basicInfo?.desc
                        },
                        {
                            key: 'template.templateType',
                            value: this.$t(`template.${basicInfo?.type}`)
                        },
                        {
                            key: 'label',
                            value: basicInfo?.labelNames ?? []
                        },
                        {
                            key: 'creator',
                            value: basicInfo?.creator
                        },
                        {
                            key: 'createTime',
                            timeValue: basicInfo?.createTime
                        }
                    ]
                    : [
                        {
                            key: 'pipelineName',
                            value: basicInfo?.pipelineName
                        },
                        {
                            key: 'label',
                            value: basicInfo?.labelNames ?? []
                        },
                        {
                            key: 'pipelineGroup',
                            value: viewNameList ?? []
                        },
                        {
                            key: 'desc',
                            value: basicInfo?.desc
                        },
                        {
                            key: 'namingConvention',
                            value: namingConvention,
                            grayDesc: inheritedDialect ? ` ( ${this.$t('inheritedProject')} )` : ''
                        },
                        {
                            key: 'modificationDetail',
                            value: basicInfo?.versionUpdater,
                            timeValue: basicInfo?.versionUpdateTime
                        },
                        {
                            key: 'creatorDetail',
                            value: basicInfo?.creator,
                            timeValue: basicInfo?.createTime
                        }
                    ]
            },

            executeConfRows () {
                const runLockType = this.basicInfo?.runLockType?.toLowerCase?.()
                const buildCancelPolicy = this.basicInfo?.buildCancelPolicy || BUILD_CANCEL_POLICY_DEFAULT
                return [
                    {
                        key: 'customBuildNum',
                        value: this.basicInfo?.buildNumRule ?? '--'
                    },
                    {
                        key: 'settings.whenVariableExceedsLength',
                        value: this.$t(this.basicInfo?.failIfVariableInvalid ? 'settings.errorAndHalt' : 'settings.clearTheValue')
                    },
                    {
                        key: 'parallelSetting',
                        value: this.$t(`settings.runningOption.${runLockType ?? '--'}`)
                    },
                    ...(['group_lock', 'multiple'].includes(runLockType)
                        ? [{
                            key: 'parallelConfDetail'
                        }]
                        : []
                    ),
                    {
                        key: 'settings.buildCancelPolicyLabel',
                        value: this.$t(`settings.buildCancelPolicyOptions.${buildCancelPolicy}`)
                    }
                ]
            },
            arrivalPolicyLabel () {
                const subGroup = (this.basicInfo?.concurrencySubGroup || '').trim()
                const cancel = !!this.basicInfo?.concurrencyCancelInProgress
                if (subGroup) {
                    return this.$t(cancel ? 'settings.arrivalCancelBatch' : 'settings.arrivalKeepBatch')
                }
                return this.$t(cancel ? 'settings.arrivalCancelGroup' : 'settings.arrivalQueue')
            },
            parallelSettingRows () {
                const runLockType = this.basicInfo?.runLockType?.toLowerCase?.()
                if (runLockType === 'group_lock') {
                    return [
                        {
                            key: 'concurrencyGroup',
                            label: 'group.groupName',
                            value: this.basicInfo?.concurrencyGroup ?? '--'
                        },
                        {
                            key: 'concurrencyCancelInProgress',
                            label: 'settings.arrivalPolicy',
                            value: this.arrivalPolicyLabel
                        },
                        ...(this.basicInfo?.concurrencySubGroup
                            ? [{
                                key: 'concurrencySubGroup',
                                label: 'settings.subGroup',
                                value: this.basicInfo.concurrencySubGroup
                            }]
                            : []
                        ),
                        ...(!(this.basicInfo?.concurrencyCancelInProgress && !this.basicInfo?.concurrencySubGroup)
                            ? [
                                {
                                    key: 'maxQueueSize',
                                    label: 'settings.largestNum',
                                    value: this.basicInfo?.maxQueueSize ?? '--'
                                },
                                {
                                    key: 'waitQueueTimeMinute',
                                    label: 'settings.lagestTime',
                                    value: Number.isInteger(this.basicInfo?.waitQueueTimeMinute) ? `${this.basicInfo?.waitQueueTimeMinute}${this.$t('settings.minutes')}` : '--'
                                }

                            ]
                            : []
                        )
                    ]
                }

                return [
                    ...(!this.basicInfo?.concurrencyCancelInProgress
                        ? [
                            {
                                key: 'maxConRunningQueueSize',
                                label: 'settings.concurrentMaxConcurrency',
                                value: this.basicInfo?.maxConRunningQueueSize ?? '--'
                            },
                            {
                                key: 'waitQueueTimeMinute',
                                label: 'settings.concurrentTimeout',
                                value: Number.isInteger(this.basicInfo?.waitQueueTimeMinute) ? `${this.basicInfo?.waitQueueTimeMinute}${this.$t('settings.minutes')}` : '--'
                            }
                        ]
                        : []
                    )
                ]
            }
        },
        async mounted () {
            if (!this.allPipelineGroup.length) {
                const res = await this.requestAllPipelineGroup({
                    projectId: this.$route.params.projectId
                })
                this.currentGroups = res.data
            }
        },
        methods: {
            ...mapActions('pipelines', ['requestAllPipelineGroup']),
            goPipelineManageList (key, viewId) {
                if (key === 'pipelineGroup') {
                    this.$router.push({
                        name: 'PipelineManageList',
                        params: {
                            viewId
                        }
                    })
                }
            }
        }
    }
</script>

<style lang="scss">
    @import url('@/scss/info-collapsed.scss');
</style>
<style lang="scss" scoped>
.pipeline-base-config-panel-header {
    margin: 0 10px 18px;
}
</style>
