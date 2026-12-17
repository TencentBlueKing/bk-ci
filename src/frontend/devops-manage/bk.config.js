const path = require('path')

module.exports = {
  host: process.env.BK_APP_HOST,
  port: process.env.BK_APP_PORT,
  publicPath: process.env.BK_STATIC_URL,
  outputDir: process.env.BK_OUTPUT_DIR,
  cache: true,
  open: false,
  replaceStatic: {
    key: process.env.BK_STATIC_URL
  },
  typescript: true,
  parseNodeModules: false,
  resource: {
    main: {
      entry: './src/main',
      html: {
        filename: process.env.BK_HTML_NAME,
        template: './index.html',
      },
    },
  },
  chainWebpack (config) {
    const cache = config.get('cache')
    if (cache && cache.type === 'filesystem') {
      const cliDir = path.dirname(require.resolve('peer-cli-service-webpack/package.json'))
      config.cache({ ...cache, version: require('../webpackPlugin/cache-version')(cliDir) })
    }

    config.resolve
      .alias
      .clear()
      .set('@', path.join(__dirname, 'src'))

    config.resolveLoader
      .modules
      .clear()
      .add('node_modules')
      .add(path.join(__dirname, 'node_modules'))

      
    config.merge({
      resolve: {
        alias: {
          vue$: path.join(__dirname, 'node_modules/vue/index.js'),
        },
      }
    })

    return config
  }
};
