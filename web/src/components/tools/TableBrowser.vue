<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Refresh } from '@element-plus/icons-vue'
import {
  fetchLibraries,
  fetchTableData,
  fetchTables,
  fetchToolServers,
} from '../../api/tools'
import { isCanceled } from '../../utils/request'
import { filterRows, normalizeTablePayload } from '../../utils/tools'
import { useToolsPager } from '../../composables/useToolsPager'
import ServerSelect from '../ServerSelect.vue'
import QueryBar from '../QueryBar.vue'
import DataTable from '../DataTable.vue'
import AppPagination from '../AppPagination.vue'
import RxSkeleton from '../RxSkeleton.vue'

/**
 * 数据浏览 / 通用查询共用的表格浏览器：
 * 服务器 → 库 → 表三级选择，分页加载表数据。
 * filterable 为 true 时额外提供“在当前结果中筛选”的快速筛选。
 */
const props = defineProps({
  /** 是否显示对已加载数据的前端快速筛选 */
  filterable: { type: Boolean, default: false },
  /** DataTable 本地偏好（列宽 / 行密度）的命名空间 */
  storageKey: { type: String, default: '' },
})

const { t } = useI18n()

/* ---------------- 服务器 ---------------- */
const servers = ref([])
const serversLoading = ref(false)
const serversError = ref('')
const serverId = ref('')

/* ---------------- 库 / 表 ---------------- */
const libraries = ref([])
const tables = ref([])
const libraryId = ref('')
const tableId = ref('')
const loadingLibraries = ref(false)
const loadingTables = ref(false)
const librariesError = ref('')
const tablesError = ref('')

/* ---------------- 结果 ---------------- */
const result = reactive({ columns: [], rows: [], totalElements: 0 })
const loadingData = ref(false)
const dataError = ref('')
const queried = ref(false)
const keyword = ref('')

const { page, size, reset, setPage, setSize } = useToolsPager()

const hasSelection = computed(() => Boolean(serverId.value && libraryId.value && tableId.value))
const visibleRows = computed(() =>
  props.filterable ? filterRows(result.rows, keyword.value) : result.rows,
)
// 首次加载显示骨架屏；翻页等已有数据时交给 DataTable 自己的 loading。
const skeletonLoading = computed(() => loadingData.value && result.rows.length === 0)

/* ---------------- 请求取消：切换选择时丢弃旧响应 ---------------- */
let serversController = null
let librariesController = null
let tablesController = null
let dataController = null

function abortAll() {
  serversController?.abort()
  librariesController?.abort()
  tablesController?.abort()
  dataController?.abort()
  serversController = null
  librariesController = null
  tablesController = null
  dataController = null
}

onBeforeUnmount(abortAll)

function resetResult() {
  result.columns = []
  result.rows = []
  result.totalElements = 0
  queried.value = false
  dataError.value = ''
}

/* ---------------- 加载 ---------------- */
async function loadServers() {
  serversController?.abort()
  const controller = new AbortController()
  serversController = controller

  serversLoading.value = true
  serversError.value = ''
  try {
    const data = await fetchToolServers({ signal: controller.signal })
    if (controller.signal.aborted) return
    servers.value = Array.isArray(data) ? data : []
  } catch (error) {
    if (isCanceled(error) || controller.signal.aborted) return
    servers.value = []
    serversError.value = t('tools.browser.loadServersFailed')
  } finally {
    if (serversController === controller) {
      serversController = null
      serversLoading.value = false
    }
  }
}

async function loadLibraries(id) {
  librariesController?.abort()
  const controller = new AbortController()
  librariesController = controller

  loadingLibraries.value = true
  librariesError.value = ''
  try {
    const data = await fetchLibraries(id, { signal: controller.signal })
    if (controller.signal.aborted || id !== serverId.value) return
    libraries.value = Array.isArray(data) ? data : []
  } catch (error) {
    if (isCanceled(error) || controller.signal.aborted) return
    libraries.value = []
    librariesError.value = t('tools.browser.loadLibrariesFailed')
  } finally {
    if (librariesController === controller) {
      librariesController = null
      loadingLibraries.value = false
    }
  }
}

async function loadTables(library) {
  const server = serverId.value
  if (!server || !library) {
    tables.value = []
    return
  }

  tablesController?.abort()
  const controller = new AbortController()
  tablesController = controller

  loadingTables.value = true
  tablesError.value = ''
  try {
    const data = await fetchTables(server, library, { signal: controller.signal })
    if (
      controller.signal.aborted ||
      server !== serverId.value ||
      library !== libraryId.value
    ) {
      return
    }
    tables.value = Array.isArray(data) ? data : []
  } catch (error) {
    if (isCanceled(error) || controller.signal.aborted) return
    tables.value = []
    tablesError.value = t('tools.browser.loadTablesFailed')
  } finally {
    if (tablesController === controller) {
      tablesController = null
      loadingTables.value = false
    }
  }
}

async function loadData() {
  if (!hasSelection.value) return

  dataController?.abort()
  const controller = new AbortController()
  dataController = controller

  const server = serverId.value
  const library = libraryId.value
  const table = tableId.value

  loadingData.value = true
  dataError.value = ''
  try {
    const payload = await fetchTableData(
      server,
      library,
      table,
      { page: page.value, size: size.value },
      { signal: controller.signal },
    )
    if (controller.signal.aborted) return
    if (server !== serverId.value || library !== libraryId.value || table !== tableId.value) {
      return
    }

    const normalized = normalizeTablePayload(payload)
    result.columns = normalized.columns
    result.rows = normalized.rows
    result.totalElements = normalized.totalElements
    queried.value = true
  } catch (error) {
    if (isCanceled(error) || controller.signal.aborted) return
    resetResult()
    queried.value = true
    dataError.value = t('tools.browser.loadFailed')
  } finally {
    if (dataController === controller) {
      dataController = null
      loadingData.value = false
    }
  }
}

