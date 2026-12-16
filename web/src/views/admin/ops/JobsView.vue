<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Refresh } from '@element-plus/icons-vue'
import {
  fetchJob,
  fetchJobLog,
  fetchJobs,
  type JobDetailRow,
  type JobKey,
  type JobLogRow,
  type JobRow,
} from '../../../api/ops'
import { isCanceled } from '../../../utils/request'
import { formatNumber } from '../../../utils/format'
import { severityType } from '../../../utils/ops'
import { JOB_STATUS_MAP, JOB_STATUS_OPTIONS } from '../../../constants/ops'
import { useOpsServer } from '../../../composables/useOpsServer'
import { useTablePage } from '../../../composables/useTablePage'
import ServerSelect from '../../../components/ServerSelect.vue'
import QueryBar from '../../../components/QueryBar.vue'
import DataTable from '../../../components/DataTable.vue'
import RxSkeleton from '../../../components/RxSkeleton.vue'
import EmptyState from '../../../components/EmptyState.vue'
import ErrorState from '../../../components/ErrorState.vue'
import StatusTag from '../../../components/StatusTag.vue'
import TimeText from '../../../components/TimeText.vue'
import TableActions from '../../../components/TableActions.vue'
import type { TableActionItem, TableColumn } from '../../../types/ui'

defineOptions({ name: 'ops-jobs' })

const { t } = useI18n()
const {
  serverId,
  servers,
  loading: serversLoading,
  error: serversError,
  loadServers,
} = useOpsServer()
const { page, size, total, loading, handlePageChange, handleSizeChange, resetPage } = useTablePage()

const filters = ref({ jobUser: '', status: '' })
const rows = ref<JobRow[]>([])
/** 首次加载完成（成功或失败）后为 true：首屏骨架屏，之后用表格 loading。 */
const loaded = ref(false)
const error = ref('')

const hasFilters = computed<boolean>(() =>
  Boolean(filters.value.jobUser.trim() || filters.value.status),
)

let controller: AbortController | null = null

async function loadJobs(): Promise<void> {
  if (!serverId.value) return

  controller?.abort()
  const current = new AbortController()
  controller = current

  loading.value = true
  error.value = ''
  try {
    const data = await fetchJobs(
      serverId.value,
      {
        jobUser: filters.value.jobUser,
        status: filters.value.status,
        page: page.value,
        size: size.value,
      },
      { signal: current.signal },
    )
    if (current.signal.aborted) return
    rows.value = data.content
    total.value = data.totalElements
  } catch (err) {
    if (isCanceled(err) || current.signal.aborted) return
    rows.value = []
    total.value = 0
    error.value = t('ops.jobs.loadFailed')
  } finally {
    if (controller === current) {
      controller = null
      loading.value = false
      loaded.value = true
    }
  }
}

watch(serverId, () => {
  filters.value = { jobUser: '', status: '' }
  resetPage()
  rows.value = []
  total.value = 0
  loaded.value = false
  error.value = ''
  if (serverId.value) loadJobs()
})

onBeforeUnmount(() => controller?.abort())

function handleSearch(): void {
  resetPage()
  loadJobs()
}

function handleReset(): void {
  filters.value = { jobUser: '', status: '' }
  resetPage()
  loadJobs()
}

function handlePage(value: number): void {
  handlePageChange(value)
  loadJobs()
}

function handleSize(value: number): void {
  handleSizeChange(value)
  loadJobs()
}

const columns: TableColumn[] = [
  { key: 'JOB_NUMBER', label: 'ops.jobs.columns.jobNumber', width: 110 },
  { key: 'USER_NAME', label: 'ops.jobs.columns.jobUser', width: 120 },
  { key: 'JOB_NAME', label: 'ops.jobs.columns.jobName', minWidth: 150, showOverflowTooltip: true },
  { key: 'JOB_TYPE', label: 'ops.jobs.columns.jobType', width: 100 },
  { key: 'JOB_STATUS', label: 'ops.jobs.columns.status', width: 110 },
  { key: 'SUBSYSTEM', label: 'ops.jobs.columns.subsystem', width: 110 },
  { key: 'CPU_TIME', label: 'ops.jobs.columns.cpuTime', width: 110, align: 'right' },
  { key: 'ELAPSED_TIME', label: 'ops.jobs.columns.elapsedTime', width: 120, align: 'right' },
  { key: 'actions', label: 'ops.common.actions', width: 170, fixed: 'right' },
]

/** 后端按 jobNumber/jobUser/jobName 定位作业；缺字段时禁用行操作。 */
function jobKeyOf(row: Record<string, unknown>): JobKey | null {
  const jobNumber = String(row.JOB_NUMBER ?? '')
  const jobUser = String(row.USER_NAME ?? '')
  const jobName = String(row.JOB_NAME ?? '')
  return jobNumber && jobUser && jobName ? { jobNumber, jobUser, jobName } : null
}

