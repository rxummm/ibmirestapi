import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { defineComponent } from 'vue'
import ClientsView from '../ClientsView.vue'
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
}))
vi.mock('../../../api/servers', () => serversApi)

vi.mock('vue-router', () => ({
  useRoute: () => ({ query: {} }),
  useRouter: () => ({ replace: vi.fn() }),
}))

/* ---------------- Element Plus / DataTable stubs ---------------- */
const DataTableStub = defineComponent({
  name: 'DataTable',
  props: ['data', 'columns', 'loading', 'title', 'rowKey', 'storageKey'],
  template: `
    <div class="data-table-stub">
      <div v-for="row in data" :key="row[rowKey]" class="row-stub">
        <slot name="cell-clientId" :row="row" />
        <slot name="cell-actions" :row="row" />
      </div>
      <slot name="empty" />
    </div>
  `,
})

const ElAlertStub = defineComponent({
  name: 'ElAlert',
  props: ['title', 'type', 'showIcon', 'closable'],
  template: '<div class="el-alert-stub">{{ title }}</div>',
})

const ElInputStub = defineComponent({
  name: 'ElInput',
  props: ['modelValue', 'placeholder', 'disabled', 'type', 'rows', 'maxlength'],
  emits: ['update:modelValue'],
  template:
    '<input class="el-input-stub" :value="modelValue" :placeholder="placeholder" :disabled="disabled" />',
})

const ElButtonStub = defineComponent({
  name: 'ElButton',
  props: ['type', 'link', 'loading', 'disabled', 'icon'],
  emits: ['click'],
  template:
    '<button class="el-button-stub" :disabled="disabled" @click="$emit(\'click\')"><slot /></button>',
})

const ElTagStub = defineComponent({
  name: 'ElTag',
  props: ['type', 'size', 'effect'],
  template: '<span class="el-tag-stub"><slot /></span>',
})

const ElDialogStub = defineComponent({
  name: 'ElDialog',
  props: ['modelValue', 'title', 'width'],
  template: `
    <div v-if="modelValue" class="dialog-stub">
      <div class="dialog-title">{{ title }}</div>
      <slot />
      <slot name="footer" />
    </div>
  `,
})

const ElFormStub = defineComponent({
  name: 'ElForm',
  methods: {
    validate: async () => true,
    clearValidate: () => {},
  },
  template: '<form class="el-form-stub"><slot /></form>',
})

const ElFormItemStub = defineComponent({
  name: 'ElFormItem',
  props: ['label', 'prop'],
  template: '<div class="el-form-item-stub"><span>{{ label }}</span><slot /></div>',
})

const ElSelectStub = defineComponent({
  name: 'ElSelect',
  props: ['modelValue', 'multiple', 'filterable', 'disabled', 'placeholder'],
  template: '<div class="el-select-stub"><slot /></div>',
})

const ElOptionStub = defineComponent({
  name: 'ElOption',
  props: ['label', 'value'],
  template: '<span class="el-option-stub">{{ label }}</span>',
})

const ElSwitchStub = defineComponent({
  name: 'ElSwitch',
  props: ['modelValue', 'activeText', 'inactiveText', 'disabled'],
  template: '<span class="el-switch-stub" />',
})

const ElDescriptionsStub = defineComponent({
  name: 'ElDescriptions',
  template: '<div class="el-descriptions-stub"><slot /></div>',
})

const ElDescriptionsItemStub = defineComponent({
  name: 'ElDescriptionsItem',
  props: ['label'],
  template: '<div class="el-descriptions-item-stub">{{ label }}<slot /></div>',
})

const ElEmptyStub = defineComponent({
  name: 'ElEmpty',
  props: ['imageSize', 'description'],
  template: '<div class="el-empty-stub">{{ description }}<slot /></div>',
})

const stubs = {
  DataTable: DataTableStub,
  ElAlert: ElAlertStub,
  ElInput: ElInputStub,
  ElButton: ElButtonStub,
  ElTag: ElTagStub,
  ElDialog: ElDialogStub,
  ElForm: ElFormStub,
  ElFormItem: ElFormItemStub,
  ElSelect: ElSelectStub,
  ElOption: ElOptionStub,
  ElSwitch: ElSwitchStub,
  ElDescriptions: ElDescriptionsStub,
  ElDescriptionsItem: ElDescriptionsItemStub,
  ElEmpty: ElEmptyStub,
}

function mountView() {
  return mount(ClientsView, {
    global: {
      plugins: [i18n],
      stubs,
    },
  })
}

const rows = [
  { clientId: 'web-console', enabled: true, scopes: ['ibmi.read'], servers: ['US400CND'] },
  { clientId: 'report-job', enabled: false, scopes: ['ibmi.report'], servers: [] },
]

describe('ClientsView', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.clearAllMocks()
    clientsApi.fetchClients.mockResolvedValue(rows)
    serversApi.fetchServers.mockResolvedValue([])
  })

  it('renders the rows returned by the clients API', async () => {
    const wrapper = mountView()
    await flushPromises()

    expect(clientsApi.fetchClients).toHaveBeenCalledTimes(1)
    const rendered = wrapper.findAll('.row-stub')
    expect(rendered).toHaveLength(2)
    expect(rendered[0].text()).toContain('web-console')
    expect(rendered[1].text()).toContain('report-job')
  })

  it('opens the edit dialog with the row values', async () => {
    const wrapper = mountView()
    await flushPromises()

    // 每行的按钮顺序：编辑、轮换密钥、禁用（禁用仅启用行显示）。
    await wrapper.findAll('.row-stub')[0].findAll('.el-button-stub')[0].trigger('click')
    await flushPromises()

    const dialog = wrapper.find('.dialog-stub')
    expect(dialog.exists()).toBe(true)
    expect(dialog.text()).toContain(i18n.global.t('clients.editTitle'))
    expect(dialog.find('.el-input-stub').attributes('value')).toBe('web-console')
  })
})
