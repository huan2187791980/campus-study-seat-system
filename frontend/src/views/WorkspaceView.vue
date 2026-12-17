<template>
  <main class="page-container">
    <!-- 1. 顶部：仅在存在进行中预约时显示紧凑状态条 -->
    <section v-if="activeReservation" class="active-banner card">
      <div class="ab-left">
        <span class="status-tag" :class="statusTagClass(activeReservation.status)">
          {{ statusLabel(activeReservation.status) }}
        </span>
        <strong class="ab-seat">{{ activeReservation.roomName }} · {{ activeReservation.seatNo }} 座</strong>
        <span class="ab-time">
          {{ activeReservation.reserveDate }} {{ fmtTime(activeReservation.startTime) }}–{{ fmtTime(activeReservation.endTime) }}
        </span>
        <span v-if="countdownText" class="ab-countdown">
          <Clock :size="14" :stroke-width="2" />
          {{ countdownText }}
        </span>
      </div>
      <div class="ab-actions">
        <button class="btn btn-sm" @click="openQr(activeReservation)">
          <QrCode :size="14" /> 桌面签到码
        </button>
        <button
          v-if="activeReservation.status === 'PENDING_CHECKIN'"
          class="btn btn-primary btn-sm"
          :disabled="actionBusy"
          @click="doCheckIn(activeReservation)"
        >
          立即签到
        </button>
        <button
          v-if="activeReservation.status === 'IN_USE'"
          class="btn btn-warn btn-sm"
          :disabled="actionBusy"
          @click="doTempLeave(activeReservation)"
        >
          登记暂离
        </button>
        <button
          v-if="activeReservation.status === 'TEMP_LEAVE'"
          class="btn btn-primary btn-sm"
          :disabled="actionBusy"
          @click="doReturn(activeReservation)"
        >
          返座恢复
        </button>
        <button
          v-if="activeReservation.status === 'IN_USE'"
          class="btn btn-sm"
          :disabled="actionBusy"
          @click="doExtend(activeReservation)"
        >
          续约 1 小时
        </button>
        <button
          v-if="activeReservation.status === 'IN_USE' || activeReservation.status === 'TEMP_LEAVE'"
          class="btn btn-danger btn-sm"
          :disabled="actionBusy"
          @click="doCheckOut(activeReservation)"
        >
          签退释放
        </button>
        <button
          v-if="activeReservation.status === 'PENDING_CHECKIN'"
          class="btn btn-danger btn-sm"
          :disabled="actionBusy"
          @click="doCancel(activeReservation)"
        >
          取消预约
        </button>
      </div>
    </section>

    <!-- 2. 顶部水平房间切换 Tab（取代原先臃肿的四张大房间卡片，把首屏焦点还给座位图） -->
    <div class="room-strip">
      <div class="room-nav-tabs">
        <button
          v-for="r in rooms"
          :key="r.id"
          type="button"
          class="room-nav-btn"
          :class="{ active: selectedRoomId === r.id }"
          @click="selectRoom(r.id)"
        >
          <span class="rnb-name">{{ r.roomName }}</span>
          <span class="rnb-free">余 {{ r.availableCount }}/{{ r.capacity }}</span>
        </button>
      </div>
    </div>

    <!-- 3. 核心两栏：左侧大平面座位图主舞台（70%），右侧仅留“座位详情”与“差异化推荐”两张卡（30%） -->
    <div class="workspace-grid">
      <div class="ws-main">
        <section class="card stage-card">
          <!-- 一体化条件筛选头 -->
          <div class="stage-toolbar">
            <div class="st-group">
              <div class="seg-group">
                <button
                  v-for="d in dateOptions"
                  :key="d.value"
                  type="button"
                  class="seg-btn"
                  :class="{ active: queryDate === d.value }"
                  @click="queryDate = d.value"
                >
                  {{ d.label }}
                </button>
              </div>

              <div class="time-range-inline">
                <select v-model="startTime" class="select time-select" @change="ensureValidEnd">
                  <option v-for="t in startOptions" :key="t" :value="t">{{ t }}</option>
                </select>
                <span style="color: var(--text-muted);">至</span>
                <select v-model="endTime" class="select time-select">
                  <option v-for="t in endOptions" :key="t" :value="t">{{ t }}</option>
                </select>
              </div>

              <div class="preset-links">
                <button
                  v-for="p in slotPresets"
                  :key="p.label"
                  type="button"
                  class="link-btn"
                  :class="{ active: startTime === p.start && endTime === p.end }"
                  @click="applyPreset(p.start, p.end)"
                >
                  {{ p.label }}
                </button>
              </div>
            </div>

            <div class="attr-checks">
              <label class="chk-label"><input type="checkbox" v-model="filterWindow" /> 靠窗</label>
              <label class="chk-label"><input type="checkbox" v-model="filterPower" /> 电源</label>
              <label class="chk-label"><input type="checkbox" v-model="filterLamp" /> 台灯</label>
            </div>
          </div>

          <!-- 嵌入式错峰调度建议闭环条（当预测峰值较高时主动引导一键换室或改期） -->
          <div v-if="peakAdvice && peakAdvice.hasSuggestion" class="peak-shift-bar">
            <div class="ps-text">
              <ArrowRightLeft :size="15" :stroke-width="1.9" />
              <span>{{ peakAdvice.message }}</span>
            </div>
            <button type="button" class="btn btn-sm btn-warn" @click="applyPeakShift">
              {{ peakAdvice.actionLabel }}
            </button>
          </div>

          <!-- 平面图标题与图例 -->
          <div class="map-head">
            <div>
              <h1 class="room-heading">{{ seatMap?.room?.roomName || '自习室平面布局' }}</h1>
              <p class="room-sub" v-if="seatMap?.room">
                {{ seatMap.room.floor }} 楼 · 开放 {{ fmtTime(seatMap.room.openTime) }}–{{ fmtTime(seatMap.room.closeTime) }} · {{ seatMap.room.description }}
              </p>
            </div>
            <div class="legend-bar">
              <span class="lg"><i class="dot dot-free"></i>空闲 {{ seatMap?.availableCount ?? 0 }}</span>
              <span class="lg"><i class="dot dot-mine"></i>本人预约</span>
              <span class="lg"><i class="dot dot-use"></i>使用中</span>
              <span class="lg"><i class="dot dot-leave"></i>暂离</span>
              <span class="lg"><i class="dot dot-pend"></i>待签到</span>
              <span class="lg"><i class="dot dot-maint"></i>检修</span>
            </div>
          </div>

          <!-- 大尺寸高可读性 2D 座位平面图 -->
          <div class="map-canvas">
            <div v-if="loadingMap" class="loading-inline">正在同步座位实时状态...</div>
            <div v-else-if="seatMap" class="floor-plan">
              <div class="window-strip">南向采光玻璃幕墙（靠窗侧）</div>
              <div class="plan-body">
                <div
                  class="seat-grid"
                  :style="{ gridTemplateColumns: `repeat(${seatMap.room.gridCols}, minmax(112px, 1fr))` }"
                >
                  <button
                    v-for="s in filteredSeats"
                    :key="s.id"
                    type="button"
                    class="seat-tile"
                    :class="[
                      'st-' + s.displayState.toLowerCase(),
                      { selected: selectedSeat && selectedSeat.id === s.id, dimmed: !s._matchesFilter }
                    ]"
                    @click="selectedSeat = s"
                  >
                    <div class="st-top">
                      <span class="st-no">{{ s.seatNo }}</span>
                      <span class="st-state">{{ seatStateShort(s.displayState) }}</span>
                    </div>
                    <div class="st-equip">
                      {{ formatEquipText(s) }}
                    </div>
                  </button>
                </div>
              </div>
              <div class="corridor-strip">主通道与桌面扫码签到区</div>
            </div>
          </div>
        </section>

        <!-- 下方负荷预测与周规律 -->
        <CrowdForecastPanel :room-id="selectedRoomId" :date="queryDate" />
      </div>

      <!-- 右侧栏：严格只保留“选中座位详情”与“差异化推荐”两张卡 -->
      <aside class="ws-side">
        <!-- 卡片 1：当前选中座位详情 -->
        <section class="card">
          <div class="card-header">
            <h2 class="card-title">
              <span>{{ selectedSeat ? `${selectedSeat.seatNo} 座详情` : '座位详情与预约' }}</span>
            </h2>
            <span v-if="selectedSeat" class="status-tag" :class="seatStatusClass(selectedSeat.displayState)">
              {{ seatStateLabel(selectedSeat.displayState) }}
            </span>
          </div>
          <div class="card-body">
            <template v-if="selectedSeat">
              <div class="detail-rows">
                <div class="d-row">
                  <span class="d-key">空间位置</span>
                  <span>{{ selectedSeat.zoneLabel }}（第 {{ selectedSeat.rowIdx }} 排第 {{ selectedSeat.colIdx }} 列）</span>
                </div>
                <div class="d-row">
                  <span class="d-key">桌面设施</span>
                  <span>{{ formatEquipFull(selectedSeat) }}</span>
                </div>
                <div class="d-row">
                  <span class="d-key">预约时段</span>
                  <strong>{{ queryDate }} {{ startTime }}–{{ endTime }}</strong>
                </div>
              </div>

              <div class="day-slots-box">
                <div class="ds-title">{{ queryDate }} 该座已占时段</div>
                <div v-if="selectedSeat.daySlots && selectedSeat.daySlots.length" class="ds-list">
                  <div v-for="sl in selectedSeat.daySlots" :key="sl.reservationId" class="ds-item">
                    <span>{{ sl.startTime }}–{{ sl.endTime }}</span>
                    <span style="color: var(--text-secondary);">
                      {{ sl.mine ? '本人已约' : statusLabel(sl.status) }}
                    </span>
                  </div>
                </div>
                <div v-else class="helper-text" style="margin-top: 2px;">当日全天暂无其他占用，可放心预约。</div>
              </div>

              <div style="margin-top: 16px;">
                <button
                  v-if="selectedSeat.displayState === 'AVAILABLE'"
                  class="btn btn-primary"
                  style="width: 100%; height: 40px; font-size: 14.5px;"
                  :disabled="bookingBusy"
                  @click="bookSeat(selectedSeat.id, 'MANUAL')"
                >
                  {{ bookingBusy ? '正在锁定座位...' : `确认预约 ${selectedSeat.seatNo} 座` }}
                </button>
                <button
                  v-else-if="selectedSeat.displayState !== 'MAINTENANCE' && selectedSeat.displayState !== 'MY_SEAT'"
                  class="btn btn-warn"
                  style="width: 100%; height: 40px;"
                  :disabled="bookingBusy"
                  @click="joinWaitlistForSeat(selectedSeat)"
                >
                  加入该座满座候补队列
                </button>
                <div v-else-if="selectedSeat.displayState === 'MAINTENANCE'" class="helper-text">
                  该座位桌面设施检修中，请在左侧点选相邻空闲位。
                </div>
                <div v-else class="helper-text">
                  您已锁定该座位，可在页面顶部直接签到或管理状态。
                </div>
              </div>
            </template>
            <div v-else class="empty-hint">
              请在左侧平面图点击任意座位，查看该座当日占用时间轴并提交预约。
            </div>
          </div>
        </section>

        <!-- 卡片 2：差异化推荐空位（每张卡推荐依据与理由独立不重复，不堆砌假高分胶囊） -->
        <section class="card">
          <div class="card-header">
            <h2 class="card-title">个性化推荐空位</h2>
            <button class="btn btn-sm" @click="loadRecommendations">换一批</button>
          </div>
          <div class="card-body">
            <div v-if="loadingRec" class="loading-inline">正在分析偏好与邻座空闲度...</div>
            <div v-else-if="recommendations.length" class="rec-list">
              <div v-for="item in recommendations" :key="item.seatId" class="rec-item">
                <div class="rec-top">
                  <strong class="rec-seat">{{ item.roomCode }} 室 · {{ item.seatNo }}</strong>
                  <span class="rec-basis">{{ item.recommendTag }}</span>
                </div>
                <p class="rec-reason">{{ item.reasonText }}</p>
                <div class="rec-foot">
                  <span class="rec-equip">{{ formatEquipItem(item) }}</span>
                  <button
                    class="btn btn-primary btn-sm"
                    :disabled="bookingBusy"
                    @click="bookSeat(item.seatId, 'RECOMMEND')"
                  >
                    直接预约
                  </button>
                </div>
              </div>
            </div>
            <div v-else class="empty-hint">
              当前筛选条件下暂无空闲推荐位，可取消勾选部分设施或切换时段。
            </div>
          </div>
        </section>
      </aside>
    </div>

    <QrModal
      :open="qrModal.open"
      :qr-token="qrModal.token"
      :seat-label="qrModal.label"
      @close="qrModal.open = false"
    />
  </main>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { Clock, QrCode, ArrowRightLeft } from 'lucide-vue-next'
