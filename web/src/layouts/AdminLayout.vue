<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch, type Component } from 'vue'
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
  DataAnalysis,
  Document,
  DocumentChecked,
  Expand,
  Fold,
  Folder,
  FullScreen,
  Guide,
  HomeFilled,
  InfoFilled,
  Key,
  Lock,
  MagicStick,
  Menu,
  Monitor,
  Moon,
  QuestionFilled,
  Search,
  Sunny,
  SwitchButton,
  Tickets,
  User,
  UserFilled,
} from '@element-plus/icons-vue'
import { useAuthStore } from '../stores/auth'
import { useTagsStore } from '../stores/tags'
import TokenCountdown from '../components/TokenCountdown.vue'
import TagsView from '../components/TagsView.vue'
import TimeText from '../components/TimeText.vue'
import CommandPalette from '../components/CommandPalette.vue'
import { useTheme } from '../composables/useTheme'
import { disablePreferenceSync, enablePreferenceSync } from '../composables/usePreferences'
import { disableMfa, enrollMfa, verifyMfa } from '../api/user'
import { setLocale } from '../i18n'
import { STORAGE_KEYS, mfaHintKey } from '../constants/storageKeys'
import { MENU_ICONS } from '../constants/menuIcons'
import { decodeJwtPayload } from '../utils/jwt'
import { readString, writeString } from '../utils/storage'

const auth = useAuthStore()
const tagsStore = useTagsStore()
const route = useRoute()
const router = useRouter()
const { t, locale } = useI18n()
const { isDark, themeColor, themeColors, toggleTheme, setThemeColor } = useTheme()

/* ---------------- 侧边栏折叠（持久化） ---------------- */
const collapsed = ref<boolean>(readString(STORAGE_KEYS.collapsed) === '1')
watch(collapsed, (value: boolean) => writeString(STORAGE_KEYS.collapsed, value ? '1' : '0'))

function toggleCollapsed(): void {
  collapsed.value = !collapsed.value
}

/* ---------------- 面包屑 ---------------- */
const activeMenu = computed<string>(() => route.path)
const currentTitle = computed<string>(() =>
  route.meta.titleKey ? t(route.meta.titleKey) : '',
)
const currentIcon = computed<Component | null>(() => MENU_ICONS[route.meta.icon as string] || null)

function handleMenuSelect(index: string): void {
  router.push(index)
}

function goHome(): void {
  router.push({ name: 'servers' })
}

/* ---------------- 顶栏操作 ---------------- */
const isFullscreen = ref<boolean>(false)

/* ---------------- 命令面板（Ctrl+K / Cmd+K） ---------------- */
const paletteVisible = ref<boolean>(false)

function handleGlobalKeydown(event: KeyboardEvent): void {
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    paletteVisible.value = true
  }
}

function toggleFullscreen(): void {
  if (!document.fullscreenElement) {
    document.documentElement.requestFullscreen?.()
  } else {
    document.exitFullscreen?.()
  }
}

function syncFullscreen(): void {
  isFullscreen.value = Boolean(document.fullscreenElement)
}

function handleThemeColor(name: string): void {
  setThemeColor(name)
  ElMessage.success(t('theme.changed'))
}

function toggleLocale(): void {
  setLocale(locale.value === 'en-US' ? 'zh-CN' : 'en-US')
}

/* ---------------- 当前管理员 ---------------- */
const userInitial = computed<string>(() => auth.username?.charAt(0).toUpperCase() || '?')

/* ---------------- 个人资料弹窗 ---------------- */
const profileVisible = ref<boolean>(false)
const profileLoading = ref<boolean>(false)
const profileError = ref<string>('')
// /admin/auth/me 不返回 permissions，这里同时解码 JWT 作为补充。
const profileClaims = ref<Record<string, unknown> | null>(null)

const profilePermissions = computed<string[]>(() => {
  const raw = profileClaims.value?.permissions
  const fromClaims = Array.isArray(raw) ? raw.map(String) : []
  if (fromClaims.length) return fromClaims
  const scope = auth.admin?.scope || profileClaims.value?.scope || ''
  return String(scope).split(' ').filter(Boolean)
})

