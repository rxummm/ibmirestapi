<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Menu,
  Plus,
  Refresh,
  RefreshLeft,
  Tickets,
  UserFilled,
} from '@element-plus/icons-vue'
import {
  batchCreateAccessGrants,
  createAccessGrant,
  fetchAccessGrants,
  fetchAccessMenus,
  revokeAccessGrant,
} from '../../api/access'
import { formatDateTime } from '../../utils/format'
import PageHeader from '../../components/PageHeader.vue'

defineOptions({ name: 'access' })

const { t, te, locale } = useI18n()
const router = useRouter()

function goMenus() {
  router.push({ name: 'menus' })
}

function goApprovers() {
  router.push({ name: 'approvers' })
}

const SUBJECT_TYPES = ['USER', 'GROUP', 'EVERYONE']
const CAPS = ['USE', 'VIEW', 'NONE']

/* ---------------- 菜单树 ---------------- */
const menuTree = ref([])
const menuLoading = ref(false)
const menuError = ref('')

/* ---------------- 授权列表 ---------------- */
const grants = ref([])
const grantsLoading = ref(false)
const grantsError = ref('')
const revokingId = ref(null)

/* ---------------- 筛选（前端过滤，接口不接收查询参数） ---------------- */
const filters = reactive({
  subjectType: '',
  subjectId: '',
  menuKey: '',
})

/* ---------------- 新增授权对话框 ---------------- */
const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref()
const menuPopoverVisible = ref(false)

const form = reactive({
  subjectType: 'USER',
  subjectId: '',
  menuKey: '',
  cap: 'USE',
  reason: '',
  expiryAt: null,
})

const rules = computed(() => ({
  subjectType: [
    { required: true, message: t('access.validation.subjectTypeRequired'), trigger: 'change' },
  ],
  subjectId: [
    { required: true, message: t('access.validation.subjectIdRequired'), trigger: 'blur' },
  ],
  menuKey: [
    {
      required: true,
      message: t('access.validation.menuKeyRequired'),
      trigger: ['blur', 'change'],
    },
  ],
  cap: [{ required: true, message: t('access.validation.capRequired'), trigger: 'change' }],
  reason: [{ required: true, message: t('access.validation.reasonRequired'), trigger: 'blur' }],
}))

/* ---------------- 批量授权对话框 ---------------- */
const batchVisible = ref(false)
const batchSubmitting = ref(false)
const batchFormRef = ref()

const batchForm = reactive({
  subjectType: 'USER',
  subjectIds: [],
  menuKeys: [],
  cap: 'USE',
  reason: '',
  expiryAt: null,
})

// 多选数组：至少一项，且忽略仅含空白的输入。
function arrayRequired(message) {
  return {
    validator: (_rule, value, callback) => {
      const items = Array.isArray(value) ? value.filter((item) => String(item).trim()) : []
      if (items.length) callback()
      else callback(new Error(message))
    },
    trigger: 'change',
  }
}

const batchRules = computed(() => ({
  subjectType: [
    { required: true, message: t('access.validation.subjectTypeRequired'), trigger: 'change' },
  ],
  subjectIds: [arrayRequired(t('access.validation.subjectIdsRequired'))],
  menuKeys: [arrayRequired(t('access.validation.menuKeysRequired'))],
  cap: [{ required: true, message: t('access.validation.capRequired'), trigger: 'change' }],
  reason: [{ required: true, message: t('access.validation.reasonRequired'), trigger: 'blur' }],
}))

/* ---------------- 翻译辅助 ---------------- */
function translated(prefix, value) {
  if (value === null || value === undefined || value === '') return '-'
  const key = `${prefix}.${value}`
  return te(key) ? t(key) : String(value)
}

function subjectTypeLabel(value) {
  return translated('access.subjectType', value)
}

function capLabel(value) {
  return translated('access.cap', value)
}

function statusLabel(value) {
  return translated('access.status', value)
}