import { api } from '../api/http'
import { askConfirm, refreshProfile, showToast } from '../stores/auth'
import CrowdForecastPanel from '../components/CrowdForecastPanel.vue'
import QrModal from '../components/QrModal.vue'

function formatDateOffset(offset) {
  const d = new Date()
  d.setDate(d.getDate() + offset)
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

const dateOptions = [
  { label: '今天', value: formatDateOffset(0) },
  { label: '明天', value: formatDateOffset(1) },
  { label: '后天', value: formatDateOffset(2) }
]

const slotPresets = [
  { label: '上午', start: '08:30', end: '12:00' },
  { label: '下午', start: '14:00', end: '18:00' },
  { label: '晚间', start: '18:30', end: '21:30' }
]

const allTicks = []
for (let h = 7; h <= 22; h++) {
  if (h > 7) allTicks.push(`${String(h).padStart(2, '0')}:00`)
  allTicks.push(`${String(h).padStart(2, '0')}:30`)
}
const startOptions = allTicks.slice(0, -1)

function defaultRange() {
  const h = new Date().getHours()
  if (h < 11) return ['08:30', '12:00']
  if (h < 17) return ['14:00', '18:00']
  if (h < 21) return ['18:30', '21:30']
  return ['14:00', '18:00']
}
const [defStart, defEnd] = defaultRange()

const queryDate = ref(new Date().getHours() >= 21 ? formatDateOffset(1) : formatDateOffset(0))
const startTime = ref(defStart)
const endTime = ref(defEnd)

const endOptions = computed(() => allTicks.filter((t) => t > startTime.value))

const filterWindow = ref(false)
const filterPower = ref(false)
const filterLamp = ref(false)

const rooms = ref([])
const selectedRoomId = ref(null)
const seatMap = ref(null)
const loadingMap = ref(false)
const selectedSeat = ref(null)

const recommendations = ref([])
const loadingRec = ref(false)
const peakAdvice = ref(null)

const myReservations = ref([])
const bookingBusy = ref(false)
const actionBusy = ref(false)
const nowTick = ref(Date.now())
const qrModal = reactive({ open: false, token: '', label: '' })

let timer = null
let pollTimer = null

const activeReservation = computed(() =>
  myReservations.value.find((r) => ['PENDING_CHECKIN', 'IN_USE', 'TEMP_LEAVE'].includes(r.status)) || null
)

const countdownText = computed(() => {
  const r = activeReservation.value
  if (!r) return ''
  let targetStr = null
  let prefix = ''
  if (r.status === 'PENDING_CHECKIN' && r.checkinDeadline) {
    targetStr = r.checkinDeadline
    prefix = '签到剩余 '
  } else if (r.status === 'TEMP_LEAVE' && r.leaveDeadline) {
    targetStr = r.leaveDeadline
    prefix = '暂离剩余 '
  }
  if (!targetStr) return ''
  const diffSec = Math.floor((new Date(targetStr.replace(' ', 'T')).getTime() - nowTick.value) / 1000)
  if (diffSec <= 0) return prefix + '已到期'
  const min = Math.floor(diffSec / 60)
  const sec = diffSec % 60
  return `${prefix}${min} 分 ${String(sec).padStart(2, '0')} 秒`
})

const filteredSeats = computed(() => {
  if (!seatMap.value || !seatMap.value.seats) return []
  return seatMap.value.seats.map((s) => {
    const match =
      (!filterWindow.value || s.hasWindow) &&
      (!filterPower.value || s.hasPower) &&
      (!filterLamp.value || s.hasLamp)
    return { ...s, _matchesFilter: match }
  })
})

function ensureValidEnd() {
  if (endTime.value <= startTime.value) {
    const idx = allTicks.indexOf(startTime.value)
    endTime.value = allTicks[Math.min(allTicks.length - 1, idx + 4)]
  }
}

function fmtTime(t) {
  return t ? String(t).slice(0, 5) : ''
}

function formatEquipText(s) {
  const arr = []
  if (s.hasWindow) arr.push('靠窗')
  if (s.hasPower) arr.push('电源')
  if (s.hasLamp) arr.push('台灯')
  return arr.length ? arr.join(' · ') : '标准阅读座'
}

function formatEquipFull(s) {
  const arr = []
  if (s.hasWindow) arr.push('靠窗自然采光')
  if (s.hasPower) arr.push('桌面供电插座')
  if (s.hasLamp) arr.push('独立护眼台灯')
  return arr.length ? arr.join(' · ') : '标准桌面配置'
}

function formatEquipItem(item) {
  const arr = [`${item.floor} 楼`]
  if (item.hasWindow) arr.push('靠窗')
  if (item.hasPower) arr.push('电源')
  if (item.hasLamp) arr.push('台灯')
  return arr.join(' · ')
}

function statusLabel(s) {
  const m = {
    PENDING_CHECKIN: '待签到',
    IN_USE: '使用中',
    TEMP_LEAVE: '暂离中',
    COMPLETED: '已完成',
    CANCELLED: '已取消',
    NO_SHOW_VIOLATION: '未签到违约',
    LEAVE_TIMEOUT_VIOLATION: '暂离超时违约'
  }
  return m[s] || s
}

function statusTagClass(s) {
  if (s === 'IN_USE') return 'st-green'
  if (s === 'PENDING_CHECKIN') return 'st-pending'
  if (s === 'TEMP_LEAVE') return 'st-warn'
  return 'st-gray'
}

function seatStateShort(s) {
  const m = {
    AVAILABLE: '空闲',
    MY_SEAT: '本人',
    IN_USE: '在座',
    TEMP_LEAVE: '暂离',
    PENDING_CHECKIN: '待签',
    MAINTENANCE: '检修'
  }
  return m[s] || s
}

function seatStateLabel(s) {
  const m = {
    AVAILABLE: '空闲可约',
    MY_SEAT: '本人已约',
    IN_USE: '他人使用中',
    TEMP_LEAVE: '暂离保留中',
    PENDING_CHECKIN: '待扫码签到',
    MAINTENANCE: '设施检修'
  }
  return m[s] || s
}

function seatStatusClass(s) {
  if (s === 'AVAILABLE') return 'st-green'
  if (s === 'MY_SEAT') return 'st-blue'
  if (s === 'TEMP_LEAVE') return 'st-warn'
  if (s === 'PENDING_CHECKIN') return 'st-pending'
  return 'st-gray'
}

function applyPreset(st, et) {
  startTime.value = st
  endTime.value = et
}

function selectRoom(id) {
  selectedRoomId.value = id
  selectedSeat.value = null
}

function applyPeakShift() {
  if (!peakAdvice.value) return
  if (peakAdvice.value.targetRoomId) {
    selectedRoomId.value = peakAdvice.value.targetRoomId
  }
  if (peakAdvice.value.targetStartTime && peakAdvice.value.targetEndTime) {
    startTime.value = peakAdvice.value.targetStartTime
    endTime.value = peakAdvice.value.targetEndTime
  }
  selectedSeat.value = null
  showToast('已切换至错峰低密方案')
}

async function loadRooms() {
  const res = await api.listRooms({ date: queryDate.value, startTime: startTime.value, endTime: endTime.value })
  rooms.value = res.data || []
  if (!selectedRoomId.value && rooms.value.length) {
    const quiet = rooms.value.find((r) => r.roomType === 'QUIET') || rooms.value[0]
    selectedRoomId.value = quiet.id
  }
}

async function loadSeatMap() {
  if (!selectedRoomId.value) return
  loadingMap.value = true
  try {
    const res = await api.getSeatMap(selectedRoomId.value, {
      date: queryDate.value,
      startTime: startTime.value,
      endTime: endTime.value
    })
    seatMap.value = res.data
    if (selectedSeat.value) {
      const refreshed = (seatMap.value.seats || []).find((s) => s.id === selectedSeat.value.id)
      selectedSeat.value = refreshed || null
    } else if (seatMap.value.seats && seatMap.value.seats.length) {
      // 默认预选第一个空闲座，让右侧详情卡开屏即有实质内容而非空框
      selectedSeat.value = seatMap.value.seats.find((s) => s.displayState === 'AVAILABLE') || seatMap.value.seats[0]
    }
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    loadingMap.value = false
  }
}

async function loadPeakAdvice() {
  if (!selectedRoomId.value) return
  try {
    const res = await api.peakShift({
      roomId: selectedRoomId.value,
      date: queryDate.value,
      startTime: startTime.value,
      endTime: endTime.value
    })
    peakAdvice.value = res.data
  } catch {
    peakAdvice.value = null
  }
}

async function loadRecommendations() {
  loadingRec.value = true
  try {
    const res = await api.recommendSeats({
      date: queryDate.value,
      startTime: startTime.value,
      endTime: endTime.value,
      preferWindow: filterWindow.value || '',
      preferPower: filterPower.value || '',
      preferLamp: filterLamp.value || '',
      limit: 3
    })
    recommendations.value = res.data.recommendations || []
  } catch {
    recommendations.value = []
  } finally {
    loadingRec.value = false
  }
}

async function loadMyActive() {
  try {
    const res = await api.myReservations()
    myReservations.value = res.data || []
  } catch {
    myReservations.value = []
  }
}

async function loadAllData() {
  await loadRooms()
  await Promise.all([loadSeatMap(), loadPeakAdvice(), loadRecommendations(), loadMyActive()])
}

async function bookSeat(seatId, source) {
  bookingBusy.value = true
  try {
    await api.createReservation({
      seatId,
      reserveDate: queryDate.value,
      startTime: startTime.value,
      endTime: endTime.value,
      source
    })
    showToast('座位已锁定，请在截止前完成扫码签到')
    await Promise.all([loadAllData(), refreshProfile()])
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    bookingBusy.value = false
  }
}

async function joinWaitlistForSeat(seat) {
  bookingBusy.value = true
  try {
    await api.joinWaitlist({
      roomId: seat.roomId,
      seatId: seat.id,
      reserveDate: queryDate.value,
      startTime: startTime.value,
      endTime: endTime.value,
      preferWindow: seat.hasWindow,
      preferPower: seat.hasPower
    })
    showToast('已加入满座候补，座位释放后自动顺延分配')
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    bookingBusy.value = false
  }
}

function openQr(r) {
  qrModal.token = r.qrToken
  qrModal.label = `${r.roomName} ${r.seatNo}`
  qrModal.open = true
}

async function doCheckIn(r) {
  actionBusy.value = true
  try {
    await api.checkIn(r.id, r.qrToken)
    showToast('签到完成，座位已切换为使用中')
    await loadAllData()
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    actionBusy.value = false
  }
}

async function doTempLeave(r) {
  actionBusy.value = true
  try {
    await api.tempLeave(r.id)
    showToast('已登记暂离，请按时返座')
    await loadAllData()
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    actionBusy.value = false
  }
}

async function doReturn(r) {
  actionBusy.value = true
  try {
    await api.returnFromLeave(r.id)
    showToast('已恢复在座使用状态')
    await loadAllData()
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    actionBusy.value = false
  }
}

async function doExtend(r) {
  actionBusy.value = true
  try {
    await api.extendReservation(r.id, 60)
    showToast('已续约延长 1 小时')
    await loadAllData()
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    actionBusy.value = false
  }
}

async function doCheckOut(r) {
  const ok = await askConfirm({
    title: '确认签退释放座位',
    message: `确认结束 ${r.roomName} ${r.seatNo} 座的使用并立即释放座位吗？`,
    confirmText: '确认签退',
    danger: true
  })
  if (!ok) return
  actionBusy.value = true
  try {
    await api.checkOut(r.id)
    showToast('已签退释放座位，守约信用已结算')
    await Promise.all([loadAllData(), refreshProfile()])
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    actionBusy.value = false
  }
}

async function doCancel(r) {
  const ok = await askConfirm({
    title: '确认取消预约',
    message: `取消后 ${r.roomName} ${r.seatNo} 座将释放给其他同学或候补队列。`,
    confirmText: '确认取消',
    danger: true
  })
  if (!ok) return
  actionBusy.value = true
  try {
    await api.cancelReservation(r.id)
    showToast('预约已取消')
    await loadAllData()
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    actionBusy.value = false
  }
}

watch([queryDate, startTime, endTime], () => {
  loadAllData()
})

watch(selectedRoomId, () => {
  Promise.all([loadSeatMap(), loadPeakAdvice()])
})

watch([filterWindow, filterPower, filterLamp], () => {
  loadRecommendations()
})

onMounted(async () => {
  await loadAllData()
  timer = setInterval(() => { nowTick.value = Date.now() }, 1000)
  pollTimer = setInterval(() => { loadAllData() }, 30000)
})

onBeforeUnmount(() => {
  clearInterval(timer)
  clearInterval(pollTimer)
})
</script>

<style scoped>
.active-banner {
  padding: 12px 18px;
  margin-bottom: 16px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  border-left: 4px solid var(--brand);
}
.ab-left {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}
.ab-seat {
  font-size: 15.5px;
}
.ab-time {
  font-size: 14px;
  color: var(--text-secondary);
}
.ab-countdown {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--pending);
}
.ab-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.room-strip {
  border-bottom: 1px solid var(--border-strong);
  margin-bottom: 18px;
}
.room-nav-tabs {
  display: flex;
  gap: 6px;
  overflow-x: auto;
}
.room-nav-btn {
  background: none;
  border: none;
  border-bottom: 3px solid transparent;
  padding: 10px 18px;
  cursor: pointer;
  display: inline-flex;
  align-items: baseline;
  gap: 8px;
  color: var(--text-secondary);
  white-space: nowrap;
  transition: color 0.15s, border-color 0.15s;
}
.room-nav-btn:hover {
  color: var(--text-primary);
}
.room-nav-btn.active {
  color: var(--brand);
  border-bottom-color: var(--brand);
}
.rnb-name {
  font-size: 15.5px;
  font-weight: 600;
}
.rnb-free {
  font-size: 13px;
  color: var(--text-muted);
}
.room-nav-btn.active .rnb-free {
  color: var(--brand);
  font-weight: 600;
}

