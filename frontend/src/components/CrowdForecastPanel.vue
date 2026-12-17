<template>
  <div class="card">
    <div class="card-header">
      <h3 class="card-title">
        <TrendingUp :size="16" :stroke-width="1.8" />
        <span>空位与拥挤度预测 · {{ forecast?.roomName || '全馆' }}</span>
      </h3>
      <span class="helper-text" v-if="forecast">
        基于近 {{ forecast.sampleDays }} 天真实预约记录建模
      </span>
    </div>
    <div class="card-body">
      <div v-if="loading" class="loading-inline">正在计算预测曲线...</div>
      <template v-else-if="forecast">
        <div class="advisory-bar">
          <AlertCircle :size="15" :stroke-width="1.8" style="flex-shrink: 0; margin-top: 2px;" />
          <span>{{ forecast.advisory }}</span>
        </div>

        <div class="forecast-grid">
          <div>
            <div class="sub-label">当日分时段预测占用率（08:00–22:00）</div>
            <div ref="chartEl" class="chart-box"></div>
          </div>

          <div>
            <div class="sub-label">周内拥挤度规律矩阵（平均占用率）</div>
            <div class="heatmap-wrap">
              <div class="hm-row hm-head">
                <span class="hm-day">星期</span>
                <span>上午</span>
                <span>午间</span>
                <span>下午</span>
                <span>晚间</span>
              </div>
              <div v-for="row in forecast.weeklyHeatmap" :key="row.dayLabel" class="hm-row">
                <span class="hm-day">{{ row.dayLabel }}</span>
                <span
                  v-for="(val, idx) in row.slots"
                  :key="idx"
                  class="hm-cell"
                  :style="heatStyle(val)"
                  :title="`${row.dayLabel} 预测占用率 ${val}%`"
                >
                  {{ Math.round(val) }}%
                </span>
              </div>
            </div>
          </div>
        </div>
      </template>
      <div v-else class="empty-state">暂无预测数据</div>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { TrendingUp, AlertCircle } from 'lucide-vue-next'
import { api } from '../api/http'

const props = defineProps({
  roomId: [Number, String, null],
  date: String
})

const loading = ref(false)
const forecast = ref(null)
const chartEl = ref(null)
let chartInstance = null

function heatStyle(val) {
  if (val >= 72) return { background: '#e7b5a6', color: '#6b2011' }
  if (val >= 50) return { background: '#f2dfb8', color: '#6d4709' }
  if (val >= 30) return { background: '#d4e8df', color: '#174939' }
  return { background: '#edf3f0', color: '#4d6159' }
}

async function loadForecast() {
  loading.value = true
  try {
    const res = await api.forecastCrowd({ roomId: props.roomId || '', date: props.date || '' })
    forecast.value = res.data
    await nextTick()
    renderChart()
  } catch {
    forecast.value = null
  } finally {
    loading.value = false
  }
}

function renderChart() {
  if (!chartEl.value || !forecast.value) return
  if (!chartInstance) {
    chartInstance = echarts.init(chartEl.value)
  }
  const pts = forecast.value.hourlyForecast || []
  chartInstance.setOption({
    grid: { left: 38, right: 16, top: 20, bottom: 28 },
    tooltip: {
      trigger: 'axis',
      formatter: (items) => {
        const idx = items[0].dataIndex
        const p = pts[idx]
        return `${p.hour}<br/>预测占用率：<b>${p.predictedRate}%</b>（${p.level}）<br/>预计余座：${p.estimatedFreeSeats} 个`
      }
    },
    xAxis: {
      type: 'category',
      data: pts.map((p) => p.hour),
      axisLine: { lineStyle: { color: '#cfd6d0' } },
      axisLabel: { color: '#5e6d66', fontSize: 11 }
    },
    yAxis: {
      type: 'value',
      max: 100,
      axisLabel: { color: '#5e6d66', fontSize: 11, formatter: '{value}%' },
      splitLine: { lineStyle: { color: '#eef1ee' } }
    },
    series: [
      {
        name: '预测占用率',
        type: 'line',
        smooth: true,
        symbolSize: 6,
        data: pts.map((p) => p.predictedRate),
        lineStyle: { color: '#1f5c49', width: 2.2 },
        itemStyle: { color: '#1f5c49' },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(31, 92, 73, 0.22)' },
            { offset: 1, color: 'rgba(31, 92, 73, 0.02)' }
          ])
        }
      }
    ]
  })
}

function handleResize() {
  if (chartInstance) chartInstance.resize()
}

watch(() => [props.roomId, props.date], loadForecast, { immediate: true })

onMounted(() => {
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  if (chartInstance) {
    chartInstance.dispose()
    chartInstance = null
  }
})
</script>

<style scoped>
.advisory-bar {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 6px;
  background: var(--warn-soft);
  color: #7c4d0a;
  font-size: 13px;
  margin-bottom: 14px;
  border: 1px solid #efd8b0;
}
.forecast-grid {
  display: grid;
  grid-template-columns: 1.5fr 1fr;
  gap: 18px;
}
.sub-label {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 8px;
}
.chart-box {
  width: 100%;
  height: 225px;
}
.heatmap-wrap {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.hm-row {
  display: grid;
  grid-template-columns: 44px repeat(4, 1fr);
  gap: 5px;
  align-items: center;
}
.hm-head {
  font-size: 12px;
  color: var(--text-muted);
  text-align: center;
  margin-bottom: 2px;
}
.hm-day {
  font-size: 12px;
  color: var(--text-secondary);
  font-weight: 500;
}
.hm-cell {
  text-align: center;
  font-size: 12px;
  font-weight: 600;
  padding: 5px 4px;
  border-radius: 4px;
}
@media (max-width: 960px) {
  .forecast-grid {
    grid-template-columns: 1fr;
  }
}
</style>
