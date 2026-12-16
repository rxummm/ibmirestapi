<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowUp, CircleCheckFilled, Close } from '@element-plus/icons-vue'
import { useAuthStore } from '../stores/auth'
import { useTagsStore } from '../stores/tags'
import TimeText from '../components/TimeText.vue'
import CommandPalette from '../components/CommandPalette.vue'
import AdminSidebar from '../components/layout/AdminSidebar.vue'
import AdminHeader from '../components/layout/AdminHeader.vue'
import { useTheme } from '../composables/useTheme'
import { useTimeout } from '../composables/useTimeout'
import { useOnlineStatus } from '../composables/useOnlineStatus'
import {
  broadcastSessionMessage,
  useCrossTabSession,
} from '../composables/useCrossTabSession'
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

/* ---------------- 多标签页会话同步 / 网络状态 ---------------- */
// 监听其它标签页的登录态变化（退出 / 续期），组件卸载时由 composable 关闭通道。
const { close: closeCrossTab } = useCrossTabSession()
const { online, restored } = useOnlineStatus()

/* ---------------- 主内容滚动：回到顶部 ---------------- */
interface MainElementRef {
  $el?: HTMLElement
}

const mainRef = ref<MainElementRef | null>(null)
const showBackTop = ref<boolean>(false)

function handleMainScroll(event: Event): void {
  const el = event.target as HTMLElement | null
  if (!el) return
  // 滚动超过一屏才显示，避免短页面出现多余按钮。
  showBackTop.value = el.scrollTop > el.clientHeight
}

function scrollToTop(): void {
  const el = mainRef.value?.$el
  if (!el) return
  const reduceMotion =
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  el.scrollTo({ top: 0, behavior: reduceMotion ? 'auto' : 'smooth' })
}

// 切页后滚动位置由路由/浏览器决定，先隐藏按钮，等下一次滚动事件再判断。
watch(
  () => route.fullPath,
  () => {
    showBackTop.value = false
  },
)

/* ---------------- 侧边栏折叠（持久化） ---------------- */
const collapsed = ref<boolean>(readString(STORAGE_KEYS.collapsed) === '1')
watch(collapsed, (value: boolean) => writeString(STORAGE_KEYS.collapsed, value ? '1' : '0'))

function toggleCollapsed(): void {
  collapsed.value = !collapsed.value
}

/* ---------------- 面包屑 ---------------- */
const activeMenu = computed<string>(() => route.path)
const currentTitle = computed<string>(() => (route.meta.titleKey ? t(route.meta.titleKey) : ''))
const currentIcon = computed<Component | null>(() => MENU_ICONS[route.meta.icon as string] || null)

function handleMenuSelect(index: string): void {
  router.push(index)
}

