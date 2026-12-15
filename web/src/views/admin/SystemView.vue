<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { fetchSystemInfo } from '../../api/system'
import type { ApiRow } from '../../types/api'
import { formatDateTime, formatUptime } from '../../utils/format'
import RxSkeleton from '../../components/RxSkeleton.vue'

defineOptions({ name: 'system' })

const { t, locale } = useI18n()

const system = ref<ApiRow | null>(null)
const loading = ref<boolean>(false)
const error = ref<string>('')

async function loadSystem(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    system.value = await fetchSystemInfo()
  } catch {
    error.value = t('system.loadFailed')
    system.value = null
  } finally {
    loading.value = false
  }
}

const overview = computed<{ key: string; label: string; value: unknown }[]>(() => {
  const info = system.value
  if (!info) return []
  return [
    { key: 'application', label: t('system.application'), value: info.application || '-' },
    { key: 'version', label: t('system.version'), value: info.version || '-' },
    { key: 'javaVersion', label: t('system.javaVersion'), value: info.javaVersion || '-' },
    { key: 'javaVendor', label: t('system.javaVendor'), value: info.javaVendor || '-' },
    { key: 'os', label: t('system.os'), value: info.os || '-' },
    {
      key: 'startedAt',
      label: t('system.startedAt'),
      value: formatDateTime(info.startedAt, locale.value) || '-',
    },
    { key: 'uptime', label: t('system.uptime'), value: formatUptime(info.uptimeSeconds) },
    {
      key: 'auditEnabled',
      label: t('system.auditEnabled'),
      value: info.auditEnabled ? t('common.yes') : t('common.no'),
    },
  ]
})

onMounted(loadSystem)
</script>

<template>
  <div class="page-container">
    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="mb-3" />

    <RxSkeleton :loading="loading && !system" :rows="6">
      <div v-loading="loading && Boolean(system)" class="system-content">
        <el-empty
          v-if="!loading && !error && !system"
          :image-size="64"
          :description="t('system.empty')"
        />

        <template v-else-if="system">
          <el-row :gutter="16">
            <el-col
              v-for="item in overview"
              :key="item.key"
              :xs="24"
              :sm="12"
              :lg="6"
              class="system-col"
            >
              <el-card shadow="never" class="system-card">
                <div class="system-card__label">{{ item.label }}</div>
                <div class="system-card__value">{{ item.value }}</div>
              </el-card>
            </el-col>
          </el-row>

          <el-card shadow="never" class="mt1">
            <template #header>
              <span class="card-title">{{ t('system.servers') }}</span>
            </template>

            <el-table :data="system.servers || []" row-key="serverId" border>
              <el-table-column :label="t('server.id')" min-width="140">
                <template #default="{ row }">
                  <span class="mono">{{ row.serverId }}</span>
                </template>
              </el-table-column>

              <el-table-column :label="t('server.mode')" width="120">
                <template #default="{ row }">
                  <el-tag :type="row.mock ? 'warning' : 'success'" size="small">
                    {{ row.mock ? t('server.mock') : t('server.real') }}
                  </el-tag>
                </template>
              </el-table-column>

              <el-table-column :label="t('system.configured')" width="140">
                <template #default="{ row }">
                  <el-tag :type="row.configured ? 'success' : 'info'" size="small">
                    {{ row.configured ? t('system.configuredYes') : t('system.configuredNo') }}
                  </el-tag>
                </template>
              </el-table-column>

              <el-table-column :label="t('server.capabilities')" min-width="220">
                <template #default="{ row }">
                  <div class="tag-list">
                    <el-tag
                      v-for="capability in row.capabilities || []"
                      :key="capability"
                      size="small"
                      effect="plain"
                    >
                      {{ capability }}
                    </el-tag>
                    <span v-if="!row.capabilities?.length" class="text-muted">
                      {{ t('common.none') }}
                    </span>
                  </div>
                </template>
              </el-table-column>

              <template #empty>
                <el-empty :image-size="64" :description="t('server.empty')" />
              </template>
            </el-table>
          </el-card>
        </template>
      </div>
    </RxSkeleton>
  </div>
</template>

<style scoped>
.system-content {
  min-height: 200px;
}

.card-title {
  color: var(--app-text);
  font-weight: 600;
}

.system-col {
  margin-bottom: 12px;
}

.system-card {
  height: 100%;
}

.system-card__label {
  margin-bottom: 6px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.system-card__value {
  overflow: hidden;
  color: var(--app-text);
  font-size: var(--app-font-md);
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tag-list {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.mono {
  font-family: 'Cascadia Code', Consolas, monospace;
}
</style>
