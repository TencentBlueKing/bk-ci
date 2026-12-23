<template>
    <span class="version-diff-entry-wrapper">
        <bk-button
            v-if="type === 'button'"
            :text="text"
            :outline="outline"
            :theme="theme"
            :loading="loading"
            :disabled="disabled"
            :size="size"
            @click="initDiff"
        >
            <slot>
                {{ isTemplate ? $t('template.diff') : $t('diff') }}
            </slot>
        </bk-button>
        <span
            v-else
            class="diff-icon-button"
            @click="initDiff"
        >
            <logo
                class="diff-icon"
                name="diff"
                size="14"
            />
            {{ $t('preview.viewDiff') }}
        </span>
        <bk-dialog
            render-directive="if"
            v-model="showVersionDiffDialog"
            header-position="left"
            :draggable="false"
            ext-cls="diff-version-dialog"
            width="90%"
        >
            <template #header>
                <span>{{ isTemplate ? $t('template.diff') : $t('diff') }}</span>
                <span
                    v-if="instanceCompareWithTemplate"
                    class="compare-with-template-tips"
                >
                    <i class="bk-icon icon-info-circle"></i>
                    {{ $t('template.instanceCompareWithTemplate') }}
                </span>
            </template>
            <div
                class="diff-version-dialog-content"
                v-bkloading="{ isLoading: isLoadYaml, color: '#1d1d1d' }"
            >
                <header
                    class="diff-version-header"
                    v-if="showButton"
                >
                    <div class="base-version-left-part">
                        <p
                            v-if="instanceCompareWithTemplate"
                            class="base-version-selector-left-part"
                        >
                            {{ $t('template.instance') }}
                            {{ instanceName || '--' }}
                            <span class="from-template-version-span">
                                ｜
                                {{ $t('template.fromTemplateVersion', [templateVersionName || '--']) }}
                            </span>
                            <bk-tag
                                theme="info"
                                type="stroke"
                            >
                                {{ $t('template.parsedYaml') }}
                            </bk-tag>
                        </p>
                        <VersionSelector
                            v-else
                            ext-cls="dark-theme-select-trigger"
                            ext-popover-cls="dark-theme-select-menu"
                            :editable="canSwitchVersion"
                            :show-draft-tag="!canSwitchVersion"
                            :show-extension="false"
                            :draft-version="(diffMode && currentEditingData) ? draftVersion : undefined"
                            :need-draft-list="!!draftVersion"
                            :auto-update-pipeline-info="false"
                            v-model="activeVersion"
                            @change="diffActiveVersion"
                            v-bind="baseVersionSelectorConf"
                        />
                        <DiffJumpBar
                            :state="diffNavState"
                            @prev="goPrevDiff"
                            @next="goNextDiff"
                        />
                    </div>
                    <p class="latest-version-selector-right-part">
                        <span v-if="instanceCompareWithTemplate">{{ $t('template.template') }}</span>
                        <VersionSelector
                            ext-cls="dark-theme-select-trigger"
                            ext-popover-cls="dark-theme-select-menu"
                            :editable="canSwitchVersion"
                            :show-draft-tag="!canSwitchVersion"
                            :show-extension="false"
                            :draft-version="draftVersion"
                            :auto-update-pipeline-info="false"
                            v-model="currentVersion"
                            @change="diffCurrentVersion"
                            v-bind="versionSelectorConf"
                        />
                    </p>
                    <bk-checkbox
                        v-if="instanceCompareWithTemplate"
                        class="use-template-settings-checkbox"
                        v-model="useTemplateSettings"
                        v-bk-tooltips="$t('template.withSettingCompareTips')"
                        @change="initDiff"
                    >{{ $t('template.useTemplateSettings') }}
                    </bk-checkbox>
                </header>
                <header
                    v-else
                    class="diff-version-header diff-version-header-standalone"
                >
                    <DiffJumpBar
                        :state="diffNavState"
                        @prev="goPrevDiff"
                        @next="goNextDiff"
                    />
                </header>
                <div class="pipeline-yaml-diff-wrapper">
                    <yaml-diff
                        ref="yamlDiff"
                        :old-yaml="activeYaml"
                        height="100%"
                        read-only
                        :new-yaml="currentYaml"
                        @diff-change="handleDiffChange"
                    />
                </div>
            </div>

            <footer slot="footer">
                <bk-button
                    @click="showVersionDiffDialog = false"
                >
                    {{ $t('close') }}
                </bk-button>
            </footer>
        </bk-dialog>
    </span>