// 我的菜单：取当前路由表里已注册的导航项（排除错误页和重复路径）。
const profileMenus = computed(() => {
  const seen = new Set<string>()
  return router
    .getRoutes()
    .filter((item) => {
      if (!item.path.startsWith('/admin') || !item.meta?.titleKey || item.meta?.hideTags) return false
      if (seen.has(item.path)) return false
      seen.add(item.path)
      return true
    })
    .map((item) => ({
      path: item.path,
      titleKey: item.meta.titleKey as string,
      icon: MENU_ICONS[item.meta.icon as string] || null,
    }))
    .sort((a, b) => a.path.localeCompare(b.path))
})

async function loadProfile(): Promise<void> {
  profileLoading.value = true
  profileError.value = ''
  try {
    await auth.loadMe()
    mfaEnabled.value = mfaFlagOf(auth.admin)
  } catch {
    profileError.value = t('profile.loadFailed')
  } finally {
    profileLoading.value = false
  }
}

/* ---------------- 两步验证（MFA） ---------------- */
const MFA_CODE_PATTERN = /^\d{6}$/
const mfaEnabled = ref<boolean>(false)
const mfaSecret = ref<string>('')
const mfaOtpAuthUrl = ref<string>('')
const mfaCode = ref<string>('')
const mfaLoading = ref<boolean>(false)
const mfaError = ref<string>('')

/** /me 可能用不同字段名暴露 MFA 状态，这里逐个兼容；都没有时用本地提示。 */
function mfaFlagOf(
  admin:
    | {
        username?: string
        mfaEnabled?: unknown
        twoFactorEnabled?: unknown
        mfa?: unknown
      }
    | null
    | undefined,
): boolean {
  if (!admin) return false
  if (typeof admin.mfaEnabled === 'boolean') return admin.mfaEnabled
  if (typeof admin.twoFactorEnabled === 'boolean') return admin.twoFactorEnabled
  if (typeof admin.mfa === 'boolean') return admin.mfa
  if (admin.mfa && typeof admin.mfa === 'object') {
    const enabled = (admin.mfa as { enabled?: unknown }).enabled
    if (typeof enabled === 'boolean') return enabled
  }
  return readString(mfaHintKey(admin.username)) === '1'
}

function resetMfaState(): void {
  mfaEnabled.value = mfaFlagOf(auth.admin)
  mfaSecret.value = ''
  mfaOtpAuthUrl.value = ''
  mfaCode.value = ''
  mfaError.value = ''
}

function mfaMessage(error: unknown, fallbackKey: string): string {
  const response =
    error && typeof error === 'object'
      ? (error as { response?: { data?: { message?: unknown } } }).response
      : undefined
  const message = response?.data?.message
  return typeof message === 'string' && message ? message : t(fallbackKey)
}

function validMfaCode(): boolean {
  if (MFA_CODE_PATTERN.test(String(mfaCode.value || '').trim())) return true
  mfaError.value = t('profile.mfa.codeInvalid')
  return false
}

async function handleMfaEnroll(): Promise<void> {
  try {
    await ElMessageBox.confirm(t('profile.mfa.enrollConfirm'), t('profile.mfa.enable'), {
      confirmButtonText: t('common.confirm'),
      cancelButtonText: t('common.cancel'),
      type: 'warning',
    })
  } catch {
    return
  }

  mfaError.value = ''
  mfaLoading.value = true
  try {
    const result = await enrollMfa()
    mfaSecret.value = result?.secret || result?.secretBase32 || result?.base32Secret || ''
    mfaOtpAuthUrl.value =
      result?.otpauthUrl ||
      result?.otpauthUri ||
      result?.otpauth ||
      result?.provisioningUri ||
      result?.qrUrl ||
      result?.url ||
      ''
    mfaCode.value = ''
    if (!mfaSecret.value && !mfaOtpAuthUrl.value) {
      mfaError.value = t('profile.mfa.enrollFailed')
    }
  } catch (error) {
    mfaError.value = mfaMessage(error, 'profile.mfa.enrollFailed')
  } finally {
    mfaLoading.value = false
  }
}

