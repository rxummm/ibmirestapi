<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox, type FormInstance } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { createAccessApprover, deleteAccessApprover, fetchAccessApprovers } from '../../api/access'
import type { ApiRow } from '../../types/api'
import { useFormDraft } from '../../composables/useFormDraft'
import { useFormFeedback } from '../../composables/useFormFeedback'
import RxSkeleton from '../../components/RxSkeleton.vue'

defineOptions({ name: 'approvers' })

const { t, te } = useI18n()

const SCOPE_TYPES: string[] = ['ALL', 'ZONE', 'GROUP']

/* ---------------- 审批人列表 ---------------- */
const approvers = ref<ApiRow[]>([])
const loading = ref<boolean>(false)
const error = ref<string>('')

/** 兼容 camelCase 与数据库大写列名两种返回结构。 */
function field(row: unknown, ...names: string[]): unknown {
  const record = row !== null && typeof row === 'object' ? (row as Record<string, unknown>) : {}
  for (const name of names) {
    const value = record[name]
    if (value !== undefined && value !== null) return value
  }
  return undefined
}

function idOf(row: unknown): string | number | undefined {
  const value = field(row, 'id', 'ID')
  return typeof value === 'string' || typeof value === 'number' ? value : undefined
}

function scopeTypeOf(row: unknown): string {
  return String(field(row, 'scopeType', 'SCOPE_TYPE') ?? '').toUpperCase()
}

function scopeIdOf(row: unknown): string {
  return String(field(row, 'scopeId', 'SCOPE_ID') ?? '')
}

function usernameOf(row: unknown): string {
  return String(field(row, 'username', 'USERNAME') ?? '')
}

function remarkOf(row: unknown): string {
  return String(field(row, 'remark', 'REMARK') ?? '')
}

function rowKey(row: unknown): string {
  const id = idOf(row)
  if (id !== undefined && id !== '') return String(id)
  return `${scopeTypeOf(row)}:${scopeIdOf(row)}:${usernameOf(row)}`
}

function scopeTypeLabel(type: unknown): string {
  const value = String(type || '').toUpperCase()
  if (!value) return '-'
  const key = `approvers.scopeType.${value}`
  return te(key) ? t(key) : value
}

function scopeTypeTag(type: unknown): string {
  switch (String(type || '').toUpperCase()) {
    case 'ALL':
      return 'info'
    case 'ZONE':
      return 'warning'
    case 'GROUP':
      return 'primary'
    default:
      return 'info'
  }
}

/* ---------------- 新增对话框 ---------------- */
const dialogVisible = ref<boolean>(false)
const submitting = ref<boolean>(false)
const formRef = ref<FormInstance>()
const { shake } = useFormFeedback()

const form = reactive({
  scopeType: 'ALL',
  scopeId: '*',
  username: '',
  remark: '',
})

/* 未提交内容自动存草稿，下次打开新增对话框时恢复。 */
const draft = useFormDraft({
  form,
  scope: 'approvers:create',
  enabled: () => dialogVisible.value && !submitting.value,
})

const rules = computed(() => ({
  scopeType: [
    { required: true, message: t('approvers.validation.scopeTypeRequired'), trigger: 'change' },
  ],
  scopeId: [
    {
      validator: (_rule: unknown, value: unknown, callback: (error?: Error) => void) => {
        if (form.scopeType === 'ALL') {
          callback()
          return
        }
        if (!String(value || '').trim()) {
          callback(new Error(t('approvers.validation.scopeIdRequired')))
          return
        }
        callback()
      },
      trigger: ['blur', 'change'],
    },
  ],
  username: [
    { required: true, message: t('approvers.validation.usernameRequired'), trigger: 'blur' },
  ],
}))

const scopeIdPlaceholder = computed(() =>
  form.scopeType === 'ALL'
    ? t('approvers.scopePlaceholder.ALL')
    : t(`approvers.scopePlaceholder.${form.scopeType}`),
)

watch(
  () => form.scopeType,
  (type: string) => {
    if (type === 'ALL') {
      form.scopeId = '*'
    } else if (form.scopeId === '*') {
      form.scopeId = ''
    }
  },
)

function openCreate(): void {
  form.scopeType = 'ALL'
  form.scopeId = '*'
  form.username = ''
  form.remark = ''
  dialogVisible.value = true
  draft.restore()
  nextTick(() => formRef.value?.clearValidate())
}

async function handleSubmit(): Promise<void> {
  if (submitting.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    shake(formRef.value?.$el)
    return
  }

  submitting.value = true
  try {
    await createAccessApprover({
      scopeType: form.scopeType,
      scopeId: form.scopeType === 'ALL' ? form.scopeId.trim() || '*' : form.scopeId.trim(),
      username: form.username.trim(),
      remark: form.remark.trim(),
    })
    ElMessage.success(t('approvers.createSuccess'))
    draft.clear()
    dialogVisible.value = false
    await loadApprovers()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    submitting.value = false
  }
}

/* ---------------- 删除 ---------------- */
const deletingId = ref<string | number | null>(null)

