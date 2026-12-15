import type { Component } from 'vue'
import {
  CircleClose,
  Cpu,
  DataAnalysis,
  Document,
  DocumentChecked,
  Folder,
  Guide,
  InfoFilled,
  Key,
  Lock,
  MagicStick,
  Menu,
  Monitor,
  QuestionFilled,
  Search,
  Tickets,
  User,
  UserFilled,
  Warning,
} from '@element-plus/icons-vue'

/**
 * 路由 meta.icon 存的是字符串（便于标签页持久化），
 * 这里集中映射为 Element Plus 图标组件，供菜单、面包屑、标签页复用。
 */
export const MENU_ICONS: Record<string, Component> = {
  Monitor,
  User,
  MagicStick,
  Cpu,
  Document,
  DocumentChecked,
  Lock,
  Key,
  Menu,
  UserFilled,
  Warning,
  CircleClose,
  QuestionFilled,
  DataAnalysis,
  Guide,
  InfoFilled,
  Folder,
  Search,
  Tickets,
}
