<template>
  <section class="overview">
    <div class="brief">
      <div class="date"><CalendarDays :size="18" />{{ dateLabel }}</div>
      <div class="metric"><span>今日预约</span><b>{{ snapshot.todayBookedCount ?? '—' }}</b><small>单</small></div>
      <div class="metric"><span>当前在座</span><b>{{ rooms.length ? totals.inUseCount : '—' }}</b><small>人</small></div>
      <div class="metric"><span>剩余空位</span><b>{{ rooms.length ? totals.availableCount : '—' }}</b><small> / {{ totals.capacity || '—' }} 座</small></div>
      <div class="metric"><span>占用率</span><b>{{ totals.rate == null ? '—' : totals.rate + '%' }}</b></div>
    </div>
    <div class="work">
      <section class="card room-panel">
        <header><h2><LayoutGrid :size="17" />自习室巡检</h2><span class="hint">选择房间查看座位和预约</span></header>
        <div class="room-row legend" aria-hidden="true"><span>空间</span><span>占用率</span><span>在座</span><span>暂离</span><span>待签</span><span>维护</span><span>空位 / 总座</span><span></span></div>
        <button v-for="r in rooms" :key="r.roomId" type="button" class="room-row jump" @click="emit('inspect', r.roomId)" :aria-label="'巡检 ' + r.roomName + '，空位 ' + r.availableCount + ' 座'">
          <span class="room-label"><strong>{{ r.roomCode }}</strong>{{ roomName(r) }}</span>
          <span class="rate"><span class="rail"><i :class="{ high: r.occupancyRate >= 80 }" :style="{width: Math.min(100, r.occupancyRate) + '%'}"></i></span>{{ r.occupancyRate }}%</span>
          <span>{{ r.inUseCount }}</span><span :class="{ attention: r.tempLeaveCount }">{{ r.tempLeaveCount }}</span><span>{{ r.pendingCount }}</span><span>{{ r.maintenanceCount }}</span>
          <span class="free"><strong>{{ r.availableCount }}</strong> / {{ r.capacity }}</span><ChevronRight :size="16" />
        </button>
        <p v-if="!rooms.length" class="empty">暂无房间记录</p>
      </section>
      <section class="card todo">
        <header><h2><ClipboardList :size="18" />待办事项</h2><span :class="{ attention: totalTasks }">{{ counts.ready ? (totalTasks ? '共 ' + totalTasks + ' 项' : '已全部处理') : '读取中' }}</span></header>
        <button v-for="task in tasks" :key="task.id" type="button" class="task jump" :data-task="task.id" @click="emit('open', task.id)">
          <component :is="task.icon" :size="19" :class="{ attention: task.n }" />
          <span><b>{{ task.label }}</b><small>{{ task.note }}</small></span><strong :class="{ attention: task.n }">{{ counts.ready ? task.n : '—' }}</strong><ChevronRight :size="16" />
        </button>
      </section>
    </div>
    <section class="card analysis">
      <header><h2><BarChart3 :size="18" />预约与履约</h2>
        <div class="range" role="group" aria-label="统计时间范围"><button v-for="d in [7, 14, 30]" :key="d" type="button" :aria-pressed="range === d" @click="emit('period', d)">近 {{ d }} 天</button></div>
        <div class="exports"><button type="button" class="btn btn-sm" :disabled="!analytics?.roomStats?.length" @click="emit('csv')"><Download :size="14" />导出统计</button><button type="button" class="btn btn-sm" :disabled="!report?.markdownExport" @click="emit('markdown')"><FileText :size="14" />导出报告</button></div>
      </header>
      <div class="analysis-body">
        <div class="trend"><div class="plot-key"><span>近 {{ range }} 天趋势<template v-if="analytics && analytics.dailyTrend?.length < range"> · {{ analytics.dailyTrend.length }} 天有记录</template></span><span><i></i>预约</span><span><i></i>违约</span></div>
          <HallChart v-if="analytics" class="chart-dark-lg" daily :rows="analytics.dailyTrend" /><div v-else class="empty">{{ failed ? '统计暂不可用' : '正在读取趋势…' }}</div>
        </div>
        <dl v-if="analytics?.overview" class="results">
          <div><dt>有效预约</dt><dd>{{ analytics.overview.totalReservations }} <small>单</small></dd></div>
          <div><dt>预约总时长</dt><dd>{{ analytics.overview.totalStudyHours }} <small>小时</small></dd></div>
          <div><dt>履约完成率</dt><dd>{{ analytics.overview.completionRate }}%</dd></div>
          <div><dt>违约率</dt><dd>{{ analytics.overview.violationRate }}%</dd></div>
          <div><dt title="包括推荐、自然语言、候补等非手动来源">非手动预约占比</dt><dd>{{ analytics.overview.smartSourceRate }}%</dd></div>
        </dl>
      </div>
      <details v-if="report?.report"><summary>查看近 {{ range }} 天分析报告 <small v-if="report.generatedAt"> · {{ report.generatedAt }} 生成</small></summary><div class="report">{{ report.report }}</div></details>
      <details @toggle="hourly = $event.target.open"><summary>查看今日分时预约与历史均值</summary><div class="hourly" v-if="hourly"><div class="plot-key"><span>08:00–21:00</span><span><i></i>今日预约</span><span v-if="samples"><i class="history"></i>历史日均（近 28 天，样本 {{ samples }} 天）</span><span v-else>暂无历史样本</span></div><HallChart class="hour-chart" :rows="snapshot.hourlyCompare" /></div></details>
    </section>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import { CalendarDays, ClipboardList, LayoutGrid, ChevronRight, Download, FileText, BarChart3, Armchair, MessageSquare, Scale } from 'lucide-vue-next'
