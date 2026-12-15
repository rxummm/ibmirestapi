<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import type { EChartsOption } from 'echarts'
import { useI18n } from 'vue-i18n'
import { DocumentChecked, Lock, Monitor, User } from '@element-plus/icons-vue'
import { fetchAdminServers } from '../../api/servers'
import { fetchClients } from '../../api/clients'
import { fetchAccessGrants, fetchAccessRequests } from '../../api/access'
import { fetchAuditLogs } from '../../api/audit'
import type { ApiRow } from '../../types/api'
import ChartPanel from '../../components/ChartPanel.vue'
import RxSkeleton from '../../components/RxSkeleton.vue'

defineOptions({ name: 'dashboard' })

const { t } = useI18n()

const loading = ref<boolean>(false)
const error = ref<string>('')

const counts = ref({ servers: 0, clients: 0, grants: 0, requests: 0 })
const auditRows = ref<ApiRow[]>([])
const grantRows = ref<ApiRow[]>([])

/** 读取主题变量，图表颜色不写字面量。 */
function cssVar(name: string): string {
  if (typeof document === 'undefined') return ''
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim()
}

const statCards = computed(() => [
  {
    key: 'servers',
    labelKey: 'dashboard.servers',
    value: counts.value.servers,
    icon: Monitor,
    tone: 'primary',
  },
  {
    key: 'clients',
    labelKey: 'dashboard.clients',
    value: counts.value.clients,
    icon: User,
    tone: 'success',
  },
  {
    key: 'grants',
    labelKey: 'dashboard.grants',
    value: counts.value.grants,
    icon: Lock,
    tone: 'warning',
  },
  {
    key: 'requests',
    labelKey: 'dashboard.pendingRequests',
    value: counts.value.requests,
    icon: DocumentChecked,
    tone: 'danger',
  },
])

/* ---------------- 审计状态码分布（2xx / 4xx / 5xx） ---------------- */
const auditCounts = computed(() => {
  const result = { success: 0, clientError: 0, serverError: 0 }
  for (const row of auditRows.value) {
    const code = Number(row.STATUS)
    if (!Number.isFinite(code)) continue
    if (code >= 200 && code < 300) result.success += 1
    else if (code >= 400 && code < 500) result.clientError += 1
    else if (code >= 500 && code < 600) result.serverError += 1
  }
  return result
})

const auditOption = computed<EChartsOption>(() => {
  const textColor = cssVar('--app-text-secondary')
  const borderColor = cssVar('--app-card-bg')
  return {
    tooltip: { trigger: 'item' },
    legend: { bottom: 0, textStyle: { color: textColor } },
    series: [
      {
        type: 'pie',
        radius: ['42%', '66%'],
        avoidLabelOverlap: true,
        itemStyle: { borderColor, borderWidth: 2 },
        label: { color: textColor, formatter: '{b}: {c}' },
        data: [
          {
            value: auditCounts.value.success,
            name: t('dashboard.status2xx'),
            itemStyle: { color: cssVar('--app-success') },
          },
          {
            value: auditCounts.value.clientError,
            name: t('dashboard.status4xx'),
            itemStyle: { color: cssVar('--app-warning') },
          },
          {
            value: auditCounts.value.serverError,
            name: t('dashboard.status5xx'),
            itemStyle: { color: cssVar('--app-danger') },
          },
        ],
      },
    ],
  }
})

/* ---------------- 授权主体类型分布 ---------------- */
const subjectCounts = computed(() => {
  const result: Record<string, number> = { USER: 0, GROUP: 0, EVERYONE: 0 }
  for (const row of grantRows.value) {
    const type = String(row.SUBJECT_TYPE || '').toUpperCase()
    if (type in result) result[type] += 1
  }
  return result
})

const subjectOption = computed<EChartsOption>(() => {
  const textColor = cssVar('--app-text-secondary')
  const borderColor = cssVar('--app-border')
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 16, right: 16, top: 24, bottom: 8, containLabel: true },
    xAxis: {
      type: 'category',
      data: [
        t('access.subjectType.USER'),
        t('access.subjectType.GROUP'),
        t('access.subjectType.EVERYONE'),
      ],
      axisLine: { lineStyle: { color: borderColor } },
      axisLabel: { color: textColor },
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: textColor },
      splitLine: { lineStyle: { color: borderColor } },
    },
    series: [
      {
        type: 'bar',
        barMaxWidth: 48,
        itemStyle: {
          color: cssVar('--app-primary'),
          borderRadius: [4, 4, 0, 0],
        },
        data: [subjectCounts.value.USER, subjectCounts.value.GROUP, subjectCounts.value.EVERYONE],
      },
    ],
  }
})

