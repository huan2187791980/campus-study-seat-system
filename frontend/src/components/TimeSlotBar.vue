<template>
  <div class="ts-wrap" ref="wrapRef">
    <div class="ts-meta-row">
      <button type="button" class="ts-summary-btn" @click="openPopover('start')" title="点击调整具体开始/结束分钟">
        <span class="ts-sum-range">{{ startTime }}–{{ endTime }}</span>
        <span class="ts-sum-dur">{{ durationLabel }}</span>
        <span class="ts-sum-hint">点击或拖选小时格，再在格上方调分钟</span>
      </button>
      <div class="ts-close-note">
        <span>08:00–21:00 开放</span>
        <span class="ts-sep">·</span>
        <span class="ts-warn-chip">20:30 半小时提醒</span>
        <span class="ts-danger-chip">20:50 最后10分钟</span>
      </div>
    </div>

    <div class="ts-track-shell">
      <!-- 选中小时格正上方浮出的分钟微调气泡 -->
      <div
        v-if="popoverOpen"
        class="ts-popover"
        ref="popoverRef"
        :class="{ 'below-track': placeBelow }"
        :style="{ '--hour-center': popoverLeftPct + 'cqw' }"
        role="dialog"
        aria-label="调整预约具体时间"
        @click.stop
      >
        <div class="tsp-head">
          <div class="tsp-tabs" role="tablist">
            <button
              type="button"
              class="tsp-tab"
              :class="{ active: popoverMode === 'start' }"
              role="tab"
              :aria-selected="popoverMode === 'start'"
              @click="popoverMode = 'start'"
            >
              开始 {{ startTime }}
            </button>
            <button
              type="button"
              class="tsp-tab"
              :class="{ active: popoverMode === 'end' }"
              role="tab"
              :aria-selected="popoverMode === 'end'"
              @click="popoverMode = 'end'"
            >
              结束 {{ endTime }}
            </button>
          </div>
          <span class="tsp-dur">{{ durationLabel }}</span>
          <button type="button" class="tsp-close" aria-label="关闭时间微调" @click="popoverOpen = false">×</button>
        </div>

        <div class="tsp-nudge-row">
          <button type="button" class="tsp-nudge" @click="nudgeActive(-60)">−1h</button>
          <button type="button" class="tsp-nudge" @click="nudgeActive(-5)">−5分</button>
          <strong class="tsp-cur-time">{{ activeTime }}</strong>
          <button type="button" class="tsp-nudge" @click="nudgeActive(5)">+5分</button>
          <button type="button" class="tsp-nudge" @click="nudgeActive(60)">+1h</button>
        </div>

        <div class="tsp-min-label">快捷分钟（当前 {{ String(activeHour).padStart(2, '0') }} 时）</div>
        <div class="tsp-chips">
          <button
            v-for="mm in quickMinutes"
            :key="mm"
            type="button"
            class="tsp-chip"
            :class="{ active: activeMinute === mm }"
            :disabled="isMinuteDisabled(mm)"
            @click="pickMinute(mm)"
          >
            :{{ String(mm).padStart(2, '0') }}
          </button>
        </div>
        <div class="tsp-caret" aria-hidden="true"></div>
      </div>

      <!-- 13 个整小时刻度格（08:00–21:00） -->
      <div
        class="ts-grid"
        ref="gridRef"
        role="group"
        aria-label="选择预约小时段（08:00 至 21:00）"
        @pointerleave="onTrackPointerLeave"
      >
        <div
          v-for="h in hours"
          :key="h"
          class="ts-cell"
          :class="{
            'in-range': isHourOverlapping(h),
            'is-start-cell': h === startHourCell,
            'is-end-cell': h === endHourCell,
            'is-closing': h === maxHour - 1,
            dragging: dragActive && isHourInDrag(h)
          }"
          :data-hour="h"
          role="button"
          tabindex="0"
          :aria-label="`${String(h).padStart(2, '0')}:00 至 ${String(h + 1).padStart(2, '0')}:00`"
          @pointerdown="onCellPointerDown(h, $event)"
          @pointerenter="onCellPointerEnter(h)"
          @pointerup="onCellPointerUp(h)"
          @keydown.enter.prevent="handleCellClick(h)"
          @keydown.space.prevent="handleCellClick(h)"
        >
          <span class="ts-cell-label">{{ String(h).padStart(2, '0') }}</span>
          <i v-if="h === maxHour - 1" class="ts-warn-tick t30" title="20:30 闭馆前半小时提醒" aria-hidden="true"></i>
          <i v-if="h === maxHour - 1" class="ts-warn-tick t50" title="20:50 最后 10 分钟提醒" aria-hidden="true"></i>
          <i
            v-if="hourlyRates[h] != null"
            class="ts-load-bar"
            :class="rateTone(hourlyRates[h])"
            :style="{ width: Math.min(100, Math.max(8, Number(hourlyRates[h]))) + '%' }"
            aria-hidden="true"
          ></i>
        </div>

        <!-- 连续分钟级高亮选区层 -->
        <div
          class="ts-selection-band"
          :style="{ left: startPct + '%', width: Math.max(0.6, endPct - startPct) + '%' }"
          aria-hidden="true"
        >
          <span class="ts-handle left"></span>
          <span class="ts-handle right"></span>
        </div>

        <!-- 闭馆时刻右刻度 -->
        <span class="ts-end-tick" aria-hidden="true">21</span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watchPostEffect } from 'vue'