import { liveDate } from '../stores/realtime'
import { summarize, roomName } from '../utils/hall'
import HallChart from './HallChart.vue'
const props = defineProps({ snapshot: Object, counts: Object, analytics: Object, range: Number, report: Object, failed: Boolean })
const emit = defineEmits(['inspect', 'open', 'period', 'csv', 'markdown'])
const hourly = ref(false)
const samples = computed(() => props.snapshot.hourlyCompare?.[0]?.sampleDays || 0)
const rooms = computed(() => props.snapshot.roomWaterLevels || [])
const totals = computed(() => summarize(rooms.value))
const dateLabel = computed(() => new Date(liveDate.value + 'T12:00:00').toLocaleDateString('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' }))
const tasks = computed(() => [
  { id: 'incidents', icon: Armchair, label: '清台工单', note: '核查占座与物品滞留', n: props.counts.incidents },
  { id: 'appeals', icon: Scale, label: '违约申诉', note: '审核申诉与信用返还', n: props.counts.appeals },
  { id: 'feedback', icon: MessageSquare, label: '报修与反馈', note: '受理报修、回复学生', n: props.counts.feedback }
])
const totalTasks = computed(() => tasks.value.reduce((sum, item) => sum + item.n, 0))
</script>

<style scoped>
.overview { display: grid; gap: 16px; font-variant-numeric: tabular-nums; }
.brief, .metric, .date, header, h2, .room-label, .rate, .range, .exports, .plot-key, .plot-key span { display: flex; align-items: center; }
.brief { gap: 1em; justify-content: space-between; padding: 10px 4px 13px; color: var(--text-secondary); }
.metric { align-items: baseline; gap: 8px; white-space: nowrap; }
.metric b { color: var(--text-primary); font-size: clamp(20px, 1.8vw, 30px); font-weight: 650; }
.metric:nth-child(4) b, .date, h2 svg, .free strong { color: var(--brand); }
.date { gap: 9px; font-size: 16px; font-weight: 650; }
.work, .analysis-body { display: grid; grid-template-columns: minmax(0, 2.05fr) minmax(300px, 1fr); gap: 16px; }
.card { min-width: 0; overflow: hidden; }
header { min-height: 55px; padding: 11px 20px; border-bottom: 1px solid var(--border); gap: 16px; color: var(--text-secondary); flex-wrap: wrap; font-size: 13px; }
h2 { margin: 0 auto 0 0; font-size: 16px; font-weight: 650; gap: 9px; color: var(--text-primary); }
button { color: var(--text-primary); cursor: pointer; }
button:disabled { cursor: default; opacity: .55; }
.jump { background: transparent; border: 0; border-bottom: 1px solid var(--border); width: 100%; font-size: 14px; transition: background .15s; }
.jump:last-child { border-bottom: none; }
.jump:focus-visible { outline-offset: -3px; }
.jump:hover, .jump:focus-visible { background: var(--brand-soft); }
.jump svg { color: var(--text-muted); }
.jump:hover svg { color: var(--brand); }
.room-row { display: grid; grid-template-columns: minmax(122px, 1.3fr) minmax(120px, 1.7fr) repeat(4, .6fr) 1fr 16px; text-align: center; align-items: center; padding: 0 20px; gap: 8px; min-height: clamp(52px, 6.2vh, 74px); }
.room-row.legend { min-height: 40px; color: var(--text-secondary); background: var(--bg-hover); font-size: 12px; }
.room-row > :nth-child(-n+2) { text-align: left; }
.room-label { gap: 10px; }
.room-label strong { font-size: 16px; }
.rate { gap: 9px; color: var(--text-secondary); font-size: 13px; }
.rail { flex: 1; background: var(--bg-muted); height: 7px; border-radius: 2px; overflow: hidden; }
.rail i { display: block; height: 100%; background: var(--brand); transition: width .25s; }
.rail .high { background: var(--warn); }
.free { color: var(--text-secondary); white-space: nowrap; }
.free strong { font-size: 17px; }
.todo { display: grid; grid-template-rows: auto repeat(3, 1fr); }
.task { display: grid; grid-template-columns: 24px 1fr auto 16px; text-align: left; padding: 12px 20px; align-items: center; gap: 12px; }
.task small { color: var(--text-secondary); display: block; margin-top: 4px; font-size: 12px; }
.task strong { font-weight: 600; font-size: 21px; }
.attention, .jump .attention { color: var(--warn); font-weight: 650; }
.analysis header h2 { margin-right: 8px; }
.exports { margin-left: auto; gap: 8px; }
.range { overflow: hidden; border: 1px solid var(--border-strong); border-radius: 5px; }
.range button { padding: 5px 12px; border: none; background: var(--bg-card); color: var(--text-secondary); }
.range button:focus-visible { outline-offset: -2px; }
.range button[aria-pressed=true] { color: var(--brand); background: var(--brand-soft); font-weight: 650; }
.analysis-body { padding: 18px 20px; }
.trend { display: grid; grid-template-rows: auto 1fr; min-width: 0; }
.plot-key { gap: 18px; font-size: 13px; color: var(--text-secondary); flex-wrap: wrap; margin-bottom: 5px; }
.plot-key span { gap: 6px; }
.plot-key i { background: var(--brand); width: 13px; height: 3px; }
.plot-key span:nth-child(3) i { background: var(--danger); width: 9px; height: 9px; }
.plot-key span:nth-child(3) .history { border-top: 2px dashed var(--mine); background: transparent; width: 16px; height: 0; }
.chart-dark-lg, .hour-chart { min-height: clamp(170px, 21vh, 245px); }
.results { margin: 0; padding: 0 6px 0 26px; border-left: 1px solid var(--border); display: flex; flex-direction: column; justify-content: space-between; gap: 5px; }
.results div { display: flex; justify-content: space-between; align-items: center; gap: 4px; }
dt, small, .empty { color: var(--text-secondary); font-weight: 400; }
dd { font-weight: 600; font-size: 17px; margin: 0; }
.empty { text-align: center; padding: 30px 10px; }
details { border-top: 1px solid var(--border); }
summary { cursor: pointer; color: var(--brand); padding: 12px 20px; font-weight: 550; }
.report, .hourly { padding: 5px 20px 20px; color: var(--text-secondary); white-space: pre-wrap; line-height: 1.9; overflow-wrap: anywhere; }
@media(max-width: 1060px) {
  .work, .analysis-body { grid-template-columns: 1fr; }
  .todo { grid-row: 1; grid-template-columns: repeat(3,1fr); grid-template-rows: auto auto; }
  .todo header { grid-column: 1/-1; }
  .task { border-bottom: 0; padding: 14px; gap: 6px; }
  .results { padding: 15px 0 0; border: 0; border-top: 1px solid var(--border); }
  .brief { flex-wrap: wrap; }
}
@media(max-width: 760px) {
  .date { width: 100%; }
  .brief { display: grid; grid-template-columns: 1fr 1fr; gap: 7px; }
  .metric { gap: 5px; font-size: 12px; }
  .date { grid-column: 1/-1; }
  .todo { display: flex; flex-direction: column; }
  .task { padding: 11px 14px; }
  .task small, .hint, .room-row > :nth-child(4), .room-row > :nth-child(5), .room-row > :nth-child(6), .rate .rail { display: none; }
  .room-row { padding: 0 10px; grid-template-columns: 1.6fr 1fr .65fr 1fr 14px; gap: 3px; font-size: 12px; }
  .room-label { gap: 5px; }
  .room-label strong, .free strong { font-size: 14px; }
  header, .analysis-body { padding: 12px; gap: 9px; }
  .analysis header h2 { margin-right: auto; }
  .range button { padding: 5px 7px; font-size: 12px; }
  .exports { margin-left: 0; }
}
</style>
