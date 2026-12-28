import { readFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { parseArgs } from 'node:util'
import { installLogPanelReplay } from './logPanelReplay.fixture.mjs'

// From src/frontend, reuse the workspace's browser tooling:
// pnpm --filter devops-flow exec node ../devops-pipeline/src/components/ExecDetail/log-panel/__tests__/runLogPanelReplay.mjs \
//   --url 'https://<dev-host>/console/pipeline/<project>/<pipeline>/detail/<build>' --log '/path/to/Unity.log'
// Use a console URL wired to the Hub-managed bundle. Run again to restart the live replay.
const usage = 'Usage: runLogPanelReplay.mjs --url <build detail URL> --log <Unity.log> [--storage-state <Playwright state>]'
const { values } = parseArgs({
    options: {
        url: { type: 'string' },
        log: { type: 'string' },
        'storage-state': { type: 'string' },
        help: { type: 'boolean', short: 'h' }
    }
})
if (values.help) {
    console.log(usage)
    process.exit(0)
}
if (!values.url || !values.log) throw new Error(usage)

const require = createRequire(`${process.cwd()}/package.json`)
const { chromium } = require('@playwright/test')
const input = await readFile(values.log, 'utf8')
const browser = await chromium.launch({ channel: 'chrome', headless: false })
try {
    const context = await browser.newContext({ storageState: values['storage-state'] })
    const page = await context.newPage()
    await installLogPanelReplay(context, {
        buildUrl: values.url,
        input,
        onResponse (direction, query, result) {
            const cursor = query.get('endLineNo') ?? query.get('startLineNo') ?? '-'
            console.log(`${direction} cursor=${cursor} rows=${result.logs.length} range=${result.startLineNo ?? '-'}..${result.endLineNo ?? '-'} finished=${result.finished}`)
        }
    })
    console.log('打开 Job / Step 日志，上拖右侧预览至顶部触发历史分页；回包前反向拖动，回到底部观察实时追加。关闭浏览器退出。')
    const closed = new Promise(resolve => browser.once('disconnected', resolve))
    await page.goto(values.url, { waitUntil: 'domcontentloaded' })
    await closed
} finally {
    if (browser.isConnected()) await browser.close()
}