async function loadDashboard(): Promise<void> {
  loading.value = true
  error.value = ''
  const [servers, clients, grants, requests, audit] = await Promise.allSettled([
    fetchAdminServers(),
    fetchClients(),
    fetchAccessGrants(),
    fetchAccessRequests(),
    fetchAuditLogs({ page: 0, size: 100 }),
  ])

  const value = <T,>(result: PromiseSettledResult<T>, fallback: T): T =>
    result.status === 'fulfilled' ? result.value : fallback

  const serverList = value(servers, [] as ApiRow[])
  const clientList = value(clients, [] as ApiRow[])
  const grantList = value(grants, [] as ApiRow[])
  const requestList = value(requests, [] as ApiRow[])
  const auditPage = value(audit, null)

  counts.value = {
    servers: Array.isArray(serverList) ? serverList.length : 0,
    clients: Array.isArray(clientList) ? clientList.length : 0,
    grants: Array.isArray(grantList) ? grantList.length : 0,
    requests: Array.isArray(requestList) ? requestList.length : 0,
  }
  grantRows.value = Array.isArray(grantList) ? grantList : []
  auditRows.value = Array.isArray(auditPage?.content) ? auditPage.content : []

  if ([servers, clients, grants, requests, audit].every((item) => item.status === 'rejected')) {
    error.value = t('dashboard.loadFailed')
  }
  loading.value = false
}

onMounted(loadDashboard)
</script>

<template>
  <div class="page-container">
    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="mb-3" />

    <RxSkeleton :loading="loading" :rows="8">
      <el-row :gutter="16" class="stat-row">
        <el-col v-for="item in statCards" :key="item.key" :xs="24" :sm="12" :lg="6">
          <el-card shadow="never" class="stat-card">
            <div class="stat-card__body">
              <div class="stat-card__icon" :class="`stat-card__icon--${item.tone}`">
                <el-icon :size="22"><component :is="item.icon" /></el-icon>
              </div>
              <div class="stat-card__meta">
                <div class="stat-card__value">{{ item.value }}</div>
                <div class="stat-card__label">{{ t(item.labelKey) }}</div>
              </div>
            </div>
          </el-card>
        </el-col>
      </el-row>

      <el-row :gutter="16">
        <el-col :xs="24" :lg="12" class="chart-col">
          <el-card shadow="never">
            <template #header>
              <span class="chart-title">{{ t('dashboard.auditStatusChart') }}</span>
            </template>
            <ChartPanel :option="auditOption" :empty="auditRows.length === 0" />
          </el-card>
        </el-col>

        <el-col :xs="24" :lg="12" class="chart-col">
          <el-card shadow="never">
            <template #header>
              <span class="chart-title">{{ t('dashboard.subjectTypeChart') }}</span>
            </template>
            <ChartPanel :option="subjectOption" :empty="grantRows.length === 0" />
          </el-card>
        </el-col>
      </el-row>
    </RxSkeleton>
  </div>
</template>

<style scoped>
.stat-row {
  margin-bottom: 12px;
}

.stat-card {
  height: 100%;
}

.stat-card__body {
  display: flex;
  align-items: center;
  gap: 12px;
}

.stat-card__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 46px;
  height: 46px;
  border-radius: var(--app-radius-lg);
  flex-shrink: 0;
}

.stat-card__icon--primary {
  color: var(--app-primary);
  background: var(--app-primary-soft);
}

.stat-card__icon--success {
  color: var(--app-success);
  background: color-mix(in srgb, var(--app-success) 12%, transparent);
}

.stat-card__icon--warning {
  color: var(--app-warning);
  background: color-mix(in srgb, var(--app-warning) 12%, transparent);
}

.stat-card__icon--danger {
  color: var(--app-danger);
  background: color-mix(in srgb, var(--app-danger) 12%, transparent);
}

.stat-card__value {
  color: var(--app-text);
  font-size: 26px;
  font-weight: 700;
  line-height: 1.2;
}

.stat-card__label {
  margin-top: 2px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.chart-col {
  margin-bottom: 12px;
}

.chart-title {
  color: var(--app-text);
  font-size: var(--app-font-lg);
  font-weight: 600;
}

@media (max-width: 767px) {
  .stat-card {
    margin-bottom: 12px;
  }
}
</style>