async function handleDelete(row: ApiRow): Promise<void> {
  const id = idOf(row)
  if (id === undefined || id === null || id === '') return

  try {
    await ElMessageBox.confirm(
      t('approvers.deleteConfirm', { username: usernameOf(row) || '-' }),
      t('approvers.deleteTitle'),
      {
        confirmButtonText: t('approvers.delete'),
        cancelButtonText: t('common.cancel'),
        type: 'warning',
      },
    )
  } catch {
    return
  }

  deletingId.value = id
  try {
    await deleteAccessApprover(id)
    ElMessage.success(t('approvers.deleteSuccess'))
    await loadApprovers()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    deletingId.value = null
  }
}

/* ---------------- 加载 ---------------- */
async function loadApprovers(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    approvers.value = await fetchAccessApprovers()
  } catch {
    error.value = t('approvers.loadFailed')
    approvers.value = []
  } finally {
    loading.value = false
  }
}

onMounted(loadApprovers)
</script>

<template>
  <div class="page-container">
    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="mb-3" />

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span class="card-title">{{ t('approvers.title') }}</span>
          <div class="toolbar">
            <el-button plain :icon="Refresh" :loading="loading" @click="loadApprovers">
              {{ t('common.refresh') }}
            </el-button>
            <el-button type="primary" plain :icon="Plus" @click="openCreate">
              {{ t('approvers.add') }}
            </el-button>
          </div>
        </div>
      </template>

      <RxSkeleton :loading="loading && approvers.length === 0" :rows="6">
        <el-table
          v-loading="loading && approvers.length > 0"
          :data="approvers"
          :row-key="rowKey"
          stripe
          border
        >
          <el-table-column :label="t('approvers.columns.scopeType')" width="120">
            <template #default="{ row }">
              <el-tag :type="scopeTypeTag(scopeTypeOf(row))" size="small" effect="plain">
                {{ scopeTypeLabel(scopeTypeOf(row)) }}
              </el-tag>
            </template>
          </el-table-column>

          <el-table-column :label="t('approvers.columns.scopeId')" min-width="150">
            <template #default="{ row }">
              <span class="mono">{{ scopeIdOf(row) || '-' }}</span>
            </template>
          </el-table-column>

          <el-table-column :label="t('approvers.columns.username')" min-width="150">
            <template #default="{ row }">
              <span>{{ usernameOf(row) || '-' }}</span>
            </template>
          </el-table-column>

          <el-table-column
            :label="t('approvers.columns.remark')"
            min-width="220"
            show-overflow-tooltip
          >
            <template #default="{ row }">{{ remarkOf(row) || '-' }}</template>
          </el-table-column>

          <el-table-column :label="t('approvers.columns.actions')" width="100" fixed="right">
            <template #default="{ row }">
              <div class="table-actions">
                <el-button
                  link
                  type="danger"
                  :aria-label="`${t('approvers.delete')} ${usernameOf(row) || '-'}`"
                  :loading="deletingId === idOf(row)"
                  @click="handleDelete(row)"
                >
                  {{ t('approvers.delete') }}
                </el-button>
              </div>
            </template>
          </el-table-column>

          <template #empty>
            <el-empty
              v-if="!loading && !error"
              :image-size="64"
              :description="t('approvers.empty')"
            />
          </template>
        </el-table>
      </RxSkeleton>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="t('approvers.createTitle')"
      width="480px"
      :close-on-click-modal="false"
      :close-on-press-escape="!submitting"
      :show-close="!submitting"
    >
      <el-form
        id="approver-form"
        ref="formRef"
        :model="form"
        :rules="rules"
        :validate-on-rule-change="false"
        label-position="top"
        scroll-to-error
        @submit.prevent="handleSubmit"
      >
        <el-form-item :label="t('approvers.form.scopeType')" prop="scopeType">
          <el-select v-model="form.scopeType" class="full-width" :disabled="submitting">
            <el-option
              v-for="type in SCOPE_TYPES"
              :key="type"
              :label="scopeTypeLabel(type)"
              :value="type"
            />
          </el-select>
        </el-form-item>

        <el-form-item :label="t('approvers.form.scopeId')" prop="scopeId">
          <el-input
            v-model="form.scopeId"
            :placeholder="scopeIdPlaceholder"
            :disabled="submitting || form.scopeType === 'ALL'"
            maxlength="80"
          />
        </el-form-item>

        <el-form-item :label="t('approvers.form.username')" prop="username">
          <el-input
            v-model="form.username"
            :placeholder="t('approvers.form.usernamePlaceholder')"
            :disabled="submitting"
            maxlength="10"
          />
        </el-form-item>

        <el-form-item :label="t('approvers.form.remark')" prop="remark">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="3"
            :placeholder="t('approvers.form.remarkPlaceholder')"
            maxlength="200"
            show-word-limit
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
          form="approver-form"
          :loading="submitting"
          :disabled="submitting"
        >
          {{ t('approvers.submit') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.card-title {
  font-weight: 600;
  color: var(--app-text);
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}

.full-width {
  width: 100%;
}
</style>
