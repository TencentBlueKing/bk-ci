/**
 * 触发事件描述的配置与工具函数
 */

/** 事件描述 i18n-t 支持的所有插槽名称 */
export const EVENT_DESC_SLOT_NAMES = [
    'branch', 'commit', 'user', 'issue', 'mr', 'source', 'tag', 'note',
    'review', 'pr', 'change', 'action', 'revision', 'remoteUser', 'pipeline',
    'event', 'targetPipeline', 'name', 'version', 'oldName', 'newName',
    'size', 'repo', 'buildNo'
]

export const BUILD_NUM_LINK_REG = /^<a href="([^"]+)" target="_blank">([^<]+)<\/a>$/

export const toText = value => (value === undefined || value === null ? '' : String(value))

const STRIP_TAG_REG = /<[^>]+>/g

/** 匹配字符串中内嵌的 <a> 标签，兼容 target/_blank 等任意属性顺序 */
const ANCHOR_TAG_REG = /<a\b[^>]*\bhref="([^"]*)"[^>]*>([\s\S]*?)<\/a>/i

/**
 * 解析字符串中可能内嵌的 <a> 标签，返回可安全渲染的片段数组。
 * 仅保留 http/https/相对路径 的合法链接，其余降级为纯文本，避免 XSS。
 * @param {string} value
 * @returns {Array<{ type: 'text'|'link', text: string, href?: string }>}
 */
export function parseAnchors (value) {
    const str = toText(value)
    if (!str) {
        return []
    }
    const segments = []
    const reg = new RegExp(ANCHOR_TAG_REG.source, 'gi')
    let match
    let lastIndex = 0
    while ((match = reg.exec(str)) !== null) {
        if (match.index > lastIndex) {
            segments.push({ type: 'text', text: str.slice(lastIndex, match.index) })
        }
        const href = safeUrl(match[1])
        const text = match[2].replace(STRIP_TAG_REG, '')
        segments.push(href ? { type: 'link', href, text } : { type: 'text', text })
        lastIndex = reg.lastIndex
    }
    if (lastIndex < str.length) {
        segments.push({ type: 'text', text: str.slice(lastIndex) })
    }
    // 合并相邻纯文本段，避免渲染出多余空白
    return segments.reduce((acc, seg) => {
        const prev = acc[acc.length - 1]
        if (seg.type === 'text' && prev && prev.type === 'text') {
            prev.text += seg.text
        } else {
            acc.push({ ...seg })
        }
        return acc
    }, [])
}

const textParam = index => params => ({ type: 'text', text: toText(params[index]) })
const userParam = index => params => ({ type: 'user', text: toText(params[index]) })
const linkParam = (hrefIndex, textIndex, prefix = '', hrefFormatter) => params => ({
    type: 'link',
    href: hrefFormatter ? hrefFormatter(params[hrefIndex]) : params[hrefIndex],
    text: `${prefix}${toText(params[textIndex])}`
})
const mapParams = mapping => params => Object.entries(mapping).reduce((acc, [name, mapper]) => {
    acc[name] = mapper(params)
    return acc
}, {})
const repoParam = index => params => {
    const repo = toText(params[index])
    if (!repo) {
        return { type: 'text', text: '' }
    }
    return {
        type: 'i18n',
        text: repo === 'custom' ? 'bkArtifactRepoCustom' : 'bkArtifactRepoPipeline'
    }
}
const artifactArrivedParams = mapParams({
    name: linkParam(0, 1),
    size: textParam(2),
    pipeline: linkParam(3, 4),
    user: userParam(5),
    repo: repoParam(6)
})
const artifactImageArrivedParams = mapParams({
    name: linkParam(0, 1),
    pipeline: linkParam(2, 3),
    user: userParam(4)
})

