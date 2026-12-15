<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { approveAccessRequest, fetchAccessRequests, rejectAccessRequest } from '../../api/access'
import type { ApiRow } from '../../types/api'
import type { StatusTagMap, TableActionItem, TableColumn } from '../../types/ui'
import DataTable from '../../components/DataTable.vue'
import StatusTag from '../../components/StatusTag.vue'
import TableActions from '../../components/TableActions.vue'
import TimeText from '../../components/TimeText.vue'
import RxSkeleton from '../../components/RxSkeleton.vue'
import {
  APPROVER_SCOPES,
  approverScopeOf,
  summarizeApproverScopes,
} from '../../utils/approverScope'
import { responseErrorMessage, responseStatus } from '../../utils/error'

defineOptions({ name: 'access-requests' })

const { t } = useI18n()

/* ---------------- 待审批列表 ---------------- */
const requests = ref<ApiRow[]>([])
const loading = ref<boolean>(false)
const error = ref<string>('')

async function loadRequests() {
  loading.value = true
  error.value = ''
  try {
    requests.value = await fetchAccessRequests()
  } catch {
    error.value = t('accessRequests.loadFailed')
    requests.value = []
  } finally {
    loading.value = false
  }
}

/* ---------------- 审批范围（PRIMARY=业务审批 / FALLBACK=IT 兜底 / OTHER=其他） ---------------- */
const SCOPE_LABEL_KEYS: Record<string, string> = {
  ALL: 'accessRequests.scopeFilter.all',
  PRIMARY: 'accessRequests.approverScope.PRIMARY',
  FALLBACK: 'accessRequests.approverScope.FALLBACK',
  OTHER: 'accessRequests.approverScope.OTHER',
}

/** 列表按范围分组时的显示顺序。 */
const SCOPE_ORDER: Record<string, number> = { PRIMARY: 0, FALLBACK: 1, OTHER: 2 }

const approverScopeMap: StatusTagMap = {
  PRIMARY: { labelKey: 'accessRequests.approverScope.PRIMARY', type: 'primary' },
  FALLBACK: { labelKey: 'accessRequests.approverScope.FALLBACK', type: 'warning' },
  OTHER: { labelKey: 'accessRequests.approverScope.OTHER', type: 'info' },
}

const scopeFilter = ref<string>('ALL')
const scopeFilterOptions: string[] = ['ALL', ...APPROVER_SCOPES]
const scopeCounts = computed(() => summarizeApproverScopes(requests.value))

function scopeLabel(scope: string): string {
  const key = SCOPE_LABEL_KEYS[scope]
  return key ? t(key) : String(scope)
}

function scopeCount(scope: string): number {
  return scope === 'ALL' ? requests.value.length : scopeCounts.value[scope] || 0
}

/** 按范围分组展示（PRIMARY → FALLBACK → OTHER），组内保持后端顺序。 */
const filteredRequests = computed(() => {
  const rows =
    scopeFilter.value === 'ALL'
      ? requests.value
      : requests.value.filter((row) => approverScopeOf(row) === scopeFilter.value)
  return [...rows].sort(
    (a, b) => (SCOPE_ORDER[approverScopeOf(a)] ?? 9) - (SCOPE_ORDER[approverScopeOf(b)] ?? 9),
  )
})

/* ---------------- 批准 / 拒绝（确认框 + 备注） ---------------- */
const decisionVisible = ref<boolean>(false)
/** 'approve' | 'reject' */
const decision = ref<'approve' | 'reject'>('approve')
const decisionRow = ref<ApiRow | null>(null)
const note = ref<string>('')
const deciding = ref<boolean>(false)
const decidingId = ref<string | number | null>(null)
/** 决策失败时在对话框内保留的后端说明（全局提示之外）。 */
const decisionError = ref<string>('')
const decisionErrorHint = ref<string>('')

const decisionTitle = computed(() =>
  decision.value === 'approve' ? t('accessRequests.approveTitle') : t('accessRequests.rejectTitle'),
)

const decisionConfirmText = computed(() => {
  const row = decisionRow.value
  if (!row) return ''
  const params = { username: row.USERNAME || '-', menu: row.MENU_KEY || '-' }
  return decision.value === 'approve'
    ? t('accessRequests.confirmApprove', params)
    : t('accessRequests.confirmReject', params)
})

/* ---------------- 申请类型（GRANT=授权 / REVOKE=取消） ---------------- */
function requestTypeCode(row: ApiRow | null | undefined): string {
  return String(row?.REQUEST_TYPE || '').toUpperCase()
}

function requestTypeLabel(row: ApiRow): string {
  const code = requestTypeCode(row)
  if (code === 'GRANT') return t('accessRequests.requestType.grant')
  if (code === 'REVOKE') return t('accessRequests.requestType.revoke')
  return '-'
}

