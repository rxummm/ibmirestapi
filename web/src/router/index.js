import { watch } from 'vue'
import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { i18n } from '../i18n'

const routes = [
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
      { path: '', redirect: { name: 'servers' } },
      {
        path: 'servers',
        name: 'servers',
        component: () => import('../views/admin/ServersView.vue'),
        // 固定标签（不可关闭），并进入 keep-alive 缓存
        meta: { titleKey: 'menu.servers', icon: 'Monitor', affix: true, cached: true },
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
  const auth = useAuthStore()

  if (to.meta.requiresAuth) {
    if (!auth.token) {
      return { name: 'login', query: { redirect: to.fullPath } }
    }
    // token 已过期：清理后重新登录
    if (auth.expiresAt && Date.now() >= auth.expiresAt) {
      auth.clear()
      return { name: 'login', query: { redirect: to.fullPath } }
    }
  }

  if (to.name === 'login' && auth.token) {
    const redirect = typeof to.query.redirect === 'string' ? to.query.redirect : ''
    if (redirect.startsWith('/') && !redirect.startsWith('/login')) {
      return { path: redirect }
    }
    return { name: 'servers' }
  }

  return true
})

// 浏览器标题跟随当前语言：路由跳转时计算一次，切换语言时再重算一次。
function updateTitle(route) {
  const appName = i18n.global.t('common.appName')
  const page = route.meta?.titleKey ? i18n.global.t(route.meta.titleKey) : ''
  document.title = page ? `${page} - ${appName}` : appName
}

router.afterEach((to) => updateTitle(to))
watch(i18n.global.locale, () => updateTitle(router.currentRoute.value))

export default router
