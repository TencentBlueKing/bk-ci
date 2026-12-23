<template>
    <div
        v-if="renderedHtml"
        class="interact-markdown"
        v-html="renderedHtml"
    />
</template>

<script>
    import { renderSafeMarkdown } from './markdown'

    export default {
        name: 'InteractMarkdown',
        props: {
            content: {
                type: String,
                default: ''
            }
        },
        computed: {
            renderedHtml () {
                return renderSafeMarkdown(this.content)
            }
        }
    }
</script>

<style lang="scss" scoped>
    .interact-markdown {
        word-break: break-word;
        line-height: 1.65;

        ::v-deep {
            > :first-child { margin-top: 0; }
            > :last-child { margin-bottom: 0; }

            p {
                margin: 0 0 6px;
            }
            h1, h2, h3, h4, h5, h6 {
                margin: 8px 0 4px;
                font-weight: 600;
                line-height: 1.4;
                color: #313238;
            }
            h1 { font-size: 15px; }
            h2 { font-size: 14px; }
            h3, h4, h5, h6 { font-size: 13px; }

            ul, ol {
                margin: 4px 0 6px;
                padding-left: 20px;
            }
            ul > li {
                list-style-type: disc;
                list-style-position: outside;
            }
            ul ul > li {
                list-style-type: circle;
            }
            ol > li {
                list-style-type: decimal;
                list-style-position: outside;
            }
            li {
                margin: 3px 0;
                display: list-item;
            }

            code {
                padding: 1px 5px;
                border-radius: 3px;
                background: #f0f1f5;
                color: #c7254e;
                font-size: 12px;
                font-family: Menlo, Monaco, Consolas, 'Courier New', monospace;
            }
            pre {
                margin: 6px 0;
                padding: 8px 10px;
                border-radius: 4px;
                background: #f5f7fa;
                border: 1px solid #eaebf0;
                overflow-x: auto;
                line-height: 1.5;

                code {
                    padding: 0;
                    background: transparent;
                    color: #313238;
                }
            }
            blockquote {
                margin: 6px 0;
                padding: 4px 10px;
                border-left: 3px solid #dcdee5;
                background: #fafbfd;
                color: #63656e;
            }
            hr {
                margin: 8px 0;
                border: 0;
                border-top: 1px solid #eaebf0;
            }
            table {
                width: 100%;
                margin: 6px 0;
                border-collapse: collapse;
                font-size: 12px;
            }
            th, td {
                padding: 5px 8px;
                border: 1px solid #dcdee5;
                text-align: left;
            }
            th {
                background: #f5f7fa;
                font-weight: 600;
            }
            a {
                color: #3a84ff;
                text-decoration: none;
                &:hover { text-decoration: underline; }
            }
            img {
                max-width: 100%;
                border-radius: 4px;
            }
            strong {
                font-weight: 600;
                color: #313238;
            }
        }
    }
</style>
