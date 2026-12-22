<template>
  <div class="bp-svg-wrap" :class="['phase-' + ambiencePhase, 'type-' + roomType.toLowerCase()]">
    <svg
      viewBox="0 0 1040 596"
      class="room-svg"
      role="group"
      :aria-label="`${room?.roomName || '自习室'}详细俯瞰选座平面图`"
    >
      <defs>
        <pattern id="maintHatch" width="8" height="8" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">
          <rect width="8" height="8" class="hatch-bg" />
          <line x1="0" y1="0" x2="0" y2="8" class="hatch-line" stroke-width="2" />
        </pattern>
        <linearGradient id="rmWestLight" x1="0%" y1="0%" x2="100%" y2="0%">
          <stop offset="0%" class="sun-start" />
          <stop offset="100%" class="sun-end" />
        </linearGradient>
        <linearGradient id="rmEastLight" x1="100%" y1="0%" x2="0%" y2="0%">
          <stop offset="0%" class="sun-start" />
          <stop offset="100%" class="sun-end" />
        </linearGradient>
        <radialGradient id="warmLampAura" cx="50%" cy="50%" r="50%">
          <stop offset="0%" class="lamp-stop-in" />
          <stop offset="100%" class="lamp-stop-out" />
        </radialGradient>
      </defs>

      <!-- 外围建筑背景 -->
      <rect x="0" y="0" width="1040" height="596" class="rm-bg" />
      <!-- 室内地面 -->
      <rect x="58" y="40" width="924" height="500" rx="3" class="rm-floor" />

      <!-- 采光洗光 -->
      <rect x="62" y="44" width="145" height="492" fill="url(#rmWestLight)" pointer-events="none" />
      <rect
        v-if="eastWallType === 'window'"
        x="833"
        y="44"
        width="145"
        height="492"
        fill="url(#rmEastLight)"
        pointer-events="none"
      />

      <!-- 建筑外墙 -->
      <rect x="58" y="40" width="924" height="500" rx="2" fill="none" class="rm-wall" stroke-width="6.5" />

      <!-- 西侧全高双线落地窗 -->
      <g aria-hidden="true">
        <rect x="54" y="88" width="9" height="404" class="win-glass" />
        <line x1="58.5" y1="88" x2="58.5" y2="492" class="win-mullion" stroke-width="1.5" />
        <text x="34" y="290" text-anchor="middle" transform="rotate(-90 34 290)" class="wall-caption">西侧落地采光窗</text>
      </g>

      <!-- 东侧动态功能墙 -->
      <g aria-hidden="true">
        <template v-if="eastWallType === 'window'">
          <rect x="977" y="88" width="9" height="404" class="win-glass" />
          <line x1="981.5" y1="88" x2="981.5" y2="492" class="win-mullion" stroke-width="1.5" />
          <text x="1008" y="290" text-anchor="middle" transform="rotate(90 1008 290)" class="wall-caption">东侧景观采光窗</text>
        </template>
        <template v-else-if="eastWallType === 'whiteboard'">
          <rect x="975" y="130" width="10" height="320" rx="2" class="wb-bar" />
          <text x="1008" y="290" text-anchor="middle" transform="rotate(90 1008 290)" class="wall-caption">协作白板与投影墙</text>
        </template>
        <template v-else>
          <rect x="974" y="136" width="12" height="308" rx="2" class="pwr-bar" />
          <text x="1008" y="290" text-anchor="middle" transform="rotate(90 1008 290)" class="wall-caption">强电配电柜 · USB-C</text>
        </template>
      </g>

      <!-- 北侧：木质书架带 + 饮水休息圆桌 + 绿植 -->
      <g aria-hidden="true">
        <rect x="96" y="46" width="110" height="24" rx="2" class="shelf-wood" />
        <line x1="118" y1="46" x2="118" y2="70" class="shelf-sep" />
        <line x1="140" y1="46" x2="140" y2="70" class="shelf-sep" />
        <line x1="162" y1="46" x2="162" y2="70" class="shelf-sep" />
        <line x1="184" y1="46" x2="184" y2="70" class="shelf-sep" />

        <rect x="230" y="46" width="110" height="24" rx="2" class="shelf-wood" />
        <line x1="252" y1="46" x2="252" y2="70" class="shelf-sep" />
        <line x1="274" y1="46" x2="274" y2="70" class="shelf-sep" />
        <line x1="296" y1="46" x2="296" y2="70" class="shelf-sep" />
        <line x1="318" y1="46" x2="318" y2="70" class="shelf-sep" />
        <text x="218" y="85" text-anchor="middle" class="feature-label">文献书架与静读隔断区</text>

        <text x="540" y="64" text-anchor="middle" class="room-watermark">{{ room?.roomCode || '' }} 俯瞰平面 · {{ roomTypeLabel }}</text>

        <circle cx="842" cy="64" r="14" class="tea-table" />
        <circle cx="816" cy="60" r="9" class="plant-pot" />
        <circle cx="816" cy="60" r="4" class="plant-leaf" />
        <circle cx="916" cy="60" r="9" class="plant-pot" />
        <circle cx="916" cy="60" r="4" class="plant-leaf" />
        <text x="866" y="86" text-anchor="middle" class="feature-label">饮水休息角</text>
      </g>

      <!-- 中央人行主过道 + 结构承重立柱 -->
      <g aria-hidden="true">
        <rect x="76" y="286" width="888" height="44" rx="2" class="aisle-strip" />
        <line x1="106" y1="308" x2="934" y2="308" class="aisle-dash" />
        <rect x="76" y="294" width="28" height="28" rx="2" class="pillar-sq" />
        <rect x="936" y="294" width="28" height="28" rx="2" class="pillar-sq" />
        <text x="520" y="312" text-anchor="middle" class="aisle-text">中央人行主过道 · 应急疏散通道</text>
        <text x="90" y="334" text-anchor="middle" class="pillar-text">柱·插座</text>
        <text x="950" y="334" text-anchor="middle" class="pillar-text">柱·插座</text>
      </g>

      <!-- 201 协作研讨室：4 张圆角四人研讨木长桌底座 -->
      <g v-if="roomType === 'DISCUSSION'" aria-hidden="true">
        <g v-for="tbl in collabTables" :key="tbl.id">
          <rect :x="tbl.x" :y="tbl.y" :width="tbl.w" :height="tbl.h" rx="18" class="collab-slab" />
          <rect :x="tbl.x + 12" :y="tbl.y + tbl.h / 2 - 4" :width="tbl.w - 24" :height="8" rx="4" class="power-hub" />
        </g>
      </g>

      <!-- 401 电子电源室：双排走线供电中岛通道 -->
      <g v-if="roomType === 'POWER'" aria-hidden="true">
        <rect x="116" y="191" width="808" height="10" rx="4" class="cable-channel" />
        <rect x="116" y="427" width="808" height="10" rx="4" class="cable-channel" />
      </g>

      <!-- 全部真实数据库座位 -->
      <g
        v-for="item in layoutSeats"
        :key="item.seat.id"
        class="seat-node"
        :class="[
          mapMode === 'heat' ? heatClass(item.seat.heatRatio) : ('st-' + item.seat.displayState.toLowerCase()),
          {
            selected: selectedSeatId === item.seat.id,
            dimmed: !item.seat._matchesFilter,
            'nlp-hit': nlpHighlightMap && nlpHighlightMap.has(item.seat.id)
          }
        ]"
        role="button"
        tabindex="0"
        :aria-label="seatTooltip(item.seat)"
        :data-seat-id="item.seat.id"
        :data-seat-no="item.seat.seatNo"
        :data-repair="mapMode==='realtime' && item.seat.repairStatus ? item.seat.repairStatus : undefined"
        @pointerenter="previewSeat(item.seat, $event)"
        @pointerleave="emit('dismiss')"
        @focus="previewSeat(item.seat, $event)"
        @blur="emit('dismiss')"
        @keydown.esc="emit('dismiss')"
        :aria-pressed="selectedSeatId === item.seat.id"
        @click="$emit('select', item.seat)"
        @keydown.enter.prevent="$emit('select', item.seat)"
        @keydown.space.prevent="$emit('select', item.seat)"
      >
        <title v-if="!dayPreview">{{ seatTooltip(item.seat) }}</title>

        <circle
          v-if="item.seat.hasLamp && (occupancyState(item.seat) === 'IN_USE') && (ambiencePhase === 'dusk' || ambiencePhase === 'night')"
          :cx="item.cx + 30"
          :cy="item.cy - 10"
          r="34"
          fill="url(#warmLampAura)"
          pointer-events="none"
        />

        <path
          v-if="roomType === 'QUIET'"
          :d="`M ${item.cx - 48} ${item.cy + 14} L ${item.cx - 48} ${item.cy - 28} L ${item.cx + 48} ${item.cy - 28} L ${item.cx + 48} ${item.cy + 14}`"
          fill="none"
          class="carrel-wood"
          stroke-width="4"
          stroke-linejoin="round"
        />

        <g :transform="chairTransform(item)">
          <rect x="-17" y="-8" width="34" height="16" rx="7" class="chair-seat" />
          <path d="M -15 8 Q 0 13 15 8" fill="none" class="chair-back" stroke-width="2.5" stroke-linecap="round" />
        </g>

        <rect
          :x="item.deskX"
          :y="item.deskY"
          :width="item.deskW"
          :height="item.deskH"
          rx="5"
          class="desk-rect"
          :fill="item.seat.displayState === 'MAINTENANCE' && mapMode !== 'heat' ? 'url(#maintHatch)' : undefined"
        />

        <g v-if="mapMode === 'realtime'" pointer-events="none">
          <template v-if="occupancyState(item.seat) === 'IN_USE'">
            <rect :x="item.cx - 14" :y="item.deskY + 8" width="24" height="14" rx="2" class="laptop-body" />
            <line :x1="item.cx - 11" :y1="item.deskY + 12" :x2="item.cx + 7" :y2="item.deskY + 12" class="laptop-line" />
          </template>
          <template v-if="occupancyState(item.seat) === 'TEMP_LEAVE'">
            <rect :x="item.cx - 22" :y="item.deskY + 9" width="18" height="12" rx="1.5" class="book-open" />
            <circle :cx="item.cx + 12" :cy="item.deskY + 15" r="4.5" class="cup-mark" />
          </template>
          <circle
            v-if="item.seat.hasLamp"
            :cx="item.deskX + item.deskW - 10"
            :cy="item.deskY + 10"
            r="3.8"
            class="lamp-dot"
            :class="{ lit: occupancyState(item.seat) === 'IN_USE' }"
          />
          <g
            v-if="item.seat.hasPower"
            :transform="`translate(${item.deskX + 6}, ${item.deskY + 5})`"
            class="power-outlet"
          >
            <rect x="0" y="0" width="16" height="10" rx="2" class="outlet-plate" />
            <line x1="4.5" y1="3" x2="4.5" y2="7" class="outlet-slot" stroke-width="1.3" stroke-linecap="round" />
            <line x1="8.5" y1="3" x2="8.5" y2="7" class="outlet-slot" stroke-width="1.3" stroke-linecap="round" />
            <circle cx="12.8" cy="5" r="1.4" class="outlet-led" />
          </g>
        </g>

        <g v-if="mapMode === 'realtime'" :transform="chairTransform(item)" pointer-events="none" aria-hidden="true">
          <g v-if="occupancyState(item.seat) === 'IN_USE'" class="reading-person">
            <path d="M-13 3 Q-16 -4 -9 -7 Q0 -10 9 -7 Q16 -4 13 3 Q0 11 -13 3Z" fill="#507b80" stroke="#30545d" />
            <path d="M-11 -3 Q-15 -9 -9 -16 M11 -3 Q15 -9 9 -16" fill="none" stroke="#618f92" stroke-width="5" stroke-linecap="round" />
            <circle cx="-8" cy="-16" r="2.3" fill="#e1b48e" /><circle cx="8" cy="-16" r="2.3" fill="#e1b48e" />
            <ellipse cx="0" cy="-3" rx="7.2" ry="7.6" fill="#263b42" stroke="#a9babd" stroke-width="0.7" />
            <path d="M-4 -6 Q-1 -10 4 -7" fill="none" stroke="#536871" stroke-linecap="round" />
          </g>
          <g v-else-if="occupancyState(item.seat) === 'TEMP_LEAVE'" class="seat-bag">
            <path d="M-4 -6 Q0 -13 4 -6" fill="none" stroke="#755030" stroke-width="2" />
            <rect x="-9" y="-7" width="18" height="14" rx="4" fill="#b68149" stroke="#6c4a2c" />
            <rect x="-6" y="-1" width="12" height="6" rx="2" fill="#d7aa6b" stroke="#896333" />
            <path d="M-4 1h8" stroke="#fff2cf" />
          </g>
        </g>
        <text :x="item.cx" :y="item.deskY + item.deskH - 7" text-anchor="middle" class="seat-code">
          {{ item.seat.seatNo }}
        </text>
        <text v-if="mapMode === 'heat'" :x="item.cx" :y="item.deskY + 16" text-anchor="middle" class="heat-val">
          {{ item.seat.heatCount ?? 0 }}次
        </text>
        <text v-if="item.seat.displayState === 'MY_SEAT' && mapMode === 'realtime'" :x="item.deskX + item.deskW - 18" :y="item.deskY + item.deskH - 7" class="mine-tag">
          我
        </text>

        <g v-if="nlpHighlightMap && nlpHighlightMap.has(item.seat.id)" pointer-events="none">
          <rect :x="item.deskX + item.deskW - 28" :y="item.deskY - 11" width="30" height="16" rx="4" class="nlp-tag-bg" />
          <text :x="item.deskX + item.deskW - 13" :y="item.deskY + 1" text-anchor="middle" class="nlp-tag-txt">
            荐{{ nlpHighlightMap.get(item.seat.id) }}
          </text>
        </g>

        <g v-if="selectedSeatId === item.seat.id" class="sel-reticle" pointer-events="none">
          <path :d="`M ${item.deskX - 7} ${item.deskY + 4} L ${item.deskX - 7} ${item.deskY - 7} L ${item.deskX + 4} ${item.deskY - 7}`" fill="none" />
          <path :d="`M ${item.deskX + item.deskW - 4} ${item.deskY - 7} L ${item.deskX + item.deskW + 7} ${item.deskY - 7} L ${item.deskX + item.deskW + 7} ${item.deskY + 4}`" fill="none" />
          <path :d="`M ${item.deskX - 7} ${item.deskY + item.deskH - 4} L ${item.deskX - 7} ${item.deskY + item.deskH + 7} L ${item.deskX + 4} ${item.deskY + item.deskH + 7}`" fill="none" />
          <path :d="`M ${item.deskX + item.deskW - 4} ${item.deskY + item.deskH + 7} L ${item.deskX + item.deskW + 7} ${item.deskY + item.deskH + 7} L ${item.deskX + item.deskW + 7} ${item.deskY + item.deskH - 4}`" fill="none" />
        </g>
      </g>

      <!-- 南侧双开 90° 门弧 + 闸机与桌面扫码核验区 -->
      <g aria-hidden="true">
        <rect x="480" y="534" width="80" height="12" class="rm-bg" />
        <line x1="484" y1="540" x2="484" y2="508" class="door-leaf" stroke-width="2.5" />
        <path d="M 484 508 A 32 32 0 0 1 516 540" fill="none" class="door-arc" stroke-dasharray="4 3" />
        <line x1="556" y1="540" x2="556" y2="508" class="door-leaf" stroke-width="2.5" />
        <path d="M 524 540 A 32 32 0 0 1 556 508" fill="none" class="door-arc" stroke-dasharray="4 3" />
        <text x="520" y="564" text-anchor="middle" class="feature-label">主入口闸机 · 桌面 QR 扫码核验区</text>
      </g>

      <!-- 图例 -->
      <g transform="translate(88, 566)" aria-hidden="true">
        <template v-if="mapMode === 'realtime'">
          <rect x="0" y="-9" width="12" height="10" rx="2" class="lg free" /><text x="17" y="0" class="lg-txt">空闲</text>
          <rect x="58" y="-9" width="12" height="10" rx="2" class="lg mine" /><text x="75" y="0" class="lg-txt">本人</text>
          <rect x="116" y="-9" width="12" height="10" rx="2" class="lg use" /><text x="133" y="0" class="lg-txt">在座</text>
          <rect x="174" y="-9" width="12" height="10" rx="2" class="lg leave" /><text x="191" y="0" class="lg-txt">暂离</text>
          <rect x="232" y="-9" width="12" height="10" rx="2" class="lg pend" /><text x="249" y="0" class="lg-txt">待签</text>
          <rect x="290" y="-9" width="12" height="10" rx="2" class="lg maint" /><text x="307" y="0" class="lg-txt">检修</text>

          <g transform="translate(658, -9)" class="power-outlet">
            <rect x="0" y="0" width="16" height="10" rx="2" class="outlet-plate" />
            <line x1="4.5" y1="3" x2="4.5" y2="7" class="outlet-slot" stroke-width="1.3" stroke-linecap="round" />
            <line x1="8.5" y1="3" x2="8.5" y2="7" class="outlet-slot" stroke-width="1.3" stroke-linecap="round" />
            <circle cx="12.8" cy="5" r="1.4" class="outlet-led" />
          </g>
          <text x="679" y="0" class="lg-txt">桌面电源插座</text>
          <circle cx="776" cy="-4" r="4" class="lamp-dot lit" />
          <text x="786" y="0" class="lg-txt">护眼台灯</text>
        </template>
        <template v-else>
          <text x="0" y="0" class="lg-txt">近 30 日使用热度：低</text>
          <rect x="128" y="-9" width="16" height="10" rx="2" class="lg h1" />
          <rect x="148" y="-9" width="16" height="10" rx="2" class="lg h2" />
          <rect x="168" y="-9" width="16" height="10" rx="2" class="lg h3" />
          <text x="190" y="0" class="lg-txt">高</text>
        </template>
      </g>
    </svg>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  room: Object,
  dayPreview: Boolean,
  seats: { type: Array, default: () => [] },
  selectedSeatId: [Number, String, null],
  mapMode: { type: String, default: 'realtime' },
  nlpHighlightMap: Object,
  ambiencePhase: { type: String, default: 'afternoon' }
})

