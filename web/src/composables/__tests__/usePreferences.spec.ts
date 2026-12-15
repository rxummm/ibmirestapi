import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  applyPreferences,
  enablePreferenceSync,
  disablePreferenceSync,
  normalizePreferences,
  setTableDensity,
  usePreferences,
} from '../usePreferences'
import { useTheme } from '../useTheme'
import { i18n } from '../../i18n'
import { STORAGE_KEYS } from '../../constants/storageKeys'

const api = vi.hoisted(() => ({
  fetchPreferences: vi.fn(),
  savePreferences: vi.fn(),
}))

vi.mock('../../api/user', () => ({
  fetchUserPreferences: api.fetchPreferences,
  saveUserPreferences: api.savePreferences,
}))

const RESET = {
  theme: 'light',
  themeColor: 'default',
  locale: 'zh-CN',
  tableDensity: 'default',
}

describe('user preferences', () => {
  afterEach(() => {
    disablePreferenceSync()
    applyPreferences(RESET)
    vi.useRealTimers()
  })

  it('unwraps the { preferences } envelope and drops unknown keys', () => {
    expect(
      normalizePreferences({
        preferences: { theme: 'dark', themeColor: 'green', unknown: 'x' },
      }),
    ).toEqual({ theme: 'dark', themeColor: 'green' })
  })

  it('accepts a flat payload as well', () => {
    expect(normalizePreferences({ locale: 'en-US', tableDensity: 'compact' })).toEqual({
      locale: 'en-US',
      tableDensity: 'compact',
    })
  })

  it('applies theme, color, locale and table density', () => {
    applyPreferences({
      preferences: {
        theme: 'dark',
        themeColor: 'green',
        locale: 'en-US',
        tableDensity: 'compact',
      },
    })

    const { isDark, themeColor } = useTheme()
    expect(isDark.value).toBe(true)
    expect(themeColor.value).toBe('green')
    expect(i18n.global.locale.value).toBe('en-US')
    expect(usePreferences().tableDensity.value).toBe('compact')

    expect(document.documentElement.classList.contains('dark')).toBe(true)
    expect(document.documentElement.getAttribute('data-theme')).toBe('green')
    expect(localStorage.getItem(STORAGE_KEYS.tableDensity)).toBe('compact')
    expect(localStorage.getItem(STORAGE_KEYS.locale)).toBe('en-US')
  })

  describe('backend sync', () => {
    beforeEach(() => {
      vi.useFakeTimers()
      api.fetchPreferences.mockReset()
      api.savePreferences.mockReset()
    })

    it('restores remote preferences and pushes later changes with the documented payload', async () => {
      api.fetchPreferences.mockResolvedValue({
        preferences: {
          theme: 'dark',
          themeColor: 'green',
          locale: 'en-US',
          tableDensity: 'compact',
        },
      })
      api.savePreferences.mockResolvedValue({})

      await enablePreferenceSync()
      expect(api.fetchPreferences).toHaveBeenCalledTimes(1)
      expect(usePreferences().tableDensity.value).toBe('compact')

      setTableDensity('default')
      await vi.runAllTimersAsync()

      expect(api.savePreferences).toHaveBeenCalledTimes(1)
      expect(api.savePreferences).toHaveBeenCalledWith({
        theme: 'dark',
        themeColor: 'green',
        locale: 'en-US',
        tableDensity: 'default',
      })
    })

    it('stays local-only when loading preferences fails', async () => {
      api.fetchPreferences.mockRejectedValue(new Error('offline'))

      await expect(enablePreferenceSync()).resolves.toBeNull()

      setTableDensity('compact')
      await vi.runAllTimersAsync()
      expect(api.savePreferences).not.toHaveBeenCalled()
      expect(localStorage.getItem(STORAGE_KEYS.tableDensity)).toBe('compact')
    })
  })
})
