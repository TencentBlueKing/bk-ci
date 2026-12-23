<template>
    <bk-dialog
        :value="visible"
        :width="isFullscreen ? '92vw' : 960"
        :mask-close="true"
        :quick-close="true"
        :show-footer="false"
        :draggable="false"
        render-directive="if"
        ext-cls="interact-attachment-dialog"
        @value-change="handleVisibleChange"
    >
        <div
            v-if="attachment"
            class="attachment-dialog-inner"
            :class="{ 'is-fullscreen': isFullscreen }"
        >
            <!-- 自定义顶栏 -->
            <header class="dialog-toolbar">
                <div class="toolbar-meta">
                    <span :class="['kind-badge', `kind-${kindClass}`]">
                        {{ kindLabel }}
                    </span>
                    <span
                        class="file-name"
                        :title="attachment.name"
                    >
                        {{ attachment.name }}
                    </span>
                    <span
                        v-if="formattedSize"
                        class="file-size"
                    >
                        {{ formattedSize }}
                    </span>
                </div>
                <div class="toolbar-actions">
                    <bk-button
                        v-if="isTextKind && canRenderPreview && !loading && !loadError"
                        size="small"
                        @click="handleCopy"
                    >
                        复制内容
                    </bk-button>
                    <bk-button
                        v-if="isPlainTextKind && canRenderPreview && !loading && !loadError"
                        size="small"
                        @click="textWrap = !textWrap"
                    >
                        {{ textWrap ? '取消换行' : '自动换行' }}
                    </bk-button>
                    <bk-button
                        v-if="isImageKind && canRenderPreview && !imageError"
                        size="small"
                        @click="zoomImage(-0.2)"
                    >
                        缩小
                    </bk-button>
                    <bk-button
                        v-if="isImageKind && canRenderPreview && !imageError"
                        size="small"
                        @click="resetImageZoom"
                    >
                        {{ imageFit ? '适应窗口' : `${Math.round(imageScale * 100)}%` }}
                    </bk-button>
                    <bk-button
                        v-if="isImageKind && canRenderPreview && !imageError"
                        size="small"
                        @click="zoomImage(0.2)"
                    >
                        放大
                    </bk-button>
                    <bk-button
                        size="small"
                        @click="toggleFullscreen"
                    >
                        {{ isFullscreen ? '退出全屏' : '全屏' }}
                    </bk-button>
                    <a
                        v-if="showDownload"
                        class="toolbar-download-btn"
                        :href="downloadUrl"
                        :download="attachment.name || ''"
                    >
                        下载
                    </a>
                </div>
            </header>

            <!-- 截断提示 -->
            <div
                v-if="isTruncated"
                class="truncation-banner"
            >
                <span>文件内容超出在线预览上限，当前仅展示前段内容，完整内容请下载查看。</span>
                <a
                    v-if="showDownload"
                    class="truncation-download-link"
                    :href="downloadUrl"
                    :download="attachment.name || ''"
                >
                    立即下载
                </a>
            </div>

            <!-- 主体内容区 -->
            <div
                class="dialog-body"
                v-bkloading="{ isLoading: loading }"
            >
                <!-- 加载失败 -->
                <div
                    v-if="loadError"
                    class="state-box"
                >
                    <p class="state-title">预览加载失败</p>
                    <p class="state-desc">{{ loadError }}</p>
                    <div class="state-actions">
                        <bk-button
                            size="small"
                            theme="primary"
                            @click="loadPreview(true)"
                        >
                            重试
                        </bk-button>
                        <a
                            v-if="showDownload"
                            class="primary-download-btn"
                            :href="downloadUrl"
                            :download="attachment.name || ''"
                        >
                            下载文件
                        </a>
                    </div>
                </div>

                <!-- 不可预览 / 二进制 / HTML / SVG -->
                <div
                    v-else-if="!canRenderPreview || isBinaryKind"
                    class="state-box"
                >
                    <div class="binary-badge">{{ kindLabel }}</div>
                    <p class="state-title">{{ attachment.name }}</p>
                    <p class="state-desc">
                        <span>{{ attachment.mimeType || 'application/octet-stream' }}</span>
                        <span v-if="formattedSize"> · {{ formattedSize }}</span>
                    </p>
                    <p class="state-tip">
                        为保障安全与体验，该类型附件不支持直接在线渲染，请下载后在本地查看。
                    </p>
                    <a
                        v-if="showDownload"
                        class="primary-download-btn"
                        :href="downloadUrl"
                        :download="attachment.name || ''"
                    >
                        下载文件
                    </a>
                </div>

                <!-- IMAGE 预览 -->
                <div
                    v-else-if="isImageKind"
                    class="image-stage"
                >
                    <div
                        v-if="imageError"
                        class="state-box"
                    >
                        <p class="state-title">图片加载失败</p>
                        <a
                            v-if="showDownload"
                            class="primary-download-btn"
                            :href="downloadUrl"
                            :download="attachment.name || ''"
                        >
                            下载原图
                        </a>
                    </div>
                    <img
                        v-else
                        :src="imageUrl"
                        :alt="attachment.name || 'attachment'"
                        :class="['preview-image', { 'is-fit': imageFit }]"
                        :style="imageFit ? undefined : imageTransformStyle"
                        @error="imageError = true"
                    />
                </div>

                <!-- MARKDOWN 预览 -->
                <div
                    v-else-if="isMarkdownKind && !loading"
                    ref="markdownStage"
                    class="markdown-stage"
                    @click="handleMarkdownClick"
                >
                    <mavon-editor
                        class="markdown-viewer"
                        :value="previewContent"
                        :subfield="false"
                        default-open="preview"
                        :toolbars-flag="false"
                        :editable="false"
                        :box-shadow="false"
                        :external-link="false"
                        :xss-options="strictXssOptions"
                        preview-background="#ffffff"
                        @change="hardenMarkdownLinks"
                    />
                </div>

                <!-- CODE / DIFF 预览 -->
                <div
                    v-else-if="isCodeOrDiffKind && !loading"
                    class="code-stage"
                >
                    <div
                        v-if="!monacoFailed"
                        ref="monacoContainer"
                        class="monaco-box"
                    />
                    <div
                        v-else
                        class="text-stage"
                    >
                        <div class="text-lines">
                            <div
                                v-for="(line, idx) in previewLines"
                                :key="idx"
                                class="text-line-row"
                            >
                                <span class="line-no">{{ idx + 1 }}</span>
                                <pre class="line-code">{{ line }}</pre>
                            </div>
                        </div>
                    </div>
                </div>

                <!-- TEXT 预览 -->
                <div
                    v-else-if="isPlainTextKind && !loading"
                    class="text-stage"
                    :class="{ 'is-wrap': textWrap }"
                >
                    <div class="text-lines">
                        <div
                            v-for="(line, idx) in previewLines"
                            :key="idx"
                            class="text-line-row"
                        >
                            <span class="line-no">{{ idx + 1 }}</span>
                            <pre class="line-code">{{ line }}</pre>
                        </div>
                    </div>
                </div>
            </div>
        </div>
    </bk-dialog>
