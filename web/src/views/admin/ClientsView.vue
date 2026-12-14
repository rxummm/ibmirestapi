<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import {
  createClient,
  disableClient,
  fetchClients,
  rotateClientSecret,
  updateClient,
} from '../../api/clients'
import { fetchServers } from '../../api/servers'
import { copyText } from '../../utils/clipboard'

defineOptions({ name: 'clients' })

const { t } = useI18n()

/* ---------------- 客户端列表 ---------------- */
const clients = ref([])
const loading = ref(false)
const error = ref('')

/* ---------------- 服务器选项 ---------------- */
const serverOptions = ref([])
const serversLoading = ref(false)
const serversError = ref('')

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
const dialogVisible = ref(false)
const editing = ref(false)
const submitting = ref(false)
const formRef = ref()

const form = reactive({
  clientId: '',
  scopes: [],
  servers: [],
  enabled: true,
})

const rules = computed(() => ({
  clientId: [
    { required: true, message: t('clients.validation.clientIdRequired'), trigger: 'blur' },
  ],
}))

/* ---------------- 明文密钥结果对话框（仅显示一次） ---------------- */
const secretVisible = ref(false)
const secretResult = ref({ clientId: '', secret: '' })
const copying = ref(false)

/* ---------------- 行内操作 loading ---------------- */
const rotatingId = ref('')
const disablingId = ref('')

function enabledOf(row) {
  return row?.enabled !== false
}

function statusType(row) {
  return enabledOf(row) ? 'success' : 'info'
}

function statusLabel(row) {
  return enabledOf(row) ? t('clients.enabled') : t('clients.disabled')
}

async function loadClients() {
  loading.value = true
  error.value = ''
  try {
    clients.value = await fetchClients()
  } catch {
    error.value = t('clients.loadFailed')
    clients.value = []
  } finally {
    loading.value = false
  }
}

