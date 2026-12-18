import test from 'node:test'
import assert from 'node:assert/strict'
import { RealtimeConnection, createRefreshTask } from './realtime.js'
import { watchRealtime } from './bridge.js'

function browser (t) {
    const oldWindow = globalThis.window
    const oldDocument = globalThis.document
    const oldNavigator = Object.getOwnPropertyDescriptor(globalThis, 'navigator')
    const oldWebSocket = globalThis.WebSocket
    const window = new EventTarget()
    window.location = { href: 'https://ci.example.test/console', origin: 'https://ci.example.test' }
    window.parent = window
    const document = new EventTarget()
    document.hidden = false
    document.referrer = ''
    class Socket {
        static OPEN = 1
        static instances = []
        constructor (url) { this.url = url; this.readyState = 1; this.sent = []; Socket.instances.push(this) }
        send (value) { this.sent.push(JSON.parse(value)) }
        close () { this.readyState = 3 }
        receive (frame) { this.onmessage?.({ data: JSON.stringify({ v: 2, ...frame }) }) }
    }
    Object.assign(globalThis, { window, document, WebSocket: Socket })
    Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { onLine: true } })
    const cleanups = []
    t.cleanup = callback => cleanups.push(callback)
    t.after(() => {
        cleanups.forEach(cleanup => cleanup())
        globalThis.window = oldWindow
        globalThis.document = oldDocument
        globalThis.WebSocket = oldWebSocket
        if (oldNavigator) Object.defineProperty(globalThis, 'navigator', oldNavigator)
        else delete globalThis.navigator
    })
    return { Socket, document, window }
}

const flush = () => new Promise(resolve => setImmediate(resolve))

test('shared topics bind once and reconcile once per subscription generation', t => {
    const { Socket } = browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'setInterval', 'Date'], now: 100000 })
    const connection = new RealtimeConnection()
    t.cleanup(() => connection.dispose())
    const events = []
    const first = connection.subscribe(['ps:p:a'], type => events.push(type))
    const second = connection.subscribe(['ps:p:a'], () => {})
    assert.equal(Socket.instances.length, 1)
    const socket = Socket.instances[0]
    socket.receive({ op: 'hello', heartbeatInterval: 30000 })
    assert.equal(socket.sent.length, 1)
    const request = socket.sent[0]
    socket.receive({ op: 'sub_ack', requestId: request.requestId, generation: request.generation, accepted: ['ps:p:a'] })
    assert.deepEqual(events.splice(0), ['sync'])
    socket.receive({ op: 'invalidate', topic: 'ps:p:a', generation: 'stale' })
    assert.equal(events.length, 0)
    socket.receive({ op: 'invalidate', topic: 'ps:p:a', generation: request.generation })
    assert.deepEqual(events, ['invalidate'])
    // 模拟异常断线重连：重连 sub_ack 应触发一次 sync 补偿
    socket.onclose()
    assert.deepEqual(events, ['invalidate', 'polling'])
    t.mock.timers.tick(5000)
    assert.equal(Socket.instances.length, 2)
    const reconnected = Socket.instances[1]
    reconnected.receive({ op: 'hello', heartbeatInterval: 30000 })
    const resub = reconnected.sent[0]
    reconnected.receive({ op: 'sub_ack', requestId: resub.requestId, generation: resub.generation, accepted: ['ps:p:a'] })
    assert.deepEqual(events, ['invalidate', 'polling', 'sync'])
    first()
    assert.equal(reconnected.sent.length, 1)
    second()
    assert.equal(reconnected.sent[1].op, 'unsub')
})

test('late observers reconcile an accepted topic without subscribing twice', t => {
    const { Socket } = browser(t)
    const connection = new RealtimeConnection()
    t.cleanup(() => connection.dispose())
    const topic = 'ph:p:a'
    connection.subscribe([topic], () => {})
    const socket = Socket.instances[0]
    socket.receive({ op: 'hello' })
    const { requestId, generation } = socket.sent[0]
    socket.receive({ op: 'sub_ack', requestId, generation, accepted: [topic] })
    const events = []
    connection.subscribe([topic], (type, key) => events.push([type, key]))
    assert.deepEqual(events, [['sync', topic]])
    assert.equal(socket.sent.length, 1)
})

