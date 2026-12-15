import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { defineComponent } from 'vue'
import { createPinia } from 'pinia'
import { configureAxe } from 'vitest-axe'
import type { AxeResults } from 'axe-core'
import ClientsView from '../ClientsView.vue'
import AuditView from '../AuditView.vue'
import { i18n } from '../../../i18n'

/* ---------------- API mocks ---------------- */
const clientsApi = vi.hoisted(() => ({
  fetchClients: vi.fn(),
  createClient: vi.fn(),
  updateClient: vi.fn(),
  rotateClientSecret: vi.fn(),
  disableClient: vi.fn(),
}))
vi.mock('../../../api/clients', () => clientsApi)

const serversApi = vi.hoisted(() => ({
  fetchServers: vi.fn(),
  fetchAdminServers: vi.fn(),
}))
vi.mock('../../../api/servers', () => serversApi)

const auditApi = vi.hoisted(() => ({
  fetchAuditLogs: vi.fn(),
  exportAuditLogs: vi.fn(),
  fetchAuditTrace: vi.fn(),
}))
vi.mock('../../../api/audit', () => auditApi)

vi.mock('vue-router', () => ({
  useRoute: () => ({ query: {} }),
  useRouter: () => ({ replace: vi.fn(), push: vi.fn() }),
}))

/* ---------------- Element Plus stubs ---------------- */
// 页面级用例只关心页面自身的结构 / 文案 / ARIA；Element Plus 组件用语义化最小 stub，
// 既能在 jsdom 下稳定渲染，又不会把组件库内部实现的可访问性问题算到页面头上。

const ElInputStub = defineComponent({
  name: 'ElInput',
  props: ['modelValue', 'placeholder', 'disabled', 'type', 'rows', 'maxlength', 'clearable'],
  template:
    '<input :value="modelValue" :placeholder="placeholder" :disabled="disabled" :type="type || \'text\'" />',
})

const ElInputNumberStub = defineComponent({
  name: 'ElInputNumber',
  props: ['modelValue', 'controls', 'min', 'max', 'placeholder'],
  template: '<input type="number" :value="modelValue" :placeholder="placeholder" />',
})

const ElButtonStub = defineComponent({
  name: 'ElButton',
  props: ['type', 'link', 'plain', 'loading', 'disabled', 'icon'],
  emits: ['click'],
  template:
    '<button type="button" :disabled="disabled || loading" @click="$emit(\'click\')"><slot /></button>',
})

const ElTagStub = defineComponent({
  name: 'ElTag',
  props: ['type', 'size', 'effect'],
  template: '<span class="el-tag-stub"><slot /></span>',
})

const ElOptionStub = defineComponent({
  name: 'ElOption',
  props: ['label', 'value'],
  template: '<span class="el-option-stub">{{ label }}</span>',
})

const ElSelectStub = defineComponent({
  name: 'ElSelect',
  inheritAttrs: false,
  props: ['modelValue', 'multiple', 'filterable', 'disabled', 'placeholder', 'clearable'],
  template: '<div role="group" :aria-label="$attrs[\'aria-label\']"><slot /></div>',
})

const ElTooltipStub = defineComponent({
  name: 'ElTooltip',
  props: ['content', 'placement'],
  template: '<span :title="content"><slot /></span>',
})

const ElIconStub = defineComponent({
  name: 'ElIcon',
  inheritAttrs: false,
  props: ['size'],
  template: '<span role="img" :aria-label="$attrs[\'aria-label\']"><slot /></span>',
})

const ElAlertStub = defineComponent({
  name: 'ElAlert',
  props: ['title', 'type', 'showIcon', 'closable'],
  template: '<div role="alert">{{ title }}<slot /></div>',
})

const ElEmptyStub = defineComponent({
  name: 'ElEmpty',
  props: ['imageSize', 'description'],
  template: '<div class="el-empty-stub">{{ description }}<slot /></div>',
})

const ElDialogStub = defineComponent({
  name: 'ElDialog',
  props: ['modelValue', 'title', 'width'],
  template:
    '<div v-if="modelValue" role="dialog" :aria-label="title"><slot /><slot name="footer" /></div>',
})

const ElDrawerStub = defineComponent({
  name: 'ElDrawer',
  props: ['modelValue', 'title', 'size'],
  template: '<div v-if="modelValue" role="dialog" :aria-label="title"><slot /></div>',
})

const ElFormStub = defineComponent({
  name: 'ElForm',
  props: ['model', 'rules', 'labelPosition', 'labelWidth', 'id', 'scrollToError'],
  methods: {
    validate: async () => true,
    clearValidate: () => {},
  },
  template: '<form><slot /></form>',
})

