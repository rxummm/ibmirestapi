import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import StatusTag from '../StatusTag.vue'
import { i18n } from '../../i18n'
import type { StatusTagMap } from '../../types/ui'

const TagStub = {
  name: 'ElTag',
  props: ['type', 'size', 'effect'],
  template: '<span class="tag-stub" :data-type="type"><slot /></span>',
}

interface TagProps {
  value?: string | number | boolean | null
  map?: StatusTagMap
}

function mountTag(props: TagProps) {
  return mount(StatusTag, {
    props,
    global: {
      plugins: [i18n],
      components: { ElTag: TagStub },
    },
  })
}

describe('StatusTag', () => {
  it('renders a dash for empty values', () => {
    expect(mountTag({ value: '' }).text()).toBe('-')
    expect(mountTag({ value: null }).text()).toBe('-')
  })

  it('falls back to the raw value and info type when the map has no entry', () => {
    const wrapper = mountTag({ value: 'OPEN' })
    expect(wrapper.text()).toBe('OPEN')
    expect(wrapper.find('.tag-stub').attributes('data-type')).toBe('info')
  })

  it('accepts a map entry that is only a tag type', () => {
    const wrapper = mountTag({ value: 'OPEN', map: { OPEN: 'success' } })
    expect(wrapper.text()).toBe('OPEN')
    expect(wrapper.find('.tag-stub').attributes('data-type')).toBe('success')
  })

  it('translates labelKey entries', () => {
    const wrapper = mountTag({
      value: 'OPEN',
      map: { OPEN: { labelKey: 'orders.statusValue.OPEN', type: 'primary' } },
    })
    expect(wrapper.text()).toBe(i18n.global.t('orders.statusValue.OPEN'))
    expect(wrapper.find('.tag-stub').attributes('data-type')).toBe('primary')
  })

  it('supports plain label entries', () => {
    const wrapper = mountTag({ value: 'X', map: { X: { label: 'Custom', type: 'danger' } } })
    expect(wrapper.text()).toBe('Custom')
    expect(wrapper.find('.tag-stub').attributes('data-type')).toBe('danger')
  })

  it('keeps numeric and boolean values', () => {
    expect(mountTag({ value: 0 }).text()).toBe('0')
    expect(mountTag({ value: false }).text()).toBe('false')
  })
})
