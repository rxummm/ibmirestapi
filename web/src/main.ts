import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { ElLoading } from 'element-plus'
import 'element-plus/theme-chalk/dark/css-vars.css'
// Element Plus 组件按需引入（unplugin-vue-components），
// 这里只补命令式 API（ElMessage / ElMessageBox）与 v-loading 指令的样式。
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'
import 'element-plus/es/components/overlay/style/css'
import 'element-plus/es/components/loading/style/css'

import App from './App.vue'
import router from './router'
import { i18n } from './i18n'
// 主题模块加载即应用（明暗 + 主题色），登录页也能保持上次选择
import './composables/useTheme'
import { configureHttp } from './api/http'
import { useAuthStore } from './stores/auth'
import { disablePreferenceSync } from './composables/usePreferences'
import { reportError } from './utils/errorReporter'
import './styles/index.css'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(router)
app.use(i18n)
// v-loading 是 Element Plus 指令，按需引入模式下需要显式注册。
app.use(ElLoading)

// 把 Pinia 中的 token 与 401 处理注入 Axios 拦截器，
// 避免 api/http.js 直接依赖 store / router 造成循环引用。
const auth = useAuthStore(pinia)
configureHttp({
  tokenProvider: () => auth.token,
  unauthorizedHandler: () => {
    auth.clear()
    disablePreferenceSync()
    if (router.currentRoute.value.name !== 'login') {
      router.replace({
        name: 'login',
        query: { redirect: router.currentRoute.value.fullPath },
      })
    }
  },
})

// 全局兜底：未捕获的运行时异常与未处理的 Promise 拒绝统一上报。
window.addEventListener('error', (event) => {
  reportError(event.error ?? event.message, {
    source: 'window.error',
    request: event.filename ? { url: event.filename, line: event.lineno } : undefined,
  })
})
window.addEventListener('unhandledrejection', (event) => {
  reportError(event.reason, { source: 'unhandledrejection' })
})

app.mount('#app')
