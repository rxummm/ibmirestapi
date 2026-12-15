<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { AccessMenuNode } from '../../api/access'
import MenuTree from './MenuTree.vue'
import RxSkeleton from '../RxSkeleton.vue'

/**
 * 左侧菜单树卡片：加载 / 错误 / 空状态 + 菜单树。
 */
interface Props {
  nodes: AccessMenuNode[]
  loading?: boolean
  error?: string
}

withDefaults(defineProps<Props>(), {
  loading: false,
  error: '',
})

const emit = defineEmits<{
  'node-click': [data: AccessMenuNode]
}>()

const { t } = useI18n()

function handleNodeClick(data: AccessMenuNode): void {
  emit('node-click', data)
}
</script>

<template>
  <el-card shadow="never" class="tree-card">
    <template #header>
      <span class="card-title">{{ t('access.menuTree') }}</span>
    </template>

    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="mb-3" />

    <RxSkeleton :loading="loading && nodes.length === 0" :rows="6">
      <div v-loading="loading && nodes.length > 0" class="tree-body">
        <MenuTree
          v-if="nodes.length"
          :nodes="nodes"
          :empty-text="t('access.menusEmpty')"
          @node-click="handleNodeClick"
        />
        <el-empty
          v-else-if="!loading && !error"
          :image-size="64"
          :description="t('access.menusEmpty')"
        />
      </div>
    </RxSkeleton>
  </el-card>
</template>

<style scoped>
.tree-card {
  min-height: 100%;
}

.tree-body {
  min-height: 240px;
}

.card-title {
  font-weight: 600;
  color: var(--app-text);
}

@media (max-width: 991px) {
  .tree-card {
    margin-bottom: 12px;
  }
}
</style>
