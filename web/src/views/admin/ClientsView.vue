<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox, type FormInstance } from 'element-plus'
import { InfoFilled, Plus } from '@element-plus/icons-vue'
import {
  createClient,
  disableClient,
  fetchClients,
  rotateClientSecret,
  updateClient,
} from '../../api/clients'
import { fetchServers } from '../../api/servers'
import type { ApiRow } from '../../types/api'
import type { StatusTagMap, TableColumn } from '../../types/ui'
import { copyText } from '../../utils/clipboard'
import DataTable from '../../components/DataTable.vue'
import QueryBar from '../../components/QueryBar.vue'
import StatusTag from '../../components/StatusTag.vue'
import RxSkeleton from '../../components/RxSkeleton.vue'
import EmptyState from '../../components/EmptyState.vue'
import ErrorState from '../../components/ErrorState.vue'
import { useFormDraft } from '../../composables/useFormDraft'
import { useFormFeedback } from '../../composables/useFormFeedback'

defineOptions({ name: 'clients' })

const { t } = useI18n()
const route = useRoute()
const router = useRouter()

/* ---------------- 客户端列表 ---------------- */
const clients = ref<ApiRow[]>([])
const loading = ref<boolean>(false)
/** 首次加载完成后为 true：首屏用骨架屏，之后才用表格 loading。 */
const loaded = ref<boolean>(false)
const error = ref<string>('')
/** 输入框内容：文本输入不自动查询，按 Enter / 查询后才写入 keyword。 */
const keywordInput = ref<string>(typeof route.query.keyword === 'string' ? route.query.keyword : '')
/** 已生效的筛选关键字。 */
const keyword = ref<string>(keywordInput.value)

const filteredClients = computed(() => {
  const text = keyword.value.trim().toLowerCase()
  if (!text) return clients.value
  return clients.value.filter((row) =>
    [
      row.clientId,
      row.enabled === false ? 'disabled' : 'enabled',
      ...(Array.isArray(row.scopes) ? row.scopes : []),
      ...(Array.isArray(row.servers) ? row.servers : []),
    ]
      .filter(Boolean)
      .some((value) => String(value).toLowerCase().includes(text)),
  )
})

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

// 命令面板通过 ?keyword= 跳转过来；keep-alive 下页面不会重建，需要跟随 query。
watch(
  () => route.query.keyword,
  (value) => {
    const next = typeof value === 'string' ? value : ''
    if (next === keyword.value && next === keywordInput.value) return
    keywordInput.value = next
    keyword.value = next
  },
)

/* ---------------- 服务器选项 ---------------- */
const serverOptions = ref<ApiRow[]>([])
const serversLoading = ref<boolean>(false)
const serversError = ref<string>('')

const serverSelectOptions = computed(() =>
  serverOptions.value
    .map((server) => ({
      value: server?.serverId,
      label: server?.description
        ? `${server.serverId} - ${server.description}`
        : String(server?.serverId ?? ''),
    }))
    .filter((option) => option.value),
)

/* ---------------- 新建 / 编辑对话框 ---------------- */
const dialogVisible = ref<boolean>(false)
const editing = ref<boolean>(false)
const submitting = ref<boolean>(false)
const formRef = ref<FormInstance>()
const { shake } = useFormFeedback()

const form = reactive({
  clientId: '',
  scopes: [] as string[],
  servers: [] as string[],
  enabled: true,
})

/* 未提交内容按「表单 + 客户端 ID」存草稿。 */
const draftScope = ref('')
const draft = useFormDraft({
  form,
  scope: () => draftScope.value,
  enabled: () => dialogVisible.value && !submitting.value,
})

const rules = computed(() => ({
  clientId: [
    { required: true, message: t('clients.validation.clientIdRequired'), trigger: 'blur' },
  ],
}))

/* ---------------- 明文密钥结果对话框（仅显示一次） ---------------- */
const secretVisible = ref<boolean>(false)
const secretResult = ref<{ clientId: string; secret: string }>({ clientId: '', secret: '' })
const copying = ref<boolean>(false)

