import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import Vue from 'vue'

// 保留组件的 Vue 2 computed/watch 和请求逻辑，仅替换构建期依赖。
function component (path, dependencies) {
    const source = readFileSync(new URL(path, import.meta.url), 'utf8')
    const script = source.split('export default ')[1].split('</script>')[0]
        .replace(/components: \{[\s\S]*?\n        \},/, '')
    return new Function(...Object.keys(dependencies), `return ${script}`)(...Object.values(dependencies))
}

function setup () {
    const bus = new Vue()
    const subscriptions = []
    const routes = []
    const badge = new Vue({
        ...component('../../Badge.vue', {
            bus,
            BADGE_URL_PREFIX: 'https://example.com',
            location: { origin: 'https://example.com' }
        }),
        render: h => h('img'),
        propsData: { projectId: 'demo', pipelineId: 'p1' }
    }).$mount()
    const options = component('../index.vue', {
        bus,
        mapActions: () => ({}),
        mapGetters: () => ({}),
        mapState: () => ({}),
        flatSearchKey: () => ({}),
        convertFileSize: String,
        watchRealtime (options) {
            const task = { ...options, dispose () { this.disposed = true } }
            subscriptions.push(task)
            return task
        }
    })
    const history = new Vue({
        ...options,
        data: () => ({
            historyPageStatus: { page: 1, pageSize: 20, query: {}, searchKey: [] },
            buildHistories: [],
            isLoading: false
        }),
        beforeCreate () {
            this.$route = { params: Vue.observable({ projectId: 'demo', pipelineId: 'p1' }), query: {} }
            this.$router = { push: route => routes.push(route) }
        },
        methods: {
            ...options.methods,
            setHistoryPageStatus (patch) {
                this.historyPageStatus = { ...this.historyPageStatus, ...patch }
            }
        }
    })
    history.startRealtimeHistory()
    return { history, badge, routes, subscriptions }
}

test('无发布版本时空态接收三次执行，状态变化只刷新展示徽章', async () => {
    const { history, badge, routes, subscriptions } = setup()
    assert.deepEqual(subscriptions[0].topics, ['ph:demo:p1'])
    const markdown = badge.markdownLinkUrl
    const image = badge.badgeImageUrl
    for (const count of [0, 1, 2, 3, 3]) {
        const previous = badge.displayBadgeUrl
        history.requestPipelinesHistory = async () => {
            history.setHistoryPageStatus({ isQuerying: false })
            return { count, records: Array.from({ length: count }, (_, id) => ({ id })) }
        }
        await subscriptions[0].load()
        await Vue.nextTick()
        assert.equal(history.buildHistoryList.length, count)
        assert.equal(history.isLoading, false)
        assert.notEqual(badge.displayBadgeUrl, previous)
        assert.equal(badge.badgeImageUrl, image)
        assert.equal(badge.markdownLinkUrl, markdown)
    }
    assert.deepEqual(routes, [])
    badge.$destroy()
    const previous = badge.displayBadgeUrl
    await subscriptions[0].load()
    await Vue.nextTick()
    assert.equal(badge.displayBadgeUrl, previous)
})

test('版本晚于订阅确认时接受在途历史，分页仍正常同步 URL', async () => {
    const { history, badge, routes, subscriptions } = setup()
    let resolve
    history.requestPipelinesHistory = () => new Promise(done => { resolve = done })
    const pending = subscriptions[0].load()
    Vue.set(history.$route.params, 'version', '1')
    resolve({ count: 1, records: [{ id: 'first' }] })
    await pending
    await Vue.nextTick()
    assert.equal(history.buildHistoryList[0].id, 'first')
    assert.deepEqual(routes, [])
    history.setHistoryPageStatus({ page: 2 })
    await Vue.nextTick()
    assert.deepEqual(routes, [{ query: { page: '2', pageSize: '20' } }])
    badge.$destroy()
})

test('切换流水线立即回查，旧响应和其他流水线不能更新当前徽章', async () => {
    const { history, badge, subscriptions } = setup()
    const previous = badge.displayBadgeUrl
    let resolve
    history.requestPipelinesHistory = () => new Promise(done => { resolve = done })
    const pending = subscriptions[0].load()
    history.$route.params.pipelineId = 'p2'
    await Vue.nextTick()
    assert.equal(subscriptions[0].disposed, true)
    assert.equal(subscriptions[1].immediate, true)
    history.requestPipelinesHistory = async () => ({ count: 1, records: [{ id: 'new' }] })
    await subscriptions[1].load()
    resolve({ count: 1, records: [{ id: 'old' }] })
    await pending
    await Vue.nextTick()
    assert.equal(history.buildHistoryList[0].id, 'new')
    assert.equal(badge.displayBadgeUrl, previous)
    badge.$destroy()
})