const props = defineProps({
  startTime: { type: String, required: true },
  endTime: { type: String, required: true },
  minHour: { type: Number, default: 8 },
  maxHour: { type: Number, default: 21 },
  hourlyRates: { type: Object, default: () => ({}) }
})

const emit = defineEmits(['update:startTime', 'update:endTime'])

const wrapRef = ref(null)
const gridRef = ref(null)
const popoverOpen = ref(false)
const popoverMode = ref('start')

const dragActive = ref(false)
const dragAnchorHour = ref(null)
const dragHoverHour = ref(null)
let didDragMove = false

const quickMinutes = [0, 5, 10, 15, 20, 25, 30, 40, 45, 50]

const hours = computed(() => {
  const list = []
  for (let h = props.minHour; h < props.maxHour; h++) list.push(h)
  return list
})

const minTotal = computed(() => props.minHour * 60)
const maxTotal = computed(() => props.maxHour * 60)
const spanTotal = computed(() => Math.max(60, maxTotal.value - minTotal.value))

function toMin(t) {
  if (!t) return minTotal.value
  const [h, m] = String(t).split(':').map(Number)
  return (isNaN(h) ? props.minHour : h) * 60 + (isNaN(m) ? 0 : m)
}

function toStr(total) {
  const clamped = Math.max(minTotal.value, Math.min(maxTotal.value, total))
  const hh = Math.floor(clamped / 60)
  const mm = clamped % 60
  return `${String(hh).padStart(2, '0')}:${String(mm).padStart(2, '0')}`
}

const startMin = computed(() => Math.max(minTotal.value, Math.min(maxTotal.value - 30, toMin(props.startTime))))
const endMin = computed(() => Math.max(startMin.value + 30, Math.min(maxTotal.value, toMin(props.endTime))))

const startPct = computed(() => ((startMin.value - minTotal.value) / spanTotal.value) * 100)
const endPct = computed(() => ((endMin.value - minTotal.value) / spanTotal.value) * 100)

const startHourCell = computed(() => Math.min(props.maxHour - 1, Math.floor(startMin.value / 60)))
const endHourCell = computed(() => Math.max(props.minHour, Math.min(props.maxHour - 1, Math.floor((endMin.value - 1) / 60))))