function requestTypeTag(row: ApiRow): string {
  const code = requestTypeCode(row)
  if (code === 'REVOKE') return 'danger'
  if (code === 'GRANT') return 'success'
  return 'info'
}

/* 类型列统一走 StatusTag，文案与颜色保持与原标签一致 */
const requestTypeMap: StatusTagMap = {
  GRANT: { labelKey: 'accessRequests.requestType.grant', type: 'success' },
  REVOKE: { labelKey: 'accessRequests.requestType.revoke', type: 'danger' },
}

/* DataTable 列定义；label 写 i18n key，由组件内部翻译 */
const columns: TableColumn[] = [
  { key: 'USERNAME', label: 'accessRequests.columns.username', minWidth: 140 },
  { key: 'REQUEST_TYPE', label: 'accessRequests.columns.requestType', width: 100 },
  {
    key: 'APPROVER_SCOPE',
    label: 'accessRequests.columns.approverScope',
    width: 130,
  },
  {
    key: 'SERVER_ID',
    label: 'accessRequests.columns.serverId',
    minWidth: 130,
    showOverflowTooltip: true,
  },
  {
    key: 'MENU_KEY',
    label: 'accessRequests.columns.menuKey',
    minWidth: 170,
    showOverflowTooltip: true,
  },
  {
    key: 'REASON',
    label: 'accessRequests.columns.reason',
    minWidth: 180,
    showOverflowTooltip: true,
  },
  { key: 'CREATED_AT', label: 'accessRequests.columns.createdAt', minWidth: 170 },
  {
    key: 'actions',
    label: 'accessRequests.columns.actions',
    width: 150,
    fixed: 'right',
  },
]

const decidingIsRevoke = computed(() => requestTypeCode(decisionRow.value) === 'REVOKE')

/** 操作列：批准 / 拒绝统一交给 TableActions 渲染。 */
function actionsOf(row: ApiRow): TableActionItem[] {
  const context = `${row.USERNAME || '-'} ${row.MENU_KEY || '-'}`
  return [
    {
      key: 'approve',
      labelKey: 'accessRequests.approve',
      ariaLabel: `${t('accessRequests.approve')} ${context}`,
      loading: decidingId.value === row.ID && decision.value === 'approve',
      disabled: deciding.value,
      handler: () => openDecision(row, 'approve'),
    },
    {
      key: 'reject',
      labelKey: 'accessRequests.reject',
      type: 'danger',
      ariaLabel: `${t('accessRequests.reject')} ${context}`,
      loading: decidingId.value === row.ID && decision.value === 'reject',
      disabled: deciding.value,
      handler: () => openDecision(row, 'reject'),
    },
  ]
}

function openDecision(row: ApiRow, action: 'approve' | 'reject'): void {
  decisionRow.value = row
  decision.value = action
  note.value = ''
  decisionError.value = ''
  decisionErrorHint.value = ''
  decisionVisible.value = true
}

async function submitDecision(): Promise<void> {
  const row = decisionRow.value
  if (!row) return

  const requestId = row.ID
  if (typeof requestId !== 'string' && typeof requestId !== 'number') return

  deciding.value = true
  decidingId.value = requestId
  try {
    const trimmed = note.value.trim()
    if (decision.value === 'approve') {
      await approveAccessRequest(requestId, trimmed)
      ElMessage.success(t('accessRequests.approveSuccess'))
    } else {
      await rejectAccessRequest(requestId, trimmed)
      ElMessage.success(t('accessRequests.rejectSuccess'))
    }
    decisionVisible.value = false
    await loadRequests()
  } catch (error: unknown) {
    // 全局提示由 Axios 拦截器统一展示；对话框内再保留一份说明，
    // 特别是冷却期（400）拒绝时后端 message 会给出剩余天数。
    const status = responseStatus(error)
    decisionError.value = responseErrorMessage(error) || t('accessRequests.decisionFailed')
    decisionErrorHint.value = status === 400 ? t('accessRequests.cooldownHint') : ''
  } finally {
    deciding.value = false
    decidingId.value = null
  }
}

onMounted(loadRequests)
</script>