function menuTitle(node) {
  if (node?.titleKey && te(node.titleKey)) return t(node.titleKey)
  return node?.menuKey || ''
}

/* ---------------- 标签样式（全部走 Element Plus 语义色） ---------------- */
function levelType(level) {
  const code = Number(level)
  if (code >= 2) return 'success'
  if (code === 1) return 'warning'
  return 'info'
}

function levelLabel(level) {
  const code = Number(level)
  if (code >= 2) return t('access.level.available')
  if (code === 1) return t('access.level.requiresGrant')
  return t('access.level.hidden')
}

function subjectTypeTag(type) {
  switch (String(type || '').toUpperCase()) {
    case 'USER':
      return 'primary'
    case 'GROUP':
      return 'warning'
    case 'EVERYONE':
      return 'info'
    default:
      return 'info'
  }
}

function capType(cap) {
  switch (String(cap || '').toUpperCase()) {
    case 'USE':
      return 'success'
    case 'VIEW':
      return 'warning'
    case 'NONE':
      return 'info'
    default:
      return 'info'
  }
}

function statusType(status) {
  switch (String(status || '').toUpperCase()) {
    case 'ACTIVE':
      return 'success'
    case 'REVOKED':
      return 'info'
    case 'EXPIRED':
      return 'warning'
    default:
      return 'info'
  }
}

/* ---------------- 菜单树展开 / 查找 ---------------- */
function flattenMenus(nodes, out = []) {
  for (const node of nodes || []) {
    if (node?.menuKey) out.push(node)
    if (node?.children?.length) flattenMenus(node.children, out)
  }
  return out
}

const menuOptions = computed(() => flattenMenus(menuTree.value))
const menuTitles = computed(
  () => new Map(menuOptions.value.map((node) => [node.menuKey, menuTitle(node)])),
)

/* ---------------- 数据加载 ---------------- */
async function loadMenus() {
  menuLoading.value = true
  menuError.value = ''
  try {
    menuTree.value = await fetchAccessMenus()
  } catch {
    menuError.value = t('access.menusLoadFailed')
    menuTree.value = []
  } finally {
    menuLoading.value = false
  }
}

async function loadGrants() {
  grantsLoading.value = true
  grantsError.value = ''
  try {
    grants.value = await fetchAccessGrants()
  } catch {
    grantsError.value = t('access.grantsLoadFailed')
    grants.value = []
  } finally {
    grantsLoading.value = false
  }
}

function refreshAll() {
  loadMenus()
  loadGrants()
}

/* ---------------- 筛选 ---------------- */
const filteredGrants = computed(() => {
  const type = filters.subjectType
  const subject = filters.subjectId.trim().toLowerCase()
  const menu = filters.menuKey.trim()

  return grants.value.filter((row) => {
    if (type && String(row.SUBJECT_TYPE || '').toUpperCase() !== type) return false
    if (subject && !String(row.SUBJECT_ID || '').toLowerCase().includes(subject)) return false
    if (menu && menu !== '*') {
      const key = String(row.MENU_KEY || '')
      // 选中父菜单时同时匹配其子节点
      if (key !== menu && !key.startsWith(`${menu}.`)) return false
    }
    return true
  })
})

function handleMenuClick(data) {
  filters.menuKey = data?.menuKey || ''
}

function resetFilters() {
  filters.subjectType = ''
  filters.subjectId = ''
  filters.menuKey = ''
}

/* ---------------- 新增授权 ---------------- */
function handleDialogMenuClick(data) {
  form.menuKey = data?.menuKey || ''
  menuPopoverVisible.value = false
}

function openCreate() {
  form.subjectType = 'USER'
  form.subjectId = ''
  form.menuKey = filters.menuKey !== '*' ? filters.menuKey : ''
  form.cap = 'USE'
  form.reason = ''
  form.expiryAt = null
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

async function handleCreate() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  try {
    const payload = {
      subjectType: form.subjectType,
      subjectId: form.subjectId.trim(),
      menuKey: form.menuKey.trim(),
      cap: form.cap,
      reason: form.reason.trim(),
    }
    if (form.expiryAt) {
      payload.expiryAt = new Date(form.expiryAt).toISOString()
    }

    await createAccessGrant(payload)
    ElMessage.success(t('access.createSuccess'))
    dialogVisible.value = false
    await loadGrants()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    submitting.value = false
  }
}

