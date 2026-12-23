<template>
    <div
        :style="{ height }"
        ref="diffBox"
        class="pipeline-yaml-diff"
        v-bkloading="{ isLoading, color: '#1d1d1d' }"
    >
    </div>
</template>

<script>
    import MonacoEditor from '@/utils/monacoEditor'
    // 差异块跳转状态：currentIndex 0 表示位于第一处之上，1~N 表示处于第 n 处
    const DEFAULT_DIFF_STATE = {
        count: 0,
        currentIndex: 0,
        hasPrev: false,
        hasNext: false
    }
    export default {
        props: {
            height: {
                type: String,
                default: '666px'
            },
            oldYaml: {
                type: String,
                default: ''
            },
            newYaml: {
                type: String,
                default: ''
            },
            readOnly: {
                type: Boolean,
            },
        },
        data () {
            return {
                isLoading: false,
                diffBlocks: [],
                // 跳转后计数固定为跳转目标，用户滚动后才按视口重算
                stickyIndex: null,
                // 跳转后忽略滚动事件的截止时间
                suppressRecalcUntil: 0,
                pendingDiff: false
            }
        },
        watch: {
            oldYaml (newValue) {
                if (this.editor) {
                    this.diff(newValue, this.newYaml)
                }
            },
            newYaml (newValue) {
                if (this.editor) {
                    this.diff(this.oldYaml, newValue)
                }
            }
        },
        async mounted () {
            this.isLoading = true
            this.monaco = await MonacoEditor.instance()
            this.isLoading = false

            this.editor = this.monaco.editor.createDiffEditor(
                this.$refs.diffBox,
                {
                    language: 'yaml',
                    readOnly: this.readOnly,
                    automaticLayout: true,
                    unicodeHighlight: {
                        ambiguousCharacters: false
                    }
                }
            )
            this.disposables = [
                // diff 计算完成后更新差异块并定位到第一处
                this.editor.onDidUpdateDiff(() => this.updateDiffBlocks()),
                this.editor.getModifiedEditor().onDidScrollChange(() => this.updateCurrentDiffIndex()),
                this.editor.getOriginalEditor().onDidScrollChange(() => this.updateCurrentDiffIndex()),
                // 布局未就绪时（如弹窗打开动画中）重算会被跳过，布局完成后补算一次
                this.editor.getModifiedEditor().onDidLayoutChange(() => this.updateCurrentDiffIndex())
            ]
            this.diff(this.oldYaml, this.newYaml)
        },
        beforeDestroy () {
            (this.disposables || []).forEach(disposable => disposable?.dispose?.())
            this.disposables = []
            if (this.originalModel) this.originalModel.dispose()
            if (this.modifiedModel) this.modifiedModel.dispose()
            if (this.editor) {
                this.editor.dispose()
            }
        },
        methods: {
            diff (oldYaml, newYaml) {
                const originalModel = this.monaco.editor.createModel(
                    oldYaml,
                    'yaml'
                )
                const modifiedModel = this.monaco.editor.createModel(
                    newYaml,
                    'yaml'
                )
                this.editor.setModel({
                    original: originalModel,
                    modified: modifiedModel
                })
                // 释放旧 model 防止内存泄漏；重置状态等待 diff 重新计算
                if (this.originalModel) this.originalModel.dispose()
                if (this.modifiedModel) this.modifiedModel.dispose()
                this.originalModel = originalModel
                this.modifiedModel = modifiedModel
                this.diffBlocks = []
                this.stickyIndex = null
                this.suppressRecalcUntil = 0
                this.pendingDiff = true
            },
            // 将连续的增删改合并为一处差异块；中间隔着未改行则拆分为两处
            updateDiffBlocks () {
                this.pendingDiff = false
                const lineChanges = this.editor.getLineChanges() || []
                const blocks = []
                lineChanges.forEach(change => {
                    const last = blocks[blocks.length - 1]
                    if (last
                        && change.originalStartLineNumber <= last.originalEndLineNumber + 1
                        && change.modifiedStartLineNumber <= last.modifiedEndLineNumber + 1
                    ) {
                        last.originalEndLineNumber = Math.max(last.originalEndLineNumber, change.originalEndLineNumber)
                        last.modifiedEndLineNumber = Math.max(last.modifiedEndLineNumber, change.modifiedEndLineNumber)
                    } else {
                        blocks.push({
                            originalStartLineNumber: change.originalStartLineNumber,
                            originalEndLineNumber: change.originalEndLineNumber,
                            modifiedStartLineNumber: change.modifiedStartLineNumber,
                            modifiedEndLineNumber: change.modifiedEndLineNumber
                        })
                    }
                })
                this.diffBlocks = blocks
                if (blocks.length) {
                    // 打开/切换版本后定位到第一处
                    this.$nextTick(() => this.revealDiffBlock(0))
                } else {
                    this.updateCurrentDiffIndex()
                }
            },
            // 当前所在差异块序号：块的定位行越过视口中线即视为到达。
            // 左右两栏行号会因大块增删而错位，任一栏还停留在第 n 块就算第 n 块，故取两栏结果中较小者；
            // 任一栏布局未就绪时返回 null，调用方应跳过重算
            getCurrentDiffIndex () {
                const originalIndex = this.calcReachedIndex(
                    this.editor.getOriginalEditor(),
                    block => block.originalStartLineNumber || block.originalEndLineNumber
                )
                const modifiedIndex = this.calcReachedIndex(
                    this.editor.getModifiedEditor(),
                    block => block.modifiedStartLineNumber || block.modifiedEndLineNumber
                )
                if (originalIndex == null || modifiedIndex == null) {
                    return null
                }
                return Math.min(originalIndex, modifiedIndex)
            },
            // 计算某栏视口下已到达的差异块序号，布局未就绪时返回 null
            calcReachedIndex (editor, getRevealLine) {
                const model = editor.getModel()
                if (!model) {
                    return null
                }
                const lineHeight = editor.getOption(this.monaco.editor.EditorOption.lineHeight)
                const layoutInfo = editor.getLayoutInfo()
                if (!lineHeight || !layoutInfo?.height) {
                    return null
                }
                const lineCount = model.getLineCount()
                const scrollTop = editor.getScrollTop()
                const viewTop = Math.floor(scrollTop / lineHeight) + 1
                const viewBottom = Math.ceil((scrollTop + layoutInfo.height) / lineHeight)
                const firstRevealLine = this.clampLine(getRevealLine(this.diffBlocks[0]), lineCount)
                const isFirstVisible = firstRevealLine <= viewBottom
                // 置顶且第一处可见时固定为第一处：首屏上部挤有多处差异时，中线已越过后面的块
                if (scrollTop === 0 && isFirstVisible) {
                    return 1
                }
                const middleLine = (viewTop + viewBottom) / 2
                let currentIndex = 0
                this.diffBlocks.forEach((block, index) => {
                    // +2 容差：吸收居中定位后两栏同步滚动的定位偏差
                    if (this.clampLine(getRevealLine(block), lineCount) <= middleLine + 2) {
                        currentIndex = index + 1
                    }
                })
                // 第一处已进入视口但中线尚未越过时至少算第一处，避免顶部附近 1/N 与 共N处 跳变
                if (!currentIndex && isFirstVisible) {
                    currentIndex = 1
                }
                return currentIndex
            },
            // 行号钳制到有效范围（纯增/删的空区间行号可能为 0 或越界），计算与跳转使用同一钳制规则，保证跳转后序号稳定
            clampLine (line, lineCount) {
                return Math.min(Math.max(1, line), lineCount)
            },
            // 按视口重算当前序号并上报；跳转窗口期内与布局未就绪时跳过
            updateCurrentDiffIndex () {
                if (!this.editor || !this.diffBlocks.length) {
                    if (!this.pendingDiff) {
                        this.emitDiffState(DEFAULT_DIFF_STATE)
                    }
                    return
                }
                if (Date.now() < this.suppressRecalcUntil) {
                    return
                }
                const currentIndex = this.getCurrentDiffIndex()
                if (currentIndex == null) {
                    return
                }
                // 用户滚动后解除跳转固定态
                this.stickyIndex = null
                this.emitDiffState({
                    count: this.diffBlocks.length,
                    currentIndex,
                    // 箭头可用性由序号推导：n=1 时上箭头不可用，n=N 时下箭头不可用
                    hasPrev: currentIndex > 1,
                    hasNext: currentIndex < this.diffBlocks.length
                })
            },
            // 状态去重后上报
            emitDiffState (state) {
                const last = this.lastEmittedState
                if (last
                    && last.count === state.count
                    && last.currentIndex === state.currentIndex
                    && last.hasPrev === state.hasPrev
                    && last.hasNext === state.hasNext
                ) {
                    return
                }
                this.lastEmittedState = state
                this.$emit('diff-change', state)
            },
            // 将目标差异块滚动到视口中部（左右两栏一起），计数固定为跳转目标
            revealDiffBlock (index) {
                const block = this.diffBlocks[index]
                if (!block || !this.editor) {
                    return
                }
                const originalEditor = this.editor.getOriginalEditor()
                const modifiedEditor = this.editor.getModifiedEditor()
                const originalLine = this.clampLine(
                    block.originalStartLineNumber || block.originalEndLineNumber,
                    originalEditor.getModel()?.getLineCount() || 1
                )
                const modifiedLine = this.clampLine(
                    block.modifiedStartLineNumber || block.modifiedEndLineNumber,
                    modifiedEditor.getModel()?.getLineCount() || 1
                )
                originalEditor.revealLineInCenter(originalLine)
                modifiedEditor.revealLineInCenter(modifiedLine)
                this.stickyIndex = index + 1
                this.suppressRecalcUntil = Date.now() + 300
                this.emitDiffState({
                    count: this.diffBlocks.length,
                    currentIndex: this.stickyIndex,
                    hasPrev: this.stickyIndex > 1,
                    hasNext: this.stickyIndex < this.diffBlocks.length
                })
            },
            // 箭头导航基准序号：固定态用 stickyIndex（与计数显示一致），
            // 布局未就绪时回退到当前显示的序号
            getNavIndex () {
                if (!this.editor || !this.diffBlocks.length) {
                    return 0
                }
                if (this.stickyIndex != null) {
                    return this.stickyIndex
                }
                return this.getCurrentDiffIndex() ?? this.lastEmittedState?.currentIndex ?? 0
            },
            // 跳转到上一处，到头停住
            goPrev () {
                const index = this.getNavIndex()
                if (index > 1) {
                    this.revealDiffBlock(index - 2)
                }
            },
            // 跳转到下一处，到头停住
            goNext () {
                const index = this.getNavIndex()
                if (index < this.diffBlocks.length) {
                    this.revealDiffBlock(index)
                }
            }
        }
    }
</script>

<style lang="scss">
    .pipeline-yaml-diff {
        background: #1d1d1d;
    }
</style>