test('missing hello enters fallback before the regular heartbeat deadline', t => {
    browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'setInterval', 'Date'], now: 100000 })
    const connection = new RealtimeConnection()
    t.cleanup(() => connection.dispose())
    const events = []
    connection.subscribe(['ph:p:a'], type => events.push(type))
    t.mock.timers.tick(15000)
    assert.deepEqual(events, ['polling'])
})

test('128 list topics subscribe and unsubscribe in four bounded batches', t => {
    const { Socket } = browser(t)
    const connection = new RealtimeConnection()
    t.cleanup(() => connection.dispose())
    const unsub = connection.subscribe(Array.from({ length: 128 }, (_, index) => `ps:p:p${index}`), () => {})
    Socket.instances[0].receive({ op: 'hello' })
    assert.equal(Socket.instances[0].sent.length, 4)
    assert.ok(Socket.instances[0].sent.every(frame => frame.op === 'sub' && frame.topics.length === 32))
    unsub()
    const unsubFrames = Socket.instances[0].sent.slice(4)
    assert.equal(unsubFrames.length, 4)
    assert.ok(unsubFrames.every(frame => frame.op === 'unsub' && frame.topics.length === 32))
})

test('returning from background or offline reconciles after the new subscription is accepted', t => {
    const { Socket, document } = browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'setInterval', 'Date'], now: 100000 })
    const connection = new RealtimeConnection()
    t.cleanup(() => connection.dispose())
    const events = []
    connection.subscribe(['ps:p:a'], type => events.push(type))
    const first = Socket.instances[0]
    first.receive({ op: 'hello', heartbeatInterval: 30000 })
    first.receive({ op: 'sub_ack', requestId: first.sent[0].requestId, generation: first.sent[0].generation, accepted: ['ps:p:a'] })
    document.hidden = true
    document.dispatchEvent(new Event('visibilitychange'))
    t.mock.timers.tick(61000)
    document.hidden = false
    document.dispatchEvent(new Event('visibilitychange'))
    assert.equal(Socket.instances.length, 2)
    const second = Socket.instances[1]
    second.receive({ op: 'hello', heartbeatInterval: 30000 })
    second.receive({ op: 'sub_ack', requestId: second.sent[0].requestId, generation: second.sent[0].generation, accepted: ['ps:p:a'] })
    assert.deepEqual(events, ['sync', 'polling', 'sync'])
    window.dispatchEvent(new Event('offline'))
    window.dispatchEvent(new Event('online'))
    const third = Socket.instances[2]
    third.receive({ op: 'hello' })
    assert.equal(events.at(-1), 'polling')
    third.receive({ ...third.sent[0], op: 'sub_ack', accepted: ['ps:p:a'] })
    assert.deepEqual(events, ['sync', 'polling', 'sync', 'polling', 'sync'])
})

test('disabled v2 and oversized lists stay on the legacy route without opening a socket', t => {
    const { window, Socket } = browser(t)
    window.BK_CI_WEBSOCKET_V2 = false
    assert.equal(watchRealtime({ topics: ['ps:p:a'] }), null)
    window.BK_CI_WEBSOCKET_V2 = true
    assert.equal(watchRealtime({ topics: Array.from({ length: 129 }, (_, i) => `ps:p:${i}`) }), null)
    assert.equal(Socket.instances.length, 0)
})