const activeTime = computed(() => (popoverMode.value === 'start' ? toStr(startMin.value) : toStr(endMin.value)))
const activeHour = computed(() => {
  if (popoverMode.value === 'start') return Math.floor(startMin.value / 60)
  const raw = Math.floor(endMin.value / 60)
  return Math.min(props.maxHour, Math.max(props.minHour, raw))
})
const activeMinute = computed(() => toMin(activeTime.value) % 60)

const durationLabel = computed(() => {
  const diff = Math.max(30, endMin.value - startMin.value)
  const h = Math.floor(diff / 60)
  const m = diff % 60
  if (m === 0) return `${h}h`
  if (m === 30) return `${h}.5h`
  return h > 0 ? `${h}h${m}m` : `${m}m`
})

const popoverLeftPct = computed(() => {
  const targetH = popoverMode.value === 'start' ? startHourCell.value : endHourCell.value
  const cellWidth = 100 / hours.value.length
  const center = (targetH - props.minHour + 0.5) * cellWidth
  return center
})

const popoverRef = ref(null)
const placeBelow = ref(false)

function positionPopover() {
  const panel = popoverRef.value
  const grid = gridRef.value
  if (!panel || !grid) return
  const rect = grid.getBoundingClientRect()
  const topbar = document.querySelector('.topbar')
  const top = Math.max(0, topbar?.getBoundingClientRect().bottom || 0)
  const above = rect.top - top
  const below = window.innerHeight - rect.bottom
  placeBelow.value = above < panel.offsetHeight + 8 && below > above
}

watchPostEffect(positionPopover)
onMounted(() => {
  window.addEventListener('resize', positionPopover)
  window.addEventListener('scroll', positionPopover, { passive: true, capture: true })
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', positionPopover)
  window.removeEventListener('scroll', positionPopover, true)
})

function isHourOverlapping(h) {
  const s = h * 60
  const e = (h + 1) * 60
  return startMin.value < e && endMin.value > s
}

function isHourInDrag(h) {
  if (!dragActive.value || dragAnchorHour.value == null || dragHoverHour.value == null) return false
  const lo = Math.min(dragAnchorHour.value, dragHoverHour.value)
  const hi = Math.max(dragAnchorHour.value, dragHoverHour.value)
  return h >= lo && h <= hi
}

function rateTone(rate) {
  const r = Number(rate || 0)
  if (r >= 80) return 'high'
  if (r >= 55) return 'mid'
  return 'low'
}

function commitRange(nextStart, nextEnd) {
  let s = Math.max(minTotal.value, Math.min(maxTotal.value - 30, nextStart))
  let e = Math.max(minTotal.value + 30, Math.min(maxTotal.value, nextEnd))
  if (e - s < 30) {
    if (popoverMode.value === 'start') {
      e = Math.min(maxTotal.value, s + 30)
      if (e - s < 30) s = e - 30
    } else {
      s = Math.max(minTotal.value, e - 30)
      if (e - s < 30) e = s + 30
    }
  }
  const sStr = toStr(s)
  const eStr = toStr(e)
  if (sStr !== props.startTime) emit('update:startTime', sStr)
  if (eStr !== props.endTime) emit('update:endTime', eStr)
}

function isMinuteDisabled(mm) {
  if (popoverMode.value === 'end' && activeHour.value === props.maxHour && mm > 0) return true
  const candidate = activeHour.value * 60 + mm
  if (candidate < minTotal.value || candidate > maxTotal.value) return true
  if (popoverMode.value === 'start' && candidate > maxTotal.value - 30) return true
  if (popoverMode.value === 'end' && candidate < minTotal.value + 30) return true
  return false
}

function pickMinute(mm) {
  const candidate = activeHour.value * 60 + mm
  if (popoverMode.value === 'start') {
    const nextEnd = candidate + 30 > endMin.value ? Math.min(maxTotal.value, candidate + 60) : endMin.value
    commitRange(candidate, nextEnd)
  } else {
    const nextStart = candidate - 30 < startMin.value ? Math.max(minTotal.value, candidate - 60) : startMin.value
    commitRange(nextStart, candidate)
  }
}

