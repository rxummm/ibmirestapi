import js from '@eslint/js'
import pluginVue from 'eslint-plugin-vue'
import globals from 'globals'

/**
 * ESLint flat config。
 *
 * - JavaScript：@eslint/js 推荐规则
 * - Vue：eslint-plugin-vue 的 essential 规则（不含排版规则，排版交给 Prettier）
 * - 浏览器全局变量；配置文件与脚本使用 Node 全局变量
 */
export default [
  {
    ignores: ['dist/**', 'node_modules/**', 'coverage/**', 'test-results/**'],
  },
  js.configs.recommended,
  ...pluginVue.configs['flat/essential'],
  {
    files: ['**/*.{js,mjs,vue}'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: {
        ...globals.browser,
      },
    },
    rules: {
      'no-unused-vars': [
        'error',
        { argsIgnorePattern: '^_', varsIgnorePattern: '^_', caughtErrors: 'none' },
      ],
      // 视图组件显式声明的小写名称与路由 name / keep-alive 缓存一一对应，
      // 例如 defineOptions({ name: 'menus' })，因此不强制多单词。
      'vue/multi-word-component-names': 'off',
    },
  },
  {
    // 单元测试与构建脚本运行在 Node 下。
    files: ['**/*.spec.js', 'scripts/**/*.mjs', '*.config.js'],
    languageOptions: {
      globals: {
        ...globals.node,
      },
    },
  },
]
