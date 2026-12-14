<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowDown,
  Brush,
  Check,
  CircleCheckFilled,
  Close,
  Cpu,
  Document,
  DocumentChecked,
  Expand,
  Fold,
  FullScreen,
  HomeFilled,
  Key,
  Lock,
  MagicStick,
  Menu,
  Monitor,
  Moon,
  Sunny,
  SwitchButton,
  User,
  UserFilled,
} from '@element-plus/icons-vue'
import { useAuthStore } from '../stores/auth'
import { useTagsStore } from '../stores/tags'
import TokenCountdown from '../components/TokenCountdown.vue'
import TagsView from '../components/TagsView.vue'
import { useTheme } from '../composables/useTheme'
import { setLocale } from '../i18n'
import { STORAGE_KEYS } from '../constants/storageKeys'
import { MENU_ICONS } from '../constants/menuIcons'
import { readString, writeString } from '../utils/storage'

const auth = useAuthStore()
const tagsStore = useTagsStore()
const route = useRoute()
const router = useRouter()
const { t, locale } = useI18n()
const { isDark, themeColor, themeColors, toggleTheme, setThemeColor } = useTheme()

/* ---------------- 侧边栏折叠（持久化） ---------------- */
const collapsed = ref(readString(STORAGE_KEYS.collapsed) === '1')
watch(collapsed, (value) => writeString(STORAGE_KEYS.collapsed, value ? '1' : '0'))

function toggleCollapsed() {
  collapsed.value = !collapsed.value
}

/* ---------------- 面包屑 ---------------- */
const activeMenu = computed(() => route.path)
const currentTitle = computed(() => (route.meta.titleKey ? t(route.meta.titleKey) : ''))
const currentIcon = computed(() => MENU_ICONS[route.meta.icon] || null)

function handleMenuSelect(index) {
  router.push(index)
}

function goHome() {
  router.push({ name: 'servers' })
}

/* ---------------- 顶栏操作 ---------------- */
const isFullscreen = ref(false)

function toggleFullscreen() {
  if (!document.fullscreenElement) {
    document.documentElement.requestFullscreen?.()
  } else {
    document.exitFullscreen?.()
  }
}

function syncFullscreen() {
  isFullscreen.value = Boolean(document.fullscreenElement)
}

function handleThemeColor(name) {
  setThemeColor(name)
  ElMessage.success(t('theme.changed'))
}

function toggleLocale() {
  setLocale(locale.value === 'en-US' ? 'zh-CN' : 'en-US')
}

/* ---------------- 当前管理员 ---------------- */
const userInitial = computed(() => auth.username?.charAt(0).toUpperCase() || '?')

function handleUserCommand(command) {
  if (command === 'logout') {
    handleLogout()
  }
}

/* ---------------- 登录欢迎提示 ---------------- */
let welcomeTimer = null
watch(
  () => auth.welcome,
  (value) => {
    if (welcomeTimer) clearTimeout(welcomeTimer)
    if (value) {
      welcomeTimer = setTimeout(() => auth.dismissWelcome(), 3000)
    }
  },
  { immediate: true },
)

async function handleLogout() {
  try {
    await ElMessageBox.confirm(t('header.logoutConfirm'), t('header.logoutTitle'), {
      confirmButtonText: t('header.logout'),
      cancelButtonText: t('common.cancel'),
      type: 'warning',
    })
  } catch {
    return
  }
  auth.clear()
  // 退出时清空标签页，避免下一个登录用户看到上一个用户的标签
  tagsStore.clear()
  router.replace({ name: 'login' })
}

onMounted(() => {
  document.addEventListener('fullscreenchange', syncFullscreen)
})
onBeforeUnmount(() => {
  document.removeEventListener('fullscreenchange', syncFullscreen)
  if (welcomeTimer) clearTimeout(welcomeTimer)
})
</script>

