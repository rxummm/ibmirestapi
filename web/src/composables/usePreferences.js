import { ref, watch } from 'vue'
import { STORAGE_KEYS } from '../constants/storageKeys'
import { readString, writeString } from '../utils/storage'
import { fetchUserPreferences, saveUserPreferences } from '../api/user'
import { i18n, setLocale } from '../i18n'
import { useTheme } from './useTheme'

/**
 * 用户偏好：主题色、明暗、语言、表格密度。
 *
 * - 本地始终写入 localStorage（useTheme / i18n / DataTable 各自负责），
 *   后端可用时再同步到 GET/PUT /api/v1/user/preferences。
 * - 登录后调用 enablePreferenceSync() 恢复并应用；同步失败时静默回退到本地值。
 */

const DENSITY_DEFAULT = 'default'
const DENSITY_COMPACT = 'compact'

const PREFERENCE_KEYS = ['theme', 'themeColor', 'locale', 'tableDensity']

function normalizeDensity(value) {
  return value === DENSITY_COMPACT ? DENSITY_COMPACT : DENSITY_DEFAULT
}

const tableDensity = ref(normalizeDensity(readString(STORAGE_KEYS.tableDensity)))
const theme = useTheme()
const localeRef = i18n.global.locale

let syncEnabled = false
let applying = false
let flushTimer = null
let pendingPreferences = null

const SETTINGS_DEBOUNCE_MS = 500

function currentPreferences() {
  return {
    theme: theme.isDark.value ? 'dark' : 'light',
    themeColor: theme.themeColor.value,
    locale: localeRef.value,
    tableDensity: tableDensity.value,
  }
}

/** 过滤后端返回值：只接受已知 key，非法值交给应用层归一化。 */
export function normalizePreferences(raw) {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return {}
  // 兼容两种响应：{ preferences: { ... } } 与直接的 { ... }。
  const source =
    raw.preferences && typeof raw.preferences === 'object' && !Array.isArray(raw.preferences)
      ? raw.preferences
      : raw
  const result = {}
  for (const key of PREFERENCE_KEYS) {
    const value = source[key]
    if (typeof value === 'string' && value) result[key] = value
  }
  return result
}

/** 把偏好应用到主题、语言和表格密度（同时写入 localStorage）。 */
export function applyPreferences(raw) {
  const preferences = normalizePreferences(raw)
  // 正在恢复远端偏好：丢弃此前的待同步任务，避免旧值覆盖新值。
  pendingPreferences = null
  if (flushTimer) {
    clearTimeout(flushTimer)
    flushTimer = null
  }
  applying = true
  try {
    if (preferences.theme === 'dark' || preferences.theme === 'light') {
      theme.setDark(preferences.theme === 'dark')
    }
    if (preferences.themeColor) {
      theme.setThemeColor(preferences.themeColor)
    }
    if (preferences.locale) {
      setLocale(preferences.locale)
    }
    if (preferences.tableDensity) {
      setTableDensity(preferences.tableDensity)
    }
  } finally {
    applying = false
  }
}

export function setTableDensity(value) {
  tableDensity.value = normalizeDensity(value)
  writeString(STORAGE_KEYS.tableDensity, tableDensity.value)
}

async function flushPreferences() {
  flushTimer = null
  const preferences = pendingPreferences
  pendingPreferences = null
  if (!preferences) return
  try {
    await saveUserPreferences(preferences)
  } catch {
    // 后端不可用时保留 localStorage 中的值，不打扰用户。
  }
}

function scheduleSync() {
  if (!syncEnabled || applying) return
  pendingPreferences = currentPreferences()
  if (flushTimer) clearTimeout(flushTimer)
  flushTimer = setTimeout(flushPreferences, SETTINGS_DEBOUNCE_MS)
}

// flush: 'sync' 让 applyPreferences 期间的变更在 applying 标记内同步触发，避免回写。
watch([theme.isDark, theme.themeColor, localeRef, tableDensity], () => scheduleSync(), {
  flush: 'sync',
})

/** 登录后拉取远端偏好并应用；成功后开启变更同步，失败时保留本地偏好。 */
export async function enablePreferenceSync() {
  try {
    const preferences = await fetchUserPreferences()
    applyPreferences(preferences)
    syncEnabled = true
    return normalizePreferences(preferences)
  } catch {
    // 后端不可用：静默回退到 localStorage，不再尝试回写。
    syncEnabled = false
    return null
  }
}

/** 退出登录时停止同步，避免匿名请求。 */
export function disablePreferenceSync() {
  syncEnabled = false
  pendingPreferences = null
  if (flushTimer) {
    clearTimeout(flushTimer)
    flushTimer = null
  }
}

export function usePreferences() {
  return {
    tableDensity,
    setTableDensity,
    enablePreferenceSync,
    disablePreferenceSync,
  }
}
