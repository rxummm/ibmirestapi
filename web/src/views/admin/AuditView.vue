<script setup>
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { Download, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { exportAuditLogs, fetchAuditLogs } from '../../api/audit'
import { fetchAdminServers } from '../../api/servers'
import { formatDateTime, formatDetail } from '../../utils/format'
import { downloadBlob } from '../../utils/download'
import PageHeader from '../../components/PageHeader.vue'

defineOptions({ name: 'audit' })

const { t, locale } = useI18n()
const route = useRoute()
const router = useRouter()

const filters = reactive({
  client: '',
  server: '',
  status: null,
  traceId: '',
})

/* ---------------- 筛选状态同步到 URL ---------------- */
function applyQuery() {
  const query = route.query
  filters.client = typeof query.client === 'string' ? query.client : ''
  filters.server = typeof query.server === 'string' ? query.server : ''
  filters.traceId = typeof query.traceId === 'string' ? query.traceId : ''
  const status = Number(query.status)
  filters.status = Number.isInteger(status) && status > 0 ? status : null
}

function syncQuery() {
  const query = {}
  if (filters.client.trim()) query.client = filters.client.trim()
  if (filters.server) query.server = filters.server
  if (filters.status !== null && filters.status !== undefined) {
    query.status = String(filters.status)
  }
  if (filters.traceId.trim()) query.traceId = filters.traceId.trim()
  router.replace({ query }).catch(() => {})
}

watch(filters, syncQuery, { deep: true })

const rows = ref([])
const total = ref(0)
const page = ref(0)
const size = ref(20)
const loading = ref(false)
const error = ref('')
const servers = ref([])

async function loadServers() {
  try {
    servers.value = await fetchAdminServers()
  } catch {
    servers.value = []
  }
}

async function loadAudit() {
  loading.value = true
  error.value = ''
  try {
    const data = await fetchAuditLogs({
      client: filters.client.trim(),
      server: filters.server,
      status: filters.status,
      traceId: filters.traceId.trim(),
      page: page.value,
      size: size.value,
    })
    rows.value = Array.isArray(data.content) ? data.content : []
    total.value = Number(data.totalElements) || 0
  } catch {
    error.value = t('audit.loadFailed')
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

/* ---------------- 导出 CSV ---------------- */
const exporting = ref(false)

async function handleExport() {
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

function handleSearch() {
  page.value = 0
  loadAudit()
}

function handleReset() {
  filters.client = ''
  filters.server = ''
  filters.status = null
  filters.traceId = ''
  page.value = 0
  loadAudit()
}

function handlePageChange(value) {
  page.value = value - 1
  loadAudit()
}

function handleSizeChange(value) {
  size.value = value
  page.value = 0
  loadAudit()
}

function statusType(status) {
  const code = Number(status)
  if (!Number.isFinite(code)) return 'info'
  if (code >= 500) return 'danger'
  if (code >= 400) return 'warning'
  return 'success'
}

function methodType(method) {
  switch ((method || '').toUpperCase()) {
    case 'GET':
      return 'success'
    case 'POST':
      return 'primary'
    case 'PUT':
    case 'PATCH':
      return 'warning'
    case 'DELETE':
      return 'danger'
    default:
      return 'info'
  }
}

function detailText(row) {
  return formatDetail(row.DETAIL) || t('audit.detailEmpty')
}

onMounted(() => {
  applyQuery()
  loadServers()
  loadAudit()
})
</script>

<template>
  <div class="page-container">
    <div class="search-bar">
      <el-input
        v-model="filters.client"
        :placeholder="t('audit.filterClient')"
        :aria-label="t('audit.filterClient')"
        clearable
        @keyup.enter="handleSearch"
      />
      <el-select
        v-model="filters.server"
        :placeholder="t('audit.filterServer')"
        :aria-label="t('audit.filterServer')"
        clearable
        filterable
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
      <el-button type="primary" :icon="Search" @click="handleSearch">
        {{ t('common.search') }}
      </el-button>
      <el-button :icon="RefreshLeft" @click="handleReset">
        {{ t('common.reset') }}
      </el-button>
      <div class="toolbar" style="margin-left: auto">
        <el-button plain :icon="Download" :loading="exporting" @click="handleExport">
          {{ t('audit.exportCsv') }}
        </el-button>
        <el-button plain :icon="Refresh" :loading="loading" @click="loadAudit">
          {{ t('common.refresh') }}
        </el-button>
      </div>
    </div>

    <el-alert
      v-if="error"
      :title="error"
      type="error"
      show-icon
      :closable="false"
      class="mb16"
    />

    <el-card shadow="never">
      <el-table v-loading="loading" :data="rows" row-key="ID" stripe border>
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="audit-detail">
              <div class="audit-detail__label">{{ t('audit.columns.detail') }}</div>
              <pre class="audit-detail__content">{{ detailText(row) }}</pre>
            </div>
          </template>
        </el-table-column>

        <el-table-column
          prop="ID"
          :label="t('audit.columns.id')"
          min-width="140"
          show-overflow-tooltip
        />

        <el-table-column :label="t('audit.columns.eventTime')" min-width="170">
          <template #default="{ row }">
            {{ formatDateTime(row.EVENT_TIME, locale) }}
          </template>
        </el-table-column>

        <el-table-column :label="t('audit.columns.eventType')" min-width="130">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ row.EVENT_TYPE || '-' }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column
          prop="CLIENT_ID"
          :label="t('audit.columns.clientId')"
          min-width="120"
          show-overflow-tooltip
        />

        <el-table-column
          prop="SERVER_ID"
          :label="t('audit.columns.serverId')"
          min-width="120"
          show-overflow-tooltip
        />

        <el-table-column :label="t('audit.columns.method')" width="100">
          <template #default="{ row }">
            <el-tag :type="methodType(row.METHOD)" size="small">
              {{ row.METHOD || '-' }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column
          prop="URI"
          :label="t('audit.columns.uri')"
          min-width="200"
          show-overflow-tooltip
        />

        <el-table-column :label="t('audit.columns.status')" width="100" align="right">
          <template #default="{ row }">
            <el-tag :type="statusType(row.STATUS)" size="small">
              {{ row.STATUS ?? '-' }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column
          prop="TRACE_ID"
          :label="t('audit.columns.traceId')"
          min-width="160"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <span class="mono">{{ row.TRACE_ID || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column :label="t('audit.columns.duration')" width="110" align="right">
          <template #default="{ row }">
            <span v-if="row.DURATION_MS !== null && row.DURATION_MS !== undefined">
              {{ t('audit.durationValue', { value: row.DURATION_MS }) }}
            </span>
            <span v-else>-</span>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty v-if="!loading && !error" :image-size="64" :description="t('audit.empty')" />
        </template>
      </el-table>

      <div v-if="total > 0" class="audit-pagination">
        <el-pagination
          background
          layout="total, sizes, prev, pager, next, jumper"
          :current-page="page + 1"
          :page-size="size"
          :page-sizes="[10, 20, 50, 100]"
          :total="total"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.status-filter {
  width: 150px;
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

.audit-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}
</style>
