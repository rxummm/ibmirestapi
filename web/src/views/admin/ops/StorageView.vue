<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Refresh } from '@element-plus/icons-vue'
import { fetchAspInfo, fetchTempStorage, type AspRow, type TempStorageRow } from '../../../api/ops'
import { isCanceled } from '../../../utils/request'
import { formatNumber } from '../../../utils/format'
import { flagValue } from '../../../utils/ops'
import { useOpsServer } from '../../../composables/useOpsServer'
import ServerSelect from '../../../components/ServerSelect.vue'
import DataTable from '../../../components/DataTable.vue'
import RxSkeleton from '../../../components/RxSkeleton.vue'
import EmptyState from '../../../components/EmptyState.vue'
import ErrorState from '../../../components/ErrorState.vue'
import type { TableColumn } from '../../../types/ui'

defineOptions({ name: 'ops-storage' })

const { t } = useI18n()
const {
  serverId,
  servers,
  loading: serversLoading,
  error: serversError,
  loadServers,
} = useOpsServer()

/* ---------------- ASP ---------------- */
const aspRows = ref<AspRow[]>([])
const aspLoading = ref(false)
const aspLoaded = ref(false)
const aspError = ref('')

/* ---------------- 临时存储 ---------------- */
const tempRows = ref<TempStorageRow[]>([])
const tempLoading = ref(false)
const tempLoaded = ref(false)
const tempError = ref('')

let aspController: AbortController | null = null
let tempController: AbortController | null = null

async function loadAsp(): Promise<void> {
  if (!serverId.value) return

  aspController?.abort()
  const current = new AbortController()
  aspController = current

  aspLoading.value = true
  aspError.value = ''
  try {
    const data = await fetchAspInfo(serverId.value, { signal: current.signal })
    if (current.signal.aborted) return
    aspRows.value = data
  } catch (err) {
    if (isCanceled(err) || current.signal.aborted) return
    aspRows.value = []
    aspError.value = t('ops.storage.aspLoadFailed')
  } finally {
    if (aspController === current) {
      aspController = null
      aspLoading.value = false
      aspLoaded.value = true
    }
  }
}

async function loadTemp(): Promise<void> {
  if (!serverId.value) return

  tempController?.abort()
  const current = new AbortController()
  tempController = current

  tempLoading.value = true
  tempError.value = ''
  try {
    const data = await fetchTempStorage(serverId.value, { signal: current.signal })
    if (current.signal.aborted) return
    tempRows.value = data
  } catch (err) {
    if (isCanceled(err) || current.signal.aborted) return
    tempRows.value = []
    tempError.value = t('ops.storage.tempLoadFailed')
  } finally {
    if (tempController === current) {
      tempController = null
      tempLoading.value = false
      tempLoaded.value = true
    }
  }
}

watch(serverId, () => {
  aspRows.value = []
  tempRows.value = []
  aspLoaded.value = false
  tempLoaded.value = false
  aspError.value = ''
  tempError.value = ''
  if (serverId.value) {
    loadAsp()
    loadTemp()
  }
})

onBeforeUnmount(() => {
  aspController?.abort()
  tempController?.abort()
})

const aspColumns: TableColumn[] = [
  { key: 'ASP_NUMBER', label: 'ops.storage.columns.aspNumber', width: 100, align: 'right' },
  { key: 'ASP_NAME', label: 'ops.storage.columns.aspName', minWidth: 140 },
  { key: 'ASP_STATE', label: 'ops.storage.columns.aspState', width: 120 },
  { key: 'TOTAL_CAPACITY', label: 'ops.storage.columns.totalCapacity', width: 130, align: 'right' },
  { key: 'TOTAL_USED', label: 'ops.storage.columns.totalUsed', width: 130, align: 'right' },
  { key: 'DISK_UNITS', label: 'ops.storage.columns.diskUnits', width: 110, align: 'right' },
  { key: 'MIRRORED', label: 'ops.storage.columns.mirrored', width: 90 },
]

const tempColumns: TableColumn[] = [
  { key: 'JOB_NAME', label: 'ops.storage.columns.jobName', minWidth: 140 },
  { key: 'JOB_USER', label: 'ops.storage.columns.jobUser', width: 120 },
  { key: 'JOB_NUMBER', label: 'ops.storage.columns.jobNumber', width: 110 },
  {
    key: 'CURRENT_TEMPORARY_STORAGE',
    label: 'ops.storage.columns.currentTempStorage',
    width: 150,
    align: 'right',
  },
  {
    key: 'PEAK_TEMPORARY_STORAGE',
    label: 'ops.storage.columns.peakTempStorage',
    width: 150,
    align: 'right',
  },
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
      <ErrorState v-if="aspError" :title="aspError" class="mb-3" @retry="loadAsp" />

      <RxSkeleton :loading="aspLoading && !aspLoaded" :rows="5">
        <DataTable
          :title="t('ops.storage.aspTitle')"
          storage-key="ops-storage-asp"
          :show-density="false"
          :data="aspRows"
          :loading="aspLoading && aspLoaded"
          :columns="aspColumns"
        >
          <template #cell-TOTAL_CAPACITY="{ row }">
            {{ formatNumber(row.TOTAL_CAPACITY) }}
          </template>
          <template #cell-TOTAL_USED="{ row }">
            {{ formatNumber(row.TOTAL_USED) }}
          </template>
          <template #cell-DISK_UNITS="{ row }">
            {{ formatNumber(row.DISK_UNITS) }}
          </template>
          <template #cell-MIRRORED="{ row }">
            {{ flagValue(row.MIRRORED) ? t('common.yes') : t('common.no') }}
          </template>
          <template #empty>
            <EmptyState v-if="!aspLoading && !aspError" :description="t('ops.storage.aspEmpty')" />
          </template>
        </DataTable>
      </RxSkeleton>

      <ErrorState v-if="tempError" :title="tempError" class="mb-3 mt-3" @retry="loadTemp" />

      <RxSkeleton :loading="tempLoading && !tempLoaded" :rows="5">
        <DataTable
          class="mt-3"
          :title="t('ops.storage.tempTitle')"
          storage-key="ops-storage-temp"
          :show-density="false"
          :data="tempRows"
          :loading="tempLoading && tempLoaded"
          :columns="tempColumns"
        >
          <template #cell-CURRENT_TEMPORARY_STORAGE="{ row }">
            {{ formatNumber(row.CURRENT_TEMPORARY_STORAGE) }}
          </template>
          <template #cell-PEAK_TEMPORARY_STORAGE="{ row }">
            {{ formatNumber(row.PEAK_TEMPORARY_STORAGE) }}
          </template>
          <template #empty>
            <EmptyState
              v-if="!tempLoading && !tempError"
              :description="t('ops.storage.tempEmpty')"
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
