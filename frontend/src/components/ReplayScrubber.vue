<template>
  <div ref="track" class="replay-scrubber" :class="{ dragging: pointer !== null }" tabindex="0"
    role="slider" aria-label="移动鼠标或使用方向键选择回放时刻" aria-orientation="horizontal"
    :aria-valuemin="begin" :aria-valuemax="until" :aria-valuenow="position" :aria-valuetext="timeLabel(position)"
    @pointerdown="beginDrag" @pointermove="move" @pointerup="finish" @pointercancel="cancel"
    @lostpointercapture="cancel" @pointerleave="preview = null" @keydown="keyboard">
    <div class="axis" aria-hidden="true">
      <div v-if="until < end" class="not-yet" :style="{ left: percent(until) }"></div>
      <div class="hour-window" :style="{ left: percent(selectedHour), width: percent(begin + 60) }"></div>
      <div v-for="i in 14" :key="i" class="tick" :class="{ major: [1, 4, 7, 10, 14].includes(i), middle: [1, 3, 5, 7, 9, 11, 14].includes(i) }" :style="{ left: percent(begin + (i - 1) * 60) }">
        <span>{{ timeLabel(begin + (i - 1) * 60) }}</span>
      </div>
      <div v-if="preview != null && pointer === null" class="preview" :style="{ left: percent(preview) }">
        <div class="tip" :class="{ flip: preview > (begin + end) / 2 }">
          <b>{{ timeLabel(position) }} · 占用 {{ occupied }} 座</b>
          <template v-if="point"><span>{{ point.hour }} 起一小时</span><span>有预约 {{ point.actualSeats }} 座</span></template>
        </div>
      </div>
      <div class="playhead" :style="{ left: percent(position) }"><strong>{{ timeLabel(position) }}</strong><i></i></div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, ref } from 'vue'
import { timeLabel } from '../utils/hallReplay'

const props = defineProps({ occupied: { type: Number, default: 0 }, position: { type: Number, required: true }, until: { type: Number, required: true }, rows: { type: Array, default: () => [] } })
const emit = defineEmits(['seek'])
const begin = 8 * 60, end = 21 * 60
const track = ref(null), pointer = ref(null), preview = ref(null)
const selectedHour = computed(() => Math.min(end - 60, Math.floor(props.position / 60) * 60))
const point = computed(() => props.rows.find(r => Number(r.hourNum) === Math.floor(preview.value / 60)))
const percent = t => ((t - begin) * 100 / (end - begin)) + '%'
const clamp = t => Math.min(props.until, Math.max(begin, Math.round(t)))
let frame = 0, pending = 0
function at(clientX) {
  const rect = track.value.getBoundingClientRect()
  return clamp(begin + (clientX - rect.left) * (end - begin) / Math.max(1, rect.width))
}
function beginDrag(e) {
  if (!e.isPrimary || e.button !== 0 || pointer.value !== null) return
  pointer.value = e.pointerId
  preview.value = null
  track.value.focus({ preventScroll: true })
  track.value.setPointerCapture(e.pointerId)
  emit('seek', at(e.clientX))
}
function move(e) {
  if (pointer.value === null) {
    if (e.pointerType !== 'mouse' || e.buttons !== 0) return
    preview.value = at(e.clientX)
  } else if (e.pointerId !== pointer.value) return
  pending = e.clientX
  if (!frame) frame = requestAnimationFrame(() => {
    frame = 0
    emit('seek', at(pending))
  })
}
function cancel(e) {
  if (e && e.pointerId !== pointer.value) return
  cancelAnimationFrame(frame)
  frame = 0
  pointer.value = null
  preview.value = null
}
function finish(e) {
  if (pointer.value !== e.pointerId) return
  const t = at(e.clientX)
  cancel(e)
  if (track.value.hasPointerCapture(e.pointerId)) track.value.releasePointerCapture(e.pointerId)
  emit('seek', t)
}
function keyboard(e) {
  const delta = e.shiftKey ? 5 : 1
  const keys = { ArrowLeft: -delta, ArrowDown: -delta, ArrowRight: delta, ArrowUp: delta, PageDown: -60, PageUp: 60 }
  if (e.key !== 'Home' && e.key !== 'End' && !Object.hasOwn(keys, e.key)) return
  e.preventDefault()
  preview.value = null
  emit('seek', e.key === 'Home' ? begin : e.key === 'End' ? props.until : clamp(props.position + keys[e.key]))
}
onBeforeUnmount(() => cancel())
</script>

<style scoped>
.replay-scrubber { position: absolute; top: 0; bottom: 0; z-index: 2; cursor: crosshair; user-select: none; -webkit-user-select: none; touch-action: pan-y pinch-zoom; container-type: inline-size; font-variant-numeric: tabular-nums; }
.replay-scrubber:focus-visible { outline: 2px solid var(--brand); outline-offset: 2px; border-radius: 4px; }
.axis { position: absolute; inset: 29px 0 28px; pointer-events: none; }
.tick, .preview, .playhead, .not-yet, .hour-window { position: absolute; top: 0; bottom: 0; }
.tick { border-left: 1px solid color-mix(in srgb, var(--border-strong) 42%, transparent); }
.tick span { position: absolute; top: calc(100% + 5px); transform: translateX(-50%); color: var(--text-secondary); font-size: clamp(11px, 1cqw, 15px); line-height: 1.35; }
.not-yet { right: 0; background: color-mix(in srgb, var(--bg-card) 64%, transparent); }
.hour-window { background: color-mix(in srgb, var(--warn) 9%, transparent); }
.playhead { width: 2px; margin-left: -1px; background: var(--warn); box-shadow: 0 0 0 1px var(--bg-card); }
.playhead strong { position: absolute; left: 50%; bottom: 100%; transform: translateX(-50%); padding: 3px 7px; font-size: 13px; line-height: 17px; border-radius: 4px; background: var(--warn); color: var(--bg-card); white-space: nowrap; }
.playhead i { position: absolute; bottom: 0; left: 50%; transform: translate(-50%,50%); width: 11px; height: 11px; background: var(--warn); border: 2px solid var(--bg-card); border-radius: 50%; }
.dragging .playhead i { box-shadow: 0 0 0 5px color-mix(in srgb, var(--warn) 24%, transparent); }
.preview { z-index: 1; }
.tip { display: grid; gap: 2px; position: absolute; left: 10px; top: 0; white-space: nowrap; padding: 7px 11px; color: var(--text-secondary); background: var(--bg-card); border: 1px solid var(--border-strong); border-radius: 5px; box-shadow: var(--shadow-sm); font-size: 12px; line-height: 1.4; }
.tip b { color: var(--text-primary); font-size: 14px; }
.tip.flip { left: auto; right: 10px; }
@container (max-width: 760px) { .tick:not(.middle) span { display: none; } }
@container (max-width: 430px) { .tick.middle span { display: none; } .tick.major span { display: block; } .tip { font-size: 11px; padding: 5px; } }
</style>
