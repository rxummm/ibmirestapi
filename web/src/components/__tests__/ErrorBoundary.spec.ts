import { afterEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, h, nextTick } from 'vue'
import ErrorBoundary from '../ErrorBoundary.vue'
import { i18n } from '../../i18n'

const ElResultStub = {
  name: 'ElResult',
  props: ['icon', 'title', 'subTitle'],
  template:
    '<div class="result-stub"><span class="title">{{ title }}</span><slot name="extra" /></div>',
}

const ElButtonStub = {
  name: 'ElButton',
  props: ['type', 'icon'],
  template: '<button class="button-stub"><slot /></button>',
}

const Broken = defineComponent({
  name: 'BrokenComponent',
  setup() {
    throw new Error('boom')
  },
  render() {
    return h('div', 'never rendered')
  },
})

function mountBoundary() {
  return mount(ErrorBoundary, {
    slots: { default: () => h(Broken) },
    global: {
      plugins: [i18n],
      components: { ElResult: ElResultStub, ElButton: ElButtonStub },
    },
  })
}

describe('ErrorBoundary', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('renders the fallback with a reload button when a child throws', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    const wrapper = mountBoundary()
    await nextTick()

    expect(wrapper.find('.result-stub').exists()).toBe(true)
    expect(wrapper.text()).toContain(i18n.global.t('errorBoundary.title'))
    expect(wrapper.find('.button-stub').text()).toBe(i18n.global.t('common.reload'))
    expect(wrapper.text()).not.toContain('never rendered')
  })

  it('renders the slot when nothing throws', () => {
    const wrapper = mount(ErrorBoundary, {
      slots: { default: () => h('div', { class: 'content' }, 'ok') },
      global: { plugins: [i18n] },
    })
    expect(wrapper.find('.content').text()).toBe('ok')
  })
})
