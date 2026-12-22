<template>
  <div class="hall-chart" :role="seeking ? 'group' : 'img'" :aria-label="daily ? '各日预约和违约次数' : seeking ? '回放日期各小时预约座位与每分钟签到占用' : '今日各小时预约座位数与历史日均对比'">
    <div ref="el" class="chart-surface"></div>
    <ReplayScrubber v-if="seeking" :occupied="occupied" :position="position" :until="until" :rows="rows"
      :style="{ left: plotGrid.left + 'px', right: plotGrid.right + 'px' }" @seek="emit('seek', $event)" />
    <span v-if="!rows.length">暂无统计记录</span>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { init } from '../utils/seatCharts'
import ReplayScrubber from './ReplayScrubber.vue'
import { activePhase } from '../stores/ambience'
import { liveClock } from '../stores/realtime'

const props = defineProps({ rows: { type: Array, default: () => [] }, daily: Boolean, points: { type: Array, default: () => [] }, occupied: { type: Number, default: 0 }, position: { type: Number, default: null }, until: { type: Number, default: 1260 } })
const emit = defineEmits(['seek'])
const seeking = computed(() => !props.daily && props.position != null)
const plotGrid = computed(() => ({ left: 42, right: seeking.value ? 30 : 14, top: props.daily ? 12 : seeking.value ? 29 : 24, bottom: 28 }))
const el = ref(null)
const minute = computed(() => props.daily || seeking.value ? '' : liveClock.value.slice(0, 5))
let chart, observer, frame
function draw() {
  const root = el.value
  if (!root?.clientWidth || !root.clientHeight) return
  if (!chart) chart = init(root)
  chart.resize()
  const rows = props.rows
  if (!rows.length) { chart.clear(); return }
  const style = getComputedStyle(root)
  const color = name => style.getPropertyValue('--' + name).trim()
  const ink = color('text-secondary'), grid = color('border'), brand = color('brand')
  const small = root.clientWidth < 600
  const fontSize = small ? 10 : Math.min(16, Math.max(12, Math.round(root.clientWidth / 115)))
  const labels = rows.map(p => props.daily ? p.dayLabel : p.hour)
  const current = minute.value ? rows.findIndex(p => Number(p.hourNum) === Number(minute.value.slice(0, 2))) : -1
  const line = (name, values, hue, dashed = false) => ({ name, type: 'line', data: values, symbol: 'circle', symbolSize: 5, showSymbol: rows.length <= 14, itemStyle: { color: hue }, lineStyle: { color: hue, width: 2, type: dashed ? 'dashed' : 'solid' } })
  const bar = (name, values, hue) => ({ name, type: 'bar', data: values, barMaxWidth: props.daily ? 13 : 38, barWidth: '46%', itemStyle: { color: hue, borderRadius: [3, 3, 0, 0] } })
  const series = props.daily ? [line('预约', rows.map(p => p.totalCount), brand), bar('违约', rows.map(p => p.violationCount), color('danger'))] : [bar(seeking.value ? '小时内有预约' : '今日预约', rows.map(p => p.actualSeats), brand)]
  if (seeking.value) {
    series[0].itemStyle.opacity = .35
    series.push({ name: '签到占用', type: 'line', xAxisIndex: 1, step: 'end', data: props.points,
      showSymbol: false, silent: true, lineStyle: { color: color('mine'), width: 2.4 },
      itemStyle: { color: color('mine') }, areaStyle: { opacity: .06 }, z: 4 })
  }
  if (!props.daily) {
    if (rows.some(p => p.historicalMeanSeats != null)) series.push(line('历史日均', rows.map(p => p.historicalMeanSeats), color('mine'), true))
    if (current >= 0) {
      const fraction = (current + Number(minute.value.slice(3)) / 60) / rows.length
      const x = Math.min(root.clientWidth - 23, 42 + (root.clientWidth - 56) * fraction)
      series[0].markLine = { silent: true, symbol: 'none', lineStyle: { type: 'dashed', width: 2, color: color('warn') }, label: { show: true, formatter: minute.value, position: 'end', color: color('warn'), fontSize }, data: [[{ x, yAxis: 'min' }, { x, yAxis: 'max' }]] }
    }
  }
  chart.setOption({
    animation: !seeking.value && !window.matchMedia('(prefers-reduced-motion: reduce)').matches, animationDuration: 320, animationDurationUpdate: 180,
    grid: plotGrid.value,
    tooltip: { show: !seeking.value, trigger: 'axis', confine: true, backgroundColor: color('bg-card'), borderColor: grid, textStyle: { color: ink } },
    xAxis: [{ type: 'category', data: labels, axisTick: { show: false }, axisLine: { lineStyle: { color: grid } }, axisLabel: { show: !seeking.value, color: ink, fontSize, hideOverlap: true } }, ...(seeking.value ? [{ type: 'value', show: false, min: 480, max: 1260 }] : [])],
    yAxis: { type: 'value', min: 0, minInterval: 1, splitNumber: root.clientHeight < 155 ? 2 : 4, splitLine: { lineStyle: { color: grid, type: 'dashed' } }, axisLabel: { color: ink, fontSize } },
    series
  }, { notMerge: true })
}
function schedule() { cancelAnimationFrame(frame); frame = requestAnimationFrame(draw) }
watch([() => props.rows, () => props.points, () => props.daily, activePhase, minute, seeking], schedule, { flush: 'post' })
onMounted(() => { observer = new ResizeObserver(schedule); observer.observe(el.value); schedule() })
onBeforeUnmount(() => { cancelAnimationFrame(frame); observer?.disconnect(); chart?.dispose() })
</script>

<style scoped>
.hall-chart { position: relative; min-height: 0; width: 100%; }
.chart-surface { position: absolute; inset: 0; }
.hall-chart > span { position: absolute; inset: 0; display: grid; place-items: center; color: var(--text-secondary); }
</style>
