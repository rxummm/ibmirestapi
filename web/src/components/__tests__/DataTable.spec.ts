import { beforeEach, describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { h, nextTick } from 'vue'
import DataTable from '../DataTable.vue'
import { i18n } from '../../i18n'
import { STORAGE_KEYS, tablePrefKey } from '../../constants/storageKeys'
import { setTableDensity } from '../../composables/usePreferences'

const ElCardStub = {
  name: 'ElCard',
  props: ['shadow'],
  template: '<div class="card-stub"><slot name="header" /><slot /></div>',
}

const ElTableStub = {
  name: 'ElTable',
  props: [
    'data',
    'rowKey',
    'size',
    'stripe',
    'border',
    'height',
    'maxHeight',
    'headerSticky',
  ],
  emits: ['selection-change', 'header-dragend', 'row-click', 'row-dblclick'],
  template: '<div class="table-stub"><slot /><slot name="empty" /></div>',
}

const ElTableColumnStub = {
  name: 'ElTableColumn',
  props: [
    'prop',
    'columnKey',
    'label',
    'width',
    'minWidth',
    'align',
    'showOverflowTooltip',
    'fixed',
    'type',
  ],
  template:
    '<div class="column-stub" :data-key="columnKey" :data-width="width"><slot :row="{}" :$index="0" /></div>',
}

const ElEmptyStub = {
  name: 'ElEmpty',
  props: ['imageSize', 'description'],
  template: '<div class="empty-stub">{{ description }}<slot /></div>',
}

function mountTable(props = {}, slots = {}) {
  return mount(DataTable, {
    props,
    slots,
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
  })
}

describe('DataTable', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  it('shows no density switch without a storage key', () => {
    const wrapper = mountTable({ columns: [] })
    expect(wrapper.find('.density-toggle').exists()).toBe(false)
  })

  it('toggles row density and persists it', async () => {
    const wrapper = mountTable({ columns: [], storageKey: 'unit-table' })
    const buttons = wrapper.findAll('.density-toggle__btn')

    expect(buttons[0].classes()).toContain('is-active')
    expect(wrapper.findComponent(ElTableStub).props('size')).toBe('default')

    await buttons[1].trigger('click')

    expect(buttons[1].classes()).toContain('is-active')
    expect(wrapper.findComponent(ElTableStub).props('size')).toBe('small')
    // 行密度是全局偏好，不再按表格单独持久化。
    expect(localStorage.getItem(STORAGE_KEYS.tableDensity)).toBe('compact')
  })

  it('follows the global compact density', () => {
    setTableDensity('compact')
    const wrapper = mountTable({ columns: [], storageKey: 'unit-table' })
    expect(wrapper.findComponent(ElTableStub).props('size')).toBe('small')
  })

  it('persists dragged column widths and applies them on the next mount', async () => {
    const columns = [{ key: 'name', label: 'common.appName', minWidth: 100 }]
    const wrapper = mountTable({ columns, storageKey: 'unit-table' })

    wrapper.findComponent(ElTableStub).vm.$emit('header-dragend', 222, 100, {
      columnKey: 'name',
    })
    await nextTick()

    expect(JSON.parse(localStorage.getItem(tablePrefKey('unit-table', 'widths')) ?? 'null')).toEqual({
      name: 222,
    })

    wrapper.unmount()
    const again = mountTable({ columns, storageKey: 'unit-table' })
    const column = again.findComponent(ElTableColumnStub)
    expect(column.props('width')).toBe(222)
    expect(column.props('minWidth')).toBeUndefined()
  })

  it('renders action buttons provided through the empty slot', () => {
    const wrapper = mountTable(
      { columns: [] },
      { empty: () => h('button', { class: 'empty-action' }, 'create') },
    )
    expect(wrapper.find('.empty-action').exists()).toBe(true)
  })

  it('re-emits row double click events', async () => {
    const wrapper = mountTable({ columns: [] })

    wrapper.findComponent(ElTableStub).vm.$emit('row-dblclick', { id: 1 })
    await nextTick()

    expect(wrapper.emitted('row-dblclick')).toEqual([[{ id: 1 }]])
  })

  it('passes height / max-height and enables the sticky header', () => {
    const wrapper = mountTable({ columns: [], height: 360, maxHeight: 480 })
    const table = wrapper.findComponent(ElTableStub)

    expect(table.props('height')).toBe(360)
    expect(table.props('maxHeight')).toBe(480)
    expect(table.props('headerSticky')).toBe(true)
    expect(wrapper.find('.data-table--fixed-header').exists()).toBe(true)
  })

  it('leaves the header non-sticky without a height', () => {
    const wrapper = mountTable({ columns: [] })

    expect(wrapper.findComponent(ElTableStub).props('headerSticky')).toBe(false)
    expect(wrapper.find('.data-table--fixed-header').exists()).toBe(false)
  })
})
