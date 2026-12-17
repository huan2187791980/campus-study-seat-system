<template>
  <div class="card">
    <div class="card-header">
      <h3 class="card-title">
        <TrendingUp :size="17" :stroke-width="1.8" />
        <span>分时负荷预测与周内拥挤规律 · {{ forecast?.roomName || '全馆' }}</span>
      </h3>
      <span class="helper-text" v-if="forecast">
        近 {{ forecast.sampleDays }} 日序列季节-趋势平滑（含波动区间）
      </span>
    </div>
    <div class="card-body">
      <div v-if="loading" class="loading-inline">正在计算分时负荷曲线...</div>
      <template v-else-if="forecast">
        <div class="forecast-grid">
          <div>
            <div class="sub-label">{{ forecast.date }} 逐小时占用率预测（08:00–22:00）</div>
            <div ref="chartEl" class="chart-box"></div>
          </div>

          <div>
            <div class="sub-label">周内负荷规律热力表（平均占用率）</div>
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
      <div v-else class="empty-state">暂无负荷预测数据</div>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { TrendingUp } from 'lucide-vue-next'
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
  if (val >= 72) return { background: '#e8b8a9', color: '#691f10' }
  if (val >= 52) return { background: '#f2dfb8', color: '#6b4608' }
  if (val >= 32) return { background: '#d4e8df', color: '#164737' }
  return { background: '#eef3f0', color: '#4c6058' }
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
  const bandDiff = pts.map((p) => Math.max(0, Number((p.upperRate - p.lowerRate).toFixed(1))))

  chartInstance.setOption({
    grid: { left: 42, right: 16, top: 20, bottom: 32 },
    tooltip: {
      trigger: 'axis',
      formatter: (items) => {
        const idx = items[0].dataIndex
        const p = pts[idx]
        return `${p.hour}<br/>预测占用率：<b>${p.predictedRate}%</b>（${p.level}）<br/>波动区间：${p.lowerRate}% – ${p.upperRate}%<br/>预计余座：${p.estimatedFreeSeats} 座`
      }
    },
    xAxis: {
      type: 'category',
      data: pts.map((p) => p.hour),
      axisLine: { lineStyle: { color: '#cfd6d0' } },
      axisLabel: { color: '#516059', fontSize: 12 }
    },
    yAxis: {
      type: 'value',
      max: 100,
      axisLabel: { color: '#516059', fontSize: 12, formatter: '{value}%' },
      splitLine: { lineStyle: { color: '#edf0ed' } }
    },
    series: [
      {
        name: '区间下界',
        type: 'line',
        data: pts.map((p) => p.lowerRate),
        lineStyle: { opacity: 0 },
        stack: 'confidence-band',
        symbol: 'none',
        silent: true
      },
      {
        name: '波动区间',
        type: 'line',
        data: bandDiff,
        lineStyle: { opacity: 0 },
        areaStyle: { color: 'rgba(29, 89, 70, 0.14)' },
        stack: 'confidence-band',
        symbol: 'none',
        silent: true
      },
      {
        name: '预测占用率',
        type: 'line',
        smooth: true,
        symbolSize: 6,
        data: pts.map((p) => p.predictedRate),
        lineStyle: { color: '#1d5946', width: 2.4 },
        itemStyle: { color: '#1d5946' }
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
.forecast-grid {
  display: grid;
  grid-template-columns: 1.55fr 1fr;
  gap: 22px;
}
.sub-label {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 10px;
}
.chart-box {
  width: 100%;
  height: 235px;
}
.heatmap-wrap {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.hm-row {
  display: grid;
  grid-template-columns: 46px repeat(4, 1fr);
  gap: 6px;
  align-items: center;
}
.hm-head {
  font-size: 12.5px;
  color: var(--text-muted);
  text-align: center;
  margin-bottom: 2px;
}
.hm-day {
  font-size: 13px;
  color: var(--text-secondary);
  font-weight: 500;
}
.hm-cell {
  text-align: center;
  font-size: 12.5px;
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
