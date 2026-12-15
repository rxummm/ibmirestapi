import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  test: {
    environment: 'jsdom',
    // 只跑 src 下的单元测试，避免把 e2e 的 Playwright 用例当成 Vitest 用例。
    include: ['src/**/*.spec.ts'],
  },
})
