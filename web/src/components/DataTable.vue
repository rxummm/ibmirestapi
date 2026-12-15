<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import AppPagination from './AppPagination.vue'
import { tablePrefKey } from '../constants/storageKeys'
import { readJson, readString, writeJson, writeString } from '../utils/storage'
import { usePreferences } from '../composables/usePreferences'
import type { TableColumn } from '../types/ui'

/**
 * 统一表格壳：卡片头（标题 + actions）+ toolbar + el-table + 分页 + 空态。
 *
 * 列定义的 label 可以是 i18n key（如 'clients.clientId'），也可以是普通文本；
 * 单元格默认显示 row[key]，需要自定义时使用 cell-<key> 插槽。
 *
 * 传入 storage-key 后启用本地偏好持久化：
 * - 拖动列宽后按列 key 写入 localStorage；
 * - 行密度（默认 / 紧凑）切换并记住。
 */
interface Props {
  /** 卡片标题，留空且没有 actions 时不渲染卡片头 */
  title?: string
  /** 表格数据（后端动态行） */
  data?: Record<string, unknown>[]
  loading?: boolean
  /** 总条数；null 表示不分页 */
  total?: number | null
  /** 当前页，0 起 */
  page?: number
  /** 每页条数 */
  size?: number
  /** [{ key, label, width, minWidth, align, showOverflowTooltip, fixed }] */
  columns?: TableColumn[]
  /** 是否显示多选列 */
  selectable?: boolean
  /** 行唯一键字段，用于多选和展开状态保持 */
  rowKey?: string
  /** 本地偏好命名空间；为空时不持久化，也不显示密度切换 */
  storageKey?: string
  /** 是否显示行密度切换（需要 storageKey） */
  showDensity?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  title: '',
  data: () => [],
  loading: false,
  total: null,
  page: 0,
  size: 20,
  columns: () => [],
  selectable: false,
  rowKey: '',
  storageKey: '',
  showDensity: true,
})

const emit = defineEmits<{
  'update:page': [page: number]
  'update:size': [size: number]
  'selection-change': [rows: Record<string, unknown>[]]
  'row-click': [row: Record<string, unknown>]
}>()
const { t, te } = useI18n()
const { tableDensity, setTableDensity } = usePreferences()

/* ---------------- 行密度（持久化：表格级 + 全局用户偏好） ---------------- */
const DENSITY_DEFAULT = 'default'
const DENSITY_COMPACT = 'compact'

function prefKey(name: string): string {
  return tablePrefKey(props.storageKey, name)
}

function initialDensity(): string {
  if (!props.storageKey) return tableDensity.value
  const saved = readString(prefKey('density'))
  if (saved === DENSITY_COMPACT || saved === DENSITY_DEFAULT) return saved
  return tableDensity.value
}

const density = ref<string>(initialDensity())
const isCompact = computed<boolean>(() => density.value === DENSITY_COMPACT)
const showDensityControl = computed<boolean>(
  () => Boolean(props.storageKey) && props.showDensity,
)

function setDensity(value: string): void {
  density.value = value === DENSITY_COMPACT ? DENSITY_COMPACT : DENSITY_DEFAULT
  if (props.storageKey) writeString(prefKey('density'), density.value)
  // 同步为全局偏好（会写入后端 /api/v1/user/preferences 的 tableDensity）。
  setTableDensity(density.value)
}

// 登录后从后端恢复的密度会更新全局偏好；没有表格级设置时跟随它。
watch(tableDensity, (value: string) => {
  if (props.storageKey && readString(prefKey('density'))) return
  density.value = value
})

/* ---------------- 列宽（拖动后持久化） ---------------- */
const savedWidths = ref<Record<string, number>>(
  props.storageKey ? readJson<Record<string, number>>(prefKey('widths'), {}) : {},
)

function savedWidthOf(key: string): number {
  const width = Number(savedWidths.value?.[key])
  return Number.isFinite(width) && width > 0 ? Math.round(width) : 0
}

/** 有保存过的列宽时优先使用它（width 优先于 min-width，所以清掉 minWidth）。 */
const effectiveColumns = computed<TableColumn[]>(() =>
  props.columns.map((column) => {
    const width = savedWidthOf(column.key)
    if (!width) return column
    return { ...column, width, minWidth: undefined }
  }),
)

/** el-table 表头拖动回调里我们只用到这两个字段。 */
interface DraggableColumn {
  columnKey?: string
  property?: string
}

