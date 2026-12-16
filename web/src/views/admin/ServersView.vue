<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox, type FormInstance } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import {
  createAdminServer,
  deleteAdminServer,
  fetchAdminServers,
  updateAdminServer,
} from '../../api/servers'
import type { ApiRow } from '../../types/api'
import type { StatusTagMap, TableColumn } from '../../types/ui'
import DataTable from '../../components/DataTable.vue'
import QueryBar from '../../components/QueryBar.vue'
import StatusTag from '../../components/StatusTag.vue'
import RxSkeleton from '../../components/RxSkeleton.vue'
import EmptyState from '../../components/EmptyState.vue'
import ErrorState from '../../components/ErrorState.vue'
import { isCanceled } from '../../utils/request'
import { useFormFeedback } from '../../composables/useFormFeedback'

defineOptions({ name: 'servers' })

const { t } = useI18n()
const route = useRoute()
const router = useRouter()

const servers = ref<ApiRow[]>([])
const loading = ref<boolean>(false)
/** 首次加载完成（成功或失败）后为 true：用于区分骨架屏和后续的表格 loading。 */
const loaded = ref<boolean>(false)
const error = ref<string>('')
/** 输入框内容：文本输入不自动查询，按 Enter / 查询后才写入 keyword。 */
const keywordInput = ref<string>('')
/** 已生效的筛选关键字。 */
const keyword = ref<string>('')

/* ---------------- 列表 ---------------- */
const filteredServers = computed(() => {
  const text = keyword.value.trim().toLowerCase()
  if (!text) return servers.value
  return servers.value.filter((row) =>
    [row.serverId, row.description, row.host, row.defaultLibrary]
      .filter(Boolean)
      .some((value) => String(value).toLowerCase().includes(text)),
  )
})

/** 从现有服务器收集候选项，配合 allow-create 让用户可复用已有值。 */
function uniqueValues(field: string): string[] {
  const values = new Set<string>()
  for (const row of servers.value) {
    const raw = row?.[field]
    for (const value of Array.isArray(raw) ? raw : []) {
      if (value) values.add(String(value))
    }
  }
  return [...values].sort()
}

const capabilityOptions = computed(() => uniqueValues('capabilities'))
const tableOptions = computed(() => uniqueValues('allowedTables'))

/* mock / 真实模式统一走 StatusTag */
const modeMap: StatusTagMap = {
  MOCK: { labelKey: 'server.mock', type: 'warning' },
  REAL: { labelKey: 'server.real', type: 'success' },
}

/* DataTable 列定义；label 写 i18n key，由组件内部翻译 */
const columns: TableColumn[] = [
  { key: 'serverId', label: 'server.id', minWidth: 140 },
  { key: 'description', label: 'server.descriptionLabel', minWidth: 180 },
  { key: 'mock', label: 'server.mode', width: 120 },
  { key: 'host', label: 'server.host', minWidth: 160, showOverflowTooltip: true },
  { key: 'capabilities', label: 'server.capabilities', minWidth: 200 },
  { key: 'actions', label: 'server.columns.actions', width: 160, fixed: 'right' },
]

let serversController: AbortController | null = null

async function loadServers(): Promise<void> {
  serversController?.abort()
  const controller = new AbortController()
  serversController = controller

  loading.value = true
  error.value = ''
  try {
    const data = await fetchAdminServers({ signal: controller.signal })
    if (controller.signal.aborted) return
    servers.value = data
  } catch (err) {
    if (isCanceled(err) || controller.signal.aborted) return
    error.value = t('server.loadFailed')
    servers.value = []
  } finally {
    if (serversController === controller) {
      serversController = null
      loading.value = false
      loaded.value = true
    }
  }
}

/* ---------------- 筛选状态同步到 URL（查询 / 重置时） ---------------- */
function applyQuery(): void {
  const value = typeof route.query.keyword === 'string' ? route.query.keyword : ''
  keywordInput.value = value
  keyword.value = value
}

function syncKeywordQuery(): void {
  const current = typeof route.query.keyword === 'string' ? route.query.keyword : ''
  const next = keyword.value.trim()
  if (current === next) return

  const query = { ...route.query }
  if (next) query.keyword = next
  else delete query.keyword
  router.replace({ query }).catch(() => {})
}

