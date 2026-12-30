const { transformSync } = require('@babel/core')

// 登录组件内嵌了另一份 webpack 产物。webpack 5.76 的 eval 包装下，其 var 声明会遮蔽外层导出参数。
// 只改模块顶层绑定及其引用，保留字符串、属性名和其他作用域的同名变量。
module.exports = function loginUserinfoLoader (source) {
    const name = '__webpack_exports__'
    if (!source.includes(name)) return source
    const result = transformSync(source, {
        filename: this.resourcePath,
        babelrc: false,
        configFile: false,
        sourceMaps: this.sourceMap,
        plugins: [() => ({
            visitor: {
                Program ({ scope }) {
                    if (scope.hasOwnBinding(name)) {
                        scope.rename(name, scope.generateUidIdentifier('loginUserinfoExports').name)
                    }
                }
            }
        })]
    })
    this.callback(null, result.code, result.map)
}
