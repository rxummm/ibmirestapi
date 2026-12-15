/**
 * ECharts 按需注册（core + 项目实际用到的图表 / 组件 / 渲染器）。
 *
 * 单独放在这里是为了让 ChartPanel 可以动态 import 本模块：
 * 静态 import 会把 echarts 打进首个引用页面；动态 import 后只在真正渲染图表时加载。
 */
import { init, use } from 'echarts/core'
import { BarChart, PieChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

use([BarChart, PieChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer])

export type EChartsInstance = ReturnType<typeof init>

export { init }
