import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent } from 'vue'
import { useInterval, type UseIntervalReturn } from '../useInterval'
import { useTimeout, type UseTimeoutReturn } from '../useTimeout'

function mountTimers() {
  const timeoutFn = vi.fn()
  const intervalFn = vi.fn()
  let timeoutApi!: UseTimeoutReturn
  let intervalApi!: UseIntervalReturn

  const Host = defineComponent({
    setup() {
      timeoutApi = useTimeout(timeoutFn, 100)
      intervalApi = useInterval(intervalFn, 100)
      return {}
    },
    template: '<div />',
  })

  const wrapper = mount(Host)
  return { wrapper, timeoutFn, intervalFn, timeoutApi, intervalApi }
}

describe('timer composables', () => {
  beforeEach(() => {
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('runs a timeout once and restarts from zero', () => {
    const { timeoutFn, timeoutApi } = mountTimers()

    timeoutApi.start()
    vi.advanceTimersByTime(99)
    expect(timeoutFn).not.toHaveBeenCalled()

    timeoutApi.restart()
    vi.advanceTimersByTime(99)
    expect(timeoutFn).not.toHaveBeenCalled()

    vi.advanceTimersByTime(1)
    expect(timeoutFn).toHaveBeenCalledTimes(1)

    vi.advanceTimersByTime(200)
    expect(timeoutFn).toHaveBeenCalledTimes(1)
  })

  it('clears a pending timeout on unmount', () => {
    const { wrapper, timeoutFn, timeoutApi } = mountTimers()

    timeoutApi.start()
    wrapper.unmount()
    vi.advanceTimersByTime(100)

    expect(timeoutFn).not.toHaveBeenCalled()
    expect(timeoutApi.isActive.value).toBe(false)
  })

  it('ticks an interval until stopped or unmounted', () => {
    const { wrapper, intervalFn, intervalApi } = mountTimers()

    intervalApi.start()
    vi.advanceTimersByTime(250)
    expect(intervalFn).toHaveBeenCalledTimes(2)

    wrapper.unmount()
    vi.advanceTimersByTime(200)
    expect(intervalFn).toHaveBeenCalledTimes(2)
    expect(intervalApi.isActive.value).toBe(false)
  })
})