</template>

<script>
    import VersionSelector from '@/components/PipelineDetailTabs/VersionSelector'
    import YamlDiff from '@/components/YamlDiff'
    import Logo from '@/components/Logo'
    import DiffJumpBar from '@/components/PipelineDetailTabs/DiffJumpBar'
    import { mapActions, mapGetters } from 'vuex'
    import { DRAFT_STATUS } from '@/utils/pipelineConst'
    import dayjs from 'dayjs'
    export default {
        components: {
            YamlDiff,
            VersionSelector,
            Logo,
            DiffJumpBar
        },
        props: {
            text: {
                type: Boolean,
                default: true
            },
            outline: Boolean,
            theme: {
                type: String,
                default: 'primary'
            },
            size: {
                type: String,
                default: 'normal'
            },
            // 左侧最新版本
            version: {
                type: Number,
            },
            // 右侧版本
            latestVersion: {
                type: Number,
            },
            // 草稿版本
            draftVersion: {
                type: Number,
            },
            canSwitchVersion: {
                type: Boolean,
                default: true
            },
            showButton: {
                type: Boolean,
                default: true
            },
            disabled: {
                type: Boolean,
                default: false
            },
            loading: {
                type: Boolean,
                default: false
            },
            type: {
                // button, icon 用于展示按钮形态
                type: String,
                default: 'button'
            },
            pipelineId: String,
            templateId: String,
            archiveFlag: Boolean,
            instanceCompareWithTemplate: {
                type: Boolean,
                default: false
            },
            // 当前正在编辑的数据（用于对比）
            currentEditingData: {
                type: Object,
                default: null
            },
            // 差异对比模式：CONFLICT（冲突）或 PUBLISHED（已发布）
            diffMode: {
                type: String,
                default: null,
                validator: (value) => !value || [DRAFT_STATUS.CONFLICT, DRAFT_STATUS.PUBLISHED].includes(value)
            }
        },
        data () {
            return {
                isLoadYaml: false,
                showVersionDiffDialog: false,
                activeVersion: '',
                currentVersion: '',
                activeYaml: '',
                currentYaml: '',
                pipelineVersionList: [],
                useTemplateSettings: false,
                templateVersionName: '',
                instanceName: '',
                // 差异块跳转状态：count 差异块总数，currentIndex 当前所在差异块（0 表示在第一处之上）
                diffNavState: {
                    count: 0,
                    currentIndex: 0,
                    hasPrev: false,
                    hasNext: false
                },
                // initDiff/版本切换请求代际：快速连续切换时丢弃过期响应，防止旧结果覆盖新选择
                initDiffRequestId: 0
            }
        },
        computed: {
            // isTemplate代表是一个模板，而不是说是模板实例
            ...mapGetters('atom', ['isTemplate']),
            
            uniqueId () {
                const { pipelineId, templateId } = this.$route.params
                if (this.isTemplate || !!this.templateId) {
                    return this.templateId || templateId
                }
                return this.pipelineId || pipelineId
            },
            versionSelectorConf () {
                return {
                    isTemplate: (this.isTemplate || !!this.templateId),
                    uniqueId: this.uniqueId
                }
            },
            baseVersionSelectorConf () {
                return this.instanceCompareWithTemplate ? {
                    isTemplate: false,
                    uniqueId: this.pipelineId
                } : this.versionSelectorConf
            }
        },

        methods: {
            ...mapActions('atom', [
                'fetchPipelineByVersion',
                'fetchTemplateByVersion',
                'canSwitchToYaml',
                'compareYamlWithTemplate'
            ]),
            ...mapActions('templates', ['requestVersionCompare']),
            handleYamlChange (newVal, oldVal) {
                if (newVal && newVal !== oldVal && this.showVersionDiffDialog) {
                    this.$nextTick(() => {
                        this.initDiff()
                    })
                }
            },
            handleDiffChange (state) {
                this.diffNavState = state
            },
            goPrevDiff () {
                this.$refs.yamlDiff?.goPrev()
            },
            goNextDiff () {
                this.$refs.yamlDiff?.goNext()
            },
            formatDate (data) {
                return dayjs(data).format('YYYY-MM-DD HH:mm:ss')
            },
            async fetchPipelineYaml (version, draftVersion) {
                try {
                    const isTemplate = this.isTemplate || !!this.templateId
                    const fn = isTemplate ? this.fetchTemplateByVersion : this.fetchPipelineByVersion
                    const res = await fn({
                        ...this.$route.params,
                        ...(isTemplate ? {templateId: this.uniqueId} : {}),
                        version,
                        ...(draftVersion ? {draftVersion} : {}),
                        archiveFlag: this.archiveFlag,
                        source: 'COMPARE'
                    })
                    if (res?.yamlSupported) {
                        return res.yamlPreview.yaml
                    }
                    throw new Error(res?.yamlInvalidMsg)
                } catch (error) {
                    this.$bkMessage({
                        theme: 'error',
                        message: error.message,
                        zIndex: 3000
                    })
                    return ''
                }
            },
            // 获取当前正在编辑的内容的 YAML
            async fetchCurrentEditingYaml () {
                try {
                    if (!this.currentEditingData) {
                        return
                    }
                    
                    // 调用 canSwitchToYaml 接口将当前编辑中的 modelAndSetting 转换为 YAML
                    const res = await this.canSwitchToYaml({
                        projectId: this.$route.params.projectId,
                        pipelineId: this.uniqueId,
                        actionType: 'FULL_MODEL2YAML',
                        modelAndSetting: this.currentEditingData
                    })
                    
                    if (res?.newYaml) {
                        return res.newYaml
                    }
                    
                } catch (error) {
                    this.$bkMessage({
                        theme: 'error',
                        message: error.message
                    })
                    return
                }
            },
            async initDiff (version) {
                const requestId = ++this.initDiffRequestId
                this.activeVersion = this.version
                // 实例对比模板：右侧模板版本以当前选择为准（重选版本/勾选「使用模板设置」后不回退到最新版），
                // 仅首次打开（currentVersion 尚未设置）回退到 latestVersion；其余场景保持既有行为（草稿或最新版）
                const selectedVersion = ['string', 'number'].includes(typeof version)
                    ? version
                    : (this.currentVersion !== '' && this.currentVersion != null && !String(this.currentVersion).startsWith('draft-')
                        ? this.currentVersion
                        : this.latestVersion)
                this.currentVersion = this.instanceCompareWithTemplate
                    ? selectedVersion
                    : (this.draftVersion ? `draft-${this.draftVersion}` : this.latestVersion)
                this.showVersionDiffDialog = true
                this.isLoadYaml = true
                // 处理特殊的差异对比模式（CONFLICT 或 PUBLISHED）
                if (this.diffMode && this.currentEditingData) {
                    // CONFLICT冲突状态：对比最后保存的草稿 vs 当前编辑内容
                    // PUBLISHED已发布状态：对比最新发布版本 vs 当前编辑内容
                    const draftVersion = this.diffMode === DRAFT_STATUS.CONFLICT ? (this.draftVersion || undefined) : undefined
                    const [activeYaml, currentYaml] = await Promise.all([
                        this.fetchPipelineYaml(this.version, draftVersion),
                        this.fetchCurrentEditingYaml()
                    ])
                    if (requestId !== this.initDiffRequestId) return
                    this.activeYaml = activeYaml
                    this.currentYaml = currentYaml
                    this.isLoadYaml = false
                    return
                }

                if (this.instanceCompareWithTemplate) {
                    try {
                        const { templateVersionName, instanceName, baseVersionYaml, comparedVersionYaml } = await this.compareYamlWithTemplate({
                            projectId: this.$route.params.projectId,
                            templateId: this.$route.params.templateId,
                            pipelineId: this.pipelineId,
                            templateVersion: selectedVersion,
                            pipelineVersion: this.activeVersion,
                            useTemplateSettings: this.useTemplateSettings
                        })
                        if (requestId !== this.initDiffRequestId) return
                        this.activeYaml = baseVersionYaml
                        this.currentYaml = comparedVersionYaml
                        this.instanceName = instanceName
                        this.templateVersionName = templateVersionName
                    } catch (error) {
                        if (requestId !== this.initDiffRequestId) return
                        this.$bkMessage({
                            theme: 'error',
                            message: error.message,
                            zIndex: 3000
                        })
                    }
                } else {
                    try {
                        const [activeYaml, currentYaml] = await Promise.all([
                            this.fetchPipelineYaml(this.activeVersion),
                            this.fetchPipelineYaml(this.latestVersion, this.draftVersion || undefined)
                        ])
                        if (requestId !== this.initDiffRequestId) return
                        this.activeYaml = activeYaml
                        this.currentYaml = currentYaml
                    } catch (error) {
                        if (requestId !== this.initDiffRequestId) return
                        this.$bkMessage({
                            theme: 'error',
                            message: error.message,
                            zIndex: 3000
                        })
                    }
                }
                if (requestId === this.initDiffRequestId) {
                    this.isLoadYaml = false
                }
            },
            async diffActiveVersion (versionId, versionData) {
                // versionId 是唯一标识（草稿时为 "draft-1"，发布时为版本号）
                if (versionId !== this.activeVersion) {
                    const requestId = ++this.initDiffRequestId
                    this.activeVersion = versionId
                    this.isLoadYaml = true
                    // 如果是草稿，传递 initialVersion 和 draftVersion；否则只传 versionId
                    const version = versionData.isDraftVersion ? versionData.initialVersion : versionId
                    const draftVersion = versionData.isDraftVersion ? (versionData.draftVersion || undefined) : undefined
                    const activeYaml = await this.fetchPipelineYaml(version, draftVersion)
                    if (requestId !== this.initDiffRequestId) return
                    this.activeYaml = activeYaml
                    this.isLoadYaml = false
                }
            },
            async diffCurrentVersion (versionId, versionData) {
                if (versionId === this.currentVersion) return
                if (this.instanceCompareWithTemplate) {
                    this.initDiff(versionId)
                } else {
                    const requestId = ++this.initDiffRequestId
                    this.currentVersion = versionId
                    this.isLoadYaml = true
                    // 草稿传 initialVersion + draftVersion；非草稿只传 versionId（同 diffActiveVersion）
                    const version = versionData.isDraftVersion ? versionData.initialVersion : versionId
                    const draftVersion = versionData.isDraftVersion ? (versionData.draftVersion || undefined) : undefined
                    const currentYaml = await this.fetchPipelineYaml(version, draftVersion)
                    if (requestId !== this.initDiffRequestId) return
                    this.currentYaml = currentYaml
                    this.isLoadYaml = false
                }
            }
        }
    }
