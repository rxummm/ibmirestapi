<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox, type FormInstance } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import {
  createAccessMenu,
  deleteAccessMenu,
  fetchAccessMenus,
  updateAccessMenu,
  type AccessMenuNode,
} from '../../api/access'
import IconPicker from '../../components/IconPicker.vue'
import { MENU_ZONES, menuZoneCode } from '../../utils/menuZone'
import { responseErrorMessage } from '../../utils/error'
import { useFormDraft } from '../../composables/useFormDraft'
import { useFormFeedback } from '../../composables/useFormFeedback'
import RxSkeleton from '../../components/RxSkeleton.vue'

defineOptions({ name: 'menus' })

const { t, te } = useI18n()

/* ---------------- 菜单树 ---------------- */
const menuTree = ref<AccessMenuNode[]>([])
const tableKey = ref<number>(0)
const loading = ref<boolean>(false)
const error = ref<string>('')

/**
 * 后端菜单节点以 camelCase 返回；这里兼容大写列名的写法，
 * 以便管理接口与授权接口返回结构不一致时页面仍可展示。
 */
function field(row: unknown, ...names: string[]): unknown {
  const record = row !== null && typeof row === 'object' ? (row as Record<string, unknown>) : {}
  for (const name of names) {
    const value = record[name]
    if (value !== undefined && value !== null) return value
  }
  return undefined
}

function menuKeyOf(row: unknown): string {
  return String(field(row, 'menuKey', 'MENU_KEY') ?? '')
}

function titleKeyOf(row: unknown): string {
  return String(field(row, 'titleKey', 'TITLE_KEY') ?? '')
}

function parentKeyOf(row: unknown): unknown {
  return field(row, 'parentKey', 'PARENT_KEY') ?? ''
}

function pathOf(row: unknown): unknown {
  return field(row, 'path', 'PATH')
}

function iconOf(row: unknown): unknown {
  return field(row, 'icon', 'ICON')
}

function sortNoOf(row: unknown): unknown {
  return field(row, 'sortNo', 'SORT_NO')
}

function zoneCodeOf(row: unknown): string {
  return menuZoneCode(field(row, 'zone', 'ZONE'))
}

function zoneLabel(code: unknown): string {
  const value = menuZoneCode(code)
  if (!value) return t('menus.zone.none')
  const key = `menus.zone.${value}`
  return te(key) ? t(key) : value
}

function zoneTagType(code: unknown): string {
  switch (menuZoneCode(code)) {
    case 'PUBLIC':
      return 'success'
    case 'WORK':
      return 'primary'
    case 'OPS':
      return 'warning'
    default:
      return 'info'
  }
}

function zoneOptionLabel(zone: string): string {
  return zone === 'OPS' ? t('menus.zone.opsNotRecommended') : zoneLabel(zone)
}

function levelOf(row: unknown): unknown {
  return field(row, 'level', 'LEVEL')
}

function menuTitle(row: unknown): string {
  const key = titleKeyOf(row)
  if (key && te(key)) return t(key)
  return key || menuKeyOf(row) || '-'
}

function levelType(level: unknown): string {
  const code = Number(level)
  if (code >= 2) return 'success'
  if (code === 1) return 'warning'
  return 'info'
}

function levelLabel(level: unknown): string {
  if (level === undefined) return '-'
  const code = Number(level)
  if (code >= 2) return t('access.level.available')
  if (code === 1) return t('access.level.requiresGrant')
  return t('access.level.hidden')
}

function flattenMenus(
  nodes: AccessMenuNode[] | undefined,
  out: AccessMenuNode[] = [],
): AccessMenuNode[] {
  for (const node of nodes || []) {
    out.push(node)
    if (node?.children?.length) flattenMenus(node.children, out)
  }
  return out
}

const flatMenus = computed<AccessMenuNode[]>(() => flattenMenus(menuTree.value))

/** 后端树节点可能不带 parentKey，用树结构补出父级。 */
const parentMap = computed<Map<string, string>>(() => {
  const map = new Map<string, string>()
  const walk = (nodes: AccessMenuNode[] | undefined, parentKey = ''): void => {
    for (const node of nodes || []) {
      const key = menuKeyOf(node)
      if (key) map.set(key, parentKey)
      walk(node.children, key)
    }
  }
  walk(menuTree.value)
  return map
})

