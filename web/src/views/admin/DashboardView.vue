<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, type Component } from 'vue'
import type { EChartsOption } from 'echarts'
import { useI18n } from 'vue-i18n'
import {
  ChatDotRound,
  DocumentChecked,
  Lock,
  Monitor,
  PieChart,
  Tickets,
  User,
} from '@element-plus/icons-vue'
import { fetchAdminServers } from '../../api/servers'
import { fetchAspInfo, fetchJobs, fetchMessages, fetchPerformance } from '../../api/ops'
import type { MemoryPoolRow } from '../../api/ops'
import { fetchServerSystem } from '../../api/tools'
import { fetchClients } from '../../api/clients'
import { fetchAccessGrants, fetchAccessRequests } from '../../api/access'
import { fetchAuditLogs } from '../../api/audit'
import type { ApiRow } from '../../types/api'
import type { StatusTagMap } from '../../types/ui'
import ChartPanel from '../../components/ChartPanel.vue'
import CountUp from '../../components/CountUp.vue'
import EmptyState from '../../components/EmptyState.vue'
import ErrorState from '../../components/ErrorState.vue'
import RxSkeleton from '../../components/RxSkeleton.vue'
import StatusTag from '../../components/StatusTag.vue'
import { formatNumber } from '../../utils/format'
import {
  aspUsagePercent,
  averagePercent,
  cpuUsagePercent,
  hasOpsCapability,
  memoryPoolSlices,
  opsServerStatus,
  progressStatus,
  type OpsServerStatus,
} from '../../utils/opsDashboard'

defineOptions({ name: 'dashboard' })

const { t } = useI18n()

const loading = ref<boolean>(false)
const error = ref<string>('')

const counts = ref({ servers: 0, clients: 0, grants: 0, requests: 0 })
const auditRows = ref<ApiRow[]>([])
const grantRows = ref<ApiRow[]>([])

/** 单台服务器最多等待多久（毫秒）；超时后 AbortController 取消剩余请求。 */
const OPS_TIMEOUT_MS = 12_000

interface ServerOverviewRow {
  serverId: string
  description: string
  mock: boolean
  capabilities: string[]
  status: 'up' | 'down'
  database: string
}

/** 单台服务器的运维汇总（四项指标各自独立，单台失败不影响其他服务器）。 */
interface OpsServerRow {
  serverId: string
  description: string
  capable: boolean
  status: OpsServerStatus
  cpu: number | null
  jobs: number | null
  messages: number | null
  asp: number | null
  memoryPools: MemoryPoolRow[]
}

const serverRows = ref<ServerOverviewRow[]>([])
const opsRows = ref<OpsServerRow[]>([])
const opsControllers: AbortController[] = []
let opsRequest = 0

/** 逐台读取服务器系统信息；单台失败只标记该服务器不可用。 */
async function loadServerOverview(serverList: ApiRow[]): Promise<void> {
  const rows = await Promise.all(
    serverList.map(async (server): Promise<ServerOverviewRow> => {
      const serverId = String(server.serverId ?? server.SERVER_ID ?? '')
      const rawMock = server.mock ?? server.MOCK
      const base = {
        serverId,
        description: String(server.description ?? server.DESCRIPTION ?? ''),
        mock: rawMock === true || rawMock === 'Y',
        capabilities: Array.isArray(server.capabilities) ? server.capabilities.map(String) : [],
      }
      try {
        const info = await fetchServerSystem(serverId, { silent: true })
        const database = [info?.databaseProduct, info?.databaseVersion].filter(Boolean).join(' ')
        return { ...base, status: 'up', database: database || '-' }
      } catch {
        return { ...base, status: 'down', database: '-' }
      }
    }),
  )
  serverRows.value = rows
}

/**
 * 单台服务器的运维指标：性能 / 作业数 / 消息数 / ASP 并行拉取，
 * 全部 silent（错误由页面统一呈现），并用超时取消避免 IBM i 不可达时长时间等待。
 */
