<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Refresh } from '@element-plus/icons-vue'
import {
  fetchJobQueues,
  fetchSubsystems,
  type JobQueueRow,
  type SubsystemRow,
} from '../../../api/ops'
import { isCanceled } from '../../../utils/request'
import { formatNumber } from '../../../utils/format'
import { WORK_STATUS_MAP } from '../../../constants/ops'
import { useOpsServer } from '../../../composables/useOpsServer'
import ServerSelect from '../../../components/ServerSelect.vue'
import DataTable from '../../../components/DataTable.vue'
import RxSkeleton from '../../../components/RxSkeleton.vue'
import EmptyState from '../../../components/EmptyState.vue'
import ErrorState from '../../../components/ErrorState.vue'
import StatusTag from '../../../components/StatusTag.vue'
import type { TableColumn } from '../../../types/ui'

defineOptions({ name: 'ops-work' })

const { t } = useI18n()
const {
  serverId,
  servers,
  loading: serversLoading,
  error: serversError,
  loadServers,
} = useOpsServer()

/* ---------------- 子系统 ---------------- */
const subsystems = ref<SubsystemRow[]>([])
const subsystemsLoading = ref(false)
const subsystemsLoaded = ref(false)
const subsystemsError = ref('')

/* ---------------- 作业队列 ---------------- */
const jobQueues = ref<JobQueueRow[]>([])
const queuesLoading = ref(false)
const queuesLoaded = ref(false)
const queuesError = ref('')

let subsystemsController: AbortController | null = null
let queuesController: AbortController | null = null

async function loadSubsystems(): Promise<void> {
  if (!serverId.value) return

  subsystemsController?.abort()
  const current = new AbortController()
  subsystemsController = current

  subsystemsLoading.value = true
  subsystemsError.value = ''
  try {
    const data = await fetchSubsystems(serverId.value, { signal: current.signal })
    if (current.signal.aborted) return
    subsystems.value = data
  } catch (err) {
    if (isCanceled(err) || current.signal.aborted) return
    subsystems.value = []
    subsystemsError.value = t('ops.work.subsystemsLoadFailed')
  } finally {
    if (subsystemsController === current) {
      subsystemsController = null
      subsystemsLoading.value = false
      subsystemsLoaded.value = true
    }
  }
}

async function loadJobQueues(): Promise<void> {
  if (!serverId.value) return

  queuesController?.abort()
  const current = new AbortController()
  queuesController = current

  queuesLoading.value = true
  queuesError.value = ''
  try {
    const data = await fetchJobQueues(serverId.value, { signal: current.signal })
    if (current.signal.aborted) return
    jobQueues.value = data
  } catch (err) {
    if (isCanceled(err) || current.signal.aborted) return
    jobQueues.value = []
    queuesError.value = t('ops.work.queuesLoadFailed')
  } finally {
    if (queuesController === current) {
      queuesController = null
      queuesLoading.value = false
      queuesLoaded.value = true
    }
  }
}

watch(serverId, () => {
  subsystems.value = []
  jobQueues.value = []
  subsystemsLoaded.value = false
  queuesLoaded.value = false
  subsystemsError.value = ''
  queuesError.value = ''
  if (serverId.value) {
    loadSubsystems()
    loadJobQueues()
  }
})

onBeforeUnmount(() => {
  subsystemsController?.abort()
  queuesController?.abort()
})

const subsystemColumns: TableColumn[] = [
  { key: 'SUBSYSTEM_NAME', label: 'ops.work.columns.subsystemName', minWidth: 140 },
  { key: 'SUBSYSTEM_LIBRARY_NAME', label: 'ops.work.columns.subsystemLibrary', width: 120 },
  { key: 'SUBSYSTEM_STATUS', label: 'ops.work.columns.subsystemStatus', width: 120 },
  { key: 'ACTIVE_JOBS', label: 'ops.work.columns.activeJobs', width: 110, align: 'right' },
  {
    key: 'MAXIMUM_ACTIVE_JOBS',
    label: 'ops.work.columns.maxActiveJobs',
    width: 140,
    align: 'right',
  },
  { key: 'POOL_ID', label: 'ops.work.columns.poolId', width: 90, align: 'right' },
]

const queueColumns: TableColumn[] = [
  { key: 'JOB_QUEUE_NAME', label: 'ops.work.columns.queueName', minWidth: 140 },
  { key: 'JOB_QUEUE_LIBRARY', label: 'ops.work.columns.queueLibrary', width: 120 },
  { key: 'JOB_QUEUE_STATUS', label: 'ops.work.columns.queueStatus', width: 120 },
  { key: 'NUMBER_OF_JOBS', label: 'ops.work.columns.numberOfJobs', width: 110, align: 'right' },
  {
    key: 'MAXIMUM_ACTIVE_JOBS',
    label: 'ops.work.columns.maxActiveJobs',
    width: 140,
    align: 'right',
  },
  { key: 'SUBSYSTEM_NAME', label: 'ops.work.columns.queueSubsystem', width: 140 },
]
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
      <ErrorState
        v-if="subsystemsError"
        :title="subsystemsError"
        class="mb-3"
        @retry="loadSubsystems"
      />

      <RxSkeleton :loading="subsystemsLoading && !subsystemsLoaded" :rows="5">
        <DataTable
          :title="t('ops.work.subsystemsTitle')"
          storage-key="ops-work-subsystems"
          :show-density="false"
          :data="subsystems"
          :loading="subsystemsLoading && subsystemsLoaded"
          :columns="subsystemColumns"
        >
          <template #cell-SUBSYSTEM_STATUS="{ row }">
            <StatusTag :value="row.SUBSYSTEM_STATUS" :map="WORK_STATUS_MAP" />
          </template>
          <template #cell-ACTIVE_JOBS="{ row }">
            {{ formatNumber(row.ACTIVE_JOBS) }}
          </template>
          <template #cell-MAXIMUM_ACTIVE_JOBS="{ row }">
            {{ formatNumber(row.MAXIMUM_ACTIVE_JOBS) }}
          </template>
          <template #empty>
            <EmptyState
              v-if="!subsystemsLoading && !subsystemsError"
              :description="t('ops.work.subsystemsEmpty')"
            />
          </template>
        </DataTable>
      </RxSkeleton>

      <ErrorState
        v-if="queuesError"
        :title="queuesError"
        class="mb-3 mt-3"
        @retry="loadJobQueues"
      />

      <RxSkeleton :loading="queuesLoading && !queuesLoaded" :rows="5">
        <DataTable
          class="mt-3"
          :title="t('ops.work.queuesTitle')"
          storage-key="ops-work-queues"
          :show-density="false"
          :data="jobQueues"
          :loading="queuesLoading && queuesLoaded"
          :columns="queueColumns"
        >
          <template #cell-JOB_QUEUE_STATUS="{ row }">
            <StatusTag :value="row.JOB_QUEUE_STATUS" :map="WORK_STATUS_MAP" />
          </template>
          <template #cell-NUMBER_OF_JOBS="{ row }">
            {{ formatNumber(row.NUMBER_OF_JOBS) }}
          </template>
          <template #cell-MAXIMUM_ACTIVE_JOBS="{ row }">
            {{ formatNumber(row.MAXIMUM_ACTIVE_JOBS) }}
          </template>
          <template #empty>
            <EmptyState
              v-if="!queuesLoading && !queuesError"
              :description="t('ops.work.queuesEmpty')"
            />
          </template>
        </DataTable>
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

.mt-3 {
  margin-top: 12px;
}
</style>