const emit = defineEmits(['select', 'preview', 'dismiss'])
function previewSeat(seat, event) {
  if (!props.dayPreview || event.pointerType === 'touch') return
  if (event.type === 'focus' && !event.currentTarget.matches(':focus-visible')) return
  emit('preview', seat, event.currentTarget.getBoundingClientRect())
}

const roomType = computed(() => props.room?.roomType || 'GENERAL')

const eastWallType = computed(() => {
  if (roomType.value === 'DISCUSSION') return 'whiteboard'
  if (roomType.value === 'POWER') return 'power'
  return 'window'
})

const roomTypeLabel = computed(() => {
  return {
    GENERAL: '综合阅览大厅',
    DISCUSSION: '四人协作研讨长桌区',
    QUIET: '独立隔断静音专区',
    POWER: '双排供电数字区'
  }[roomType.value] || '自习空间'
})

const collabTables = [
  { id: 't1', x: 148, y: 122, w: 300, h: 128 },
  { id: 't2', x: 592, y: 122, w: 300, h: 128 },
  { id: 't3', x: 148, y: 360, w: 300, h: 128 },
  { id: 't4', x: 592, y: 360, w: 300, h: 128 }
]

const layoutSeats = computed(() => {
  const list = props.seats || []
  const cols = Number(props.room?.gridCols || 5)
  const isDiscussion = roomType.value === 'DISCUSSION'

  if (isDiscussion) {
    return list.map((seat) => {
      const r = Number(seat.rowIdx || 1)
      const c = Number(seat.colIdx || 1)
      const isRightTable = c >= 3
      const isLowerHall = r >= 3
      const tableX = isRightTable ? 592 : 148
      const tableY = isLowerHall ? 360 : 122
      const localC = isRightTable ? c - 3 : c - 1
      const isBottomRow = r === 2 || r === 4
      const cx = tableX + (localC === 0 ? 84 : 216)
      const deskW = 104
      const deskH = 44
      const deskX = cx - deskW / 2
      const deskY = isBottomRow ? tableY + 74 : tableY + 10
      return {
        seat,
        cx,
        cy: deskY + deskH / 2,
        deskX,
        deskY,
        deskW,
        deskH,
        chairSide: isBottomRow ? 'bottom' : 'top'
      }
    })
  }

  const rowYs = [142, 232, 376, 462]
  const usableW = 812
  const startX = 114
  const stepX = usableW / Math.max(1, cols)
  const deskW = cols === 4 ? 124 : 102
  const deskH = 44

  return list.map((seat) => {
    const r = Math.min(4, Math.max(1, Number(seat.rowIdx || 1)))
    const c = Math.min(cols, Math.max(1, Number(seat.colIdx || 1)))
    const cx = startX + (c - 0.5) * stepX
    const cy = rowYs[r - 1]
    return {
      seat,
      cx,
      cy,
      deskX: cx - deskW / 2,
      deskY: cy - deskH / 2,
      deskW,
      deskH,
      chairSide: 'bottom'
    }
  })
})

