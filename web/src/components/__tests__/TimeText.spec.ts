import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import TimeText from '../TimeText.vue'
import { i18n } from '../../i18n'

type TimeValue = string | number | Date | null | undefined

function mountTime(value: TimeValue) {
  return mount(TimeText, {
    props: { value },
    global: { plugins: [i18n] },
  })
}

function expected(value: string | number | Date) {
  const date = value instanceof Date ? value : new Date(value)
  return new Intl.DateTimeFormat(i18n.global.locale.value, {
    dateStyle: 'medium',
    timeStyle: 'medium',
  }).format(date)
}

describe('TimeText', () => {
  it('renders a dash for empty values', () => {
    expect(mountTime('').text()).toBe('-')
    expect(mountTime(null).text()).toBe('-')
    expect(mountTime(undefined).text()).toBe('-')
  })

  it('returns unparseable values as-is', () => {
    expect(mountTime('not-a-date').text()).toBe('not-a-date')
  })

  it('formats ISO strings with the active locale', () => {
    const iso = '2024-05-01T12:30:00Z'
    expect(mountTime(iso).text()).toBe(expected(iso))
  })

  it('treats small numbers as second timestamps', () => {
    const seconds = 1700000000
    expect(mountTime(seconds).text()).toBe(expected(new Date(seconds * 1000)))
  })

  it('treats large numbers as millisecond timestamps', () => {
    const millis = 1700000000000
    expect(mountTime(millis).text()).toBe(expected(new Date(millis)))
  })

  it('formats numeric strings like numbers', () => {
    expect(mountTime('1700000000').text()).toBe(expected(new Date(1700000000 * 1000)))
  })

  it('accepts Date objects', () => {
    const date = new Date('2024-05-01T12:30:00Z')
    expect(mountTime(date).text()).toBe(expected(date))
  })
})