function goHome(): void {
  router.push({ name: 'dashboard' })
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
const serverId = computed<string>(() => auth.admin?.serverId || '')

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
      if (!item.path.startsWith('/admin') || !item.meta?.titleKey || item.meta?.hideTags)
        return false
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
const welcomeTimeout = useTimeout(() => auth.dismissWelcome(), 3000)
watch(
  () => auth.welcome,
  (value) => {
    welcomeTimeout.stop()
    if (value) {
      welcomeTimeout.start()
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
  // 其它标签页同步退出
  broadcastSessionMessage({ type: 'logout' })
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
  closeCrossTab()
})
</script>

<template>
  <el-container class="app-layout">
    <a class="skip-link" href="#main-content">{{ t('common.skipToContent') }}</a>

    <AdminSidebar
      :collapsed="collapsed"
      :active-menu="activeMenu"
      @select="handleMenuSelect"
      @home="goHome"
    />

    <el-container class="app-body" direction="vertical">
      <AdminHeader
        :collapsed="collapsed"
        :is-fullscreen="isFullscreen"
        :is-dark="isDark"
        :theme-color="themeColor"
        :theme-colors="themeColors"
        :current-title="currentTitle"
        :current-icon="currentIcon"
        :locale="locale"
        :servers="auth.servers"
        :username="auth.username"
        :server-id="serverId"
        :user-initial="userInitial"
        @toggle-collapsed="toggleCollapsed"
        @open-palette="paletteVisible = true"
        @toggle-fullscreen="toggleFullscreen"
        @set-theme-color="handleThemeColor"
        @toggle-theme="toggleTheme"
        @toggle-locale="toggleLocale"
        @user-command="handleUserCommand"
      />

      <el-alert
        v-if="!online || restored"
        class="connection-alert"
        :class="online ? 'connection-alert--restored' : 'connection-alert--offline'"
        :title="online ? t('connection.restored') : t('connection.offline')"
        :type="online ? 'success' : 'warning'"
        :closable="false"
        show-icon
        aria-live="polite"
      />

      <TagsView />

      <el-main
        id="main-content"
        ref="mainRef"
        class="app-main"
        role="main"
        tabindex="-1"
        @scroll.passive="handleMainScroll"
      >
        <router-view v-slot="{ Component, route: currentRoute }">
          <Transition name="page" mode="out-in">
            <keep-alive :include="tagsStore.cachedViews" :max="20">
              <component
                :is="Component"
                :key="currentRoute.path + '-' + (tagsStore.refreshKeys[currentRoute.path] || 0)"
              />
            </keep-alive>
          </Transition>
        </router-view>
      </el-main>

      <Transition name="fade">
        <button
          v-if="showBackTop"
          type="button"
          class="back-to-top"
          :aria-label="t('common.backToTop')"
          :title="t('common.backToTop')"
          @click="scrollToTop"
        >
          <el-icon><ArrowUp /></el-icon>
        </button>
      </Transition>
    </el-container>

    <Transition name="slide-right">
      <div v-if="auth.welcome" class="welcome-toast" role="status" aria-live="polite">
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

    <el-dialog v-model="profileVisible" :title="t('profile.title')" width="800px">
      <div v-loading="profileLoading" class="profile-body">
        <el-alert
          v-if="profileError"
          :title="profileError"
          type="error"
          show-icon
          :closable="false"
          class="mb-3"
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
              <el-tag v-for="server in auth.servers" :key="server" size="small" effect="plain">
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
            class="mb-3"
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
  padding: 12px;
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

/* ---------------- 跳过导航 ---------------- */
.skip-link {
  position: absolute;
  top: -48px;
  left: 8px;
  z-index: calc(var(--app-z-context-menu) + 1);
  padding: 6px 12px;
  border-radius: 0 0 var(--app-radius-md) var(--app-radius-md);
  background: var(--app-primary);
  color: var(--app-text-on-primary);
  font-size: var(--app-font-sm);
  transition: top var(--app-transition-fast);
}

.skip-link:focus {
  top: 0;
}

/* ---------------- 网络状态 ---------------- */
.connection-alert {
  flex-shrink: 0;
  margin: 0;
  padding: 4px 12px;
  border-radius: 0;
}

.connection-alert.connection-alert--offline {
  border-left: 3px solid var(--app-warning);
  background-color: color-mix(in srgb, var(--app-warning) 14%, var(--app-card-bg));
}

.connection-alert.connection-alert--restored {
  border-left: 3px solid var(--app-success);
  background-color: color-mix(in srgb, var(--app-success) 14%, var(--app-card-bg));
}

.connection-alert :deep(.el-alert__title) {
  color: var(--app-text);
  font-size: var(--app-font-sm);
}

.connection-alert--offline :deep(.el-alert__icon) {
  color: var(--app-warning);
}

.connection-alert--restored :deep(.el-alert__icon) {
  color: var(--app-success);
}

/* ---------------- 回到顶部 ---------------- */
.back-to-top {
  position: fixed;
  right: 24px;
  bottom: 24px;
  z-index: 900;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  padding: 0;
  border: 1px solid var(--app-border);
  border-radius: 50%;
  background: var(--app-card-bg);
  color: var(--app-text-regular);
  box-shadow: var(--app-shadow-md);
  cursor: pointer;
  transition:
    color var(--app-transition-fast),
    border-color var(--app-transition-fast),
    background var(--app-transition-fast);
}

.back-to-top:hover {
  border-color: var(--app-primary);
  background: var(--app-hover-bg);
  color: var(--app-primary);
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity var(--app-transition-fast);
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}

.slide-right-enter-active,
.slide-right-leave-active {
  transition: all var(--app-transition-base);
}

.slide-right-enter-from,
.slide-right-leave-to {
  opacity: 0;
  transform: translateX(100%);
}

/* ---------------- 页面切换：淡入 + 轻微上移（200ms ease-out） ---------------- */
.page-enter-active,
.page-leave-active {
  transition:
    opacity var(--app-transition-base),
    transform var(--app-transition-base);
}

.page-enter-from,
.page-leave-to {
  opacity: 0;
  transform: translateY(8px);
}
</style>
