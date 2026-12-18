<template>
    <bk-popover
        style="font-size: 0;"
        theme="light"
        trigger="click"
    >
        <img
            class="pipeline-exec-badge"
            :src="displayBadgeUrl"
        />
        <section
            class="badge-link-content"
            slot="content"
        >
            <span
                @click="copy('markdownLink')"
                class="pointer"
            >
                {{ $t('copyBadgeMarkdownLink') }}
                <i
                    class="bk-icon icon-info-circle"
                    v-bk-tooltips="badgeTips"
                />
            </span>
            <span
                @click="copy('picLink')"
                class="pointer"
            >
                {{ $t('copyBadgePicLink') }}
            </span>
        </section>
    </bk-popover>
</template>

<script>
    import { bus } from '@/utils/bus'
    import { copyToClipboard } from '@/utils/util'
    export default {
        props: {
            projectId: {
                type: String,
                required: true
            },
            pipelineId: {
                type: String,
                required: true
            }
        },
        data () {
            return { badgeRevision: Date.now() }
        },
        computed: {
            displayBadgeUrl () {
                // 仅展示图片绕过缓存，复制的图片和 Markdown 链接始终使用固定地址。
                return this.badgeImageUrl ? `${this.badgeImageUrl}&t=${this.badgeRevision}` : ''
            },
            badgeImageUrl () {
                const { projectId, pipelineId } = this
                if (!projectId || !pipelineId) {
                    return ''
                }
                return `${BADGE_URL_PREFIX}/process/api/external/pipelines/projects/${projectId}/${pipelineId}/badge?X-DEVOPS-PROJECT-ID=${projectId}`
            },
            markdownLinkUrl () {
                const { projectId, pipelineId } = this
                if (!projectId || !pipelineId) {
                    return ''
                }

                return `[![BK Pipelines Status](${this.badgeImageUrl})](${location.origin}/process/api-html/user/builds/projects/${projectId}/pipelines/${pipelineId}/latestFinished?X-DEVOPS-PROJECT-ID=${projectId})`
            },
            badgeTips () {
                return {
                    content: this.$t('badgeTips'),
                    placement: 'bottom',
                    maxWidth: 360
                }
            }
        },

        mounted () {
            bus.$on('pipeline-history-loaded', this.refreshBadge)
        },
        beforeDestroy () {
            bus.$off('pipeline-history-loaded', this.refreshBadge)
        },
        methods: {
            refreshBadge (topic) {
                if (topic === `ph:${this.projectId}:${this.pipelineId}`) {
                    this.badgeRevision = Math.max(Date.now(), this.badgeRevision + 1)
                }
            },
            copy (ref) {
                try {
                    const copyUrl = ref === 'markdownLink' ? this.markdownLinkUrl : this.badgeImageUrl
                    copyToClipboard(copyUrl)
                    this.$bkMessage({
                        theme: 'success',
                        message: this.$t('copySuc'),
                        limit: 1
                    })
                } catch (error) {
                    console.log(error)
                }
            }
        }
    }
</script>

<style lang="scss">
    .pipeline-exec-badge {
        cursor: pointer;
    }
    .badge-link-content {
        display: grid;
        grid-gap: 6px;
        grid-auto-rows: 32px;
        width: 168px;
        align-items: stretch;
        > span {
            line-height: 32px;
            color: #63656E;
            &:hover {
                background: #F5F7FA;
            }
        }
    }
</style>
