<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Refresh } from '@element-plus/icons-vue'
import { fetchUsers, type UserRow } from '../../../api/ops'
import { isCanceled } from '../../../utils/request'
import { matchesKeyword } from '../../../utils/ops'
import { USER_STATUS_MAP } from '../../../constants/ops'
import { useOpsServer } from '../../../composables/useOpsServer'
import ServerSelect from '../../../components/ServerSelect.vue'
import QueryBar from '../../../components/QueryBar.vue'
import DataTable from '../../../components/DataTable.vue'
import RxSkeleton from '../../../components/RxSkeleton.vue'
import EmptyState from '../../../components/EmptyState.vue'
import ErrorState from '../../../components/ErrorState.vue'
import StatusTag from '../../../components/StatusTag.vue'
import TimeText from '../../../components/TimeText.vue'
import type { TableColumn } from '../../../types/ui'

defineOptions({ name: 'ops-users' })

const { t } = useI18n()
const {
  serverId,
  servers,
  loading: serversLoading,
  error: serversError,
  loadServers,
} = useOpsServer()

const rows = ref<UserRow[]>([])
const loading = ref(false)
const loaded = ref(false)
const error = ref('')
const keyword = ref('')

/** 用户列表一次性返回，关键字筛选在前端完成。 */
const filteredRows = computed<UserRow[]>(() =>
  rows.value.filter((row) =>
    matchesKeyword(row, keyword.value, [
      'AUTHORIZATION_NAME',
      'TEXT_DESCRIPTION',
      'USER_CLASS_NAME',
      'GROUP_PROFILE_NAME',
    ]),
  ),
)

const hasKeyword = computed<boolean>(() => Boolean(keyword.value.trim()))

let controller: AbortController | null = null

async function loadUsers(): Promise<void> {
  if (!serverId.value) return

  controller?.abort()
  const current = new AbortController()
  controller = current

  loading.value = true
  error.value = ''
  try {
    const data = await fetchUsers(serverId.value, { signal: current.signal })
    if (current.signal.aborted) return
    rows.value = data
  } catch (err) {
    if (isCanceled(err) || current.signal.aborted) return
    rows.value = []
    error.value = t('ops.users.loadFailed')
  } finally {
    if (controller === current) {
      controller = null
      loading.value = false
      loaded.value = true
    }
  }
}

watch(serverId, () => {
  rows.value = []
  keyword.value = ''
  loaded.value = false
  error.value = ''
  if (serverId.value) loadUsers()
})

onBeforeUnmount(() => controller?.abort())

function handleSearch(): void {
  keyword.value = keyword.value.trim()
}

function handleReset(): void {
  keyword.value = ''
}

const columns: TableColumn[] = [
  { key: 'AUTHORIZATION_NAME', label: 'ops.users.columns.authorizationName', width: 130 },
  { key: 'STATUS', label: 'ops.users.columns.status', width: 110 },
  { key: 'USER_CLASS_NAME', label: 'ops.users.columns.userClass', width: 120 },
  {
    key: 'TEXT_DESCRIPTION',
    label: 'ops.users.columns.textDescription',
    minWidth: 200,
    showOverflowTooltip: true,
  },
  { key: 'PREVIOUS_SIGNON', label: 'ops.users.columns.previousSignon', width: 180 },
  {
    key: 'SPECIAL_AUTHORITIES',
    label: 'ops.users.columns.specialAuthorities',
    width: 140,
    showOverflowTooltip: true,
  },
  {
    key: 'GROUP_PROFILE_NAME',
    label: 'ops.users.columns.groupProfile',
    width: 140,
  },
  {
    key: 'DAYS_UNTIL_PASSWORD_EXPIRES',
    label: 'ops.users.columns.daysUntilPasswordExpires',
    width: 140,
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
      <QueryBar
        v-model="keyword"
        :placeholder="t('ops.users.searchPlaceholder')"
        @search="handleSearch"
        @reset="handleReset"
      >
        <template #right>
          <el-button plain :icon="Refresh" :loading="loading" @click="loadUsers">
            {{ t('common.refresh') }}
          </el-button>
        </template>
      </QueryBar>

      <ErrorState v-if="error" :title="error" class="mb-3" @retry="loadUsers" />

      <RxSkeleton :loading="loading && !loaded" :rows="8">
        <DataTable
          storage-key="ops-users"
          :show-density="false"
          :data="filteredRows"
          :loading="loading && loaded"
          :columns="columns"
        >
          <template #cell-STATUS="{ row }">
            <StatusTag :value="row.STATUS" :map="USER_STATUS_MAP" />
          </template>
          <template #cell-PREVIOUS_SIGNON="{ row }">
            <TimeText :value="row.PREVIOUS_SIGNON" />
          </template>
          <template #empty>
            <EmptyState
              v-if="!loading && !error"
              :description="hasKeyword ? t('ops.users.emptyFiltered') : t('ops.users.empty')"
            >
              <el-button v-if="hasKeyword" @click="handleReset">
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
</style>
