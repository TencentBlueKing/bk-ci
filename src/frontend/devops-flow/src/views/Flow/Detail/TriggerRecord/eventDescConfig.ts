/**
 * 触发事件描述（eventDesc）的前端组装配置。
 *
 * 后端会按 i18n 占位 key（如 bkTgitPushEventDesc）+ params 数组下发，
 * 前端根据 EVENT_DESC_PARAM_MAPPERS 把 params 数组解构为命名插槽数据，
 * 再交给 i18n 模板渲染，以避免后端拼 HTML 串导致的 XSS 风险与多语言问题。
 */

/**
 * `event.buildNum` 历史上是后端拼好的 `<a href="..." target="_blank">xxx</a>`，
 * 这里通过该正则把链接和文案分离，再用 safeUrl 校验后用 Vue 模板渲染。
 */
export const BUILD_NUM_LINK_REG = /^<a href="([^"]+)" target="_blank">([^<]+)<\/a>$/

/** 触发事件描述返回结构（后端可能下发对象、JSON 字符串或纯文本） */
export interface RawEventDescObject {
  code?: string
  params?: unknown[]
  defaultMessage?: string
}

export type RawEventDesc = RawEventDescObject | string | null | undefined

export interface NormalizedEventDesc {
  code: string
  params: unknown[]
  defaultMessage: string
}

/** 文案插槽类型 */
export type SlotDataType = 'text' | 'link' | 'user' | 'i18n'

export interface SlotData {
  type: SlotDataType
  text: string
  href?: string
}

/** 把任意值转字符串（null/undefined → ''） */
export const toText = (value: unknown): string =>
  value === undefined || value === null ? '' : String(value)

/** 单个 slot 的工厂函数：拿到全部 params，返回单个 slot 的数据 */
type ParamFactory = (params: unknown[]) => SlotData

/** 纯文本参数 */
const textParam = (index: number): ParamFactory => (params) => ({
  type: 'text',
  text: toText(params[index]),
})

/** 用户参数（带 trigger-user 样式） */
const userParam = (index: number): ParamFactory => (params) => ({
  type: 'user',
  text: toText(params[index]),
})

/** 链接参数 */
const linkParam = (
  hrefIndex: number,
  textIndex: number,
  prefix = '',
  hrefFormatter?: (value: unknown) => string,
): ParamFactory => (params) => ({
  type: 'link',
  href: hrefFormatter ? hrefFormatter(params[hrefIndex]) : toText(params[hrefIndex]),
  text: `${prefix}${toText(params[textIndex])}`,
})

/** 把 { slotName: paramFactory } 的配置转为 params => { slotName: SlotData } */
export type ParamMapper = (params: unknown[]) => Record<string, SlotData>

const mapParams = (mapping: Record<string, ParamFactory>): ParamMapper => (params) =>
  Object.entries(mapping).reduce<Record<string, SlotData>>((acc, [name, mapper]) => {
    acc[name] = mapper(params)
    return acc
  }, {})

const repoParam = (index: number): ParamFactory => (params) => {
  const repo = toText(params[index])
  if (!repo) {
    return { type: 'text', text: '' }
  }
  return {
    type: 'i18n',
    text: repo === 'custom' ? 'bkArtifactRepoCustom' : 'bkArtifactRepoPipeline',
  }
}

const artifactArrivedParams = mapParams({
  name: linkParam(0, 1),
  size: textParam(2),
  pipeline: linkParam(3, 4),
  user: userParam(5),
  repo: repoParam(6),
})

const artifactImageArrivedParams = mapParams({
  name: linkParam(0, 1),
  pipeline: linkParam(2, 3),
  user: userParam(4),
})

/** 全部支持的插槽名 */
export const EVENT_DESC_SLOT_NAMES = [
  'branch',
  'commit',
  'user',
  'issue',
  'mr',
  'source',
  'tag',
  'note',
  'review',
  'pr',
  'change',
  'action',
  'revision',
  'remoteUser',
  'pipeline',
  'event',
  'targetPipeline',
  'name',
  'version',
  'oldName',
  'newName',
  'size',
  'repo',
  'buildNo',
] as const

export type EventDescSlotName = typeof EVENT_DESC_SLOT_NAMES[number]