/** 文本筛选：Enter / 查询按钮才生效。 */
function applyKeyword(): void {
  keyword.value = keywordInput.value.trim()
  syncKeywordQuery()
}

/** 重置：清空输入与筛选，并清掉 URL query。 */
function clearKeyword(): void {
  keywordInput.value = ''
  keyword.value = ''
  syncKeywordQuery()
}

// 命令面板 / 外部链接修改 ?keyword= 时，keep-alive 下的页面也要跟着更新。
watch(
  () => route.query.keyword,
  (value) => {
    const next = typeof value === 'string' ? value : ''
    if (next === keyword.value && next === keywordInput.value) return
    keywordInput.value = next
    keyword.value = next
  },
)

/* ---------------- 新建 / 编辑对话框 ---------------- */
const dialogVisible = ref<boolean>(false)
const editing = ref<boolean>(false)
const submitting = ref<boolean>(false)
const formRef = ref<FormInstance>()
const { shake } = useFormFeedback()
const originalJdbcUrl = ref<string>('')

const form = reactive({
  serverId: '',
  description: '',
  host: '',
  defaultLibrary: '',
  mock: false,
  poolSize: 3,
  capabilities: [] as string[],
  allowedTables: [] as string[],
  jdbcUrl: '',
})

const rules = computed(() => ({
  serverId: [{ required: true, message: t('server.validation.serverIdRequired'), trigger: 'blur' }],
}))

function resetForm(): void {
  Object.assign(form, {
    serverId: '',
    description: '',
    host: '',
    defaultLibrary: '',
    mock: false,
    poolSize: 3,
    capabilities: [],
    allowedTables: [],
    jdbcUrl: '',
  })
}

function openCreate(): void {
  editing.value = false
  originalJdbcUrl.value = ''
  resetForm()
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: ApiRow): void {
  editing.value = true
  originalJdbcUrl.value = typeof row.jdbcUrl === 'string' ? row.jdbcUrl : ''
  Object.assign(form, {
    serverId: row.serverId || '',
    description: row.description || '',
    host: row.host || '',
    defaultLibrary: row.defaultLibrary || '',
    mock: row.mock === true,
    poolSize: Number(row.poolSize) || 3,
    capabilities: Array.isArray(row.capabilities) ? row.capabilities.map(String) : [],
    allowedTables: Array.isArray(row.allowedTables) ? row.allowedTables.map(String) : [],
    jdbcUrl: row.jdbcUrl || '',
  })
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function normalizeList(values: unknown): string[] {
  return ((values as unknown[]) || []).map((value) => String(value).trim()).filter(Boolean)
}

function payloadOf(): Record<string, unknown> {
  const payload: Record<string, unknown> = {
    description: form.description.trim(),
    host: form.host.trim(),
    defaultLibrary: form.defaultLibrary.trim(),
    mock: form.mock,
    poolSize: Number(form.poolSize) || 1,
    capabilities: normalizeList(form.capabilities),
    allowedTables: normalizeList(form.allowedTables),
  }

  // 留空表示“没有覆盖值”；编辑时清空已有 URL 则显式发送 null。
  const jdbcUrl = form.jdbcUrl.trim()
  if (jdbcUrl) payload.jdbcUrl = jdbcUrl
  else if (originalJdbcUrl.value) payload.jdbcUrl = null

  return payload
}

async function handleSubmit(): Promise<void> {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    shake(formRef.value?.$el)
    return
  }

  submitting.value = true
  try {
    const payload = payloadOf()
    const result = editing.value
      ? await updateAdminServer(form.serverId, payload)
      : await createAdminServer({ serverId: form.serverId.trim(), ...payload })

    ElMessage.success(editing.value ? t('server.updateSuccess') : t('server.createSuccess'))
    if (result?.restartRequired) {
      ElMessage.warning(t('server.restartRequired'))
    }

    dialogVisible.value = false
    await loadServers()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    submitting.value = false
  }
}

/* ---------------- 删除 ---------------- */
const deletingId = ref<string>('')

async function handleDelete(row: ApiRow): Promise<void> {
  try {
    await ElMessageBox.confirm(
      t('server.deleteConfirm', { server: row.serverId }),
      t('server.deleteTitle'),
      {
        confirmButtonText: t('server.delete'),
        cancelButtonText: t('common.cancel'),
        type: 'warning',
      },
    )
  } catch {
    return
  }

  const serverId = String(row.serverId ?? '')
  deletingId.value = serverId
  try {
    const result = await deleteAdminServer(serverId)
    ElMessage.success(t('server.deleteSuccess'))
    if (result?.restartRequired) {
      ElMessage.warning(t('server.restartRequired'))
    }
    await loadServers()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    deletingId.value = ''
  }
}

