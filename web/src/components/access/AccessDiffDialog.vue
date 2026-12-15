<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import StatusTag from '../StatusTag.vue'
import {
  computeAccessDiff,
  capCode,
  type AccessDiffRow,
  type GrantRow,
} from '../../utils/accessDiff'
import {
  DIFF_SUBJECT_TYPES,
  capStatusMap,
  useAccessLabels,
} from '../../composables/useAccessLabels'

/**
 * 授权差异对话框：按主体（个人 + 所属组）对比菜单授权，并标出覆盖 / 额外授权。
 */
interface Props {
  grants: GrantRow[]
  menuTitles: Map<string, string>
  initialSubjectType?: string
  initialSubjectId?: string
}

const props = withDefaults(defineProps<Props>(), {
  initialSubjectType: 'USER',
  initialSubjectId: '',
})

const visible = defineModel<boolean>('visible', { default: false })

const { t } = useI18n()
const { subjectTypeLabel } = useAccessLabels()

const subjectType = ref<string>('USER')
const subjectId = ref<string>('')
const groupIds = ref<string[]>([])

const subjectOptions = computed<string[]>(() => {
  const type = subjectType.value
  return [
    ...new Set(
      props.grants
        .filter((row) => String(row.SUBJECT_TYPE || '').toUpperCase() === type)
        .map((row) => String(row.SUBJECT_ID ?? ''))
        .filter(Boolean),
    ),
  ].sort()
})

const groupOptions = computed<string[]>(() =>
  [
    ...new Set(
      props.grants
        .filter((row) => String(row.SUBJECT_TYPE || '').toUpperCase() === 'GROUP')
        .map((row) => String(row.SUBJECT_ID ?? ''))
        .filter(Boolean),
    ),
  ].sort(),
)

const diffRows = computed<AccessDiffRow[]>(() =>
  computeAccessDiff({
    grants: props.grants,
    subjectType: subjectType.value,
    subjectId: subjectId.value,
    groupIds: groupIds.value,
  }),
)

watch(visible, (open) => {
  if (!open) return
  subjectType.value = props.initialSubjectType === 'GROUP' ? 'GROUP' : 'USER'
  subjectId.value = props.initialSubjectId
  groupIds.value = []
})

function handleSubjectTypeChange(): void {
  subjectId.value = ''
  groupIds.value = []
}

function diffCellStyle({ row }: { row: AccessDiffRow }): Record<string, string> {
  if (row.override) return { background: 'var(--el-color-warning-light-9)' }
  if (row.extra) return { background: 'var(--el-color-success-light-9)' }
  return {}
}
</script>

<template>
  <el-dialog v-model="visible" :title="t('access.diff.title')" width="800px">
    <div class="diff-filters">
      <el-select
        v-model="subjectType"
        class="diff-filters__type"
        :aria-label="t('access.dialog.subjectType')"
        @change="handleSubjectTypeChange"
      >
        <el-option
          v-for="type in DIFF_SUBJECT_TYPES"
          :key="type"
          :label="subjectTypeLabel(type)"
          :value="type"
        />
      </el-select>
      <el-select
        v-model="subjectId"
        class="diff-filters__id"
        filterable
        allow-create
        default-first-option
        clearable
        :placeholder="t('access.diff.subjectPlaceholder')"
      >
        <el-option v-for="id in subjectOptions" :key="id" :label="id" :value="id" />
      </el-select>
      <el-select
        v-if="subjectType === 'USER'"
        v-model="groupIds"
        class="diff-filters__groups"
        multiple
        filterable
        clearable
        collapse-tags
        :placeholder="t('access.diff.groupsPlaceholder')"
      >
        <el-option v-for="id in groupOptions" :key="id" :label="id" :value="id" />
      </el-select>
    </div>

    <p v-if="subjectType === 'USER'" class="diff-hint">{{ t('access.diff.groupsHint') }}</p>

    <el-table
      :data="diffRows"
      row-key="menuKey"
      border
      max-height="420"
      :cell-style="diffCellStyle"
      :empty-text="t('access.diff.empty')"
    >
      <el-table-column :label="t('access.diff.columns.menu')" min-width="210">
        <template #default="{ row }">
          <div class="mono">{{ row.menuKey }}</div>
          <div v-if="menuTitles.get(row.menuKey)" class="cell-sub">
            {{ menuTitles.get(row.menuKey) }}
          </div>
        </template>
      </el-table-column>

      <el-table-column :label="t('access.diff.columns.group')" width="130">
        <template #default="{ row }">
          <StatusTag v-if="row.groupCap >= 0" :value="capCode(row.groupCap)" :map="capStatusMap" />
          <span v-else class="cell-sub">{{ t('access.diff.noGrant') }}</span>
        </template>
      </el-table-column>

      <el-table-column :label="t('access.diff.columns.personal')" width="130">
        <template #default="{ row }">
          <StatusTag
            v-if="row.personalCap >= 0"
            :value="capCode(row.personalCap)"
            :map="capStatusMap"
          />
          <span v-else class="cell-sub">{{ t('access.diff.noGrant') }}</span>
        </template>
      </el-table-column>

      <el-table-column :label="t('access.diff.columns.final')" width="150">
        <template #default="{ row }">
          <StatusTag :value="capCode(row.finalLevel)" :map="capStatusMap" />
          <span class="cell-sub diff-final-value">{{ row.finalLevel }}</span>
        </template>
      </el-table-column>
    </el-table>

    <div class="diff-legend">
      <span class="diff-legend__item diff-legend__item--override">
        {{ t('access.diff.legendOverride') }}
      </span>
      <span class="diff-legend__item diff-legend__item--extra">
        {{ t('access.diff.legendExtra') }}
      </span>
    </div>

    <template #footer>
      <el-button @click="visible = false">{{ t('common.close') }}</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}

.cell-sub {
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.diff-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}

.diff-filters__type {
  width: 140px;
}

.diff-filters__id {
  width: 220px;
}

.diff-filters__groups {
  flex: 1;
  min-width: 220px;
}

.diff-hint {
  margin: 0 0 12px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.diff-final-value {
  margin-left: 6px;
}

.diff-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 12px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.diff-legend__item::before {
  display: inline-block;
  width: 10px;
  height: 10px;
  margin-right: 6px;
  border-radius: 2px;
  vertical-align: middle;
  content: '';
}

.diff-legend__item--override::before {
  background: var(--el-color-warning-light-5);
}

.diff-legend__item--extra::before {
  background: var(--el-color-success-light-5);
}
</style>
