<script setup>
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import {
  approveAccessRequest,
  fetchAccessRequests,
  rejectAccessRequest,
} from '../../api/access'
import { formatDateTime } from '../../utils/format'

defineOptions({ name: 'access-requests' })

const { t, locale } = useI18n()

/* ---------------- 待审批列表 ---------------- */
const requests = ref([])
const loading = ref(false)
const error = ref('')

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

/* ---------------- 批准 / 拒绝（确认框 + 备注） ---------------- */
const decisionVisible = ref(false)
/** 'approve' | 'reject' */
const decision = ref('approve')
const decisionRow = ref(null)
const note = ref('')
const deciding = ref(false)
const decidingId = ref(null)

const decisionTitle = computed(() =>
  decision.value === 'approve'
    ? t('accessRequests.approveTitle')
    : t('accessRequests.rejectTitle'),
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
function requestTypeCode(row) {
  return String(row?.REQUEST_TYPE || '').toUpperCase()
}

function requestTypeLabel(row) {
  const code = requestTypeCode(row)
  if (code === 'GRANT') return t('accessRequests.requestType.grant')
  if (code === 'REVOKE') return t('accessRequests.requestType.revoke')
  return '-'
}

function requestTypeTag(row) {
  const code = requestTypeCode(row)
  if (code === 'REVOKE') return 'danger'
  if (code === 'GRANT') return 'success'
  return 'info'
}

const decidingIsRevoke = computed(() => requestTypeCode(decisionRow.value) === 'REVOKE')

function openDecision(row, action) {
  decisionRow.value = row
  decision.value = action
  note.value = ''
  decisionVisible.value = true
}

async function submitDecision() {
  const row = decisionRow.value
  if (!row) return

  deciding.value = true
  decidingId.value = row.ID
  try {
    const trimmed = note.value.trim()
    if (decision.value === 'approve') {
      await approveAccessRequest(row.ID, trimmed)
      ElMessage.success(t('accessRequests.approveSuccess'))
    } else {
      await rejectAccessRequest(row.ID, trimmed)
      ElMessage.success(t('accessRequests.rejectSuccess'))
    }
    decisionVisible.value = false
    await loadRequests()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    deciding.value = false
    decidingId.value = null
  }
}

onMounted(loadRequests)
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

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span class="card-title">
            {{ t('accessRequests.title') }}
            <span class="text-muted count">
              {{ t('accessRequests.pendingCount', { total: requests.length }) }}
            </span>
          </span>
          <el-button plain :icon="Refresh" :loading="loading" @click="loadRequests">
            {{ t('common.refresh') }}
          </el-button>
        </div>
      </template>

      <el-table v-loading="loading" :data="requests" row-key="ID" stripe border>
        <el-table-column :label="t('accessRequests.columns.username')" min-width="140">
          <template #default="{ row }">
            <div>{{ row.USERNAME || '-' }}</div>
            <div v-if="row.ID" class="cell-sub">#{{ row.ID }}</div>
          </template>
        </el-table-column>

        <el-table-column :label="t('accessRequests.columns.requestType')" width="100">
          <template #default="{ row }">
            <el-tag :type="requestTypeTag(row)" size="small" effect="plain">
              {{ requestTypeLabel(row) }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column
          :label="t('accessRequests.columns.serverId')"
          min-width="130"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <span class="mono">{{ row.SERVER_ID || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column
          :label="t('accessRequests.columns.menuKey')"
          min-width="170"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <span class="mono">{{ row.MENU_KEY || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column
          :label="t('accessRequests.columns.reason')"
          min-width="180"
          show-overflow-tooltip
        >
          <template #default="{ row }">{{ row.REASON || '-' }}</template>
        </el-table-column>

        <el-table-column :label="t('accessRequests.columns.createdAt')" min-width="170">
          <template #default="{ row }">
            {{ formatDateTime(row.CREATED_AT, locale) || '-' }}
          </template>
        </el-table-column>

        <el-table-column :label="t('accessRequests.columns.actions')" width="150" fixed="right">
          <template #default="{ row }">
            <div class="table-actions">
              <el-button
                link
                type="primary"
                :loading="decidingId === row.ID && decision === 'approve'"
                :disabled="deciding"
                @click="openDecision(row, 'approve')"
              >
                {{ t('accessRequests.approve') }}
              </el-button>
              <el-button
                link
                type="danger"
                :loading="decidingId === row.ID && decision === 'reject'"
                :disabled="deciding"
                @click="openDecision(row, 'reject')"
              >
                {{ t('accessRequests.reject') }}
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty v-if="!loading && !error" :image-size="64" :description="t('accessRequests.empty')" />
        </template>
      </el-table>
    </el-card>

    <el-dialog
      v-model="decisionVisible"
      :title="decisionTitle"
      width="520px"
      :close-on-click-modal="false"
      :close-on-press-escape="!deciding"
      :show-close="!deciding"
    >
      <template v-if="decisionRow">
        <p class="decision-confirm">{{ decisionConfirmText }}</p>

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
.card-title {
  font-weight: 600;
  color: var(--app-text);
}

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

.decision-meta {
  margin-bottom: 16px;
}

.decision-warning {
  margin-bottom: 12px;
}

.note-label {
  margin-bottom: 6px;
  color: var(--app-text-muted);
  font-size: var(--app-font-sm);
}
</style>