/* ---------------- 选择变化：清空下游并重置分页 ---------------- */
watch(serverId, async (id) => {
  libraryId.value = ''
  tableId.value = ''
  libraries.value = []
  tables.value = []
  librariesError.value = ''
  tablesError.value = ''
  keyword.value = ''
  reset()
  resetResult()
  if (id) await loadLibraries(id)
})

watch(libraryId, async (id) => {
  tableId.value = ''
  tables.value = []
  tablesError.value = ''
  keyword.value = ''
  reset()
  resetResult()
  if (id) await loadTables(id)
})

watch(tableId, async (id) => {
  keyword.value = ''
  reset()
  resetResult()
  if (id) await loadData()
})

/* ---------------- 分页 / 刷新 / 快速筛选 ---------------- */
function handlePageChange(value) {
  setPage(value)
  loadData()
}

function handleSizeChange(value) {
  setSize(value)
  loadData()
}

function handleRefresh() {
  if (!serverId.value) return loadServers()
  if (!libraryId.value) return loadLibraries(serverId.value)
  if (!tableId.value) return loadTables(libraryId.value)
  return loadData()
}

function handleFilterSearch() {
  keyword.value = keyword.value.trim()
}

function handleFilterReset() {
  keyword.value = ''
}

onMounted(loadServers)
</script>

<template>
  <div class="tools-browser">
    <div class="search-bar tools-selectors">
      <div class="tools-field tools-field--server">
        <ServerSelect
          v-model="serverId"
          :options="servers"
          :loading="serversLoading"
          :placeholder="t('tools.browser.selectServer')"
        />
      </div>

      <div class="tools-field">
        <el-select
          v-model="libraryId"
          filterable
          clearable
          :loading="loadingLibraries"
          :disabled="!serverId"
          :placeholder="t('tools.browser.selectLibrary')"
          :aria-label="t('tools.browser.selectLibrary')"
        >
          <el-option v-for="library in libraries" :key="library" :label="library" :value="library" />
        </el-select>
      </div>

      <div class="tools-field">
        <el-select
          v-model="tableId"
          filterable
          clearable
          :loading="loadingTables"
          :disabled="!libraryId"
          :placeholder="t('tools.browser.selectTable')"
          :aria-label="t('tools.browser.selectTable')"
        >
          <el-option v-for="table in tables" :key="table" :label="table" :value="table" />
        </el-select>
      </div>

      <el-button
        plain
        :icon="Refresh"
        :loading="loadingData || loadingLibraries || loadingTables"
        @click="handleRefresh"
      >
        {{ t('common.refresh') }}
      </el-button>
    </div>

    <QueryBar
      v-if="filterable"
      v-model="keyword"
      :placeholder="t('tools.query.filterPlaceholder')"
      @search="handleFilterSearch"
      @reset="handleFilterReset"
    >
      <template #right>
        <span class="text-muted">
          {{ t('tools.query.matched', { shown: visibleRows.length, total: result.rows.length }) }}
        </span>
      </template>
    </QueryBar>

    <el-alert
      v-if="serversError"
      :title="serversError"
      type="error"
      show-icon
      :closable="false"
      class="mb16"
    />
    <el-alert
      v-if="librariesError"
      :title="librariesError"
      type="error"
      show-icon
      :closable="false"
      class="mb16"
    />
    <el-alert
      v-if="tablesError"
      :title="tablesError"
      type="error"
      show-icon
      :closable="false"
      class="mb16"
    />
    <el-alert
      v-if="dataError"
      :title="dataError"
      type="error"
      show-icon
      :closable="false"
      class="mb16"
    />

    <RxSkeleton :loading="skeletonLoading" :rows="6">
      <DataTable
        :storage-key="storageKey"
        :title="t('tools.browser.resultTitle')"
        :data="visibleRows"
        :loading="loadingData"
        :columns="result.columns"
      >
        <template v-if="queried" #actions>
          <span class="text-muted tools-count">
            {{ t('tools.browser.total', { total: result.totalElements }) }}
          </span>
        </template>

        <template #empty>
          <el-empty
            v-if="!loadingData"
            :image-size="64"
            :description="hasSelection ? t('tools.browser.noData') : t('tools.browser.empty')"
          />
        </template>
      </DataTable>
    </RxSkeleton>

    <div v-if="result.totalElements > 0" class="tools-pager">
      <AppPagination
        :total="result.totalElements"
        :page="page"
        :size="size"
        @update:page="handlePageChange"
        @update:size="handleSizeChange"
      />
    </div>
  </div>
</template>

<style scoped>
.tools-selectors {
  align-items: center;
}

.tools-field {
  width: 200px;
}

.tools-field--server {
  width: 240px;
}

.tools-field :deep(.el-select) {
  width: 100%;
}

.tools-count {
  font-size: var(--app-font-xs);
}

.tools-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--app-space-2);
}

@media (max-width: 720px) {
  .tools-field,
  .tools-field--server {
    width: 100%;
  }
}
</style>
