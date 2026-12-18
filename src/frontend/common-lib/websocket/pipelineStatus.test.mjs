import assert from 'node:assert/strict'
import test from 'node:test'
import { beginStatusRequest, loadStatusBatches, pipelineStatusPatch } from './pipelineStatus.js'

test('重连回查按接口上限分批，空列表不发请求', async () => {
    const ids = Array.from({ length: 257 }, (_, index) => `p${index}`)
    const sizes = []
    const load = async batch => {
        sizes.push(batch.length)
        return Object.fromEntries(batch.map(id => [id, { latestBuildId: id }]))
    }
    assert.deepEqual(await loadStatusBatches([], load), {})
    assert.deepEqual(Object.keys(await loadStatusBatches(ids, load)), ids)
    assert.deepEqual(sizes, [128, 128, 1])
})

const formatStages = status => status.latestBuildStageStatus?.slice(1) ?? null
const row = {
    pipelineId: 'p1',
    latestBuildId: 'a',
    latestBuildNum: 10,
    latestBuildNumAlias: 'old',
    latestBuildStartTime: 100,
    latestBuildEndTime: 200,
    currentTimestamp: 300,
    latestBuildStageStatus: ['stage'],
    lastBuildFinishCount: 3,
    lastBuildTotalCount: 3,
    lastBuildMsg: 'old',
    latestBuildUserId: 'old',
    startType: 'WEB_HOOK',
    webhookAliasName: 'old',
    webhookMessage: 'old',
    hasCollect: true,
    permissions: { canEdit: false }
}

test('切换构建时清空旧字段，只替换两类详情路由的构建 ID', () => {
    for (const params of [{ pipelineId: 'p1', type: 'executeDetail' }, { flowId: 'p1' }]) {
        const route = { name: 'detail', params: { ...params, buildNo: 'a' }, query: { tab: 'logs' } }
        const current = { ...row, latestBuildRoute: route }
        const patch = pipelineStatusPatch(current, {
            latestBuildId: 'b', latestBuildNum: 11, latestBuildStatus: 'RUNNING',
            hasCollect: false, permissions: { canEdit: true }, latestBuildRoute: null
        }, formatStages)
        const next = { ...current, ...patch }
        for (const key of ['latestBuildNumAlias', 'latestBuildStartTime', 'latestBuildEndTime',
            'lastBuildMsg', 'latestBuildUserId', 'startType', 'webhookAliasName', 'webhookMessage',
            'latestBuildStageStatus', 'lastBuildFinishCount', 'lastBuildTotalCount']) {
            assert.equal(next[key], null, key)
        }
        assert.equal(next.hasCollect, true)
        assert.equal(next.permissions, row.permissions)
        assert.deepEqual(next.latestBuildRoute, { ...route, params: { ...params, buildNo: 'b' } })
        assert.equal(route.params.buildNo, 'a')
    }
})

test('同构建缺省字段不变，显式空值和零值生效，不重复裁剪阶段', () => {
    const patch = pipelineStatusPatch(row, { lastBuildMsg: '', webhookMessage: null, lastBuildFinishCount: 0 }, formatStages)
    assert.deepEqual(patch, { lastBuildMsg: '', webhookMessage: null, lastBuildFinishCount: 0 })
    const next = pipelineStatusPatch(row, {
        latestBuildId: 'b', latestBuildStageStatus: ['trigger', 'new'],
        lastBuildMsg: 'new', latestBuildUserId: 'user', startType: 'MANUAL'
    }, formatStages)
    assert.deepEqual(next.latestBuildStageStatus, ['new'])
    assert.equal(next.lastBuildMsg, 'new')
    assert.equal(next.latestBuildUserId, 'user')
    assert.equal(next.startType, 'MANUAL')
    assert.equal(pipelineStatusPatch(row, { latestBuildId: null }, formatStages).latestBuildNum, null)
})

test('重叠批次按行淘汰，列表替换、推送和旧时间戳都不会回写旧状态', () => {
    const other = { ...row, pipelineId: 'p2' }
    const first = beginStatusRequest([row, other])
    const second = beginStatusRequest([row])
    assert.equal(first(row), false)
    assert.equal(first(other), true)
    assert.equal(second({ ...row }), false)
    assert.equal(pipelineStatusPatch(row, { currentTimestamp: 299, latestBuildId: 'old' }, formatStages), null)
    assert.equal(second(row), true)
    pipelineStatusPatch(row, { latestBuildId: 'b', currentTimestamp: 301 }, formatStages)
    assert.equal(second(row), false)
})
