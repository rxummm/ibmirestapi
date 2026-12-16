<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Refresh } from '@element-plus/icons-vue'
import {
  fetchMessageQueues,
  fetchMessages,
  type MessageQueueRow,
  type MessageRow,
} from '../../../api/ops'
import { isCanceled } from '../../../utils/request'
import { severityType } from '../../../utils/ops'
import { SEVERITY_OPTIONS } from '../../../constants/ops'
import { useOpsServer } from '../../../composables/useOpsServer'
import { useTablePage } from '../../../composables/useTablePage'
import ServerSelect from '../../../components/ServerSelect.vue'
import QueryBar from '../../../components/QueryBar.vue'
import DataTable from '../../../components/DataTable.vue'
import RxSkeleton from '../../../components/RxSkeleton.vue'
import EmptyState from '../../../components/EmptyState.vue'
import ErrorState from '../../../components/ErrorState.vue'
import TimeText from '../../../components/TimeText.vue'
import TableActions from '../../../components/TableActions.vue'
import type { TableActionItem, TableColumn } from '../../../types/ui'

defineOptions({ name: 'ops-messages' })

const { t } = useI18n()
const {
  serverId,
  servers,
  loading: serversLoading,
  error: serversError,
  loadServers,
} = useOpsServer()
const {
  page,
  size,
  total,
  loading: messagesLoading,
  handlePageChange,
  handleSizeChange,
  resetPage,
} = useTablePage()

/* ---------------- 消息队列 ---------------- */
const queues = ref<MessageQueueRow[]>([])
const queuesLoading = ref(false)
const queuesLoaded = ref(false)
const queuesError = ref('')

/* ---------------- 消息 ---------------- */
const messages = ref<MessageRow[]>([])
const messagesLoaded = ref(false)
const messagesError = ref('')
const filters = ref({ queue: '', severity: null as number | null })

const hasFilters = computed<boolean>(() => Boolean(filters.value.queue || filters.value.severity))

let queuesController: AbortController | null = null
let messagesController: AbortController | null = null

async function loadQueues(): Promise<void> {
  if (!serverId.value) return

  queuesController?.abort()
  const current = new AbortController()
  queuesController = current

  queuesLoading.value = true
  queuesError.value = ''
  try {
    const data = await fetchMessageQueues(serverId.value, { signal: current.signal })
    if (current.signal.aborted) return
    queues.value = data
  } catch (err) {
    if (isCanceled(err) || current.signal.aborted) return
    queues.value = []
    queuesError.value = t('ops.messages.queuesLoadFailed')
  } finally {
    if (queuesController === current) {
      queuesController = null
      queuesLoading.value = false
      queuesLoaded.value = true
    }
  }
}

async function loadMessages(): Promise<void> {
  if (!serverId.value) return

  messagesController?.abort()
  const current = new AbortController()
  messagesController = current

  messagesLoading.value = true
  messagesError.value = ''
  try {
    const data = await fetchMessages(
      serverId.value,
      {
        queue: filters.value.queue,
        severity: filters.value.severity,
        page: page.value,
        size: size.value,
      },
      { signal: current.signal },
    )
    if (current.signal.aborted) return
    messages.value = data.content
    total.value = data.totalElements
  } catch (err) {
    if (isCanceled(err) || current.signal.aborted) return
    messages.value = []
    total.value = 0
    messagesError.value = t('ops.messages.messagesLoadFailed')
  } finally {
    if (messagesController === current) {
      messagesController = null
      messagesLoading.value = false
      messagesLoaded.value = true
    }
  }
}

function loadAll(): void {
  loadQueues()
  loadMessages()
}

watch(serverId, () => {
  filters.value = { queue: '', severity: null }
  queues.value = []
  messages.value = []
  resetPage()
  queuesLoaded.value = false
  messagesLoaded.value = false
  queuesError.value = ''
  messagesError.value = ''
  if (serverId.value) loadAll()
})

onBeforeUnmount(() => {
  queuesController?.abort()
  messagesController?.abort()
})

/* ---------------- 筛选 / 分页 ---------------- */
function handleSearch(): void {
  resetPage()
  loadMessages()
}

function handleReset(): void {
  filters.value = { queue: '', severity: null }
  resetPage()
  loadMessages()
}

function handlePage(value: number): void {
  handlePageChange(value)
  loadMessages()
}

function handleSize(value: number): void {
  handleSizeChange(value)
  loadMessages()
}

