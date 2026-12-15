<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter, type LocationQuery } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CollectionTag, CopyDocument, Delete, Download, Lock, Refresh } from '@element-plus/icons-vue'
import { exportAuditLogs, fetchAuditLogs, fetchAuditTrace } from '../../api/audit'
import { fetchAdminServers } from '../../api/servers'
import type { ApiRow } from '../../types/api'
import type { StatusTagMap, TableColumn } from '../../types/ui'
import { httpMethodType, httpStatusType } from '../../constants/dict'
import { formatDetail, formatNumber } from '../../utils/format'
import { downloadBlob } from '../../utils/download'
import { copyText } from '../../utils/clipboard'
import { isCanceled } from '../../utils/request'
import { useSavedViews, type SavedView } from '../../composables/useSavedViews'
import { confirmDelete } from '../../composables/useConfirmDelete'
import DataTable from '../../components/DataTable.vue'
import TableDensityToggle from '../../components/TableDensityToggle.vue'
import QueryBar from '../../components/QueryBar.vue'
import StatusTag from '../../components/StatusTag.vue'
import TimeText from '../../components/TimeText.vue'
import RxSkeleton from '../../components/RxSkeleton.vue'
import EmptyState from '../../components/EmptyState.vue'
import ErrorState from '../../components/ErrorState.vue'

defineOptions({ name: 'audit' })

const { t } = useI18n()
const route = useRoute()
const router = useRouter()

const filters = reactive({
  client: '',
  server: '',
  status: null as number | null,
  traceId: '',
})

/* ---------------- 筛选状态与 URL 同步 ---------------- */
function readQuery(query: LocationQuery): void {
  filters.client = typeof query.client === 'string' ? query.client : ''
  filters.server = typeof query.server === 'string' ? query.server : ''
  filters.traceId = typeof query.traceId === 'string' ? query.traceId : ''
  const status = Number(query.status)
  filters.status = Number.isInteger(status) && status > 0 ? status : null
}

function applyQuery(): void {
  readQuery(route.query)
}

function queryFromFilters(): Record<string, string> {
  const query: Record<string, string> = {}
  if (filters.client.trim()) query.client = filters.client.trim()
  if (filters.server) query.server = filters.server
  if (filters.status !== null && filters.status !== undefined) {
    query.status = String(filters.status)
  }
  if (filters.traceId.trim()) query.traceId = filters.traceId.trim()
  return query
}

function syncQuery(): void {
  router.replace({ query: queryFromFilters() }).catch(() => {})
}

const hasFilters = computed(
  () =>
    Boolean(filters.client.trim()) ||
    Boolean(filters.server) ||
    (filters.status !== null && filters.status !== undefined) ||
    Boolean(filters.traceId.trim()),
)

/* ---------------- 列表请求：防抖 + 取消上一次 ---------------- */
const rows = ref<ApiRow[]>([])
const total = ref<number>(0)
const page = ref<number>(0)
const size = ref<number>(20)
const loading = ref<boolean>(false)
/** 首次加载完成后为 true：首屏用骨架屏，之后才用表格 loading。 */
const loaded = ref<boolean>(false)
const error = ref<string>('')
const servers = ref<ApiRow[]>([])

let auditController: AbortController | null = null

async function loadServers(): Promise<void> {
  try {
    servers.value = await fetchAdminServers()
  } catch {
    servers.value = []
  }
}

async function loadAudit(): Promise<void> {
  auditController?.abort()
  const controller = new AbortController()
  auditController = controller

  loading.value = true
  error.value = ''
  try {
    const data = await fetchAuditLogs(
      {
        client: filters.client.trim(),
        server: filters.server,
        status: filters.status,
        traceId: filters.traceId.trim(),
        page: page.value,
        size: size.value,
      },
      { signal: controller.signal },
    )
    if (controller.signal.aborted) return
    rows.value = Array.isArray(data.content) ? data.content : []
    total.value = Number(data.totalElements) || 0
  } catch (err) {
    if (isCanceled(err) || controller.signal.aborted) return
    error.value = t('audit.loadFailed')
    rows.value = []
    total.value = 0
  } finally {
    if (auditController === controller) {
      auditController = null
      loading.value = false
      loaded.value = true
    }
  }
}