<template>
  <el-container class="app-layout">
    <el-aside :width="collapsed ? '64px' : '220px'" class="app-aside">
      <div class="brand" @click="goHome">
        <el-icon v-if="collapsed" :size="20"><Monitor /></el-icon>
        <span v-else>{{ t('admin.brand') }}</span>
      </div>

      <el-scrollbar class="menu-scroll">
        <el-menu
          class="app-menu"
          :default-active="activeMenu"
          :collapse="collapsed"
          :collapse-transition="false"
          unique-opened
          @select="handleMenuSelect"
        >
          <el-menu-item index="/admin/servers">
            <el-icon><Monitor /></el-icon>
            <template #title>{{ t('menu.servers') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/clients">
            <el-icon><User /></el-icon>
            <template #title>{{ t('menu.clients') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/token-tool">
            <el-icon><MagicStick /></el-icon>
            <template #title>{{ t('menu.tokenTool') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/system">
            <el-icon><Cpu /></el-icon>
            <template #title>{{ t('menu.system') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/audit">
            <el-icon><Document /></el-icon>
            <template #title>{{ t('menu.audit') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/access">
            <el-icon><Lock /></el-icon>
            <template #title>{{ t('menu.access') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/menus">
            <el-icon><Menu /></el-icon>
            <template #title>{{ t('menu.menus') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/approvers">
            <el-icon><UserFilled /></el-icon>
            <template #title>{{ t('menu.approvers') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/access-requests">
            <el-icon><DocumentChecked /></el-icon>
            <template #title>{{ t('menu.accessRequests') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/password-reset">
            <el-icon><Key /></el-icon>
            <template #title>{{ t('menu.passwordReset') }}</template>
          </el-menu-item>
        </el-menu>
      </el-scrollbar>
    </el-aside>

    <el-container class="app-body">
      <el-header class="app-header">
        <div class="header-left">
          <el-tooltip
            :content="collapsed ? t('header.expand') : t('header.collapse')"
            placement="bottom"
          >
            <button
              type="button"
              class="header-action-btn"
              :aria-label="collapsed ? t('header.expand') : t('header.collapse')"
              @click="toggleCollapsed"
            >
              <el-icon :size="18"><component :is="collapsed ? Expand : Fold" /></el-icon>
            </button>
          </el-tooltip>

          <el-breadcrumb separator="/" class="breadcrumb">
            <el-breadcrumb-item :to="{ name: 'servers' }">
              <span class="breadcrumb-link">
                <el-icon><HomeFilled /></el-icon>
                <span>{{ t('header.home') }}</span>
              </span>
            </el-breadcrumb-item>
            <el-breadcrumb-item v-if="currentTitle">
              <span class="breadcrumb-link">
                <el-icon v-if="currentIcon"><component :is="currentIcon" /></el-icon>
                <span>{{ currentTitle }}</span>
              </span>
            </el-breadcrumb-item>
          </el-breadcrumb>
        </div>

        <div class="header-right">
          <el-tooltip :content="t('header.themeColor')" placement="bottom">
            <el-dropdown trigger="click" @command="handleThemeColor">
              <button
                type="button"
                class="header-action-btn"
                :aria-label="t('header.themeColor')"
              >
                <el-icon :size="16"><Brush /></el-icon>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item
                    v-for="option in themeColors"
                    :key="option.name"
                    :command="option.name"
                  >
                    <span class="theme-color-dot" :style="{ background: option.color }" />
                    <span :class="{ 'theme-active': themeColor === option.name }">
                      {{ t(option.labelKey) }}
                    </span>
                    <el-icon v-if="themeColor === option.name" class="theme-checked">
                      <Check />
                    </el-icon>
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </el-tooltip>

          <el-tooltip
            :content="isDark ? t('header.light') : t('header.dark')"
            placement="bottom"
          >
            <button
              type="button"
              class="header-action-btn"
              :aria-label="isDark ? t('header.light') : t('header.dark')"
              @click="toggleTheme"
            >
              <el-icon :size="16"><component :is="isDark ? Sunny : Moon" /></el-icon>
            </button>
          </el-tooltip>

          <el-tooltip :content="t('header.language')" placement="bottom">
            <button
              type="button"
              class="header-action-btn header-locale"
              :aria-label="t('header.language')"
              @click="toggleLocale"
            >
              <span>{{ locale === 'en-US' ? 'EN' : '中文' }}</span>
            </button>
          </el-tooltip>

          <el-tooltip
            :content="isFullscreen ? t('header.exitFullscreen') : t('header.fullscreen')"
            placement="bottom"
          >
            <button
              type="button"
              class="header-action-btn"
              :aria-label="isFullscreen ? t('header.exitFullscreen') : t('header.fullscreen')"
              @click="toggleFullscreen"
            >
              <el-icon :size="16"><FullScreen /></el-icon>
            </button>
          </el-tooltip>

          <el-tooltip placement="bottom">
            <template #content>
              <div v-for="server in auth.servers" :key="server">{{ server }}</div>
              <div v-if="!auth.servers.length">-</div>
            </template>
            <span class="header-meta managed-count">
              {{ t('header.managedServers') }} {{ auth.servers.length }}
            </span>
          </el-tooltip>

          <el-dropdown trigger="click" @command="handleUserCommand">
            <span class="user-dropdown">
              <el-avatar :size="26" class="user-avatar">{{ userInitial }}</el-avatar>
              <span class="header-user-name">{{ auth.username || '-' }}</span>
              <el-icon :size="12"><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item disabled>
                  <div class="user-meta">
                    <div class="user-meta-name">{{ auth.username || '-' }}</div>
                    <div class="user-meta-sub">
                      {{ t('header.loginServer') }}: {{ auth.admin?.serverId || '-' }}
                    </div>
                    <div class="user-meta-sub">
                      {{ t('header.managedServers') }}: {{ auth.servers.join(', ') || '-' }}
                    </div>
                    <TokenCountdown />
                  </div>
                </el-dropdown-item>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon>{{ t('header.logout') }}
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <TagsView />

      <el-main class="app-main">
        <router-view v-slot="{ Component, route: currentRoute }">
          <keep-alive :include="tagsStore.cachedViews" :max="20">
            <component
              :is="Component"
              :key="currentRoute.path + '-' + (tagsStore.refreshKeys[currentRoute.path] || 0)"
            />
          </keep-alive>
        </router-view>
      </el-main>
    </el-container>

    <Transition name="slide-right">
      <div v-if="auth.welcome" class="welcome-toast" role="status">
        <el-icon class="welcome-toast__icon"><CircleCheckFilled /></el-icon>
        <div class="welcome-toast__body">
          <div class="welcome-toast__title">{{ t('login.welcomeTitle') }}</div>
          <div class="welcome-toast__message">
            {{ t('login.welcomeMessage', { username: auth.welcome.username }) }}
          </div>
        </div>
        <button
          type="button"
          class="welcome-toast__close"
          :aria-label="t('login.welcomeClose')"
          @click="auth.dismissWelcome()"
        >
          <el-icon><Close /></el-icon>
        </button>
      </div>
    </Transition>
  </el-container>