function rowActions(row: Record<string, unknown>): TableActionItem[] {
  const job = jobKeyOf(row)
  return [
    {
      key: 'detail',
      labelKey: 'ops.jobs.actions.detail',
      disabled: !job,
      handler: () => job && openDetail(job),
    },
    {
      key: 'log',
      labelKey: 'ops.jobs.actions.log',
      disabled: !job,
      handler: () => job && openLog(job),
    },
  ]
}

/* ---------------- 作业详情抽屉 ---------------- */
const detailVisible = ref(false)
const detail = ref<JobDetailRow | null>(null)
const detailJob = ref<JobKey | null>(null)
const detailLoading = ref(false)
const detailError = ref('')
let detailRequest = 0

async function openDetail(job: JobKey): Promise<void> {
  const requestId = ++detailRequest
  detailJob.value = job
  detail.value = null
  detailError.value = ''
  detailVisible.value = true
  detailLoading.value = true
  try {
    const data = await fetchJob(serverId.value, job)
    if (requestId !== detailRequest) return
    detail.value = data
  } catch (err) {
    if (requestId !== detailRequest || isCanceled(err)) return
    detailError.value = t('ops.jobs.detailLoadFailed')
  } finally {
    if (requestId === detailRequest) detailLoading.value = false
  }
}

function retryDetail(): void {
  if (detailJob.value) openDetail(detailJob.value)
}

/* ---------------- 作业日志抽屉（分页） ---------------- */
const logVisible = ref(false)
const logRows = ref<JobLogRow[]>([])
const logPage = ref(0)
const logSize = ref(50)
const logTotal = ref(0)
const logLoading = ref(false)
const logError = ref('')
let logJob: JobKey | null = null
let logController: AbortController | null = null

const logColumns: TableColumn[] = [
  { key: 'SEQUENCE', label: 'ops.jobs.log.columns.sequence', width: 90, align: 'right' },
  { key: 'MESSAGE_ID', label: 'ops.jobs.log.columns.messageId', width: 110 },
  { key: 'MESSAGE_TYPE', label: 'ops.jobs.log.columns.messageType', width: 110 },
  { key: 'SEVERITY', label: 'ops.jobs.log.columns.severity', width: 90, align: 'right' },
  {
    key: 'MESSAGE_TEXT',
    label: 'ops.jobs.log.columns.messageText',
    minWidth: 260,
    showOverflowTooltip: true,
  },
  { key: 'MESSAGE_TIMESTAMP', label: 'ops.jobs.log.columns.timestamp', width: 170 },
]

async function loadLog(): Promise<void> {
  if (!serverId.value || !logJob) return

  logController?.abort()
  const current = new AbortController()
  logController = current

  logLoading.value = true
  logError.value = ''
  try {
    const data = await fetchJobLog(
      serverId.value,
      logJob,
      { page: logPage.value, size: logSize.value },
      { signal: current.signal },
    )
    if (current.signal.aborted) return
    logRows.value = data.content
    logTotal.value = data.totalElements
  } catch (err) {
    if (isCanceled(err) || current.signal.aborted) return
    logRows.value = []
    logTotal.value = 0
    logError.value = t('ops.jobs.log.loadFailed')
  } finally {
    if (logController === current) {
      logController = null
      logLoading.value = false
    }
  }
}

function openLog(job: JobKey): void {
  logJob = job
  logRows.value = []
  logTotal.value = 0
  logPage.value = 0
  logError.value = ''
  logVisible.value = true
  loadLog()
}

function handleLogPage(value: number): void {
  logPage.value = value
  loadLog()
}

function handleLogSize(value: number): void {
  logSize.value = value
  logPage.value = 0
  loadLog()
}

onBeforeUnmount(() => logController?.abort())
</script>

