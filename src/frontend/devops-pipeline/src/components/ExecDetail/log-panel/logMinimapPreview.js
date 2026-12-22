import { getLogIssueLevel, getParsedLogLine, getRawLogText, resolveLogMinimapPreviewRowGeometry, resolveLogMinimapVisualMetrics } from './logPanelAdapter.js'

const CELL_WIDTH = 7.2 // 12px monospace, with an approximate fallback for other glyphs.
const MAX_RECORD_LENGTH = 4096
const MAX_SPANS = 512
const MAX_FRAME_CHARACTERS = 12288
const MAX_FRAME_RECORDS = 48
const CACHE_SIZE = 512
const BAR_LEFT = 10
const BAR_RIGHT = 20
const ZERO_WIDTH = /[\p{M}\u200b-\u200f\u2060\ufeff]/u
const WIDE = /[\u1100-\u11ff\u2e80-\u9fff\uac00-\ud7af\uf900-\ufaff\uff01-\uff60\uffe0-\uffe6\u{1f300}-\u{1faff}\u{20000}-\u{3fffd}]/u
const BLANK = /\s/u

export function resolveLogMinimapTextColumns (containerWidth, lineNumberColumns, showTime) {
    // Match LogLinesView's horizontal padding, column gaps and minimum time width.
    const textWidth = containerWidth - 48 - 17 - lineNumberColumns * CELL_WIDTH - (showTime ? 17 + 23 * CELL_WIDTH : 0)
    return Math.max(1, Math.floor(textWidth / CELL_WIDTH))
}

export function resolveLogMinimapGroupColumns (columns, group) {
    if (!group) return columns
    let reserved = 12 + 4
    for (const level of ['error', 'warn']) {
        const count = Number(group.issueCounts?.[level])
        if (count > 0) reserved += 11 + 3 + String(count).length * CELL_WIDTH + 4
    }
    return Math.max(1, columns - Math.ceil(reserved / CELL_WIDTH))
}

export function estimateLogMinimapSpans (text, columns, wrap) {
    const spans = []
    let column = 0
    let first = -1
    let end = 0
    const finish = () => {
        spans.push(first < 0 ? null : [first, end])
        column = 0
        first = -1
        end = 0
    }
    for (const char of text) {
        if (char === '\n') {
            finish()
        } else if (!ZERO_WIDTH.test(char)) {
            const width = Math.min(columns, WIDE.test(char) ? 2 : 1)
            if (wrap && column + width > columns) finish()
            if (column < columns && !BLANK.test(char)) {
                if (first < 0) first = column
                end = Math.min(columns, column + width)
            }
            column += width
        }
        if (spans.length >= MAX_SPANS) return null
    }
    finish()
    return spans
}

export function resolveLogMinimapColor (line, issueLevel, markerType) {
    // A fallback never needs to parse the whole record to infer its color. The mapping
    // supplies the exact issue level where available, including ANSI-prefixed markers.
    const prefix = markerType === undefined ? getRawLogText(line).slice(0, 256) : ''
    const source = { level: line.level, text: prefix }
    const issue = issueLevel ?? getLogIssueLevel(source)
    const counts = line._logGroup?.issueCounts
    if (issue === 'error' || Number(counts?.error) > 0) return '#d25050'
    if (issue === 'warn' || Number(counts?.warn) > 0) return '#e18732'
    const type = (markerType ?? (prefix.includes('##[') ? getParsedLogLine(source).marker?.type : ''))
        || String(line.level || '').toLowerCase()
    if (type === 'command') return '#5fb4e1'
    if (type === 'debug') return '#83828c'
    return 'rgba(240, 241, 245, 0.45)'
}