async function handleMfaVerify(): Promise<void> {
  if (!validMfaCode()) return
  mfaError.value = ''
  mfaLoading.value = true
  try {
    await verifyMfa(String(mfaCode.value).trim())
    mfaEnabled.value = true
    writeString(mfaHintKey(auth.username), '1')
    mfaSecret.value = ''
    mfaOtpAuthUrl.value = ''
    mfaCode.value = ''
    ElMessage.success(t('profile.mfa.verifySuccess'))
  } catch (error) {
    mfaError.value = mfaMessage(error, 'profile.mfa.verifyFailed')
  } finally {
    mfaLoading.value = false
  }
}

async function handleMfaDisable(): Promise<void> {
  if (!validMfaCode()) return
  mfaError.value = ''
  mfaLoading.value = true
  try {
    await disableMfa(String(mfaCode.value).trim())
    mfaEnabled.value = false
    writeString(mfaHintKey(auth.username), '0')
    mfaCode.value = ''
    ElMessage.success(t('profile.mfa.disableSuccess'))
  } catch (error) {
    mfaError.value = mfaMessage(error, 'profile.mfa.disableFailed')
  } finally {
    mfaLoading.value = false
  }
}

function cancelMfaEnroll(): void {
  mfaSecret.value = ''
  mfaOtpAuthUrl.value = ''
  mfaCode.value = ''
  mfaError.value = ''
}

function openProfile(): void {
  profileVisible.value = true
  profileClaims.value = decodeJwtPayload(auth.token)
  resetMfaState()
  loadProfile()
}

function handleUserCommand(command: string): void {
  if (command === 'profile') {
    openProfile()
  } else if (command === 'logout') {
    handleLogout()
  }
}

/* ---------------- 登录欢迎提示 ---------------- */
let welcomeTimer: ReturnType<typeof setTimeout> | null = null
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

async function handleLogout(): Promise<void> {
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
  disablePreferenceSync()
  // 退出时清空标签页，避免下一个登录用户看到上一个用户的标签
  tagsStore.clear()
  router.replace({ name: 'login' })
}

