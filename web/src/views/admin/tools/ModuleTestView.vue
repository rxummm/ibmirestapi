<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Refresh } from '@element-plus/icons-vue'
import { fetchCustomers, fetchOrders, fetchToolServers, type ToolQueryParams } from '../../../api/tools'
import type { HttpConfig } from '../../../api/http'
import type { ApiRow, PageData } from '../../../types/api'
import type { TagType } from '../../../types/ui'
import { dictOptions, type DictOption } from '../../../constants/dict'
import { isCanceled } from '../../../utils/request'
import {
  hasCapability,
  moduleErrorKind,
  normalizeListPayload,
  type ColumnDef,
} from '../../../utils/tools'
import ServerSelect from '../../../components/ServerSelect.vue'
import DataTable from '../../../components/DataTable.vue'
import RxSkeleton from '../../../components/RxSkeleton.vue'
import TimeText from '../../../components/TimeText.vue'

defineOptions({ name: 'tools-modules' })

const { t } = useI18n()

interface ModuleDef {
  capability: string
  request: (
    serverId: string,
    params: ToolQueryParams,
    config: HttpConfig,
  ) => Promise<PageData<ApiRow>>
}

const MODULES: Record<string, ModuleDef> = {
  orders: { capability: 'orders', request: fetchOrders },
  customers: { capability: 'customers', request: fetchCustomers },
}

/** 模块行字段 → i18n label；未知字段直接显示字段名。 */
const COLUMN_LABEL_KEYS: Record<string, string> = {
  orderId: 'tools.modules.columns.orderId',
  customerId: 'tools.modules.columns.customerId',
  status: 'tools.modules.columns.status',
  amount: 'tools.modules.columns.amount',
  createdAt: 'tools.modules.columns.createdAt',
  version: 'tools.modules.columns.version',
  name: 'tools.modules.columns.name',
  region: 'tools.modules.columns.region',
  creditLimit: 'tools.modules.columns.creditLimit',
}

/** 订单状态 → 文案 + 标签类型统一来自 constants/dict.ts。 */
const STATUS_OPTIONS: DictOption[] = dictOptions('MODULE_ORDER_STATUS')

function statusOption(value: unknown): DictOption | undefined {
  return STATUS_OPTIONS.find((option) => option.value === String(value))
}

const servers = ref<ApiRow[]>([])
const serversLoading = ref<boolean>(false)
const serversError = ref<string>('')
const serverId = ref<string>('')
const activeTab = ref<string>('orders')

const data = reactive({
  columns: [] as ColumnDef[],
  rows: [] as Record<string, unknown>[],
  totalElements: 0,
})
const page = ref<number>(0)
const size = ref<number>(10)
const loading = ref<boolean>(false)
const queried = ref<boolean>(false)
/** '' | 'unavailable' | 'forbidden' | 'error' */
const errorKind = ref<string>('')

let controller: AbortController | null = null
let requestId = 0

const selectedServer = computed<ApiRow | null>(
  () => servers.value.find((server) => server.serverId === serverId.value) || null,
)
const serverOptions = computed<{ serverId: string }[]>(() =>
  servers.value.map((server) => ({ serverId: String(server.serverId ?? '') })),
)
const currentModule = computed<ModuleDef>(() => MODULES[activeTab.value] || MODULES.orders)
const supported = computed<boolean>(() =>
  hasCapability(selectedServer.value, currentModule.value.capability),
)

const endpointPath = computed<string>(() => {
  if (!serverId.value) return ''
  return `/api/v1/servers/${serverId.value}/${activeTab.value}?page=${page.value}&size=${size.value}`
})

function resetResult(): void {
  data.columns = []
  data.rows = []
  data.totalElements = 0
  queried.value = false
  errorKind.value = ''
}

function abortRequest(): void {
  controller?.abort()
  controller = null
  loading.value = false
}

onBeforeUnmount(abortRequest)

async function loadServers(): Promise<void> {
  serversLoading.value = true
  serversError.value = ''
  try {
    const list = await fetchToolServers()
    servers.value = Array.isArray(list) ? list : []
  } catch {
    servers.value = []
    serversError.value = t('tools.modules.loadServersFailed')
  } finally {
    serversLoading.value = false
  }
}