function occupancyState(seat) {
  if (seat.displayState !== 'MY_SEAT') return seat.displayState
  return seat.daySlots?.find(slot => slot.reservationId === seat.currentReservationId)?.status || 'PENDING_CHECKIN'
}

function chairTransform(item) {
  const st = occupancyState(item.seat)
  const pulled = st === 'IN_USE' ? 10 : (st === 'TEMP_LEAVE' ? 12 : 4)
  const rot = st === 'TEMP_LEAVE' ? 18 : 0
  if (item.chairSide === 'top') {
    const y = item.deskY - pulled - 2
    return `translate(${item.cx}, ${y}) rotate(${180 + rot})`
  }
  const y = item.deskY + item.deskH + pulled + 2
  return `translate(${item.cx}, ${y}) rotate(${rot})`
}

function heatClass(ratio) {
  const r = Number(ratio || 0)
  if (r >= 75) return 'heat-high'
  if (r >= 45) return 'heat-mid'
  return 'heat-low'
}

function seatStateShort(s) {
  return { AVAILABLE: '空闲', MY_SEAT: '本人', IN_USE: '在座', TEMP_LEAVE: '暂离', PENDING_CHECKIN: '待签', WAITLIST_HOLD:'候补保留', MAINTENANCE: '检修' }[s] || s
}

