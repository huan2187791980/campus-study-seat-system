<template>
  <div class="card">
    <div class="card-header">
      <h3 class="card-title">
        <TrendingUp :size="16" :stroke-width="1.8" />
        <span>分时负荷预测 · {{ forecast?.roomName || '全馆' }}</span>
      </h3>
      <span class="helper-text" v-if="forecast && !compact">
        有效样本 {{ forecast.sampleDays }} 天
      </span>
    </div>
    <div class="card-body">
      <div v-if="loading" class="loading-inline">正在计算分时负荷曲线...</div>
      <template v-else-if="forecast">
        <p class="helper-text">{{ forecast.advisory }}</p>
        <div class="forecast-grid" :class="{ compact }">
          <div>
            <div class="sub-label">{{ forecast.date }} {{ forecast.hasHistory ? '逐小时预约峰值预测' : '已锁座峰值' }}</div>
            <div ref="chartEl" class="chart-box" :class="{ compact }"></div>
          </div>
          <div>
            <div class="sub-label">历史分时负荷（— 表示无样本）</div>
            <div class="heatmap-wrap">
              <div class="hm-row hm-head">
                <span class="hm-day">星期</span><span>早</span><span>午</span><span>下</span><span>晚</span>
              </div>
              <div v-for="row in forecast.weeklyHeatmap" :key="row.dayLabel" class="hm-row">
                <span class="hm-day">{{ row.dayLabel }}</span>
                <span v-for="(val, idx) in row.slots" :key="idx" class="hm-cell" :style="heatStyle(val)">{{ val == null ? '—' : Math.round(val) + '%' }}</span>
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
import * as echarts from '../utils/seatCharts'
import { TrendingUp } from 'lucide-vue-next'
import { api } from '../api/http'

const props = defineProps({ roomId: [Number, String, null], date: String, compact: { type: Boolean, default: false } })
const loading = ref(false)
const forecast = ref(null)
const chartEl = ref(null)
let chartInstance = null

function heatStyle(val) {
  if (val >= 72) return { background: 'var(--danger-soft)', color: 'var(--danger)' }
  if (val >= 52) return { background: 'var(--warn-soft)', color: 'var(--warn)' }
  if (val >= 32) return { background: 'var(--brand-soft)', color: 'var(--brand)' }
  return { background: 'var(--bg-subtle)', color: 'var(--text-secondary)' }
}

let version = 0
async function loadForecast() {
  const request = ++version
  loading.value = !forecast.value
  try {
    const res = await api.forecastCrowd({ roomId: props.roomId || '', date: props.date || '' })
    if (request !== version) return
    forecast.value = res.data
    loading.value = false
    await nextTick()
    if (request === version) renderChart()
  } catch {
    if (request !== version) return
    loading.value = false
    forecast.value = null
    chartInstance?.dispose()
    chartInstance = null
  }
}

function renderChart() {
  if (!chartEl.value || !forecast.value) return
  if (!chartInstance) chartInstance = echarts.init(chartEl.value)
  const pts = forecast.value.hourlyForecast || []
  const bandDiff = pts.map((p) => Math.max(0, Number((p.upperRate - p.lowerRate).toFixed(1))))
  const cs = getComputedStyle(document.documentElement)
  const labelColor = cs.getPropertyValue('--text-muted').trim() || '#687770'
  const lineColor = cs.getPropertyValue('--brand').trim() || '#1b5945'
  const gridLine = cs.getPropertyValue('--border').trim() || '#e4e8e4'
  chartInstance.setOption({
    grid: { left: 36, right: 12, top: 16, bottom: 28 },
    tooltip: { trigger: 'axis', formatter: items => {
      const point = pts[items[0]?.dataIndex]
      if (!point) return ''
      const booked = point.hour + ' 已锁座峰值 ' + point.actualBooked + ' 座'
      return forecast.value.hasHistory ? booked + '<br/>预计峰值 ' + point.predictedRate + '%<br/>波动范围 ' + point.lowerRate + '%–' + point.upperRate + '%' : booked
    } },
    xAxis: { type: 'category', data: pts.map((p) => p.hour), axisLabel: { color: labelColor, fontSize: 11 } },
    yAxis: { type: 'value', max: 100, axisLabel: { color: labelColor, fontSize: 11, formatter: '{value}%' }, splitLine: { lineStyle: { color: gridLine } } },
    series: [
      { name: '下界', type: 'line', data: pts.map((p) => p.lowerRate), lineStyle: { opacity: 0 }, stack: 'band', symbol: 'none', silent: true },
      { name: '区间', type: 'line', data: bandDiff, lineStyle: { opacity: 0 }, areaStyle: { color: 'rgba(45, 212, 191, 0.16)' }, stack: 'band', symbol: 'none', silent: true },
      { name: '预测占用率', type: 'line', smooth: true, symbolSize: 5, data: pts.map((p) => p.predictedRate), lineStyle: { color: lineColor, width: 2.2 }, itemStyle: { color: lineColor } }
    ]
  })
  chartInstance.resize()
}

function onMutated() { loadForecast() }
watch(() => [props.roomId, props.date], loadForecast, { immediate: true })
onMounted(() => { window.addEventListener('resize', renderChart); window.addEventListener('campus-seat-mutated', onMutated) })
onBeforeUnmount(() => { version++; window.removeEventListener('resize', renderChart); window.removeEventListener('campus-seat-mutated', onMutated); if (chartInstance) { chartInstance.dispose(); chartInstance = null } })
</script>

<style scoped>
.forecast-grid { display: grid; grid-template-columns: 1.55fr 1fr; gap: 18px; }
.forecast-grid.compact { grid-template-columns: 1fr; gap: 12px; }
.sub-label { font-size: 12.5px; font-weight: 600; color: var(--text-secondary); margin-bottom: 8px; }
.chart-box { width: 100%; height: 220px; }
.chart-box.compact { height: 180px; }
.heatmap-wrap { display: flex; flex-direction: column; gap: 5px; }
.hm-row { display: grid; grid-template-columns: 42px repeat(4, 1fr); gap: 5px; align-items: center; }
.hm-head { font-size: 11.5px; color: var(--text-muted); text-align: center; }
.hm-day { font-size: 12px; color: var(--text-secondary); font-weight: 500; }
.hm-cell { text-align: center; font-size: 11.5px; font-weight: 600; padding: 4px 2px; border-radius: 3px; }
</style>