async function loadData(): Promise<void> {
  if (!serverId.value || !supported.value) return

  abortRequest()
  const currentController = new AbortController()
  controller = currentController
  const request = ++requestId

  loading.value = true
  errorKind.value = ''
  try {
    const payload = await currentModule.value.request(
      serverId.value,
      { page: page.value, size: size.value },
      { signal: currentController.signal },
    )
    if (request !== requestId || currentController.signal.aborted) return

    const normalized = normalizeListPayload(payload)
    data.columns = normalized.columns.map((column) => ({
      ...column,
      label: COLUMN_LABEL_KEYS[column.key] || column.key,
    }))
    data.rows = normalized.rows
    data.totalElements = normalized.totalElements
    queried.value = true
  } catch (error) {
    if (isCanceled(error) || currentController.signal.aborted) return
    if (request !== requestId) return
    resetResult()
    queried.value = true
    errorKind.value = moduleErrorKind(error)
  } finally {
    if (request === requestId) loading.value = false
  }
}

watch([serverId, activeTab, supported], async () => {
  resetResult()
  page.value = 0
  if (!serverId.value) return
  if (!supported.value) {
    errorKind.value = 'unavailable'
    queried.value = true
    return
  }
  await loadData()
})

function handlePageChange(value: number): void {
  page.value = Math.max(0, Number(value) || 0)
  loadData()
}

function handleSizeChange(value: number): void {
  const next = Number(value)
  if (next > 0) size.value = next
  page.value = 0
  loadData()
}

function handleRefresh(): Promise<void> | undefined {
  if (!serverId.value || !supported.value) return loadServers()
  return loadData()
}

function statusLabel(value: unknown): string {
  const option = statusOption(value)
  return option ? t(option.labelKey) : String(value ?? '')
}

function statusType(value: unknown): TagType {
  return statusOption(value)?.type || 'info'
}

onMounted(loadServers)
</script>

<template>
  <div class="page-container">
    <div class="search-bar">
      <div class="tools-field tools-field--server">
        <ServerSelect
          v-model="serverId"
          :options="serverOptions"
          :loading="serversLoading"
          :placeholder="t('tools.modules.selectServer')"
        />
      </div>
      <el-button
        plain
        :icon="Refresh"
        :loading="loading || serversLoading"
        :disabled="!serverId"
        @click="handleRefresh"
      >
        {{ t('common.refresh') }}
      </el-button>
    </div>

    <el-alert
      v-if="serversError"
      :title="serversError"
      type="error"
      show-icon
      :closable="false"
      class="mb16"
    />

    <el-card shadow="never" class="tools-card">
      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('tools.modules.tabs.orders')" name="orders" />
        <el-tab-pane :label="t('tools.modules.tabs.customers')" name="customers" />
      </el-tabs>

      <el-empty
        v-if="!serverId"
        :image-size="64"
        :description="t('tools.modules.selectServerHint')"
      />

      <el-result
        v-else-if="errorKind === 'unavailable'"
        icon="warning"
        :title="t('tools.modules.unavailable')"
        :sub-title="
          t('tools.modules.unavailableHint', { capability: currentModule.capability })
        "
      />

      <el-result
        v-else-if="errorKind === 'forbidden'"
        icon="error"
        :title="t('tools.modules.forbidden')"
        :sub-title="t('tools.modules.forbiddenHint')"
      />

      <template v-else>
        <div class="tools-endpoint mono">GET {{ endpointPath }}</div>

        <el-alert
          v-if="errorKind === 'error'"
          :title="t('tools.modules.loadFailed')"
          type="error"
          show-icon
          :closable="false"
          class="mb16"
        />

        <RxSkeleton :loading="loading && !data.rows.length" :rows="6">
          <DataTable
            :storage-key="`tools-module-${activeTab}`"
            :data="data.rows"
            :loading="loading"
            :columns="data.columns"
            :total="data.totalElements"
            :page="page"
            :size="size"
            @update:page="handlePageChange"
            @update:size="handleSizeChange"
          >
            <template #cell-status="{ row }">
              <el-tag :type="statusType(row.status)" size="small" effect="plain">
                {{ statusLabel(row.status) }}
              </el-tag>
            </template>

            <template #cell-createdAt="{ row }">
              <TimeText :value="row.createdAt" />
            </template>

            <template #empty>
              <el-empty
                v-if="!loading"
                :image-size="64"
                :description="t('tools.modules.empty')"
              />
            </template>
          </DataTable>
        </RxSkeleton>
      </template>
    </el-card>
  </div>
</template>

<style scoped>
.tools-field {
  width: 240px;
}

.tools-field :deep(.el-select) {
  width: 100%;
}

.tools-card {
  margin-top: var(--app-space-2);
}

.tools-endpoint {
  margin-bottom: var(--app-space-2);
  padding: 8px 12px;
  overflow: auto;
  border-radius: var(--app-radius-sm);
  background: var(--app-hover-bg);
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
  white-space: nowrap;
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}

@media (max-width: 720px) {
  .tools-field {
    width: 100%;
  }
}
</style>
