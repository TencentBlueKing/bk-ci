export const BRIDGE = 'bk-ci:websocket:v2'

const makeId = () => `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`
const jitter = (delay) => delay * (0.8 + Math.random() * 0.4)

export class RealtimeConnection {
    constructor (options = {}) {
        this.options = options
        this.topics = new Map()
        this.pending = new Map()
        this.socket = null
        this.ready = false
        this.retry = 0
        this.disposed = false
        this.hiddenTimer = null
        this.hidden = false
        this.lastSeen = 0
        this.heartbeat = 30000
        this.onVisibility = () => {
            clearTimeout(this.hiddenTimer)
            if (document.hidden) {
                this.hiddenTimer = setTimeout(() => { this.hidden = true; this.disconnect() }, 60000)
            } else {
                this.hidden = false
                this.connect()
            }
        }
        this.onOnline = () => { this.retry = 0; this.connect() }
        this.onOffline = () => this.disconnect()
        document.addEventListener('visibilitychange', this.onVisibility)
        window.addEventListener('online', this.onOnline)
        window.addEventListener('offline', this.onOffline)
        this.watchdog = setInterval(() => {
            const timeout = this.ready ? this.heartbeat * 2 : 15000
            if (this.socket && Date.now() - this.lastSeen >= timeout) this.disconnect(!document.hidden)
            for (const [id, request] of this.pending) {
                if (Date.now() - request.time > 15000) {
                    this.pending.delete(id)
                    this.disconnect(!document.hidden)
                    break
                }
            }
        }, 5000)
    }

    subscribe (topics, callback) {
        const unique = [...new Set(topics)].slice(0, 128)
        if (!this.topics.size && this.socket && unique[0]?.split(':')[1] !== this.projectId) this.disconnect()
        const added = []
        unique.forEach(topic => {
            let entry = this.topics.get(topic)
            if (!entry) {
                entry = { callbacks: new Set(), generation: makeId(), accepted: false }
                this.topics.set(topic, entry)
                added.push(topic)
            }
            entry.callbacks.add(callback)
            // 复用已生效的订阅时不会再有 sub_ack，新观察者仍需补齐首屏快照。
            if (entry.accepted) {
                try { callback('sync', topic) } catch (_) { /* isolate subscribers */ }
            }
        })
        clearTimeout(this.idleTimer)
        if (this.ready && added.length) this.sendTopics('sub', added)
        this.connect()
        return () => {
            const removed = []
            unique.forEach(topic => {
                const entry = this.topics.get(topic)
                if (!entry) return
                entry.callbacks.delete(callback)
                if (!entry.callbacks.size) removed.push(topic)
            })
            if (removed.length && this.ready) this.sendTopics('unsub', removed)
            removed.forEach(topic => this.topics.delete(topic))
            if (!this.topics.size) this.idleTimer = setTimeout(() => this.disconnect(), 1000)
        }
    }

    connect () {
        if (this.disposed || this.hidden || !navigator.onLine || !this.topics.size || this.socket) return
        clearTimeout(this.retryTimer)
        const endpoint = new URL(this.options.url || '/websocket/ws/v2', window.location.href)
        endpoint.protocol = endpoint.protocol === 'https:' ? 'wss:' : 'ws:'
        const project = [...this.topics.keys()][0]?.split(':')[1]
        this.projectId = project
        if (project) endpoint.searchParams.set('projectId', project)
        let socket
        try { socket = new WebSocket(endpoint.href) } catch (_) { this.disconnect(true); return }
        this.socket = socket
        this.lastSeen = Date.now()
        socket.onmessage = event => {
            if (this.socket !== socket) return
            try { this.handle(JSON.parse(event.data)) } catch (_) { this.disconnect(true) }
        }
        socket.onerror = () => { if (this.socket === socket) this.disconnect(true) }
        socket.onclose = () => {
            if (this.socket !== socket) return
            this.socket = null
            this.ready = false
            this.pending.clear()
            this.topics.forEach(entry => {
                entry.accepted = false
            })
            this.notifyAll('polling')
            this.scheduleRetry()
        }
    }

