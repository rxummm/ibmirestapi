import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 开发端口 5174（ibmiops 占用 5173），
// '/api' 代理到本地后端 ibmirestapi（8080）。
export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5174,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
