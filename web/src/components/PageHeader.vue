<script setup lang="ts">
// 内容区不再显示页面大标题（面包屑已表达当前位置），
// 这里只保留操作按钮插槽；没有操作时整个头部不渲染。
</script>

<template>
  <div v-if="$slots.default" class="page-header">
    <div class="page-header__actions">
      <slot />
    </div>
  </div>
</template>

<style scoped>
.page-header {
  display: flex;
  justify-content: flex-end;
  gap: 16px;
  margin-bottom: 20px;
}

.page-header__actions {
  display: flex;
  flex-shrink: 0;
  gap: 8px;
}
</style>
