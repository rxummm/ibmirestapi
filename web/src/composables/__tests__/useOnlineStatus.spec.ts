import { afterEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, h } from 'vue'
import { ONLINE_RESTORED_NOTICE_MS, useOnlineStatus } from '../useOnlineStatus'

type OnlineStatusApi = ReturnType<typeof useOnlineStatus>

function mountStatus(): { wrapper: ReturnType<typeof mount>; api: OnlineStatusApi } {
  let api!: OnlineStatusApi
  const Host = defineComponent({
    setup() {
      api = useOnlineStatus()
      return () => h('div')
    },
  })
  return { wrapper: mount(Host), api }
}

describe('useOnlineStatus', () => {
  afterEach(() => {
    vi.useRealTimers()
  })

  it('tracks offline / online events and clears the restored notice', () => {
    vi.useFakeTimers()
    const { wrapper, api } = mountStatus()
    expect(api.online.value).toBe(true)

    window.dispatchEvent(new Event('offline'))
    expect(api.online.value).toBe(false)
    expect(api.restored.value).toBe(false)

    window.dispatchEvent(new Event('online'))
    expect(api.online.value).toBe(true)
    expect(api.restored.value).toBe(true)

    vi.advanceTimersByTime(ONLINE_RESTORED_NOTICE_MS)
    expect(api.restored.value).toBe(false)
    wrapper.unmount()
  })

  it('stops listening after unmount', () => {
    const { wrapper, api } = mountStatus()
    wrapper.unmount()

    window.dispatchEvent(new Event('offline'))
    expect(api.online.value).toBe(true)
  })
})
