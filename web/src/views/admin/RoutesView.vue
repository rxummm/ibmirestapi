<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Search } from '@element-plus/icons-vue'
import DataTable from '../../components/DataTable.vue'
import { MENU_ICONS } from '../../constants/menuIcons'
import type { IconComponent, TableColumn } from '../../types/ui'

defineOptions({ name: 'routes' })

const router = useRouter()
const { t, te } = useI18n()

const keyword = ref<string>('')

const columns: TableColumn[] = [
  { key: 'name', label: 'routes.columns.name', minWidth: 150 },
  { key: 'path', label: 'routes.columns.path', minWidth: 220, showOverflowTooltip: true },
  { key: 'titleKey', label: 'routes.columns.titleKey', minWidth: 200 },
  { key: 'cached', label: 'routes.columns.cached', width: 110, align: 'center' },
  { key: 'icon', label: 'routes.columns.icon', minWidth: 150 },
]

/** 路由表快照：只读展示注册信息，便于排查菜单/缓存配置。 */
const routes = computed(() => {
  const seen = new Set<string>()
  return router
    .getRoutes()
    .filter((item) => {
      if (seen.has(item.path)) return false
      seen.add(item.path)
      return true
    })
    .map((item) => {
      const titleKey = item.meta?.titleKey || ''
      return {
        name: item.name ? String(item.name) : '',
        path: item.path,
        titleKey,
        title: titleKey && te(titleKey) ? t(titleKey) : '',
        cached: Boolean(item.meta?.cached),
        icon: item.meta?.icon || '',
      }
    })
    .sort((a, b) => a.path.localeCompare(b.path))
})

const filteredRoutes = computed(() => {
  const query = keyword.value.trim().toLowerCase()
  if (!query) return routes.value
  return routes.value.filter((item) =>
    [item.name, item.path, item.titleKey, item.title, item.icon]
      .join(' ')
      .toLowerCase()
      .includes(query),
  )
})

function iconOf(name: string): IconComponent | null {
  return MENU_ICONS[name] || null
}
</script>

<template>
  <div class="page-container">
    <DataTable
      :title="t('routes.title')"
      :data="filteredRoutes"
      :columns="columns"
      row-key="path"
    >
      <template #toolbar>
        <el-input
          v-model="keyword"
          :placeholder="t('routes.searchPlaceholder')"
          :aria-label="t('routes.searchPlaceholder')"
          :prefix-icon="Search"
          clearable
          class="route-search"
        />
      </template>

      <template #cell-name="{ row }">
        <span class="mono">{{ row.name || '-' }}</span>
      </template>

      <template #cell-path="{ row }">
        <span class="mono">{{ row.path }}</span>
      </template>

      <template #cell-titleKey="{ row }">
        <div v-if="row.titleKey">
          <span class="mono">{{ row.titleKey }}</span>
          <div v-if="row.title" class="cell-sub">{{ row.title }}</div>
        </div>
        <span v-else>-</span>
      </template>

      <template #cell-cached="{ row }">
        <el-tag :type="row.cached ? 'success' : 'info'" size="small" effect="plain">
          {{ row.cached ? t('routes.yes') : t('routes.no') }}
        </el-tag>
      </template>

      <template #cell-icon="{ row }">
        <span v-if="row.icon" class="icon-cell">
          <el-icon v-if="iconOf(row.icon)"><component :is="iconOf(row.icon)" /></el-icon>
          <span class="mono">{{ row.icon }}</span>
        </span>
        <span v-else>-</span>
      </template>

      <template #empty>
        <el-empty :image-size="64" :description="t('routes.empty')" />
      </template>
    </DataTable>
  </div>
</template>

<style scoped>
.route-search {
  max-width: 320px;
}

.cell-sub {
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.icon-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}
</style>
