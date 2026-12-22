<template>
  <section v-if="report" class="card week-card" aria-label="个人自习周报">
    <header class="week-head">
      <div class="week-date"><h2 class="card-title">{{ offset ? '历史自习周报' : '本周自习' }}</h2><span>{{ report.start }} 至 {{ report.end }}</span></div>
      <div class="week-nav">
        <button type="button" class="btn btn-sm" :disabled="offset >= report.maxOffset" @click="offset++"><ChevronLeft :size="14"/> 上一周</button>
        <button type="button" class="btn btn-sm" :disabled="!offset" @click="offset = 0">本周</button>
        <button type="button" class="btn btn-sm" :disabled="!offset" @click="offset--">下一周 <ChevronRight :size="14"/></button>
      </div>
    </header>
    <div class="week-body">
      <div class="week-summary">
        <div class="week-total" :data-minutes="report.minutes"><span>累计自习</span><div><template v-if="report.minutes >= 60"><strong>{{ Math.floor(report.minutes / 60) }}</strong> 小时 </template><strong>{{ report.minutes % 60 }}</strong> 分钟</div><small>{{ change }}</small></div>
        <div class="week-counts"><div>自习天数<b>{{ report.active }} 天</b></div><div>最长连续<b>{{ report.longest }} 天</b></div></div>
      </div>
      <div class="week-chart">
        <div class="chart-caption"><b>每日时长</b><span><i></i>所选周 <i class="prior"></i>上周同期</span></div>
        <div class="plot">
          <div class="scale"><span>{{ ceiling / 60 }}小时</span><span>{{ ceiling / 120 }}小时</span><span>0</span></div>
          <div class="columns">
            <button v-for="(day, i) in report.days" :key="day.date" class="day-column" type="button" :disabled="day.future" :aria-pressed="picked === i" :aria-label="day.date + (day.future ? ' 尚未到来' : ' 自习' + duration(day.minutes))" :data-date="day.date" @pointerenter="!day.future && (picked = i)" @focus="picked = i" @click="picked = i">
              <span class="bars"><small v-if="day.future">未到</small><template v-else><i class="prior" :style="bar(day.previous)"></i><i :style="bar(day.minutes)"></i></template></span>
              <span>{{ day.date === report.today ? '今天' : day.label }}</span>
            </button>
          </div>
        </div>
        <div class="day-detail" v-if="selected"><span><b>{{ selected.date.slice(5) }}</b> · {{ duration(selected.minutes) }} · {{ selected.sessions }} 场</span><span>上周同期 {{ selected.previous == null ? '记录不完整' : duration(selected.previous) }}</span><button type="button" :disabled="!selected.sessions" @click="emit('records', selected.date)">{{ selected.sessions ? '查看当天预约' : '当天无签到' }}</button></div>
      </div>
      <aside class="week-aside">
        <b>{{ report.minutes ? '自习习惯' : '这一周还没有自习时长' }}</b>
        <div v-if="report.favorite" class="seat-line">{{ report.favorite.label }} · {{ report.favorite.count }} 次</div>
        <div v-if="report.peak?.minutes">{{ report.peak.label }}自习最多，共 {{ duration(report.peak.minutes) }}</div>
        <p>{{ report.minutes ? report.advice : '可以先选一个方便的时段，从 30 分钟开始。' }}</p>
        <router-link v-if="report.suggestion" class="week-link" :to="{ path: '/', query: report.suggestion }">查看明天 {{ report.suggestion.start }}–{{ report.suggestion.end }} 的余位 <ArrowRight :size="15"/></router-link>
        <router-link v-else class="week-link" to="/">去空间导览台找座 <ArrowRight :size="15"/></router-link>
      </aside>
    </div>
    <footer>按签到至签退计时，包含暂离，最晚计至预约结束。{{ offset ? '历史周按周一至周日统计。' : '本周和上周同期均统计到' + nowLabel + '，未来日期不计入对比。' }}</footer>
  </section>
  <section v-else class="card week-card">暂时无法生成周报，请刷新统计或查看 90 天画像。</section>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { ArrowRight, ChevronLeft, ChevronRight } from 'lucide-vue-next'
