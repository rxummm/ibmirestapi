<script setup lang="ts">
import TableBrowser from '../../../components/tools/TableBrowser.vue'

defineOptions({ name: 'tools-query' })
</script>

<template>
  <div class="page-container">
    <TableBrowser filterable storage-key="tools-query" />
  </div>
</template>
