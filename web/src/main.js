import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'

import App from './App.vue'
import router from './router'
import { i18n } from './i18n'
// 主题模块加载即应用（明暗 + 主题色），登录页也能保持上次选择
import './composables/useTheme'
import { configureHttp } from './api/http'
import { useAuthStore } from './stores/auth'
import './styles/index.css'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(router)
app.use(i18n)
app.use(ElementPlus)

// 把 Pinia 中的 token 与 401 处理注入 Axios 拦截器，
// 避免 api/http.js 直接依赖 store / router 造成循环引用。
const auth = useAuthStore(pinia)
configureHttp({
  tokenProvider: () => auth.token,
  unauthorizedHandler: () => {
    auth.clear()
    if (router.currentRoute.value.name !== 'login') {
      router.replace({
        name: 'login',
        query: { redirect: router.currentRoute.value.fullPath },
      })
    }
  },
})

app.mount('#app')
