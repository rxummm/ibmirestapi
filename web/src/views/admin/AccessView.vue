<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  batchCreateAccessGrants,
  createAccessGrant,
  fetchAccessGrants,
  fetchAccessMenus,
  revokeAccessGrant,
  type AccessGrantPayload,
  type AccessMenuNode,
  type BatchAccessGrantPayload,
} from '../../api/access'
import { formatDateTime } from '../../utils/format'
import { type GrantRow } from '../../utils/accessDiff'
import { flattenMenus, menuTitle } from '../../utils/accessMenu'
import RxSkeleton from '../../components/RxSkeleton.vue'
import {
  capStatusMap,
  grantStatusMap,
  subjectTypeTag,
  useAccessLabels,
} from '../../composables/useAccessLabels'
import StatusTag from '../../components/StatusTag.vue'
import MenuTreePanel from '../../components/access/MenuTreePanel.vue'
import GrantFilterBar from '../../components/access/GrantFilterBar.vue'
import GrantDialog from '../../components/access/GrantDialog.vue'
import BatchGrantDialog from '../../components/access/BatchGrantDialog.vue'
import AccessDiffDialog from '../../components/access/AccessDiffDialog.vue'

defineOptions({ name: 'access' })

const { t, te, locale } = useI18n()
const { subjectTypeLabel } = useAccessLabels()
const router = useRouter()

function goMenus(): void {
  router.push({ name: 'menus' })
}

function goApprovers(): void {
  router.push({ name: 'approvers' })
}

/* ---------------- 菜单树 ---------------- */
const menuTree = ref<AccessMenuNode[]>([])
const menuLoading = ref<boolean>(false)
const menuError = ref<string>('')

/* ---------------- 授权列表 ---------------- */
const grants = ref<GrantRow[]>([])
const grantsLoading = ref<boolean>(false)
const grantsError = ref<string>('')
const revokingId = ref<string | number | null>(null)

/* ---------------- 筛选（前端过滤，接口不接收查询参数） ---------------- */
/** 筛选控件当前值；下拉直接生效。 */
const filters = reactive({
  subjectType: '',
  subjectId: '',
  cap: '',
  menuKey: '',
})
/** 文本条件：Enter / 查询后才生效，避免每次按键都过滤。 */
const applied = reactive({
  subjectId: '',
  menuKey: '',
})

/* ---------------- 对话框可见性 ---------------- */
const createVisible = ref<boolean>(false)
const creating = ref<boolean>(false)
const batchVisible = ref<boolean>(false)
const batchCreating = ref<boolean>(false)
const diffVisible = ref<boolean>(false)

/** 过期时间列的状态：已撤销 > 已过期 > 生效中。 */
function expiryStatus(row: GrantRow): string {
  if (String(row.STATUS || '').toUpperCase() === 'REVOKED') return 'REVOKED'
  const time = row.EXPIRY_AT ? Date.parse(String(row.EXPIRY_AT)) : NaN
  if (Number.isFinite(time) && time <= Date.now()) return 'EXPIRED'
  return 'ACTIVE'
}

function titleOf(node: AccessMenuNode | null | undefined): string {
  return menuTitle(node, t, te)
}

/* ---------------- 菜单树展开 / 查找 ---------------- */
const menuOptions = computed<AccessMenuNode[]>(() => flattenMenus(menuTree.value))
const menuTitles = computed<Map<string, string>>(
  () => new Map(menuOptions.value.map((node) => [node.menuKey, titleOf(node)])),
)

