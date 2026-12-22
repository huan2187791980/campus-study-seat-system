<template>
  <section class="usage" aria-label="资源利用诊断" :aria-busy="busy">
    <div class="usage-top">
      <h2>资源利用诊断</h2>
      <span v-if="data">{{ data.start }} 至 {{ data.end }} · 截至昨天</span>
      <div class="periods" role="group" aria-label="诊断周期">
        <button v-for="n in [7,14,30]" :key="n" :aria-pressed="period === n" @click="period = n">近 {{ n }} 天</button>
      </div>
    </div>
    <div v-if="failed" role="alert" class="card message">诊断数据未能更新。{{ data ? '当前保留上次结果。' : '' }} <button class="btn btn-sm" @click="load">重新读取</button></div>
    <div v-if="!data && busy" class="card message">正在统计截至昨天的签到时长…</div>
    <div v-else-if="data && !stats.rooms.length" class="card message">暂无开放且有可用座位的自习室。</div>
    <template v-else-if="room">
      <section class="card usage-main">
        <div class="metrics">
          <div><span>全馆座时利用率</span><strong>{{ percent(stats.rate) }}</strong><small>累计占用 {{ hoursText(stats.used) }}</small></div>
          <div><span>最高时段平均利用率</span><strong>{{ stats.busiest ? stats.busiest.code + ' 室 · ' + percent(stats.busiest.peak.rate) : '样本不足' }}</strong><small>{{ stats.busiest ? timeRange(stats.busiest.peak.h) + ' 时段平均' : '暂不排序' }}</small></div>
          <div><span>未使用座位</span><strong>{{ stats.sparse === stats.rooms.length ? '—' : stats.idle + ' 座' }}</strong><small>{{ stats.sparse ? stats.sparse + ' 间样本不足，已排除' : '统计期内无有效签到' }}</small></div>
          <div><span>低使用座位</span><strong>{{ stats.sparse === stats.rooms.length ? '—' : stats.low + ' 座' }}</strong><small>有使用，利用率低于 5%</small></div>
        </div>
        <div class="map-title"><h3>各室分时利用率</h3><span>滑过查看时段，点击切换房间</span><div class="key">本期相对强度 <span>0%</span><span class="ramp"><i v-for="n in [0,1,2,3,4]" :key="n" :data-level="n"></i></span><span>{{ percent(scaleMax) }}</span><i data-level="5"></i>≥80%</div></div>
        <div class="matrix-scroll">
          <div class="matrix" :style="{ '--count': stats.hours.length, minWidth: 110 + stats.hours.length * 54 + 'px' }" @pointerleave="preview=null">
            <div class="axis"><span>房间</span><span v-for="h in stats.hours" :key="h">{{ String(h).padStart(2,'0') }}:00</span></div>
            <div v-for="r in stats.rooms" :key="r.id" class="hour-row">
              <button class="room-pick" :aria-pressed="r.id === room.id" @click="selectRoom(r)">{{ r.code }} 室 <small>{{ percent(r.rate) }}</small></button>
              <button v-for="h in stats.hours" :key="h" class="tile" :class="{chosen: focusRoom.id === r.id && focusHour === h}" :data-level="level(r.slots[h].rate)" :disabled="!r.open[h]" :aria-label="r.code + ' 室 ' + timeRange(h) + ' ' + percent(r.slots[h].rate)" @pointerenter="preview={r,h}" @focus="preview={r,h}" @blur="preview=null" @click="selectRoom(r,h)">{{ percent(r.slots[h].rate) }}</button>
            </div>
          </div>
        </div>
        <div class="insight" v-if="focusRoom && focusHour != null">
          <div><b>{{ focusRoom.code }} 室 · {{ timeRange(focusHour) }}</b><strong>{{ percent(focusRoom.slots[focusHour].rate) }}</strong></div>
          <span>{{ dispatchAdvice(stats.rooms,focusRoom,focusHour) }}</span>
          <button class="btn btn-sm" @click="emit('inspect',focusRoom.id)">查看该室巡检 <ArrowRight :size="14"/></button>
        </div>
      </section>
      <section class="card seat-panel">
        <div class="seat-header"><h3>{{ room.code }} 室座位明细</h3>
          <select aria-label="诊断房间" :value="room.id" @change="selectRoom(stats.rooms.find(r=>String(r.id)===$event.target.value))"><option v-for="r in stats.rooms" :key="r.id" :value="r.id">{{ r.name }}</option></select>
          <span>{{ room.seats.length }} 座 · {{ room.activeDays }} 天有签到</span>
          <div class="periods" role="group" aria-label="座位使用筛选"><button v-for="f in filters" :key="f.key" :disabled="f.key !== 'all' && !room.reliable" :aria-pressed="filter===f.key" @click="filter=f.key">{{ f.label }} {{ f.n }}</button></div>
        </div>
        <p v-if="!room.reliable" class="note">有效签到不足 {{ stats.minimum }} 天，暂不判断闲置或低使用。建议先核对房间开放记录。</p>
        <p v-else class="note">{{ room.idle.length ? '优先核查未使用座位的桌贴、照明和插座。' : room.low.length ? '可对照同室座位，检查照明、噪声或通行条件。' : '本室没有低使用或未使用座位。' }} 按使用时长从少到多排列，点击座位可定位到设施管理。</p>
        <div class="seat-list">
          <button v-for="s in filtered" :key="s.id" class="usage-seat" :data-seat="s.id" @click="emit('locate',room.id,s.id)">
            <span><b>{{ s.no }}</b><span :class="{flag:room.reliable && s.rate < .05}">{{ !s.seconds && room.reliable ? '未使用' : percent(s.rate) }}</span></span>
            <div class="rail"><i :style="{width:s.rate*100+'%'}"></i></div>
            <small>{{ hoursText(s.seconds) }} · {{ s.last ? '最近 '+s.last.slice(5) : '无签到记录' }}</small>
          </button>
        </div>
        <div v-if="!filtered.length" class="message">该室在本周期内没有符合筛选条件的座位。</div>
      </section>
      <details class="card method"><summary>统计口径与判断条件</summary><p>取截至昨天的 {{ period }} 个自然日。按现有开放房间、营业时间和可用座位估算容量，未追溯历史封座及临时闭馆。利用率为签到占用时长除以可用座时，包含暂离，最晚计至签退、预约结束和闭馆时间中的最早一项。同座重叠时段只计一次，取消、未签到和缺少签退的记录不计。</p><p>至少有 {{ stats.minimum }} 天有效签到的房间才参与高峰排序和低使用判断。图中为时段平均值，灰色代表没有占用，横线代表未开放。绿色按所选周期的全馆最高时段平均值分成四档，色阶上限为 80%，切换周期请以数字为准。平均利用率达到 80% 时，优先比较同一小时完整开放且低至少 15 个百分点的房间。建议仅供巡检参考，不会自动封座或调整预约。</p></details>
    </template>
  </section>