const ElFormItemStub = defineComponent({
  name: 'ElFormItem',
  props: ['label', 'prop'],
  template: '<div><span v-if="label">{{ label }}</span><slot /></div>',
})

const ElSwitchStub = defineComponent({
  name: 'ElSwitch',
  props: ['modelValue', 'activeText', 'inactiveText', 'disabled'],
  template:
    '<button type="button" :aria-pressed="Boolean(modelValue)">{{ modelValue ? activeText : inactiveText }}</button>',
})

const ElDescriptionsStub = defineComponent({
  name: 'ElDescriptions',
  template: '<dl><slot /></dl>',
})

const ElDescriptionsItemStub = defineComponent({
  name: 'ElDescriptionsItem',
  props: ['label'],
  template: '<div><dt>{{ label }}</dt><dd><slot /></dd></div>',
})

const ElTableStub = defineComponent({
  name: 'ElTable',
  props: ['data', 'size', 'border'],
  template: '<div class="el-table-stub"><slot /></div>',
})

const ElTableColumnStub = defineComponent({
  name: 'ElTableColumn',
  props: ['label', 'width', 'minWidth', 'align', 'showOverflowTooltip'],
  template: '<div>{{ label }}<slot :row="{}" /></div>',
})

const ElSkeletonStub = defineComponent({
  name: 'ElSkeleton',
  props: ['rows', 'animated'],
  template: '<div class="el-skeleton-stub" aria-hidden="true" />',
})

const DataTableStub = defineComponent({
  name: 'DataTable',
  props: [
    'data',
    'columns',
    'loading',
    'title',
    'rowKey',
    'storageKey',
    'total',
    'page',
    'size',
    'showDensity',
  ],
  template: `
    <section class="data-table-stub">
      <header><slot name="title" /><slot name="actions" /></header>
      <ul>
        <li v-for="(row, index) in data" :key="row[rowKey] ?? index">
          {{ row.title ?? row.ID ?? row.clientId ?? index }}
        </li>
      </ul>
      <slot name="empty" />
    </section>
  `,
})

const stubs = {
  DataTable: DataTableStub,
  ElInput: ElInputStub,
  ElInputNumber: ElInputNumberStub,
  ElButton: ElButtonStub,
  ElTag: ElTagStub,
  ElOption: ElOptionStub,
  ElSelect: ElSelectStub,
  ElTooltip: ElTooltipStub,
  ElIcon: ElIconStub,
  ElAlert: ElAlertStub,
  ElEmpty: ElEmptyStub,
  ElDialog: ElDialogStub,
  ElDrawer: ElDrawerStub,
  ElForm: ElFormStub,
  ElFormItem: ElFormItemStub,
  ElSwitch: ElSwitchStub,
  ElDescriptions: ElDescriptionsStub,
  ElDescriptionsItem: ElDescriptionsItemStub,
  ElTable: ElTableStub,
  ElTableColumn: ElTableColumnStub,
  ElSkeleton: ElSkeletonStub,
}

// jsdom 没有真实布局与 canvas，颜色对比度无法计算，关闭该规则（对比度改为人工检查）。
const axe = configureAxe({ rules: { 'color-contrast': { enabled: false } } })

interface AxeMatcher {
  toHaveNoViolations: () => void
}

function expectNoViolations(results: AxeResults): void {
  const assertion = expect(results) as unknown as AxeMatcher
  assertion.toHaveNoViolations()
}

async function mountView(component: Parameters<typeof mount>[0]): Promise<VueWrapper> {
  const wrapper = mount(component, {
    global: {
      plugins: [i18n, createPinia()],
      stubs,
      directives: { loading: {} },
    },
    attachTo: document.body,
  })
  await flushPromises()
  return wrapper
}

const clientRows = [
  { clientId: 'web-console', enabled: true, scopes: ['ibmi.read'], servers: ['US400CND'] },
  { clientId: 'report-job', enabled: false, scopes: ['ibmi.report'], servers: [] },
]

describe('admin views accessibility (axe)', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.clearAllMocks()
    clientsApi.fetchClients.mockResolvedValue(clientRows)
    serversApi.fetchServers.mockResolvedValue([{ serverId: 'US400CND' }])
    serversApi.fetchAdminServers.mockResolvedValue([{ serverId: 'US400CND' }])
    auditApi.fetchAuditLogs.mockResolvedValue({ content: [], totalElements: 0 })
  })

  it('ClientsView renders without axe violations', async () => {
    const wrapper = await mountView(ClientsView)
    try {
      expectNoViolations(await axe(wrapper.element))
    } finally {
      wrapper.unmount()
    }
  })

  it('AuditView renders without axe violations', async () => {
    const wrapper = await mountView(AuditView)
    try {
      expectNoViolations(await axe(wrapper.element))
    } finally {
      wrapper.unmount()
    }
  })
})
