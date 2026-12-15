import js from '@eslint/js'
import pluginVue from 'eslint-plugin-vue'
import globals from 'globals'
import tsParser from '@typescript-eslint/parser'
import tsPlugin from '@typescript-eslint/eslint-plugin'

/**
 * ESLint flat config。
 *
 * - JavaScript：@eslint/js 推荐规则
 * - TypeScript：@typescript-eslint/parser 解析（.ts 与 <script lang="ts">）
 * - Vue：eslint-plugin-vue 的 essential 规则（不含排版规则，排版交给 Prettier）
 * - 浏览器全局变量；配置文件与脚本使用 Node 全局变量
 */
export default [
  {
    ignores: [
      'dist/**',
      'node_modules/**',
      'coverage/**',
      'test-results/**',
      // OpenAPI 生成文件：由 npm run gen:api 输出，禁止手改
      'src/types/api.d.ts',
    ],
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
    // .ts 文件：直接使用 TypeScript 解析器。
    files: ['**/*.ts'],
    plugins: { '@typescript-eslint': tsPlugin },
    languageOptions: {
      parser: tsParser,
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: {
        ...globals.browser,
      },
    },
    rules: {
      'no-unused-vars': 'off',
      '@typescript-eslint/no-unused-vars': [
        'error',
        { argsIgnorePattern: '^_', varsIgnorePattern: '^_', caughtErrors: 'none' },
      ],
    },
  },
  {
    // <script lang="ts">：vue-eslint-parser 负责模板，脚本交给 TypeScript 解析器。
    files: ['**/*.vue'],
    plugins: { '@typescript-eslint': tsPlugin },
    languageOptions: {
      parserOptions: { parser: tsParser },
    },
    rules: {
      'no-unused-vars': 'off',
      '@typescript-eslint/no-unused-vars': [
        'error',
        { argsIgnorePattern: '^_', varsIgnorePattern: '^_', caughtErrors: 'none' },
      ],
    },
  },
  {
    // 单元测试与构建脚本运行在 Node 下。
    files: ['**/*.spec.{js,ts}', 'scripts/**/*.mjs', '*.config.js'],
    languageOptions: {
      globals: {
        ...globals.node,
      },
    },
  },
]