    handle (frame) {
        if (frame.v !== 2) return
        this.lastSeen = Date.now()
        if (frame.op === 'hello') {
            this.ready = true
            this.retry = 0
            this.heartbeat = Math.max(1000, Number(frame.heartbeatInterval) || 30000)
            this.sendTopics('sub', [...this.topics.keys()])
        } else if (frame.op === 'ping') {
            this.send({ op: 'pong', nonce: frame.nonce })
        } else if (frame.op === 'sub_ack') {
            const request = this.pending.get(frame.requestId)
            if (!request || request.generation !== frame.generation) return
            this.pending.delete(frame.requestId)
            for (const topic of frame.accepted || []) {
                const entry = this.topics.get(topic)
                if (entry?.generation === frame.generation && !entry.accepted) {
                    entry.accepted = true
                    // 只在订阅生效后补查，覆盖首屏快照与订阅之间、以及断开期间的变化。
                    this.notify(topic, 'sync')
                }
            }
            Object.entries(frame.rejected || {}).forEach(([topic, code]) => {
                if (request.topics.includes(topic) && this.topics.get(topic)?.generation === frame.generation) {
                    this.notify(topic, code === 'FORBIDDEN' ? 'forbidden' : 'polling')
                }
            })
        } else if (frame.op === 'invalidate') {
            if (this.topics.get(frame.topic)?.generation === frame.generation) this.notify(frame.topic, 'invalidate')
        } else if (frame.op === 'resync_required') {
            this.topics.forEach((entry, topic) => {
                if (entry.accepted) this.notify(topic, 'sync')
            })
        } else if (frame.op === 'error' && frame.code === 'FORBIDDEN') {
            this.notify(frame.topic, 'forbidden')
        } else if (frame.op === 'draining') {
            this.disconnect(true)
        }
    }

    sendTopics (op, topics) {
        const groups = new Map()
        const generation = makeId()
        topics.forEach(topic => {
            const entry = this.topics.get(topic)
            if (!entry) return
            if (op === 'sub') entry.generation = generation
            if (!groups.has(entry.generation)) groups.set(entry.generation, [])
            groups.get(entry.generation).push(topic)
        })
        groups.forEach((values, generation) => {
            for (let index = 0; index < values.length; index += 32) {
                const requestId = makeId()
                if (op === 'sub') this.pending.set(requestId, { time: Date.now(), generation, topics: values.slice(index, index + 32) })
                this.send({ op, requestId, generation, topics: values.slice(index, index + 32) })
            }
        })
    }

    send (frame) {
        if (this.socket?.readyState === WebSocket.OPEN) this.socket.send(JSON.stringify({ v: 2, ...frame }))
    }

    notify (topic, type) {
        this.topics.get(topic)?.callbacks.forEach(callback => {
            try { callback(type, topic) } catch (_) { /* isolate subscribers */ }
        })
    }

    notifyAll (type) { this.topics.forEach((_, topic) => this.notify(topic, type)) }

    scheduleRetry () {
        clearTimeout(this.retryTimer)
        if (!this.disposed && !this.hidden && navigator.onLine && this.topics.size) {
            this.retryTimer = setTimeout(() => this.connect(), jitter(Math.min(60000, 1000 * 2 ** Math.min(this.retry++, 6))))
        }
    }

    disconnect (retry = false) {
        clearTimeout(this.retryTimer)
        const socket = this.socket
        if (!socket && !retry) return
        this.socket = null
        this.ready = false
        this.pending.clear()
        this.topics.forEach(entry => {
            entry.accepted = false
        })
        if (socket) {
            socket.onclose = null; socket.onerror = null; socket.close()
        }
        this.notifyAll('polling')
        if (retry) this.scheduleRetry()
    }

    dispose () {
        this.disposed = true
        this.disconnect()
        clearInterval(this.watchdog)
        clearTimeout(this.idleTimer)
        clearTimeout(this.hiddenTimer)
        document.removeEventListener('visibilitychange', this.onVisibility)
        window.removeEventListener('online', this.onOnline)
        window.removeEventListener('offline', this.onOffline)
        this.topics.clear()
    }
}

