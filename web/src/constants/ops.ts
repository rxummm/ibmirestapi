import type { StatusTagMap } from '../types/ui'

/**
 * 监控页面的枚举选项与状态标签映射。
 *
 * 值来自 IBM i 的 JOB_STATUS / 消息严重级别等系统值，保持原样传给后端；
 * 这里只决定筛选项与 el-tag 的语义颜色，展示文案仍在模板 / i18n 中处理。
 */

/** 作业状态筛选项（ACTIVE_JOB_INFO.JOB_STATUS 常见值）。 */
export const JOB_STATUS_OPTIONS = [
  'ACTIVE',
  'JOBQ',
  'OUTQ',
  'DSPW',
  'MSGW',
  'TIMW',
  'SELW',
  'CMD',
  'END',
] as const

/** 作业状态 → StatusTag 标签类型。 */
export const JOB_STATUS_MAP: StatusTagMap = {
  ACTIVE: 'success',
  MSGW: 'danger',
  DSPW: 'warning',
  TIMW: 'warning',
  SELW: 'warning',
  CMD: 'primary',
  JOBQ: 'info',
  OUTQ: 'info',
  END: 'info',
}

/** 消息严重级别筛选项（后端按 SEVERITY >= 过滤）。 */
export const SEVERITY_OPTIONS = [10, 20, 30, 40, 50, 60, 70, 80, 90, 99]

/** 用户档案状态 → StatusTag 标签类型。 */
export const USER_STATUS_MAP: StatusTagMap = {
  '*ENABLED': 'success',
  '*DISABLED': 'danger',
}

/** 子系统 / 作业队列状态 → StatusTag 标签类型。 */
export const WORK_STATUS_MAP: StatusTagMap = {
  ACTIVE: 'success',
  INACTIVE: 'info',
  HELD: 'warning',
  RELEASED: 'success',
  END: 'info',
}
