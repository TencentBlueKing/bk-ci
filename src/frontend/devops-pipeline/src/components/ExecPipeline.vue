<template>
    <div class="exec-pipeline-wrapper">
        <div
            ref="scrollViewPort"
            class="pipeline-model-scroll-viewport"
        >
            <p></p>
        </div>
        <div class="pipeline-exec-summary">
            <div class="pipeline-exec-count">
                <span>{{ $t("details.num") }}</span>
                <bk-select
                    ext-cls="pipeline-exec-count-select"
                    :value="executeCount"
                    :popover-width="360"
                    :clearable="false"
                    @selected="handleExecuteCountChange"
                >
                    <bk-option
                        v-for="item in executeCounts"
                        :key="item.id"
                        :id="item.id"
                        :name="item.name"
                    >
                        <p class="exec-count-select-option">
                            <span>{{ item.name }}</span>
                            <span
                                v-if="item.timeCost"
                                class="exec-count-time-cost"
                            >{{ item.timeCost }}</span>
                            <span class="exec-count-select-option-user">{{ item.user }}</span>
                        </p>
                    </bk-option>
                </bk-select>
                <span class="exec-status-label">
                    {{ $t("details.times", [statusLabel]) }}
                    <span
                        v-if="execDetail.status === 'CANCELED' && !execDetail.buildEndInfo"
                        v-bk-tooltips="`${$t('details.canceller')}：${cancelUserId}`"
                        class="devops-icon icon-info-circle"
                    >
                    </span>
                </span>
                <span v-if="!isRunning"> {{ $t("details.totalCost") }}：{{ sumCost }} </span>
            </div>
            <ul class="pipeline-exec-timeline">
                <li
                    class="pipeline-exec-timeline-item"
                    v-for="step in timeSteps"
                    :key="step.title"
                >
                    <span class="title-item">
                        <p>{{ step.title }}</p>
                        <span
                            v-bk-tooltips="step.popup"
                            class="time-step-divider"
                        >
                            <p></p>
                        </span>
                    </span>
                    <!-- <p v-bk-tooltips="step.popup" class="time-step-divider"></p> -->
                    <p class="constant-width-num">
                        {{ step.description }}
                    </p>
                </li>
            </ul>
        </div>
        <section class="pipeline-exec-content">
            <header class="pipeline-style-setting-header">
                <!-- <mode-switch /> -->
                <bk-checkbox
                    :true-value="true"
                    :false-value="false"
                    :value="hideSkipExecTask"
                    @change="setHideSkipExecTask"
                    ext-cls="hide-skip-pipeline-task"
                >
                    {{ $t("details.hideSkipStep") }}
                </bk-checkbox>
                <bk-checkbox
                    :true-value="true"
                    :false-value="false"
                    v-model="isExpandAllMatrix"
                    @change="expandAllMatrix"
                    style="margin-right: 16px;"
                >
                    {{ $t("details.isExpandJob") }}
                </bk-checkbox>
                <bk-button
                    text
                    theme="primary"
                    @click="showCompleteLog"
                >
                    <i class="devops-icon icon-txt"></i>
                    {{ $t("history.viewLog") }}
                </bk-button>
            </header>
            <simplebar
                class="exec-pipeline-scroll-box"
                :class-names="{
                    track: 'pipeline-scrollbar-track'
                }"
                ref="scrollBox"
                data-simplebar-auto-hide="false"
            >
                <div class="exec-pipeline-ui-wrapper">
                    <bk-pipeline
                        :editable="false"
                        ref="bkPipeline"
                        is-exec-detail
                        :current-exec-count="executeCount"
                        :cancel-user-id="cancelUserId"
                        :user-name="userName"
                        :pipeline="curPipeline"
                        :ai-pending-task-map="aiPendingTaskMap"
                        :ai-atom-code-map="aiAtomCodeMap"
                        v-bind="$attrs"
                        @click="handlePipelineClick"
                        @stage-check="handleStageCheck"
                        @stage-retry="handleRetry"
                        @atom-quality-check="qualityCheck"
                        @atom-review="reviewAtom"
                        @atom-ai-decision="handleAtomAiDecision"
                        @atom-continue="handleContinue"
                        @atom-exec="handleExec"
                        @debug-container="debugDocker"
                        @sub-pipeline-access="handleSubPipelineAccess"
                    />
                </div>
            </simplebar>
            <footer
                v-if="showErrorPopup"
                ref="errorPopup"
                :class="{
                    'exec-errors-popup': true,
                    visible: showErrors
                }"
            >
                <bk-button
                    text
                    class="drag-dot"
                    theme="normal"
                    @click="toggleErrorPopup"
                >
                    <i class="bk-icon icon-angle-up toggle-error-popup-icon" />
                </bk-button>
                <bk-tab
                    class="pipeline-exec-error-tab"
                    :active="activeTab"
                    :label-height="42"
                    type="unborder-card"
                >
                    <template slot="setting">
                        <bk-link
                            class="pipeline-error-guide-link"
                            theme="primary"
                            target="_blank"
                            :href="pipelineErrorGuideLink"
                        >
                            <span class="fix-error-jump">
                                <logo
                                    class="fix-error-jump-icon"
                                    size="20"
                                    name="tiaozhuan"
                                />
                                {{ $t("details.pipelineErrorGuide") }}
                            </span>
                        </bk-link>
                    </template>
                    <bk-tab-panel
                        v-for="(panel, index) in panels"
                        v-bind="panel"
                        :key="index"
                        :render-label="renderLabel"
                    >
                        <bk-table
                            ext-cls="error-popup-table"
                            :data="errorList"
                            :border="false"
                            @row-click="(row) => setAtomLocate(row)"
                            highlight-current-row
                        >
                            <bk-table-column width="80">
                                <div
                                    slot-scope="props"
                                    class="exec-error-type-cell"
                                >
                                    <span class="exec-error-locate-icon">
                                        <Logo
                                            v-if="isActiveErrorAtom(props.row)"
                                            name="location-right"
                                            size="18"
                                        />
                                    </span>
                                    <logo
                                        v-if="props.row.errorTypeConf"
                                        :name="props.row.errorTypeConf.icon"
                                        size="18"
                                    />
                                </div>
                            </bk-table-column>
                            <bk-table-column
                                v-for="(column, i) in errorsTableColumns"
                                v-bind="column"
                                :key="i"
                            />
                            <bk-table-column :label="$t('details.pipelineErrorInfo')">
                                <template v-slot="props">
                                    <div
                                        class="build-error-cell"
                                        :class="{ 'is-active': isActiveErrorAtom(props.row) }"
                                    >
                                        <span class="build-error-info">
                                            {{ props.row.errorMsg }}
                                        </span>
                                        <span
                                            v-if="!props.row.cleaned"
                                            class="build-error-actions"
                                        >
                                            <bk-button
                                                class="build-error-see-more"
                                                theme="primary"
                                                @click.stop="setAtomLocate(props.row, true)"
                                                text
                                            >
                                                {{ $t("history.viewLog") }}
                                            </bk-button>
                                        </span>
                                    </div>
                                </template>
                            </bk-table-column>
                        </bk-table>
                    </bk-tab-panel>
                </bk-tab>
            </footer>
        </section>
        <mini-map
            v-if="Array.isArray(curPipeline.stages)"
            ref="miniMap"
            class="exec-pipeline-mini-map"
            :stages="curPipeline.stages"
            :scroll-class="scrollElement"
        />
        <bk-dialog
            v-model="showRetryStageDialog"
            render-directive="if"
            ext-cls="stage-retry-dialog"
            :width="400"
            :auto-close="false"
            @confirm="retryPipeline(true)"
        >
            <bk-radio-group v-model="failedContainer">
                <bk-radio :value="false">{{ $t("editPage.retryAllJobs") }}</bk-radio>
                <bk-radio :value="true">{{ $t("editPage.retryFailJobs") }}</bk-radio>
            </bk-radio-group>
        </bk-dialog>
        <check-atom-dialog
            :is-show-check-dialog="isShowCheckDialog"
            :toggle-check="toggleCheckDialog"
            :element="currentAtom"
        />

        <div class="queue-time-detail-popup">
            <div class="pipeline-time-detail-sum">
                <span>{{ $t("details.queueCost") }}</span>
                <span class="constant-width-num">{{ queueCost }}</span>
            </div>
        </div>
        <div class="time-detail-popup">
            <div class="pipeline-time-detail-sum">
                <span>{{ $t("details.totalCost") }}</span>
                <span class="constant-width-num">{{
                    isRunning ? `${$t("details.running")}...` : totalCost
                }}</span>
            </div>
            <ul class="pipeline-time-detail-sum-list">
                <li
                    v-for="cost in timeDetailRows"
                    :key="cost.field"
                >
                    <span>{{ cost.label }}</span>
                    <span class="constant-width-num">{{ cost.value }}</span>
                </li>
            </ul>
        </div>
        <template v-if="execDetail && showLog">
            <complete-log
                @close="hideCompleteLog"
                :execute-count="executeCount"
                :exec-detail="execDetail"
            ></complete-log>
        </template>
    </div>