// 复用预设
const tgitIssueParams = mapParams({
  issue: linkParam(0, 1, '!'),
  user: userParam(2),
})
const githubIssueChangeParams = mapParams({
  issue: linkParam(0, 1, '!'),
  user: userParam(2),
  name: textParam(3),
})
const githubPrChangeParams = mapParams({
  pr: linkParam(0, 1, '!'),
  user: userParam(2),
  name: textParam(3),
})
const githubPrParams = mapParams({
  pr: linkParam(0, 1, '!'),
  user: userParam(2),
})
const tgitMrParams = mapParams({
  mr: linkParam(0, 1, '!'),
  user: userParam(2),
})
const tgitReviewParams = mapParams({
  review: linkParam(0, 1),
  user: userParam(2),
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

/** 事件 code → 参数映射 */
export const EVENT_DESC_PARAM_MAPPERS: Record<string, ParamMapper> = {
  /* ===== TGit 事件 ===== */
  bkTgitPushEventDesc: mapParams({
    branch: textParam(0),
    commit: linkParam(1, 2),
    user: userParam(3),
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
    user: userParam(3),
  }),
  bkTgitTagDeleteEventDesc: mapParams({
    source: textParam(0),
    tag: linkParam(1, 2),
    user: userParam(3),
  }),
  bkTgitNoteEventDesc: mapParams({
    note: linkParam(0, 1),
    user: userParam(2),
  }),
  bkTgitReviewCreatedEventDesc: tgitReviewParams,
  bkTgitReviewApprovedEventDesc: tgitReviewParams,
  bkTgitReviewApprovingEventDesc: mapParams({ review: linkParam(0, 1) }),
  bkTgitReviewClosedEventDesc: mapParams({ review: linkParam(0, 1) }),
  bkTgitReviewChangeDeniedEventDesc: tgitReviewParams,
  bkTgitReviewChangeRequiredEventDesc: tgitReviewParams,

  /* ===== GitHub ===== */
  bkGithubPushEventDesc: mapParams({
    branch: textParam(0),
    commit: linkParam(1, 2),
    user: userParam(3),
  }),
  bkGithubCreateTagEventDesc: mapParams({
    tag: linkParam(0, 1),
    user: userParam(2),
  }),
  bkGithubCreateBranchEventDesc: mapParams({
    branch: linkParam(0, 1),
    user: userParam(2),
  }),
  bkGithubPrEventDesc: mapParams({
    pr: linkParam(0, 1, '!'),
    user: userParam(2),
    action: textParam(3),
  }),
  bkGithubPrOpenedEventDesc: githubPrParams,
  bkGithubPrEditedEventDesc: githubPrParams,
  bkGithubPrClosedEventDesc: githubPrParams,
  bkGithubPrReopenedEventDesc: githubPrParams,
  bkGithubPrPushUpdatedEventDesc: githubPrParams,
  bkGithubPrMergedEventDesc: githubPrParams,

  /* ===== P4 / SVN ===== */
  bkP4EventDesc: mapParams({
    change: textParam(0),
    user: userParam(1),
    action: textParam(2),
  }),
  bkSvnCommitEventDesc: mapParams({
    revision: textParam(0),
    user: userParam(1),
  }),

  /* ===== 手动 / 远程 / 服务 / 子流水线 / 定时 / 重放 / PAC ===== */
  bkManualStartEventDesc: mapParams({ user: userParam(0) }),
  bkRemoteStartEventDesc: (params) => ({
    remoteUser: {
      type: 'user',
      text: `${toText(params[0])} [${toText(params[1])}]`,
    },
  }),
  bkServiceStartEventDesc: mapParams({ user: userParam(0) }),
  bkPipelineStartEventDesc: mapParams({
    pipeline: linkParam(1, 2),
    user: userParam(0),
  }),
  bkTimingStartEventDesc: mapParams({ user: userParam(0) }),
  bkEventReplayDesc: mapParams({
    event: linkParam(0, 0, '', (value) => `?eventId=${toText(value)}`),
    user: userParam(1),
  }),
  bkRepoEnablePacEventDesc: mapParams({ user: userParam(0) }),
  bkRepoDisablePacEventDesc: mapParams({ user: userParam(0) }),

  /* ===== 通用 Git（参数与 TGit 同形） ===== */
  bkGitPushEventDesc: mapParams({
    branch: textParam(0),
    commit: linkParam(1, 2),
    user: userParam(3),
  }),
  bkGitPushCreateEventDesc: mapParams({ branch: linkParam(1, 0), user: userParam(3) }),
  bkGitPushDeleteEventDesc: mapParams({ branch: linkParam(1, 0), user: userParam(3) }),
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
    user: userParam(3),
  }),
  bkGitTagDeleteEventDesc: mapParams({
    source: textParam(0),
    tag: linkParam(1, 2),
    user: userParam(3),
  }),
  bkGitNoteEventDesc: mapParams({ note: linkParam(0, 1), user: userParam(2) }),
  bkGitReviewCreatedEventDesc: tgitReviewParams,
  bkGitReviewApprovedEventDesc: tgitReviewParams,
  bkGitReviewApprovingEventDesc: mapParams({ review: linkParam(0, 1) }),
  bkGitReviewClosedEventDesc: mapParams({ review: linkParam(0, 1) }),
  bkGitReviewChangeDeniedEventDesc: tgitReviewParams,
  bkGitReviewChangeRequiredEventDesc: tgitReviewParams,

  /* ===== 子流水线循环依赖 ===== */
  bkSubPipelineCircularDependencyErrorMessage: mapParams({
    pipeline: linkParam(0, 1),
  }),
  bkOtherSubPipelineCircularDependencyErrorMessage: mapParams({
    pipeline: linkParam(0, 1),
    targetPipeline: linkParam(2, 3),
  }),

  /* ===== YAML 流水线操作消息 ===== */
  bkYamlPipelineCreateSuccess: mapParams({
    pipeline: linkParam(0, 1),
    version: textParam(2),
  }),
  bkYamlPipelineUpdateSuccess: mapParams({
    pipeline: linkParam(0, 1),
    version: textParam(2),
  }),
  bkYamlPipelineRenameSuccess: mapParams({
    pipeline: linkParam(0, 1),
    version: textParam(2),
    oldName: textParam(3),
    newName: textParam(4),
  }),
  bkYamlPipelineDeleteVersionSuccess: mapParams({
    pipeline: linkParam(0, 1),
    version: textParam(2),
  }),
  bkYamlPipelineDeleteSuccess: mapParams({
    name: textParam(0),
    version: textParam(1),
  }),
  bkYamlPipelineCreateFailed: mapParams({}),
  bkYamlPipelineUpdateFailed: mapParams({ pipeline: linkParam(0, 1) }),
  bkYamlPipelineRenameFailed: mapParams({
    pipeline: linkParam(0, 1),
    oldName: textParam(2),
    newName: textParam(3),
  }),
  bkYamlPipelineDependencyUpgradeFailed: mapParams({ pipeline: linkParam(0, 1) }),
  bkYamlPipelineDeleteVersionFailed: mapParams({
    pipeline: linkParam(0, 1),
    version: textParam(2),
  }),
  bkYamlPipelineDeleteFailed: mapParams({ pipeline: linkParam(0, 1) }),
  bkYamlPipelineCloseFailed: mapParams({ pipeline: linkParam(0, 1) }),
  bkYamlInstancePullRequestClosed: mapParams({ mr: linkParam(0, 1) }),

  /* =====  TAPD 事件 流水线操作消息 ===== */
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
    action: textParam(2),
  }),
}