function seatTooltip(s) {
  const eq = [s.hasWindow ? '靠窗' : '', s.hasPower ? '插座' : '', s.hasLamp ? '台灯' : ''].filter(Boolean).join('/') || '标准'
  const status = (s.displayState === 'MY_SEAT' ? '本人 · ' : '') + seatStateShort(occupancyState(s))
  const slots = (s.daySlots || []).map(t => t.startTime + '–' + t.endTime).join('、')
  return [s.seatNo + ' 座', status, s.repairStatus ? (s.repairStatus==='PROCESSING' ? '报修处理中' : '已报修待核查') : '', s.zoneLabel, eq, '近30日' + (s.heatCount ?? 0) + '次', slots ? '当日已约 ' + slots : '当日无有效预约'].filter(Boolean).join(' · ')
}
</script>

<style scoped>
.bp-svg-wrap {
  border: 1px solid var(--border-strong);
  border-radius: 8px;
  background: var(--blueprint-floor);
  overflow-x: auto;
}

.room-svg {
  display: block;
  width: 100%;
  min-width: 720px;
  max-height: calc(100vh - 205px);
  height: auto;
}

.rm-bg { fill: var(--bg-subtle); }
.rm-floor { fill: var(--blueprint-floor); }
.rm-wall { stroke: var(--text-primary); }

