<template>
  <section class="comparison" aria-label="候选座位对比" v-if="selected">
    <div class="compare-tools">
      <div class="compare-range"><CalendarDays :size="15" aria-hidden="true" />{{ date }}<b>{{ start }}–{{ end }}</b></div>
      <div class="order-switch" role="group" aria-label="候选座位排序">
        <button v-for="m in modes" :key="m.key" type="button" :data-mode="m.key" :aria-pressed="mode === m.key" @click="sortBy(m.key)">{{ m.label }}</button>
      </div>
    </div>
    <p class="order-description" role="status">{{ orderNote }}</p>
    <table class="seat-table" aria-label="座位环境和时段对比">
      <thead><tr><th scope="col">自习室 · 座位</th><th scope="col" class="equipment-col">环境与设施</th><th scope="col" class="neighbor-col">左邻 / 右邻</th><th scope="col">连续空闲</th><th scope="col" class="points-col">推荐分</th></tr></thead>
      <tbody>
        <tr v-for="(c,i) in ordered" :key="c.seatId" :class="{ chosen: selected.seatId === c.seatId }" :data-id="c.seatId" @click="choose(c)">
          <th scope="row"><button class="seat-pick" type="button" :aria-pressed="selected.seatId === c.seatId" :aria-label="'查看 ' + c.roomCode + ' 室 ' + c.seatNo + ' 座的推荐依据'" @keydown.down.prevent="step(i,1,$event)" @keydown.up.prevent="step(i,-1,$event)"><b>{{ c.roomCode }} · {{ c.seatNo }}</b><small>{{ roomLabel[c.roomType] || c.roomName }}</small></button></th>
          <td class="equipment-col"><span>{{ c.zoneLabel || '普通座区' }}</span><small>{{ equipment(c) }}</small></td>
          <td class="neighbor-col"><div class="neighbor-pair"><span v-for="key in sides" :key="key" :class="'side-' + c[key]">{{ neighborLabel[c[key]] || '未知' }}</span></div><small>室内余 {{ c.freeInRoom }}<template v-if="c.usableInRoom != null"> / {{ c.usableInRoom }}</template> 座</small></td>
          <td class="free-col"><b>{{ durationText(c.freeMinutes) }}</b><small>{{ c.freeUntil ? '至 ' + c.freeUntil : '待核实' }}{{ c.untilClose ? ' 闭馆' : '' }}</small></td>
          <td class="points-col"><b>{{ c.matchScore }}</b><div class="score-meter" aria-hidden="true"><i :style="{width: c.matchScore + '%'}"></i></div></td>
        </tr>
      </tbody>
    </table>
    <section class="cand-card" :data-selected="selected.seatId" aria-label="选中座位详情">
      <div class="selected-line"><strong>{{ selected.roomCode }} 室 · {{ selected.seatNo }} 座</strong><span>{{ selected.recommendTag }}</span></div>
      <p class="compact-env">{{ selected.zoneLabel }} · {{ equipment(selected) }} · 余 {{ selected.freeInRoom }} 座</p>
      <p class="reason">{{ selected.reasonText }}</p>
      <p v-if="extra != null" class="extension"><Clock3 :size="14" aria-hidden="true" />{{ extra > 0 ? '所选时段结束后还空闲 ' + durationText(extra) : selected.untilClose ? '所选时段结束时闭馆' : '所选时段结束后紧接下一笔预约' }}</p>
      <div class="detail-bottom">
        <details v-if="selected.scoreParts" :key="selected.seatId" class="score-details">
          <summary>推荐依据 · {{ selected.matchScore }} 分</summary>
          <dl><div v-for="(points, label) in selected.scoreParts" :key="label"><dt>{{ label }}</dt><dd>{{ points }} 分</dd></div></dl>
          <p v-if="!selected.historyCount">暂无使用记录，常用座位和自习室暂不计分。</p>
          <p>分数为各项之和。电源只用于筛选，缺少邻座的一侧不计入空闲比例。</p>
        </details>
        <div class="cc-actions">
          <button type="button" class="btn btn-sm" @click="emit('locate', selected)"><MapPin :size="14" aria-hidden="true" />地图定位</button>
          <button type="button" class="btn btn-primary btn-sm" :disabled="busy" @click="emit('book', selected)">{{ busy ? '预约中…' : '预约 ' + selected.seatNo + ' 座' }}</button>
        </div>
      </div>
    </section>
  </section>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { CalendarDays, Clock3, MapPin } from 'lucide-vue-next'
import { durationText, equipment, neighborLabel, orderSeats, roomLabel } from '../utils/seatCompare.js'
import { toMinutes } from '../utils/reservationTime.js'
const props = defineProps({ rows: { type: Array, required:true }, start:String, end:String, date:String, busy:Boolean })
const emit = defineEmits(['locate','book'])
const sides = ['leftNeighbor','rightNeighbor']
const modes = [{key:'default',label:'综合推荐'}, {key:'quiet',label:'安静优先'}, {key:'long',label:'空闲更久'}]
const mode = ref('default'), selectedId = ref(null)
const ordered = computed(() => orderSeats(props.rows,mode.value))
const selected = computed(() => ordered.value.find(c => c.seatId === selectedId.value) || ordered.value[0])
const extra = computed(() => selected.value?.freeUntil ? Math.max(0,toMinutes(selected.value.freeUntil) - toMinutes(props.end)) : null)
const orderNote = computed(() => {
  if (mode.value === 'quiet') return '先看静音区，再比较左右邻座的预约和检修情况。安静程度按座区和预约估计。'
  if (mode.value === 'long') return ordered.value.length > 1 && ordered.value.every(c => c.freeUntil && c.freeUntil === ordered.value[0].freeUntil) ? '这些座位都空闲至 ' + ordered.value[0].freeUntil + '，按综合推荐顺序展示。' : '从 ' + props.start + ' 起算到下一笔预约或闭馆。预约只提交所选时段。'
  return '结合常用座位、设施偏好和室内余量，兼顾不同座区。点选一行查看推荐依据。'
})
function sortBy(key) { mode.value = key; selectedId.value = null }
function choose(c) { if (!props.busy) selectedId.value = c.seatId }
function step(index,delta,event) {
  const next = Math.max(0,Math.min(index+delta,ordered.value.length-1))
  choose(ordered.value[next])
  event.currentTarget.closest('tbody').querySelectorAll('.seat-pick')[next]?.focus()
}
watch(() => props.rows, () => { selectedId.value = null })
</script>