/* ---------------- 数据加载 ---------------- */
async function loadMenus(): Promise<void> {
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

async function loadGrants(): Promise<void> {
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

function refreshAll(): void {
  loadMenus()
  loadGrants()
}

/* ---------------- 筛选 ---------------- */
const filteredGrants = computed<GrantRow[]>(() => {
  const type = filters.subjectType
  const subject = applied.subjectId.trim().toLowerCase()
  const cap = filters.cap
  const menu = applied.menuKey.trim()

  return grants.value.filter((row) => {
    if (type && String(row.SUBJECT_TYPE || '').toUpperCase() !== type) return false
    if (
      subject &&
      !String(row.SUBJECT_ID || '')
        .toLowerCase()
        .includes(subject)
    )
      return false
    if (cap && String(row.CAP || '').toUpperCase() !== cap) return false
    if (menu && menu !== '*') {
      const key = String(row.MENU_KEY || '')
      // 选中父菜单时同时匹配其子节点
      if (key !== menu && !key.startsWith(`${menu}.`)) return false
    }
    return true
  })
})

/** 文本条件提交：Enter / 查询按钮。 */
function handleSearch(): void {
  applied.subjectId = filters.subjectId
  applied.menuKey = filters.menuKey
}

function handleMenuClick(data: AccessMenuNode): void {
  // 点击菜单树等同于选中该菜单：立即生效。
  filters.menuKey = data?.menuKey || ''
  applied.menuKey = filters.menuKey
}

function resetFilters(): void {
  filters.subjectType = ''
  filters.subjectId = ''
  filters.cap = ''
  filters.menuKey = ''
  applied.subjectId = ''
  applied.menuKey = ''
}

/* ---------------- 新增授权 ---------------- */
const initialMenuKey = computed<string>(() => (filters.menuKey !== '*' ? filters.menuKey : ''))

function openCreate(): void {
  createVisible.value = true
}

async function handleCreate(payload: AccessGrantPayload): Promise<void> {
  creating.value = true
  try {
    await createAccessGrant(payload)
    ElMessage.success(t('access.createSuccess'))
    createVisible.value = false
    await loadGrants()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    creating.value = false
  }
}

/* ---------------- 批量授权 ---------------- */
function openBatch(): void {
  batchVisible.value = true
}

async function handleBatchCreate(payload: BatchAccessGrantPayload): Promise<void> {
  batchCreating.value = true
  try {
    const result = await batchCreateAccessGrants(payload)
    ElMessage.success(
      t('access.batch.success', {
        count: result?.count ?? payload.subjectIds.length * payload.menuKeys.length,
      }),
    )
    batchVisible.value = false
    await loadGrants()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    batchCreating.value = false
  }
}

/* ---------------- 撤销授权 ---------------- */
async function handleRevoke(row: GrantRow): Promise<void> {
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

  const grantId = row.ID
  if (typeof grantId !== 'string' && typeof grantId !== 'number') return
  revokingId.value = grantId
  try {
    await revokeAccessGrant(grantId)
    ElMessage.success(t('access.revokeSuccess'))
    await loadGrants()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    revokingId.value = null
  }
}

/* ---------------- 授权差异 ---------------- */
function openDiff(): void {
  diffVisible.value = true
}

onMounted(() => {
  loadMenus()
  loadGrants()
})
</script>

<template>
  <div class="page-container">
    <GrantFilterBar
      v-model:subject-type="filters.subjectType"
      v-model:subject-id="filters.subjectId"
      v-model:cap="filters.cap"
      v-model:menu-key="filters.menuKey"
      :menu-loading="menuLoading"
      :grants-loading="grantsLoading"
      @reset="resetFilters"
      @search="handleSearch"
      @refresh="refreshAll"
      @create="openCreate"
      @batch="openBatch"
      @diff="openDiff"
      @menus="goMenus"
      @approvers="goApprovers"
    />

    <el-row :gutter="16">
      <el-col :xs="24" :md="8" :lg="7">
        <MenuTreePanel
          :nodes="menuTree"
          :loading="menuLoading"
          :error="menuError"
          @node-click="handleMenuClick"
        />
      </el-col>

      <el-col :xs="24" :md="16" :lg="17">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <span class="card-title">{{ t('access.grantsTitle') }}</span>
              <span class="text-muted">
                {{
                  t('access.grantsCount', { total: grants.length, shown: filteredGrants.length })
                }}
              </span>
            </div>
          </template>

          <el-alert
            v-if="grantsError"
            :title="grantsError"
            type="error"
            show-icon
            :closable="false"
            class="mb-3"
          />

          <RxSkeleton :loading="grantsLoading && grants.length === 0" :rows="6">
            <el-table
              v-loading="grantsLoading && grants.length > 0"
              :data="filteredGrants"
              row-key="ID"
              stripe
              border
            >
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
                  <StatusTag :value="row.CAP" :map="capStatusMap" />
                </template>
              </el-table-column>

              <el-table-column prop="SOURCE" :label="t('access.columns.source')" width="110" />

              <el-table-column :label="t('access.columns.status')" width="110">
                <template #default="{ row }">
                  <StatusTag :value="row.STATUS" :map="grantStatusMap" />
                </template>
              </el-table-column>

              <el-table-column
                :label="t('access.columns.reason')"
                min-width="140"
                show-overflow-tooltip
              >
                <template #default="{ row }">{{ row.REASON || '-' }}</template>
              </el-table-column>

              <el-table-column :label="t('access.columns.expiryAt')" min-width="190">
                <template #default="{ row }">
                  <div class="expiry-cell">
                    <StatusTag :value="expiryStatus(row)" :map="grantStatusMap" />
                    <span class="cell-sub">
                      {{
                        row.EXPIRY_AT
                          ? formatDateTime(row.EXPIRY_AT, locale)
                          : t('access.neverExpires')
                      }}
                    </span>
                  </div>
                </template>
              </el-table-column>

              <el-table-column :label="t('access.columns.actions')" width="100" fixed="right">
                <template #default="{ row }">
                  <div class="table-actions">
                    <el-button
                      link
                      type="danger"
                      :aria-label="`${t('access.revoke')} ${row.SUBJECT_ID || '-'} ${row.MENU_KEY || '-'}`"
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
          </RxSkeleton>
        </el-card>
      </el-col>
    </el-row>

    <GrantDialog
      v-model:visible="createVisible"
      :submitting="creating"
      :menu-options="menuOptions"
      :menu-tree="menuTree"
      :initial-menu-key="initialMenuKey"
      @submit="handleCreate"
    />

    <BatchGrantDialog
      v-model:visible="batchVisible"
      :submitting="batchCreating"
      :menu-options="menuOptions"
      :initial-subject-type="filters.subjectType || 'USER'"
      :initial-menu-keys="filters.menuKey ? [filters.menuKey] : []"
      @submit="handleBatchCreate"
    />

    <AccessDiffDialog
      v-model:visible="diffVisible"
      :grants="grants"
      :menu-titles="menuTitles"
      :initial-subject-type="filters.subjectType === 'GROUP' ? 'GROUP' : 'USER'"
      :initial-subject-id="filters.subjectId.trim()"
    />
  </div>
</template>

<style scoped>
.cell-sub {
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.card-title {
  font-weight: 600;
  color: var(--app-text);
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}

.expiry-cell {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}
</style>
