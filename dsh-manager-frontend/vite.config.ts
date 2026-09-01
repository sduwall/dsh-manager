import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import { capabilityMock, CAPABILITY_MOCK_PATHS } from './mock/capabilityMock.mjs'

/**
 * 开发环境 mock 开关
 *  - true  : 命中 /api/v1/capability/** 的请求由前端 mock 接管（默认，便于后端未就绪时前端开发）
 *  - false : 关闭 mock，请求直接走 server.proxy → 后端
 *
 * 后端按 mock/capabilityMock.mjs 中注释的契约实现完成后，可通过环境变量关闭：
 *   VITE_DISABLE_CAPABILITY_MOCK=1 npm run dev
 */
const MOCK_ENABLED = process.env.VITE_DISABLE_CAPABILITY_MOCK !== '1'

/** vite 中间件：拦截能力分析相关接口，返回符合契约的 JSON */
function capabilityMockMiddleware() {
  return (req, res, next) => {
    if (!req.url || !MOCK_ENABLED) return next()
    const pathname = req.url.split('?')[0]
    const path = pathname.replace(/^\/api/, '')
    const handler = CAPABILITY_MOCK_PATHS.find((p) => path === p)
    if (!handler) return next()

    const q = {}
    const u = new URL(req.url, 'http://localhost')
    u.searchParams.forEach((v, k) => {
      q[k] = v
    })

    const body = capabilityMock[handler](q)
    const json = JSON.stringify(body)
    // 简洁的控制台提示，方便定位哪些请求走了 mock
    // eslint-disable-next-line no-console
    console.log(`[MOCK capability] ${handler} q=${JSON.stringify(q)}`)
    res.statusCode = 200
    res.setHeader('Content-Type', 'application/json; charset=utf-8')
    res.setHeader('Access-Control-Allow-Origin', '*')
    res.end(json)
  }
}

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [
    vue(),
    // Element Plus 按需引入
    AutoImport({
      resolvers: [ElementPlusResolver()],
    }),
    Components({
      resolvers: [ElementPlusResolver()],
    }),
    {
      // 注册 mock 中间件到 dev server 中，比 server.proxy 优先级更高
      name: 'dsh-capability-mock',
      configureServer(server) {
        server.middlewares.use(capabilityMockMiddleware())
      },
    },
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    proxy: {
      // 开发期代理 /api → 后端，避免跨域
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  build: {
    // 分包：图表库与框架分离，优化首屏
    rollupOptions: {
      output: {
        manualChunks: {
          'vue-vendor': ['vue', 'vue-router', 'pinia', 'axios'],
          'element-plus': ['element-plus'],
          echarts: ['echarts'],
        },
      },
    },
  },
})
