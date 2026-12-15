import { ref } from 'vue'
import { STORAGE_KEYS } from '../constants/storageKeys'
import { readString, writeString } from '../utils/storage'

export interface ThemeColorOption {
  name: string
  labelKey: string
}

/**
 * 主题管理：
 * - isDark：明暗切换（html.dark + localStorage）
 * - themeColor：5 种主色（html[data-theme] + localStorage），Element Plus 主色由 CSS 变量派生
 * - 具体色值定义在 styles/theme.css（--theme-color-* / .theme-color-dot--*），这里只管名称
 * - 模块加载立即应用，刷新时不会先闪默认色
 */
export const THEME_COLORS: ThemeColorOption[] = [
  { name: 'default', labelKey: 'theme.colorDefault' },
  { name: 'green', labelKey: 'theme.colorGreen' },
  { name: 'purple', labelKey: 'theme.colorPurple' },
  { name: 'orange', labelKey: 'theme.colorOrange' },
  { name: 'cyan', labelKey: 'theme.colorCyan' },
]

function normalizeColor(name: unknown): string {
  return THEME_COLORS.some((option) => option.name === name) ? String(name) : 'default'
}

const isDark = ref<boolean>(readString(STORAGE_KEYS.theme) === 'dark')
const themeColor = ref<string>(normalizeColor(readString(STORAGE_KEYS.themeColor)))

function applyTheme(): void {
  document.documentElement.classList.toggle('dark', isDark.value)
  if (themeColor.value === 'default') {
    document.documentElement.removeAttribute('data-theme')
  } else {
    document.documentElement.setAttribute('data-theme', themeColor.value)
  }
}

function persistTheme(): void {
  writeString(STORAGE_KEYS.theme, isDark.value ? 'dark' : 'light')
  writeString(STORAGE_KEYS.themeColor, themeColor.value)
}

applyTheme()

export function useTheme() {
  const toggleTheme = (): void => {
    isDark.value = !isDark.value
    applyTheme()
    persistTheme()
  }

  const setDark = (value: unknown): void => {
    isDark.value = Boolean(value)
    applyTheme()
    persistTheme()
  }

  const setThemeColor = (name: unknown): void => {
    themeColor.value = normalizeColor(name)
    applyTheme()
    persistTheme()
  }

  return { isDark, themeColor, themeColors: THEME_COLORS, toggleTheme, setDark, setThemeColor }
}