async function loadServers() {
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

function refreshAll() {
  loadClients()
  loadServers()
}

/* ---------------- 新建 / 编辑 ---------------- */
function openCreate() {
  editing.value = false
  Object.assign(form, { clientId: '', scopes: [], servers: [], enabled: true })
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row) {
  editing.value = true
  Object.assign(form, {
    clientId: row.clientId,
    scopes: [...(row.scopes || [])],
    servers: [...(row.servers || [])],
    enabled: enabledOf(row),
  })
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function showSecret(result) {
  if (!result?.secret) return
  secretResult.value = {
    clientId: result.clientId || '',
    secret: result.secret,
  }
  secretVisible.value = true
}

function clearSecret() {
  secretResult.value = { clientId: '', secret: '' }
}

async function handleSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  const scopes = form.scopes.map((scope) => String(scope).trim()).filter(Boolean)
  const servers = form.servers.map((server) => String(server).trim()).filter(Boolean)

  submitting.value = true
  try {
    if (editing.value) {
      await updateClient(form.clientId, { scopes, servers, enabled: form.enabled })
      ElMessage.success(t('clients.updateSuccess'))
      dialogVisible.value = false
      await loadClients()
    } else {
      const result = await createClient({ clientId: form.clientId.trim(), scopes, servers })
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
async function handleRotate(row) {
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

  rotatingId.value = row.clientId
  try {
    const result = await rotateClientSecret(row.clientId)
    showSecret({ clientId: result?.clientId || row.clientId, secret: result?.secret })
    await loadClients()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    rotatingId.value = ''
  }
}

/* ---------------- 禁用（DELETE 语义） ---------------- */
async function handleDisable(row) {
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

  disablingId.value = row.clientId
  try {
    await disableClient(row.clientId)
    ElMessage.success(t('clients.disableSuccess'))
    await loadClients()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    disablingId.value = ''
  }
}

/* ---------------- 复制密钥 ---------------- */
async function handleCopy() {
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
    <el-alert
      v-if="error"
      :title="error"
      type="error"
      show-icon
      :closable="false"
      class="mb16"
    />

    <div class="toolbar mb16">
      <el-alert
        :title="t('clients.secretNote')"
        type="info"
        show-icon
        :closable="false"
        class="toolbar-note"
      />
      <el-button type="primary" plain :icon="Plus" @click="openCreate">
        {{ t('clients.create') }}
      </el-button>
      <el-button
        plain
        :icon="Refresh"
        :loading="loading || serversLoading"
        @click="refreshAll"
      >
        {{ t('common.refresh') }}
      </el-button>
    </div>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="clients" row-key="clientId" stripe border>
        <el-table-column :label="t('clients.clientId')" min-width="180">
          <template #default="{ row }">
            <span class="mono">{{ row.clientId }}</span>
          </template>
        </el-table-column>

        <el-table-column :label="t('clients.status')" width="110">
          <template #default="{ row }">
            <el-tag :type="statusType(row)" size="small" effect="plain">
              {{ statusLabel(row) }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column :label="t('clients.secret')" width="140">
          <template #default="{ row }">
            <span class="mono">{{ row.secretMasked || '****' }}</span>
          </template>
        </el-table-column>

        <el-table-column :label="t('clients.scopes')" min-width="220">
          <template #default="{ row }">
            <div class="tag-list">
              <el-tag
                v-for="scope in row.scopes || []"
                :key="scope"
                size="small"
                effect="plain"
              >
                {{ scope }}
              </el-tag>
              <span v-if="!row.scopes?.length" class="text-muted">
                {{ t('common.none') }}
              </span>
            </div>
          </template>
        </el-table-column>

        <el-table-column :label="t('clients.servers')" min-width="220">
          <template #default="{ row }">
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
        </el-table-column>

        <el-table-column :label="t('clients.columns.actions')" width="220" fixed="right">
          <template #default="{ row }">
            <div class="table-actions">
              <el-button link type="primary" @click="openEdit(row)">
                {{ t('clients.edit') }}
              </el-button>
              <el-button
                link
                type="warning"
                :loading="rotatingId === row.clientId"
                @click="handleRotate(row)"
              >
                {{ t('clients.rotateSecret') }}
              </el-button>
              <el-button
                v-if="enabledOf(row)"
                link
                type="danger"
                :loading="disablingId === row.clientId"
                @click="handleDisable(row)"
              >
                {{ t('clients.disable') }}
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty v-if="!loading && !error" :image-size="64" :description="t('clients.empty')" />
        </template>
      </el-table>
    </el-card>

    <!-- 新建 / 编辑 -->
    <el-dialog
      v-model="dialogVisible"
      :title="editing ? t('clients.editTitle') : t('clients.createTitle')"
      width="560px"
      :close-on-click-modal="false"
      :close-on-press-escape="!submitting"
      :show-close="!submitting"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="120px"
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
        <el-button type="primary" :loading="submitting" @click="handleSubmit">
          {{ editing ? t('clients.save') : t('clients.create') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 明文密钥：只显示一次 -->
    <el-dialog
      v-model="secretVisible"
      :title="t('clients.secretTitle')"
      width="540px"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      @closed="clearSecret"
    >
      <el-alert
        :title="t('clients.secretOnceNote')"
        type="warning"
        show-icon
        :closable="false"
        class="mb16"
      />

      <el-descriptions :column="1" border>
        <el-descriptions-item :label="t('clients.clientId')">
          <span class="mono">{{ secretResult.clientId }}</span>
        </el-descriptions-item>
        <el-descriptions-item :label="t('clients.secret')">
          <div class="secret-row">
            <span class="mono secret-value">{{ secretResult.secret }}</span>
            <el-button
              type="primary"
              plain
              size="small"
              :loading="copying"
              @click="handleCopy"
            >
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
.toolbar-note {
  flex: 1;
  margin: 0;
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