test('iframe waits for ready, falls back on timeout or reset and ignores stale replies', t => {
    const { window } = browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'Date'], now: 100000 })
    const sent = []
    window.parent = { postMessage: message => sent.push(message) }
    const reply = (op, clientId) => window.dispatchEvent(Object.assign(new Event('message'), {
        source: window.parent,
        origin: window.location.origin,
        data: { namespace: sent[0].namespace, op, clientId, epoch: 'epoch' }
    }))
    const events = []
    const subscribe = () => watchRealtime({
        topics: ['ps:p:a'],
        onReady: () => events.push('ready'),
        onFallback: () => events.push('fallback')
    })
    const first = subscribe()
    const oldId = sent[0].clientId
    assert.deepEqual(events, [])
    t.mock.timers.tick(4000)
    reply('ready', oldId)
    assert.deepEqual(events, ['fallback'])
    assert.equal(sent.length, 1)
    const next = subscribe()
    const id = sent.at(-1).clientId
    assert.notEqual(id, oldId)
    reply('ready', oldId)
    reply('ready', id)
    reply('ready', id)
    t.mock.timers.tick(5000)
    assert.deepEqual(sent.map(message => message.op), ['hello', 'hello', 'subscribe'])
    assert.deepEqual(events, ['fallback', 'ready'])
    reply('reset', id)
    assert.deepEqual(events, ['fallback', 'ready', 'fallback'])
    first.dispose()
    next.dispose()
    const canceled = subscribe()
    canceled.dispose()
    t.mock.timers.tick(5000)
    assert.equal(events.length, 3)
})

test('one rejected topic cannot stop its siblings or reappear in full refreshes', async t => {
    browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'Date'], now: 100000 })
    const batches = []
    const task = createRefreshTask({ topics: ['a', 'b'], load: ids => batches.push(ids) })
    t.cleanup(() => task.dispose())
    task.refresh('sync', 'a')
    task.refresh('forbidden', 'b')
    t.mock.timers.tick(100)
    await flush()
    task.refresh('invalidate', 'a')
    task.refresh('invalidate', 'b')
    t.mock.timers.tick(1000)
    await flush()
    task.refresh()
    t.mock.timers.tick(1000)
    await flush()
    assert.deepEqual(batches, [['a'], ['a'], ['a']])
})

test('only unavailable topics poll, and recovery cancels fallback', async t => {
    browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'Date'], now: 100000 })
    const batches = []
    const task = createRefreshTask({ topics: ['a', 'b'], load: ids => batches.push(ids), pollingInterval: 5000 })
    t.cleanup(() => task.dispose())
    task.refresh('polling', 'a')
    t.mock.timers.tick(6000)
    await flush()
    t.mock.timers.tick(6000)
    await flush()
    task.refresh('sync', 'a')
    t.mock.timers.tick(1000)
    await flush()
    t.mock.timers.tick(120000)
    assert.deepEqual(batches, [['a'], ['a'], ['a']])
})

test('unavailable topics keep probing after retries and stop probing on sync', async t => {
    browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'Date'], now: 100000 })
    let calls = 0
    const task = createRefreshTask({
        topics: ['a'], maxRetries: 1, pollingInterval: 1000,
        load: () => { if (++calls <= 2) throw new Error('503') }
    })
    t.cleanup(() => task.dispose())
    task.refresh('polling', 'a')
    for (const delay of [1500, 1500, 45000]) {
        t.mock.timers.tick(delay)
        await flush()
    }
    assert.equal(calls, 2)
    t.mock.timers.tick(30000)
    await flush()
    assert.equal(calls, 3)
    task.refresh('sync', 'a')
    t.mock.timers.tick(1500)
    await flush()
    t.mock.timers.tick(120000)
    assert.equal(calls, 4)
})

test('dirty during a snapshot triggers one trailing query, never concurrent queries', async t => {
    browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'setInterval', 'Date'], now: 100000 })
    let calls = 0
    let complete
    const applied = []
    const task = createRefreshTask({
        load: () => { calls++; return new Promise(resolve => { complete = resolve }) },
        apply: value => applied.push(value),
        interval: 1000,
        immediate: true
    })
    t.cleanup(() => task.dispose())
    t.mock.timers.tick(0)
    assert.equal(calls, 1)
    task.refresh()
    task.refresh()
    t.mock.timers.tick(5000)
    assert.equal(calls, 1)
    complete('first')
    await flush()
    t.mock.timers.tick(0)
    assert.equal(calls, 2)
    task.dispose()
    complete('stale')
    await flush()
    assert.deepEqual(applied, ['first'])
})

