/* global API_URL_PREFIX */
import request from '@/utils/request'

const AI_INTERACT_PREFIX = 'ai/api/user/interact/v1'

export async function getBuildPendingSessions (buildId) {
    if (!buildId) return null
    const res = await request.get(`${AI_INTERACT_PREFIX}/builds/${encodeURIComponent(buildId)}/pending`)
    return res?.data ?? null
}

export async function getTaskInteractSession (buildId, taskId, executeCount) {
    if (!buildId || !taskId) return null
    const params = {}
    if (executeCount !== undefined && executeCount !== null && executeCount !== '') {
        params.executeCount = executeCount
    }
    const res = await request.get(
        `${AI_INTERACT_PREFIX}/builds/${encodeURIComponent(buildId)}/tasks/${encodeURIComponent(taskId)}/session`,
        { params }
    )
    return res?.data ?? null
}

export async function getInteractSessionDetail (sessionId) {
    if (!sessionId) return null
    const res = await request.get(`${AI_INTERACT_PREFIX}/sessions/${encodeURIComponent(sessionId)}`)
    return res?.data ?? null
}

export async function submitInteractCard (sessionId, cardId, answer) {
    const res = await request.post(
        `${AI_INTERACT_PREFIX}/sessions/${encodeURIComponent(sessionId)}/cards/${encodeURIComponent(cardId)}/submit`,
        {
            answer,
            channel: 'PLATFORM_CARD'
        }
    )
    return res?.data ?? null
}

export async function sendInteractSteer (sessionId, message) {
    const res = await request.post(
        `${AI_INTERACT_PREFIX}/sessions/${encodeURIComponent(sessionId)}/steer`,
        { message }
    )
    return res?.data ?? null
}

export async function stopInteractSession (sessionId, reason) {
    const payload = reason ? { reason } : {}
    const res = await request.post(
        `${AI_INTERACT_PREFIX}/sessions/${encodeURIComponent(sessionId)}/stop`,
        payload
    )
    return res?.data ?? null
}

function buildUiStreamUrl (buildId, taskId, executeCount) {
    const base = String(API_URL_PREFIX || '/ms').replace(/\/+$/, '')
    const query = executeCount !== undefined && executeCount !== null && executeCount !== ''
        ? `?executeCount=${encodeURIComponent(executeCount)}`
        : ''
    return `${base}/${AI_INTERACT_PREFIX}/builds/${encodeURIComponent(buildId)}`
        + `/tasks/${encodeURIComponent(taskId)}/ui-stream${query}`
}

function parseSseBlock (rawBlock) {
    const lines = rawBlock.split(/\r?\n/)
    let id = ''
    let event = 'message'
    const dataLines = []
    lines.forEach(line => {
        if (!line || line.startsWith(':')) return
        const colonIdx = line.indexOf(':')
        const field = colonIdx >= 0 ? line.slice(0, colonIdx) : line
        let value = colonIdx >= 0 ? line.slice(colonIdx + 1) : ''
        if (value.startsWith(' ')) value = value.slice(1)
        if (field === 'id') id = value
        else if (field === 'event') event = value
        else if (field === 'data') dataLines.push(value)
    })
    if (!dataLines.length) return null
    const rawData = dataLines.join('\n')
    let parsed = rawData
    try {
        parsed = JSON.parse(rawData)
    } catch (_) {
        // keep raw text for non-json sse event
    }
    return { id, event, data: parsed }
}

/**
 * 订阅单任务双向 UI SSE 流（支持 Last-Event-ID 断线续传与自动重连）。
 * 返回关闭函数 close()。
 */
export function subscribeTaskUiStream ({
    buildId,
    taskId,
    executeCount,
    projectId,
    initialLastEventId = 0,
    onEvent,
    onStatusChange
}) {
    let closed = false
    let lastEventId = Number(initialLastEventId) || 0
    let reconnectAttempt = 0
    let reconnectTimer = null
    let activeController = null

    const emitStatus = status => {
        if (typeof onStatusChange === 'function') onStatusChange(status)
    }

    const scheduleReconnect = () => {
        if (closed) return
        reconnectAttempt += 1
        const delayMs = Math.min(1000 * Math.pow(2, reconnectAttempt - 1), 8000)
        emitStatus('reconnecting')
        reconnectTimer = setTimeout(() => {
            reconnectTimer = null
            connect()
        }, delayMs)
    }

    const connect = async () => {
        if (closed) return
        const controller = new AbortController()
        activeController = controller
        const headers = { Accept: 'text/event-stream' }
        if (projectId) headers['X-DEVOPS-PROJECT-ID'] = projectId
        if (lastEventId > 0) headers['Last-Event-ID'] = String(lastEventId)

        try {
            const response = await fetch(buildUiStreamUrl(buildId, taskId, executeCount), {
                method: 'GET',
                credentials: 'include',
                headers,
                signal: controller.signal
            })
            if (closed) return
            if (!response.ok || !response.body) {
                if ([401, 403, 404].includes(response.status)) {
                    emitStatus('disconnected')
                    return
                }
                scheduleReconnect()
                return
            }

            reconnectAttempt = 0
            emitStatus('connected')
            const reader = response.body.getReader()
            const decoder = new TextDecoder('utf-8')
            let buffer = ''

            while (!closed) {
                const { done, value } = await reader.read()
                if (done) break
                buffer += decoder.decode(value, { stream: true })
                const chunks = buffer.split(/\r?\n\r?\n/)
                buffer = chunks.pop() || ''
                chunks.forEach(chunk => {
                    const msg = parseSseBlock(chunk)
                    if (!msg) return
                    const seqNum = Number(msg.id || msg.data?.seq)
                    if (Number.isFinite(seqNum) && seqNum > lastEventId) {
                        lastEventId = seqNum
                    }
                    if (typeof onEvent === 'function') onEvent(msg)
                })
            }

            if (!closed) scheduleReconnect()
        } catch (err) {
            if (closed || err?.name === 'AbortError') return
            scheduleReconnect()
        }
    }

    connect()

    return () => {
        closed = true
        if (reconnectTimer) {
            clearTimeout(reconnectTimer)
            reconnectTimer = null
        }
        if (activeController) {
            activeController.abort()
            activeController = null
        }
    }
}