function parentOf(row: unknown): string {
  const explicit = parentKeyOf(row)
  if (explicit) return String(explicit)
  return parentMap.value.get(menuKeyOf(row)) || ''
}

function findNode(nodes: AccessMenuNode[] | undefined, key: string): AccessMenuNode | null {
  for (const node of nodes || []) {
    if (menuKeyOf(node) === key) return node
    const found = findNode(node.children, key)
    if (found) return found
  }
  return null
}

function collectKeys(node: unknown, keys: Set<string>): Set<string> {
  const key = menuKeyOf(node)
  if (key) keys.add(key)
  const children = field(node, 'children')
  if (Array.isArray(children)) {
    for (const child of children) collectKeys(child, keys)
  }
  return keys
}

/* ---------------- 新增 / 编辑对话框 ---------------- */
const dialogVisible = ref<boolean>(false)
const editing = ref<boolean>(false)
const submitting = ref<boolean>(false)
const submitError = ref<string>('')
const formRef = ref<FormInstance>()
const { shake } = useFormFeedback()

const form = reactive({
  menuKey: '',
  parentKey: '',
  titleKey: '',
  path: '',
  icon: '',
  sortNo: 0,
  zone: 'WORK',
})

/* 未提交内容按「表单 + ID」存草稿：新增一份，编辑时每条菜单一份。 */
const draftScope = ref<string>('')
const draft = useFormDraft({
  form,
  scope: () => draftScope.value,
  enabled: () => dialogVisible.value && !submitting.value,
})

const rules = computed(() => ({
  menuKey: [{ required: true, message: t('menus.validation.menuKeyRequired'), trigger: 'blur' }],
  titleKey: [{ required: true, message: t('menus.validation.titleKeyRequired'), trigger: 'blur' }],
}))

/** 上级菜单候选：编辑时排除自身及其子孙，避免形成环。 */
const parentOptions = computed(() => {
  const blocked = new Set<string>()
  if (editing.value && form.menuKey) {
    const node = findNode(menuTree.value, form.menuKey)
    if (node) collectKeys(node, blocked)
  }
  return flatMenus.value
    .filter((node) => !blocked.has(menuKeyOf(node)))
    .map((node) => ({
      value: menuKeyOf(node),
      label: `${menuTitle(node)} (${menuKeyOf(node)})`,
    }))
})

/** 上级菜单所在区域；父子 ZONE 必须一致，后端会校验。 */
const parentZone = computed(() => {
  if (!form.parentKey) return ''
  const node = findNode(menuTree.value, form.parentKey)
  return node ? zoneCodeOf(node) : ''
})

const zoneMismatch = computed(() =>
  Boolean(parentZone.value && form.zone && parentZone.value !== form.zone),
)

/** 保留历史数据里的非标准 ZONE，避免编辑时被静默改写。 */
const zoneOptions = computed(() => {
  const current = menuZoneCode(form.zone)
  return current && !MENU_ZONES.includes(current) ? [...MENU_ZONES, current] : MENU_ZONES
})

function openCreate(): void {
  editing.value = false
  submitError.value = ''
  draftScope.value = 'menus:create'
  Object.assign(form, {
    menuKey: '',
    parentKey: '',
    titleKey: '',
    path: '',
    icon: '',
    sortNo: 0,
    zone: 'WORK',
  })
  dialogVisible.value = true
  draft.restore()
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: AccessMenuNode): void {
  editing.value = true
  submitError.value = ''
  draftScope.value = `menus:edit:${menuKeyOf(row)}`
  Object.assign(form, {
    menuKey: menuKeyOf(row),
    parentKey: parentOf(row),
    titleKey: titleKeyOf(row),
    path: String(pathOf(row) ?? ''),
    icon: String(iconOf(row) ?? ''),
    sortNo: Number(sortNoOf(row) ?? 0) || 0,
    zone: zoneCodeOf(row) || 'WORK',
  })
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
    const payload = {
      parentKey: form.parentKey || null,
      titleKey: form.titleKey.trim(),
      path: form.path.trim() || null,
      icon: form.icon.trim() || null,
      sortNo: Number(form.sortNo) || 0,
      zone: form.zone || null,
    }

    if (editing.value) {
      await updateAccessMenu(form.menuKey, payload)
      ElMessage.success(t('menus.updateSuccess'))
    } else {
      await createAccessMenu({ ...payload, menuKey: form.menuKey.trim() })
      ElMessage.success(t('menus.createSuccess'))
    }

    draft.clear()
    dialogVisible.value = false
    await loadMenus()
  } catch (error: unknown) {
    // 全局提示由 Axios 拦截器展示；对话框内保留后端 message（如父子 ZONE 不一致）。
    submitError.value = responseErrorMessage(error) || t('menus.submitFailed')
  } finally {
    submitting.value = false
  }
}