/* ---------------- 行内操作 loading ---------------- */
const rotatingId = ref<string>('')
const disablingId = ref<string>('')

function enabledOf(row: unknown): boolean {
  const record = row !== null && typeof row === 'object' ? (row as Record<string, unknown>) : {}
  return record.enabled !== false
}

/* 状态列：enabledOf 的结果映射到统一的 StatusTag */
const clientStatusMap: StatusTagMap = {
  ENABLED: { labelKey: 'clients.enabled', type: 'success' },
  DISABLED: { labelKey: 'clients.disabled', type: 'info' },
}

/* DataTable 列定义；label 直接写 i18n key，由组件内部翻译 */
const columns: TableColumn[] = [
  { key: 'clientId', label: 'clients.clientId', minWidth: 180 },
  { key: 'status', label: 'clients.status', width: 110 },
  { key: 'secret', label: 'clients.secret', width: 140 },
  { key: 'scopes', label: 'clients.scopes', minWidth: 220 },
  { key: 'servers', label: 'clients.servers', minWidth: 220 },
  { key: 'actions', label: 'clients.columns.actions', width: 220, fixed: 'right' },
]

async function loadClients(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    clients.value = await fetchClients()
  } catch {
    error.value = t('clients.loadFailed')
    clients.value = []
  } finally {
    loading.value = false
    loaded.value = true
  }
}

async function loadServers(): Promise<void> {
  serversLoading.value = true
  serversError.value = ''
  try {
    serverOptions.value = await fetchServers()
  } catch {
    serversError.value = t('clients.serversLoadFailed')
    serverOptions.value = []
  } finally {
    serversLoading.value = false
  }
}

/* ---------------- 新建 / 编辑 ---------------- */
function openCreate(): void {
  editing.value = false
  draftScope.value = 'clients:create'
  Object.assign(form, { clientId: '', scopes: [], servers: [], enabled: true })
  dialogVisible.value = true
  draft.restore()
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: ApiRow): void {
  editing.value = true
  draftScope.value = `clients:edit:${row.clientId}`
  Object.assign(form, {
    clientId: row.clientId,
    scopes: [...(Array.isArray(row.scopes) ? row.scopes.map(String) : [])],
    servers: [...(Array.isArray(row.servers) ? row.servers.map(String) : [])],
    enabled: enabledOf(row),
  })
  dialogVisible.value = true
  draft.restore()
  nextTick(() => formRef.value?.clearValidate())
}

function showSecret(result: { clientId?: string; secret?: string } | null | undefined): void {
  if (!result?.secret) return
  secretResult.value = {
    clientId: result.clientId || '',
    secret: result.secret,
  }
  secretVisible.value = true
}

function clearSecret(): void {
  secretResult.value = { clientId: '', secret: '' }
}

async function handleSubmit(): Promise<void> {
  if (submitting.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    shake(formRef.value?.$el)
    return
  }

  const scopes = form.scopes.map((scope) => String(scope).trim()).filter(Boolean)
  const servers = form.servers.map((server) => String(server).trim()).filter(Boolean)

  submitting.value = true
  try {
    if (editing.value) {
      await updateClient(form.clientId, { scopes, servers, enabled: form.enabled })
      ElMessage.success(t('clients.updateSuccess'))
      draft.clear()
      dialogVisible.value = false
      await loadClients()
    } else {
      const result = await createClient({
        clientId: form.clientId.trim(),
        scopes,
        servers,
      })
      draft.clear()
      dialogVisible.value = false
      showSecret(result)
      await loadClients()
    }
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    submitting.value = false
  }
}

/* ---------------- 轮换密钥 ---------------- */
async function handleRotate(row: ApiRow): Promise<void> {
  try {
    await ElMessageBox.confirm(
      t('clients.rotateConfirm', { client: row.clientId }),
      t('clients.rotateTitle'),
      {
        confirmButtonText: t('clients.rotateSecret'),
        cancelButtonText: t('common.cancel'),
        type: 'warning',
      },
    )
  } catch {
    return
  }

  const clientId = String(row.clientId ?? '')
  rotatingId.value = clientId
  try {
    const result = await rotateClientSecret(clientId)
    showSecret({ clientId: result?.clientId || clientId, secret: result?.secret })
    await loadClients()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    rotatingId.value = ''
  }
}