/* ---------------- 保存的筛选视图 ---------------- */
const selectedViewId = ref<string>('')

const {
  views: savedViews,
  save: saveView,
  apply: applyView,
  remove: removeView,
} = useSavedViews({
  page: 'audit',
  getQuery: queryFromFilters,
  applyQuery: (query: Record<string, unknown>) => {
    readQuery(query as LocationQuery)
    page.value = 0
    syncQuery()
    loadAudit()
  },
})

watch(
  savedViews,
  (views: SavedView[]) => {
    if (selectedViewId.value && !views.some((view) => view.id === selectedViewId.value)) {
      selectedViewId.value = ''
    }
  },
  { deep: true },
)

function handleApplyView(id: string): void {
  if (!id) return
  applyView(id)
}

async function handleSaveView(): Promise<void> {
  let name: string | undefined
  try {
    const result = await ElMessageBox.prompt(
      t('savedViews.namePlaceholder'),
      t('savedViews.saveTitle'),
      {
        confirmButtonText: t('common.confirm'),
        cancelButtonText: t('common.cancel'),
        inputValue: t('savedViews.defaultName'),
      },
    )
    name = result.value
  } catch {
    return
  }

  if (!String(name || '').trim()) {
    ElMessage.warning(t('savedViews.nameRequired'))
    return
  }

  const view = saveView(name)
  if (view) {
    selectedViewId.value = view.id
    ElMessage.success(t('savedViews.saved'))
  }
}

async function handleDeleteView(): Promise<void> {
  const view = savedViews.value.find((item) => item.id === selectedViewId.value)
  if (!view) return

  const confirmed = await confirmDelete(
    t('savedViews.deleteConfirm', { name: view.name }),
    t('savedViews.deleteTitle'),
  )
  if (!confirmed) return

  removeView(view.id)
  selectedViewId.value = ''
  ElMessage.success(t('savedViews.deleted'))
}

/* ---------------- 导出 CSV ---------------- */
const exporting = ref<boolean>(false)

async function handleExport(): Promise<void> {
  exporting.value = true
  try {
    const { blob, filename } = await exportAuditLogs({
      client: filters.client.trim(),
      server: filters.server,
      status: filters.status,
      traceId: filters.traceId.trim(),
    })
    downloadBlob(blob, filename)
    ElMessage.success(t('audit.exportSuccess'))
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    exporting.value = false
  }
}

/** 文本输入不自动查询：Enter / 查询按钮才提交。 */
function handleSearch(): void {
  page.value = 0
  syncQuery()
  loadAudit()
}

/** 下拉筛选变化：立即查询并回到第 1 页。 */
function handleFilterChange(): void {
  page.value = 0
  syncQuery()
  loadAudit()
}

function handleReset(): void {
  filters.client = ''
  filters.server = ''
  filters.status = null
  filters.traceId = ''
  page.value = 0
  syncQuery()
  loadAudit()
}

function handlePageChange(value: number): void {
  // AppPagination 统一抛 0 起页码，与后端 page 参数一致
  page.value = value
  loadAudit()
}

function handleSizeChange(value: number): void {
  size.value = value
  page.value = 0
  loadAudit()
}

function detailText(row: ApiRow): string {
  return formatDetail(row.DETAIL) || t('audit.detailEmpty')
}

function durationText(value: unknown): string {
  if (value === null || value === undefined || value === '') return '-'
  return t('audit.durationValue', { value: formatNumber(value) })
}

/* ---------------- 行详情抽屉 + trace 聚合 ---------------- */
const drawerVisible = ref<boolean>(false)
const selectedRow = ref<ApiRow | null>(null)
const traceRows = ref<ApiRow[]>([])
const traceLoading = ref<boolean>(false)
const traceError = ref<string>('')
let traceRequestId = 0

/** 后端可能返回数组或分页对象，统一成数组。 */
function normalizeTrace(data: unknown): ApiRow[] {
  if (Array.isArray(data)) return data as ApiRow[]
  const record = data !== null && typeof data === 'object' ? (data as Record<string, unknown>) : {}
  if (Array.isArray(record.content)) return record.content as ApiRow[]
  if (Array.isArray(record.items)) return record.items as ApiRow[]
  return []
}