/* ---------------- 批量授权 ---------------- */
function openBatch() {
  batchForm.subjectType = filters.subjectType || 'USER'
  batchForm.subjectIds = []
  batchForm.menuKeys = filters.menuKey ? [filters.menuKey] : []
  batchForm.cap = 'USE'
  batchForm.reason = ''
  batchForm.expiryAt = null
  batchVisible.value = true
  nextTick(() => batchFormRef.value?.clearValidate())
}

async function handleBatchCreate() {
  const valid = await batchFormRef.value?.validate().catch(() => false)
  if (!valid) return

  const subjectIds = batchForm.subjectIds.map((id) => String(id).trim()).filter(Boolean)
  const menuKeys = batchForm.menuKeys.map((key) => String(key).trim()).filter(Boolean)

  batchSubmitting.value = true
  try {
    const payload = {
      subjectType: batchForm.subjectType,
      subjectIds,
      menuKeys,
      cap: batchForm.cap,
      reason: batchForm.reason.trim(),
    }
    if (batchForm.expiryAt) {
      payload.expiryAt = new Date(batchForm.expiryAt).toISOString()
    }

    const result = await batchCreateAccessGrants(payload)
    ElMessage.success(
      t('access.batch.success', {
        count: result?.count ?? subjectIds.length * menuKeys.length,
      }),
    )
    batchVisible.value = false
    await loadGrants()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    batchSubmitting.value = false
  }
}

/* ---------------- 撤销授权 ---------------- */
async function handleRevoke(row) {
  const subject = `${row.SUBJECT_TYPE || '-'}:${row.SUBJECT_ID || '-'}`
  try {
    await ElMessageBox.confirm(
      t('access.revokeConfirm', { subject, menu: row.MENU_KEY || '-' }),
      t('access.revokeTitle'),
      {
        confirmButtonText: t('access.revoke'),
        cancelButtonText: t('common.cancel'),
        type: 'warning',
      },
    )
  } catch {
    return
  }

  revokingId.value = row.ID
  try {
    await revokeAccessGrant(row.ID)
    ElMessage.success(t('access.revokeSuccess'))
    await loadGrants()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    revokingId.value = null
  }
}

onMounted(() => {
  loadMenus()
  loadGrants()
})
</script>

