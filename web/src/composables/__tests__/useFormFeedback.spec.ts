import { afterEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, h } from 'vue'
import { FORM_SHAKE_CLASS, FORM_SHAKE_DURATION, useFormFeedback } from '../useFormFeedback'

type FeedbackApi = ReturnType<typeof useFormFeedback>

function mountFeedback(): { wrapper: ReturnType<typeof mount>; api: FeedbackApi } {
  let api!: FeedbackApi
  const Host = defineComponent({
    setup() {
      api = useFormFeedback()
      return () => h('div')
    },
  })
  return { wrapper: mount(Host), api }
}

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

describe('useFormFeedback', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  it('adds the shake class for the configured duration', () => {
    vi.useFakeTimers()
    const { wrapper, api } = mountFeedback()
    const el = document.createElement('div')

    api.shake(el)
    expect(el.classList.contains(FORM_SHAKE_CLASS)).toBe(true)

    vi.advanceTimersByTime(FORM_SHAKE_DURATION)
    expect(el.classList.contains(FORM_SHAKE_CLASS)).toBe(false)
    wrapper.unmount()
  })

  it('restarts the animation on consecutive failures', () => {
    vi.useFakeTimers()
    const { wrapper, api } = mountFeedback()
    const el = document.createElement('div')

    api.shake(el)
    vi.advanceTimersByTime(FORM_SHAKE_DURATION / 2)
    api.shake(el)
    vi.advanceTimersByTime(FORM_SHAKE_DURATION / 2)
    // 第二次抖动重新计时，此时仍应处于动画中。
    expect(el.classList.contains(FORM_SHAKE_CLASS)).toBe(true)

    vi.advanceTimersByTime(FORM_SHAKE_DURATION / 2)
    expect(el.classList.contains(FORM_SHAKE_CLASS)).toBe(false)
    wrapper.unmount()
  })

  it('skips the animation when reduced motion is enabled', () => {
    stubReducedMotion(true)
    const { wrapper, api } = mountFeedback()
    const el = document.createElement('div')

    api.shake(el)
    expect(el.classList.contains(FORM_SHAKE_CLASS)).toBe(false)
    wrapper.unmount()
  })

  it('ignores non-element targets', () => {
    const { wrapper, api } = mountFeedback()
    expect(() => api.shake(null)).not.toThrow()
    expect(() => api.shake(undefined)).not.toThrow()
    expect(() => api.shake('input')).not.toThrow()
    wrapper.unmount()
  })

  it('cleans up the class and timer on unmount', () => {
    vi.useFakeTimers()
    const { wrapper, api } = mountFeedback()
    const el = document.createElement('div')

    api.shake(el)
    wrapper.unmount()
    expect(el.classList.contains(FORM_SHAKE_CLASS)).toBe(false)
  })
})