async function loadTrace(traceId: string): Promise<void> {
  const requestId = ++traceRequestId
  traceRows.value = []
  traceError.value = ''
  if (!traceId) return

  traceLoading.value = true
  try {
    const data = await fetchAuditTrace(traceId)
    if (requestId !== traceRequestId) return
    traceRows.value = normalizeTrace(data)
  } catch {
    if (requestId !== traceRequestId) return
    traceError.value = t('audit.traceLoadFailed')
  } finally {
    if (requestId === traceRequestId) traceLoading.value = false
  }
}

function openRow(row: ApiRow): void {
  selectedRow.value = row
  drawerVisible.value = true
  loadTrace(String(row?.TRACE_ID ?? ''))
}

/** 详情抽屉的时间列：后端字段是动态列名，这里收窄成 TimeText 接受的类型。 */
function eventTimeOf(row: ApiRow | null | undefined): string | number | Date | undefined {
  const value = row?.EVENT_TIME
  return typeof value === 'string' || typeof value === 'number' || value instanceof Date
    ? value
    : undefined
}

/** URI 命中权限相关接口时，提供跳转入口。 */
const accessTarget = computed<{ name: string; labelKey: string } | null>(() => {
  const uri = String(selectedRow.value?.URI || '')
  if (uri.includes('/access/requests')) {
    return { name: 'access-requests', labelKey: 'audit.openAccessRequests' }
  }
  if (uri.includes('/access/grants')) {
    return { name: 'access', labelKey: 'audit.openAccessGrants' }
  }
  return null
})

function goAccessTarget(): void {
  if (accessTarget.value) router.push({ name: accessTarget.value.name })
}

async function copyTraceId(): Promise<void> {
  const traceId = selectedRow.value?.TRACE_ID
  if (!traceId) return
  try {
    await copyText(traceId)
    ElMessage.success(t('audit.traceCopied'))
  } catch {
    ElMessage.error(t('audit.copyFailed'))
  }
}

/* ---------------- 表格列定义 ---------------- */
const columns: TableColumn[] = [
  { key: 'ID', label: 'audit.columns.id', minWidth: 140, showOverflowTooltip: true },
  { key: 'EVENT_TIME', label: 'audit.columns.eventTime', minWidth: 170 },
  { key: 'EVENT_TYPE', label: 'audit.columns.eventType', minWidth: 130 },
  { key: 'CLIENT_ID', label: 'audit.columns.clientId', minWidth: 120, showOverflowTooltip: true },
  { key: 'SERVER_ID', label: 'audit.columns.serverId', minWidth: 120, showOverflowTooltip: true },
  { key: 'METHOD', label: 'audit.columns.method', width: 100 },
  { key: 'URI', label: 'audit.columns.uri', minWidth: 200, showOverflowTooltip: true },
  { key: 'STATUS', label: 'audit.columns.status', width: 100, align: 'right' },
  { key: 'TRACE_ID', label: 'audit.columns.traceId', minWidth: 160, showOverflowTooltip: true },
  { key: 'DURATION_MS', label: 'audit.columns.duration', width: 110, align: 'right' },
]

/** 按当前数据里的 HTTP 状态码生成 StatusTag 映射，保留按区间取色的规则 */
const statusMap = computed<StatusTagMap>(() => {
  const map: StatusTagMap = {}
  for (const row of rows.value) {
    if (row.STATUS === null || row.STATUS === undefined || row.STATUS === '') continue
    map[String(row.STATUS)] = { type: httpStatusType(row.STATUS) }
  }
  return map
})

onMounted(() => {
  applyQuery()
  loadServers()
  loadAudit()
})

onBeforeUnmount(() => {
  auditController?.abort()
})
</script>