<template>
  <div class="page-container">
    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="mb-3" />

    <RxSkeleton :loading="loading && requests.length === 0" :rows="6">
      <DataTable
        :title="t('accessRequests.title')"
        :data="filteredRequests"
        :loading="loading && requests.length > 0"
        :columns="columns"
        row-key="ID"
      >
        <template #actions>
          <span class="text-muted count">
            {{ t('accessRequests.pendingCount', { total: requests.length }) }}
          </span>
          <el-radio-group v-model="scopeFilter" size="small" class="scope-filter">
            <el-radio-button v-for="scope in scopeFilterOptions" :key="scope" :value="scope">
              {{ scopeLabel(scope) }} ({{ scopeCount(scope) }})
            </el-radio-button>
          </el-radio-group>
        </template>

        <template #cell-USERNAME="{ row }">
          <div>{{ row.USERNAME || '-' }}</div>
          <div v-if="row.ID" class="cell-sub">#{{ row.ID }}</div>
        </template>

        <template #cell-REQUEST_TYPE="{ row }">
          <StatusTag :value="requestTypeCode(row)" :map="requestTypeMap" />
        </template>

        <template #cell-APPROVER_SCOPE="{ row }">
          <StatusTag :value="approverScopeOf(row)" :map="approverScopeMap" />
        </template>

        <template #cell-SERVER_ID="{ row }">
          <span class="mono">{{ row.SERVER_ID || '-' }}</span>
        </template>

        <template #cell-MENU_KEY="{ row }">
          <span class="mono">{{ row.MENU_KEY || '-' }}</span>
        </template>

        <template #cell-REASON="{ row }">{{ row.REASON || '-' }}</template>

        <template #cell-CREATED_AT="{ row }">
          <TimeText :value="row.CREATED_AT" />
        </template>

        <template #cell-actions="{ row }">
          <TableActions :actions="actionsOf(row)" />
        </template>

        <template #empty>
          <el-empty
            v-if="!loading && !error"
            :image-size="64"
            :description="t('accessRequests.empty')"
          />
        </template>
      </DataTable>
    </RxSkeleton>

    <el-dialog
      v-model="decisionVisible"
      :title="decisionTitle"
      width="640px"
      :close-on-click-modal="false"
      :close-on-press-escape="!deciding"
      :show-close="!deciding"
    >
      <template v-if="decisionRow">
        <el-steps
          :active="1"
          finish-status="success"
          :process-status="decision === 'reject' ? 'error' : 'process'"
          align-center
          class="decision-steps"
        >
          <el-step :title="t('accessRequests.steps.submitted')" />
          <el-step :title="t('accessRequests.steps.approval')" />
          <el-step
            :title="
              decidingIsRevoke
                ? t('accessRequests.steps.revoked')
                : t('accessRequests.steps.effective')
            "
          />
        </el-steps>

        <p class="decision-confirm">{{ decisionConfirmText }}</p>

        <el-alert
          v-if="decisionError"
          :title="decisionError"
          :description="decisionErrorHint"
          type="error"
          show-icon
          :closable="false"
          class="decision-error"
        />

        <el-alert
          v-if="decision === 'approve' && decidingIsRevoke"
          :title="t('accessRequests.revokeApproveWarning')"
          type="warning"
          show-icon
          :closable="false"
          class="decision-warning"
        />

        <el-descriptions :column="1" border size="small" class="decision-meta">
          <el-descriptions-item :label="t('accessRequests.columns.username')">
            {{ decisionRow.USERNAME || '-' }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('accessRequests.columns.requestType')">
            <el-tag :type="requestTypeTag(decisionRow)" size="small" effect="plain">
              {{ requestTypeLabel(decisionRow) }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item :label="t('accessRequests.columns.approverScope')">
            <StatusTag :value="approverScopeOf(decisionRow)" :map="approverScopeMap" />
          </el-descriptions-item>
          <el-descriptions-item :label="t('accessRequests.columns.serverId')">
            <span class="mono">{{ decisionRow.SERVER_ID || '-' }}</span>
          </el-descriptions-item>
          <el-descriptions-item :label="t('accessRequests.columns.menuKey')">
            <span class="mono">{{ decisionRow.MENU_KEY || '-' }}</span>
          </el-descriptions-item>
          <el-descriptions-item :label="t('accessRequests.columns.reason')">
            {{ decisionRow.REASON || '-' }}
          </el-descriptions-item>
        </el-descriptions>

        <div class="note-label">{{ t('accessRequests.note') }}</div>
        <el-input
          v-model="note"
          type="textarea"
          :rows="3"
          maxlength="200"
          show-word-limit
          :placeholder="t('accessRequests.notePlaceholder')"
          :aria-label="t('accessRequests.note')"
          :disabled="deciding"
        />
      </template>

      <template #footer>
        <el-button :disabled="deciding" @click="decisionVisible = false">
          {{ t('common.cancel') }}
        </el-button>
        <el-button
          :type="decision === 'approve' ? 'primary' : 'danger'"
          :loading="deciding"
          @click="submitDecision"
        >
          {{ decision === 'approve' ? t('accessRequests.approve') : t('accessRequests.reject') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.cell-sub {
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}

.decision-confirm {
  margin: 0 0 12px;
  color: var(--app-text);
}

.decision-steps {
  margin-bottom: 12px;
}

.decision-meta {
  margin-bottom: 12px;
}

.decision-warning {
  margin-bottom: 12px;
}

.decision-error {
  margin-bottom: 12px;
}

.note-label {
  margin-bottom: 6px;
  color: var(--app-text-muted);
  font-size: var(--app-font-sm);
}
</style>