</template>

<style scoped>
.breadcrumb-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.breadcrumb-link .el-icon {
  font-size: var(--app-font-md);
}

.header-locale {
  width: auto;
  gap: 2px;
  padding: 0 8px;
  font-size: var(--app-font-sm);
}

.theme-color-dot {
  display: inline-block;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  margin-right: 8px;
  vertical-align: middle;
  border: 1px solid var(--app-border);
}

.theme-active {
  font-weight: 600;
}

.theme-checked {
  margin-left: auto;
  font-size: var(--app-font-md);
  color: var(--app-primary);
}

.header-user {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.user-avatar {
  background: var(--app-primary);
  color: var(--app-text-on-primary);
  font-size: var(--app-font-xs);
  flex-shrink: 0;
}

.header-user-name {
  max-width: 100px;
  overflow: hidden;
  font-size: var(--app-font-sm);
  color: var(--app-text-secondary);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.managed-servers {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
  overflow: hidden;
}

.header-meta {
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
  white-space: nowrap;
}

.managed-count {
  cursor: default;
}

.user-dropdown {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 8px;
  border-radius: var(--app-radius-md);
  cursor: pointer;
  color: var(--app-text-secondary);
  transition: background 0.15s;
}

.user-dropdown:hover {
  background: var(--app-hover-bg);
}

.user-meta {
  line-height: 1.6;
}

.user-meta-name {
  font-weight: 600;
  color: var(--app-text);
}

.user-meta-sub {
  font-size: var(--app-font-xs);
  color: var(--app-text-muted);
}

.welcome-toast {
  position: fixed;
  top: 72px;
  right: 16px;
  z-index: 3000;
  display: flex;
  align-items: flex-start;
  gap: 10px;
  width: 320px;
  max-width: calc(100vw - 32px);
  padding: 14px 16px;
  background: var(--app-card-bg);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-lg);
  box-shadow: var(--app-shadow-md);
}

.welcome-toast__icon {
  margin-top: 2px;
  color: var(--app-success);
  font-size: var(--app-font-xl);
}

.welcome-toast__body {
  flex: 1;
  min-width: 0;
}

.welcome-toast__title {
  color: var(--app-text);
  font-size: var(--app-font-md);
  font-weight: 600;
}

.welcome-toast__message {
  margin-top: 2px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.welcome-toast__close {
  padding: 2px;
  border: 0;
  background: none;
  color: var(--app-text-muted);
  cursor: pointer;
}

.slide-right-enter-active,
.slide-right-leave-active {
  transition: all 0.3s ease;
}

.slide-right-enter-from,
.slide-right-leave-to {
  opacity: 0;
  transform: translateX(100%);
}

@media (max-width: 1439px) {
  .header-user-name {
    display: none;
  }
}

@media (max-width: 768px) {
  .header-user {
    gap: 4px;
  }
}
</style>
