<template>
  <main class="hall" :class="{ idle: fullscreen && !controls, replaying: replay }" @pointermove="wake" @pointerdown="wake" @keydown="wake">
    <header class="mast">
      <div class="identity"><span class="brand-icon"><BookOpen :size="21" /></span><h1>{{ replay ? '签到回放' : '图书馆全馆实况' }}</h1></div>
      <div v-if="replay" class="history-days" role="group" aria-label="回放日期" :aria-busy="loading">
        <button class="btn earlier" aria-label="上一个有记录的日期" :disabled="loading || dayIndex + 1 >= dates.length" @click="open(dates[dayIndex+1])"><ChevronLeft :size="17" /></button>
        <select aria-label="选择回放日期" :value="day" :disabled="loading" @change="changeDate">
          <option v-for="(d,i) in dates" :key="d" :value="d">{{ d }}{{ d === liveDate ? ' · 今天' : i === 0 ? ' · 最近' : '' }}</option>
        </select>
        <button class="btn later" aria-label="下一个有记录的日期" :disabled="loading || dayIndex <= 0" @click="open(dates[dayIndex-1])"><ChevronRight :size="17" /></button>
      </div>
      <div v-else class="schedule"><span class="signal" :class="{ warn: !streaming || fault }"><i v-if="streaming && !fault" :key="realtimeState.lastSignalMs"></i>{{ fault ? '更新受阻' : streaming ? '实时连接' : '定时更新' }}</span><span>08:00–21:00</span><b :class="{ warn: closing }">{{ opening }}</b></div>
      <div class="clock"><span>{{ replay ? loading ? '读取中' : '回放时刻' : liveDate }}</span><strong :class="{ 'replay-label': replay }">{{ replay ? timeLabel(position) : liveClock }}</strong></div>
      <nav class="controls" aria-label="展示操作">
        <button class="btn" title="更新数据" aria-label="更新数据" :disabled="replay ? loading : busy" @click="replay ? open(day) : refresh()"><RefreshCw :size="16" /></button>
        <button class="btn" @click="toggleScreen"><component :is="fullscreen ? Minimize2 : Maximize2" :size="16" />{{ fullscreen ? '退出全屏' : '全屏' }}</button>
        <router-link class="btn" to="/admin" @click="leaveFullscreen"><ArrowLeft :size="16" />管理工作台</router-link>
      </nav>
    </header>
    <div v-if="fault || screenError" class="problem" role="alert">{{ fault || screenError }} <button class="btn" v-if="fault" @click="refresh">重试</button></div>
    <section class="scene" v-if="rooms.length">
      <aside v-if="replay" class="summary playback-summary">
        <div class="hero"><h2>回放时刻</h2><strong class="historic-clock">{{ timeLabel(position) }}</strong><div class="split"><span>占用座位</span><b>{{ totals.occupiedCount }} / {{ totals.capacity }}</b></div><div class="split"><span>占用率</span><b>{{ totals.rate ?? 0 }}%</b></div></div>
        <div class="replay-stats"><h2>截至回放时刻</h2><div class="split"><span>累计签到</span><strong>{{ spans.filter(s => s.enter <= position).length }} 次</strong></div><div class="split"><span>累计离座</span><strong>{{ spans.filter(s => s.leave != null && s.leave <= position).length }} 次</strong></div></div>
        <p>按签到和离座记录回放。暂离保留座位，同一座位只计一次。</p>
        <button class="btn" @click="exit">返回实时座位</button>
      </aside>
      <aside v-else class="summary">
        <div class="hero">
          <h2><Armchair :size="19" />当前空位</h2>
          <div class="big"><strong>{{ totals.availableCount }}</strong><span> / {{ totals.capacity }} 座</span></div>
          <div class="split"><span title="在座、暂离和当前时段待签座位占可用座位的比例">可用座位占用率</span><b>{{ totals.rate == null ? '—' : totals.rate + '%' }}</b></div>
          <div class="composition" aria-hidden="true"><i v-for="s in states" :key="s.key" :class="s.tone" :style="{ flex: totals[s.key] }"></i></div>
        </div>
        <dl class="counts">
          <div v-for="s in states.slice(0, 4)" :key="s.key"><dt><i class="swatch" :class="s.tone"></i>{{ s.label }}</dt><dd>{{ totals[s.key] }}</dd></div>
        </dl>
        <div class="today"><h2>今日预约</h2><div class="split"><span>有效预约</span><strong>{{ snap.todayBookedCount ?? '—' }} <small>单</small></strong></div><div class="split"><span>已完成</span><strong>{{ snap.completedTodayCount ?? '—' }} <small>单</small></strong></div></div>
      </aside>
      <section class="map">
        <div class="map-heading"><h2><Layers :size="19" />主图书馆 <small>1–4 层</small></h2>
          <button v-if="replay" class="btn replay-toggle" @click="exit"><ArrowLeft :size="15" />返回实时</button>
          <div v-else class="switch" role="group" aria-label="图层切换"><button :aria-pressed="!heat" @click="heat = false">实时座位</button><button :aria-pressed="heat" @click="heat = true">预约热度</button><button class="replay-open" :disabled="loading || !updated" @click="open()"><Play :size="13" />{{ loading ? '读取中' : '历史回放' }}</button></div>
        </div>
        <div class="plan-window">
          <div v-if="note" class="map-note" role="status">{{ note }} <button @click="note = ''">关闭</button></div>
          <LibraryOverviewPlan v-if="updated" :replay-mode="replay" :changed-seats="changedSeats" :rooms="rooms" :hall-desks="desks" :heat-mode="heat" :ambience-phase="activePhase" />
          <div v-else class="empty">{{ fault ? '座位图不可用' : '正在读取座位…' }}</div>
        </div>
        <div class="playbar" v-if="replay">
          <button class="btn" @click="toggle"><component :is="playing ? Pause : Play" :size="14" />{{ playing ? '暂停' : position >= until ? '重播' : '播放' }}</button>
          <time>08:00</time><input aria-label="回放时刻" type="range" min="480" :max="until" step="1" :value="position" :aria-valuetext="timeLabel(position)" @pointerdown="stop" @input="seek($event.target.valueAsNumber)" /><time>{{ timeLabel(until) }}</time>
          <button class="btn" :disabled="position >= until" @click="stop(); step()">下一变化</button>
        </div>
        <div v-else-if="heat" class="key heat-key"><span v-if="!maxHeat">暂无预约记录</span><template v-else><span>预约次数</span><span>0</span><i></i><span>{{ maxHeat }} 次</span></template><span><i class="swatch maint"></i>维护</span></div>
        <div v-else class="key"><span v-for="s in states" :key="s.key"><i class="swatch" :class="s.tone"></i>{{ s.label }}</span></div>
      </section>
      <aside class="side">
        <section class="floors"><h2>各层占用率</h2>
          <div v-for="r in rooms" :key="r.roomId" class="floor">
            <div class="split"><span><b>{{ r.roomCode }}</b> {{ roomName(r) }}</span><strong>{{ r.occupancyRate }}%</strong></div>
            <div class="track"><i :class="{ hot: r.occupancyRate >= 80 }" :style="{width: Math.min(100, r.occupancyRate) + '%'}"></i></div>
          </div>
        </section>
        <section class="activity"><div class="split"><h2>{{ replay ? '进出记录' : '馆内动态' }}</h2><span class="warn" v-if="!replay && snap.pendingIncidentsCount">待清台 {{ snap.pendingIncidentsCount }} 起</span></div>
          <div v-if="!replay" class="sync-line" :title="'座位图更新于 ' + (updated || '读取中')"><span v-if="streaming && !fault">{{ signalAge === 0 ? '刚刚收到服务器信号' : signalAge + ' 秒前收到服务器信号' }}</span><span v-else>{{ updated ? '上次同步 ' + updated : '等待同步' }}</span></div>
          <div class="events" aria-live="polite"><div class="event" :class="{ fresh: replay ? ev.at === position : ev.key === newEvent }" v-for="ev in events.slice(0, 5)" :key="ev.key"><time>{{ ev.when }}</time><b>{{ ev.where }}</b><span>{{ ev.action }}</span></div><p class="quiet" v-if="!events.length">{{ replay ? '此时尚无进出记录' : minutes >= 1260 ? '已闭馆，暂无新动态' : '暂无新动态' }}<button v-if="!replay && snap.completedTodayCount" @click="open()">查看历史回放</button></p></div>
        </section>
      </aside>
    </section>
    <section v-else class="empty" role="status">{{ fault ? '等待重新连接' : '正在读取全馆实况…' }}</section>
    <section class="history">
      <div v-if="replay" class="history-title">
        <h2><ChartNoAxesCombined :size="19" />分时使用情况</h2>
        <span class="seek-hint"><span>移动鼠标查看座位</span><span>轻触或滑动查看座位</span></span>
        <div class="legend"><span><i class="booked"></i>小时内有预约</span><span><i class="occupied-line"></i>签到占用</span></div>
        <button class="btn peak-jump" :disabled="loading" @click="seek(curve.peak.at)">跳到高峰 · {{ timeLabel(curve.peak.at) }} · {{ curve.peak.count }} 座</button>
      </div>
      <div v-else class="history-title"><h2><ChartNoAxesCombined :size="19" />分时预约座位数</h2><div class="legend"><span><i></i>今日预约</span><span v-if="samples"><i class="baseline"></i>历史日均（近 28 天，样本 {{ samples }} 天）</span><span v-else>暂无历史样本</span></div></div>
      <HallChart :key="replay ? day : 'live'" :rows="replay ? hourly : snap.hourlyCompare" :points="replay ? curve.points : undefined" :occupied="totals.occupiedCount" :position="replay ? position : null" :until="until" @seek="seek" />
    </section>
  </main>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ChevronLeft, ChevronRight, Play, Pause, BookOpen, Armchair, Layers, ChartNoAxesCombined, RefreshCw, ArrowLeft, Maximize2, Minimize2 } from 'lucide-vue-next'