/* ---------------- 禁用（DELETE 语义） ---------------- */
async function handleDisable(row: ApiRow): Promise<void> {
  try {
    await ElMessageBox.confirm(
      t('clients.disableConfirm', { client: row.clientId }),
      t('clients.disableTitle'),
      {
        confirmButtonText: t('clients.disable'),
        cancelButtonText: t('common.cancel'),
        type: 'warning',
      },
    )
  } catch {
    return
  }

  const clientId = String(row.clientId ?? '')
  disablingId.value = clientId
  try {
    await disableClient(clientId)
    ElMessage.success(t('clients.disableSuccess'))
    await loadClients()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    disablingId.value = ''
  }
}

/* ---------------- 复制密钥 ---------------- */
async function handleCopy(): Promise<void> {
  copying.value = true
  try {
    await copyText(secretResult.value.secret)
    ElMessage.success(t('clients.copied'))
  } catch {
    ElMessage.error(t('clients.copyFailed'))
  } finally {
    copying.value = false
  }
}

onMounted(() => {
  loadClients()
  loadServers()
})
</script>

<template>
  <div class="page-container">
    <ErrorState v-if="error" :title="error" class="mb-3" @retry="loadClients" />

    <QueryBar
      v-model="keywordInput"
      :placeholder="t('clients.filterKeyword')"
      @search="applyKeyword"
      @reset="clearKeyword"
    />

    <RxSkeleton :loading="loading && !loaded" :rows="8">
      <DataTable
        storage-key="clients"
        :data="filteredClients"
        :loading="loading && loaded"
        :columns="columns"
        row-key="clientId"
      >
        <template #title>
          <span class="table-title">
            {{ t('menu.clients') }}
            <el-tooltip :content="t('clients.secretNote')" placement="top">
              <el-icon class="table-title__info" :aria-label="t('clients.secretNote')">
                <InfoFilled />
              </el-icon>
            </el-tooltip>
          </span>
        </template>

        <template #actions>
          <el-button type="primary" plain :icon="Plus" @click="openCreate">
            {{ t('clients.create') }}
          </el-button>
        </template>

        <template #cell-clientId="{ row }">
          <span class="mono">{{ row.clientId }}</span>
        </template>

        <template #cell-status="{ row }">
          <StatusTag :value="enabledOf(row) ? 'ENABLED' : 'DISABLED'" :map="clientStatusMap" />
        </template>

        <template #cell-secret="{ row }">
          <span class="mono">{{ row.secretMasked || '****' }}</span>
        </template>

        <template #cell-scopes="{ row }">
          <div class="tag-list">
            <el-tag v-for="scope in row.scopes || []" :key="scope" size="small" effect="plain">
              {{ scope }}
            </el-tag>
            <span v-if="!row.scopes?.length" class="text-muted">
              {{ t('common.none') }}
            </span>
          </div>
        </template>

        <template #cell-servers="{ row }">
          <div class="tag-list">
            <el-tag
              v-for="server in row.servers || []"
              :key="server"
              size="small"
              type="info"
              effect="plain"
            >
              {{ server }}
            </el-tag>
            <span v-if="!row.servers?.length" class="text-muted">
              {{ t('common.none') }}
            </span>
          </div>
        </template>

        <template #cell-actions="{ row }">
          <div class="table-actions">
            <el-button
              link
              type="primary"
              :aria-label="`${t('clients.edit')} ${row.clientId}`"
              @click="openEdit(row)"
            >
              {{ t('clients.edit') }}
            </el-button>
            <el-button
              link
              type="warning"
              :aria-label="`${t('clients.rotateSecret')} ${row.clientId}`"
              :loading="rotatingId === row.clientId"
              @click="handleRotate(row)"
            >
              {{ t('clients.rotateSecret') }}
            </el-button>
            <el-button
              v-if="enabledOf(row)"
              link
              type="danger"
              :aria-label="`${t('clients.disable')} ${row.clientId}`"
              :loading="disablingId === row.clientId"
              @click="handleDisable(row)"
            >
              {{ t('clients.disable') }}
            </el-button>
          </div>
        </template>

        <template #empty>
          <EmptyState
            v-if="!loading && !error"
            :description="keyword ? t('clients.noMatch') : t('clients.empty')"
          >
            <el-button v-if="keyword" @click="clearKeyword">
              {{ t('common.reset') }}
            </el-button>
            <el-button v-else type="primary" :icon="Plus" @click="openCreate">
              {{ t('clients.create') }}
            </el-button>
          </EmptyState>
        </template>
      </DataTable>
    </RxSkeleton>

    <!-- 新建 / 编辑 -->
    <el-dialog
      v-model="dialogVisible"
      :title="editing ? t('clients.editTitle') : t('clients.createTitle')"
      width="640px"
      :close-on-click-modal="false"
      :close-on-press-escape="!submitting"
      :show-close="!submitting"
    >
      <el-form
        id="client-form"
        ref="formRef"
        :model="form"
        :rules="rules"
        :validate-on-rule-change="false"
        label-position="top"
        scroll-to-error
        @submit.prevent="handleSubmit"
      >
        <el-form-item :label="t('clients.clientId')" prop="clientId">
          <el-input
            v-model="form.clientId"
            :placeholder="t('clients.clientIdPlaceholder')"
            :disabled="editing || submitting"
            maxlength="60"
          />
        </el-form-item>

        <el-form-item :label="t('clients.scopes')" prop="scopes">
          <el-select
            v-model="form.scopes"
            class="full-width"
            multiple
            filterable
            allow-create
            default-first-option
            :placeholder="t('clients.scopesPlaceholder')"
            :disabled="submitting"
          />
        </el-form-item>

        <el-form-item :label="t('clients.servers')" prop="servers">
          <el-select
            v-model="form.servers"
            class="full-width"
            multiple
            filterable
            :loading="serversLoading"
            :placeholder="t('clients.serversPlaceholder')"
            :disabled="submitting"
          >
            <el-option
              v-for="option in serverSelectOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
          <div v-if="serversError" class="form-error">{{ serversError }}</div>
        </el-form-item>

        <el-form-item v-if="editing" :label="t('clients.status')" prop="enabled">
          <el-switch
            v-model="form.enabled"
            :active-text="t('clients.enabled')"
            :inactive-text="t('clients.disabled')"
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
          form="client-form"
          :loading="submitting"
          :disabled="submitting"
        >
          {{ editing ? t('clients.save') : t('clients.create') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 明文密钥：只显示一次 -->
    <el-dialog
      v-model="secretVisible"
      :title="t('clients.secretTitle')"
      width="480px"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      @closed="clearSecret"
    >
      <el-alert
        :title="t('clients.secretOnceNote')"
        type="warning"
        show-icon
        :closable="false"
        class="mb-3"
      />

      <el-descriptions :column="1" border>
        <el-descriptions-item :label="t('clients.clientId')">
          <span class="mono">{{ secretResult.clientId }}</span>
        </el-descriptions-item>
        <el-descriptions-item :label="t('clients.secret')">
          <div class="secret-row">
            <span class="mono secret-value">{{ secretResult.secret }}</span>
            <el-button type="primary" plain size="small" :loading="copying" @click="handleCopy">
              {{ t('clients.copy') }}
            </el-button>
          </div>
        </el-descriptions-item>
      </el-descriptions>

      <template #footer>
        <el-button type="primary" @click="secretVisible = false">
          {{ t('clients.savedClose') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.table-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.table-title__info {
  color: var(--app-text-muted);
  cursor: help;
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

.form-error {
  margin-top: 4px;
  color: var(--app-danger);
  font-size: var(--app-font-xs);
  line-height: 1.4;
}

.secret-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.secret-value {
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}
</style>
