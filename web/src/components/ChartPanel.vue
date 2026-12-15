<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { EChartsOption } from 'echarts'
import type { EChartsInstance } from '../utils/echarts'

/**
 * ECharts 容器：只负责初始化、尺寸自适应、option 更新与销毁。
 * option 由页面构造，颜色一律取自 theme.css 的 CSS 变量。
 *
 * echarts 通过动态 import 按需加载（见 utils/echarts.ts），首屏不包含图表代码。
 */
interface Props {
  /** ECharts option */
  option: EChartsOption
  /** 容器高度，如 '320px' */
  height?: string
  /** 无数据时显示空状态而不是空图表 */
  empty?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  height: '320px',
  empty: false,
})

const chartRef = ref<HTMLDivElement | null>(null)
let chart: EChartsInstance | null = null
let observer: ResizeObserver | null = null
let disposed = false

/** 模块级缓存：同一页面多个图表只加载一次 echarts。 */
let echartsLoader: Promise<typeof import('../utils/echarts')> | null = null

function loadEcharts(): Promise<typeof import('../utils/echarts')> {
  echartsLoader ??= import('../utils/echarts')
  return echartsLoader
}

async function render(): Promise<void> {
  if (props.empty || !chartRef.value || disposed) return
  const { init } = await loadEcharts()
  // 等待期间可能已卸载或数据变空。
  if (disposed || !chartRef.value) return
  if (!chart) chart = init(chartRef.value)
  chart.setOption(props.option, true)
}

function resize(): void {
  chart?.resize()
}

onMounted(() => {
  void render()
  if (chartRef.value && typeof ResizeObserver !== 'undefined') {
    observer = new ResizeObserver(resize)
    observer.observe(chartRef.value)
  }
})

watch(
  () => props.option,
  () => nextTick(() => void render()),
  { deep: true },
)

watch(
  () => props.empty,
  (isEmpty: boolean) => {
    if (!isEmpty) nextTick(() => void render())
  },
)

onBeforeUnmount(() => {
  disposed = true
  observer?.disconnect()
  chart?.dispose()
  chart = null
})
</script>

<template>
  <div class="chart-panel" :style="{ height }">
    <div v-show="!empty" ref="chartRef" class="chart-panel__canvas"></div>
    <el-empty v-if="empty" :image-size="64" :description="$t('common.noData')" />
  </div>
</template>

<style scoped>
.chart-panel {
  position: relative;
  width: 100%;
}

.chart-panel__canvas {
  width: 100%;
  height: 100%;
}
</style>
