import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'

/**
 * 后端地址：所有 /api 请求经 server.proxy 转发到真实后端。
 * 后端端口非 8080 时用环境变量覆盖（如沙箱会注入 SERVER__PORT 改变 Spring 端口）：
 *   VITE_PROXY_TARGET=http://localhost:53689 npm run dev
 * 注：本机 Java 只监听 IPv6，Node 解析 localhost 可能优先 IPv4 而被 IDE 代理抢占，
 *     此时需显式写 http://[::1]:53689。
 */
const PROXY_TARGET = process.env.VITE_PROXY_TARGET || 'http://localhost:8080'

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
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    proxy: {
      // 开发期代理 /api → 后端，避免跨域（插件/技能分析等接口已全部走真实后端）
      '/api': {
        target: PROXY_TARGET,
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
