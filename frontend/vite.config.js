import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { phoneBridge } from './phone/lan.mjs'

export default defineConfig({
  plugins: [vue(), phoneBridge()],
  build: {
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (id.includes('/node_modules/zrender/')) return 'chart-renderer'
        }
      }
    }
  },
  server: {
    port: 5173,
    proxy: {
      '/api/stream': {
        target: 'http://127.0.0.1:8088',
        changeOrigin: true,
        timeout: 0,
        proxyTimeout: 0,
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq) => {
            proxyReq.setHeader('Connection', 'keep-alive')
            proxyReq.setHeader('Cache-Control', 'no-cache')
          })
          proxy.on('proxyRes', (proxyRes) => {
            proxyRes.headers['cache-control'] = 'no-cache, no-transform'
            proxyRes.headers['x-accel-buffering'] = 'no'
            delete proxyRes.headers['content-encoding']
          })
        }
      },
      '/api': {
        target: 'http://127.0.0.1:8088',
        changeOrigin: true
      }
    }
  }
})