const tgitIssueParams = mapParams({
    issue: linkParam(0, 1, '!'),
    user: userParam(2)
})
const githubIssueChangeParams = mapParams({
    issue: linkParam(0, 1, '!'),
    user: userParam(2),
    name: textParam(3)
})
const githubPrChangeParams = mapParams({
    pr: linkParam(0, 1, '!'),
    user: userParam(2),
    name: textParam(3)
})
const githubPrParams = mapParams({
    pr: linkParam(0, 1, '!'),
    user: userParam(2)
})
const tgitMrParams = mapParams({
    mr: linkParam(0, 1, '!'),
    user: userParam(2)
})
const tgitReviewParams = mapParams({
    review: linkParam(0, 1),
    user: userParam(2)
})
// TAPD 事件参数：{0}=链接, {1}=对象ID, {2}=触发用户, {3}=事件类型(可选), {4}=动作(可选)
const tapdItemParams = mapParams({
    issue: linkParam(0, 1, '!'),
    user: userParam(2)
})
const tapdGenericParams = mapParams({
    issue: linkParam(0, 1, '!'),
    user: userParam(2),
    event: textParam(3),
    action: textParam(4)
})

/**
 * 事件描述 i18n key -> 参数映射表
 * 每个 mapper 接收 params 数组，返回 slotName -> { type, text, href? } 的映射对象
 */