onMounted(() => {
  applyQuery()
  loadServers()
})

onBeforeUnmount(() => {
  serversController?.abort()
})
</script>

<template>
  <div class="page-container">
    <ErrorState v-if="error" :title="error" class="mb-3" @retry="loadServers" />

    <QueryBar
      v-model="keywordInput"
      :placeholder="t('server.filterKeyword')"
      @search="applyKeyword"
      @reset="clearKeyword"
    />

    <RxSkeleton :loading="loading && !loaded" :rows="8">
      <DataTable
        storage-key="servers"
        :title="t('menu.servers')"
        :data="filteredServers"
        :loading="loading && loaded"
        :columns="columns"
        row-key="serverId"
      >
        <template #actions>
          <el-button plain :icon="Refresh" :loading="loading" @click="loadServers">
            {{ t('common.refresh') }}
          </el-button>
          <el-button type="primary" plain :icon="Plus" @click="openCreate">
            {{ t('server.create') }}
          </el-button>
        </template>

        <template #expand="{ row }">
          <div class="server-detail">
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item :label="t('server.host')">
                {{ row.host || '-' }}
              </el-descriptions-item>
              <el-descriptions-item :label="t('server.defaultLibrary')">
                {{ row.defaultLibrary || '-' }}
              </el-descriptions-item>
              <el-descriptions-item :label="t('server.poolSize')">
                {{ row.poolSize ?? '-' }}
              </el-descriptions-item>
              <el-descriptions-item :label="t('server.mode')">
                <StatusTag :value="row.mock ? 'MOCK' : 'REAL'" :map="modeMap" />
              </el-descriptions-item>
              <el-descriptions-item v-if="row.jdbcUrl" :label="t('server.jdbcUrl')" :span="2">
                <span class="mono">{{ row.jdbcUrl }}</span>
              </el-descriptions-item>
              <el-descriptions-item :label="t('server.capabilities')" :span="2">
                <div class="tag-list">
                  <el-tag
                    v-for="capability in row.capabilities || []"
                    :key="capability"
                    size="small"
                    effect="plain"
                  >
                    {{ capability }}
                  </el-tag>
                  <span v-if="!row.capabilities?.length" class="text-muted">
                    {{ t('common.none') }}
                  </span>
                </div>
              </el-descriptions-item>
              <el-descriptions-item :label="t('server.allowedTables')" :span="2">
                <div class="tag-list">
                  <el-tag
                    v-for="table in row.allowedTables || []"
                    :key="table"
                    size="small"
                    type="info"
                    effect="plain"
                  >
                    {{ table }}
                  </el-tag>
                  <span v-if="!row.allowedTables?.length" class="text-muted">
                    {{ t('common.none') }}
                  </span>
                </div>
              </el-descriptions-item>
            </el-descriptions>
          </div>
        </template>

        <template #cell-serverId="{ row }">
          <span class="mono">{{ row.serverId }}</span>
        </template>

        <template #cell-description="{ row }">
          {{ row.description || t('server.noDescription') }}
        </template>

        <template #cell-mock="{ row }">
          <StatusTag :value="row.mock ? 'MOCK' : 'REAL'" :map="modeMap" />
        </template>

        <template #cell-capabilities="{ row }">
          <div class="tag-list">
            <el-tag
              v-for="capability in (row.capabilities || []).slice(0, 3)"
              :key="capability"
              size="small"
              effect="plain"
            >
              {{ capability }}
            </el-tag>
            <el-tag v-if="(row.capabilities?.length || 0) > 3" size="small" type="info">
              +{{ row.capabilities.length - 3 }}
            </el-tag>
            <span v-if="!row.capabilities?.length" class="text-muted">
              {{ t('common.none') }}
            </span>
          </div>
        </template>

        <template #cell-actions="{ row }">
          <div class="table-actions">
            <el-button
              link
              type="primary"
              :aria-label="`${t('server.edit')} ${row.serverId}`"
              @click="openEdit(row)"
            >
              {{ t('server.edit') }}
            </el-button>
            <el-button
              link
              type="danger"
              :aria-label="`${t('server.delete')} ${row.serverId}`"
              :loading="deletingId === row.serverId"
              @click="handleDelete(row)"
            >
              {{ t('server.delete') }}
            </el-button>
          </div>
        </template>

        <template #empty>
          <EmptyState
            v-if="!loading && !error"
            :description="keyword ? t('server.noMatch') : t('server.empty')"
          >
            <el-button v-if="keyword" @click="clearKeyword">
              {{ t('common.reset') }}
            </el-button>
            <el-button v-else type="primary" :icon="Plus" @click="openCreate">
              {{ t('server.create') }}
            </el-button>
          </EmptyState>
        </template>
      </DataTable>
    </RxSkeleton>

    <!-- 新建 / 编辑 -->
    <el-dialog
      v-model="dialogVisible"
      :title="editing ? t('server.editTitle') : t('server.createTitle')"
      width="640px"
      :close-on-click-modal="false"
      :close-on-press-escape="!submitting"
      :show-close="!submitting"
    >
      <el-form
        id="server-form"
        ref="formRef"
        :model="form"
        :rules="rules"
        :validate-on-rule-change="false"
        label-position="top"
        scroll-to-error
        @submit.prevent="handleSubmit"
      >
        <el-form-item :label="t('server.id')" prop="serverId">
          <el-input
            v-model="form.serverId"
            :placeholder="t('server.form.serverIdPlaceholder')"
            :disabled="editing || submitting"
            maxlength="60"
          />
        </el-form-item>

        <el-form-item :label="t('server.descriptionLabel')" prop="description">
          <el-input
            v-model="form.description"
            :placeholder="t('server.form.descriptionPlaceholder')"
            :disabled="submitting"
            maxlength="200"
          />
        </el-form-item>

        <el-form-item :label="t('server.host')" prop="host">
          <el-input
            v-model="form.host"
            :placeholder="t('server.form.hostPlaceholder')"
            :disabled="submitting"
            maxlength="120"
          />
        </el-form-item>

        <el-form-item :label="t('server.defaultLibrary')" prop="defaultLibrary">
          <el-input
            v-model="form.defaultLibrary"
            :placeholder="t('server.form.defaultLibraryPlaceholder')"
            :disabled="submitting"
            maxlength="60"
          />
        </el-form-item>

        <el-form-item :label="t('server.mode')" prop="mock">
          <el-switch
            v-model="form.mock"
            :active-text="t('server.mock')"
            :inactive-text="t('server.real')"
            :disabled="submitting"
          />
        </el-form-item>

        <el-form-item :label="t('server.poolSize')" prop="poolSize">
          <el-input-number
            v-model="form.poolSize"
            :min="1"
            :max="100"
            controls-position="right"
            :disabled="submitting"
          />
        </el-form-item>

        <el-form-item :label="t('server.capabilities')" prop="capabilities">
          <el-select
            v-model="form.capabilities"
            class="full-width"
            multiple
            filterable
            allow-create
            default-first-option
            :placeholder="t('server.form.capabilitiesPlaceholder')"
            :disabled="submitting"
          >
            <el-option v-for="item in capabilityOptions" :key="item" :label="item" :value="item" />
          </el-select>
        </el-form-item>

        <el-form-item :label="t('server.allowedTables')" prop="allowedTables">
          <el-select
            v-model="form.allowedTables"
            class="full-width"
            multiple
            filterable
            allow-create
            default-first-option
            :placeholder="t('server.form.allowedTablesPlaceholder')"
            :disabled="submitting"
          >
            <el-option v-for="item in tableOptions" :key="item" :label="item" :value="item" />
          </el-select>
        </el-form-item>

        <el-form-item :label="t('server.jdbcUrl')" prop="jdbcUrl">
          <el-input
            v-model="form.jdbcUrl"
            :placeholder="t('server.form.jdbcUrlPlaceholder')"
            :disabled="submitting"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button :disabled="submitting" @click="dialogVisible = false">
          {{ t('common.cancel') }}
        </el-button>
        <el-button
          type="primary"
          native-type="submit"
          form="server-form"
          :loading="submitting"
          :disabled="submitting"
        >
          {{ editing ? t('server.save') : t('server.create') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.server-detail {
  padding: 4px 16px 8px;
}

.tag-list {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}

.full-width {
  width: 100%;
}
</style>
