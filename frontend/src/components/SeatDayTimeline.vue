<template>
  <section class="seat-day" :class="{ compact }" :aria-label="seat.seatNo + ' 座全天时段'">
    <header><strong>{{ compact ? seat.seatNo + ' 座' : '全天时段' }}</strong><span v-if="compact">{{ date.slice(5) }} · {{ equipment }}</span><span v-else>{{ day.note ? '08:00–21:00' : day.free.length + ' 段可选' }}</span></header>
    <div class="scale" aria-hidden="true"><span v-for="h in [8,12,16,21]" :key="h" :style="{left: percent(h*60)}">{{ clockText(h*60) }}</span></div>
    <div class="bands" @pointerleave="resetPointer">
      <template v-for="s in day.segments" :key="s.from">
        <button v-if="!compact && s.kind === 'free' && !day.note" class="band free" type="button" :disabled="disabled" :style="place(s)" :aria-label="'空闲 ' + spanText(s) + '，选择 ' + spanText(suggestedRange(day,s))" @pointermove="track(s,$event)" @pointerdown="press(s,$event)" @pointercancel="resetPointer" @focus="focusGap(s)" @blur="preview = null" @click="accept(s,$event)"></button>
        <span v-else :class="['band',s.kind]" :style="place(s)" :title="kindText[s.kind] + ' ' + spanText(s)"></span>
      </template>
      <i v-for="h in 12" :key="'tick'+h" :style="{left:percent((h+8)*60)}"></i>
      <span v-if="!compact" class="bracket" :class="{ clash: !preview && !day.valid }" :style="place(preview || day.selected)"></span>
    </div>
    <div class="keys"><span v-for="kind in kinds" :key="kind"><i :class="kind"></i>{{ kindText[kind] }}</span></div>
    <p v-if="day.note" class="note">{{ day.note }}</p>
    <template v-else-if="compact">
      <div class="brief"><span v-for="s in day.free.slice(0,4)" :key="s.from">{{ spanText(s) }}</span><span v-if="day.free.length > 4">另有 {{ day.free.length - 4 }} 段</span></div>
      <small>点选座位后可调整时段</small>
    </template>
    <template v-else>
      <div class="prompt" :class="{warn: !preview && !day.valid}">{{ preview ? '点击填入 ' + spanText(preview) : day.valid ? '点击色条改时间 · 已选 ' + spanText(day.selected) : '当前时段不合适，可改选下方空档' }}</div>
      <div class="choices">
        <button v-for="s in day.free" :key="s.from" class="gap-choice" type="button" :disabled="disabled || same(s)" @click="pick(suggestedRange(day,s,s.from))">
          <span>空闲 {{ spanText(s) }}</span><b>{{ (same(s) ? '已选 ' : '选 ') + spanText(suggestedRange(day,s,s.from)) }}</b>
        </button>
      </div>
    </template>
    <details v-if="!compact && seat.daySlots?.length" class="booked-slots">
      <summary>已约时段（{{ seat.daySlots.length }}）</summary>
      <div v-for="s in seat.daySlots" :key="s.reservationId || s.startTime"><span>{{ s.startTime }}–{{ s.endTime }}</span><span>{{ s.mine ? '本人预约' : s.status==='WAITLIST_HOLD' ? '候补保留' : s.status === 'IN_USE' ? '使用中' : s.status === 'TEMP_LEAVE' ? '暂离中' : '已预约' }}</span></div>
    </details>
  </section>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { OPEN, CLOSE } from '../utils/reservationTime.js'