export const EVENT_DESC_PARAM_MAPPERS = {
    bkTgitPushEventDesc: mapParams({
        branch: textParam(0),
        commit: linkParam(1, 2),
        user: userParam(3)
    }),
    bkTgitIssueCreatedEventDesc: tgitIssueParams,
    bkTgitIssueUpdatedEventDesc: tgitIssueParams,
    bkTgitIssueClosedEventDesc: tgitIssueParams,
    bkTgitIssueReopenedEventDesc: tgitIssueParams,
    bkTgitMrCreatedEventDesc: tgitMrParams,
    bkTgitMrUpdatedEventDesc: tgitMrParams,
    bkTgitMrClosedEventDesc: tgitMrParams,
    bkTgitMrReopenedEventDesc: tgitMrParams,
    bkTgitMrPushUpdatedEventDesc: tgitMrParams,
    bkTgitMrMergedEventDesc: tgitMrParams,
    bkTgitTagPushEventDesc: mapParams({
        source: textParam(0),
        tag: linkParam(1, 2),
        user: userParam(3)
    }),
    bkTgitTagDeleteEventDesc: mapParams({
        source: textParam(0),
        tag: linkParam(1, 2),
        user: userParam(3)
    }),
    bkTgitNoteEventDesc: mapParams({
        note: linkParam(0, 1),
        user: userParam(2)
    }),
    bkTgitReviewCreatedEventDesc: tgitReviewParams,
    bkTgitReviewApprovedEventDesc: tgitReviewParams,
    bkTgitReviewApprovingEventDesc: mapParams({
        review: linkParam(0, 1)
    }),
    bkTgitReviewClosedEventDesc: mapParams({
        review: linkParam(0, 1)
    }),
    bkTgitReviewChangeDeniedEventDesc: tgitReviewParams,
    bkTgitReviewChangeRequiredEventDesc: tgitReviewParams,
    bkGithubPushEventDesc: mapParams({
        branch: textParam(0),
        commit: linkParam(1, 2),
        user: userParam(3)
    }),
    bkGithubCreateTagEventDesc: mapParams({
        tag: linkParam(0, 1),
        user: userParam(2)
    }),
    bkGithubCreateBranchEventDesc: mapParams({
        branch: linkParam(0, 1),
        user: userParam(2)
    }),
    bkGithubPrEventDesc: mapParams({
        pr: linkParam(0, 1, '!'),
        user: userParam(2),
        action: textParam(3)
    }),
    bkGithubPrOpenedEventDesc: githubPrParams,
    bkGithubPrEditedEventDesc: githubPrParams,
    bkGithubPrClosedEventDesc: githubPrParams,
    bkGithubPrReopenedEventDesc: githubPrParams,
    bkGithubPrPushUpdatedEventDesc: githubPrParams,
    bkGithubPrMergedEventDesc: githubPrParams,
    bkP4EventDesc: mapParams({
        change: textParam(0),
        user: userParam(1),
        action: textParam(2)
    }),
    bkSvnCommitEventDesc: mapParams({
        revision: textParam(0),
        user: userParam(1)
    }),
    bkManualStartEventDesc: mapParams({
        user: userParam(0)
    }),
    bkRemoteStartEventDesc: params => ({
        remoteUser: {
            type: 'user',
            text: `${toText(params[0])} [${toText(params[1])}]`
        }
    }),
    bkServiceStartEventDesc: mapParams({
        user: userParam(0)
    }),
    bkPipelineStartEventDesc: mapParams({
        pipeline: linkParam(1, 2),
        user: userParam(0)
    }),
    bkTimingStartEventDesc: mapParams({
        user: userParam(0)
    }),
    bkEventReplayDesc: mapParams({
        event: linkParam(0, 0, '', value => `?eventId=${value}`),
        user: userParam(1)
    }),
    bkRepoEnablePacEventDesc: mapParams({
        user: userParam(0)
    }),
    bkRepoDisablePacEventDesc: mapParams({
        user: userParam(0)
    }),
    // bkGit* 事件（通用 Git 平台，参数格式同 bkTgit*）
    bkGitPushEventDesc: mapParams({
        branch: textParam(0),
        commit: linkParam(1, 2),
        user: userParam(3)
    }),
    bkGitPushCreateEventDesc: mapParams({
        branch: linkParam(1, 0),
        user: userParam(3)
    }),
    bkGitPushDeleteEventDesc: mapParams({
        branch: linkParam(1, 0),
        user: userParam(3)
    }),
    bkGitIssueOpenedEventDesc: tgitIssueParams,
    bkGitIssueUpdatedEventDesc: tgitIssueParams,
    bkGitIssueClosedEventDesc: tgitIssueParams,
    bkGitIssueReopenedEventDesc: tgitIssueParams,
    bkGitIssueAssignedEventDesc: githubIssueChangeParams,
    bkGitIssueUnassignedEventDesc: githubIssueChangeParams,
    bkGitIssueLabeledEventDesc: githubIssueChangeParams,
    bkGitIssueUnlabeledEventDesc: githubIssueChangeParams,
    bkGithubIssueStatusChangedEventDesc: githubIssueChangeParams,
    bkGitPrCreatedEventDesc: tgitMrParams,
    bkGitPrUpdatedEventDesc: tgitMrParams,
    bkGitPrClosedEventDesc: tgitMrParams,
    bkGitPrReopenedEventDesc: tgitMrParams,
    bkGitPrPushUpdatedEventDesc: tgitMrParams,
    bkGitPrMergedEventDesc: tgitMrParams,
    bkGitPrAssignedEventDesc: githubPrChangeParams,
    bkGitPrUnassignedEventDesc: githubPrChangeParams,
    bkGitPrLabeledEventDesc: githubPrChangeParams,
    bkGitPrUnlabeledEventDesc: githubPrChangeParams,
    bkGitTagPushEventDesc: mapParams({
        source: textParam(0),
        tag: linkParam(1, 2),
        user: userParam(3)
    }),
    bkGitTagDeleteEventDesc: mapParams({
        source: textParam(0),
        tag: linkParam(1, 2),
        user: userParam(3)
    }),
    bkGitNoteEventDesc: mapParams({
        note: linkParam(0, 1),
        user: userParam(2)
    }),
    bkGitReviewCreatedEventDesc: tgitReviewParams,
    bkGitReviewApprovedEventDesc: tgitReviewParams,
    bkGitReviewApprovingEventDesc: mapParams({
        review: linkParam(0, 1)
    }),
    bkGitReviewClosedEventDesc: mapParams({
        review: linkParam(0, 1)
    }),
    bkGitReviewChangeDeniedEventDesc: tgitReviewParams,
    bkGitReviewChangeRequiredEventDesc: tgitReviewParams,
    // 子流水线循环依赖
    bkSubPipelineCircularDependencyErrorMessage: mapParams({
        pipeline: linkParam(0, 1)
    }),
    bkOtherSubPipelineCircularDependencyErrorMessage: mapParams({
        pipeline: linkParam(0, 1),
        targetPipeline: linkParam(2, 3)
    }),
    // YAML 流水线操作消息
    bkYamlPipelineCreateSuccess: mapParams({
        pipeline: linkParam(0, 1),
        version: textParam(2)
    }),
    bkYamlPipelineUpdateSuccess: mapParams({
        pipeline: linkParam(0, 1),
        version: textParam(2)
    }),
    bkYamlPipelineRenameSuccess: mapParams({
        pipeline: linkParam(0, 1),
        version: textParam(2),
        oldName: textParam(3),
        newName: textParam(4)
    }),
    bkYamlPipelineDeleteVersionSuccess: mapParams({
        pipeline: linkParam(0, 1),
        version: textParam(2)
    }),
    bkYamlPipelineDeleteSuccess: mapParams({
        name: textParam(0),
        version: textParam(1)
    }),
    bkYamlPipelineCreateFailed: mapParams({}),
    bkYamlPipelineUpdateFailed: mapParams({
        pipeline: linkParam(0, 1)
    }),
    bkYamlPipelineRenameFailed: mapParams({
        pipeline: linkParam(0, 1),
        oldName: textParam(2),
        newName: textParam(3)
    }),
    bkYamlPipelineDependencyUpgradeFailed: mapParams({
        pipeline: linkParam(0, 1)
    }),
    bkYamlPipelineDeleteVersionFailed: mapParams({
        pipeline: linkParam(0, 1),
        version: textParam(2)
    }),
    bkYamlPipelineDeleteFailed: mapParams({
        pipeline: linkParam(0, 1)
    }),
    bkYamlPipelineCloseFailed: mapParams({
        pipeline: linkParam(0, 1)
    }),
    bkYamlInstancePullRequestClosed: mapParams({
        mr: linkParam(0, 1)
    }),
    // TAPD 事件
    bkTapdStoryCreateEventDesc: tapdItemParams,
    bkTapdStoryUpdateEventDesc: tapdItemParams,
    bkTapdStoryDeleteEventDesc: tapdItemParams,
    bkTapdBugCreateEventDesc: tapdItemParams,
    bkTapdBugUpdateEventDesc: tapdItemParams,
    bkTapdBugDeleteEventDesc: tapdItemParams,
    bkTapdStoryAddCommentEventDesc: tapdItemParams,
    bkTapdStoryUpdateCommentEventDesc: tapdItemParams,
    bkTapdStoryDeleteCommentEventDesc: tapdItemParams,
    bkTapdStoryStatusChangeEventDesc: tapdItemParams,
    bkTapdStoryLinkEventDesc: tapdItemParams,
    bkTapdStoryUnlinkEventDesc: tapdItemParams,
    bkTapdBugAddCommentEventDesc: tapdItemParams,
    bkTapdBugUpdateCommentEventDesc: tapdItemParams,
    bkTapdBugDeleteCommentEventDesc: tapdItemParams,
    bkTapdBugStatusChangeEventDesc: tapdItemParams,
    bkTapdStoryBugLinkEventDesc: tapdItemParams,
    bkTapdStoryBugUnlinkEventDesc: tapdItemParams,
    bkTapdGenericEventDesc: tapdGenericParams,
    bkArtifactFileArrivedEventDesc: artifactArrivedParams,
    bkArtifactFolderArrivedEventDesc: artifactArrivedParams,
    bkArtifactImageArrivedEventDesc: artifactImageArrivedParams,
    // 云桌面事件：{0}=云桌面名, {1}=触发用户, {2}=操作
    bkCdsTriggerDesc: mapParams({
        name: textParam(0),
        user: userParam(1),
        action: textParam(2)
    })
}