async function loadServerOps(server: ApiRow): Promise<OpsServerRow> {
  const serverId = String(server.serverId ?? server.SERVER_ID ?? '')
  const description = String(server.description ?? server.DESCRIPTION ?? '')
  const capable = hasOpsCapability(server.capabilities)
  const base: OpsServerRow = {
    serverId,
    description,
    capable,
    status: capable ? 'unavailable' : 'unsupported',
    cpu: null,
    jobs: null,
    messages: null,
    asp: null,
    memoryPools: [],
  }
  if (!capable || !serverId) return base

  const controller = new AbortController()
  opsControllers.push(controller)
  const timer = setTimeout(() => controller.abort(), OPS_TIMEOUT_MS)
  const config = { silent: true, signal: controller.signal }

  try {
    const [performance, jobs, messages, asp] = await Promise.allSettled([
      fetchPerformance(serverId, config),
      fetchJobs(serverId, { page: 0, size: 1 }, config),
      fetchMessages(serverId, { page: 0, size: 1 }, config),
      fetchAspInfo(serverId, config),
    ] as const)

    const fulfilled = [performance, jobs, messages, asp].filter(
      (item) => item.status === 'fulfilled',
    ).length

    return {
      ...base,
      status: opsServerStatus(true, fulfilled),
      cpu: performance.status === 'fulfilled' ? cpuUsagePercent(performance.value.system) : null,
      jobs: jobs.status === 'fulfilled' ? jobs.value.totalElements : null,
      messages: messages.status === 'fulfilled' ? messages.value.totalElements : null,
      asp: asp.status === 'fulfilled' ? aspUsagePercent(asp.value) : null,
      memoryPools: performance.status === 'fulfilled' ? performance.value.memoryPools : [],
    }
  } finally {
    clearTimeout(timer)
    const index = opsControllers.indexOf(controller)
    if (index >= 0) opsControllers.splice(index, 1)
  }
}

/** 所有服务器并行汇总；只有最新一次加载会写回结果。 */
async function loadOpsOverview(serverList: ApiRow[]): Promise<void> {
  const requestId = ++opsRequest
  const rows = await Promise.all(serverList.map((server) => loadServerOps(server)))
  if (requestId === opsRequest) opsRows.value = rows
}

/** 读取主题变量，图表颜色不写字面量。 */
function cssVar(name: string): string {
  if (typeof document === 'undefined') return ''
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim()
}

interface StatCard {
  key: string
  labelKey: string
  value: number
  icon: Component
  tone: string
  suffix?: string
}

const statCards = computed<StatCard[]>(() => [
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

/* ---------------- 运维汇总 ---------------- */
const opsSummary = computed(() => {
  const rows = opsRows.value
  return {
    available: rows.filter((row) => row.status === 'available').length,
    jobs: rows.reduce((sum, row) => sum + (row.jobs ?? 0), 0),
    messages: rows.reduce((sum, row) => sum + (row.messages ?? 0), 0),
    asp: averagePercent(rows.map((row) => row.asp)),
  }
})

const opsStatCards = computed<StatCard[]>(() => [
  {
    key: 'opsServers',
    labelKey: 'dashboard.opsServers',
    value: opsSummary.value.available,
    icon: Monitor,
    tone: 'primary',
  },
  {
    key: 'opsJobs',
    labelKey: 'dashboard.opsJobs',
    value: opsSummary.value.jobs,
    icon: Tickets,
    tone: 'success',
  },
  {
    key: 'opsMessages',
    labelKey: 'dashboard.opsMessages',
    value: opsSummary.value.messages,
    icon: ChatDotRound,
    tone: 'warning',
  },
  {
    key: 'opsAsp',
    labelKey: 'dashboard.opsAspUsage',
    value: opsSummary.value.asp,
    icon: PieChart,
    tone: 'danger',
    suffix: '%',
  },
])

const opsChartRows = computed(() => opsRows.value.filter((row) => row.capable))

const jobsOption = computed<EChartsOption>(() => {
  const textColor = cssVar('--app-text-secondary')
  const borderColor = cssVar('--app-border')
  const rows = opsChartRows.value
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 16, right: 16, top: 24, bottom: 8, containLabel: true },
    xAxis: {
      type: 'category',
      data: rows.map((row) => row.serverId),
      axisLine: { lineStyle: { color: borderColor } },
      axisLabel: { color: textColor, interval: 0, rotate: rows.length > 4 ? 30 : 0 },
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
        data: rows.map((row) => row.jobs ?? 0),
      },
    ],
  }
})

const jobsEmpty = computed(
  () => opsChartRows.value.length === 0 || opsChartRows.value.every((row) => row.jobs === null),
)

/** 环形图配色：循环使用主题语义色，避免硬编码颜色。 */
const POOL_COLOR_VARS = [
  '--app-primary',
  '--app-success',
  '--app-warning',
  '--app-danger',
  '--app-info',
]

const poolSlices = computed(() => memoryPoolSlices(opsRows.value.flatMap((row) => row.memoryPools)))