</template>

<script>
    import MonacoEditor from '@/utils/monacoEditor'
    import { copyToClipboard } from '@/utils/util'
    import {
        formatFileSize,
        getAttachmentDownloadUrl,
        getAttachmentImageUrl,
        previewAttachment
    } from './api'
    import {
        isAllowedMarkdownUrl,
        STRICT_XSS_OPTIONS
    } from './markdown'

    const PREVIEW_CACHE = new Map()
    const MAX_CACHE_ENTRIES = 50

    const KIND_LABELS = {
        MARKDOWN: 'Markdown',
        TEXT: 'Text',
        CODE: 'Code',
        DIFF: 'Diff',
        IMAGE: 'Image',
        BINARY: 'Binary',
        LINK: 'Link'
    }

    const EXT_LANGUAGE_MAP = {
        js: 'javascript',
        mjs: 'javascript',
        cjs: 'javascript',
        jsx: 'javascript',
        ts: 'typescript',
        tsx: 'typescript',
        kt: 'kotlin',
        kts: 'kotlin',
        java: 'java',
        py: 'python',
        go: 'go',
        rs: 'rust',
        rb: 'ruby',
        php: 'php',
        c: 'c',
        h: 'c',
        cpp: 'cpp',
        cc: 'cpp',
        hpp: 'cpp',
        cs: 'csharp',
        swift: 'swift',
        sh: 'shell',
        bash: 'shell',
        zsh: 'shell',
        sql: 'sql',
        json: 'json',
        yml: 'yaml',
        yaml: 'yaml',
        xml: 'xml',
        css: 'css',
        scss: 'scss',
        less: 'less',
        md: 'markdown',
        ini: 'ini',
        toml: 'ini',
        dockerfile: 'dockerfile',
        diff: 'plaintext',
        patch: 'plaintext'
    }

    function putCache (key, value) {
        if (PREVIEW_CACHE.has(key)) {
            PREVIEW_CACHE.delete(key)
        } else if (PREVIEW_CACHE.size >= MAX_CACHE_ENTRIES) {
            const firstKey = PREVIEW_CACHE.keys().next().value
            PREVIEW_CACHE.delete(firstKey)
        }
        PREVIEW_CACHE.set(key, value)
    }

    function detectLanguage (fileName, kind) {
        if (kind === 'DIFF') return 'plaintext'
        const name = String(fileName || '').trim().toLowerCase()
        if (name === 'dockerfile') return 'dockerfile'
        const dotIdx = name.lastIndexOf('.')
        if (dotIdx < 0) return 'plaintext'
        const ext = name.slice(dotIdx + 1)
        return EXT_LANGUAGE_MAP[ext] || 'plaintext'
    }

    export default {
        name: 'InteractAttachmentDialog',
        props: {
            visible: {
                type: Boolean,
                default: false
            },
            sessionId: {
                type: String,
                default: ''
            },
            attachment: {
                type: Object,
                default: null
            }
        },
        data () {
            return {
                loading: false,
                loadError: '',
                previewData: null,
                isFullscreen: false,
                textWrap: true,
                imageScale: 1,
                imageFit: true,
                imageError: false,
                monacoFailed: false,
                monacoEditor: null,
                requestSeq: 0,
                strictXssOptions: STRICT_XSS_OPTIONS
            }
        },
        computed: {
            kind () {
                return String(this.attachment?.kind || 'BINARY').toUpperCase()
            },
            kindClass () {
                return this.kind.toLowerCase()
            },
            kindLabel () {
                return KIND_LABELS[this.kind] || this.kind
            },
            isMarkdownKind () {
                return this.kind === 'MARKDOWN'
            },
            isCodeOrDiffKind () {
                return this.kind === 'CODE' || this.kind === 'DIFF'
            },
            isPlainTextKind () {
                return this.kind === 'TEXT'
            },
            isTextKind () {
                return this.isMarkdownKind || this.isCodeOrDiffKind || this.isPlainTextKind
            },
            isImageKind () {
                return this.kind === 'IMAGE'
            },
            isBinaryKind () {
                return this.kind === 'BINARY' || this.kind === 'LINK'
            },
            canRenderPreview () {
                if (!this.attachment || !this.attachment.previewable) return false
                const mime = String(this.attachment.mimeType || '').toLowerCase()
                if (mime.includes('html') || mime.includes('svg')) return false
                return this.isTextKind || this.isImageKind
            },
            showDownload () {
                return Boolean(this.attachment && this.kind !== 'LINK' && this.downloadUrl)
            },
            downloadUrl () {
                if (!this.sessionId || !this.attachment?.id) return ''
                return getAttachmentDownloadUrl(this.sessionId, this.attachment.id)
            },
            imageUrl () {
                if (!this.sessionId || !this.attachment?.id) return ''
                return getAttachmentImageUrl(this.sessionId, this.attachment.id)
            },
            formattedSize () {
                const size = this.previewData?.size ?? this.attachment?.size
                return formatFileSize(size)
            },
            previewContent () {
                return String(this.previewData?.content ?? '')
            },
            previewLines () {
                return this.previewContent.split(/\r?\n/)
            },
            isTruncated () {
                return Boolean(this.previewData?.truncated)
            },
            imageTransformStyle () {
                return {
                    transform: `scale(${this.imageScale})`,
                    transformOrigin: 'center center'
                }
            },
            watchKey () {
                return `${this.visible}|${this.sessionId}|${this.attachment?.id || ''}`
            }
        },
        watch: {
            watchKey: {
                immediate: true,
                handler () {
                    this.requestSeq += 1
                    if (this.visible && this.attachment) {
                        this.preparePreview()
                    } else {
                        this.loading = false
                        this.disposeMonaco()
                    }
                }
            },
            isFullscreen () {
                this.$nextTick(() => {
                    this.monacoEditor?.layout?.()
                })
            }
        },
        beforeDestroy () {
            this.requestSeq += 1
            this.disposeMonaco()
        },
        methods: {
            handleVisibleChange (val) {
                if (!val) {
                    this.requestSeq += 1
                    this.loading = false
                    this.isFullscreen = false
                    this.disposeMonaco()
                    this.$emit('close')
                }
            },
            toggleFullscreen () {
                this.isFullscreen = !this.isFullscreen
            },
            zoomImage (delta) {
                this.imageFit = false
                const next = Math.min(3, Math.max(0.25, Number((this.imageScale + delta).toFixed(2))))
                this.imageScale = next
            },
            resetImageZoom () {
                this.imageFit = !this.imageFit
                this.imageScale = 1
            },
            preparePreview () {
                this.disposeMonaco()
                this.loadError = ''
                this.previewData = null
                this.imageError = false
                this.imageFit = true
                this.imageScale = 1
                this.monacoFailed = false

                if (!this.canRenderPreview || this.isImageKind || this.isBinaryKind) {
                    this.loading = false
                    return
                }
                this.loadPreview(false)
            },
            async loadPreview (forceRefresh = false) {
                const seq = ++this.requestSeq
                if (!this.visible || !this.sessionId || !this.attachment?.id) {
                    this.loading = false
                    return
                }
                const cacheKey = `${this.sessionId}:${this.attachment.id}`
                if (!forceRefresh && PREVIEW_CACHE.has(cacheKey)) {
                    if (seq !== this.requestSeq || !this.visible) return
                    this.previewData = PREVIEW_CACHE.get(cacheKey)
                    this.loading = false
                    this.loadError = ''
                    if (this.isCodeOrDiffKind) {
                        this.$nextTick(() => this.mountMonaco(seq))
                    } else if (this.isMarkdownKind) {
                        this.$nextTick(() => this.hardenMarkdownLinks())
                    }
                    return
                }

                this.loading = true
                this.loadError = ''
                try {
                    const data = await previewAttachment(this.sessionId, this.attachment.id)
                    if (seq !== this.requestSeq || !this.visible) return
                    this.previewData = data || { content: '', truncated: false }
                    putCache(cacheKey, this.previewData)
                    if (this.isCodeOrDiffKind) {
                        this.$nextTick(() => this.mountMonaco(seq))
                    } else if (this.isMarkdownKind) {
                        this.$nextTick(() => this.hardenMarkdownLinks())
                    }
                } catch (err) {
                    if (seq !== this.requestSeq || !this.visible) return
                    this.loadError = err?.message || '无法加载附件内容，请重试或直接下载。'
                } finally {
                    if (seq === this.requestSeq) {
                        this.loading = false
                    }
                }
            },
            async mountMonaco (expectedSeq = this.requestSeq) {
                this.disposeMonaco()
                if (
                    expectedSeq !== this.requestSeq
                    || !this.visible
                    || !this.isCodeOrDiffKind
                    || !this.$refs.monacoContainer
                ) {
                    return
                }
                try {
                    const monaco = await MonacoEditor.instance()
                    if (
                        expectedSeq !== this.requestSeq
                        || !this.visible
                        || !this.isCodeOrDiffKind
                        || !this.$refs.monacoContainer
                    ) {
                        return
                    }
                    const lang = detectLanguage(this.attachment?.name, this.kind)
                    const model = monaco.editor.createModel(this.previewContent, lang)
                    this.monacoEditor = monaco.editor.create(this.$refs.monacoContainer, {
                        model,
                        readOnly: true,
                        automaticLayout: true,
                        scrollBeyondLastLine: false,
                        minimap: { enabled: false },
                        fontSize: 13,
                        lineNumbers: 'on',
                        wordWrap: 'on',
                        unicodeHighlight: { ambiguousCharacters: false }
                    })
                } catch (_) {
                    if (expectedSeq === this.requestSeq && this.visible) {
                        this.monacoFailed = true
                    }
                }
            },
            hardenMarkdownLinks () {
                this.$nextTick(() => {
                    const stage = this.$refs.markdownStage
                    if (!stage || !this.visible) return
                    const anchors = stage.querySelectorAll('a[href]')
                    anchors.forEach(anchor => {
                        const rawHref = (anchor.getAttribute('href') || '').trim()
                        if (!isAllowedMarkdownUrl(rawHref)) {
                            anchor.removeAttribute('href')
                            anchor.removeAttribute('target')
                            anchor.removeAttribute('rel')
                            return
                        }
                        if (/^https?:\/\//i.test(rawHref) || anchor.getAttribute('target') === '_blank') {
                            anchor.setAttribute('target', '_blank')
                            anchor.setAttribute('rel', 'noopener noreferrer')
                        }
                    })
                })
            },
            handleMarkdownClick (event) {
                const anchor = event?.target?.closest?.('a[href]')
                if (!anchor) return
                const rawHref = (anchor.getAttribute('href') || '').trim()
                if (!isAllowedMarkdownUrl(rawHref)) {
                    event.preventDefault()
                    return
                }
                if (/^https?:\/\//i.test(rawHref) || anchor.getAttribute('target') === '_blank') {
                    anchor.setAttribute('target', '_blank')
                    anchor.setAttribute('rel', 'noopener noreferrer')
                    event.preventDefault()
                    window.open(rawHref, '_blank', 'noopener,noreferrer')
                }
            },
            disposeMonaco () {
                if (this.monacoEditor) {
                    const model = this.monacoEditor.getModel?.()
                    this.monacoEditor.dispose?.()
                    model?.dispose?.()
                    this.monacoEditor = null
                }
            },
            async handleCopy () {
                try {
                    await copyToClipboard(this.previewContent)
                    this.$bkMessage?.({ theme: 'success', message: '已复制到剪贴板' })
                } catch (_) {
                    this.$bkMessage?.({ theme: 'error', message: '复制失败' })
                }
            }
        }
    }
