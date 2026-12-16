<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import {
  Coin,
  Cpu,
  DataAnalysis,
  DataLine,
  Document,
  DocumentChecked,
  Folder,
  Grid,
  InfoFilled,
  Key,
  List,
  Lock,
  MagicStick,
  Menu,
  Message,
  Monitor,
  Odometer,
  QuestionFilled,
  Search,
  Tickets,
  User,
  UserFilled,
} from '@element-plus/icons-vue'

/**
 * 左侧导航：品牌区 + 菜单。
 * 折叠状态由 AdminLayout 持有（持久化到 localStorage），这里只接收并渲染。
 */
interface Props {
  collapsed: boolean
  activeMenu: string
}

defineProps<Props>()

const emit = defineEmits<{
  select: [index: string]
  home: []
}>()

const { t } = useI18n()

function handleSelect(index: string): void {
  emit('select', index)
}
</script>

<template>
  <el-aside :width="collapsed ? '64px' : '220px'" class="app-aside">
    <div class="brand" @click="emit('home')">
      <el-icon v-if="collapsed" :size="20"><Monitor /></el-icon>
      <span v-else>{{ t('admin.brand') }}</span>
    </div>

    <el-scrollbar class="menu-scroll">
      <el-menu
        class="app-menu"
        :default-active="activeMenu"
        :collapse="collapsed"
        :collapse-transition="false"
        unique-opened
        @select="handleSelect"
      >
        <el-menu-item index="/admin/dashboard">
          <el-icon><DataAnalysis /></el-icon>
          <template #title>{{ t('menu.dashboard') }}</template>
        </el-menu-item>
        <el-menu-item index="/admin/servers">
          <el-icon><Monitor /></el-icon>
          <template #title>{{ t('menu.servers') }}</template>
        </el-menu-item>
        <el-menu-item index="/admin/clients">
          <el-icon><User /></el-icon>
          <template #title>{{ t('menu.clients') }}</template>
        </el-menu-item>
        <el-menu-item index="/admin/token-tool">
          <el-icon><MagicStick /></el-icon>
          <template #title>{{ t('menu.tokenTool') }}</template>
        </el-menu-item>
        <el-sub-menu index="tools">
          <template #title>
            <el-icon><Folder /></el-icon>
            <span>{{ t('menu.toolsGroup') }}</span>
          </template>
          <el-menu-item index="/admin/tools/data">
            <el-icon><Search /></el-icon>
            <template #title>{{ t('menu.data') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/tools/query">
            <el-icon><Search /></el-icon>
            <template #title>{{ t('menu.query') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/tools/modules">
            <el-icon><Tickets /></el-icon>
            <template #title>{{ t('menu.moduleTest') }}</template>
          </el-menu-item>
        </el-sub-menu>
        <el-sub-menu index="ops">
          <template #title>
            <el-icon><Odometer /></el-icon>
            <span>{{ t('menu.opsGroup') }}</span>
          </template>
          <el-menu-item index="/admin/ops/jobs">
            <el-icon><List /></el-icon>
            <template #title>{{ t('menu.opsJobs') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/ops/messages">
            <el-icon><Message /></el-icon>
            <template #title>{{ t('menu.opsMessages') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/ops/performance">
            <el-icon><DataLine /></el-icon>
            <template #title>{{ t('menu.opsPerformance') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/ops/storage">
            <el-icon><Coin /></el-icon>
            <template #title>{{ t('menu.opsStorage') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/ops/users">
            <el-icon><User /></el-icon>
            <template #title>{{ t('menu.opsUsers') }}</template>
          </el-menu-item>
          <el-menu-item index="/admin/ops/work">
            <el-icon><Grid /></el-icon>
            <template #title>{{ t('menu.opsWork') }}</template>
          </el-menu-item>
        </el-sub-menu>
        <el-menu-item index="/admin/system">
          <el-icon><Cpu /></el-icon>
          <template #title>{{ t('menu.system') }}</template>
        </el-menu-item>
        <el-menu-item index="/admin/audit">
          <el-icon><Document /></el-icon>
          <template #title>{{ t('menu.audit') }}</template>
        </el-menu-item>
        <el-menu-item index="/admin/access">
          <el-icon><Lock /></el-icon>
          <template #title>{{ t('menu.access') }}</template>
        </el-menu-item>
        <el-menu-item index="/admin/menus">
          <el-icon><Menu /></el-icon>
          <template #title>{{ t('menu.menus') }}</template>
        </el-menu-item>
        <el-menu-item index="/admin/approvers">
          <el-icon><UserFilled /></el-icon>
          <template #title>{{ t('menu.approvers') }}</template>
        </el-menu-item>
        <el-menu-item index="/admin/access-requests">
          <el-icon><DocumentChecked /></el-icon>
          <template #title>{{ t('menu.accessRequests') }}</template>
        </el-menu-item>
        <el-menu-item index="/admin/password-reset">
          <el-icon><Key /></el-icon>
          <template #title>{{ t('menu.passwordReset') }}</template>
        </el-menu-item>
        <el-menu-item index="/admin/help">
          <el-icon><QuestionFilled /></el-icon>
          <template #title>{{ t('menu.help') }}</template>
        </el-menu-item>
        <el-menu-item index="/admin/about">
          <el-icon><InfoFilled /></el-icon>
          <template #title>{{ t('menu.about') }}</template>
        </el-menu-item>
      </el-menu>
    </el-scrollbar>
  </el-aside>
</template>