<template>
  <div class="page-container">
    <div class="search-bar">
      <el-select
        v-model="filters.subjectType"
        :placeholder="t('access.filterSubjectType')"
        :aria-label="t('access.filterSubjectType')"
        clearable
      >
        <el-option
          v-for="type in SUBJECT_TYPES"
          :key="type"
          :label="subjectTypeLabel(type)"
          :value="type"
        />
      </el-select>
      <el-input
        v-model="filters.subjectId"
        :placeholder="t('access.filterSubjectId')"
        :aria-label="t('access.filterSubjectId')"
        clearable
      />
      <el-input
        v-model="filters.menuKey"
        :placeholder="t('access.filterMenuKey')"
        :aria-label="t('access.filterMenuKey')"
        clearable
      />
      <el-button :icon="RefreshLeft" @click="resetFilters">
        {{ t('common.reset') }}
      </el-button>
      <div class="toolbar" style="margin-left: auto">
        <el-button type="primary" plain :icon="Plus" @click="openCreate">
          {{ t('access.create') }}
        </el-button>
        <el-button type="primary" plain :icon="Tickets" @click="openBatch">
          {{ t('access.batch.button') }}
        </el-button>
        <el-button
          plain
          :icon="Refresh"
          :loading="menuLoading || grantsLoading"
          @click="refreshAll"
        >
          {{ t('common.refresh') }}
        </el-button>
        <el-button plain :icon="Menu" @click="goMenus">
          {{ t('menu.menus') }}
        </el-button>
        <el-button plain :icon="UserFilled" @click="goApprovers">
          {{ t('menu.approvers') }}
        </el-button>
      </div>
    </div>

    <el-row :gutter="16">
      <el-col :xs="24" :md="8" :lg="7">
        <el-card shadow="never" class="tree-card">
          <template #header>
            <span class="card-title">{{ t('access.menuTree') }}</span>
          </template>

          <el-alert
            v-if="menuError"
            :title="menuError"
            type="error"
            show-icon
            :closable="false"
            class="mb16"
          />

          <div v-loading="menuLoading" class="tree-body">
            <el-tree
              v-if="menuTree.length"
              :data="menuTree"
              node-key="menuKey"
              :props="{ label: 'titleKey', children: 'children' }"
              :expand-on-click-node="false"
              :empty-text="t('access.menusEmpty')"
              highlight-current
              @node-click="handleMenuClick"
            >
              <template #default="{ data }">
                <span class="menu-node">
                  <span class="menu-node__title">{{ menuTitle(data) }}</span>
                  <el-tag :type="levelType(data.level)" size="small" effect="plain">
                    {{ levelLabel(data.level) }}
                  </el-tag>
                </span>
              </template>
            </el-tree>
            <el-empty
              v-else-if="!menuLoading && !menuError"
              :image-size="64"
              :description="t('access.menusEmpty')"
            />
          </div>
        </el-card>
      </el-col>

      <el-col :xs="24" :md="16" :lg="17">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <span class="card-title">{{ t('access.grantsTitle') }}</span>
              <span class="text-muted">
                {{ t('access.grantsCount', { total: grants.length, shown: filteredGrants.length }) }}
              </span>
            </div>
          </template>

          <el-alert
            v-if="grantsError"
            :title="grantsError"
            type="error"
            show-icon
            :closable="false"
            class="mb16"
          />

          <el-table v-loading="grantsLoading" :data="filteredGrants" row-key="ID" stripe border>
            <el-table-column :label="t('access.columns.subjectType')" width="110">
              <template #default="{ row }">
                <el-tag :type="subjectTypeTag(row.SUBJECT_TYPE)" size="small" effect="plain">
                  {{ subjectTypeLabel(row.SUBJECT_TYPE) }}
                </el-tag>
              </template>
            </el-table-column>

            <el-table-column
              :label="t('access.columns.subjectId')"
              min-width="120"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                <span class="mono">{{ row.SUBJECT_ID || '-' }}</span>
              </template>
            </el-table-column>

            <el-table-column :label="t('access.columns.menuKey')" min-width="170">
              <template #default="{ row }">
                <span class="mono">{{ row.MENU_KEY || '-' }}</span>
                <div v-if="menuTitles.get(row.MENU_KEY)" class="cell-sub">
                  {{ menuTitles.get(row.MENU_KEY) }}
                </div>
              </template>
            </el-table-column>

            <el-table-column :label="t('access.columns.cap')" width="110">
              <template #default="{ row }">
                <el-tag :type="capType(row.CAP)" size="small">
                  {{ capLabel(row.CAP) }}
                </el-tag>
              </template>
            </el-table-column>

            <el-table-column prop="SOURCE" :label="t('access.columns.source')" width="110" />

            <el-table-column :label="t('access.columns.status')" width="110">
              <template #default="{ row }">
                <el-tag :type="statusType(row.STATUS)" size="small" effect="plain">
                  {{ statusLabel(row.STATUS) }}
                </el-tag>
              </template>
            </el-table-column>

            <el-table-column
              :label="t('access.columns.reason')"
              min-width="140"
              show-overflow-tooltip
            >
              <template #default="{ row }">{{ row.REASON || '-' }}</template>
            </el-table-column>

            <el-table-column :label="t('access.columns.expiryAt')" min-width="160" align="right">
              <template #default="{ row }">
                {{
                  row.EXPIRY_AT
                    ? formatDateTime(row.EXPIRY_AT, locale)
                    : t('access.neverExpires')
                }}
              </template>
            </el-table-column>

            <el-table-column :label="t('access.columns.actions')" width="100" fixed="right">
              <template #default="{ row }">
                <div class="table-actions">
                  <el-button
                    link
                    type="danger"
                    :loading="revokingId === row.ID"
                    :disabled="String(row.STATUS || '').toUpperCase() === 'REVOKED'"
                    @click="handleRevoke(row)"
                  >
                    {{ t('access.revoke') }}
                  </el-button>
                </div>
              </template>
            </el-table-column>

            <template #empty>
              <el-empty
                v-if="!grantsLoading && !grantsError"
                :image-size="64"
                :description="t('access.grantsEmpty')"
              />
            </template>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-dialog
      v-model="dialogVisible"
      :title="t('access.createTitle')"
      width="520px"
      :close-on-click-modal="false"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="130px"
        @submit.prevent="handleCreate"
      >
        <el-form-item :label="t('access.dialog.subjectType')" prop="subjectType">
          <el-select v-model="form.subjectType" class="full-width" :disabled="submitting">
            <el-option
              v-for="type in SUBJECT_TYPES"
              :key="type"
              :label="subjectTypeLabel(type)"
              :value="type"
            />
          </el-select>
        </el-form-item>

        <el-form-item :label="t('access.dialog.subjectId')" prop="subjectId">
          <el-input
            v-model="form.subjectId"
            :placeholder="t('access.dialog.subjectIdPlaceholder')"
            :disabled="submitting"
          />
        </el-form-item>

        <el-form-item :label="t('access.dialog.menuKey')" prop="menuKey">
          <div class="menu-picker">
            <el-select
              v-model="form.menuKey"
              class="menu-picker__select"
              filterable
              allow-create
              default-first-option
              clearable
              :placeholder="t('access.dialog.menuKeyPlaceholder')"
              :disabled="submitting"
            >
              <el-option :label="t('access.dialog.menuAll')" value="*" />
              <el-option
                v-for="node in menuOptions"
                :key="node.menuKey"
                :label="`${menuTitle(node)} (${node.menuKey})`"
                :value="node.menuKey"
              />
            </el-select>

            <el-popover
              v-model:visible="menuPopoverVisible"
              placement="bottom-end"
              :width="320"
              trigger="click"
            >
              <template #reference>
                <el-button
                  :icon="Menu"
                  :disabled="submitting"
                  :aria-label="t('access.dialog.pickFromTree')"
                  :title="t('access.dialog.pickFromTree')"
                />
              </template>

              <el-tree
                :data="menuTree"
                node-key="menuKey"
                :props="{ label: 'titleKey', children: 'children' }"
                :expand-on-click-node="false"
                :empty-text="t('access.menusEmpty')"
                highlight-current
                @node-click="handleDialogMenuClick"
              >
                <template #default="{ data }">
                  <span class="menu-node">
                    <span class="menu-node__title">{{ menuTitle(data) }}</span>
                    <el-tag :type="levelType(data.level)" size="small" effect="plain">
                      {{ levelLabel(data.level) }}
                    </el-tag>
                  </span>
                </template>
              </el-tree>
            </el-popover>
          </div>
        </el-form-item>

        <el-form-item :label="t('access.dialog.cap')" prop="cap">
          <el-select v-model="form.cap" class="full-width" :disabled="submitting">
            <el-option v-for="cap in CAPS" :key="cap" :label="capLabel(cap)" :value="cap" />
          </el-select>
        </el-form-item>

        <el-form-item :label="t('access.dialog.reason')" prop="reason">
          <el-input
            v-model="form.reason"
            :placeholder="t('access.dialog.reasonPlaceholder')"
            maxlength="200"
            show-word-limit
            :disabled="submitting"
          />
        </el-form-item>

        <el-form-item :label="t('access.dialog.expiryAt')" prop="expiryAt">
          <el-date-picker
            v-model="form.expiryAt"
            type="datetime"
            class="full-width"
            :placeholder="t('access.dialog.expiryPlaceholder')"
            :disabled="submitting"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button :disabled="submitting" @click="dialogVisible = false">
          {{ t('common.cancel') }}
        </el-button>
        <el-button type="primary" :loading="submitting" @click="handleCreate">
          {{ t('access.submit') }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="batchVisible"
      :title="t('access.batch.title')"
      width="560px"
      :close-on-click-modal="false"
      :close-on-press-escape="!batchSubmitting"
      :show-close="!batchSubmitting"
    >
      <el-form
        ref="batchFormRef"
        v-loading="batchSubmitting"
        :model="batchForm"
        :rules="batchRules"
        label-width="130px"
        @submit.prevent="handleBatchCreate"
      >
        <el-form-item :label="t('access.dialog.subjectType')" prop="subjectType">
          <el-select v-model="batchForm.subjectType" class="full-width" :disabled="batchSubmitting">
            <el-option
              v-for="type in SUBJECT_TYPES"
              :key="type"
              :label="subjectTypeLabel(type)"
              :value="type"
            />
          </el-select>
        </el-form-item>

        <el-form-item :label="t('access.batch.subjectIds')" prop="subjectIds">
          <el-select
            v-model="batchForm.subjectIds"
            class="full-width"
            multiple
            filterable
            allow-create
            default-first-option
            :placeholder="t('access.batch.subjectIdsPlaceholder')"
            :disabled="batchSubmitting"
          />
        </el-form-item>

        <el-form-item :label="t('access.batch.menuKeys')" prop="menuKeys">
          <el-select
            v-model="batchForm.menuKeys"
            class="full-width"
            multiple
            filterable
            allow-create
            default-first-option
            :placeholder="t('access.batch.menuKeysPlaceholder')"
            :disabled="batchSubmitting"
          >
            <el-option :label="t('access.dialog.menuAll')" value="*" />
            <el-option
              v-for="node in menuOptions"
              :key="node.menuKey"
              :label="`${menuTitle(node)} (${node.menuKey})`"
              :value="node.menuKey"
            />
          </el-select>
        </el-form-item>

        <el-form-item :label="t('access.dialog.cap')" prop="cap">
          <el-select v-model="batchForm.cap" class="full-width" :disabled="batchSubmitting">
            <el-option v-for="cap in CAPS" :key="cap" :label="capLabel(cap)" :value="cap" />
          </el-select>
        </el-form-item>

        <el-form-item :label="t('access.dialog.reason')" prop="reason">
          <el-input
            v-model="batchForm.reason"
            :placeholder="t('access.dialog.reasonPlaceholder')"
            maxlength="200"
            show-word-limit
            :disabled="batchSubmitting"
          />
        </el-form-item>

        <el-form-item :label="t('access.dialog.expiryAt')" prop="expiryAt">
          <el-date-picker
            v-model="batchForm.expiryAt"
            type="datetime"
            class="full-width"
            :placeholder="t('access.dialog.expiryPlaceholder')"
            :disabled="batchSubmitting"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button :disabled="batchSubmitting" @click="batchVisible = false">
          {{ t('common.cancel') }}
        </el-button>
        <el-button type="primary" :loading="batchSubmitting" @click="handleBatchCreate">
          {{ t('access.batch.submit') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.tree-card {
  min-height: 100%;
}

.tree-body {
  min-height: 240px;
}

.menu-node {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  min-width: 0;
  padding-right: 4px;
}

.menu-node__title {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cell-sub {
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.card-title {
  font-weight: 600;
  color: var(--app-text);
}

.full-width {
  width: 100%;
}

.menu-picker {
  display: flex;
  gap: 8px;
  width: 100%;
}

.menu-picker__select {
  flex: 1;
  min-width: 0;
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}

@media (max-width: 991px) {
  .tree-card {
    margin-bottom: 16px;
  }
}
</style>