.workspace-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 360px;
  gap: 20px;
  align-items: start;
}
.ws-main, .ws-side {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.stage-card {
  overflow: hidden;
}
.stage-toolbar {
  padding: 14px 20px;
  border-bottom: 1px solid var(--border);
  background: #fafbf9;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.st-group {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}
.seg-group {
  display: inline-flex;
  border: 1px solid var(--border-strong);
  border-radius: 6px;
  overflow: hidden;
  background: #fff;
}
.seg-btn {
  border: none;
  background: none;
  padding: 6px 13px;
  font-size: 13.5px;
  color: var(--text-secondary);
  cursor: pointer;
  border-right: 1px solid var(--border);
}
.seg-btn:last-child {
  border-right: none;
}
.seg-btn.active {
  background: var(--brand);
  color: #fff;
  font-weight: 600;
}
.time-range-inline {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.time-select {
  width: 94px;
  padding: 5px 8px;
  height: 33px;
  font-size: 13.5px;
}
.preset-links {
  display: inline-flex;
  gap: 4px;
}
.link-btn {
  border: none;
  background: none;
  color: var(--text-secondary);
  font-size: 13px;
  padding: 4px 8px;
  border-radius: 4px;
  cursor: pointer;
}
.link-btn:hover, .link-btn.active {
  color: var(--brand);
  background: var(--brand-soft);
  font-weight: 600;
}
.attr-checks {
  display: flex;
  gap: 14px;
}
.chk-label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13.5px;
  color: var(--text-secondary);
  cursor: pointer;
}

.peak-shift-bar {
  padding: 10px 20px;
  background: var(--warn-soft);
  border-bottom: 1px solid #ecd4a8;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  font-size: 13.5px;
  color: #784908;
}
.ps-text {
  display: flex;
  align-items: center;
  gap: 8px;
}

.map-head {
  padding: 18px 22px 12px;
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: flex-end;
  gap: 12px;
}
.room-heading {
  margin: 0;
  font-size: 21px;
  font-weight: 700;
  color: var(--text-primary);
}
.room-sub {
  margin: 4px 0 0;
  font-size: 13.5px;
  color: var(--text-muted);
}
.legend-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 13px;
  font-size: 13px;
  color: var(--text-secondary);
}
.lg {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.dot {
  width: 11px;
  height: 11px;
  border-radius: 2px;
  display: inline-block;
}
.dot-free { background: #f2faf6; border: 1.5px solid var(--brand); }
.dot-mine { background: var(--mine-soft); border: 1.5px solid var(--mine); }
.dot-use { background: var(--occupied-bg); border: 1.5px solid #8c9c94; }
.dot-leave { background: var(--warn-soft); border: 1.5px solid var(--warn); }
.dot-pend { background: var(--pending-soft); border: 1.5px solid var(--pending); }
.dot-maint { background: var(--maint-bg); border: 1.5px dashed #939d97; }

.map-canvas {
  padding: 4px 22px 22px;
}
.floor-plan {
  border: 1px solid var(--border);
  border-radius: 8px;
  background: #f9faf8;
  overflow: hidden;
}
.window-strip {
  background: #e6f0eb;
  color: var(--brand);
  font-size: 13px;
  font-weight: 600;
  text-align: center;
  padding: 7px;
  border-bottom: 1px solid #cce0d5;
}
.plan-body {
  padding: 20px;
  overflow-x: auto;
}
.seat-grid {
  display: grid;
  gap: 12px;
}
.seat-tile {
  border: 1px solid var(--border-strong);
  border-radius: 7px;
  padding: 12px 13px;
  background: #fff;
  text-align: left;
  cursor: pointer;
  transition: border-color 0.15s, background 0.15s;
}
.seat-tile.st-available {
  border-color: var(--brand-border);
  background: #f5fbf8;
}
.seat-tile.st-available:hover {
  border-color: var(--brand);
  background: var(--brand-soft);
}
.seat-tile.st-my_seat {
  border-color: var(--mine);
  background: var(--mine-soft);
}
.seat-tile.st-in_use {
  background: var(--occupied-bg);
  color: var(--occupied-text);
  border-color: #c5cfc9;
}
.seat-tile.st-temp_leave {
  background: var(--warn-soft);
  border-color: #e2be80;
}
.seat-tile.st-pending_checkin {
  background: var(--pending-soft);
  border-color: #e2b296;
}
.seat-tile.st-maintenance {
  background: var(--maint-bg);
  border-style: dashed;
  color: var(--maint-text);
}
.seat-tile.selected {
  outline: 2px solid var(--brand);
  outline-offset: 1px;
}
.seat-tile.dimmed {
  opacity: 0.3;
}
.st-top {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}
.st-no {
  font-weight: 700;
  font-size: 16px;
}
.st-state {
  font-size: 12.5px;
  color: var(--text-secondary);
}
.st-equip {
  margin-top: 7px;
  font-size: 12.5px;
  color: var(--text-muted);
}
.seat-tile.st-available .st-equip {
  color: var(--brand);
}
.corridor-strip {
  border-top: 1px dashed var(--border-strong);
  padding: 8px;
  text-align: center;
  font-size: 13px;
  color: var(--text-muted);
  background: #f1f3f0;
}

.detail-rows {
  display: flex;
  flex-direction: column;
  gap: 10px;
  font-size: 14px;
}
.d-row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
}
.d-key {
  color: var(--text-muted);
  flex-shrink: 0;
}
.day-slots-box {
  margin-top: 16px;
  padding: 12px 14px;
  border-radius: 6px;
  background: var(--bg-subtle);
}
.ds-title {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 6px;
}
.ds-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.ds-item {
  display: flex;
  justify-content: space-between;
  font-size: 13.5px;
}
.empty-hint {
  padding: 18px 4px;
  color: var(--text-muted);
  font-size: 13.5px;
}

.rec-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.rec-item {
  border-bottom: 1px solid var(--border);
  padding-bottom: 12px;
}
.rec-item:last-child {
  border-bottom: none;
  padding-bottom: 0;
}
.rec-top {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 8px;
}
.rec-seat {
  font-size: 15px;
}
.rec-basis {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--brand);
}
.rec-reason {
  margin: 6px 0 9px;
  font-size: 13.5px;
  color: var(--text-secondary);
  line-height: 1.55;
}
.rec-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.rec-equip {
  font-size: 12.5px;
  color: var(--text-muted);
}

@media (max-width: 1080px) {
  .workspace-grid {
    grid-template-columns: 1fr;
  }
}
</style>