</template>

<script>
    import CheckAtomDialog from '@/components/CheckAtomDialog'
    import CompleteLog from '@/components/ExecDetail/completeLog'
    import Logo from '@/components/Logo'
    import MiniMap from '@/components/MiniMap'
    import { errorTypeMap } from '@/utils/pipelineConst'
    import { resolveReviewUsers } from '@/utils/reviewUsers'
    import { convertMillSec, convertTime } from '@/utils/util'
    import BkPipeline, { loadI18nMessages } from 'bkui-pipeline/vue2'
    import simplebar from 'simplebar-vue'
    import 'simplebar-vue/dist/simplebar.min.css'
    import 'bkui-pipeline/dist/bk-pipeline.css'
    import { mapActions, mapState, mapGetters } from 'vuex'

    // 与后端 BuildEndInfo.SYSTEM_CANCEL_USER 一致：系统取消时写入的占位，不是真实操作人
    const SYSTEM_CANCEL_USER = 'System'

    const getSubPipelineAccessUrl = (atom) => {
        const {
            projectId,
            pipelineId,
            buildId
        } = atom?.subPipelineBuildInfo ?? {}
        if (!projectId || !pipelineId || !buildId) {
            return ''
        }
        return `${WEB_URL_PREFIX}/pipeline/${projectId}/${pipelineId}/detail/${buildId}`
    }
    
    export default {
        components: {
            simplebar,
            CheckAtomDialog,
            CompleteLog,
            Logo,
            MiniMap,
            BkPipeline
        },
        props: {
            execDetail: {
                type: Object,
                required: true
            },
            isRunning: Boolean,
            aiPendingSteps: {
                type: Array,
                default: () => []
            }
        },
        data () {
            return {
                showRetryStageDialog: false,
                showLog: false,
                retryTaskId: '',
                skipTask: false,
                isExpandAllMatrix: this.$route.hash.indexOf('collapsedAllJob') === -1,
                failedContainer: true,
                activeTab: 'errors',
                currentAtom: {},
                showErrors: false,
                activeErrorAtom: null,
                activeHighlightTarget: null,
                buildEndHighlightTimer: null,
                afterAsideVisibleDone: null,
                errorRow: null,
                isErrorOverflow: [],
                curPipeline: this.execDetail?.model,
                pipelineErrorGuideLink: this.$pipelineDocs.PIPELINE_ERROR_GUIDE_DOC,
                scrollElement: '.pipeline-detail-wrapper.biz-content',
                isShowCheckDialog: false,
                hasHandledRouteParams: false
            }
        },
        computed: {
            ...mapState([
                'pipelineMode'
            ]),
            ...mapState('common', ['ruleList', 'templateRuleList']),
            ...mapState('atom', [
                'hideSkipExecTask',
                'showPanelType',
                'isPropertyPanelVisible',
                'aiAtomCodeMap'
            ]),
            ...mapGetters('atom', [
                'getAllElements'
            ]),
            panels () {
                return [
                    {
                        name: 'errors',
                        label: this.$t('Errors')
                    }
                ]
            },
            timeDetailConf () {
                return {
                    allowHtml: true,
                    theme: 'light',
                    placement: 'bottom'
                }
            },
            errorList () {
                return this.execDetail?.errorInfoList?.map((error, index) => ({
                ...error,
                errorTypeAlias: this.$t(errorTypeMap[error.errorType]?.title ?? errorTypeMap[0]?.title),
                errorTypeConf: errorTypeMap[error.errorType] ?? errorTypeMap[0]
            }))
            },
            showErrorPopup () {
                return Array.isArray(this.errorList) && this.errorList.length > 0
            },
            aiPendingTaskMap () {
                if (!Array.isArray(this.aiPendingSteps)) return {}
                return this.aiPendingSteps.reduce((acc, step) => {
                    if (!step?.taskId) return acc
                    if (
                        step.executeCount
                        && this.executeCount
                        && Number(step.executeCount) !== Number(this.executeCount)
                    ) {
                        return acc
                    }
                    acc[step.taskId] = step
                    return acc
                }, {})
            },
            timeDetailRows () {
                return ['executeCost', 'systemCost', 'waitCost'].map((key) => ({
                    field: key,
                    label: this.$t(`details.${key}`),
                    value: convertMillSec(this.execDetail?.model?.timeCost?.[key])
                }))
            },
            queueCost () {
                return convertMillSec(this.execDetail?.model?.timeCost?.queueCost)
            },
            totalCost () {
                return convertMillSec(this.execDetail?.model?.timeCost?.totalCost)
            },
            sumCost () {
                const timeCost = this.execDetail?.model?.timeCost
                return convertMillSec(timeCost?.totalCost, true)
            },
            errorsTableColumns () {
                return [
                    // {
                    //     label: this.$t('details.pipelineErrorType'),
                    //     prop: 'errorTypeAlias',
                    //     width: 150
                    // },
                    {
                        label: this.$t('details.pipelineErrorPos'),
                        prop: 'taskName',
                        width: 200
                    },
                    {
                        label: this.$t('details.pipelineErrorCode'),
                        prop: 'errorCode',
                        width: 150
                    }
                ]
            },
            userName () {
                return this.$userInfo && this.$userInfo.username ? this.$userInfo.username : ''
            },
            isInstanceEditable () {
                return this.execDetail?.model?.instanceFromTemplate
            },
            curMatchRules () {
                return this.$route.path.indexOf('template') > 0
                    ? this.templateRuleList
                    : this.isInstanceEditable
                        ? this.templateRuleList.concat(this.ruleList)
                        : this.ruleList
            },
            statusLabel () {
                return this.execDetail?.status
                ? this.$t(`details.statusMap.${this.execDetail?.status}`)
                : ''
            },
            cancelUserId () {
                // 后端在系统取消且没有真实操作人时会落 System 占位，不展示成取消人
                const cancelUserId = this.execDetail?.cancelUserId
                return !cancelUserId || cancelUserId === SYSTEM_CANCEL_USER ? '--' : cancelUserId
            },
            executeCount () {
                return this.execDetail?.executeCount ?? 1
            },
            timeSteps () {
                return [
                    {
                        title: this.$t('details.triggerTime'),
                        description: convertTime(this.execDetail?.queueTime),
                        popup: {
                            ...this.timeDetailConf,
                            content: '.queue-time-detail-popup'
                        }
                    },
                    {
                        title: this.$t('details.startTime'),
                        description: convertTime(this.execDetail?.startTime),
                        popup: {
                            ...this.timeDetailConf,
                            content: '.time-detail-popup'
                        }
                    },
                    {
                        title: this.$t('details.endTime'),
                        description: convertTime(this.execDetail?.endTime),
                        popup: {
                            disabled: true
                        }
                    }
                ]
            },
            executeCounts () {
                const len = this.execDetail?.recordList?.length ?? 0
                return (
                this.execDetail?.recordList?.map((record, index) => ({
                    id: len - index,
                    name: `${len - index} / ${len}`,
                    user: record.startUser,
                    timeCost: convertMillSec(record.timeCost?.totalCost + record.timeCost?.queueCost, true)
                })) ?? []
                )
            },
            routerParams () {
                return this.$route.params
            },
            errorPopupHeight () {
                if (!this.showErrorPopup) {
                    return '0px'
                }
                if (!this.showErrors) {
                    return '42px'
                }
                return getComputedStyle(this.$refs.errorPopup)?.height ?? '42px'
            },
            templateId () {
                return this.execDetail?.templateInfo?.templateId
            },
            ruleIds () {
                return this.curMatchRules?.flatMap(item => item.ruleList.map(rule => rule.ruleHashId)) || []
            },
            curPipelineAllElements () {
                return this.getAllElements(this.execDetail?.model?.stages)
            }
        },
        watch: {
            isPropertyPanelVisible (val) {
                if (!val && this.showPanelType !== '') {
                this.afterAsideVisibleDone?.()
                this.afterAsideVisibleDone = null
                }
            },
            'execDetail.model': function (val) {
                if (val) {
                    this.curPipeline = val
                }
            },
            executeCount () {
                if (this.activeErrorAtom) {
                    this.locateError(this.activeErrorAtom, false)
                    this.activeErrorAtom = null
                }
                this.$nextTick(() => {
                    if (this.errorList?.length > 0) {
                        this.setAtomLocate(this.errorList[0])
                        this.setShowErrorPopup()
                    }
                })
            },
            curPipelineAllElements: {
                handler (val) {
                    if (val && !this.hasHandledRouteParams) {
                        this.hasHandledRouteParams = true
                        this.$nextTick(() => {
                            this.handleRouteParams()
                        })
                    }
                },
                immediate: true
            }
        },
        updated () {
            this.setScrollBarPostion()
        },
        created () {
            loadI18nMessages(this.$i18n)
            this.fetchAiAtomCodes()
        },
        mounted () {
            this.requestMatchTemplateRuleList({
                projectId: this.routerParams.projectId,
                templateId: this.templateId
            })
            this.requestInterceptAtom(this.routerParams)
            if (this.errorList?.length > 0) {
                this.setScrollBarPostion()
            }
            this.$nextTick(() => {
                const scrollEle = this.$refs.scrollBox?.scrollElement
                const viewportContent = this.$refs.scrollViewPort.querySelector('p')
                this.$refs.scrollViewPort.style.width = `${scrollEle?.offsetWidth}px`
                this.$refs.scrollViewPort.style.height = `${scrollEle?.offsetHeight}px`

                viewportContent.style.width = `${scrollEle?.scrollWidth}px`
                viewportContent.style.height = `${scrollEle?.scrollHeight}px`
                this.scrollElement = '.pipeline-model-scroll-viewport'
                this.initMiniMapScroll()
                this.expandAllMatrix()
            })
        },
        beforeDestroy () {
            this.togglePropertyPanel({
                isShow: false
            })
            if (this.activeErrorAtom?.taskId) {
                this.locateError(this.activeErrorAtom, false)
            }
            this.clearBuildEndHighlight()
            const rootCssVar = document.querySelector(':root')
            rootCssVar.style.setProperty('--track-bottom', 0)
            this.removeMiniMapScroll()
        },
        methods: {
            ...mapActions('atom', [
                'setHideSkipExecTask',
                'reviewExcuteAtom',
                'togglePropertyPanel',
                'toggleStageReviewPanel',
                'pausePlugin',
                'fetchAiAtomCodes'
            ]),
            ...mapActions('common', ['requestInterceptAtom', 'requestMatchTemplateRuleList']),
            ...mapActions('pipelines', ['requestRetryPipeline']),
            handleAtomAiDecision ({ atom, pendingInfo } = {}) {
                const step = pendingInfo || (atom?.id ? { taskId: atom.id } : null)
                if (step?.taskId) {
                    this.$emit('open-ai-decision', step)
                }
            },
            handleRouteParams () {
                const { reviewTaskId, reviewStageSeq } = this.$route.query

                if (reviewTaskId) {
                    const targetElement = this.curPipelineAllElements.find(element => element.id === reviewTaskId)
                    if (targetElement && targetElement.status === 'REVIEWING') {
                        this.reviewAtom(targetElement)
                    }
                } else if (reviewStageSeq) {
                    this.handleStageCheck({
                        type: 'checkIn',
                        stageIndex: Number(reviewStageSeq) - 1
                    })
                }
            },
            renderLabel (h, name) {
                const panel = this.panels.find((panel) => panel.name === name)
                return h('p', {}, [
                    h(
                        'span',
                        {
                            class: 'panel-name pointer',
                            on: {
                                click: this.setShowErrorPopup
                            }
                        },
                    panel?.label ?? name
                    ),
                    h(
                        'bk-tag',
                        {
                            props: {
                                theme: 'info',
                                radius: '4px'
                            }
                        },
                        this.errorList.length
                    )
                ])
            },
            initMiniMapScroll () {
                const scrollEle = this.$refs.scrollBox?.scrollElement
                const scrollViewPort = this.$refs.scrollViewPort
                if (scrollEle && scrollViewPort) {
                    scrollEle.addEventListener('scroll', this.handelHerizontalScroll)
                    scrollViewPort.addEventListener('scroll', this.handleMiniMapDrag)
                }
            },
            removeMiniMapScroll () {
                const scrollEle = this.$refs.scrollBox?.scrollElement
                const scrollViewPort = this.$refs.scrollViewPort
                if (scrollEle && scrollViewPort) {
                    scrollEle.removeEventListener('scroll', this.handelHerizontalScroll)
                    scrollViewPort.removeEventListener('scroll', this.handleMiniMapDrag)
                }
            },
            handelHerizontalScroll (e) {
                this.$refs.miniMap.scrollTo(e.target.scrollLeft, e.target.scrollTop)
            },
            handleMiniMapDrag () {
                const scrollEle = this.$refs.scrollBox?.scrollElement
                const scrollViewPort = this.$refs.scrollViewPort
                if (!scrollEle || !scrollViewPort) return
                scrollEle.scrollLeft = scrollViewPort.scrollLeft
                scrollEle.scrollTop = scrollViewPort.scrollTop
            },
            setScrollBarPostion () {
                const rootCssVar = document.querySelector(':root')
                rootCssVar.style.setProperty('--track-bottom', this.errorPopupHeight)
            },
            isActiveErrorAtom (atom) {
                return this.activeErrorAtom?.taskId === atom.taskId && this.activeErrorAtom?.containerId === atom.containerId
            },
            isSkip (status) {
                return ['SKIP'].includes(status)
            },
            showErrorMsgDetail (row) {
                this.errorRow = row
            },
            toggleAsidePropertyPanel (...args) {
                this.hideCompleteLog()
                this.togglePropertyPanel(...args)
            },
            hideCompleteLog () {
                this.showLog = false
            },
            showCompleteLog () {
                if (this.isPropertyPanelVisible) {
                    this.togglePropertyPanel({
                        isShow: false
                    })
                }
                this.showLog = true
            },
            toggleErrorPopup () {
                this.showErrors = !this.showErrors
            },
            setShowErrorPopup () {
                this.showErrors = true
            },

            handlePipelineClick (args) {
                this.toggleAsidePropertyPanel({
                    isShow: true,
                    editingElementPos: args
                })
            },
            handleStageCheck ({ type, stageIndex }) {
                this.toggleStageReviewPanel({
                    showStageReviewPanel: {
                        isShow: true,
                        type
                    },
                    editingElementPos: {
                        stageIndex
                    }
                })
            },
            async qualityCheck ({ elementId, action }) {
                try {
                    const data = {
                        ...this.routerParams,
                        buildId: this.routerParams.buildNo,
                        elementId,
                        action,
                        ruleIds: this.ruleIds
                    }
                    const res = await this.reviewExcuteAtom(data)
                    if (res) {
                        this.$showTips({
                            message: this.$t('editPage.operateSuc'),
                            theme: 'success'
                        })
                    }
                } catch (err) {
                    this.$showTips({
                        message: err.message || err,
                        theme: 'error'
                    })
                }
            },
            handleRetry ({ taskId, skip = false }) {
                this.failedContainer = true
                this.showRetryStageDialog = true
                this.retryTaskId = taskId
                this.skipTask = skip
            },
            async reviewAtom (atom) {
                const fullAtom = this.curPipelineAllElements.find(element => element.id === atom?.id) || atom
                if (!resolveReviewUsers(fullAtom).includes(this.userName)) {
                    this.$showTips({ theme: 'error', message: this.$t('noAuthToCheck') })
                    return
                }
                // 人工审核
                this.currentAtom = fullAtom
                this.toggleCheckDialog(true)
            },
            toggleCheckDialog (isShow = false) {
                this.isShowCheckDialog = isShow
                if (!isShow) {
                    this.currentAtom = {}
                }
            },
            async handleContinue ({ taskId, skip = false }) {
                this.retryTaskId = taskId
                this.skipTask = skip
                await this.retryPipeline()
            },
            async handleExec (
                {
                    stageIndex,
                    containerIndex,
                    containerGroupIndex,
                    isContinue,
                    elementIndex,
                    showPanelType,
                    stageId,
                    containerId,
                    taskId,
                    atom
                },
                done
            ) {
                if (!isContinue) {
                    this.$bkInfo({
                        title: this.$t('isTaskTermination'),
                        confirmFn: async () => {
                            const postData = {
                                projectId: this.routerParams.projectId,
                                pipelineId: this.routerParams.pipelineId,
                                buildId: this.routerParams.buildNo,
                                stageId,
                                containerId,
                                taskId,
                                isContinue,
                                element: atom
                            }

                            try {
                                await this.pausePlugin(postData)
                                if (!this._isBeingDestroyed && !this._isDestroyed
                                    && this.routerParams.projectId === postData.projectId
                                    && this.routerParams.pipelineId === postData.pipelineId
                                    && this.routerParams.buildNo === postData.buildId) this.$emit('refresh-detail')
                            } catch (err) {
                                this.$showTips({
                                    message: err.message || err,
                                    theme: 'error'
                                })
                                done()
                            }
                        },
                        cancelFn: () => {
                            done()
                        }
                    })
                } else {
                    this.toggleAsidePropertyPanel({
                        isShow: true,
                        showPanelType,
                        editingElementPos: {
                            stageIndex,
                            containerIndex,
                            containerGroupIndex,
                            elementIndex
                        }
                    })
                    this.afterAsideVisibleDone = done
                }
            },
            async retryPipeline (isStageRetry) {
                let message, theme
                this.showRetryStageDialog = false
                const { projectId, pipelineId, buildNo } = this.routerParams
                try {
                    // 请求执行构建
                    const res = await this.requestRetryPipeline({
                        projectId,
                        pipelineId,
                        buildId: buildNo,
                        taskId: this.retryTaskId,
                        skip: this.skipTask,
                        ...(isStageRetry ? { failedContainer: this.failedContainer } : {})
                    })
                    if (res.id) {
                        message = this.$t(this.skipTask ? 'skipSuc' : 'subpage.retrySuc')
                        theme = 'success'
                        if (!this._isBeingDestroyed && !this._isDestroyed
                            && this.routerParams.projectId === projectId
                            && this.routerParams.pipelineId === pipelineId
                            && this.routerParams.buildNo === buildNo) {
                            if (res.executeCount && Number(res.executeCount) !== Number(this.$route.params.executeCount)) {
                                await this.handleExecuteCountChange(res.executeCount)
                            } else {
                                this.$emit('refresh-detail')
                            }
                        }
                    } else {
                        message
                            = res?.message ?? this.$t(this.skipTask ? 'skipFail' : 'subpage.retryFail')
                        theme = 'error'
                    }
                } catch (err) {
                    this.handleError(err, {
                        projectId: this.routerParams.projectId,
                        resourceCode: this.routerParams.pipelineId,
                        action: this.$permissionResourceAction.EXECUTE
                    })
                } finally {
                    message
                        && this.$showTips({
                            message,
                            theme
                        })
                    this.retryTaskId = ''
                    this.skipTask = false
                }
            },
            locate (row, isLocate = true) {
                try {
                    const { stageId, containerId, taskId, matrixFlag } = row
                    let containerGroupIndex, containerIndex, matrixId
                    const stageIndex = this.curPipeline.stages.findIndex(
                        (stage) => stage.id === stageId
                    )
                    const stage = this.curPipeline.stages[stageIndex]
                    let container
                    if (matrixFlag) {
                        const numContainerId = parseInt(containerId, 10)
                        matrixId = Math.floor(numContainerId / 1000).toString()
                        containerIndex = stage.containers.findIndex((item) => item.id === matrixId)
                        containerGroupIndex = stage.containers[
                        containerIndex
                    ]?.groupContainers?.findIndex?.((item) => item.id === containerId)
                        container
                            = stage.containers[containerIndex].groupContainers[containerGroupIndex]
                    } else {
                        container = stage.containers.find((item, index) => {
                            if (item.id === containerId) {
                                containerIndex = index
                                return true
                            }
                            return false
                        })
                    }

                    const elementIndex = container.elements.findIndex(
                        (element) => element.id === taskId
                    )
                    return {
                        matrixId,
                        stageIndex: stageIndex > -1 ? stageIndex : undefined,
                        containerIndex: containerIndex > -1 ? containerIndex : undefined,
                        containerGroupIndex: containerGroupIndex > -1 ? containerGroupIndex : undefined,
                        elementIndex: elementIndex > -1 ? elementIndex : undefined
                    }
                } catch (e) {
                    console.log(e)
                    return {}
                }
            },
            async locateError (row, isLocate = true, showLog = false) {
                try {
                    const {
                        stageIndex,
                        containerIndex,
                        containerGroupIndex,
                        matrixId,
                        elementIndex
                    } = this.locate(row)
                    const { stageId, containerId, matrixFlag } = row
                    let container = this.curPipeline.stages[stageIndex].containers[containerIndex]
                    if (matrixFlag) {
                        container = container.groupContainers[containerGroupIndex]
                        if (isLocate) {
                            await this.$refs.bkPipeline.expandMatrix(stageId, matrixId, containerId)
                        }
                    }
                    const element = container.elements[elementIndex]
                    if (element) {
                        if (element.additionalOptions?.elementPostInfo) {
                            // isPostActionAtom
                            await this.$refs.bkPipeline.expandPostAction(stageId, matrixId, containerId)
                        }
                        this.$set(element, 'locateActive', isLocate)
                    } else {
                        this.$set(container, 'locateActive', isLocate)
                    }
                    if (this.isPropertyPanelVisible || (showLog && isLocate)) {
                        this.toggleAsidePropertyPanel({
                            isShow: true,
                            editingElementPos: {
                                stageIndex,
                                containerIndex,
                                containerGroupIndex,
                                elementIndex
                            }
                        })
                    }
                } catch (error) {
                    console.error(error)
                }
            },
            clearBuildEndHighlight () {
                if (this.buildEndHighlightTimer) {
                    clearTimeout(this.buildEndHighlightTimer)
                    this.buildEndHighlightTimer = null
                }
                if (this.activeHighlightTarget) {
                    this.$set(this.activeHighlightTarget, 'locateHighlightActive', false)
                    this.activeHighlightTarget = null
                }
            },
            resolveBuildEndHighlightTarget ({ editingElementPos, position = {} }) {
                const { stageIndex, containerIndex, containerGroupIndex, elementIndex } = editingElementPos || {}
                if (stageIndex === undefined || containerIndex === undefined) {
                    return null
                }
                const stage = this.curPipeline?.stages?.[stageIndex]
                if (!stage) return null

                const matrixContainer = stage.containers[containerIndex]
                if (!matrixContainer) return null

                const isMatrixGroup = typeof containerGroupIndex !== 'undefined'
                const container = isMatrixGroup
                    ? matrixContainer.groupContainers?.[containerGroupIndex]
                    : matrixContainer
                if (!container) return null

                const element = elementIndex !== undefined && elementIndex > -1
                    ? container.elements?.[elementIndex]
                    : undefined

                return {
                    stage,
                    matrixContainer,
                    container,
                    element,
                    isMatrixGroup,
                    stageId: position.stageId || stage.id,
                    containerId: position.containerId || container.id
                }
            },
            async ensureBuildEndHighlightExpanded ({ stageId, matrixContainer, container, element, isMatrixGroup }) {
                const bkPipeline = this.$refs.bkPipeline
                if (!bkPipeline) return

                const containerId = container.id
                const matrixId = isMatrixGroup ? matrixContainer.id : undefined

                if (isMatrixGroup) {
                    await bkPipeline.expandMatrix?.(stageId, matrixId, containerId)
                } else if (element) {
                    await bkPipeline.expandJob?.(stageId, containerId, true)
                }

                if (element?.additionalOptions?.elementPostInfo) {
                    await bkPipeline.expandPostAction?.(stageId, matrixId, containerId)
                }
            },
            async setBuildEndHighlight ({ editingElementPos, position = {} } = {}) {
                try {
                    this.clearBuildEndHighlight()
                    const target = this.resolveBuildEndHighlightTarget({ editingElementPos, position })
                    if (!target) return

                    const {
                        matrixContainer,
                        container,
                        element,
                        isMatrixGroup,
                        stageId
                    } = target

                    await this.ensureBuildEndHighlightExpanded({
                        stageId,
                        matrixContainer,
                        container,
                        element,
                        isMatrixGroup
                    })

                    const highlightTarget = element || container
                    this.$set(highlightTarget, 'locateHighlightActive', true)
                    this.activeHighlightTarget = highlightTarget

                    this.$nextTick(() => {
                        this.$refs.bkPipeline?.refreshLocateCloth?.()
                    })

                    this.buildEndHighlightTimer = setTimeout(() => {
                        this.clearBuildEndHighlight()
                    }, 2250)
                } catch (error) {
                    console.error(error)
                }
            },
            setAtomLocate (row, showLog = false) {
                if (this.isActiveErrorAtom(row) && !showLog) return
                if (this.activeErrorAtom) {
                    this.locateError(this.activeErrorAtom, false, showLog)
                }

                this.locateError(row, true, showLog)
                this.activeErrorAtom = row
            },
            handleExecuteCountChange (executeCount) {
                const hasQueryExecuteCount = this.$route.query?.executeCount !== undefined
                if (!hasQueryExecuteCount && Number(executeCount) === Number(this.$route.params.executeCount)) return
                const nextQuery = { ...this.$route.query }
                delete nextQuery.executeCount
                return this.$router.push({
                    ...this.$route,
                    params: {
                        ...this.$route.params,
                        type: this.$route.params.type ?? 'executeDetail',
                        executeCount
                    },
                    query: nextQuery
                })
            },
            debugDocker ({ container }) {
                const vmSeqId = container.id
                const { projectId, pipelineId, buildNo: buildId } = this.$route.params
                const buildResourceType = container.dispatchType?.buildType
                const buildIdStr = buildId ? `&buildId=${buildId}` : ''
                const tab = window.open('about:blank')
                const url = `${WEB_URL_PREFIX}/pipeline/${projectId}/dockerConsole/?pipelineId=${pipelineId}&dispatchType=${buildResourceType}&vmSeqId=${vmSeqId}${buildIdStr}`
                tab.location = url
            },
            handleSubPipelineAccess ({ atom }) {
                const url = getSubPipelineAccessUrl(atom)
                if (!url) return

                const tab = window.open('about:blank')
                if (tab) {
                    tab.location = url
                }
            },
            expandAllMatrix () {
                try {
                    for (let i = 0; i < this.execDetail.model.stages.length; i++) {
                        const stage = this.execDetail.model.stages[i]
                        for (let j = 0; j < stage.containers.length; j++) {
                            const matrix = stage.containers[j]
                            if (matrix.matrixGroupFlag) {
                                for (let k = 0; k < matrix.groupContainers.length; k++) {
                                    const container = matrix.groupContainers[k]
                                    this.$refs.bkPipeline.expandMatrix(stage.id, matrix.id, container.id, this.isExpandAllMatrix)
                                }
                            } else {
                                this.$refs.bkPipeline.expandJob(stage.id, matrix.id, this.isExpandAllMatrix)
                            }
                        }
                    }
                } catch (error) {
                    console.log('expaned error', error)
                }
            }
        }
    }