export function createRefreshTask ({
    topics = [],
    load,
    apply = () => {},
    onError = () => {},
    interval = 1000,
    pollingInterval = 15000,
    immediate = false,
    maxRetries = 3
}) {
    let disposed = false
    let dirty = 0
    let running = false
    let timer = null
    let lastStarted = 0
    let failureCount = 0
    let forbidden = false
    let fullRefresh = immediate
    const dirtyTopics = new Set()
    const denied = new Set()
    const unavailable = new Set()
    const schedule = (delay) => {
        if (disposed || forbidden || timer) return
        timer = setTimeout(run, Math.max(0, delay))
    }
    const run = async () => {
        timer = null
        if (disposed || forbidden || running) return
        if (document.hidden || !navigator.onLine) return
        const version = dirty
        const isFull = fullRefresh
        const batchTopics = isFull
            ? (denied.size ? topics.filter(topic => !denied.has(topic)) : null)
            : [...new Set([...dirtyTopics, ...unavailable])].filter(topic => !denied.has(topic))
        fullRefresh = false
        dirtyTopics.clear()
        if (batchTopics?.length === 0) return
        running = true
        lastStarted = Date.now()
        try {
            const result = await load(batchTopics)
            if (!disposed && !forbidden) apply(result, batchTopics)
            failureCount = 0
        } catch (error) {
            if (isFull) fullRefresh = true
            else batchTopics.forEach(topic => dirtyTopics.add(topic))
            failureCount++
            const statuses = [error?.status, error?.httpStatus, error?.response?.status, error?.code].map(Number)
            if (statuses.includes(401) || statuses.includes(403)) forbidden = true
            if (!disposed) onError(error)
        }
        running = false
        if (disposed || forbidden) return
        if (version !== dirty) {
            // 请求期间的新事件（尤其是重连确认）不应被上一轮失败的退避计时器阻塞。
            schedule(Math.max(0, interval - (Date.now() - lastStarted)))
        } else if (failureCount) {
            if (failureCount <= maxRetries) {
                schedule(jitter(Math.min(60000, pollingInterval * 2 ** Math.min(failureCount - 1, 3))))
            } else if (unavailable.size) {
                schedule(jitter(60000))
            }
        } else if (unavailable.size) {
            schedule(jitter(pollingInterval))
        }
    }
    const refresh = (type = 'invalidate', topic) => {
        if (disposed || forbidden || denied.has(topic)) return
        if (type === 'polling') {
            if (!topic || !topics.includes(topic)) return
            unavailable.add(topic)
            if (!running) schedule(jitter(failureCount > maxRetries ? 60000 : pollingInterval))
            return
        }
        if (type === 'forbidden') {
            if (topic) {
                denied.add(topic)
                dirtyTopics.delete(topic)
                unavailable.delete(topic)
                if (topics.some(value => !denied.has(value))) return
            }
            forbidden = true
            clearTimeout(timer)
            timer = null
            onError(Object.assign(new Error('Forbidden'), { status: 403 }))
            return
        }
        if (type === 'sync') unavailable.delete(topic)
        if (!topic) fullRefresh = true
        else dirtyTopics.add(topic)
        failureCount = 0
        dirty++
        clearTimeout(timer)
        timer = null
        // 同一列表的订阅确认可能分批到达，短暂合并后再静默回查。
        if (!running) schedule(Math.max(type === 'sync' ? 100 : 0, interval - (Date.now() - lastStarted)))
    }
    const visible = () => {
        if (document.hidden || !navigator.onLine) return
        // 短暂切后台时连接可能未断开，不能仅依赖重新订阅。只补查当前任务的订阅范围。
        if (topics.length) refresh()
        else if (fullRefresh || dirtyTopics.size) schedule(0)
    }
    document.addEventListener('visibilitychange', visible)
    window.addEventListener('online', visible)
    if (immediate) schedule(0)
    return {
        refresh,
        dispose () {
            disposed = true
            clearTimeout(timer)
            document.removeEventListener('visibilitychange', visible)
            window.removeEventListener('online', visible)
        }
    }
}

let connection
export function directConnection () {
    if (!connection) connection = new RealtimeConnection()
    return connection
}

export function closeRealtimeConnection () {
    connection?.disconnect()
}