test('idle task does not query on mount when immediate is false and passes dirty topics', async t => {
    browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'setInterval', 'Date'], now: 100000 })
    const batches = []
    const task = createRefreshTask({
        load: async topics => { batches.push(topics); return batches.length },
        pollingInterval: 5000
    })
    t.cleanup(() => task.dispose())
    t.mock.timers.tick(120000)
    await flush()
    assert.equal(batches.length, 0)
    task.refresh('invalidate', 'ps:p:p1')
    task.refresh('invalidate', 'ps:p:p2')
    t.mock.timers.tick(0)
    await flush()
    assert.deepEqual(batches, [['ps:p:p1', 'ps:p:p2']])
    t.mock.timers.tick(120000)
    await flush()
    assert.equal(batches.length, 1)
    task.refresh('sync')
    t.mock.timers.tick(1000)
    await flush()
    assert.deepEqual(batches, [['ps:p:p1', 'ps:p:p2'], null])
})

test('transient errors stop after maxRetries instead of polling forever', async t => {
    browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'setInterval', 'Date'], now: 100000 })
    let calls = 0
    const task = createRefreshTask({
        load: async () => { calls++; throw new Error('boom') },
        pollingInterval: 1000,
        maxRetries: 2,
        immediate: true
    })
    t.cleanup(() => task.dispose())
    t.mock.timers.tick(0)
    await flush()
    assert.equal(calls, 1)
    t.mock.timers.tick(5000)
    await flush()
    assert.equal(calls, 2)
    t.mock.timers.tick(10000)
    await flush()
    assert.equal(calls, 3)
    t.mock.timers.tick(600000)
    await flush()
    assert.equal(calls, 3)
})

test('permission errors stop polling for all supported request wrappers', async t => {
    browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'setInterval', 'Date'], now: 100000 })
    let calls = 0
    const task = createRefreshTask({ load: async () => { calls++; throw { code: 403 } }, immediate: true })
    t.cleanup(() => task.dispose())
    t.mock.timers.tick(0)
    await flush()
    task.refresh('invalidate')
    t.mock.timers.tick(120000)
    await flush()
    assert.equal(calls, 1)
})

test('returning without a socket event reconciles once and excludes denied rows', async t => {
    const { document, window } = browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'Date'], now: 100000 })
    const batches = []
    const task = createRefreshTask({ topics: ['a', 'b'], load: ids => batches.push(ids) })
    t.cleanup(() => task.dispose())
    task.refresh('forbidden', 'b')
    document.hidden = true
    document.dispatchEvent(new Event('visibilitychange'))
    document.hidden = false
    document.dispatchEvent(new Event('visibilitychange'))
    window.dispatchEvent(new Event('online'))
    t.mock.timers.tick(100)
    await flush()
    t.mock.timers.tick(60000)
    assert.deepEqual(batches, [['a']])
})

test('a terminal event during a failing request bypasses the old retry delay', async t => {
    browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'Date'], now: 100000 })
    const batches = []
    const task = createRefreshTask({
        topics: ['a'],
        load: async ids => {
            batches.push(ids)
            if (batches.length === 1) throw new Error('transient')
        }
    })
    t.cleanup(() => task.dispose())
    task.refresh('invalidate', 'a')
    t.mock.timers.tick(0)
    task.refresh('invalidate', 'a')
    await flush()
    t.mock.timers.tick(1000)
    await flush()
    assert.deepEqual(batches, [['a'], ['a']])
})

test('offline and hidden pages defer pending refresh until visible', async t => {
    const { document } = browser(t)
    t.mock.timers.enable({ apis: ['setTimeout', 'setInterval', 'Date'], now: 100000 })
    const batches = []
    document.hidden = true
    const task = createRefreshTask({ load: async topics => { batches.push(topics) } })
    t.cleanup(() => task.dispose())
    task.refresh('invalidate', 'ps:p:p1')
    t.mock.timers.tick(30000)
    await flush()
    assert.equal(batches.length, 0)
    document.hidden = false
    document.dispatchEvent(new Event('visibilitychange'))
    t.mock.timers.tick(0)
    await flush()
    assert.deepEqual(batches, [['ps:p:p1']])
})
