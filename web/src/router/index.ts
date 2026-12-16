import { watch } from 'vue'
import {
  createRouter,
  createWebHistory,
  type RouteLocationNormalized,
  type RouteRecordRaw,
} from 'vue-router'
import { ElMessage } from 'element-plus'
import NProgress from 'nprogress'
import 'nprogress/nprogress.css'
import { useAuthStore } from '../stores/auth'
import { useTagsStore } from '../stores/tags'
import { i18n } from '../i18n'

// 顶部路由进度条：不要转圈，只保留进度条本身。
NProgress.configure({ showSpinner: false })

declare module 'vue-router' {
  interface RouteMeta {
    titleKey?: string
    cached?: boolean
    hideTags?: boolean
    icon?: string
    affix?: boolean
    requiresAuth?: boolean
  }
}

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('../views/LoginView.vue'),
    // 登录页不生成标签
    meta: { titleKey: 'menu.login', hideTags: true },
  },
  {
    path: '/admin',
    component: () => import('../layouts/AdminLayout.vue'),
    meta: { requiresAuth: true },
    children: [
      { path: '', redirect: { name: 'dashboard' } },
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('../views/admin/DashboardView.vue'),
        // 固定标签（不可关闭），作为默认首页
        meta: { titleKey: 'menu.dashboard', icon: 'DataAnalysis', affix: true, cached: true },
      },
      {
        path: 'servers',
        name: 'servers',
        component: () => import('../views/admin/ServersView.vue'),
        meta: { titleKey: 'menu.servers', icon: 'Monitor', cached: true },
      },
      {
        path: 'clients',
        name: 'clients',
        component: () => import('../views/admin/ClientsView.vue'),
        meta: { titleKey: 'menu.clients', icon: 'User', cached: true },
      },
      {
        path: 'token-tool',
        name: 'token-tool',
        component: () => import('../views/admin/TokenToolView.vue'),
        meta: { titleKey: 'menu.tokenTool', icon: 'MagicStick', cached: true },
      },
      {
        path: 'tools/data',
        name: 'tools-data',
        component: () => import('../views/admin/tools/DataBrowserView.vue'),
        meta: { titleKey: 'menu.data', icon: 'Search', cached: true },
      },
      {
        path: 'tools/query',
        name: 'tools-query',
        component: () => import('../views/admin/tools/QueryView.vue'),
        meta: { titleKey: 'menu.query', icon: 'Search', cached: true },
      },
      {
        path: 'tools/modules',
        name: 'tools-modules',
        component: () => import('../views/admin/tools/ModuleTestView.vue'),
        meta: { titleKey: 'menu.moduleTest', icon: 'Tickets', cached: true },
      },
      {
        path: 'ops/jobs',
        name: 'ops-jobs',
        component: () => import('../views/admin/ops/JobsView.vue'),
        meta: { titleKey: 'menu.opsJobs', icon: 'List', cached: true },
      },
      {
        path: 'ops/messages',
        name: 'ops-messages',
        component: () => import('../views/admin/ops/MessagesView.vue'),
        meta: { titleKey: 'menu.opsMessages', icon: 'Message', cached: true },
      },
      {
        path: 'ops/performance',
        name: 'ops-performance',
        component: () => import('../views/admin/ops/PerformanceView.vue'),
        meta: { titleKey: 'menu.opsPerformance', icon: 'DataLine', cached: true },
      },
      {
        path: 'ops/storage',
        name: 'ops-storage',
        component: () => import('../views/admin/ops/StorageView.vue'),
        meta: { titleKey: 'menu.opsStorage', icon: 'Coin', cached: true },
      },
      {
        path: 'ops/users',
        name: 'ops-users',
        component: () => import('../views/admin/ops/UsersView.vue'),
        meta: { titleKey: 'menu.opsUsers', icon: 'User', cached: true },
      },
      {
        path: 'ops/work',
        name: 'ops-work',
        component: () => import('../views/admin/ops/WorkManagementView.vue'),
        meta: { titleKey: 'menu.opsWork', icon: 'Grid', cached: true },
      },
      {
        path: 'system',
        name: 'system',
        component: () => import('../views/admin/SystemView.vue'),
        meta: { titleKey: 'menu.system', icon: 'Cpu', cached: true },
      },
      {
        path: 'audit',
        name: 'audit',
        component: () => import('../views/admin/AuditView.vue'),
        meta: { titleKey: 'menu.audit', icon: 'Document', cached: true },
      },
      {
        path: 'access',
        name: 'access',
        component: () => import('../views/admin/AccessView.vue'),
        meta: { titleKey: 'menu.access', icon: 'Lock', cached: true },
      },
      {
        path: 'access-requests',
        name: 'access-requests',
        component: () => import('../views/admin/AccessRequestsView.vue'),
        meta: { titleKey: 'menu.accessRequests', icon: 'DocumentChecked', cached: true },
      },
      {
        path: 'menus',
        name: 'menus',
        component: () => import('../views/admin/MenusView.vue'),
        meta: { titleKey: 'menu.menus', icon: 'Menu', cached: true },
      },
      {
        path: 'approvers',
        name: 'approvers',
        component: () => import('../views/admin/ApproversView.vue'),
        meta: { titleKey: 'menu.approvers', icon: 'UserFilled', cached: true },
      },
      {
        path: 'password-reset',
        name: 'password-reset',
        component: () => import('../views/admin/PasswordResetView.vue'),
        meta: { titleKey: 'menu.passwordReset', icon: 'Key' },
      },
      {
        path: 'help',
        name: 'help',
        component: () => import('../views/admin/HelpView.vue'),
        meta: { titleKey: 'menu.help', icon: 'QuestionFilled' },
      },
      {
        path: 'about',
        name: 'about',
        component: () => import('../views/admin/AboutView.vue'),
        meta: { titleKey: 'menu.about', icon: 'InfoFilled' },
      },
      {
        path: '403',
        name: 'forbidden',
        component: () => import('../views/ForbiddenView.vue'),
        meta: { titleKey: 'menu.forbidden', icon: 'Lock', hideTags: true },
      },
      {
        path: '500',
        name: 'server-error',
        component: () => import('../views/ServerErrorView.vue'),
        meta: { titleKey: 'menu.serverError', icon: 'CircleClose', hideTags: true },
      },
      {
        path: ':pathMatch(.*)*',
        name: 'not-found',
        component: () => import('../views/NotFoundView.vue'),
        meta: { titleKey: 'menu.notFound', icon: 'Warning', hideTags: true },
      },
    ],
  },
  { path: '/', redirect: '/admin' },
  // 未登录时直接显示 404；已登录时转到管理布局内的 404（带面包屑和标签栏）
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found-public',
    component: () => import('../views/NotFoundView.vue'),
    meta: { titleKey: 'menu.notFound', hideTags: true },
    beforeEnter: (to) => (useAuthStore().token ? { path: '/admin' + to.fullPath } : true),
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

