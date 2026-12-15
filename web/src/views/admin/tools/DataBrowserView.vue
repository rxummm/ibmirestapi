<script setup lang="ts">
import TableBrowser from '../../../components/tools/TableBrowser.vue'

defineOptions({ name: 'tools-data' })
</script>

<template>
  <div class="page-container">
    <TableBrowser storage-key="tools-data" />
  </div>
</template>