/**
 * 规范化事件描述数据
 * @param {Object|string} eventDesc - 事件描述，可能是对象或 JSON 字符串
 * @returns {{ code: string, params: Array, defaultMessage: string }}
 */
export function normalizeEventDesc (eventDesc) {
    if (eventDesc && typeof eventDesc === 'object') {
        return {
            code: eventDesc.code || '',
            params: eventDesc.params || [],
            defaultMessage: eventDesc.defaultMessage || ''
        }
    }
    if (typeof eventDesc === 'string') {
        try {
            const desc = JSON.parse(eventDesc)
            return {
                code: desc.code || '',
                params: desc.params || [],
                defaultMessage: desc.defaultMessage || ''
            }
        } catch (e) {
            return {
                code: '',
                params: [],
                defaultMessage: eventDesc
            }
        }
    }
    return {
        code: '',
        params: [],
        defaultMessage: ''
    }
}

/**
 * 安全校验 URL，仅允许 http/https 协议
 * @param {string} url
 * @returns {string} 合法 URL 或空字符串
 */
export function safeUrl (url) {
    const value = toText(url).trim()
    if (!value) {
        return ''
    }

    try {
        const parsed = new URL(value, window.location.origin)
        if (!['http:', 'https:'].includes(parsed.protocol)) {
            return ''
        }
        return /^(\/(?!\/)|[?#])/.test(value) ? value : parsed.href
    } catch (e) {
        return ''
    }
}