/**
 * 将后端可能下发的三种形态（对象 / JSON 字符串 / 普通字符串）统一成
 * `{ code, params, defaultMessage }`。
 */
export function normalizeEventDesc(eventDesc: RawEventDesc): NormalizedEventDesc {
  if (eventDesc && typeof eventDesc === 'object') {
    return {
      code: eventDesc.code || '',
      params: eventDesc.params || [],
      defaultMessage: eventDesc.defaultMessage || '',
    }
  }
  if (typeof eventDesc === 'string') {
    try {
      const desc = JSON.parse(eventDesc) as RawEventDescObject
      return {
        code: desc.code || '',
        params: desc.params || [],
        defaultMessage: desc.defaultMessage || '',
      }
    } catch (e) {
      return { code: '', params: [], defaultMessage: eventDesc }
    }
  }
  return { code: '', params: [], defaultMessage: '' }
}

/**
 * URL 安全校验：只允许 http(s) 协议；保留 "/path"、"?xxx"、"#xxx" 这三种相对形式。
 * 校验失败返回空串。
 */
export function safeUrl(url: unknown): string {
  const value = toText(url).trim()
  if (!value) return ''

  try {
    const parsed = new URL(value, window.location.origin)
    if (!['http:', 'https:'].includes(parsed.protocol)) {
      return ''
    }
    // 原值是 "/path"（非 //schemaless）、"?xxx"、"#xxx" 时，原样保留
    return /^(\/(?!\/)|[?#])/.test(value) ? value : parsed.href
  } catch (e) {
    return ''
  }
}

/** 解析字符串中内嵌 <a> 标签后得到的片段 */
export interface AnchorSegment {
  type: 'text' | 'link'
  text: string
  href?: string
}

const STRIP_TAG_REG = /<[^>]+>/g

/** 匹配内嵌 <a> 标签，兼容 target/_blank 等任意属性顺序 */
const ANCHOR_TAG_REG = /<a\b[^>]*\bhref="([^"]*)"[^>]*>([\s\S]*?)<\/a>/i

/**
 * 解析字符串中可能内嵌的 <a> 标签，返回可安全渲染的片段数组。
 * 仅保留 http/https/相对路径 的合法链接，其余降级为纯文本，避免 XSS。
 */
export function parseAnchors(value: unknown): AnchorSegment[] {
  const str = toText(value)
  if (!str) return []

  const segments: AnchorSegment[] = []
  const reg = new RegExp(ANCHOR_TAG_REG.source, 'gi')
  let match: RegExpExecArray | null
  let lastIndex = 0

  while ((match = reg.exec(str)) !== null) {
    if (match.index > lastIndex) {
      segments.push({ type: 'text', text: str.slice(lastIndex, match.index) })
    }
    const href = safeUrl(match[1])
    const text = (match[2] ?? '').replace(STRIP_TAG_REG, '')
    segments.push(href ? { type: 'link', href, text } : { type: 'text', text })
    lastIndex = reg.lastIndex
  }

  if (lastIndex < str.length) {
    segments.push({ type: 'text', text: str.slice(lastIndex) })
  }

  // 合并相邻纯文本段，避免渲染出多余空白
  return segments.reduce<AnchorSegment[]>((acc, seg) => {
    const prev = acc[acc.length - 1]
    if (seg.type === 'text' && prev && prev.type === 'text') {
      prev.text += seg.text
    } else {
      acc.push({ ...seg })
    }
    return acc
  }, [])
}
