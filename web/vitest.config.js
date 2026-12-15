import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  test: {
    environment: 'jsdom',
    // 只跑 src 下的单元测试，避免把 e2e 的 Playwright 用例当成 Vitest 用例。
    include: ['src/**/*.spec.ts'],
    // 注册 vitest-axe 匹配器（可访问性测试）。
    setupFiles: ['src/test/setup.ts'],
    coverage: {
      provider: 'v8',
      reporter: ['text', 'html'],
      thresholds: {
        lines: 50,
        functions: 50,
        branches: 40,
        statements: 50,
      },
    },
  },
})