function nudgeActive(delta) {
  if (popoverMode.value === 'start') {
    const nextS = Math.max(minTotal.value, Math.min(maxTotal.value - 30, startMin.value + delta))
    const nextE = nextS + 30 > endMin.value ? Math.min(maxTotal.value, nextS + 30) : endMin.value
    commitRange(nextS, nextE)
  } else {
    const nextE = Math.max(minTotal.value + 30, Math.min(maxTotal.value, endMin.value + delta))
    const nextS = nextE - 30 < startMin.value ? Math.max(minTotal.value, nextE - 30) : startMin.value
    commitRange(nextS, nextE)
  }
}

function handleCellClick(h) {
  if (h === startHourCell.value) {
    popoverMode.value = 'start'
    popoverOpen.value = true
    return
  }
  if (h === endHourCell.value && endHourCell.value !== startHourCell.value) {
    popoverMode.value = 'end'
    popoverOpen.value = true
    return
  }
  const nextS = h * 60
  const nextE = Math.min(maxTotal.value, (h + 2) * 60)
  popoverMode.value = 'start'
  commitRange(nextS, nextE)
  popoverOpen.value = true
}

function onCellPointerDown(h, ev) {
  if (ev.button !== 0) return
  dragActive.value = true
  dragAnchorHour.value = h
  dragHoverHour.value = h
  didDragMove = false
}

function onCellPointerEnter(h) {
  if (!dragActive.value) return
  if (h !== dragAnchorHour.value) didDragMove = true
  dragHoverHour.value = h
}

function onCellPointerUp(h) {
  if (!dragActive.value) return
  const anchor = dragAnchorHour.value
  dragActive.value = false
  dragAnchorHour.value = null
  dragHoverHour.value = null
  if (didDragMove && anchor != null && h !== anchor) {
    const lo = Math.min(anchor, h)
    const hi = Math.max(anchor, h)
    commitRange(lo * 60, Math.min(maxTotal.value, (hi + 1) * 60))
    popoverMode.value = h >= anchor ? 'end' : 'start'
    popoverOpen.value = true
  } else {
    handleCellClick(h)
  }
}

function onTrackPointerLeave() {
  // 保持拖拽状态直到全局 pointerup 结束
}

function onGlobalPointerUp() {
  if (!dragActive.value) return
  const lo = Math.min(dragAnchorHour.value ?? props.minHour, dragHoverHour.value ?? props.minHour)
  const hi = Math.max(dragAnchorHour.value ?? props.minHour, dragHoverHour.value ?? props.minHour)
  dragActive.value = false
  dragAnchorHour.value = null
  dragHoverHour.value = null
  if (didDragMove) {
    commitRange(lo * 60, Math.min(maxTotal.value, (hi + 1) * 60))
    popoverMode.value = 'end'
    popoverOpen.value = true
  }
}

function onDocClick(ev) {
  if (popoverOpen.value && wrapRef.value && !wrapRef.value.contains(ev.target)) {
    popoverOpen.value = false
  }
}

function onKeyDown(ev) {
  if (ev.key === 'Escape' && popoverOpen.value) popoverOpen.value = false
}

function openPopover(mode = 'start') {
  popoverMode.value = mode
  popoverOpen.value = true
}

defineExpose({ openPopover })

onMounted(() => {
  document.addEventListener('click', onDocClick)
  document.addEventListener('keydown', onKeyDown)
  window.addEventListener('pointerup', onGlobalPointerUp)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick)
  document.removeEventListener('keydown', onKeyDown)
  window.removeEventListener('pointerup', onGlobalPointerUp)
})
</script>

<style scoped>
.ts-wrap {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 5px;
  width: 100%;
  overflow: visible;
  user-select: none;
}

.ts-meta-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.ts-summary-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  border: none;
  background: transparent;
  padding: 0;
  cursor: pointer;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}