</script>

<style lang="scss">
    @import "@/scss/select-dark-theme.scss";
    .version-diff-entry-wrapper {
        .bk-button-text.bk-button-small {
            padding: 0;
        }
    }
    .use-template-settings-checkbox {
        position: absolute;
        right: 10px;
        .bk-checkbox-text {
            text-decoration: underline;
            text-decoration-style: dashed;
            text-underline-offset: 5px;
        }
    }
    .diff-version-dialog.bk-dialog-wrapper {
        transition: none;
        .bk-dialog {
            transition: all .3s;
            margin: 0 auto;
            top: 10%;
            .compare-with-template-tips {
                margin-left: 20px;
                font-size: 12px;
                color: #999;
            }
            .bk-dialog-content {
                height: 80vh;
                .bk-dialog-body {
                    height: calc(100% - 100px);
                    .base-version-selector-left-part {
                        color: #E6E6E6;
                        .from-template-version-span {
                            font-weight: normal;
                            color: #999;
                        }
                    }
                    .latest-version-selector-right-part {
                        display: flex;
                        gap: 8px;
                        align-items: center;
                    }
                    .diff-version-dialog-content {
                        display: flex;
                        flex-direction: column;
                        height: 100%;
                        .diff-version-header {
                            flex-shrink: 0;
                            height: 40px;
                            background: #1d1d1d;
                            display: grid;
                            grid-auto-flow: column;
                            grid-template-columns: 1fr 1fr;
                            align-items: center;
                            padding: 0 24px;
                            color: #C4C6CC;
                            .base-version-left-part {
                                display: flex;
                                align-items: center;
                                gap: 8px;
                                min-width: 0;
                            }
                        }
                        .diff-version-header-standalone {
                            grid-template-columns: auto;
                        }

                        .pipeline-yaml-diff-wrapper {
                            flex: 1;
                            overflow: hidden;
                        }
                    }
                }
            }
        }
    }
    .draft-editing {
        padding: 2px 4px;
        margin-left: 6px;
        line-height: 21px;
        background: #1F472E;
        border: 1px solid #27633D;
        font-size: 10px;
        color: #3FC362;
        border-radius: 2px;
    }
    .diff-icon-button {
        display: flex;
        align-items: center;
        cursor: pointer;
        color: #3A84FF;
        .diff-icon {
            color: #3A84FF;
            margin-right: 2px;
        }
    }
</style>