const poolOption = computed<EChartsOption>(() => {
  const textColor = cssVar('--app-text-secondary')
  const borderColor = cssVar('--app-card-bg')
  return {
    tooltip: { trigger: 'item', formatter: '{b}: {c} ({d}%)' },
    legend: { bottom: 0, textStyle: { color: textColor } },
    series: [
      {
        type: 'pie',
        radius: ['42%', '66%'],
        avoidLabelOverlap: true,
        itemStyle: { borderColor, borderWidth: 2 },
        label: { color: textColor, formatter: '{b}: {c}' },
        data: poolSlices.value.map((slice, index) => ({
          value: slice.value,
          name: slice.name,
          itemStyle: { color: cssVar(POOL_COLOR_VARS[index % POOL_COLOR_VARS.length]) },
        })),
      },
    ],
  }
})

const cpuRows = computed(() => opsRows.value.filter((row) => row.cpu !== null))

/* ---------------- 合并服务器概览与运维指标 ---------------- */
interface DashboardServerRow extends ServerOverviewRow {
  opsStatus: OpsServerStatus
  cpu: number | null
  jobs: number | null
  messages: number | null
  asp: number | null
}

const dashboardRows = computed<DashboardServerRow[]>(() => {
  const opsById = new Map(opsRows.value.map((row) => [row.serverId, row]))
  return serverRows.value.map((row) => {
    const ops = opsById.get(row.serverId)
    return {
      ...row,
      opsStatus: ops?.status ?? 'unknown',
      cpu: ops?.cpu ?? null,
      jobs: ops?.jobs ?? null,
      messages: ops?.messages ?? null,
      asp: ops?.asp ?? null,
    }
  })
})

const CONNECTION_STATUS_MAP: StatusTagMap = {
  up: { labelKey: 'dashboard.up', type: 'success' },
  down: { labelKey: 'dashboard.down', type: 'danger' },
}

const OPS_STATUS_MAP: StatusTagMap = {
  available: { labelKey: 'dashboard.opsAvailable', type: 'success' },
  unavailable: { labelKey: 'dashboard.opsUnavailable', type: 'danger' },
  unsupported: { labelKey: 'dashboard.opsUnsupported', type: 'info' },
  unknown: { labelKey: 'dashboard.opsUnknown', type: 'info' },
}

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
  try {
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

    const safeServers = Array.isArray(serverList) ? serverList : []
    await Promise.all([loadServerOverview(safeServers), loadOpsOverview(safeServers)])

    if ([servers, clients, grants, requests, audit].every((item) => item.status === 'rejected')) {
      error.value = t('dashboard.loadFailed')
    }
  } finally {
    loading.value = false
  }
}

onMounted(loadDashboard)

onBeforeUnmount(() => {
  for (const controller of opsControllers) controller.abort()
})
</script>

