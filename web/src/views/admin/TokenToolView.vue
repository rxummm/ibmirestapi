<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, type FormInstance } from 'element-plus'
import { MagicStick, Refresh } from '@element-plus/icons-vue'
import { fetchClients } from '../../api/clients'
import { issueToken } from '../../api/tokens'
import type { ApiRow } from '../../types/api'
import { decodeJwtPayload } from '../../utils/jwt'
import { formatDateTime, formatEpochSeconds } from '../../utils/format'
import { useFormFeedback } from '../../composables/useFormFeedback'

defineOptions({ name: 'token-tool' })

const { t, locale } = useI18n()

const clients = ref<ApiRow[]>([])
const clientsLoading = ref<boolean>(false)
const clientsError = ref<string>('')

const formRef = ref<FormInstance>()
const { shake } = useFormFeedback()
const issuing = ref<boolean>(false)
const issueError = ref<string>('')
/** 签发结果里只保留展示所需的元数据（不保存完整 token）。 */
interface IssuedTokenInfo {
  scope: string
  expiresIn: number
  tokenType: string
  expiresAt: number
}

const issued = ref<IssuedTokenInfo | null>(null)
const claims = ref<Record<string, unknown> | null>(null)

const form = reactive({
  clientId: '',
  scope: '',
})

const rules = computed(() => ({
  clientId: [{ required: true, message: t('validation.clientRequired'), trigger: 'change' }],
}))

async function loadClients(): Promise<void> {
  clientsLoading.value = true
  clientsError.value = ''
  try {
    clients.value = await fetchClients()
  } catch {
    clients.value = []
    clientsError.value = t('tokens.loadClientsFailed')
  } finally {
    clientsLoading.value = false
  }
}

function claimTags(key: string, value: unknown): string[] | null {
  if (['exp', 'iat', 'nbf'].includes(key)) return null
  let tags: string[] | null = null
  if (Array.isArray(value)) tags = value.map(String)
  else if (key === 'scope' && typeof value === 'string') {
    tags = value.split(/\s+/).filter(Boolean)
  }
  return tags && tags.length ? tags : null
}

function claimDisplay(key: string, value: unknown): string {
  if (['exp', 'iat', 'nbf'].includes(key)) return formatEpochSeconds(value, locale.value)
  let text: string
  if (Array.isArray(value)) text = value.join(', ')
  else if (value !== null && typeof value === 'object') text = JSON.stringify(value)
  else text = String(value ?? '')
  return text === '' ? '-' : text
}

const claimLabels = computed<Record<string, string>>(() => ({
  sub: t('tokens.claimSub'),
  scope: t('tokens.claimScope'),
  servers: t('tokens.claimServers'),
  exp: t('tokens.claimExp'),
  iat: t('tokens.claimIat'),
  nbf: t('tokens.claimNbf'),
  type: t('tokens.claimType'),
  iss: t('tokens.claimIssuer'),
  aud: t('tokens.claimAudience'),
  jti: t('tokens.claimJti'),
  client_id: t('tokens.claimClientId'),
}))

const claimRows = computed(() => {
  if (!claims.value) return []
  return Object.entries(claims.value).map(([key, value]) => ({
    key,
    label: claimLabels.value[key] || key,
    tags: claimTags(key, value),
    display: claimDisplay(key, value),
  }))
})

async function handleIssue(): Promise<void> {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    shake(formRef.value.$el)
    return
  }

  issuing.value = true
  issueError.value = ''
  issued.value = null
  claims.value = null

  try {
    const payload: { clientId: string; scope?: string } = { clientId: form.clientId }
    const scope = form.scope.trim()
    if (scope) payload.scope = scope

    const res = await issueToken(payload)
    const decoded = decodeJwtPayload(res.access_token)
    const expiresIn = Number(res.expires_in) || 0

    // 只保留展示所需的元数据与 claims，不保存完整 token。
    issued.value = {
      scope: res.scope || '',
      expiresIn,
      tokenType: res.token_type || 'Bearer',
      expiresAt: Date.now() + expiresIn * 1000,
    }
    claims.value = decoded
    if (!decoded) issueError.value = t('tokens.decodeFailed')
    else ElMessage.success(t('tokens.issued'))
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    issuing.value = false
  }
}

onMounted(loadClients)
</script>

<template>
  <div class="page-container">
    <el-alert
      v-if="clientsError"
      :title="clientsError"
      type="warning"
      show-icon
      :closable="false"
      class="mb-3"
    >
      <template #default>
        <el-button link type="primary" :icon="Refresh" @click="loadClients">
          {{ t('common.reload') }}
        </el-button>
      </template>
    </el-alert>

    <el-card shadow="never" class="tool-card">
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        :validate-on-rule-change="false"
        label-width="140px"
        @submit.prevent="handleIssue"
      >
        <el-form-item :label="t('tokens.client')" prop="clientId">
          <el-select
            v-model="form.clientId"
            filterable
            :loading="clientsLoading"
            :placeholder="t('tokens.clientPlaceholder')"
            :no-data-text="t('tokens.noClients')"
            class="field-full"
            :disabled="issuing"
          >
            <el-option
              v-for="client in clients"
              :key="client.clientId"
              :label="client.clientId"
              :value="client.clientId"
            />
          </el-select>
        </el-form-item>

        <el-form-item :label="t('tokens.scope')">
          <el-input
            v-model="form.scope"
            :placeholder="t('tokens.scopePlaceholder')"
            clearable
            :disabled="issuing"
          />
        </el-form-item>

        <el-form-item>
          <el-button type="primary" native-type="submit" :icon="MagicStick" :loading="issuing">
            {{ t('tokens.issue') }}
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-alert
      v-if="issueError"
      :title="issueError"
      type="warning"
      show-icon
      :closable="false"
      class="mt1"
    />

    <el-card v-if="issued" shadow="never" class="mt1">
      <template #header>{{ t('tokens.resultTitle') }}</template>

      <el-descriptions :column="2" border size="small">
        <el-descriptions-item :label="t('tokens.scope')">
          {{ issued.scope || t('common.none') }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('tokens.expiresIn')">
          {{ t('tokens.expiresInValue', { seconds: issued.expiresIn }) }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('tokens.tokenType')">
          {{ issued.tokenType }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('tokens.expiresAt')">
          {{ formatDateTime(issued.expiresAt, locale) }}
        </el-descriptions-item>
      </el-descriptions>

      <h4 class="section-title">{{ t('tokens.claims') }}</h4>
      <p class="text-muted claims-hint">{{ t('tokens.claimsHint') }}</p>

      <el-table v-if="claimRows.length" :data="claimRows" border>
        <el-table-column :label="t('tokens.claimName')" width="220">
          <template #default="{ row }">
            <span class="mono">{{ row.key }}</span>
            <span v-if="row.label !== row.key" class="claim-label">{{ row.label }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="t('tokens.claimValue')">
          <template #default="{ row }">
            <div v-if="row.tags" class="tag-list">
              <el-tag v-for="tag in row.tags" :key="tag" size="small" effect="plain">
                {{ tag }}
              </el-tag>
            </div>
            <span v-else class="mono">{{ row.display }}</span>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-else :image-size="64" :description="t('tokens.claimsEmpty')" />
    </el-card>
  </div>
</template>

<style scoped>
.tool-card {
  max-width: 760px;
}

.field-full {
  width: 100%;
}

.section-title {
  margin: 20px 0 4px;
  font-size: var(--app-font-md);
  color: var(--app-text);
}

.claims-hint {
  margin: 0 0 12px;
  font-size: var(--app-font-xs);
}

.claim-label {
  margin-left: 8px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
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
</style>
