<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { AccessMenuNode } from '../../api/access'
import { menuTitle } from '../../utils/accessMenu'
import { levelType, useAccessLabels } from '../../composables/useAccessLabels'

/**
 * 菜单树（纯展示）：标题 + 级别标签，点击节点把数据抛给父组件。
 * 左侧面板与授权对话框的选择弹层共用。
 */
interface Props {
  nodes: AccessMenuNode[]
  emptyText?: string
}

withDefaults(defineProps<Props>(), {
  emptyText: '',
})

const emit = defineEmits<{
  'node-click': [data: AccessMenuNode]
}>()

const { t, te } = useI18n()
const { levelLabel } = useAccessLabels()

function titleOf(node: AccessMenuNode | null | undefined): string {
  return menuTitle(node, t, te)
}

function handleNodeClick(data: AccessMenuNode): void {
  emit('node-click', data)
}
</script>

<template>
  <el-tree
    v-if="nodes.length"
    :data="nodes"
    node-key="menuKey"
    :props="{ label: 'titleKey', children: 'children' }"
    :expand-on-click-node="false"
    :empty-text="emptyText"
    highlight-current
    @node-click="handleNodeClick"
  >
    <template #default="{ data }">
      <span class="menu-node">
        <span class="menu-node__title">{{ titleOf(data) }}</span>
        <el-tag :type="levelType(data.level)" size="small" effect="plain">
          {{ levelLabel(data.level) }}
        </el-tag>
      </span>
    </template>
  </el-tree>
</template>

<style scoped>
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
</style>