/* ---------------- 表格列 ---------------- */
const queueColumns: TableColumn[] = [
  { key: 'MESSAGE_QUEUE_NAME', label: 'ops.messages.columns.queue', minWidth: 140 },
  { key: 'MESSAGE_QUEUE_LIBRARY', label: 'ops.messages.columns.library', width: 110 },
  { key: 'MESSAGE_QUEUE_TYPE', label: 'ops.messages.columns.queueType', width: 110 },
  { key: 'MESSAGE_COUNT', label: 'ops.messages.columns.messageCount', width: 110, align: 'right' },
  { key: 'actions', label: 'ops.common.actions', width: 130, fixed: 'right' },
]

const messageColumns: TableColumn[] = [
  { key: 'MESSAGE_QUEUE_NAME', label: 'ops.messages.columns.queue', width: 130 },
  { key: 'MESSAGE_QUEUE_LIBRARY', label: 'ops.messages.columns.library', width: 100 },
  { key: 'MESSAGE_ID', label: 'ops.messages.columns.messageId', width: 110 },
  { key: 'MESSAGE_TYPE', label: 'ops.messages.columns.messageType', width: 110 },
  { key: 'SEVERITY', label: 'ops.messages.columns.severity', width: 90, align: 'right' },
  {
    key: 'MESSAGE_TEXT',
    label: 'ops.messages.columns.messageText',
    minWidth: 240,
    showOverflowTooltip: true,
  },
  { key: 'FROM_USER', label: 'ops.messages.columns.fromUser', width: 110 },
  { key: 'MESSAGE_TIMESTAMP', label: 'ops.messages.columns.timestamp', width: 170 },
]

function queueActions(row: Record<string, unknown>): TableActionItem[] {
  const queue = String(row.MESSAGE_QUEUE_NAME ?? '')
  return [
    {
      key: 'view',
      labelKey: 'ops.messages.viewMessages',
      disabled: !queue,
      handler: () => {
        filters.value.queue = queue
        resetPage()
        loadMessages()
      },
    },
  ]
}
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
      <ErrorState v-if="queuesError" :title="queuesError" class="mb-3" @retry="loadQueues" />

      <RxSkeleton :loading="queuesLoading && !queuesLoaded" :rows="4">
        <DataTable
          :title="t('ops.messages.queuesTitle')"
          storage-key="ops-message-queues"
          :show-density="false"
          :data="queues"
          :loading="queuesLoading && queuesLoaded"
          :columns="queueColumns"
        >
          <template #cell-actions="{ row }">
            <TableActions :actions="queueActions(row)" />
          </template>
          <template #empty>
            <EmptyState
              v-if="!queuesLoading && !queuesError"
              :description="t('ops.messages.queuesEmpty')"
            />
          </template>
        </DataTable>
      </RxSkeleton>

      <QueryBar
        class="mt-3"
        v-model="filters.queue"
        :placeholder="t('ops.messages.filterQueue')"
        @search="handleSearch"
        @reset="handleReset"
      >
        <el-select
          v-model="filters.severity"
          clearable
          :placeholder="t('ops.messages.filterSeverity')"
          :aria-label="t('ops.messages.filterSeverity')"
          @change="handleSearch"
        >
          <el-option
            v-for="severity in SEVERITY_OPTIONS"
            :key="severity"
            :label="String(severity)"
            :value="severity"
          />
        </el-select>
        <template #right>
          <el-button plain :icon="Refresh" :loading="messagesLoading" @click="loadMessages">
            {{ t('common.refresh') }}
          </el-button>
        </template>
      </QueryBar>

      <ErrorState v-if="messagesError" :title="messagesError" class="mb-3" @retry="loadMessages" />

      <RxSkeleton :loading="messagesLoading && !messagesLoaded" :rows="8">
        <DataTable
          :title="t('ops.messages.messagesTitle')"
          storage-key="ops-messages"
          :show-density="false"
          :data="messages"
          :loading="messagesLoading && messagesLoaded"
          :columns="messageColumns"
          :total="total"
          :page="page"
          :size="size"
          @update:page="handlePage"
          @update:size="handleSize"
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
            <EmptyState
              v-if="!messagesLoading && !messagesError"
              :description="
                hasFilters
                  ? t('ops.messages.messagesEmptyFiltered')
                  : t('ops.messages.messagesEmpty')
              "
            >
              <el-button v-if="hasFilters" @click="handleReset">
                {{ t('common.reset') }}
              </el-button>
            </EmptyState>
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