import { studyWeek, duration } from '../utils/studyWeek'
const props = defineProps({ data: { type: Object, required: true } })
const emit = defineEmits(['records'])
const offset = ref(0)
const picked = ref(0)
const report = computed(() => studyWeek(props.data, offset.value))
watch(() => report.value?.start, () => {
  const r = report.value
  if (!r) return
  const best = r.days.findIndex(d => d.date === r.best?.date && d.minutes > 0)
  picked.value = best >= 0 ? best : Math.max(0, r.days.filter(d => !d.future).length - 1)
}, { immediate: true })
const selected = computed(() => report.value?.days[picked.value])
const nowLabel = computed(() => (report.value.days.find(d => d.date === report.value.today)?.label || '') + ' ' + report.value.time)
const ceiling = computed(() => Math.max(1, Math.ceil(Math.max(...report.value.days.flatMap(d => [d.minutes || 0, d.previous || 0])) / 60)) * 60)
const bar = minutes => ({ height: (minutes || 0) / ceiling.value * 100 + '%', minHeight: minutes > 0 ? '2px' : '0' })
const change = computed(() => {
  const r = report.value
  if (r.previous == null) return '上周记录不完整，暂不比较'
  const delta = r.minutes - r.previous
  if (!delta) return r.minutes ? '与上周同期持平' : '两周同期均无自习时长'
  return '比上周同期' + (delta > 0 ? '多 ' : '少 ') + duration(Math.abs(delta))
})
</script>
<style scoped>
.week-card { padding: 16px 20px 12px; color: var(--text-secondary); font-size: 13px; font-variant-numeric: tabular-nums; }
.week-head,.week-date,.week-nav,.week-counts,.chart-caption,.day-detail,.week-link { display:flex; align-items:center; gap:10px; flex-wrap:wrap; }
.week-head,.chart-caption { justify-content:space-between; }
.week-nav { gap:5px; }
.week-head { border-bottom:1px solid var(--border); padding-bottom:12px; }
.week-nav button:disabled { opacity:.45; cursor:default; }
.week-body { display:grid; grid-template-columns:minmax(200px, .85fr) minmax(365px, 2.1fr) minmax(220px, 1fr); gap:24px; padding:18px 0 12px; }
.week-body > * { min-width:0; }
.week-summary { display:flex; flex-direction:column; justify-content:space-between; padding:4px 0 12px; gap:16px; }
.week-total strong { color:var(--brand); font-size:34px; line-height:1.7; letter-spacing:-1px; }
.week-total small,footer { font-size:12px; line-height:1.6; }
.week-counts { gap:22px; }
.week-counts b { display:block; margin-top:5px; font-size:17px; }
b { color:var(--text-primary); }
.chart-caption span { display:flex; align-items:center; gap:6px; font-size:12px; }
.week-chart i { display:block; width:9px; height:9px; border-radius:2px; background:var(--brand); }
.week-chart i.prior { background:var(--text-muted); opacity:.5; }
.plot { display:grid; grid-template-columns:44px minmax(0,1fr); margin:15px 0 9px; }
.scale { white-space:nowrap; display:flex; flex-direction:column; justify-content:space-between; height:100px; padding-right:6px; text-align:right; font-size:11px; line-height:1; }
.columns { display:grid; grid-template-columns:repeat(7,1fr); position:relative; }
.columns::before { content:''; position:absolute; inset:0 0 auto; height:100px; border-block:1px solid var(--border); background:linear-gradient(transparent 49%,var(--border) 49%,var(--border) 50%,transparent 50%); pointer-events:none; }
.day-column { color:var(--text-secondary); position:relative; font-size:12px; border:0; background:transparent; padding:0 0 3px; cursor:pointer; border-radius:5px; }
.day-column[aria-pressed=true] { background:var(--brand-soft); color:var(--brand); font-weight:700; }
.day-column:disabled { cursor:default; color:var(--text-muted); }
.bars { display:flex; justify-content:center; align-items:flex-end; height:100px; gap:3px; margin-bottom:6px; }
.bars small { padding-bottom:8px; font-size:11px; }
.bars i { width:21%; max-width:17px; border-radius:3px 3px 0 0; }
.day-detail { font-size:12px; gap:4px 10px; min-height:23px; }
.day-detail button,.week-link { font-size:12.5px; color:var(--brand); background:none; border:0; padding:0; font-weight:650; cursor:pointer; }
.week-link { gap:4px; }
.day-detail button:disabled { color:var(--text-muted); cursor:default; font-weight:400; }
.day-detail button:not(:disabled):hover,.week-link:hover { text-decoration:underline; }
.week-aside { border-left:1px solid var(--border); padding-left:20px; line-height:1.65; }
.seat-line { margin-top:8px; color:var(--brand); font-weight:650; }
.week-aside p { margin:8px 0 12px; }
footer { border-top:1px solid var(--border); padding-top:9px; }
@media(max-width:1000px){.week-body { grid-template-columns:1fr 2fr; gap:15px; }.week-aside { grid-column:1/-1; border:0; background:var(--bg-subtle); padding:12px; border-radius:6px; }}
@media(max-width:720px){.week-card { padding:12px; }.week-chart .scale { font-size:10.5px; }.week-chart .day-detail { display:grid;grid-template-columns:minmax(0,1fr) auto;gap:3px 6px; }.day-detail button { grid-column:2; grid-row:1 / 3; min-height:36px; }.week-body { grid-template-columns:minmax(0,1fr); }.week-summary { flex-direction:row; flex-wrap:wrap; align-items:center; gap:10px; padding:0; }.week-total strong { font-size:26px; }.week-counts { gap:14px; font-size:12px; }.plot { grid-template-columns:47px minmax(0,1fr); }.week-date { gap:6px; flex-wrap:wrap; }.week-date span { font-size:12px; }.week-nav button { min-height:34px; }.day-detail { min-height:44px; }.day-column { font-size:11px; }.bars { gap:2px; }}
</style>
