// 状态接口只负责运行信息，收藏、权限及列表操作配置由当前行维护。
const runtimeFields = [
    'taskCount', 'buildCount', 'lock', 'canManualStartup', 'runningBuildCount', 'currentTimestamp'
]
const buildFields = [
    'latestBuildId', 'latestBuildNum', 'latestBuildNumAlias', 'latestBuildStatus',
    'latestBuildStartTime', 'latestBuildEndTime', 'latestBuildEstimatedExecutionSeconds',
    'latestBuildTaskName', 'latestBuildUserId', 'latestBuildStageStatus',
    'lastBuildMsg', 'lastBuildFinishCount', 'lastBuildTotalCount', 'trigger', 'startType',
    'webhookAliasName', 'webhookMessage', 'webhookRepoUrl', 'webhookType'
]

// 以行对象区分同 ID 的不同列表快照；重叠批次只淘汰共同请求的行。
const pending = new WeakMap()

// 大列表仍可通过旧协议重连，状态接口每次最多接收 128 条。
export async function loadStatusBatches (ids, load) {
    const result = {}
    for (let offset = 0; offset < ids.length; offset += 128) {
        Object.assign(result, await load(ids.slice(offset, offset + 128)))
    }
    return result
}

export function beginStatusRequest (rows) {
    const token = {}
    rows.forEach(row => pending.set(row, token))
    return row => pending.get(row) === token
}

export function pipelineStatusPatch (row, status, formatStages) {
    if (!status || typeof status !== 'object') return null
    if (status.currentTimestamp != null && status.currentTimestamp < row.currentTimestamp) return null
    const changed = status.latestBuildId === null ||
        (status.latestBuildId !== undefined && status.latestBuildId !== row.latestBuildId)
    const patch = {}
    runtimeFields.forEach(key => {
        if (status[key] != null) patch[key] = status[key]
    })
    buildFields.forEach(key => {
        if (status[key] !== undefined || changed) patch[key] = status[key] ?? null
    })
    if ('latestBuildStageStatus' in patch) {
        // 列表中的阶段已经去掉了触发器，不能重复格式化。
        patch.latestBuildStageStatus = formatStages(patch)
    }
    if (changed && row.latestBuildRoute) {
        patch.latestBuildRoute = {
            ...row.latestBuildRoute,
            params: { ...row.latestBuildRoute.params, buildNo: patch.latestBuildId }
        }
    }
    if (!Object.keys(patch).length) return null
    pending.delete(row)
    return patch
}