export function createLogMinimapPreviewCache () {
    const entries = new Map()
    let layoutKey
    return {
        beginFrame (textColumns, wrap) {
            const nextLayout = `${textColumns}:${wrap}`
            if (layoutKey !== nextLayout) entries.clear()
            layoutKey = nextLayout
            let characters = MAX_FRAME_CHARACTERS
            let records = MAX_FRAME_RECORDS
            return {
                deferred: false,
                outlineFor (line, columns = textColumns) {
                    const raw = getRawLogText(line)
                    // Bound the input before hashing it or triggering the full formatter.
                    if (raw.length > MAX_RECORD_LENGTH) return null
                    const key = `${columns}:${raw}`
                    const cached = entries.get(key)
                    if (cached) {
                        entries.delete(key)
                        entries.set(key, cached)
                        return cached
                    }
                    if (raw.length > characters || records <= 0) {
                        this.deferred = true
                        return null
                    }
                    characters -= raw.length
                    records--
                    const parsed = getParsedLogLine(line)
                    const outline = {
                        spans: estimateLogMinimapSpans(parsed.plainText, columns, wrap),
                        markerType: parsed.marker?.type || ''
                    }
                    if (entries.size >= CACHE_SIZE) entries.delete(entries.keys().next().value)
                    entries.set(key, outline)
                    return outline
                }
            }
        }
    }
}

export function forEachLogMinimapRect (row, coordinates, width, trackHeight, columns, spans, fill) {
    const { topPx, heightPx, sourceHeightPx } = resolveLogMinimapPreviewRowGeometry(row, coordinates)
    const top = Math.max(0, topPx)
    const bottom = Math.min(trackHeight, topPx + Math.min(heightPx, sourceHeightPx))
    const availableWidth = width - BAR_LEFT - BAR_RIGHT
    const scale = coordinates.scale
    if (top >= bottom || availableWidth <= 0 || !(scale > 0)) return

    const { period, thickness, firstStartPx, firstEndPx } = resolveLogMinimapVisualMetrics(scale, row.firstVisualHeight ?? row.sourceHeight ?? row.heightPx)
    // Jump to the first intersecting visual row, even when the record is mostly offscreen.
    const first = Math.max(0, Math.floor((top - topPx) / period))
    const end = Math.min(spans?.length ?? Infinity, Math.ceil((bottom - topPx) / period))
    const step = Math.max(1, Math.ceil(1 / period)) // Avoid iterating every subpixel row in a compressed window.
    const maxRight = BAR_LEFT + availableWidth
    for (let index = first; index < end; index += step) {
        const span = spans?.[index]
        if (spans && !span) continue
        const left = span ? BAR_LEFT + span[0] / columns * availableWidth : BAR_LEFT
        const right = span ? Math.min(maxRight, left + Math.max(1, (span[1] - span[0]) / columns * availableWidth)) : BAR_LEFT + availableWidth * 0.8
        const start = index === 0 ? firstStartPx : (index + 0.5) * period - thickness / 2
        const finish = index === 0 ? firstEndPx : start + thickness
        const clippedTop = Math.max(top, topPx + start)
        const clippedBottom = Math.min(bottom, topPx + finish)
        if (clippedTop < clippedBottom) fill(left, clippedTop, right - left, clippedBottom - clippedTop)
    }
}

export function paintLogMinimapPreview (context, rows, coordinates, { width, height, textColumns, wrap, cache }) {
    const frame = cache.beginFrame(textColumns, wrap)
    const fill = (x, y, w, h) => context.fillRect(x, y, w, h)
    for (const row of rows) {
        const columns = resolveLogMinimapGroupColumns(textColumns, row.line._logGroup)
        const outline = frame.outlineFor(row.line, columns)
        const color = resolveLogMinimapColor(row.line, row.issueLevel, outline?.markerType)
        if (context.fillStyle !== color) context.fillStyle = color
        forEachLogMinimapRect(row, coordinates, width, height, columns, outline?.spans ?? null, fill)
    }
    // Do not schedule endless retries if a window is larger than the cache itself.
    return frame.deferred && rows.length <= CACHE_SIZE
}
