<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import {
  createAdminServer,
  deleteAdminServer,
  fetchAdminServers,
  updateAdminServer,
} from '../../api/servers'
import PageHeader from '../../components/PageHeader.vue'

defineOptions({ name: 'servers' })

const { t } = useI18n()
const route = useRoute()
const router = useRouter()

const servers = ref([])
const loading = ref(false)
const error = ref('')
const keyword = ref('')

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
function uniqueValues(field) {
  const values = new Set()
  for (const row of servers.value) {
    for (const value of row?.[field] || []) {
      if (value) values.add(String(value))
    }
  }
  return [...values].sort()
}

const capabilityOptions = computed(() => uniqueValues('capabilities'))
const tableOptions = computed(() => uniqueValues('allowedTables'))

async function loadServers() {
  loading.value = true
  error.value = ''
  try {
    servers.value = await fetchAdminServers()
  } catch {
    error.value = t('server.loadFailed')
    servers.value = []
  } finally {
    loading.value = false
  }
}

/* ---------------- 筛选状态同步到 URL ---------------- */
function applyQuery() {
  keyword.value = typeof route.query.keyword === 'string' ? route.query.keyword : ''
}

watch(keyword, () => {
  const query = { ...route.query }
  if (keyword.value.trim()) query.keyword = keyword.value.trim()
  else delete query.keyword
  router.replace({ query }).catch(() => {})
})

/* ---------------- 新建 / 编辑对话框 ---------------- */
const dialogVisible = ref(false)
const editing = ref(false)
const submitting = ref(false)
const formRef = ref()
const originalJdbcUrl = ref('')

const form = reactive({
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

const rules = computed(() => ({
  serverId: [
    { required: true, message: t('server.validation.serverIdRequired'), trigger: 'blur' },
  ],
}))

function resetForm() {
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

function openCreate() {
  editing.value = false
  originalJdbcUrl.value = ''
  resetForm()
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row) {
  editing.value = true
  originalJdbcUrl.value = row.jdbcUrl || ''
  Object.assign(form, {
    serverId: row.serverId || '',
    description: row.description || '',
    host: row.host || '',
    defaultLibrary: row.defaultLibrary || '',
    mock: row.mock === true,
    poolSize: Number(row.poolSize) || 3,
    capabilities: [...(row.capabilities || [])],
    allowedTables: [...(row.allowedTables || [])],
    jdbcUrl: row.jdbcUrl || '',
  })
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function normalizeList(values) {
  return (values || []).map((value) => String(value).trim()).filter(Boolean)
}

function payloadOf() {
  const payload = {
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

async function handleSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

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
const deletingId = ref('')

async function handleDelete(row) {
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

  deletingId.value = row.serverId
  try {
    const result = await deleteAdminServer(row.serverId)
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

    <div class="search-bar">
      <el-input
        v-model="keyword"
        :placeholder="t('server.filterKeyword')"
        :aria-label="t('server.filterKeyword')"
        clearable
      />
    </div>

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span>{{ t('menu.servers') }}</span>
          <div class="toolbar">
            <el-button plain :icon="Refresh" :loading="loading" @click="loadServers">
              {{ t('common.refresh') }}
            </el-button>
            <el-button type="primary" plain :icon="Plus" @click="openCreate">
              {{ t('server.create') }}
            </el-button>
          </div>
        </div>
      </template>
      <el-table v-loading="loading" :data="filteredServers" row-key="serverId" stripe border>
        <el-table-column type="expand">
          <template #default="{ row }">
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
                  <el-tag :type="row.mock ? 'warning' : 'success'" size="small">
                    {{ row.mock ? t('server.mock') : t('server.real') }}
                  </el-tag>
                </el-descriptions-item>
                <el-descriptions-item
                  v-if="row.jdbcUrl"
                  :label="t('server.jdbcUrl')"
                  :span="2"
                >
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
        </el-table-column>

        <el-table-column :label="t('server.id')" min-width="140">
          <template #default="{ row }">
            <span class="mono">{{ row.serverId }}</span>
          </template>
        </el-table-column>

        <el-table-column :label="t('server.descriptionLabel')" min-width="180">
          <template #default="{ row }">
            {{ row.description || t('server.noDescription') }}
          </template>
        </el-table-column>

        <el-table-column :label="t('server.mode')" width="120">
          <template #default="{ row }">
            <el-tag :type="row.mock ? 'warning' : 'success'" size="small">
              {{ row.mock ? t('server.mock') : t('server.real') }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column
          prop="host"
          :label="t('server.host')"
          min-width="160"
          show-overflow-tooltip
        />

        <el-table-column :label="t('server.capabilities')" min-width="200">
          <template #default="{ row }">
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
        </el-table-column>

        <el-table-column :label="t('server.columns.actions')" width="160" fixed="right">
          <template #default="{ row }">
            <div class="table-actions">
              <el-button link type="primary" @click="openEdit(row)">
                {{ t('server.edit') }}
              </el-button>
              <el-button
                link
                type="danger"
                :loading="deletingId === row.serverId"
                @click="handleDelete(row)"
              >
                {{ t('server.delete') }}
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty
            v-if="!loading && !error"
            :image-size="64"
            :description="keyword ? t('server.noMatch') : t('server.empty')"
          />
        </template>
      </el-table>
    </el-card>

    <!-- 新建 / 编辑 -->
    <el-dialog
      v-model="dialogVisible"
      :title="editing ? t('server.editTitle') : t('server.createTitle')"
      width="600px"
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
            <el-option
              v-for="item in capabilityOptions"
              :key="item"
              :label="item"
              :value="item"
            />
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
        <el-button type="primary" :loading="submitting" @click="handleSubmit">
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