<template>
  <div class="page-container">
    <QueryBar
      v-model="filters.client"
      :placeholder="t('audit.filterClient')"
      @search="handleSearch"
      @reset="handleReset"
    >
      <el-select
        v-model="filters.server"
        :placeholder="t('audit.filterServer')"
        :aria-label="t('audit.filterServer')"
        clearable
        filterable
        @change="handleFilterChange"
      >
        <el-option
          v-for="server in servers"
          :key="server.serverId"
          :label="server.serverId"
          :value="server.serverId"
        />
      </el-select>
      <el-input-number
        v-model="filters.status"
        :controls="false"
        :min="100"
        :max="599"
        :placeholder="t('audit.filterStatus')"
        :aria-label="t('audit.filterStatus')"
        class="status-filter"
      />
      <el-input
        v-model="filters.traceId"
        :placeholder="t('audit.filterTraceId')"
        :aria-label="t('audit.filterTraceId')"
        clearable
        @keyup.enter="handleSearch"
      />

      <template #right>
        <div class="saved-views">
          <el-select
            v-model="selectedViewId"
            class="saved-views__select"
            clearable
            :placeholder="t('savedViews.select')"
            :aria-label="t('savedViews.select')"
            @change="handleApplyView"
          >
            <el-option
              v-for="view in savedViews"
              :key="view.id"
              :label="view.name"
              :value="view.id"
            />
            <template #empty>
              <span class="saved-views__empty">{{ t('savedViews.empty') }}</span>
            </template>
          </el-select>
          <el-button plain :icon="CollectionTag" @click="handleSaveView">
            {{ t('savedViews.save') }}
          </el-button>
          <el-button
            plain
            :icon="Delete"
            :disabled="!selectedViewId"
            @click="handleDeleteView"
          >
            {{ t('savedViews.delete') }}
          </el-button>
        </div>

        <el-button plain :icon="Download" :loading="exporting" @click="handleExport">
          {{ t('audit.exportCsv') }}
        </el-button>
        <el-button plain :icon="Refresh" :loading="loading" @click="loadAudit">
          {{ t('common.refresh') }}
        </el-button>
        <TableDensityToggle />
      </template>
    </QueryBar>

    <ErrorState v-if="error" :title="error" class="mb-3" @retry="loadAudit" />

    <RxSkeleton :loading="loading && !loaded" :rows="10">
      <DataTable
        storage-key="audit"
        :show-density="false"
        class="audit-table"
        :data="rows"
        :loading="loading && loaded"
        :columns="columns"
        row-key="ID"
        :total="total"
        :page="page"
        :size="size"
        @update:page="handlePageChange"
        @update:size="handleSizeChange"
        @row-click="openRow"
      >
      <template #expand="{ row }">
        <div class="audit-detail">
          <div class="audit-detail__label">{{ t('audit.columns.detail') }}</div>
          <pre class="audit-detail__content">{{ detailText(row) }}</pre>
        </div>
      </template>

      <template #cell-EVENT_TIME="{ row }">
        <TimeText :value="row.EVENT_TIME" />
      </template>

      <template #cell-EVENT_TYPE="{ row }">
        <el-tag size="small" effect="plain">{{ row.EVENT_TYPE || '-' }}</el-tag>
      </template>

      <template #cell-METHOD="{ row }">
        <el-tag :type="httpMethodType(row.METHOD)" size="small">
          {{ row.METHOD || '-' }}
        </el-tag>
      </template>

      <template #cell-STATUS="{ row }">
        <StatusTag :value="row.STATUS" :map="statusMap" />
      </template>

      <template #cell-TRACE_ID="{ row }">
        <span class="mono">{{ row.TRACE_ID || '-' }}</span>
      </template>

      <template #cell-DURATION_MS="{ row }">
        <span>{{ durationText(row.DURATION_MS) }}</span>
      </template>

      <template #empty>
        <EmptyState
          v-if="!loading && !error"
          :description="hasFilters ? t('audit.emptyFiltered') : t('audit.empty')"
        >
          <el-button v-if="hasFilters" @click="handleReset">
            {{ t('common.reset') }}
          </el-button>
        </EmptyState>
      </template>
      </DataTable>
    </RxSkeleton>

    <el-drawer v-model="drawerVisible" :title="t('audit.drawerTitle')" size="540px">
      <template v-if="selectedRow">
        <div class="drawer-actions">
          <el-button
            plain
            :icon="CopyDocument"
            :disabled="!selectedRow.TRACE_ID"
            @click="copyTraceId"
          >
            {{ t('audit.copyTraceId') }}
          </el-button>
          <el-button
            v-if="accessTarget"
            plain
            type="primary"
            :icon="Lock"
            @click="goAccessTarget"
          >
            {{ t(accessTarget.labelKey) }}
          </el-button>
        </div>

        <el-descriptions :column="1" border size="small">
          <el-descriptions-item :label="t('audit.columns.eventTime')">
            <TimeText :value="eventTimeOf(selectedRow)" />
          </el-descriptions-item>
          <el-descriptions-item :label="t('audit.columns.eventType')">
            {{ selectedRow.EVENT_TYPE || '-' }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('audit.columns.clientId')">
            {{ selectedRow.CLIENT_ID || '-' }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('audit.columns.serverId')">
            {{ selectedRow.SERVER_ID || '-' }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('audit.columns.method')">
            {{ selectedRow.METHOD || '-' }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('audit.columns.uri')">
            <span class="mono">{{ selectedRow.URI || '-' }}</span>
          </el-descriptions-item>
          <el-descriptions-item :label="t('audit.columns.status')">
            {{ selectedRow.STATUS ?? '-' }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('audit.columns.traceId')">
            <span class="mono">{{ selectedRow.TRACE_ID || '-' }}</span>
          </el-descriptions-item>
          <el-descriptions-item :label="t('audit.columns.duration')">
            {{ durationText(selectedRow.DURATION_MS) }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('audit.columns.detail')">
            <pre class="audit-detail__content audit-detail__content--drawer">{{
              detailText(selectedRow)
            }}</pre>
          </el-descriptions-item>
        </el-descriptions>

        <div class="trace-section">
          <div class="trace-section__head">
            <span class="trace-section__title">{{ t('audit.traceTitle') }}</span>
            <span v-if="traceRows.length" class="trace-section__count">
              {{ t('audit.traceCount', { count: traceRows.length }) }}
            </span>
          </div>

          <el-alert
            v-if="!selectedRow.TRACE_ID"
            :title="t('audit.noTraceId')"
            type="info"
            show-icon
            :closable="false"
          />
          <el-alert
            v-else-if="traceError"
            :title="traceError"
            type="error"
            show-icon
            :closable="false"
          />
          <el-table v-else v-loading="traceLoading" :data="traceRows" size="small" border>
            <el-table-column :label="t('audit.columns.eventTime')" min-width="150">
              <template #default="{ row }">
                <TimeText :value="row.EVENT_TIME" />
              </template>
            </el-table-column>
            <el-table-column :label="t('audit.columns.method')" width="90">
              <template #default="{ row }">
                <el-tag :type="httpMethodType(row.METHOD)" size="small">
                  {{ row.METHOD || '-' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column
              :label="t('audit.columns.uri')"
              min-width="180"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                <span class="mono">{{ row.URI || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column :label="t('audit.columns.status')" width="90" align="right">
              <template #default="{ row }">
                <el-tag :type="httpStatusType(row.STATUS)" size="small">
                  {{ row.STATUS ?? '-' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="t('audit.columns.duration')" width="100" align="right">
              <template #default="{ row }">
                {{ durationText(row.DURATION_MS) }}
              </template>
            </el-table-column>
            <template #empty>
              <el-empty :image-size="48" :description="t('audit.traceEmpty')" />
            </template>
          </el-table>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<style scoped>
.status-filter {
  width: 150px;
}

.saved-views {
  display: flex;
  align-items: center;
  gap: 6px;
}

.saved-views__select {
  width: 160px;
}

.saved-views__empty {
  padding: 0 8px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.audit-detail {
  padding: 4px 16px 8px;
}

.audit-detail__label {
  margin-bottom: 6px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.audit-detail__content {
  max-height: 240px;
  margin: 0;
  padding: 10px;
  overflow: auto;
  background: var(--app-hover-bg);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-sm);
  color: var(--app-text-regular);
  font-size: var(--app-font-xs);
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
}

.audit-detail__content--drawer {
  max-height: 180px;
}

.audit-table :deep(.el-table__row) {
  cursor: pointer;
}

.drawer-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.trace-section {
  margin-top: 20px;
}

.trace-section__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}

.trace-section__title {
  color: var(--app-text);
  font-weight: 600;
}

.trace-section__count {
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}
</style>