</script>

<style lang="scss" scoped>
    .attachment-dialog-inner {
        display: flex;
        flex-direction: column;
        height: 68vh;
        min-height: 360px;
        &.is-fullscreen {
            height: 82vh;
        }
    }
    .dialog-toolbar {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        padding: 0 28px 12px 0;
        margin-bottom: 12px;
        border-bottom: 1px solid #eaebf0;
        flex-shrink: 0;
        flex-wrap: wrap;
    }
    .toolbar-meta {
        display: flex;
        align-items: center;
        gap: 8px;
        min-width: 0;
        flex: 1;
    }
    .kind-badge {
        font-size: 11px;
        font-weight: 600;
        padding: 1px 6px;
        border-radius: 3px;
        flex-shrink: 0;
        background: #f0f1f5;
        color: #63656e;
        &.kind-markdown { background: #e1ecff; color: #3a84ff; }
        &.kind-code { background: #e4faf0; color: #14a568; }
        &.kind-diff { background: #fff3e1; color: #e57c00; }
        &.kind-image { background: #f3e8ff; color: #7c3aed; }
        &.kind-text { background: #f0f1f5; color: #63656e; }
    }
    .file-name {
        font-size: 14px;
        font-weight: 600;
        color: #313238;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
    .file-size {
        font-size: 12px;
        color: #979ba5;
        flex-shrink: 0;
    }
    .toolbar-actions {
        display: flex;
        align-items: center;
        gap: 8px;
        flex-shrink: 0;
    }
    .toolbar-download-btn {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        height: 26px;
        padding: 0 10px;
        border-radius: 2px;
        background: #3a84ff;
        color: #ffffff;
        font-size: 12px;
        text-decoration: none;
        &:hover { background: #5594ff; }
    }
    .truncation-banner {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        padding: 8px 12px;
        margin-bottom: 10px;
        border-radius: 4px;
        background: #fff6eb;
        border: 1px solid #ffd699;
        color: #b86200;
        font-size: 12px;
        flex-shrink: 0;
    }
    .truncation-download-link {
        color: #3a84ff;
        font-weight: 600;
        text-decoration: none;
        flex-shrink: 0;
        &:hover { text-decoration: underline; }
    }
    .dialog-body {
        flex: 1;
        min-height: 0;
        overflow: auto;
        border: 1px solid #eaebf0;
        border-radius: 4px;
        background: #ffffff;
        position: relative;
    }
    .state-box {
        height: 100%;
        min-height: 240px;
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: 8px;
        padding: 24px;
        text-align: center;
        color: #63656e;
    }
    .binary-badge {
        padding: 6px 14px;
        border-radius: 4px;
        background: #f0f1f5;
        color: #63656e;
        font-size: 13px;
        font-weight: 600;
        margin-bottom: 4px;
    }
    .state-title {
        margin: 0;
        font-size: 14px;
        font-weight: 600;
        color: #313238;
        word-break: break-all;
    }
    .state-desc {
        margin: 0;
        font-size: 12px;
        color: #979ba5;
    }
    .state-tip {
        margin: 4px 0 10px;
        font-size: 12px;
        color: #63656e;
    }
    .state-actions {
        display: flex;
        align-items: center;
        gap: 10px;
        margin-top: 6px;
    }
    .primary-download-btn {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        height: 32px;
        padding: 0 16px;
        border-radius: 2px;
        background: #3a84ff;
        color: #ffffff;
        font-size: 13px;
        text-decoration: none;
        &:hover { background: #5594ff; }
    }
    .image-stage {
        width: 100%;
        height: 100%;
        min-height: 300px;
        display: flex;
        align-items: center;
        justify-content: center;
        overflow: auto;
        padding: 16px;
        background: #f5f7fa;
        box-sizing: border-box;
    }
    .preview-image {
        display: block;
        transition: transform 0.15s ease;
        border-radius: 2px;
        box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
        &.is-fit {
            max-width: 100%;
            max-height: 100%;
            object-fit: contain;
        }
    }
    .markdown-stage {
        width: 100%;
        height: 100%;
        overflow: auto;
    }
    .markdown-viewer {
        min-height: 100%;
        border: 0 !important;
        z-index: 1;
        ::v-deep .v-note-panel {
            border: 0;
        }
        ::v-deep .v-show-content {
            padding: 16px 20px !important;
            word-break: break-word;
            overflow-wrap: anywhere;
            font-size: 13px;
            line-height: 1.7;
            color: #313238;
        }
    }
    .code-stage {
        width: 100%;
        height: 100%;
    }
    .monaco-box {
        width: 100%;
        height: 100%;
    }
    .text-stage {
        width: 100%;
        min-height: 100%;
        padding: 8px 0;
        background: #fafbfd;
        font-family: Consolas, Menlo, Monaco, monospace;
        font-size: 12px;
        line-height: 1.65;
        overflow: auto;
        box-sizing: border-box;
        &.is-wrap .line-code {
            white-space: pre-wrap;
            word-break: break-word;
        }
    }
    .text-lines {
        display: table;
        width: 100%;
    }
    .text-line-row {
        display: table-row;
        &:hover {
            background: #f0f5ff;
        }
    }
    .line-no {
        display: table-cell;
        width: 48px;
        padding: 0 12px 0 8px;
        text-align: right;
        color: #979ba5;
        user-select: none;
        border-right: 1px solid #eaebf0;
        vertical-align: top;
    }
    .line-code {
        display: table-cell;
        margin: 0;
        padding: 0 14px;
        color: #313238;
        white-space: pre;
        font-family: inherit;
    }
</style>