<template>
  <div class="page-container">
    <ErrorState v-if="error" :title="error" class="mb-3" @retry="loadDashboard" />

    <RxSkeleton :loading="loading" :rows="8">
      <el-row :gutter="16" class="stat-row">
        <el-col v-for="item in statCards" :key="item.key" :xs="24" :sm="12" :lg="6">
          <el-card shadow="never" class="stat-card">
            <div class="stat-card__body">
              <div class="stat-card__icon" :class="`stat-card__icon--${item.tone}`">
                <el-icon :size="22"><component :is="item.icon" /></el-icon>
              </div>
              <div class="stat-card__meta">
                <div class="stat-card__value">
                  <CountUp :value="item.value" />
                  <span v-if="item.suffix" class="stat-card__suffix">{{ item.suffix }}</span>
                </div>
                <div class="stat-card__label">{{ t(item.labelKey) }}</div>
              </div>
            </div>
          </el-card>
        </el-col>
      </el-row>

      <el-row :gutter="16" class="stat-row">
        <el-col v-for="item in opsStatCards" :key="item.key" :xs="24" :sm="12" :lg="6">
          <el-card shadow="never" class="stat-card">
            <div class="stat-card__body">
              <div class="stat-card__icon" :class="`stat-card__icon--${item.tone}`">
                <el-icon :size="22"><component :is="item.icon" /></el-icon>
              </div>
              <div class="stat-card__meta">
                <div class="stat-card__value">
                  <CountUp :value="item.value" />
                  <span v-if="item.suffix" class="stat-card__suffix">{{ item.suffix }}</span>
                </div>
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
              <span class="chart-title">{{ t('dashboard.opsJobsChart') }}</span>
            </template>
            <ChartPanel :option="jobsOption" :empty="jobsEmpty" />
          </el-card>
        </el-col>

        <el-col :xs="24" :lg="12" class="chart-col">
          <el-card shadow="never">
            <template #header>
              <span class="chart-title">{{ t('dashboard.opsPoolChart') }}</span>
            </template>
            <ChartPanel :option="poolOption" :empty="poolSlices.length === 0" />
          </el-card>
        </el-col>
      </el-row>

      <el-row :gutter="16">
        <el-col :span="24" class="chart-col">
          <el-card shadow="never">
            <template #header>
              <span class="chart-title">{{ t('dashboard.opsCpu') }}</span>
            </template>
            <EmptyState v-if="cpuRows.length === 0" :description="t('dashboard.opsCpuEmpty')" />
            <div v-else class="cpu-grid">
              <div v-for="row in cpuRows" :key="row.serverId" class="cpu-item">
                <div class="cpu-item__head">
                  <span class="cpu-item__name">{{ row.serverId }}</span>
                  <span class="cpu-item__value">{{ row.cpu ?? 0 }}%</span>
                </div>
                <el-progress
                  :percentage="row.cpu ?? 0"
                  :status="progressStatus(row.cpu)"
                  :show-text="false"
                />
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

      <el-row :gutter="16">
        <el-col :span="24" class="chart-col">
          <el-card shadow="never">
            <template #header>
              <span class="chart-title">{{ t('dashboard.serverOverview') }}</span>
            </template>
            <el-table :data="dashboardRows" border stripe>
              <el-table-column prop="serverId" :label="t('server.id')" min-width="120" />
              <el-table-column
                prop="description"
                :label="t('server.descriptionLabel')"
                min-width="160"
              />
              <el-table-column :label="t('server.mode')" width="110">
                <template #default="{ row }">
                  <el-tag :type="row.mock ? 'warning' : 'success'" size="small">
                    {{ row.mock ? t('server.mock') : t('server.real') }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column :label="t('server.capabilities')" min-width="180">
                <template #default="{ row }">
                  <el-tag v-for="cap in row.capabilities" :key="cap" size="small" class="cap-tag">
                    {{ cap }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column :label="t('dashboard.connection')" width="110">
                <template #default="{ row }">
                  <StatusTag :value="row.status" :map="CONNECTION_STATUS_MAP" />
                </template>
              </el-table-column>
              <el-table-column prop="database" :label="t('dashboard.database')" min-width="150" />
              <el-table-column :label="t('dashboard.opsStatus')" width="110">
                <template #default="{ row }">
                  <StatusTag :value="row.opsStatus" :map="OPS_STATUS_MAP" />
                </template>
              </el-table-column>
              <el-table-column :label="t('dashboard.cpuUsage')" width="150">
                <template #default="{ row }">
                  <el-progress
                    v-if="row.cpu !== null"
                    :percentage="row.cpu"
                    :status="progressStatus(row.cpu)"
                  />
                  <span v-else>-</span>
                </template>
              </el-table-column>
              <el-table-column :label="t('dashboard.opsJobs')" width="100" align="right">
                <template #default="{ row }">
                  {{ row.jobs === null ? '-' : formatNumber(row.jobs) }}
                </template>
              </el-table-column>
              <el-table-column :label="t('dashboard.opsMessages')" width="100" align="right">
                <template #default="{ row }">
                  {{ row.messages === null ? '-' : formatNumber(row.messages) }}
                </template>
              </el-table-column>
              <el-table-column :label="t('dashboard.aspUsage')" min-width="170">
                <template #default="{ row }">
                  <el-progress
                    v-if="row.asp !== null"
                    :percentage="row.asp"
                    :status="progressStatus(row.asp)"
                  />
                  <span v-else>-</span>
                </template>
              </el-table-column>
            </el-table>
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

.stat-card__suffix {
  margin-left: 2px;
  font-size: var(--app-font-md);
  font-weight: 600;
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

.cap-tag {
  margin-right: 4px;
}

.cpu-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 16px;
}

.cpu-item__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 6px;
}

.cpu-item__name {
  color: var(--app-text);
  font-size: var(--app-font-sm);
  font-weight: 600;
  overflow-wrap: anywhere;
}

.cpu-item__value {
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
  font-variant-numeric: tabular-nums;
}

@media (max-width: 767px) {
  .stat-card {
    margin-bottom: 12px;
  }
}
</style>