.hatch-bg { fill: var(--danger-soft); }
.hatch-line { stroke: var(--danger); opacity: 0.25; }

.sun-start { stop-color: var(--window-beam); stop-opacity: 1; }
.sun-end { stop-color: var(--window-beam); stop-opacity: 0; }
.lamp-stop-in { stop-color: var(--lamp-glow); stop-opacity: 1; }
.lamp-stop-out { stop-color: var(--lamp-glow); stop-opacity: 0; }

.win-glass { fill: var(--window-glass); stroke: var(--window-stroke); stroke-width: 1.2; }
.win-mullion { stroke: var(--window-stroke); }
.wb-bar { fill: var(--mine-soft); stroke: var(--mine); stroke-width: 1.5; }
.pwr-bar { fill: var(--warn-soft); stroke: var(--warn); stroke-width: 1.5; }
.wall-caption { font-size: 11px; fill: var(--text-secondary); font-weight: 600; letter-spacing: 1px; }

.shelf-wood { fill: #9f815d; stroke: #6f563a; stroke-width: 1.2; }
.shelf-sep { stroke: #6f563a; stroke-width: 1; }
.tea-table { fill: var(--bg-card); stroke: var(--border-strong); stroke-width: 1.4; }
.plant-pot { fill: var(--bg-card); stroke: var(--border-strong); stroke-width: 1; }
.plant-leaf { fill: var(--brand); opacity: 0.55; }
.feature-label { font-size: 11px; fill: var(--text-muted); font-weight: 600; }
.room-watermark { font-size: 12px; fill: var(--text-muted); font-weight: 600; letter-spacing: 1px; }

.aisle-strip { fill: var(--blueprint-aisle); stroke: var(--border-strong); stroke-width: 1; stroke-dasharray: 4 4; }
.aisle-dash { stroke: var(--border-strong); stroke-width: 1; stroke-dasharray: 6 6; opacity: 0.6; }
.aisle-text { font-size: 11px; fill: var(--text-muted); font-weight: 600; }
.pillar-sq { fill: var(--bg-muted); stroke: var(--text-secondary); stroke-width: 1.5; }
.pillar-text { font-size: 10px; fill: var(--text-muted); font-weight: 600; }

.collab-slab { fill: var(--bg-subtle); stroke: var(--border-strong); stroke-width: 1.8; }
.power-hub { fill: var(--bg-muted); stroke: var(--border-strong); stroke-width: 1; }
.cable-channel { fill: var(--bg-muted); stroke: var(--border-strong); stroke-width: 1; }

.carrel-wood { stroke: #9c8264; opacity: 0.72; }
html[data-ambience="night"] .carrel-wood { stroke: #4b6178; }

.door-leaf { stroke: var(--brand); }
.door-arc { stroke: var(--brand); opacity: 0.65; }

.seat-node { cursor: pointer; outline: none; transition: opacity 0.16s ease; }
.seat-node.dimmed { opacity: 0.24; }
.seat-node:focus-visible .desk-rect { stroke: var(--brand); stroke-width: 3; }

.desk-rect { stroke-width: 1.6; transition: stroke 0.14s ease, stroke-width 0.14s ease; }
.seat-node:hover .desk-rect { stroke: var(--brand); stroke-width: 2.3; }
.chair-seat { fill: var(--bg-muted); stroke: var(--border-strong); stroke-width: 1.2; }
.chair-back { stroke: var(--text-muted); }

.laptop-body { fill: var(--bg-card); stroke: var(--text-secondary); stroke-width: 1; }
.laptop-line { stroke: var(--text-muted); stroke-width: 1; }
.book-open { fill: var(--warn-soft); stroke: var(--warn); stroke-width: 1; }
.cup-mark { fill: var(--bg-card); stroke: var(--warn); stroke-width: 1.2; }
.lamp-dot { fill: var(--text-muted); opacity: 0.4; }
.lamp-dot.lit { fill: #f59e0b; opacity: 1; }
.outlet-plate { fill: var(--bg-card); stroke: var(--warn); stroke-width: 1.1; }
.outlet-slot { stroke: var(--text-primary); }
.outlet-led { fill: #16a34a; }
html[data-ambience="night"] .outlet-led { fill: #4ade80; }

.seat-code { font-size: 12px; font-weight: 700; fill: var(--text-primary); pointer-events: none; }
.heat-val { font-size: 11px; font-weight: 700; fill: var(--text-primary); pointer-events: none; }
.mine-tag { font-size: 10.5px; font-weight: 800; fill: var(--mine); pointer-events: none; }

.st-available .desk-rect { fill: var(--brand-soft); stroke: var(--brand-border); }
.st-available .chair-seat { fill: var(--bg-card); stroke: var(--brand-border); }
.st-available .seat-code { fill: var(--brand); }

.st-my_seat .desk-rect { fill: var(--mine-soft); stroke: var(--mine); stroke-width: 2; }
.st-my_seat .chair-seat { fill: var(--mine-soft); stroke: var(--mine); }
.st-my_seat .seat-code { fill: var(--mine); }

.st-in_use .desk-rect { fill: var(--bg-muted); stroke: var(--text-muted); }
.st-in_use .chair-seat { fill: var(--bg-muted); stroke: var(--text-secondary); }

.st-temp_leave .desk-rect { fill: var(--warn-soft); stroke: var(--warn); }
.st-temp_leave .seat-code { fill: var(--warn); }

.st-waitlist_hold .desk-rect { fill:var(--warn-soft); stroke:var(--warn); stroke-dasharray:2 3; }
.st-waitlist_hold .seat-code { fill:var(--warn); }
.st-pending_checkin .desk-rect { fill: var(--pending-soft); stroke: var(--pending); stroke-dasharray: 5 3; }
.st-pending_checkin .seat-code { fill: var(--pending); }

.seat-node[data-repair] .desk-rect { stroke:var(--warn); stroke-width:2.3; stroke-dasharray:9 3 2 3; }
.seat-node.st-maintenance .desk-rect { stroke: var(--danger); }
.st-maintenance .seat-code { fill: var(--danger); }

.heat-low .desk-rect { fill: rgba(45, 212, 191, 0.2); stroke: rgba(20, 184, 166, 0.7); }
.heat-mid .desk-rect { fill: rgba(245, 158, 11, 0.26); stroke: rgba(217, 119, 6, 0.78); }
.heat-high .desk-rect { fill: rgba(239, 68, 68, 0.3); stroke: rgba(220, 38, 38, 0.85); }

.nlp-hit .desk-rect { stroke: var(--brand); stroke-width: 2.5; }
.nlp-tag-bg { fill: var(--brand); }
.nlp-tag-txt { font-size: 10px; font-weight: 700; fill: #fff; }
html[data-ambience="night"] .nlp-tag-txt { fill: #051618; }

.sel-reticle path { stroke: var(--brand); stroke-width: 2.8; stroke-linecap: square; }

.lg.free { fill: var(--brand-soft); stroke: var(--brand-border); stroke-width: 1.4; }
.lg.mine { fill: var(--mine-soft); stroke: var(--mine); stroke-width: 1.4; }
.lg.use { fill: var(--bg-muted); stroke: var(--text-muted); stroke-width: 1.4; }
.lg.leave { fill: var(--warn-soft); stroke: var(--warn); stroke-width: 1.4; }
.lg.pend { fill: var(--pending-soft); stroke: var(--pending); stroke-dasharray: 3 2; stroke-width: 1.4; }
.lg.maint { fill: var(--danger-soft); stroke: var(--danger); stroke-width: 1.4; }
.lg.h1 { fill: rgba(45, 212, 191, 0.55); }
.lg.h2 { fill: rgba(245, 158, 11, 0.65); }
.lg.h3 { fill: rgba(239, 68, 68, 0.75); }
.lg-txt { font-size: 11px; fill: var(--text-secondary); }
</style>
