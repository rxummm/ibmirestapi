import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import { visualizer } from 'rollup-plugin-visualizer'

// 开发端口 5174（ibmiops 占用 5173），
// '/api' 代理到本地后端 ibmirestapi（8080）。
export default defineConfig(({ mode }) => {
  // 包体分析：`npm run analyze`（等价于 ANALYZE=1 vite build），输出 dist/stats.html。
  const analyze = Boolean(process.env.ANALYZE) || mode === 'analyze'

  return {
    plugins: [
      vue(),
      // Element Plus 按需引入：模板里的 el-* 组件和 ElMessage 等 API 由插件注入。
      AutoImport({
        resolvers: [ElementPlusResolver()],
        dts: false,
      }),
      Components({
        resolvers: [ElementPlusResolver()],
        dts: false,
      }),
      analyze &&
        visualizer({
          filename: 'dist/stats.html',
          gzipSize: true,
          brotliSize: true,
          open: false,
        }),
    ],
    server: {
      port: 5174,
      proxy: {
        '/api': {
          target: 'http://localhost:8080',
          changeOrigin: true,
        },
      },
    },
    build: {
      rollupOptions: {
        output: {
          // 大依赖单独分包：首屏只加载 vue + element-plus，图表和富文本按路由懒加载。
          manualChunks(id) {
            if (!id.includes('node_modules')) return undefined
            if (id.includes('echarts') || id.includes('zrender')) return 'echarts'
            if (id.includes('@wangeditor')) return 'wangeditor'
            if (id.includes('element-plus')) return 'element-plus'
            if (id.includes('vue') || id.includes('pinia') || id.includes('@vue')) return 'vue'
            return undefined
          },
        },
      },
    },
  }
})
