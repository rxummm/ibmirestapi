<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts/core'
import type { EChartsOption } from 'echarts'
import { BarChart, PieChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

echarts.use([
  BarChart,
  PieChart,
  GridComponent,
  LegendComponent,
  TooltipComponent,
  CanvasRenderer,
])

/**
 * ECharts 容器：只负责初始化、尺寸自适应、option 更新与销毁。
 * option 由页面构造，颜色一律取自 theme.css 的 CSS 变量。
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
let chart: ReturnType<typeof echarts.init> | null = null
let observer: ResizeObserver | null = null

function render(): void {
  if (props.empty || !chartRef.value) return
  if (!chart) chart = echarts.init(chartRef.value)
  chart.setOption(props.option, true)
}

function resize(): void {
  chart?.resize()
}

onMounted(() => {
  render()
  if (chartRef.value && typeof ResizeObserver !== 'undefined') {
    observer = new ResizeObserver(resize)
    observer.observe(chartRef.value)
  }
})

watch(
  () => props.option,
  () => nextTick(render),
  { deep: true },
)

watch(
  () => props.empty,
  (isEmpty: boolean) => {
    if (!isEmpty) nextTick(render)
  },
)

onBeforeUnmount(() => {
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
