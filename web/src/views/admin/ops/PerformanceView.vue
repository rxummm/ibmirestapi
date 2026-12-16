<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Refresh } from '@element-plus/icons-vue'
import { fetchPerformance, type PerformanceData } from '../../../api/ops'
import { isCanceled } from '../../../utils/request'
import { formatNumber } from '../../../utils/format'
import { cellText, usagePercent } from '../../../utils/ops'
import { useOpsServer } from '../../../composables/useOpsServer'
import ServerSelect from '../../../components/ServerSelect.vue'
import DataTable from '../../../components/DataTable.vue'
import RxSkeleton from '../../../components/RxSkeleton.vue'
import EmptyState from '../../../components/EmptyState.vue'
import ErrorState from '../../../components/ErrorState.vue'
import type { TableColumn } from '../../../types/ui'

defineOptions({ name: 'ops-performance' })

const { t } = useI18n()
const {
  serverId,
  servers,
  loading: serversLoading,
  error: serversError,
  loadServers,
} = useOpsServer()

const data = ref<PerformanceData | null>(null)
const loading = ref(false)
const loaded = ref(false)
const error = ref('')
let controller: AbortController | null = null

const system = computed(() => data.value?.system ?? {})
const memoryPools = computed(() => data.value?.memoryPools ?? [])

function numberText(value: unknown): string {
  return formatNumber(value) || '-'
}

const cpuPercent = computed<number>(() => usagePercent(system.value.CPU_UTILIZATION_PERCENT, 100))
const cpuStatus = computed<'warning' | 'exception' | undefined>(() => {
  if (cpuPercent.value >= 90) return 'exception'
  if (cpuPercent.value >= 70) return 'warning'
  return undefined
})

const metrics = computed(() => [
  {
    key: 'systemName',
    labelKey: 'ops.performance.systemName',
    value: cellText(system.value.CURRENT_SYSTEM_NAME),
  },
  {
    key: 'osVersion',
    labelKey: 'ops.performance.osVersion',
    value: cellText(system.value.OS_VERSION),
  },
  {
    key: 'configuredCpus',
    labelKey: 'ops.performance.configuredCpus',
    value: numberText(system.value.CONFIGURED_CPUS),
  },
  {
    key: 'totalJobs',
    labelKey: 'ops.performance.totalJobs',
    value: numberText(system.value.TOTAL_JOBS_IN_SYSTEM),
  },
  {
    key: 'activeJobs',
    labelKey: 'ops.performance.activeJobs',
    value: numberText(system.value.ACTIVE_JOBS_IN_SYSTEM),
  },
  {
    key: 'systemAspUsed',
    labelKey: 'ops.performance.systemAspUsed',
    value: numberText(system.value.SYSTEM_ASP_USED),
  },
])

const hasData = computed<boolean>(
  () => Object.keys(system.value).length > 0 || memoryPools.value.length > 0,
)

const poolColumns: TableColumn[] = [
  { key: 'POOL_ID', label: 'ops.performance.columns.poolId', width: 90, align: 'right' },
  { key: 'POOL_NAME', label: 'ops.performance.columns.poolName', minWidth: 140 },
  { key: 'CURRENT_SIZE', label: 'ops.performance.columns.currentSize', width: 130, align: 'right' },
  { key: 'DEFINED_SIZE', label: 'ops.performance.columns.definedSize', width: 130, align: 'right' },
  {
    key: 'RESERVED_SIZE',
    label: 'ops.performance.columns.reservedSize',
    width: 130,
    align: 'right',
  },
  {
    key: 'CURRENT_THREADS',
    label: 'ops.performance.columns.currentThreads',
    width: 120,
    align: 'right',
  },
  {
    key: 'MAXIMUM_ACTIVE_THREADS',
    label: 'ops.performance.columns.maxActiveThreads',
    width: 140,
    align: 'right',
  },
]

async function loadPerformance(): Promise<void> {
  if (!serverId.value) return

  controller?.abort()
  const current = new AbortController()
  controller = current

  loading.value = true
  error.value = ''
  try {
    const result = await fetchPerformance(serverId.value, { signal: current.signal })
    if (current.signal.aborted) return
    data.value = result
  } catch (err) {
    if (isCanceled(err) || current.signal.aborted) return
    data.value = null
    error.value = t('ops.performance.loadFailed')
  } finally {
    if (controller === current) {
      controller = null
      loading.value = false
      loaded.value = true
    }
  }
}

watch(serverId, () => {
  data.value = null
  loaded.value = false
  error.value = ''
  if (serverId.value) loadPerformance()
})

onBeforeUnmount(() => controller?.abort())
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
      <ErrorState v-if="error" :title="error" class="mb-3" @retry="loadPerformance" />

      <RxSkeleton :loading="loading && !loaded" :rows="8">
        <EmptyState v-if="!hasData" :description="t('ops.performance.empty')">
          <el-button :icon="Refresh" @click="loadPerformance">{{ t('common.reload') }}</el-button>
        </EmptyState>

        <template v-else>
          <div class="ops-metrics">
            <el-card shadow="never" class="ops-metric">
              <div class="ops-metric__label">{{ t('ops.performance.cpuUtilization') }}</div>
              <el-progress :percentage="cpuPercent" :status="cpuStatus" />
            </el-card>
            <el-card v-for="metric in metrics" :key="metric.key" shadow="never" class="ops-metric">
              <div class="ops-metric__label">{{ t(metric.labelKey) }}</div>
              <div class="ops-metric__value">{{ metric.value }}</div>
            </el-card>
          </div>

          <DataTable
            :title="t('ops.performance.memoryPoolsTitle')"
            storage-key="ops-performance-pools"
            :show-density="false"
            :data="memoryPools"
            :columns="poolColumns"
          >
            <template #empty>
              <EmptyState :description="t('ops.performance.empty')" />
            </template>
          </DataTable>
        </template>
      </RxSkeleton>
    </template>
  </div>
</template>

<style scoped>
.ops-server-bar {
  align-items: center;
}

.ops-server-bar :deep(.el-select) {
  width: 280px;
}

.ops-metrics {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 12px;
  margin-bottom: 12px;
}

.ops-metric__label {
  margin-bottom: 6px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.ops-metric__value {
  color: var(--app-text);
  font-size: var(--app-font-lg);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
</style>
