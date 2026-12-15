import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import CommandPalette from '../CommandPalette.vue'
import { i18n } from '../../i18n'

vi.mock('../../api/clients', () => ({
  fetchClients: vi.fn(() =>
    Promise.resolve([{ clientId: 'web-console', scopes: ['read'], servers: ['S1'] }]),
  ),
}))

const Page = { template: '<div />' }

function makeRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      {
        path: '/admin/servers',
        name: 'servers',
        component: Page,
        meta: { titleKey: 'menu.servers', icon: 'Monitor' },
      },
      {
        path: '/admin/clients',
        name: 'clients',
        component: Page,
        meta: { titleKey: 'menu.clients', icon: 'User' },
      },
    ],
  })
}

async function mountPalette() {
  const router = makeRouter()
  await router.push('/admin/servers')
  await router.isReady()

  const wrapper = mount(CommandPalette, {
    props: { modelValue: true, servers: ['S1'] },
    global: {
      plugins: [i18n, router],
      stubs: {
        teleport: true,
        'el-icon': { template: '<span class="icon-stub"><slot /></span>' },
      },
    },
  })
  await flushPromises()
  return { wrapper, router }
}

afterEach(() => {
  document.body.style.overflow = ''
})

describe('CommandPalette', () => {
  it('groups pages, servers and clients', async () => {
    const { wrapper } = await mountPalette()
    const text = wrapper.text()

    expect(text).toContain(i18n.global.t('commandPalette.groups.page'))
    expect(text).toContain(i18n.global.t('commandPalette.groups.server'))
    expect(text).toContain(i18n.global.t('commandPalette.groups.client'))
    expect(text).toContain('S1')
    expect(text).toContain('web-console')
    wrapper.unmount()
  })

  it('filters results and opens the highlighted one with Enter', async () => {
    const { wrapper, router } = await mountPalette()
    const input = wrapper.find('.command-search__input')

    await input.setValue('web')
    await flushPromises()

    expect(wrapper.text()).toContain('web-console')
    expect(wrapper.text()).not.toContain('S1')

    await input.trigger('keydown', { key: 'Enter' })
    await flushPromises()

    expect(router.currentRoute.value.name).toBe('clients')
    expect(router.currentRoute.value.query.keyword).toBe('web-console')
    expect(wrapper.emitted('update:modelValue')).toEqual([[false]])
    wrapper.unmount()
  })

  it('closes on Escape', async () => {
    const { wrapper } = await mountPalette()

    await wrapper.find('.command-search__input').trigger('keydown', { key: 'Escape' })

    expect(wrapper.emitted('update:modelValue')).toEqual([[false]])
    wrapper.unmount()
  })

  it('shows an empty state when nothing matches', async () => {
    const { wrapper } = await mountPalette()

    await wrapper.find('.command-search__input').setValue('zzz-no-match')
    await flushPromises()

    expect(wrapper.find('.command-empty').text()).toBe(
      i18n.global.t('commandPalette.empty'),
    )
    wrapper.unmount()
  })
})
