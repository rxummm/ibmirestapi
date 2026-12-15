import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { defineComponent, h } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import {
  broadcastSessionMessage,
  SESSION_CHANNEL_NAME,
  useCrossTabSession,
} from '../useCrossTabSession'
import { useAuthStore } from '../../stores/auth'
import { STORAGE_KEYS } from '../../constants/storageKeys'

/** 最小 BroadcastChannel 替身：记录实例与发送内容，便于手动投递消息。 */
class FakeBroadcastChannel {
  static instances: FakeBroadcastChannel[] = []

  readonly name: string
  onmessage: ((event: MessageEvent) => void) | null = null
  posted: unknown[] = []
  closed = false

  constructor(name: string) {
    this.name = name
    FakeBroadcastChannel.instances.push(this)
  }

  postMessage(data: unknown): void {
    this.posted.push(data)
  }

  close(): void {
    this.closed = true
  }
}

const Page = { template: '<div />' }

function makeRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/login', name: 'login', component: Page },
      { path: '/admin/servers', name: 'servers', component: Page },
    ],
  })
}

async function mountListener() {
  const router = makeRouter()
  await router.push('/admin/servers')
  await router.isReady()

  const Host = defineComponent({
    setup() {
      useCrossTabSession()
      return () => h('div')
    },
  })

  const wrapper = mount(Host, { global: { plugins: [router] } })
  await flushPromises()
  return { wrapper, router }
}

describe('useCrossTabSession', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    sessionStorage.clear()
    localStorage.clear()
    FakeBroadcastChannel.instances = []
    vi.stubGlobal('BroadcastChannel', FakeBroadcastChannel)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('opens the shared channel on mount and closes it on unmount', async () => {
    const { wrapper } = await mountListener()
    const channel = FakeBroadcastChannel.instances[0]

    expect(channel.name).toBe(SESSION_CHANNEL_NAME)
    expect(channel.closed).toBe(false)

    wrapper.unmount()
    expect(channel.closed).toBe(true)
  })

  it('clears the session and navigates to login when another tab logs out', async () => {
    const { wrapper, router } = await mountListener()
    const auth = useAuthStore()
    auth.token = 'token-1'
    auth.expiresAt = Date.now() + 60_000

    const channel = FakeBroadcastChannel.instances[0]
    channel.onmessage?.({ data: { type: 'logout' } } as MessageEvent)
    await flushPromises()

    expect(auth.token).toBe('')
    expect(router.currentRoute.value.name).toBe('login')
    wrapper.unmount()
  })

  it('updates the expiry when another tab renews the session', async () => {
    const { wrapper } = await mountListener()
    const auth = useAuthStore()
    auth.token = 'token-1'
    auth.expiresAt = 1000

    const channel = FakeBroadcastChannel.instances[0]
    channel.onmessage?.({
      data: { type: 'renewed', expiresAt: Date.now() + 120_000 },
    } as MessageEvent)
    await flushPromises()

    expect(auth.expiresAt).toBeGreaterThan(1000)
    wrapper.unmount()
  })

  it('ignores messages when this tab has no session', async () => {
    const { wrapper, router } = await mountListener()

    FakeBroadcastChannel.instances[0].onmessage?.({
      data: { type: 'logout' },
    } as MessageEvent)
    await flushPromises()

    expect(router.currentRoute.value.name).toBe('servers')
    wrapper.unmount()
  })

  it('broadcasts over BroadcastChannel', () => {
    broadcastSessionMessage({ type: 'logout' })

    const channel = FakeBroadcastChannel.instances.at(-1)
    expect(channel?.posted).toEqual([
      expect.objectContaining({ type: 'logout', at: expect.any(Number) }),
    ])
    expect(channel?.closed).toBe(true)
  })

  it('falls back to a storage event without BroadcastChannel', async () => {
    vi.stubGlobal('BroadcastChannel', undefined)
    const { wrapper } = await mountListener()
    const auth = useAuthStore()
    auth.token = 'token-1'
    auth.expiresAt = 1000

    broadcastSessionMessage({ type: 'renewed', expiresAt: Date.now() + 90_000 })
    const raw = localStorage.getItem(STORAGE_KEYS.sessionEvent)
    expect(raw).toBeTruthy()

    window.dispatchEvent(
      new StorageEvent('storage', { key: STORAGE_KEYS.sessionEvent, newValue: raw }),
    )
    await flushPromises()

    expect(auth.expiresAt).toBeGreaterThan(1000)
    wrapper.unmount()
  })
})