.ts-sum-range {
  font-size: 13px;
  font-weight: 700;
  color: var(--brand);
}
.ts-sum-dur {
  font-size: 11.5px;
  font-weight: 700;
  color: var(--brand);
  background: var(--brand-soft);
  border: 1px solid var(--brand-border);
  border-radius: 4px;
  padding: 1px 6px;
}
.ts-sum-hint {
  font-size: 11.5px;
  color: var(--text-muted);
}

.ts-close-note {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 11.5px;
  color: var(--text-muted);
  flex-wrap: wrap;
}
.ts-sep { opacity: 0.5; }
.ts-warn-chip { color: var(--warn); font-weight: 600; }
.ts-danger-chip { color: var(--danger); font-weight: 600; }

.ts-track-shell {
  position: relative;
  container-type: inline-size;
  overflow: visible;
}

.ts-grid {
  position: relative;
  display: grid;
  grid-template-columns: repeat(13, minmax(0, 1fr));
  border: 1px solid var(--border-strong);
  border-radius: 6px;
  background: var(--bg-subtle);
  height: 36px;
  overflow: visible;
}

.ts-cell {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  border-right: 1px solid var(--border);
  cursor: pointer;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
  z-index: 2;
  transition: background 0.12s ease, color 0.12s ease;
}
.ts-cell:first-child { border-top-left-radius: 5px; border-bottom-left-radius: 5px; }
.ts-cell:last-of-type { border-right: none; border-top-right-radius: 5px; border-bottom-right-radius: 5px; }
.ts-cell:hover { background: var(--bg-muted); color: var(--text-primary); }
.ts-cell:focus-visible { outline: 2px solid var(--brand); outline-offset: -2px; z-index: 4; }
.ts-cell.in-range .ts-cell-label { color: var(--brand); font-weight: 700; }
.ts-cell.is-closing { background: rgba(217, 119, 6, 0.06); }
.ts-cell.dragging { background: rgba(27, 89, 69, 0.14); }

.ts-cell-label {
  position: relative;
  z-index: 3;
  pointer-events: none;
}

.ts-warn-tick {
  position: absolute;
  top: 0;
  bottom: 0;
  width: 1.5px;
  pointer-events: none;
  z-index: 2;
}
.ts-warn-tick.t30 { left: 50%; background: rgba(217, 119, 6, 0.65); }
.ts-warn-tick.t50 { left: 83.33%; background: rgba(220, 38, 38, 0.72); }

.ts-load-bar {
  position: absolute;
  left: 0;
  bottom: 0;
  height: 3px;
  border-radius: 0 2px 0 0;
  pointer-events: none;
  opacity: 0.7;
}
.ts-load-bar.low { background: var(--brand); }
.ts-load-bar.mid { background: var(--warn); }
.ts-load-bar.high { background: var(--danger); }

.ts-selection-band {
  position: absolute;
  top: 2px;
  bottom: 2px;
  background: var(--brand-soft);
  border: 1.5px solid var(--brand);
  border-radius: 4px;
  pointer-events: none;
  z-index: 1;
  transition: left 0.12s ease, width 0.12s ease;
}
.ts-handle {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  width: 3px;
  height: 16px;
  border-radius: 2px;
  background: var(--brand);
}
.ts-handle.left { left: -1.5px; }
.ts-handle.right { right: -1.5px; }

.ts-end-tick {
  position: absolute;
  right: 4px;
  bottom: -14px;
  font-size: 10px;
  color: var(--text-muted);
  font-variant-numeric: tabular-nums;
  pointer-events: none;
}

