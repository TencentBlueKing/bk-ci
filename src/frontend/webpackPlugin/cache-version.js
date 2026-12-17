const { createHash } = require('node:crypto')
const fs = require('node:fs')
const path = require('node:path')

// pnpm 的 peer 依赖组合会改变插件的物理路径，旧 pack 不能再按原路径反序列化。
const lockfile = path.resolve(__dirname, '../pnpm-lock.yaml')
const lockHash = createHash('sha256')
    .update(fs.readFileSync(lockfile))
    .digest('hex')

module.exports = function cacheVersion (projectDir) {
    const webpack = require.resolve('webpack/package.json', { paths: [projectDir] })
    return [lockHash, process.versions.node, require(webpack).version, webpack].join(':')
}
