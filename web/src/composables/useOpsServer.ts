import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { fetchAdminServers } from '../api/servers'
import { isCanceled } from '../utils/request'

/** ServerSelect 需要的服务器选项。 */
export interface OpsServerOption {
  serverId: string
  description?: string
}

/**
 * 监控（ops）页面共用的服务器选择状态。
 *
 * 挂载时加载管理员可管理的服务器；页面只关心 serverId、loading 与错误提示，
 * 切换服务器后的数据加载由各页面自己 watch(serverId) 完成。
 */
export function useOpsServer() {
  const { t } = useI18n()

  const serverId = ref('')
  const servers = ref<OpsServerOption[]>([])
  const loading = ref(false)
  const error = ref('')

  async function loadServers(): Promise<void> {
    loading.value = true
    error.value = ''
    try {
      const rows = await fetchAdminServers()
      servers.value = (Array.isArray(rows) ? rows : [])
        .map((row) => ({
          serverId: String(row.serverId ?? ''),
          description: typeof row.description === 'string' ? row.description : undefined,
        }))
        .filter((option) => option.serverId)
    } catch (err) {
      if (isCanceled(err)) return
      servers.value = []
      error.value = t('ops.server.loadFailed')
    } finally {
      loading.value = false
    }
  }

  onMounted(loadServers)

  return { serverId, servers, loading, error, loadServers }
}
