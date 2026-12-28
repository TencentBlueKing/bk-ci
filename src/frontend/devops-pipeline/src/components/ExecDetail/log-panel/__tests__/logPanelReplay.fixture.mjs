import { setTimeout as waitFor } from 'node:timers/promises'

const LEVELS = ['INFO', 'WARN', 'ERROR', 'DEBUG']
const DELAYS = { latest: 350, before: 900, after: 250 }
const TIMESTAMP = /^(\d{4}-\d\d-\d\d) (\d\d:\d\d:\d\d):(\d{3}) : /
const SEVERITY = /^\s*(?:##)?\[?(error|warning|warn|debug)(?:\]|:\s*)/i

function parseUnityLog (input) {
    const lines = input.replace(/^\uFEFF/, '').split(/\r?\n/)
    if (lines.at(-1) === '') lines.pop()
    let timestamp = 0
    return lines.map((line, index) => {
        const prefix = TIMESTAMP.exec(line)
        const parsed = prefix && Date.parse(`${prefix[1]}T${prefix[2]}.${prefix[3]}Z`)
        if (Number.isFinite(parsed)) timestamp = parsed
        const message = prefix ? line.slice(prefix[0].length) : line
        const severity = SEVERITY.exec(message)?.[1].toUpperCase()
        return { lineNo: index + 1, timestamp, message, level: severity === 'WARNING' ? 'WARN' : (severity || 'INFO') }
    })
}

function firstAtOrAfter (logs, lineNo) {
    let lo = 0
    let hi = logs.length
    while (lo < hi) {
        const mid = Math.floor((lo + hi) / 2)
        if (logs[mid].lineNo < lineNo) lo = mid + 1
        else hi = mid
    }
    return lo
}

export function createLogPanelReplay (input, { now = () => performance.now(), tailLines, linesPerTick = 200 } = {}) {
    const rows = parseUnityLog(input)
    if (!rows.length) throw new Error('The Unity replay log is empty')
    const reserved = tailLines ?? Math.min(24000, Math.max(0, rows.length - 1000))
    const initialCount = Math.max(1, rows.length - reserved)
    const levelViews = new Map()
    let startedAt

    return url => {
        const direction = url.pathname.split('/').at(-1)
        const query = url.searchParams
        const buildId = decodeURIComponent(url.pathname.split('/').at(-2))
        const requestedSize = Number(query.get('pageSize') ?? 1000)
        const pageSize = Number.isInteger(requestedSize) ? Math.max(1, Math.min(1000, requestedSize)) : 1000
        const requestedLevels = query.get('levels')?.toUpperCase().split(',').map(level => level.trim()) ?? []
        const levels = LEVELS.filter(level => requestedLevels.includes(level))
        const selected = levels.length ? levels : LEVELS
        const key = selected.join(',')
        if (!levelViews.has(key)) {
            levelViews.set(key, selected.length === LEVELS.length ? rows : rows.filter(row => selected.includes(row.level)))
        }
        const matching = levelViews.get(key)
        const currentTime = now()
        startedAt ??= currentTime
        const published = Math.min(rows.length, initialCount + Math.floor((currentTime - startedAt) / 1000) * linesPerTick)
        const matchedTotal = firstAtOrAfter(matching, published + 1)
        const finished = published === rows.length

        let start = 0
        let end = matchedTotal
        if (direction === 'after') {
            start = Math.min(end, firstAtOrAfter(matching, Number(query.get('startLineNo')) + 1))
            end = Math.min(end, start + pageSize)
        } else {
            if (direction === 'before') {
                end = Math.min(end, firstAtOrAfter(matching, Number(query.get('endLineNo'))))
            }
            start = Math.max(0, end - pageSize)
        }
        // Keep the exclusive cursor on the first storage row, even if the build clock went backwards.
        // The panel already sorts incoming rows for display by timestamp.
        const logs = matching.slice(start, end)
        return {
            status: 0,
            data: {
                buildId,
                cleaned: false,
                status: direction === 'latest' && !logs.length ? 1 : 0,
                logs,
                startLineNo: logs[0]?.lineNo ?? null,
                endLineNo: logs.at(-1)?.lineNo ?? null,
                matchedTotal: direction === 'latest' ? matchedTotal : 0,
                finished,
                hasBefore: logs.length > 0 && (direction === 'after' || start > 0),
                hasAfter: direction === 'before' || end < matchedTotal || !finished,
                levels: selected
            }
        }
    }
}

function showReplayLoadedCount ({ origin, buildPath }) {
    const bodySelector = '.step-log-body'
    const countClass = 'log-panel-replay-loaded-count'
    const watched = new WeakSet()

    function attachCount (body) {
        const panel = body.parentElement?.__vue__
        if (!Array.isArray(panel?.logs)) return

        function updateCount () {
            const currentBody = panel.$el.querySelector(`:scope > ${bodySelector}`)
            if (!currentBody) return
            let count = currentBody.querySelector(`:scope > .${countClass}`)
            const { pathname } = window.location
            if (window.location.origin !== origin || (pathname !== buildPath && !pathname.startsWith(`${buildPath}/`))) {
                count?.remove()
                return
            }
            if (!count) {
                count = document.createElement('div')
                count.className = countClass
                Object.assign(count.style, { flex: '0 0 auto', padding: '4px 20px', color: '#979ba5', fontSize: '12px', lineHeight: '20px' })
                currentBody.prepend(count)
            }
            const text = `已加载 ${panel.logs.length} 行日志`
            if (count.textContent !== text) count.textContent = text
        }

        if (!watched.has(panel)) {
            watched.add(panel)
            // Watch merged raw rows, not the folded/virtual rows displayed by LogLinesView.
            panel.$watch(() => [panel.logs.length, panel.$route?.path], updateCount)
        }
        updateCount()
    }

    new MutationObserver(records => {
        for (const { target, addedNodes } of records) {
            if (!addedNodes.length || target.closest?.('.lp-lines-wrap')) continue
            for (const node of addedNodes) {
                if (!(node instanceof Element)) continue
                if (node.matches(bodySelector)) attachCount(node)
                else node.querySelectorAll(bodySelector).forEach(attachCount)
            }
        }
    }).observe(document, { childList: true, subtree: true })
}

export async function installLogPanelReplay (context, { buildUrl, input, wait = waitFor, onResponse = () => {} }) {
    const target = new URL(buildUrl)
    const match = target.pathname.match(/^\/(?:console\/)?pipeline\/([^/]+\/[^/]+)\/detail\/([^/]+)(?:\/|$)/)
    if (!match) throw new Error('Expected a pipeline build detail URL')
    const endpoint = `/ms/log/api/user/log/panels/${match[1]}/${match[2]}/`
    const replay = createLogPanelReplay(input)
    await context.addInitScript(showReplayLoadedCount, { origin: target.origin, buildPath: match[0].replace(/\/$/, '') })
    await context.route('**/log/api/user/log/panels/**', async route => {
        const request = route.request()
        const url = new URL(request.url())
        const direction = url.pathname.slice(endpoint.length)
        if (url.origin !== target.origin || !url.pathname.startsWith(endpoint)
            || !Object.hasOwn(DELAYS, direction) || request.method() !== 'GET') return route.fallback()

        await wait(DELAYS[direction])
        const json = replay(url)
        await route.fulfill({ json })
        onResponse(direction, url.searchParams, json.data)
    })
}
