import { describe, expect, it } from 'vitest'
import { formatDateTime, formatEpochSeconds, formatNumber } from '../format'
import { i18n } from '../../i18n'

const DATE_TIME_OPTIONS: Intl.DateTimeFormatOptions = {
  dateStyle: 'medium',
  timeStyle: 'medium',
}

function expectedDateTime(value: unknown, locale: string = i18n.global.locale.value) {
  const date = value instanceof Date ? value : new Date(value as string | number)
  return new Intl.DateTimeFormat(locale, DATE_TIME_OPTIONS).format(date)
}

describe('format utils', () => {
  it('formats date-time values with Intl and the active locale', () => {
    const iso = '2024-05-01T12:30:00Z'
    expect(formatDateTime(iso)).toBe(expectedDateTime(iso))
  })

  it('formats with an explicit locale string', () => {
    const iso = '2024-05-01T12:30:00Z'
    expect(formatDateTime(iso, 'en-US')).toBe(expectedDateTime(iso, 'en-US'))
  })

  it('accepts an i18n locale ref', () => {
    const iso = '2024-05-01T12:30:00Z'
    expect(formatDateTime(iso, { value: 'en-US' })).toBe(expectedDateTime(iso, 'en-US'))
  })

  it('treats small numeric values as second timestamps', () => {
    const seconds = 1700000000
    expect(formatDateTime(seconds)).toBe(expectedDateTime(new Date(seconds * 1000)))
    expect(formatEpochSeconds(seconds)).toBe(expectedDateTime(new Date(seconds * 1000)))
  })

  it('returns empty or unparseable values unchanged', () => {
    expect(formatDateTime('')).toBe('')
    expect(formatDateTime(null)).toBe('')
    expect(formatDateTime('not-a-date')).toBe('not-a-date')
  })

  it('formats numbers with Intl.NumberFormat', () => {
    expect(formatNumber(1234567.891, { maximumFractionDigits: 2 }, 'en-US')).toBe('1,234,567.89')
    expect(formatNumber('42', {}, 'en-US')).toBe('42')
    expect(formatNumber('abc')).toBe('abc')
    expect(formatNumber(null)).toBe('')
  })
})