<template>
  <div class="page-container">
    <div class="search-bar ops-server-bar">
      <ServerSelect
        v-model="serverId"
        :options="servers"
        :loading="serversLoading"
        :placeholder="t('ops.server.select')"
      />
      <el-button plain :icon="Refresh" :loading="serversLoading" @click="loadServers">
        {{ t('common.refresh') }}
      </el-button>
    </div>

    <ErrorState v-if="serversError" :title="serversError" class="mb-3" @retry="loadServers" />

    <EmptyState v-if="!serverId" :description="t('ops.server.required')" />

    <template v-else>
      <QueryBar
        v-model="filters.jobUser"
        :placeholder="t('ops.jobs.filterUser')"
        @search="handleSearch"
        @reset="handleReset"
      >
        <el-select
          v-model="filters.status"
          clearable
          :placeholder="t('ops.jobs.filterStatus')"
          :aria-label="t('ops.jobs.filterStatus')"
          @change="handleSearch"
        >
          <el-option
            v-for="status in JOB_STATUS_OPTIONS"
            :key="status"
            :label="status"
            :value="status"
          />
        </el-select>
        <template #right>
          <el-button plain :icon="Refresh" :loading="loading" @click="loadJobs">
            {{ t('common.refresh') }}
          </el-button>
        </template>
      </QueryBar>

      <ErrorState v-if="error" :title="error" class="mb-3" @retry="loadJobs" />

      <RxSkeleton :loading="loading && !loaded" :rows="8">
        <DataTable
          storage-key="ops-jobs"
          :show-density="false"
          :data="rows"
          :loading="loading && loaded"
          :columns="columns"
          :total="total"
          :page="page"
          :size="size"
          @update:page="handlePage"
          @update:size="handleSize"
        >
          <template #cell-JOB_STATUS="{ row }">
            <StatusTag :value="row.JOB_STATUS" :map="JOB_STATUS_MAP" />
          </template>
          <template #cell-CPU_TIME="{ row }">
            {{ formatNumber(row.CPU_TIME) }}
          </template>
          <template #cell-ELAPSED_TIME="{ row }">
            {{ formatNumber(row.ELAPSED_TIME) }}
          </template>
          <template #cell-actions="{ row }">
            <TableActions :actions="rowActions(row)" />
          </template>
          <template #empty>
            <EmptyState
              v-if="!loading && !error"
              :description="hasFilters ? t('ops.jobs.emptyFiltered') : t('ops.jobs.empty')"
            >
              <el-button v-if="hasFilters" @click="handleReset">
                {{ t('common.reset') }}
              </el-button>
            </EmptyState>
          </template>
        </DataTable>
      </RxSkeleton>
    </template>

    <el-drawer v-model="detailVisible" :title="t('ops.jobs.detailTitle')" size="520px">
      <ErrorState v-if="detailError" :title="detailError" class="mb-3" @retry="retryDetail" />
      <el-skeleton v-else-if="detailLoading" :rows="6" animated />
      <el-descriptions v-else-if="detail" :column="1" border size="small">
        <el-descriptions-item :label="t('ops.jobs.columns.jobNumber')">
          {{ detail.JOB_NUMBER || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.jobUser')">
          {{ detail.USER_NAME || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.jobName')">
          {{ detail.JOB_NAME || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.jobType')">
          {{ detail.JOB_TYPE || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.status')">
          <StatusTag :value="detail.JOB_STATUS" :map="JOB_STATUS_MAP" />
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.subsystem')">
          {{ detail.SUBSYSTEM || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.currentUser')">
          {{ detail.CURRENT_USER || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.functionType')">
          {{ detail.FUNCTION_TYPE || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.functionUsage')">
          {{ detail.FUNCTION_USAGE || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.outputQueue')">
          {{ detail.OUTPUT_QUEUE_LIBRARY_NAME || '-' }}/{{ detail.OUTPUT_QUEUE_NAME || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.threadCount')">
          {{ detail.THREAD_COUNT ?? '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.memoryPool')">
          {{ detail.MEMORY_POOL ?? '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.cpuTime')">
          {{ formatNumber(detail.CPU_TIME) }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.elapsedTime')">
          {{ formatNumber(detail.ELAPSED_TIME) }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('ops.jobs.columns.entryTimestamp')">
          <TimeText :value="detail.ENTRY_TIMESTAMP" />
        </el-descriptions-item>
      </el-descriptions>
    </el-drawer>

    <el-drawer v-model="logVisible" :title="t('ops.jobs.log.title')" size="760px">
      <ErrorState v-if="logError" :title="logError" class="mb-3" @retry="loadLog" />
      <DataTable
        :data="logRows"
        :loading="logLoading"
        :columns="logColumns"
        :total="logTotal"
        :page="logPage"
        :size="logSize"
        :show-density="false"
        @update:page="handleLogPage"
        @update:size="handleLogSize"
      >
        <template #cell-SEVERITY="{ row }">
          <el-tag :type="severityType(row.SEVERITY)" size="small" effect="plain">
            {{ row.SEVERITY ?? '-' }}
          </el-tag>
        </template>
        <template #cell-MESSAGE_TIMESTAMP="{ row }">
          <TimeText :value="row.MESSAGE_TIMESTAMP" />
        </template>
        <template #empty>
          <EmptyState v-if="!logLoading && !logError" :description="t('ops.jobs.log.empty')" />
        </template>
      </DataTable>
    </el-drawer>
  </div>
</template>

<style scoped>
.ops-server-bar {
  align-items: center;
}

.ops-server-bar :deep(.el-select) {
  width: 280px;
}
</style>