router.beforeEach((to) => {
  // 重定向会再次进入守卫：已在运行时不再重复 start，避免进度条被重置。
  if (!NProgress.isStarted()) NProgress.start()
  const auth = useAuthStore()

  if (to.meta.requiresAuth) {
    if (!auth.token) {
      return { name: 'login', query: { redirect: to.fullPath } }
    }
    // token 已过期：清理认证与标签后重新登录
    if (auth.expiresAt && Date.now() >= auth.expiresAt) {
      auth.clear()
      useTagsStore().clear()
      ElMessage.warning(i18n.global.t('header.sessionExpired'))
      return { name: 'login', query: { redirect: to.fullPath } }
    }
  }

  if (to.name === 'login' && auth.token) {
    const redirect = typeof to.query.redirect === 'string' ? to.query.redirect : ''
    if (redirect.startsWith('/') && !redirect.startsWith('/login')) {
      return { path: redirect }
    }
    return { name: 'dashboard' }
  }

  return true
})

// 浏览器标题跟随当前语言：路由跳转时计算一次，切换语言时再重算一次。
function updateTitle(route: RouteLocationNormalized): void {
  const appName = i18n.global.t('common.appName')
  const page = route.meta?.titleKey ? i18n.global.t(route.meta.titleKey) : ''
  document.title = page ? `${page} - ${appName}` : appName
}

router.afterEach((to) => {
  NProgress.done()
  updateTitle(to)
})
// 守卫抛错或组件加载失败时也结束进度条，避免卡在半路。
router.onError(() => NProgress.done())
watch(i18n.global.locale, () => updateTitle(router.currentRoute.value))

export default router