</script>

<style lang="scss">
@import "@/scss/conf";
@import "@/scss/mixins/ellipsis";
:root {
  --track-bottom: 0;
}
.exec-pipeline-wrapper {
  height: 100%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.constant-width-num {
  font-family: "Microsoft Yahei";
}
.pipeline-exec-summary {
  display: flex;
  align-items: center;
  padding: 16px 24px;
  font-size: 12px;
  .pipeline-exec-count {
    display: flex;
    align-items: center;
    flex-shrink: 0;
    font-size: 12px;
    font-weight: bold;
    .pipeline-exec-count-select {
      width: 88px;
      flex-shrink: 0;
      margin: 0 8px;
    }
    .exec-status-label {
      display: grid;
      align-items: center;
      grid-auto-flow: column;
      grid-gap: 6px;
      margin-right: 8px;
    }
  }
  .pipeline-exec-timeline {
    width: 666px;
    display: grid;
    grid-template-columns: repeat(3, 1fr);
    top: 11px;
    margin-left: 108px;
    &-item {
      position: relative;
      padding-left: 20px;
      font-size: 12px;

      > span {
        position: relative;
        background: white;
        padding: 0 4px 0 0;
        z-index: 2;
        color: #979ba5;
        display: inline-block;
        margin-bottom: 8px;
      }
      &:before {
        position: absolute;
        content: "";
        left: 0;
        top: 2px;
        width: 9px;
        height: 9px;
        border-radius: 50%;
        background: white;
        border: 2px solid #d8d8d8;
      }
      &:not(:last-child) {
        .title-item {
          display: flex;
          .time-step-divider {
            flex: 1;
            height: 16px;
            cursor: pointer;
            &:hover {
              p {
                background: $primaryColor;
              }
            }
            p {
              position: relative;
              top: 8px;
              left: 4px;
              width: 96%;
              height: 1px;
              background: #d8d8d8;
            }
          }
        }
      }
    }
  }
}
.pipeline-exec-content {
  flex: 1;
  position: relative;
  background: #fafbfd;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  .pipeline-style-setting-header {
    display: flex;
    align-items: center;
    font-size: 12px;
    padding: 16px 24px;
    flex-shrink: 0;
    .hide-skip-pipeline-task {
      padding: 0 16px 0 0;
      position: relative;
      &:after {
        content: "";
        position: absolute;
        width: 1px;
        height: 16px;
        right: 7px;
        top: 1px;
        background: #dcdee5;
      }
    }
  }
  .exec-pipeline-scroll-box {
    flex: 1;
    min-height: 0;
    .simplebar-wrapper,
    .simplebar-content-wrapper {
      height: 100%;
    }
    .exec-pipeline-ui-wrapper {
      padding: 0 24px 42px 24px;
      height: 100%;
    }
  }
  .exec-errors-popup {
    position: fixed;
    bottom: 0;
    left: 24px;
    right: 34px;
    overflow: hidden;
    will-change: auto;
    max-height: 30vh;
    transition: all 0.5s ease;
    transform: translateY(calc(100% - 42px));
    box-shadow: 0 -2px 20px 0 rgba(0, 0, 0, 0.15);
    background: white;
    z-index: 6;
    .pipeline-exec-error-tab {
      display: flex;
      flex-direction: column;
      height: 100%;
      .bk-tab-section {
        padding: 0;
        position: static;
      }
    }
    .error-popup-table {
      max-height: calc(30vh - 42px);
      display: flex;
      flex-direction: column;
      .bk-table-header-wrapper {
        flex-shrink: 0;
      }
      .bk-table-body-wrapper {
        overflow-y: auto;
      }
    }
    .toggle-error-popup-icon {
      display: flex;
      align-items: center;
      transform-origin: center;
      font-size: 30px;
      width: 30px;
    }

    &.visible {
      transform: translateY(0);
      .toggle-error-popup-icon {
        transition: transform 0.6s ease;
        transform: rotate(180deg);
      }
    }
    .drag-dot {
      position: absolute;
      left: 50%;
      top: 0;
      z-index: 2;
    }
    .pipeline-error-guide-link {
      margin-right: 24px;
      .fix-error-jump {
        display: flex;
        align-items: center;
        color: $primaryColor;
        font-size: 12px;

        .fix-error-jump-icon {
          padding: 0 4px;
        }
      }
    }

    .exec-error-type-cell {
      color: $primaryColor;
      display: grid;
      align-items: center;
      grid-auto-flow: column;
      grid-template-columns: repeat(2, 1fr);
      .exec-error-locate-icon {
        display: flex;
      }
    }
    .build-error-cell {
      display: flex;
      align-items: center;
      width: 100%;
      &:hover .build-error-actions,
      &:active .build-error-actions,
      &:focus-within .build-error-actions,
      &.is-active .build-error-actions {
        opacity: 1;
      }
      .build-error-actions {
        display: inline-flex;
        align-items: center;
        flex-shrink: 0;
        opacity: 0;
        transition: opacity 0.12s ease;
      }
      .build-error-see-more {
        flex-shrink: 0;
        margin-left: 10px;
      }
      .build-error-info {
        @include ellipsis();
        flex: 1;
      }
    }
  }
}
.time-detail-popup,
.queue-time-detail-popup {
  font-size: 12px;
  width: 160px;
  .pipeline-time-detail-sum {
    display: flex;
    > span {
      color: #63656e;
      text-align: left;
      font-weight: 600;
    }

    > span:first-child {
      color: #979ba5;
      font-weight: normal;
      width: 60px;
      flex-shrink: 0;
    }
  }
  &.time-detail-popup .pipeline-time-detail-sum {
    border-bottom: 1px solid #dcdee5;
    padding: 0 0 6px 0;
    margin-bottom: 6px;
  }
  .pipeline-time-detail-sum-list {
    > li {
      display: flex;
      margin-bottom: 8px;
      > span {
        color: #63656e;
        text-align: left;
      }
      > span:first-child {
        color: #979ba5;
        width: 60px;
        flex-shrink: 0;
      }
      &:last-child {
        margin-bottom: 0;
      }
    }
  }
}
.exec-count-select-option {
  display: flex;
  align-items: center;
  justify-content: space-between;
  .exec-count-select-option-user {
    color: #979ba5;
  }
}
.pipeline-scrollbar-track {
  left: 24px;
  right: 34px;
  position: fixed;
  bottom: var(--track-bottom);
  height: 10px;
  transition: all 0.3s;
  .simplebar-scrollbar {
    height: 12px;
    &:before {
      background: #a5a5a5;
    }
  }
}
.exec-pipeline-mini-map {
  bottom: 56px;
}
.pipeline-model-scroll-viewport {
  left: 0;
  top: 0;
  width: 100%;
  height: 100%;
  overflow: hidden;
  position: absolute;
  z-index: -2;
}
</style>
