<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts/core'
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
const props = defineProps({
  /** ECharts option */
  option: { type: Object, required: true },
  /** 容器高度，如 '320px' */
  height: { type: String, default: '320px' },
  /** 无数据时显示空状态而不是空图表 */
  empty: { type: Boolean, default: false },
})

const chartRef = ref(null)
let chart = null
let observer = null

function render() {
  if (props.empty || !chartRef.value) return
  if (!chart) chart = echarts.init(chartRef.value)
  chart.setOption(props.option, true)
}

function resize() {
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
  (isEmpty) => {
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
