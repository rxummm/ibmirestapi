import { describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { configureAxe } from 'vitest-axe'
import type { AxeResults } from 'axe-core'
import { createMemoryHistory, createRouter } from 'vue-router'
import TimeText from '../TimeText.vue'
import StatusTag from '../StatusTag.vue'
import DataTable from '../DataTable.vue'
import CommandPalette from '../CommandPalette.vue'
import { i18n } from '../../i18n'

vi.mock('../../api/clients', () => ({
  fetchClients: vi.fn(() => Promise.resolve([])),
}))

/**
 * 可访问性回归：用 axe-core 检查主要展示组件的渲染结果。
 * 组件挂到 document.body 上，保证 axe 能拿到完整上下文；用例结束再卸载。
 */
const TagStub = {
  name: 'ElTag',
  props: ['type', 'size', 'effect'],
  template: '<span class="tag-stub" :data-type="type"><slot /></span>',
}

const ElCardStub = {
  name: 'ElCard',
  props: ['shadow'],
  template: '<section><slot name="header" /><slot /></section>',
}

const ElTableStub = {
  name: 'ElTable',
  props: ['data', 'rowKey', 'size', 'stripe', 'border', 'height', 'maxHeight', 'headerSticky'],
  emits: ['selection-change', 'header-dragend', 'row-click', 'row-dblclick'],
  template: '<div class="table-stub"><slot /><slot name="empty" /></div>',
}

const ElTableColumnStub = {
  name: 'ElTableColumn',
  props: ['prop', 'columnKey', 'label', 'width', 'minWidth', 'align', 'fixed', 'type'],
  template: '<div class="column-stub"><slot :row="{}" :index="0" :$index="0" /></div>',
}

const ElEmptyStub = {
  name: 'ElEmpty',
  props: ['imageSize', 'description'],
  template: '<div class="empty-stub">{{ description }}<slot /></div>',
}

// jsdom 没有 canvas / 真实布局，颜色对比度无法计算，禁用该规则避免无效告警。
// 颜色对比度依赖真实渲染，改为人工检查（见 README「可访问性检查清单」）。
const axe = configureAxe({ rules: { 'color-contrast': { enabled: false } } })

/** 匹配器在 src/test/setup.ts 注册；其类型扩展只覆盖旧版 Vi 命名空间，这里收窄后调用。 */
interface AxeMatcher {
  toHaveNoViolations: () => void
}

function expectNoViolations(results: AxeResults): void {
  const assertion = expect(results) as unknown as AxeMatcher
  assertion.toHaveNoViolations()
}

describe('accessibility (axe)', () => {
  it('TimeText renders accessible time text', async () => {
    const wrapper = mount(TimeText, {
      props: { value: '2026-12-15T10:00:00Z' },
      global: { plugins: [i18n] },
      attachTo: document.body,
    })
    try {
      expectNoViolations(await axe(wrapper.element))
    } finally {
      wrapper.unmount()
    }
  })

  it('StatusTag renders an accessible status tag', async () => {
    const wrapper = mount(StatusTag, {
      props: { value: 'OPEN' },
      global: {
        plugins: [i18n],
        components: { ElTag: TagStub },
      },
      attachTo: document.body,
    })
    try {
      expectNoViolations(await axe(wrapper.element))
    } finally {
      wrapper.unmount()
    }
  })

  it('DataTable renders accessibly', async () => {
    localStorage.clear()
    const wrapper = mount(DataTable, {
      props: {
        columns: [{ key: 'name', label: 'common.appName', minWidth: 120 }],
        storageKey: 'a11y-table',
      },
      global: {
        plugins: [i18n],
        components: {
          ElCard: ElCardStub,
          ElTable: ElTableStub,
          ElTableColumn: ElTableColumnStub,
          ElEmpty: ElEmptyStub,
        },
        directives: { loading: {} },
      },
      attachTo: document.body,
    })
    try {
      expectNoViolations(await axe(wrapper.element))
    } finally {
      wrapper.unmount()
      localStorage.clear()
    }
  })

  it('CommandPalette renders accessibly', async () => {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        {
          path: '/admin/servers',
          name: 'servers',
          component: { template: '<div />' },
          meta: { titleKey: 'menu.servers', icon: 'Monitor' },
        },
      ],
    })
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
      attachTo: document.body,
    })
    await flushPromises()
    try {
      expectNoViolations(await axe(wrapper.element))
    } finally {
      wrapper.unmount()
      document.body.style.overflow = ''
    }
  })
})
