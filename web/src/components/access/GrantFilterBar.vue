<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  DataAnalysis,
  Menu,
  Plus,
  Refresh,
  RefreshLeft,
  Search,
  Tickets,
  UserFilled,
} from '@element-plus/icons-vue'
import DictSelect from '../DictSelect.vue'

/**
 * 授权列表的筛选区 + 工具栏。
 * 筛选值通过 v-model 与父组件同步，按钮只抛事件。
 */
interface Props {
  menuLoading?: boolean
  grantsLoading?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  menuLoading: false,
  grantsLoading: false,
})

const emit = defineEmits<{
  reset: []
  search: []
  refresh: []
  create: []
  batch: []
  diff: []
  menus: []
  approvers: []
}>()

const { t } = useI18n()

const subjectType = defineModel<string>('subjectType', { default: '' })
const subjectId = defineModel<string>('subjectId', { default: '' })
const cap = defineModel<string>('cap', { default: '' })
const menuKey = defineModel<string>('menuKey', { default: '' })

const loading = computed<boolean>(() => props.menuLoading || props.grantsLoading)
</script>

<template>
  <div class="search-bar">
    <DictSelect
      v-model="subjectType"
      dict="ACCESS_SUBJECT_TYPE"
      :placeholder="t('access.filterSubjectType')"
      :aria-label="t('access.filterSubjectType')"
    />
    <el-input
      v-model="subjectId"
      :placeholder="t('access.filterSubjectId')"
      :aria-label="t('access.filterSubjectId')"
      clearable
      @keyup.enter="emit('search')"
    />
    <DictSelect
      v-model="cap"
      dict="ACCESS_CAP"
      :placeholder="t('access.columns.cap')"
      :aria-label="t('access.columns.cap')"
    />
    <el-input
      v-model="menuKey"
      :placeholder="t('access.filterMenuKey')"
      :aria-label="t('access.filterMenuKey')"
      clearable
      @keyup.enter="emit('search')"
    />
    <el-button type="primary" :icon="Search" @click="emit('search')">
      {{ t('common.search') }}
    </el-button>
    <el-button :icon="RefreshLeft" @click="emit('reset')">
      {{ t('common.reset') }}
    </el-button>
    <div class="toolbar" style="margin-left: auto">
      <el-button type="primary" plain :icon="Plus" @click="emit('create')">
        {{ t('access.create') }}
      </el-button>
      <el-button type="primary" plain :icon="Tickets" @click="emit('batch')">
        {{ t('access.batch.button') }}
      </el-button>
      <el-button plain :icon="DataAnalysis" @click="emit('diff')">
        {{ t('access.diff.button') }}
      </el-button>
      <el-button plain :icon="Refresh" :loading="loading" @click="emit('refresh')">
        {{ t('common.refresh') }}
      </el-button>
      <el-button plain :icon="Menu" @click="emit('menus')">
        {{ t('menu.menus') }}
      </el-button>
      <el-button plain :icon="UserFilled" @click="emit('approvers')">
        {{ t('menu.approvers') }}
      </el-button>
    </div>
  </div>
</template>