function handleHeaderDragend(
  newWidth: number,
  oldWidth: number,
  column: DraggableColumn,
): void {
  if (!props.storageKey) return
  const key = column?.columnKey || column?.property
  if (!key) return
  const width = Math.round(Number(newWidth))
  if (!Number.isFinite(width) || width <= 0) return

  const widths = { ...(savedWidths.value || {}), [key]: width }
  savedWidths.value = widths
  writeJson(prefKey('widths'), widths)
}

/** label 是已存在的 i18n key 时翻译，否则按原文显示 */
function resolveLabel(label?: string): string {
  if (!label) return ''
  return te(label) ? t(label) : label
}

function handleSelectionChange(rows: Record<string, unknown>[]): void {
  emit('selection-change', rows)
}

function handleRowClick(row: Record<string, unknown>): void {
  emit('row-click', row)
}
</script>

<template>
  <el-card
    shadow="never"
    class="data-table"
    :class="{ 'data-table--compact': isCompact }"
  >
    <template v-if="title || $slots.actions || showDensityControl" #header>
      <div class="card-header">
        <span class="data-table__title">{{ title }}</span>
        <div class="header-actions">
          <div
            v-if="showDensityControl"
            class="density-toggle"
            role="group"
            :aria-label="t('table.density')"
          >
            <button
              type="button"
              class="density-toggle__btn"
              :class="{ 'is-active': !isCompact }"
              :aria-pressed="!isCompact"
              @click="setDensity(DENSITY_DEFAULT)"
            >
              {{ t('table.densityDefault') }}
            </button>
            <button
              type="button"
              class="density-toggle__btn"
              :class="{ 'is-active': isCompact }"
              :aria-pressed="isCompact"
              @click="setDensity(DENSITY_COMPACT)"
            >
              {{ t('table.densityCompact') }}
            </button>
          </div>
          <slot name="actions" />
        </div>
      </div>
    </template>

    <div v-if="$slots.toolbar" class="data-table__toolbar">
      <slot name="toolbar" />
    </div>

    <el-table
      v-loading="loading"
      :data="data"
      :row-key="rowKey || undefined"
      :size="isCompact ? 'small' : 'default'"
      stripe
      border
      @selection-change="handleSelectionChange"
      @row-click="handleRowClick"
      @header-dragend="handleHeaderDragend"
    >
      <el-table-column v-if="$slots.expand" type="expand">
        <template #default="{ row }">
          <slot name="expand" :row="row" />
        </template>
      </el-table-column>

      <el-table-column v-if="selectable" type="selection" width="48" />

      <el-table-column
        v-for="column in effectiveColumns"
        :key="column.key"
        :prop="column.key"
        :column-key="column.key"
        :label="resolveLabel(column.label)"
        :width="column.width"
        :min-width="column.minWidth"
        :align="column.align || 'left'"
        :show-overflow-tooltip="column.showOverflowTooltip"
        :fixed="column.fixed"
      >
        <template #default="{ row, $index }">
          <slot
            :name="`cell-${column.key}`"
            :row="row"
            :value="row[column.key]"
            :index="$index"
          >
            {{ row[column.key] }}
          </slot>
        </template>
      </el-table-column>

      <template #empty>
        <slot name="empty">
          <el-empty :image-size="64" :description="t('common.noData')" />
        </slot>
      </template>
    </el-table>

    <div v-if="total !== null && total > 0" class="data-table__footer">
      <AppPagination
        :total="total"
        :page="page"
        :size="size"
        @update:page="emit('update:page', $event)"
        @update:size="emit('update:size', $event)"
      />
    </div>
  </el-card>
</template>

<style scoped>
.data-table {
  width: 100%;
}

.data-table__title {
  color: var(--app-text);
  font-size: var(--app-font-lg);
  font-weight: 600;
}

.data-table__toolbar {
  margin-bottom: var(--app-space-2);
}

.data-table__footer {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--app-space-2);
}

.density-toggle {
  display: inline-flex;
  overflow: hidden;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-sm);
}

.density-toggle__btn {
  padding: 3px 10px;
  border: 0;
  background: var(--app-card-bg);
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
  line-height: 18px;
  cursor: pointer;
  transition: background 0.15s, color 0.15s;
}

.density-toggle__btn + .density-toggle__btn {
  border-left: 1px solid var(--app-border);
}

.density-toggle__btn:hover {
  color: var(--app-primary);
}

.density-toggle__btn.is-active {
  background: var(--app-primary-soft);
  color: var(--app-primary);
  font-weight: 600;
}

.data-table--compact :deep(.el-table .cell) {
  line-height: 18px;
}

.data-table--compact :deep(.el-table td.el-table__cell) {
  padding: 2px 0;
}

.data-table--compact :deep(.el-table th.el-table__cell) {
  padding: 4px 0;
}
</style>