onMounted(() => {
  document.addEventListener('fullscreenchange', syncFullscreen)
  document.addEventListener('keydown', handleGlobalKeydown)
  // 登录后恢复用户偏好（主题 / 语言 / 表格密度），失败时保留 localStorage 中的值。
  enablePreferenceSync()
})
onBeforeUnmount(() => {
  document.removeEventListener('fullscreenchange', syncFullscreen)
  document.removeEventListener('keydown', handleGlobalKeydown)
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
          <el-menu-item index="/admin/dashboard">
            <el-icon><DataAnalysis /></el-icon>
            <template #title>{{ t('menu.dashboard') }}</template>
          </el-menu-item>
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
          <el-sub-menu index="tools">
            <template #title>
              <el-icon><Folder /></el-icon>
              <span>{{ t('menu.toolsGroup') }}</span>
            </template>
            <el-menu-item index="/admin/tools/data">
              <el-icon><Search /></el-icon>
              <template #title>{{ t('menu.data') }}</template>
            </el-menu-item>
            <el-menu-item index="/admin/tools/query">
              <el-icon><Search /></el-icon>
              <template #title>{{ t('menu.query') }}</template>
            </el-menu-item>
            <el-menu-item index="/admin/tools/modules">
              <el-icon><Tickets /></el-icon>
              <template #title>{{ t('menu.moduleTest') }}</template>
            </el-menu-item>
          </el-sub-menu>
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
          <el-menu-item index="/admin/routes">
            <el-icon><Guide /></el-icon>
            <template #title>{{ t('menu.routes') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/help">
            <el-icon><QuestionFilled /></el-icon>
            <template #title>{{ t('menu.help') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/about">
            <el-icon><InfoFilled /></el-icon>
            <template #title>{{ t('menu.about') }}</template>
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

          <button
            type="button"
            class="header-search"
            :aria-label="t('commandPalette.open')"
            @click="paletteVisible = true"
          >
            <el-icon :size="14"><Search /></el-icon>
            <span class="header-search__text">{{ t('commandPalette.open') }}</span>
            <kbd class="header-search__kbd">Ctrl K</kbd>
          </button>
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
                    <span class="theme-color-dot" :class="`theme-color-dot--${option.name}`" />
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

          <TokenCountdown />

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
                  </div>
                </el-dropdown-item>
                <el-dropdown-item command="profile">
                  <el-icon><User /></el-icon>{{ t('header.profile') }}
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

    <el-dialog v-model="profileVisible" :title="t('profile.title')" width="560px">
      <div v-loading="profileLoading" class="profile-body">
        <el-alert
          v-if="profileError"
          :title="profileError"
          type="error"
          show-icon
          :closable="false"
          class="mb16"
        />

        <el-descriptions :column="1" border size="small">
          <el-descriptions-item :label="t('profile.username')">
            {{ auth.username || '-' }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('profile.loginServer')">
            <span class="mono">{{ auth.admin?.serverId || '-' }}</span>
          </el-descriptions-item>
          <el-descriptions-item :label="t('profile.managedServers')">
            <div class="profile-tags">
              <el-tag
                v-for="server in auth.servers"
                :key="server"
                size="small"
                effect="plain"
              >
                {{ server }}
              </el-tag>
              <span v-if="!auth.servers.length">-</span>
            </div>
          </el-descriptions-item>
          <el-descriptions-item :label="t('profile.permissions')">
            <div class="profile-tags">
              <el-tag
                v-for="permission in profilePermissions"
                :key="permission"
                size="small"
                type="success"
                effect="plain"
              >
                {{ permission === '*' ? t('profile.allPermissions') : permission }}
              </el-tag>
              <span v-if="!profilePermissions.length">-</span>
            </div>
          </el-descriptions-item>
          <el-descriptions-item :label="t('profile.tokenExpiresAt')">
            <TimeText v-if="auth.expiresAt" :value="auth.expiresAt" />
            <span v-else>-</span>
          </el-descriptions-item>
        </el-descriptions>

        <div class="profile-section-title">{{ t('profile.myMenus') }}</div>
        <ul class="profile-menu-list">
          <li v-for="item in profileMenus" :key="item.path">
            <el-icon v-if="item.icon" class="profile-menu-icon">
              <component :is="item.icon" />
            </el-icon>
            <span class="profile-menu-title">{{ t(item.titleKey) }}</span>
            <span class="profile-menu-path">{{ item.path }}</span>
          </li>
        </ul>

        <div class="profile-section-title">{{ t('profile.mfa.title') }}</div>
        <div class="mfa-panel">
          <div class="mfa-status">
            <span>{{ t('profile.mfa.status') }}</span>
            <el-tag :type="mfaEnabled ? 'success' : 'info'" size="small" effect="plain">
              {{ mfaEnabled ? t('profile.mfa.enabled') : t('profile.mfa.disabled') }}
            </el-tag>
          </div>
          <p class="mfa-hint">
            {{ mfaEnabled ? t('profile.mfa.enabledHint') : t('profile.mfa.disabledHint') }}
          </p>

          <el-alert
            v-if="mfaError"
            :title="mfaError"
            type="error"
            show-icon
            :closable="false"
            class="mb16"
          />

          <template v-if="!mfaEnabled && !mfaSecret && !mfaOtpAuthUrl">
            <el-button
              type="primary"
              plain
              :loading="mfaLoading"
              :disabled="mfaLoading"
              @click="handleMfaEnroll"
            >
              {{ t('profile.mfa.enable') }}
            </el-button>
          </template>

          <template v-else-if="!mfaEnabled">
            <div class="mfa-field">
              <span class="mfa-field__label">{{ t('profile.mfa.secret') }}</span>
              <span class="mfa-field__value mono">{{ mfaSecret || '-' }}</span>
            </div>
            <div class="mfa-field">
              <span class="mfa-field__label">{{ t('profile.mfa.otpauthUrl') }}</span>
              <span class="mfa-field__value mfa-field__value--wrap mono">
                {{ mfaOtpAuthUrl || '-' }}
              </span>
            </div>
            <p class="mfa-hint">{{ t('profile.mfa.scanHint') }}</p>
            <div class="mfa-code-row">
              <el-input
                v-model="mfaCode"
                class="mfa-code-input"
                maxlength="6"
                autocomplete="one-time-code"
                :placeholder="t('profile.mfa.codePlaceholder')"
                :disabled="mfaLoading"
                @keyup.enter="handleMfaVerify"
              />
              <el-button
                type="primary"
                :loading="mfaLoading"
                :disabled="mfaLoading"
                @click="handleMfaVerify"
              >
                {{ t('profile.mfa.verify') }}
              </el-button>
              <el-button :disabled="mfaLoading" @click="cancelMfaEnroll">
                {{ t('common.cancel') }}
              </el-button>
            </div>
          </template>

          <template v-else>
            <div class="mfa-code-row">
              <el-input
                v-model="mfaCode"
                class="mfa-code-input"
                maxlength="6"
                autocomplete="one-time-code"
                :placeholder="t('profile.mfa.codePlaceholder')"
                :disabled="mfaLoading"
                @keyup.enter="handleMfaDisable"
              />
              <el-button
                type="danger"
                plain
                :loading="mfaLoading"
                :disabled="mfaLoading"
                @click="handleMfaDisable"
              >
                {{ t('profile.mfa.disable') }}
              </el-button>
            </div>
          </template>
        </div>
      </div>

      <template #footer>
        <el-button @click="profileVisible = false">{{ t('common.close') }}</el-button>
      </template>
    </el-dialog>

    <CommandPalette v-model="paletteVisible" :servers="auth.servers" />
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

.header-search {
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 8px;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-md);
  background: var(--app-hover-bg);
  color: var(--app-text-muted);
  font: inherit;
  font-size: var(--app-font-xs);
  cursor: pointer;
  transition: border-color 0.15s, color 0.15s, background 0.15s;
}

.header-search:hover {
  border-color: var(--app-primary);
  background: var(--app-card-bg);
  color: var(--app-primary);
}

.header-search__text {
  white-space: nowrap;
}

.header-search__kbd {
  padding: 0 4px;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-sm);
  background: var(--app-card-bg);
  color: var(--app-text-muted);
  font-family: inherit;
  font-size: 11px;
  line-height: 16px;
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

.profile-body {
  min-height: 120px;
}

.profile-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.profile-section-title {
  margin: 20px 0 8px;
  color: var(--app-text);
  font-size: var(--app-font-md);
  font-weight: 600;
}

.profile-menu-list {
  max-height: 220px;
  margin: 0;
  padding: 0;
  overflow: auto;
  list-style: none;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-md);
}

.profile-menu-list li {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 12px;
  border-bottom: 1px solid var(--app-border-light);
  font-size: var(--app-font-sm);
}

.profile-menu-list li:last-child {
  border-bottom: 0;
}

.profile-menu-icon {
  color: var(--app-primary);
}

.profile-menu-title {
  color: var(--app-text);
}

.profile-menu-path {
  margin-left: auto;
  color: var(--app-text-muted);
  font-family: 'Cascadia Code', Consolas, monospace;
  font-size: var(--app-font-xs);
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}

.mfa-panel {
  padding: 12px;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-md);
  background: var(--app-card-bg);
}

.mfa-status {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--app-text);
  font-size: var(--app-font-sm);
}

.mfa-hint {
  margin: 6px 0 10px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
  line-height: 1.5;
}

.mfa-field {
  display: flex;
  gap: 8px;
  margin-bottom: 6px;
  font-size: var(--app-font-xs);
}

.mfa-field__label {
  flex: 0 0 90px;
  color: var(--app-text-muted);
}

.mfa-field__value {
  min-width: 0;
  color: var(--app-text);
  overflow-wrap: anywhere;
}

.mfa-field__value--wrap {
  word-break: break-all;
}

.mfa-code-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.mfa-code-input {
  width: 140px;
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

@media (max-width: 1200px) {
  .header-search__text,
  .header-search__kbd {
    display: none;
  }
}

@media (max-width: 768px) {
  .header-user {
    gap: 4px;
  }
}
</style>