</template>
<script setup>
import { computed, ref, watch, shallowRef } from 'vue'
import { ArrowRight } from 'lucide-vue-next'
import { api } from '../api/http'
import { diagnose, percent, hoursText, timeRange, dispatchAdvice } from '../utils/roomUsage'
const emit = defineEmits(['inspect','locate'])
const period = ref(7), data = shallowRef(null), busy = ref(false), failed = ref(false)
const selectedId = ref(null), hour = ref(null), preview = shallowRef(null), filter = ref('all')
let request = 0
const stats = computed(()=>data.value ? diagnose(data.value) : null)
const room = computed(()=>stats.value?.rooms.find(r=>r.id===selectedId.value) || stats.value?.busiest || stats.value?.rooms[0])
const focusRoom = computed(()=>preview.value?.r || room.value)
const focusHour = computed(()=>preview.value?.h ?? hour.value ?? room.value?.peak?.h ?? room.value?.open.findIndex(n=>n>0))
const filters = computed(()=>[{key:'all',label:'全部',n:room.value.seats.length},{key:'idle',label:'未使用',n:room.value.reliable ? room.value.idle.length : '—'},{key:'low',label:'低使用',n:room.value.reliable ? room.value.low.length : '—'}])
const filtered = computed(()=>filter.value==='all' ? room.value.seats : room.value[filter.value])
const scaleMax = computed(() => Math.min(.8, Math.max(.01, ...stats.value.rooms.map(r=>r.peak?.rate || 0))))
function level(rate) {
  if (rate==null) return -1
  if (rate>=.8) return 5
  if (!rate) return 0
  return Math.ceil(4 * rate / scaleMax.value)
}
function selectRoom(r,h=null) {
  selectedId.value=r.id; hour.value=h; preview.value=null; filter.value='all'
}
async function load() {
  const id=++request, days=period.value
  if (data.value?.days!==days) data.value=null
  busy.value=true; failed.value=false; preview.value=null
  try {
    const res=await api.roomUsage(days)
    if (id!==request) return
    if (res.data?.days!==days || !Array.isArray(res.data?.rooms)) throw Error('统计结果不完整')
    data.value=res.data; preview.value=null; hour.value=null
    if (!room.value?.reliable) filter.value='all'
  } catch { if(id===request) failed.value=true }
  finally { if(id===request) busy.value=false }
}
watch(period,()=>{filter.value='all';load()},{immediate:true})
defineExpose({load})
</script>
<style scoped>
.usage { display:grid; grid-template-columns:minmax(0,1fr); gap:14px; color:var(--text-secondary); font-size:13px; font-variant-numeric:tabular-nums; }
.usage-top,.map-title,.seat-header,.periods,.key,.insight,.insight>div,.usage-seat>span { display:flex; align-items:center; flex-wrap:wrap; gap:12px; }
.usage-top { padding:4px 0; }
h2,h3,b,strong { margin:0; color:var(--text-primary); font-weight:650; }
h2 { font-size:18px; } h3 { font-size:15px; }
button,select { cursor:pointer; color:inherit; font:inherit; }
button { border:0; background:none; } button:disabled { cursor:default; }
select,.periods { border:1px solid var(--border-strong); background:var(--bg-card); border-radius:6px; }
select { padding:5px 8px; max-width:100%; }
.periods { margin-left:auto; gap:0; overflow:hidden; }
.periods button { padding:7px 13px; }
.periods button:disabled { opacity:.55; }
.periods button[aria-pressed=true],.room-pick[aria-pressed=true] { background:var(--brand-soft); color:var(--brand); font-weight:650; }
.usage-main,.seat-panel { min-width:0; padding:0 20px 16px; }
.metrics { display:grid; grid-template-columns:repeat(4,1fr); border-bottom:1px solid var(--border); padding:19px 0; }
.metrics>div { display:grid; gap:5px; padding-left:24px; border-left:1px solid var(--border); }
.metrics>div:first-child { padding:0; border:0; }
.metrics strong { font-size:clamp(18px,1.65vw,25px); }
.metrics>div:first-child strong,.insight strong { color:var(--brand); }
small { font-size:12px; }
.map-title,.seat-header { padding:16px 0 12px; }
.key { margin-left:auto; gap:6px; font-size:12px; }
.key i { width:13px; height:11px; border-radius:2px; }
.ramp { display:inline-flex; gap:2px; }
.key>i { margin-left:7px; }
.matrix-scroll { overflow-x:auto; padding-bottom:6px; }
.axis,.hour-row { display:grid; align-items:stretch; grid-template-columns:100px repeat(var(--count),minmax(0,1fr)); gap:4px; text-align:center; font-size:12px; margin-bottom:4px; }
.axis { padding:4px 0; }
.axis span:first-child { text-align:left; padding-left:8px; }
.room-pick { display:flex; align-items:center; justify-content:space-between; padding:4px 7px; border-radius:5px; }
.room-pick small { font-size:11px; }
.tile { height:42px; border-radius:4px; color:var(--text-primary); font-weight:550; padding:0; }
.tile[data-level='-1'] { background:var(--bg-subtle); color:var(--text-muted); }
[data-level='0'] { background:var(--bg-muted); color:var(--text-secondary); }
[data-level='1'] { background:#e1f1e9; color:#214739; }
[data-level='2'] { background:#b0dac8; color:#143928; }
[data-level='3'] { background:#68b294; color:#092f21; }
[data-level='4'] { background:#21654e; color:white; }
[data-level='5'] { background:#a55416; color:white; }
html[data-ambience='night'] [data-level='1'] { background:#16382f; color:#d5f1e8; }
html[data-ambience='night'] [data-level='2'] { background:#245846; color:#effdf7; }
html[data-ambience='night'] [data-level='3'] { background:#348167; color:white; }
html[data-ambience='night'] [data-level='4'] { background:#69d7ae; color:#0a3024; }
.tile.chosen,.tile:focus-visible { outline:2px solid var(--text-primary); outline-offset:-2px; box-shadow:inset 0 0 0 3px var(--bg-card); }
.insight { background:var(--bg-subtle); border-left:3px solid var(--brand); padding:12px 14px; line-height:1.6; gap:8px 18px; }
.insight .btn { margin-left:auto; color:var(--brand); }
.insight strong { font-size:16px; }
.seat-list { display:grid; grid-template-columns:repeat(auto-fill,minmax(180px,1fr)); gap:9px; }
.usage-seat { text-align:left; padding:10px 12px; border:1px solid var(--border); border-radius:6px; }
.usage-seat:hover,.usage-seat:focus-visible { background:var(--brand-soft); border-color:var(--brand); }
.usage-seat>span { justify-content:space-between; }
.usage-seat small { font-size:11.5px; }
.flag { color:var(--warn); font-weight:650; }
.rail { height:4px; margin:9px 0 7px; background:var(--bg-muted); overflow:hidden; border-radius:2px; }
.rail i { display:block; height:100%; background:var(--brand); }
.note { margin:0 0 14px; line-height:1.65; }
.method,.message { padding:14px 20px; line-height:1.7; }
summary { cursor:pointer; color:var(--brand); font-weight:600; }
@media(max-width:800px){.usage-main,.seat-panel { padding:0 12px 12px; }.metrics { grid-template-columns:repeat(2,minmax(0,1fr)); gap:16px 6px; }.metrics>div { padding-left:10px; }.metrics>div:nth-child(3) { border:0; padding-left:0; }.metrics strong { font-size:16px; }.metrics small { font-size:11px; }.periods,.key { margin-left:0; }.key { font-size:11px; gap:4px; }.periods button { padding:8px 10px; }.seat-list { grid-template-columns:repeat(2,minmax(0,1fr)); }.usage-seat { padding:9px; }.room-pick,.axis span:first-child { position:sticky; left:0; background:var(--bg-card); z-index:1; }.room-pick[aria-pressed=true] { background:color-mix(in srgb,var(--brand) 12%,var(--bg-card)); }.insight .btn { margin-left:0; }.usage-top,.map-title,.seat-header { gap:8px; }}
</style>