/* ---------------- 删除 ---------------- */
const deletingKey = ref<string>('')

async function handleDelete(row: AccessMenuNode): Promise<void> {
  const key = menuKeyOf(row)
  if (!key) return

  try {
    await ElMessageBox.confirm(
      t('menus.deleteConfirm', { menu: `${menuTitle(row)} (${key})` }),
      t('menus.deleteTitle'),
      {
        confirmButtonText: t('menus.delete'),
        cancelButtonText: t('common.cancel'),
        type: 'warning',
      },
    )
  } catch {
    return
  }

  deletingKey.value = key
  try {
    await deleteAccessMenu(key)
    ElMessage.success(t('menus.deleteSuccess'))
    await loadMenus()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    deletingKey.value = ''
  }
}

/* ---------------- 加载 ---------------- */
async function loadMenus(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    menuTree.value = await fetchAccessMenus()
    // 数据异步到达后重建表格，default-expand-all 才会作用于新数据。
    tableKey.value += 1
  } catch {
    error.value = t('menus.loadFailed')
    menuTree.value = []
  } finally {
    loading.value = false
  }
}

onMounted(loadMenus)
</script>

<template>
  <div class="page-container">
    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="mb-3" />

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span class="card-title">{{ t('menus.title') }}</span>
          <div class="toolbar">
            <el-button plain :icon="Refresh" :loading="loading" @click="loadMenus">
              {{ t('common.refresh') }}
            </el-button>
            <el-button type="primary" plain :icon="Plus" @click="openCreate">
              {{ t('menus.add') }}
            </el-button>
          </div>
        </div>
      </template>

      <RxSkeleton :loading="loading && menuTree.length === 0" :rows="6">
        <el-table
          :key="tableKey"
          v-loading="loading && menuTree.length > 0"
          :data="menuTree"
          :row-key="menuKeyOf"
          :tree-props="{ children: 'children' }"
          default-expand-all
          stripe
          border
        >
          <el-table-column :label="t('menus.columns.title')" min-width="220">
            <template #default="{ row }">
              <span class="menu-title">{{ menuTitle(row) }}</span>
            </template>
          </el-table-column>

          <el-table-column :label="t('menus.columns.menuKey')" min-width="160">
            <template #default="{ row }">
              <span class="mono">{{ menuKeyOf(row) || '-' }}</span>
            </template>
          </el-table-column>

          <el-table-column :label="t('menus.columns.level')" width="110">
            <template #default="{ row }">
              <el-tag :type="levelType(levelOf(row))" size="small" effect="plain">
                {{ levelLabel(levelOf(row)) }}
              </el-tag>
            </template>
          </el-table-column>

          <el-table-column :label="t('menus.columns.zone')" width="120">
            <template #default="{ row }">
              <el-tag :type="zoneTagType(zoneCodeOf(row))" size="small" effect="plain">
                {{ zoneLabel(zoneCodeOf(row)) }}
              </el-tag>
            </template>
          </el-table-column>

          <el-table-column :label="t('menus.columns.path')" min-width="160" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="mono">{{ pathOf(row) || '-' }}</span>
            </template>
          </el-table-column>

          <el-table-column :label="t('menus.columns.sortNo')" width="90" align="right">
            <template #default="{ row }">
              {{ sortNoOf(row) ?? '-' }}
            </template>
          </el-table-column>

          <el-table-column :label="t('menus.columns.actions')" width="140" fixed="right">
            <template #default="{ row }">
              <div class="table-actions">
                <el-button
                  link
                  type="primary"
                  :aria-label="`${t('menus.edit')} ${menuKeyOf(row)}`"
                  @click="openEdit(row)"
                >
                  {{ t('menus.edit') }}
                </el-button>
                <el-button
                  link
                  type="danger"
                  :aria-label="`${t('menus.delete')} ${menuKeyOf(row)}`"
                  :loading="deletingKey === menuKeyOf(row)"
                  @click="handleDelete(row)"
                >
                  {{ t('menus.delete') }}
                </el-button>
              </div>
            </template>
          </el-table-column>

          <template #empty>
            <el-empty v-if="!loading && !error" :image-size="64" :description="t('menus.empty')" />
          </template>
        </el-table>
      </RxSkeleton>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="editing ? t('menus.editTitle') : t('menus.createTitle')"
      width="640px"
      :close-on-click-modal="false"
      :close-on-press-escape="!submitting"
      :show-close="!submitting"
    >
      <el-form
        id="menu-form"
        ref="formRef"
        :model="form"
        :rules="rules"
        :validate-on-rule-change="false"
        label-position="top"
        scroll-to-error
        @submit.prevent="handleSubmit"
      >
        <el-alert
          v-if="submitError"
          :title="submitError"
          type="error"
          show-icon
          :closable="false"
          class="mb-3"
        />

        <el-form-item :label="t('menus.form.menuKey')" prop="menuKey">
          <el-input
            v-model="form.menuKey"
            :placeholder="t('menus.form.menuKeyPlaceholder')"
            :disabled="editing || submitting"
            maxlength="60"
          />
        </el-form-item>

        <el-form-item :label="t('menus.form.parentKey')" prop="parentKey">
          <el-select
            v-model="form.parentKey"
            class="full-width"
            filterable
            clearable
            :placeholder="t('menus.form.parentKeyPlaceholder')"
            :disabled="submitting"
          >
            <el-option
              v-for="option in parentOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </el-form-item>

        <el-form-item :label="t('menus.form.titleKey')" prop="titleKey">
          <el-input
            v-model="form.titleKey"
            :placeholder="t('menus.form.titleKeyPlaceholder')"
            :disabled="submitting"
            maxlength="120"
          />
        </el-form-item>

        <el-form-item :label="t('menus.form.path')" prop="path">
          <el-input
            v-model="form.path"
            :placeholder="t('menus.form.pathPlaceholder')"
            :disabled="submitting"
            maxlength="120"
          />
        </el-form-item>

        <el-form-item :label="t('menus.form.icon')" prop="icon">
          <IconPicker v-model="form.icon" :disabled="submitting" />
        </el-form-item>

        <el-form-item :label="t('menus.form.sortNo')" prop="sortNo">
          <el-input-number
            v-model="form.sortNo"
            class="full-width"
            :min="0"
            controls-position="right"
            :disabled="submitting"
          />
        </el-form-item>

        <el-form-item :label="t('menus.form.zone')" prop="zone">
          <el-select
            v-model="form.zone"
            class="full-width"
            :placeholder="t('menus.form.zonePlaceholder')"
            :disabled="submitting"
          >
            <el-option
              v-for="zone in zoneOptions"
              :key="zone"
              :label="zoneOptionLabel(zone)"
              :value="zone"
            />
          </el-select>
          <div v-if="form.zone === 'OPS'" class="form-hint">
            {{ t('menus.zone.opsWarning') }}
          </div>
          <div v-if="zoneMismatch" class="form-hint form-hint--warning">
            {{ t('menus.zone.parentMismatch', { zone: zoneLabel(parentZone) }) }}
          </div>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button :disabled="submitting" @click="dialogVisible = false">
          {{ t('common.cancel') }}
        </el-button>
        <el-button
          type="primary"
          native-type="submit"
          form="menu-form"
          :loading="submitting"
          :disabled="submitting"
        >
          {{ t('menus.submit') }}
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

.menu-title {
  display: inline;
  vertical-align: middle;
  color: var(--app-text);
}

.cell-sub {
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}

.full-width {
  width: 100%;
}

.form-hint {
  margin-top: 4px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
  line-height: 1.4;
}

.form-hint--warning {
  color: var(--app-warning);
}
</style>
