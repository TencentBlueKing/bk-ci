import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'

test('Stream reconnect registers only the current page and refreshes it once', t => {
    t.mock.timers.enable({ apis: ['setTimeout'] })
    const source = readFileSync(new URL('../websocket.js', import.meta.url), 'utf8')
        .replace(/^import .*$/gm, '')
        .replace(/^const Stomp = .*$/gm, '')
        .replace('export default new StreamWebSocket()', 'return new StreamWebSocket()')
    const clients = []
    const pages = []
    let refreshes = 0
    const stomp = {
        over () {
            const client = {
                connect (_, ready, failure) {
                    this.open = () => { this.connected = true; ready() }
                    this.fail = () => { this.connected = false; failure() }
                },
                subscribe () {},
                disconnect () { this.connected = false },
                send (destination, headers, body) {
                    if (destination === '/app/changePage') pages.push(JSON.parse(body).page)
                }
            }
            clients.push(client)
            return client
        }
    }
    const window = new EventTarget()
    const register = { refreshTasks: { history: { refresh: () => refreshes++ } } }
    const create = new Function('window', 'navigator', 'SockJS', 'Stomp', 'WEBSOCKET_URL_PREFIX',
        'store', 'register', 'getWSpath', source)
    const ws = create(window, { onLine: true }, class {}, stomp, '', { state: { projectId: 'p' } }, register, p => p)
    const route = path => ({ path, meta: { websocket: true } })
    ws.changeRoute(route('/history'))
    clients[0].open()
    assert.equal(refreshes, 0)
    clients[0].fail()
    t.mock.timers.tick(3000)
    ws.changeRoute(route('/detail'))
    clients[1].open()
    assert.deepEqual(pages, ['/history', '/detail'])
    assert.equal(refreshes, 1)
    window.dispatchEvent(new Event('offline'))
    ws.changeRoute({ path: '/home', meta: {} })
    window.dispatchEvent(new Event('online'))
    clients[2].open()
    assert.equal(pages.length, 2)
    assert.equal(refreshes, 1)
})
