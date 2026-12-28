import assert from 'node:assert/strict'
import test from 'node:test'
import { normalizeLogPanelResponse } from '../logPanelAdapter.js'
import { createLogPanelReplay, installLogPanelReplay } from './logPanelReplay.fixture.mjs'

const buildUrl = 'http://127.0.0.1:8006/pipeline/project/pipeline-id/detail/build-id'
const endpoint = new URL('/ms/log/api/user/log/panels/project/pipeline-id/build-id/', buildUrl)
const input = [
    '2026-12-15 22:50:22:859 : 启动 Unity',
    '\tstack frame',
    '',
    '2026-12-15 22:50:22:865 : Warning: shader variant skipped',
    '2026-12-15 22:50:22:865 : output with trailing spaces  ',
    '2026-12-15 22:50:24:483 : [ERROR] compile failed',
    '2026-12-15 22:50:24:484 : shutdown'
].join('\r\n') + '\r\n'

function setup () {
    let time = 0
    const replay = createLogPanelReplay(input, { now: () => time, tailLines: 2, linesPerTick: 1 })
    return {
        advance: ms => {
            time += ms
        },
        get: (direction, query) => {
            const result = replay(new URL(direction + '?' + new URLSearchParams(query), endpoint))
            return normalizeLogPanelResponse(result, { direction })
        }
    }
}

test('Unity replay serves the latest page and older pages with exclusive cursors', () => {
    const { get } = setup()
    const latest = get('latest', { pageSize: 2 })
    assert.deepEqual(latest.logs.map(log => [log.lineNo, log.level, log.message]), [
        [4, 'WARN', 'Warning: shader variant skipped'],
        [5, 'INFO', 'output with trailing spaces  ']
    ])
    assert.equal(latest.matchedTotal, 5)
    assert.equal(latest.hasBefore, true)
    assert.equal(latest.finished, false)

    const before = get('before', { pageSize: 2, endLineNo: latest.startLineNo })
    assert.deepEqual(before.logs.map(log => [log.lineNo, log.message]), [[2, '\tstack frame'], [3, '']])
    assert.equal(before.logs[0].timestamp, Date.UTC(2026, 11, 15, 22, 50, 22, 859))
    assert.equal(before.hasBefore, true)
    assert.equal(get('before', { endLineNo: before.startLineNo }).hasBefore, false)
    assert.deepEqual(get('latest', { levels: 'INFO' }).logs.map(log => log.lineNo), [1, 2, 3, 5])
})

test('Unity replay returns empty polls, then appended lines, then stops at the end of the file', () => {
    const { get, advance } = setup()
    const latest = get('latest', { pageSize: 1 })
    const poll = cursor => get('after', { startLineNo: cursor, sinceTimestamp: latest.logs[0].timestamp })
    assert.deepEqual(poll(latest.endLineNo).logs, [])
    assert.equal(poll(latest.endLineNo).hasAfter, true)
    advance(1000)
    const first = poll(latest.endLineNo)
    assert.deepEqual(first.logs.map(log => [log.lineNo, log.level]), [[6, 'ERROR']])
    advance(1000)
    assert.equal(get('after', { startLineNo: 5, pageSize: 1 }).hasAfter, true, 'the remaining page must still be fetched')
    const last = poll(first.endLineNo)
    assert.deepEqual(last.logs.map(log => log.lineNo), [7])
    assert.equal(last.finished, true)
    assert.equal(last.hasAfter, false)
})

test('a clock reversal does not move the exclusive history cursor past a storage row', () => {
    const replay = createLogPanelReplay([
        '2026-12-15 22:50:23:000 : first',
        '2026-12-15 22:50:22:000 : second',
        '2026-12-15 22:50:21:000 : third'
    ].join('\n'))
    const latest = replay(new URL('latest?pageSize=2', endpoint)).data
    const before = replay(new URL(`before?endLineNo=${latest.startLineNo}`, endpoint)).data
    assert.deepEqual(latest.logs.map(log => log.lineNo), [2, 3])
    assert.deepEqual(before.logs.map(log => log.lineNo), [1])
})

test('browser replay responds only to the selected build log requests, after network delay', async () => {
    let handle
    let initScript
    const actions = []
    await installLogPanelReplay({
        addInitScript: async (script, scope) => {
            initScript = { script, scope }
        },
        route: async (_pattern, handler) => {
            handle = handler
        }
    }, {
        buildUrl,
        input,
        wait: async delay => {
            actions.push(delay)
        }
    })
    const route = (url, method = 'GET') => ({
        request: () => ({ url: () => url, method: () => method }),
        fallback: async () => {
            actions.push('fallback')
        },
        fulfill: async ({ json }) => {
            actions.push(json)
        }
    })
    assert.equal(typeof initScript?.script, 'function', 'the replay context installs the mock-only counter')
    assert.deepEqual(initScript.scope, { origin: endpoint.origin, buildPath: new URL(buildUrl).pathname })
    await handle(route(new URL('latest', endpoint).href.replace('build-id', 'another-build')))
    await handle(route(new URL('latest', endpoint).href.replace('127.0.0.1', 'localhost')))
    await handle(route(new URL('latest', endpoint).href, 'POST'))
    await handle(route(new URL('latest?pageSize=2', endpoint).href))
    assert.deepEqual(actions.slice(0, 4), ['fallback', 'fallback', 'fallback', 350])
    const result = normalizeLogPanelResponse(actions[4])
    assert.equal(result.logs.length, 2)
    assert.equal(result.hasBefore, true)
})
