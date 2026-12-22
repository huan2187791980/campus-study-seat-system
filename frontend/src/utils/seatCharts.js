import { use } from 'echarts/core'
import { BarChart, GaugeChart, LineChart, PieChart } from 'echarts/charts'
import { GridComponent, LegendComponent, MarkLineComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

use([CanvasRenderer, GridComponent, LegendComponent, TooltipComponent, MarkLineComponent, BarChart, GaugeChart, LineChart, PieChart])
export { init, graphic } from 'echarts/core'
