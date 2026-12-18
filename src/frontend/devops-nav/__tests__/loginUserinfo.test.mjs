import assert from 'node:assert/strict'
import { mkdtemp, rm } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import test from 'node:test'

const require = createRequire(import.meta.url)
const webpack = require('webpack')

test('导航登录组件经过 webpack 的 eval 包装后仍可初始化 Vue2 导出', async t => {
    const path = await mkdtemp(join(tmpdir(), 'bk-nav-login-'))
    t.after(() => rm(path, { recursive: true, force: true }))
    const entry = require.resolve('@blueking/login-userinfo/vue2')
    const stats = await new Promise((resolve, reject) => {
        webpack({
            mode: 'production',
            target: 'node',
            entry,
            devtool: 'eval-cheap-module-source-map',
            optimization: { minimize: false },
            module: {
                rules: [{ include: entry, loader: require.resolve('../login-userinfo-loader') }]
            },
            output: { path, filename: 'login.cjs', library: { type: 'commonjs2' } }
        }, (err, stats) => err ? reject(err) : resolve(stats))
    })
    assert.equal(stats.hasErrors(), false, stats.toString({ all: false, errors: true }))
    const component = require(join(path, 'login.cjs')).default
    assert.equal(component.name, 'LoginUserinfo')
    assert.equal(typeof component.render, 'function')
    assert.equal(typeof component.mounted, 'function')
})