import LibraryOverviewPlan from '../components/LibraryOverviewPlan.vue'
import HallChart from '../components/HallChart.vue'
import { roomName, useHallPlan, summarize } from '../utils/hall'
import { timeLabel, useHallReplay } from '../utils/hallReplay'
import { liveClock, liveDate, realtimeState } from '../stores/realtime'
import { activePhase } from '../stores/ambience'

const live = useHallPlan()
const { snap, maxHeat, busy, updated, fault, refresh, streaming, signalAge } = live
const { dates, day, dayIndex, hourly, curve, replay, playing, loading, note, spans, position, until, recent, rooms, desks, stop, seek, step, toggle, exit, open } = useHallReplay(live.rooms, live.desks)
function changeDate(event) {
  const requested = event.target.value
  event.target.value = day.value
  open(requested)
}
const totals = computed(() => replay.value ? summarize(rooms.value) : live.totals.value)
const events = computed(() => replay.value ? recent.value : live.events.value)
const newEvent = ref(null)
const changedSeats = ref(new Set())
let eventTimer, deskTimer
function light(keys) {
  clearTimeout(deskTimer)
  changedSeats.value = new Set([...changedSeats.value, ...keys])
  deskTimer = setTimeout(() => { changedSeats.value = new Set() }, replay.value ? 1350 : 3800)
}
watch(desks, (next, previous) => {
  if (replay.value && !playing.value) { if (changedSeats.value.size) changedSeats.value = new Set(); return }
  const changed = []
  for (const [code, seats] of Object.entries(next)) seats.forEach((d, i) => {
    const old = previous?.[code]?.[i]
    if (old && old.state !== d.state) changed.push(code + '-' + d.no)
  })
  if (changed.length) light(changed)
})
watch(() => live.events.value[0]?.key, (key, old) => {
  if (replay.value || !key || (!old && !realtimeState.lastEvent)) return
  clearTimeout(eventTimer)
  newEvent.value = key
  const where = live.events.value[0].where
  if (/^\d{3}-[A-Z]\d{2}$/.test(where)) light([where])
  eventTimer = setTimeout(() => { newEvent.value = null }, 4500)
})
onBeforeUnmount(() => { clearTimeout(eventTimer); clearTimeout(deskTimer) })
const heat = ref(false)
watch(replay, () => { heat.value = false; changedSeats.value = new Set(); newEvent.value = null })
const fullscreen = ref(false)
const controls = ref(true)
const screenError = ref('')
const samples = computed(() => snap.value.hourlyCompare?.[0]?.sampleDays || 0)
const states = [
  { key: 'inUseCount', label: '在座', tone: 'used' }, { key: 'tempLeaveCount', label: '暂离', tone: 'away' },
  { key: 'pendingCount', label: '待签', tone: 'waiting' }, { key: 'maintenanceCount', label: '维护', tone: 'maint' },
  { key: 'availableCount', label: '空闲', tone: 'free' }
]
const minutes = computed(() => Number(liveClock.value.slice(0, 2)) * 60 + Number(liveClock.value.slice(3, 5)))
const closing = computed(() => minutes.value >= 1230 && minutes.value < 1260)
const opening = computed(() => {
  if (minutes.value < 480) return '尚未开馆'
  const left = 1260 - minutes.value
  if (left <= 0) return '今日已闭馆'
  const h = Math.floor(left / 60), m = left % 60
  return `距闭馆 ${h ? h + ' 小时' : ''}${m ? m + ' 分' : ''}`
})
let hideTimer
function wake() {
  clearTimeout(hideTimer)
  controls.value = true
  if (fullscreen.value) hideTimer = setTimeout(() => { controls.value = false }, 2800)
}
function onChange() { fullscreen.value = !!document.fullscreenElement; wake() }
async function leaveFullscreen() { if (document.fullscreenElement) await document.exitFullscreen().catch(() => {}) }
async function toggleScreen() {
  screenError.value = ''
  try {
    if (document.fullscreenElement) await leaveFullscreen()
    else await document.documentElement.requestFullscreen()
  } catch { screenError.value = '浏览器未允许全屏，可使用浏览器全屏快捷键。' }
}
onMounted(() => { onChange(); document.addEventListener('fullscreenchange', onChange) })
onBeforeUnmount(() => { clearTimeout(hideTimer); document.removeEventListener('fullscreenchange', onChange); leaveFullscreen() })
</script>