<style scoped>
.comparison { container-type:inline-size; min-width:0; color:var(--text-primary); font-size:13px; font-variant-numeric:tabular-nums; }
.compare-tools,.compare-range,.order-switch,.selected-line,.detail-bottom,.cc-actions,.extension,.neighbor-pair { display:flex; align-items:center; gap:8px; }
.compare-tools,.detail-bottom { justify-content:space-between; flex-wrap:wrap; }
.compare-range { font-weight:500; } .compare-range svg,.extension svg { color:var(--brand); flex:none; }
.order-switch { gap:0; border:1px solid var(--border-strong); border-radius:5px; overflow:hidden; }
.order-switch button { border:0; padding:6px 10px; background:var(--bg-card); color:var(--text-secondary); font-size:12px; cursor:pointer; }
.order-switch button[aria-pressed=true] { color:var(--brand); background:var(--brand-soft); font-weight:650; }
.order-switch button:focus-visible { outline-offset:-2px; }
.order-description,.reason,.compact-env,.extension,.score-details p { color:var(--text-secondary); line-height:1.6; margin:5px 0; }
.order-description { font-size:12px; margin:9px 0 11px; }
.seat-table { width:100%; border-spacing:0; border-collapse:collapse; table-layout:fixed; }
.seat-table th,.seat-table td { padding:8px 9px; text-align:left; border-bottom:1px solid var(--border); font-weight:400; vertical-align:middle; }
.seat-table thead th { font-size:12px; background:var(--bg-subtle); color:var(--text-secondary); white-space:nowrap; }
.seat-table thead th:first-child { width:21%; } .seat-table .equipment-col { width:25%; } .seat-table .neighbor-col { width:22%; }
.seat-table .points-col { width:12%; text-align:right; }
.seat-table tbody tr { cursor:pointer; } .seat-table tbody tr:hover { background:var(--bg-subtle); }
.seat-table tbody tr.chosen { background:var(--brand-soft); } .chosen th { box-shadow:inset 3px 0 var(--brand); }
.seat-pick { display:block; border:none; cursor:pointer; padding:0; color:var(--text-primary); font:inherit; text-align:left; background:transparent; width:100%; }
.seat-pick b { font-size:14px; } .chosen .seat-pick b,.side-FREE,.selected-line span,.score-details summary { color:var(--brand); }
.seat-table small { display:block; color:var(--text-secondary); font-size:11.5px; margin-top:4px; }
.neighbor-pair { gap:0; } .neighbor-pair span + span::before { content:'/'; color:var(--text-muted); margin-inline:6px; }
.side-NONE { color:var(--text-muted); } .side-BUSY { color:var(--warn); } .side-MAINTENANCE { color:var(--danger); }
.free-col b { font-weight:550; } .points-col b { font-size:14px; }
.score-meter { height:3px; background:var(--border); margin-top:6px; } .score-meter i { display:block; background:var(--brand); height:100%; }
.cand-card { margin-top:14px; border-left:3px solid var(--brand); padding:10px 14px; background:var(--bg-subtle); }
.selected-line { flex-wrap:wrap; } .selected-line strong { font-size:15px; } .selected-line span { font-size:12px; font-weight:600; }
.compact-env { display:none; } .extension { font-size:12px; } .detail-bottom { margin-top:8px; gap:7px; }
.score-details { font-size:12px; } .score-details[open] { width:100%; } .score-details summary { font-weight:600; cursor:pointer; }
.score-details dl { margin:8px 0; } .score-details dl div { display:flex; justify-content:space-between; line-height:1.8; }
.cc-actions { margin-left:auto; flex-wrap:wrap; }
@container (max-width:650px) {
 .equipment-col { display:none; } .compact-env { display:block; font-size:12px; }
 .seat-table thead th:first-child { width:28%; } .seat-table .neighbor-col { width:28%; } .seat-table .points-col { width:15%; }
 .seat-table td,.seat-table th { padding:8px 5px; } .seat-pick b { font-size:13px; }
}
@container (max-width:460px) {
 .order-switch,.cc-actions { width:100%; } .order-switch button,.cc-actions button { flex:1; min-height:35px; padding-inline:3px; }
 .seat-table { font-size:12px; } .seat-table small,.seat-table thead th { font-size:11px; }
 .seat-table .points-col { display:none; } .seat-table thead th:first-child,.seat-table .neighbor-col { width:34%; }
 .seat-table th,.seat-table td { padding:9px 4px; } .seat-table th:first-child { padding-left:7px; } .neighbor-pair span + span::before { margin-inline:3px; }
 .cand-card { padding:10px; } .detail-bottom { gap:12px; } .score-details { font-size:13px; }
}
</style>