/* 格上分钟微调气泡 */
.ts-popover {
  position: absolute;
  --panel-width: min(320px, 100cqw);
  --panel-left: clamp(0px, calc(var(--hour-center) - var(--panel-width) / 2), calc(100cqw - var(--panel-width)));
  left: var(--panel-left);
  bottom: calc(100% + 8px);
  box-sizing: border-box;
  width: var(--panel-width);
  background: var(--bg-card);
  border: 1px solid var(--border-strong);
  border-radius: 8px;
  box-shadow: var(--shadow-md);
  padding: 10px 12px 11px;
  z-index: 60;
}
.ts-popover.below-track { top: calc(100% + 8px); bottom: auto; }
.below-track .tsp-caret { top: -6px; bottom: auto; transform: translateX(-50%) rotate(225deg); }
.tsp-caret {
  position: absolute;
  left: clamp(10px, calc(var(--hour-center) - var(--panel-left)), calc(100% - 10px));
  bottom: -6px;
  width: 10px;
  height: 10px;
  background: var(--bg-card);
  border-right: 1px solid var(--border-strong);
  border-bottom: 1px solid var(--border-strong);
  transform: translateX(-50%) rotate(45deg);
}
.tsp-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 9px;
}
.tsp-tabs {
  display: inline-flex;
  border: 1px solid var(--border-strong);
  border-radius: 5px;
  overflow: hidden;
  background: var(--bg-subtle);
  flex: 1;
}
.tsp-tab {
  flex: 1;
  border: none;
  background: transparent;
  padding: 4px 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  cursor: pointer;
  font-variant-numeric: tabular-nums;
}
.tsp-tab.active {
  background: var(--brand);
  color: #fff;
}
html[data-ambience="night"] .tsp-tab.active { color: #051618; }
.tsp-dur {
  font-size: 11.5px;
  font-weight: 700;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
}
.tsp-close {
  border: none;
  background: transparent;
  color: var(--text-muted);
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
  padding: 0 3px;
}

.tsp-nudge-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 5px;
  margin-bottom: 9px;
}
.tsp-nudge {
  border: 1px solid var(--border-strong);
  background: var(--bg-subtle);
  color: var(--text-primary);
  border-radius: 5px;
  padding: 4px 8px;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}
.tsp-nudge:hover { border-color: var(--brand); color: var(--brand); }
.tsp-cur-time {
  font-size: 15px;
  font-weight: 800;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
  min-width: 52px;
  text-align: center;
}

.tsp-min-label {
  font-size: 11px;
  color: var(--text-muted);
  margin-bottom: 5px;
}
.tsp-chips {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 5px;
}
.tsp-chip {
  border: 1px solid var(--border);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  border-radius: 4px;
  padding: 4px 0;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  font-variant-numeric: tabular-nums;
}
.tsp-chip:hover:not(:disabled) { border-color: var(--brand); color: var(--brand); }
.tsp-chip.active {
  background: var(--brand);
  border-color: var(--brand);
  color: #fff;
}
html[data-ambience="night"] .tsp-chip.active { color: #051618; }
.tsp-chip:disabled { opacity: 0.35; cursor: not-allowed; }

@container (min-width: 560px) {
  .ts-popover {
    --panel-width: min(580px, 100cqw);
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto auto auto;
    align-items: center;
    gap: 5px 8px;
    padding: 6px 9px;
  }
  .tsp-head { display: contents; }
  .tsp-tab, .tsp-nudge, .tsp-chip { padding-block: 3px; line-height: 16px; white-space: nowrap; }
  .tsp-nudge-row { grid-row: 1; grid-column: 3; margin: 0; }
  .tsp-close { grid-row: 1; grid-column: 4; }
  .tsp-min-label { display: none; }
  .tsp-chips { grid-column: 1 / -1; grid-template-columns: repeat(10, minmax(0, 1fr)); }
}
@container (max-width: 310px) {
  .ts-popover { padding-inline: 6px; }
  .tsp-nudge { padding-inline: 4px; }
  .tsp-tab { padding-inline: 2px; }
}
@media (max-width: 720px) {
  .ts-cell { font-size: 10px; }
  .ts-sum-hint { display: none; }
}
</style>