<style scoped>
.hall { --g: clamp(14px, 1.55vw, 34px); display: grid; position: relative; grid-template-rows: auto minmax(0, 1fr) 26%; height: 100dvh; min-height: 680px; overflow: hidden; background: var(--bg-card); color: var(--text-primary); font-size: clamp(13px, .98vw, 21px); font-variant-numeric: tabular-nums; }
.mast, .identity, h2, .controls, .clock, .schedule, .key, .legend, .legend span, .key span, dt { display: flex; align-items: center; gap: .56em; }
.mast { padding: clamp(12px, 1.7vh, 26px) var(--g); gap: var(--g); border-bottom: 1px solid var(--border-strong); }
.identity .brand-icon { width: 2.2em; height: 2.2em; }
h1, h2, p, dl, dd { margin: 0; }
h1 { font-size: 1.45em; letter-spacing: .035em; }
h2 { font-size: 1.08em; line-height: 1.4; font-weight: 650; }
h2 svg, .signal, .big strong { color: var(--brand); }
small, .clock span, .schedule, .legend, .key, .split span, dt, .event time, .events p, .empty { color: var(--text-secondary); font-weight: 400; }
small { font-size: .85em; }
.schedule { padding-left: var(--g); border-left: 1px solid var(--border-strong); gap: 1.1em; }
.signal:not(:has(i))::before { content: ''; display: inline-block; width: .52em; height: .52em; margin: 0 .5em .1em 0; border-radius: 50%; background: currentColor; }
.warn, .problem { color: var(--warn); }
.clock { margin-left: auto; gap: 1em; }
.clock strong { font-size: 1.66em; line-height: 1; letter-spacing: .025em; }
.controls { transition: opacity .25s; }
.idle .controls:not(:has(:focus-visible)) { opacity: 0; pointer-events: none; }
.idle .clock { position: absolute; right: var(--g); }
.problem { position: absolute; z-index: 2; left: 50%; transform: translateX(-50%); top: 9%; background: var(--bg-card); padding: .4em 1em; border: 1px solid var(--warn); border-radius: 6px; }
.scene { display: grid; grid-template-columns: minmax(205px, 18.8fr) minmax(0, 60fr) minmax(255px, 21.2fr); min-height: 0; }
.summary, .side { display: flex; flex-direction: column; justify-content: space-between; min-height: 0; padding: var(--g); gap: 1.2em; }
.hero, .today, .counts, .floors, .activity { display: flex; flex-direction: column; gap: .7em; }
.big { display: flex; align-items: baseline; gap: .5em; color: var(--text-secondary); }
.big strong { font-size: clamp(64px, min(6.35vw, 11vh), 156px); letter-spacing: -.045em; line-height: 1.12; font-weight: 650; }
.split, .counts div, .map-heading, .history-title { display: flex; justify-content: space-between; align-items: center; gap: .45em; }
.composition, .track { display: flex; background: var(--bg-muted); border-radius: 3px; height: .6em; overflow: hidden; }
.used, .track i { background: var(--brand); }
.away, .track i.hot { background: var(--warn); }
.waiting { background: var(--mine); }
.maint { background: var(--danger-soft); border: 1px dashed var(--danger); }
.free { background: var(--bg-card); border: 1px solid var(--border-strong); }
.composition .free { background: var(--bg-muted); border: 0; }
.composition .maint { background: var(--danger); border: 0; }
.counts { min-height: 0; flex: 1; justify-content: space-evenly; gap: .1em; }
.counts dd, .today strong { font-size: 1.32em; font-weight: 600; }
.today small { font-size: .7em; }
.swatch { width: .85em; height: .74em; display: inline-block; border-radius: 2px; }
.today, .activity { border-top: 1px solid var(--border); padding-top: 1.1em; }
.map { display: grid; min-height: 0; min-width: 0; grid-template-rows: auto minmax(0,1fr) auto; border-inline: 1px solid var(--border); background-color: var(--blueprint-floor); background-image: radial-gradient(color-mix(in srgb,var(--border-strong) 52%,transparent) .8px, transparent .9px); background-size: 16px 16px; }
.map-heading { padding: 1em var(--g) 0; }
.switch { display: flex; background: var(--bg-card); border: 1px solid var(--border-strong); border-radius: 6px; overflow: hidden; }
.switch button { padding: .45em 1em; border: none; color: var(--text-secondary); cursor: pointer; background: transparent; font-size: .94em; }
.switch button[aria-pressed=true] { background: var(--brand-soft); color: var(--brand); font-weight: 700; }
.switch button:focus-visible { outline-offset: -2px; }
.switch button:hover { color: var(--brand); }
.plan-window { min-height: 0; min-width: 0; }
.key { justify-content: center; gap: 1.6em; padding: .45em 0 1em; font-size: .94em; }
.heat-key { gap: .8em; }
.heat-key > i { height: .7em; width: 10em; background: linear-gradient(90deg, var(--bg-muted), var(--warn)); border-radius: 2px; }
.floors { gap: 0; height: 50%; justify-content: space-between; }
.floor b { color: var(--text-primary); margin-right: .3em; }
.track { height: .42em; margin-top: .38em; }
.track i { transition: width .32s ease; }
.activity { flex: 1; min-height: 0; }
.events { overflow: hidden; display: grid; grid-auto-rows: minmax(0,1fr); flex: 1; font-size: .9em; }
.event { display: flex; align-items: center; white-space: nowrap; gap: .65em; }
.event b { font-weight: 500; }
.event span { margin-left: auto; color: var(--brand); }
.history { border-top: 1px solid var(--border-strong); padding: .9em var(--g) .5em; display: grid; grid-template-rows: auto 1fr; min-height: 0; }
.legend { gap: 1.5em; font-size: .9em; }
.legend i { height: .7em; width: .9em; background: var(--brand); border-radius: 1px; }
.legend .baseline { background: none; width: 1.6em; height: 0; border-top: 2px dashed var(--mine); }
.empty { margin: auto; display: grid; align-items: center; justify-content: center; height: 100%; }
@media (min-width: 1061px) and (max-height: 820px) {
  .hall { font-size: clamp(12px, 1.7vh, 14px); --g: 16px; }
  .summary, .side { gap: .75em; }
  .events { grid-auto-rows: minmax(0,1fr); }
  .today, .activity { padding-top: .75em; }
  .today, .hero { gap: .5em; }
}
@media (max-width: 1190px) { .clock span { display: none; } .mast { gap: 12px; } .schedule { gap: .7em; } }
@media (max-width: 1060px) {
  .hall { height: auto; grid-template-rows: auto auto 240px; min-height: 100dvh; overflow: visible; }
  .mast { flex-wrap: wrap; }
  .schedule { order: 5; width: 100%; border: 0; padding: 0; }
  .scene { grid-template-columns: 1fr 1fr; }
  .map { grid-column: 1 / -1; grid-row: 1; border: 0; border-bottom: 1px solid var(--border); }
  .plan-window { aspect-ratio: 1160/620; width: 100%; }
  .summary { border-right: 1px solid var(--border); }
  .events { display: flex; flex-direction: column; flex: none; overflow: visible; gap: .5em; }
  .activity { flex: none; }
  .floors { height: auto; flex: 1; gap: .75em; }
  .idle .clock { position: static; }
}
@media (max-width: 615px) {
  .hall { grid-template-rows: auto auto 270px; }
  .scene { display: flex; flex-direction: column; }
  .map { order: -1; }
  .summary { border-bottom: 1px solid var(--border); }
  .counts { display: grid; grid-template-columns: 1fr 1fr; gap: 8px 30px; }
  .today { flex-direction: row; justify-content: space-between; align-items: center; flex-wrap: wrap; }
  .history-title { flex-direction: column; align-items: start; }
  .key { gap: .8em; }
  .floors { gap: .8em; }
  .plan-window { aspect-ratio: auto; height: 355px; overflow-x: auto; }
  .plan-window :deep(.overview-wrap) { width: 660px; }
  .switch button { padding: .38em .55em; }
  .map-heading { padding-inline: 10px; }
  .mast { gap: 9px; }
  h1 { font-size: 1.17em; }
  .controls { width: 100%; }
  .clock strong { font-size: 1.3em; }
}
.signal i { display:inline-block; width:.55em; height:.55em; background:currentColor; border-radius:50%; margin:0 .45em .1em 0; animation: receipt 1.3s ease-out; }
@keyframes receipt { from { box-shadow:0 0 0 1px var(--brand-border); } to { box-shadow:0 0 0 9px transparent; } }
.replay-label,.historic-clock { color:var(--warn); font-weight:700; font-variant-numeric:tabular-nums; }
.historic-clock { font-size:clamp(38px,4vw,76px); line-height:1.2; letter-spacing:-.03em; }
.playback-summary p,.sync-line { font-size:.88em; color:var(--text-secondary); }
.replay-stats { display:grid; gap:.8em; }
.playbar { padding:0 1.1em 1em; display:flex; align-items:center; gap:.8em; color:var(--text-secondary); font-variant-numeric:tabular-nums; }
.playbar input { min-width:25px; flex:1; accent-color:var(--warn); cursor:ew-resize; height:38px; margin:0; }
.playbar input::-webkit-slider-thumb { transform:scale(1.25); }
.replaying .history-title { justify-content:flex-start; gap:1em; }
.replaying .legend { margin-left:auto; }
.seek-hint { font-size:.9em; color:var(--text-secondary); }
.replaying .map :deep(.mini-desk), .replaying .track i { transition:none; }
.replaying .map :deep(.desk-reader) { animation:none; }
@media(max-width:1060px) {
  .hall.replaying { grid-template-columns:1fr 1fr; grid-template-rows:auto auto 240px auto; }
  .replaying .scene { display:contents; }
  .replaying .mast { grid-column:1/-1; grid-row:1; }
  .replaying .map { grid-column:1/-1; grid-row:2; }
  .replaying .history { grid-column:1/-1; grid-row:3; border-bottom:1px solid var(--border); border-top:0; }
  .replaying .summary, .replaying .side { grid-row:4; }
}
@media(max-width:760px) {
  .replaying .history-title { flex-direction:row; flex-wrap:wrap; align-items:center; gap:5px 12px; }
  .replaying .legend { width:100%; margin:0; gap:12px; }
}
@media(max-width:615px) {
  .hall.replaying { grid-template-columns:minmax(0,1fr); grid-template-rows:auto auto 218px auto auto; }
  .replaying .side { grid-row:5; }
  .replaying .map-heading { padding-block:7px 0; }
  .replaying .plan-window { height:auto; aspect-ratio:1160/620; }
  .replaying .plan-window :deep(.overview-wrap) { width:100%; }
  .replaying .plan-window :deep(.plaque-meta) { display:none; }
  .replaying .plan-window :deep(.plaque-title), .replaying .plan-window :deep(.plaque-free) { font-size:15px; }
  .replaying .playbar { padding-bottom:5px; }
}
.playbar button:disabled { opacity:.5; cursor:default; }
.replay-open { border-left:1px solid var(--border) !important; display:flex; align-items:center; gap:4px; }
.plan-window { position:relative; }
.map-note { position:absolute; top:5%; left:50%; transform:translateX(-50%); z-index:2; padding:8px 14px; background:var(--bg-card); border:1px solid var(--border-strong); box-shadow:var(--shadow-sm); }
.map-note button,.quiet button { background:none; color:var(--brand); border:0; padding:4px 0; cursor:pointer; }
.quiet { align-self:center; font-size:1.05em; }
.quiet button { display:block; margin-top:.6em; font-weight:600; }
.event.fresh { color:var(--brand); background:var(--brand-soft); box-shadow:inset 3px 0 var(--brand); padding:0 .45em; animation:arrive .35s ease-out; }
@keyframes arrive { from { opacity:.3; transform:translateY(-6px); } }
@media(max-width:615px){ .playbar { gap:4px; padding-inline:6px; } .playbar .btn { padding-inline:6px; } .playbar time { font-size:11px; } .map-heading { flex-wrap:wrap; gap:8px; } .map-heading h2 small {display:none;} .switch button { font-size:12px; padding:7px 6px; } }
.history-days { display:flex; align-items:center; gap:5px; }
.history-days select { border:1px solid var(--border-strong); border-radius:6px; font:inherit; font-weight:600; color:var(--text-primary); background:var(--bg-card); padding:6px 9px; height:36px; cursor:pointer; }
.history-days .btn { width:35px; height:36px; padding:0; justify-content:center; }
.history-days button:disabled { opacity:.4; cursor:default; }
.legend .occupied-line { height:0; background:none; border-top:3px solid var(--mine); width:1.35em; }
.legend .booked { opacity:.4; }
.peak-jump { font-size:.92em; color:var(--brand); padding:.35em .65em; white-space:nowrap; }
.seek-hint span:last-child { display:none; }
@media(hover:none) { .seek-hint span:first-child { display:none; } .seek-hint span:last-child { display:inline; } }
@media(max-width:900px) { .replaying .mast { flex-wrap:wrap; } .history-days { order:5; } .replaying .history-title { flex-wrap:wrap; } }
@media(max-width:760px) { .replaying .legend { width:auto; } .peak-jump { margin-left:auto; } .history-days { width:100%; justify-content:center; } }
@media(max-width:615px) { .replaying .mast { padding-block:8px; } .replaying .controls { flex-wrap:wrap; } .replaying .history { padding:7px 10px; } .replaying .legend { font-size:11px; gap:7px; } .peak-jump { font-size:11px; } .replaying .history-title { gap:4px 7px; } .replaying .seek-hint { font-size:11px; } }
</style>
