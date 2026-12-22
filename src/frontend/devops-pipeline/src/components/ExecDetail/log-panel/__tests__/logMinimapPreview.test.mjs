import assert from 'node:assert/strict'
import test from 'node:test'
import * as preview from '../logMinimapPreview.js'

test('outlines preserve indentation, explicit empty lines and a short wrapped tail', () => {
    assert.deepEqual(preview.estimateLogMinimapSpans('  a中b\n\n  \ne\u0301x', 5, true), [
        [2, 5], [0, 1], null, null, [0, 2]
    ])
    assert.deepEqual(preview.estimateLogMinimapSpans('  abcdef\n  中', 5, false), [[2, 5], [2, 4]])
    assert.deepEqual(preview.estimateLogMinimapSpans('          ab', 5, true), [null, null, [0, 2]])
})

test('available columns account for line numbers, timestamps and group controls', () => {
    const regular = preview.resolveLogMinimapTextColumns(720, 4, false)
    assert.ok(regular > preview.resolveLogMinimapTextColumns(720, 6, false))
    assert.ok(regular > preview.resolveLogMinimapTextColumns(720, 4, true))
    assert.ok(regular > preview.resolveLogMinimapGroupColumns(regular, { issueCounts: { error: 123, warn: 1 } }))
    assert.equal(preview.resolveLogMinimapTextColumns(0, 4, true), 1)
})

test('semantic colors prioritize error and warning over command and debug', () => {
    const color = (line, issueLevel) => preview.resolveLogMinimapColor(line, issueLevel)
    assert.equal(color({ level: 'INFO', text: '\u001b[0m##[command] build' }), '#5fb4e1')
    assert.equal(color({ text: '##[debug] trace' }), '#83828c')
    assert.equal(color({ level: 'INFO', text: '\u001b[31mred text' }), 'rgba(240, 241, 245, 0.45)')
    assert.equal(color({ text: '##[command] build' }, 'warn'), '#e18732')
    assert.equal(color({ text: '##[debug] trace', _logGroup: { issueCounts: { error: 1, warn: 1 } } }, 'warn'), '#d25050')
    assert.equal(color({ level: 'WARN', text: '##[error] failure' }), '#d25050')
})

test('projected rectangles start inside a tall record and clip at both track edges', () => {
    const sample = 50000
    const reads = []
    const spans = new Proxy({ length: 100000 }, {
        get (target, key) {
            if (key === 'length') return target.length
            reads.push(Number(key))
            return key === String(sample) ? [2, 4] : [0, 5]
        }
    })
    const row = { sourceTop: 8, sourceHeight: 20 * spans.length }
    const coordinates = { sourceWindowTop: 8 + 20 * sample + 10, scale: 0.5 }
    const rectangles = []
    preview.forEachLogMinimapRect(row, coordinates, 130, 10, 5, spans, (...rect) => rectangles.push(rect))
    assert.deepEqual(reads, [sample, sample + 1])
    assert.deepEqual(rectangles, [[50, 0, 40, 0.75], [10, 9.25, 100, 0.75]])
})

test('cache reuses content across prepends and invalidates on text, columns or wrap changes', () => {
    const cache = preview.createLogMinimapPreviewCache()
    const line = { lineNo: 10, text: '  abcdef' }
    let frame = cache.beginFrame(5, true)
    const original = frame.outlineFor(line)
    assert.deepEqual(original.spans, [[2, 5], [0, 3]])
    frame = cache.beginFrame(5, true)
    assert.equal(frame.outlineFor({ ...line, displayLineNo: 200 }), original)
    assert.notEqual(frame.outlineFor({ ...line, text: 'new' }), original)
    frame = cache.beginFrame(10, true)
    assert.deepEqual(frame.outlineFor(line).spans, [[2, 8]])
    frame = cache.beginFrame(5, false)
    assert.deepEqual(frame.outlineFor(line).spans, [[2, 5]])
})

test('cold frames defer new outlines, keep cache hits and retry in the next frame', () => {
    const cache = preview.createLogMinimapPreviewCache()
    const frame = cache.beginFrame(80, true)
    const cachedLine = { text: 'cached' }
    const cached = frame.outlineFor(cachedLine)
    for (let index = 0; index < 3; index++) frame.outlineFor({ text: `${index}${'x'.repeat(3999)}` })
    const deferredLine = { level: 'WARN', text: '##[command] ' + 'y'.repeat(400) }
    assert.equal(frame.outlineFor(deferredLine), null)
    assert.equal(frame.deferred, true)
    assert.equal(frame.outlineFor(cachedLine), cached)
    assert.equal(preview.resolveLogMinimapColor(deferredLine), '#e18732')
    assert.ok(cache.beginFrame(80, true).outlineFor(deferredLine))
})

test('oversized logs and dense summaries degrade without deferring further frames', () => {
    const cache = preview.createLogMinimapPreviewCache()
    const frame = cache.beginFrame(80, true)
    const largeLine = { text: '##[command] ' + 'x'.repeat(100000) }
    assert.equal(frame.outlineFor(largeLine), null)
    assert.equal(frame.outlineFor({ text: 'x\n'.repeat(1000) }).spans, null)
    assert.equal(frame.deferred, false)
    assert.equal(preview.resolveLogMinimapColor(largeLine), '#5fb4e1')
    const rectangles = []
    preview.forEachLogMinimapRect({ sourceTop: 0, sourceHeight: 100000 }, {
        sourceWindowTop: 90000, scale: 0.4
    }, 130, 8, 80, null, (...rect) => rectangles.push(rect))
    assert.deepEqual(rectangles, [[10, 3.25, 80, 1.5]])
})

test('cache evicts old outlines while retaining a recently used entry', () => {
    const cache = preview.createLogMinimapPreviewCache()
    const hot = { text: 'hot' }
    const cold = { text: 'cold' }
    const frame = cache.beginFrame(80, true)
    const hotSpans = frame.outlineFor(hot)
    const coldSpans = frame.outlineFor(cold)
    for (let index = 0; index < 600; index++) {
        const nextFrame = cache.beginFrame(80, true)
        nextFrame.outlineFor({ text: `line ${index}` })
        assert.equal(nextFrame.outlineFor(hot), hotSpans)
    }
    assert.notEqual(cache.beginFrame(80, true).outlineFor(cold), coldSpans)
})
