import { afterEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import CountUp from '../CountUp.vue'

function stubReducedMotion(enabled: boolean): void {
  vi.stubGlobal(
    'matchMedia',
    vi.fn((query: string) => ({
      matches: enabled && query.includes('prefers-reduced-motion'),
      media: query,
      onchange: null,
      addListener: vi.fn(),
      removeListener: vi.fn(),
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(),
    })),
  )
}

describe('CountUp', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('shows the final value immediately when reduced motion is enabled', () => {
    stubReducedMotion(true)
    const wrapper = mount(CountUp, { props: { value: 42 } })
    expect(wrapper.text()).toBe('42')
  })

  it('formats with the requested decimals', () => {
    stubReducedMotion(true)
    const wrapper = mount(CountUp, { props: { value: 3.5, decimals: 2 } })
    expect(wrapper.text()).toBe('3.50')
  })

  it('updates when the value changes', async () => {
    stubReducedMotion(true)
    const wrapper = mount(CountUp, { props: { value: 1 } })
    await wrapper.setProps({ value: 7 })
    expect(wrapper.text()).toBe('7')
  })

  it('jumps to the final value when duration is 0', () => {
    const wrapper = mount(CountUp, { props: { value: 12, duration: 0 } })
    expect(wrapper.text()).toBe('12')
  })

  it('renders 0 for non-finite values', () => {
    stubReducedMotion(true)
    const wrapper = mount(CountUp, { props: { value: Number.NaN } })
    expect(wrapper.text()).toBe('0')
  })
})
