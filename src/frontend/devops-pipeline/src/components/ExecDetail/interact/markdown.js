import mavonEditor from 'mavon-editor'
import { filterXss } from '@blueking/xss-filter'

function escapeAttrValue (str) {
    return String(str)
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
}

function decodeForSchemeCheck (value) {
    return String(value || '')
        .replace(/&quot;/gi, '"')
        .replace(/&#x([0-9a-f]+);?/gi, (_, hex) => {
            const code = parseInt(hex, 16)
            return Number.isFinite(code) && code >= 0 && code <= 0x10ffff
                ? String.fromCodePoint(code)
                : ''
        })
        .replace(/&#(\d+);?/g, (_, dec) => {
            const code = parseInt(dec, 10)
            return Number.isFinite(code) && code >= 0 && code <= 0x10ffff
                ? String.fromCodePoint(code)
                : ''
        })
        .replace(/[\u0000-\u001f\u007f]+/g, '')
        .trim()
}

export function isAllowedMarkdownUrl (value) {
    const normalized = decodeForSchemeCheck(value)
    if (!normalized || /^(\/\/|\/\\|\\)/.test(normalized)) {
        return false
    }
    if (/^(javascript|vbscript|data):/i.test(normalized)) {
        return false
    }
    return /^(https?:\/\/|\/|#)/i.test(normalized)
}

export const STRICT_XSS_OPTIONS = {
    whiteList: {
        h1: ['id'],
        h2: ['id'],
        h3: ['id'],
        h4: ['id'],
        h5: ['id'],
        h6: ['id'],
        p: [],
        br: [],
        hr: [],
        blockquote: [],
        ul: [],
        ol: ['start'],
        li: [],
        strong: [],
        b: [],
        em: [],
        i: [],
        del: [],
        s: [],
        code: ['class'],
        pre: ['class'],
        span: ['class'],
        table: [],
        thead: [],
        tbody: [],
        tr: [],
        th: ['align'],
        td: ['align'],
        a: ['href', 'title', 'target', 'rel'],
        img: ['src', 'alt', 'title']
    },
    stripIgnoreTag: true,
    stripIgnoreTagBody: ['script', 'style', 'iframe', 'object', 'embed', 'svg', 'form'],
    onTagAttr (tag, name, value) {
        const lowerName = String(name || '').toLowerCase()
        if (lowerName.startsWith('on')) return ''
        if ((tag === 'a' && lowerName === 'href') || (tag === 'img' && lowerName === 'src')) {
            const trimmed = String(value || '').trim()
            if (!isAllowedMarkdownUrl(trimmed)) {
                return ''
            }
            return `${lowerName}="${escapeAttrValue(trimmed)}"`
        }
        if (tag === 'a' && lowerName === 'target') {
            return String(value || '').trim().toLowerCase() === '_blank'
                ? 'target="_blank"'
                : ''
        }
        if (tag === 'a' && lowerName === 'rel') {
            return 'rel="noopener noreferrer"'
        }
        return undefined
    },
    safeAttrValue (tag, name, value) {
        const trimmed = String(value || '').trim()
        const normalized = decodeForSchemeCheck(trimmed)
        if (/^(javascript|vbscript|data):/i.test(normalized) || /^(\/\/|\/\\|\\)/.test(normalized)) {
            return ''
        }
        return escapeAttrValue(trimmed)
    }
}

function getMarkdownIt () {
    return mavonEditor.markdownIt
        || (mavonEditor.mavonEditor
            && mavonEditor.mavonEditor.getMarkdownIt
            && mavonEditor.mavonEditor.getMarkdownIt())
        || null
}

function escapePlainText (text) {
    return String(text)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/\n/g, '<br>')
}

function hardenAnchorTags (html) {
    return html.replace(/<a\s+([^>]*)>/gi, (match, attrs) => {
        let next = attrs
        const isExternal = /\bhref="https?:\/\/[^"]*"/i.test(next)
        const hasBlankTarget = /\btarget="_blank"/i.test(next)
        if (isExternal) {
            if (/\btarget="[^"]*"/i.test(next)) {
                next = next.replace(/\btarget="[^"]*"/i, 'target="_blank"')
            } else if (/\btarget='[^']*'/i.test(next)) {
                next = next.replace(/\btarget='[^']*'/i, 'target="_blank"')
            } else {
                next += ' target="_blank"'
            }
        }
        if (isExternal || hasBlankTarget) {
            if (/\brel="[^"]*"/i.test(next)) {
                next = next.replace(/\brel="[^"]*"/i, 'rel="noopener noreferrer"')
            } else if (/\brel='[^']*'/i.test(next)) {
                next = next.replace(/\brel='[^']*'/i, 'rel="noopener noreferrer"')
            } else {
                next += ' rel="noopener noreferrer"'
            }
        }
        return `<a ${next}>`
    })
}

/**
 * 将 AI 卡片描述、推理过程与执行摘要安全渲染为 HTML：
 * 1. 复用 mavon-editor 内置 markdown-it 解析（零额外依赖体积）
 * 2. 通过 @blueking/xss-filter + 严格白名单剥离脚本与危险协议
 * 3. 强制外链及 target="_blank" 链接覆盖为 rel="noopener noreferrer"
 */
export function renderSafeMarkdown (source) {
    const text = String(source || '').trim()
    if (!text) return ''
    const md = getMarkdownIt()
    const rawHtml = md ? md.render(text) : escapePlainText(text)
    const clean = filterXss(rawHtml, STRICT_XSS_OPTIONS)
    return hardenAnchorTags(clean)
}