import { clockText, spanText, kindText, suggestedRange } from '../utils/seatDay.js'
const props = defineProps({ day: {type:Object,required:true}, seat: {type:Object,required:true}, date:String, compact:Boolean, disabled:Boolean })
const emit = defineEmits(['choose'])
const preview = ref(null)
let pointer=null, pressed=null
function resetPointer() { preview.value=null; pointer=null; pressed=null }
watch(() => props.day, resetPointer)
// 指针事件有亚像素精度，浏览器生成的 click 坐标可能已取整。保留按下时看到的那一档。
function track(gap,e) {
  const range=at(gap,e)
  pointer={gap,range,x:e.clientX}
  preview.value=range
}
function press(gap,e) {
  if (e.button!==0) return
  const range=pointer?.gap===gap && Math.abs(pointer.x-e.clientX)<1 ? pointer.range : at(gap,e)
  pressed={gap,range}
  preview.value=range
}
function focusGap(gap) {
  preview.value=pressed?.gap===gap ? pressed.range : suggestedRange(props.day,gap)
}
function accept(gap,e) {
  const range=e.detail && pressed?.gap===gap ? pressed.range : at(gap,e)
  resetPointer()
  pick(range)
}
const kinds = computed(() => [...new Set(props.day.segments.map(s => s.kind))])
const equipment = computed(() => [props.seat.hasWindow && '靠窗', props.seat.hasPower && '电源', props.seat.hasLamp && '台灯'].filter(Boolean).join(' · ') || '标准座位')
const percent = t => (t-OPEN)*100/(CLOSE-OPEN)+'%'
const place = s => ({ left:percent(s.from), width:percent(OPEN+s.to-s.from) })
function at(s,e) {
  if (e.type === 'click' && !e.detail) return suggestedRange(props.day,s)
  const box = e.currentTarget.getBoundingClientRect()
  const minute = s.from + (e.clientX-box.left)/Math.max(1,box.width)*(s.to-s.from)
  return suggestedRange(props.day,s,Math.round(minute/5)*5)
}
function same(s) { return props.day.valid && s.from === props.day.selected.from }
function pick(range) { if (range && !props.disabled) { preview.value = null; emit('choose',range) } }
</script>

<style scoped>
.seat-day { font-size:12px; font-variant-numeric:tabular-nums; color:var(--text-secondary); border-top:1px solid var(--border); margin-top:11px; padding-top:10px; line-height:1.5; min-width:0; }
.seat-day.compact { margin:0; padding:12px 14px; border:1px solid var(--border-strong); border-radius:8px; background:var(--bg-card); box-shadow:0 6px 24px rgb(0 0 0 / .14); }
header,.gap-choice,.booked-slots div { display:flex; align-items:center; justify-content:space-between; gap:5px; }
header strong { font-size:13px; color:var(--text-primary); }
.scale { position:relative; height:19px; font-size:11px; margin-top:8px; }
.scale span { position:absolute; transform:translateX(-50%); }
.scale span:first-child { transform:none; } .scale span:last-child { transform:translateX(-100%); }
.bands { position:relative; height:28px; border-radius:4px; background:var(--bg-muted); }
.compact .bands { height:16px; }
.band { position:absolute; top:0; bottom:0; padding:0; border:0; border-radius:0; }
.band:first-child { border-radius:4px 0 0 4px; } .band:last-of-type:not(button) { border-end-end-radius:3px; }
button.band { cursor:crosshair; } button.band:hover,button.band:focus-visible { filter:brightness(1.1); outline:2px solid var(--text-primary); outline-offset:1px; z-index:1; }
.bands > i { position:absolute; top:0; bottom:0; border-left:1px solid var(--bg-card); opacity:.65; pointer-events:none; }
.bracket { position:absolute; inset-block:-3px; border:2px solid var(--text-primary); box-shadow:0 0 0 1px var(--bg-card); border-radius:3px; pointer-events:none; z-index:2; }
.bracket.clash { border-style:dashed; }
.free { background:var(--brand); } .busy { background:var(--pending); } .mine { background:var(--mine); } .conflict { background:repeating-linear-gradient(135deg,var(--mine) 0 3px,var(--mine-soft) 3px 6px); }
.past,.closed { background:var(--border-strong); } .short,.repair { background:repeating-linear-gradient(135deg,var(--warn-soft) 0 3px,var(--warn) 3px 5px); } .repair { background-color:var(--danger-soft); }
.keys,.brief { display:flex; flex-wrap:wrap; gap:3px 11px; margin-top:8px; }
.keys span { display:flex; align-items:center; gap:4px; font-size:11px; }
.keys i { width:9px; height:9px; border-radius:2px; }
.brief { color:var(--text-primary); font-weight:600; } small { display:block; margin-top:5px; font-size:11px; }
.note,.prompt { margin:7px 0 0; } .warn,.note { color:var(--warn); }
.choices { margin-top:5px; max-height:136px; overflow:auto; }
.gap-choice { width:100%; min-height:33px; padding:5px 7px; border:0; border-bottom:1px solid var(--border); color:var(--text-primary); background:var(--bg-subtle); cursor:pointer; font:inherit; }
.gap-choice:disabled { cursor:default; } .gap-choice { flex-wrap:wrap; } .gap-choice b { margin-left:auto; } .gap-choice:not(:disabled):hover,.gap-choice:focus-visible { background:var(--brand-soft); } .gap-choice b { color:var(--brand); font-weight:600; }
.booked-slots { margin-top:7px; } summary { cursor:pointer; } .booked-slots div { padding:3px 0; }
@media(pointer:coarse) { .gap-choice { min-height:42px; } .bands { height:36px; } }
</style>
