<template>
  <main class="page-container">
    <!-- 1. 当前有效预约实时状态条 -->
    <section v-if="activeReservation" class="active-banner card">
      <div class="ab-left">
        <span class="badge" :class="statusBadgeClass(activeReservation.status)">
          {{ statusLabel(activeReservation.status) }}
        </span>
        <strong>{{ activeReservation.roomName }} · {{ activeReservation.seatNo }} 座</strong>
        <span class="ab-time">
          {{ activeReservation.reserveDate }} {{ fmtTime(activeReservation.startTime) }}–{{ fmtTime(activeReservation.endTime) }}
        </span>
        <span v-if="countdownText" class="ab-countdown">
          <Clock :size="13" :stroke-width="2" />
          {{ countdownText }}
        </span>
      </div>
      <div class="ab-actions">
        <button class="btn btn-sm" @click="openQr(activeReservation)">
          <QrCode :size="13" /> 查看签到码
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

    <!-- 2. 自习室切换条（全真实实时余座） -->
    <section class="room-tabs">
      <button
        v-for="r in rooms"
        :key="r.id"
        class="room-tab card"
        :class="{ active: selectedRoomId === r.id }"
        @click="selectRoom(r.id)"
      >
        <div class="rt-top">
          <span class="rt-name">{{ r.roomName }}</span>
          <span class="rt-floor">{{ r.floor }}F · {{ roomTypeLabel(r.roomType) }}</span>
        </div>
        <div class="rt-nums">
          <span class="rt-free">空闲 <strong>{{ r.availableCount }}</strong> / {{ r.capacity }}</span>
          <span class="rt-rate">占用 {{ r.occupancyRate }}%</span>
        </div>
        <div class="rt-bar">
          <div class="rt-fill" :style="{ width: r.occupancyRate + '%' }"></div>
        </div>
      </button>
    </section>

    <!-- 3. 主工作台：左平面图+时间轴，右座位详情+个性化推荐 -->
    <div class="workspace-grid">
      <div class="ws-main">
        <!-- 日期、时间轴与属性筛选 -->
        <section class="card filter-card">
          <div class="filter-row">
            <div class="date-pills">
              <button
                v-for="d in dateOptions"
                :key="d.value"
                class="pill-btn"
                :class="{ active: queryDate === d.value }"
                @click="changeDate(d.value)"
              >
                {{ d.label }}
              </button>
            </div>
            <div class="preset-pills">
              <button
                v-for="p in slotPresets"
                :key="p.label"
                class="pill-btn"
                :class="{ active: startTime === p.start && endTime === p.end }"
                @click="applyPreset(p.start, p.end)"
              >
                {{ p.label }}
              </button>
            </div>
          </div>

          <!-- 可视化时间轴选段器 -->
          <div class="timeline-selector">
            <div class="tl-head">
              <span class="tl-title">
                时段拖选：<strong>{{ startTime }} – {{ endTime }}</strong>
                <span class="helper-text" style="margin-left: 8px;">点击两个刻度快速设定起止时间</span>
              </span>
              <div class="attr-filters">
                <label class="chk-label"><input type="checkbox" v-model="filterWindow" /> 靠窗</label>
                <label class="chk-label"><input type="checkbox" v-model="filterPower" /> 电源</label>
                <label class="chk-label"><input type="checkbox" v-model="filterLamp" /> 台灯</label>
              </div>
            </div>
            <div class="tl-track">
              <button
                v-for="t in timelineTicks"
                :key="t"
                type="button"
                class="tl-slot"
                :class="{
                  selected: isTickInRange(t),
                  edge: t === startTime || t === endTime,
                  busy: isTickBusyOnSelectedSeat(t)
                }"
                :title="`${t} ${isTickBusyOnSelectedSeat(t) ? '(当前选中座位此时段已占用)' : ''}`"
                @click="pickTick(t)"
              >
                <span v-if="t.endsWith(':00')" class="tl-label">{{ t.slice(0, 2) }}</span>
              </button>
            </div>
          </div>
        </section>

        <!-- 2D 交互式自习室平面座位图 -->
        <section class="card map-card">
          <div class="card-header">
            <h2 class="card-title">
              <MapPin :size="16" :stroke-width="1.8" />
              <span>{{ seatMap?.room?.roomName || '自习室平面图' }}</span>
              <span class="helper-text" v-if="seatMap?.room" style="font-weight: 400;">
                开放 {{ fmtTime(seatMap.room.openTime) }}–{{ fmtTime(seatMap.room.closeTime) }}
              </span>
            </h2>
            <div class="legend-bar">
              <span class="lg"><i class="dot dot-free"></i>空闲({{ seatMap?.availableCount ?? 0 }})</span>
              <span class="lg"><i class="dot dot-mine"></i>我的</span>
              <span class="lg"><i class="dot dot-use"></i>使用中</span>
              <span class="lg"><i class="dot dot-leave"></i>暂离</span>
              <span class="lg"><i class="dot dot-pend"></i>待签到</span>
              <span class="lg"><i class="dot dot-maint"></i>维护</span>
            </div>
          </div>
          <div class="card-body">
            <div v-if="loadingMap" class="loading-inline">正在刷新平面座位状态...</div>
            <div v-else-if="seatMap" class="floor-plan">
              <div class="window-strip">南侧采光窗边区</div>
              <div class="plan-body">
                <div
                  class="seat-grid"
                  :style="{ gridTemplateColumns: `repeat(${seatMap.room.gridCols}, minmax(94px, 1fr))` }"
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
                    <div class="st-head">
                      <span class="st-no">{{ s.seatNo }}</span>
                      <span class="st-badge">{{ seatStateShort(s.displayState) }}</span>
                    </div>
                    <div class="st-icons">
                      <span v-if="s.hasWindow" title="靠窗"><Sun :size="12" /></span>
                      <span v-if="s.hasPower" title="电源插座"><Plug :size="12" /></span>
                      <span v-if="s.hasLamp" title="护眼台灯"><LampDesk :size="12" /></span>
                    </div>
                    <div class="st-zone">{{ s.zoneLabel }}</div>
                  </button>
                </div>
              </div>
              <div class="corridor-strip">主过道与入口签到处（桌面二维码扫码入座）</div>
            </div>
            <div v-else class="empty-state">请选择一间自习室查看平面图</div>
          </div>
        </section>

        <!-- 拥挤度预测图表与热力矩阵 -->
        <CrowdForecastPanel :room-id="selectedRoomId" :date="queryDate" />
      </div>

      <!-- 右侧栏：座位详情下单 + 个性化推荐 + 公告 -->
      <aside class="ws-side">
        <!-- 选中座位详情与下单面板 -->
        <section class="card">
          <div class="card-header">
            <h3 class="card-title">
              <Armchair :size="16" :stroke-width="1.8" />
              <span>{{ selectedSeat ? `${selectedSeat.seatNo} 号座位详情` : '请选择左侧座位' }}</span>
            </h3>
            <span v-if="selectedSeat" class="badge" :class="seatBadgeClass(selectedSeat.displayState)">
              {{ seatStateLabel(selectedSeat.displayState) }}
            </span>
          </div>
          <div class="card-body">
            <template v-if="selectedSeat">
              <div class="detail-meta">
                <div><span>所属区域：</span>{{ selectedSeat.zoneLabel }}（第 {{ selectedSeat.rowIdx }} 排第 {{ selectedSeat.colIdx }} 列）</div>
                <div>
                  <span>座位配置：</span>
                  <span class="tag-list">
                    <span v-if="selectedSeat.hasWindow" class="badge badge-green">靠窗</span>
                    <span v-if="selectedSeat.hasPower" class="badge badge-green">电源插座</span>
                    <span v-if="selectedSeat.hasLamp" class="badge badge-green">护眼台灯</span>
                    <span v-if="!selectedSeat.hasWindow && !selectedSeat.hasPower && !selectedSeat.hasLamp" class="badge badge-gray">基础座</span>
                  </span>
                </div>
                <div><span>预约时段：</span><strong>{{ queryDate }} {{ startTime }} – {{ endTime }}</strong></div>
              </div>

              <div class="day-slots-box">
                <div class="ds-title">该座 {{ queryDate }} 占用时间轴</div>
                <div v-if="selectedSeat.daySlots && selectedSeat.daySlots.length" class="ds-list">
                  <div v-for="sl in selectedSeat.daySlots" :key="sl.reservationId" class="ds-item">
                    <span>{{ sl.startTime }} – {{ sl.endTime }}</span>
                    <span class="badge" :class="sl.mine ? 'badge-blue' : 'badge-gray'">
                      {{ sl.mine ? '我的预约' : statusLabel(sl.status) }}
                    </span>
                  </div>
                </div>
                <div v-else class="helper-text">当日目前全天空闲，可自由预约。</div>
              </div>

              <div class="detail-actions">
                <button
                  v-if="selectedSeat.displayState === 'AVAILABLE'"
                  class="btn btn-primary"
                  style="width: 100%;"
                  :disabled="bookingBusy"
                  @click="bookSeat(selectedSeat.id, 'MANUAL')"
                >
                  {{ bookingBusy ? '正在锁定座位...' : `确认预约 ${selectedSeat.seatNo}` }}
                </button>
                <button
                  v-else-if="selectedSeat.displayState !== 'MAINTENANCE' && selectedSeat.displayState !== 'MY_SEAT'"
                  class="btn btn-warn"
                  style="width: 100%;"
                  :disabled="bookingBusy"
                  @click="joinWaitlistForSeat(selectedSeat)"
                >
                  该时段已占用 · 加入满座候补队列
                </button>
                <div v-else-if="selectedSeat.displayState === 'MAINTENANCE'" class="helper-text">
                  该座位正在检修维护，请切换相邻空闲座位。
                </div>
                <div v-else class="helper-text">
                  此座位已为您本人预约，可在上方状态条直接签到或管理。
                </div>
              </div>
            </template>
            <div v-else class="empty-state" style="padding: 22px 10px;">
              点击平面图上的任意座位，即可查看当日占用时间轴并一键预约。
            </div>
          </div>
        </section>

        <!-- 个性化可解释座位推荐 -->
        <section class="card">
          <div class="card-header">
            <h3 class="card-title">
              <Compass :size="16" :stroke-width="1.8" />
              <span>为你推荐的空闲座位</span>
            </h3>
            <button class="btn btn-sm" @click="loadRecommendations">刷新</button>
          </div>
          <div class="card-body">
            <div v-if="recProfile" class="profile-summary">
              历史画像：近 60 天共 {{ recProfile.historyCount }} 次记录 ·
              靠窗偏好 {{ recProfile.windowPreferenceRate }}% ·
              电源偏好 {{ recProfile.powerPreferenceRate }}%
            </div>
            <div v-if="loadingRec" class="loading-inline">正在匹配偏好座位...</div>
            <div v-else-if="recommendations.length" class="rec-list">
              <div v-for="item in recommendations" :key="item.seatId" class="rec-item">
                <div class="rec-top">
                  <div>
                    <strong>{{ item.roomCode }}室 · {{ item.seatNo }}</strong>
                    <span class="rec-floor">{{ item.floor }}F {{ item.zoneLabel }}</span>
                  </div>
                  <span class="match-score">匹配 {{ item.matchScore }}分</span>
                </div>
                <p class="rec-reason">{{ item.reasonText }}</p>
                <div class="rec-foot">
                  <div class="rec-tags">
                    <span v-if="item.hasWindow" class="badge badge-gray">靠窗</span>
                    <span v-if="item.hasPower" class="badge badge-gray">电源</span>
                    <span v-if="item.hasLamp" class="badge badge-gray">台灯</span>
                  </div>
                  <button
                    class="btn btn-primary btn-sm"
                    :disabled="bookingBusy"
                    @click="bookSeat(item.seatId, 'RECOMMEND')"
                  >
                    一键预约
                  </button>
                </div>
              </div>
            </div>
            <div v-else class="empty-state" style="padding: 18px 8px;">
              当前时段暂无符合条件的空闲座位，可调整时段或使用候补队列。
            </div>
          </div>
        </section>

        <!-- 馆内公告 -->
        <section class="card">
          <div class="card-header">
            <h3 class="card-title">
              <Bell :size="16" :stroke-width="1.8" />
              <span>自习室公告</span>
            </h3>
          </div>
          <div class="card-body">
            <div v-if="notices.length" class="notice-list">
              <div v-for="n in notices" :key="n.id" class="notice-item">
                <div class="ni-head">
                  <span v-if="n.pinned" class="badge badge-green">置顶</span>
                  <strong class="ni-title">{{ n.title }}</strong>
                </div>
                <p class="ni-content">{{ n.content }}</p>
              </div>
            </div>
            <div v-else class="empty-state" style="padding: 16px;">暂无公告</div>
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
import {
  MapPin, Sun, Plug, LampDesk, Armchair, Compass, Bell, Clock, QrCode
} from 'lucide-vue-next'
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
  { label: '后天', value: formatDateOffset(2) },
  { label: '大后天', value: formatDateOffset(3) }
]

const slotPresets = [
  { label: '上午 08:30-12:00', start: '08:30', end: '12:00' },
  { label: '下午 14:00-18:00', start: '14:00', end: '18:00' },
  { label: '晚间 18:30-21:30', start: '18:30', end: '21:30' }
]

const timelineTicks = []
for (let h = 7; h <= 22; h++) {
  if (h > 7) timelineTicks.push(`${String(h).padStart(2, '0')}:00`)
  timelineTicks.push(`${String(h).padStart(2, '0')}:30`)
}

// 默认选一个尚未过去的合理时段
function defaultRange() {
  const now = new Date()
  const h = now.getHours()
  if (h < 11) return ['08:30', '12:00']
  if (h < 17) return ['14:00', '18:00']
  if (h < 21) return ['18:30', '21:30']
  return ['14:00', '18:00']
}
const [defStart, defEnd] = defaultRange()

const queryDate = ref(new Date().getHours() >= 21 ? formatDateOffset(1) : formatDateOffset(0))
const startTime = ref(defStart)
const endTime = ref(defEnd)
let pickingStart = true

const filterWindow = ref(false)
const filterPower = ref(false)
const filterLamp = ref(false)

const rooms = ref([])
const selectedRoomId = ref(null)
const seatMap = ref(null)
const loadingMap = ref(false)
const selectedSeat = ref(null)

const recommendations = ref([])
const recProfile = ref(null)
const loadingRec = ref(false)

const notices = ref([])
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
    prefix = '距签到截止 '
  } else if (r.status === 'TEMP_LEAVE' && r.leaveDeadline) {
    targetStr = r.leaveDeadline
    prefix = '距暂离超时 '
  }
  if (!targetStr) return ''
  const diffSec = Math.floor((new Date(targetStr.replace(' ', 'T')).getTime() - nowTick.value) / 1000)
  if (diffSec <= 0) return prefix + '已到期，系统巡检中'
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

function fmtTime(t) {
  return t ? String(t).slice(0, 5) : ''
}

function roomTypeLabel(t) {
  const m = { QUIET: '静音区', GENERAL: '综合区', DISCUSSION: '讨论区', POWER: '电源区' }
  return m[t] || t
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

function statusBadgeClass(s) {
  if (s === 'IN_USE') return 'badge-green'
  if (s === 'PENDING_CHECKIN') return 'badge-pending'
  if (s === 'TEMP_LEAVE') return 'badge-warn'
  return 'badge-gray'
}

function seatStateShort(s) {
  const m = {
    AVAILABLE: '空',
    MY_SEAT: '我的',
    IN_USE: '在座',
    TEMP_LEAVE: '暂离',
    PENDING_CHECKIN: '待签',
    MAINTENANCE: '维护'
  }
  return m[s] || s
}

function seatStateLabel(s) {
  const m = {
    AVAILABLE: '当前时段空闲',
    MY_SEAT: '本人已预约',
    IN_USE: '使用中',
    TEMP_LEAVE: '暂离中',
    PENDING_CHECKIN: '待签到',
    MAINTENANCE: '维修封座'
  }
  return m[s] || s
}

function seatBadgeClass(s) {
  if (s === 'AVAILABLE') return 'badge-green'
  if (s === 'MY_SEAT') return 'badge-blue'
  if (s === 'TEMP_LEAVE') return 'badge-warn'
  if (s === 'PENDING_CHECKIN') return 'badge-pending'
  return 'badge-gray'
}

function isTickInRange(t) {
  return t >= startTime.value && t < endTime.value
}

function isTickBusyOnSelectedSeat(t) {
  if (!selectedSeat.value || !selectedSeat.value.daySlots) return false
  return selectedSeat.value.daySlots.some((sl) => t >= sl.startTime && t < sl.endTime)
}

function pickTick(t) {
  if (pickingStart) {
    startTime.value = t
    if (endTime.value <= t) {
      const idx = timelineTicks.indexOf(t)
      endTime.value = timelineTicks[Math.min(timelineTicks.length - 1, idx + 4)]
    }
    pickingStart = false
  } else {
    if (t <= startTime.value) {
      startTime.value = t
    } else {
      endTime.value = t
      pickingStart = true
    }
  }
}

function applyPreset(st, et) {
  startTime.value = st
  endTime.value = et
  pickingStart = true
}

function changeDate(d) {
  queryDate.value = d
}

function selectRoom(id) {
  selectedRoomId.value = id
  selectedSeat.value = null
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
    }
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    loadingMap.value = false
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
      limit: 4
    })
    recommendations.value = res.data.recommendations || []
    recProfile.value = res.data.userProfile || null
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
  await Promise.all([loadSeatMap(), loadRecommendations(), loadMyActive()])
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
    showToast('预约成功，请在截止时间前完成扫码签到')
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
    showToast('已加入候补队列，该座释放后将第一时间分配给您')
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
    showToast('签到成功，已进入使用中状态')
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
    showToast('欢迎回来，已恢复使用中')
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
    showToast('已成功续约 1 小时')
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
    message: `确认提前结束 ${r.roomName} ${r.seatNo} 座的自习并释放座位吗？`,
    confirmText: '确认签退',
    danger: true
  })
  if (!ok) return
  actionBusy.value = true
  try {
    await api.checkOut(r.id)
    showToast('已签退释放座位，守约信用分已结算')
    await Promise.all([loadAllData(), refreshProfile()])
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    actionBusy.value = false
  }
}

async function doCancel(r) {
  const ok = await askConfirm({
    title: '确认取消本次预约',
    message: `取消后 ${r.roomName} ${r.seatNo} 座将立即释放给其他同学或候补队列。`,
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
  loadSeatMap()
})

watch([filterWindow, filterPower, filterLamp], () => {
  loadRecommendations()
})

onMounted(async () => {
  await loadAllData()
  try {
    const nRes = await api.listNotices(4)
    notices.value = nRes.data || []
  } catch {
    notices.value = []
  }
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
  padding: 12px 16px;
  margin-bottom: 14px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  border-left: 4px solid var(--brand);
}
.ab-left {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.ab-time {
  font-size: 13px;
  color: var(--text-secondary);
}
.ab-countdown {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--pending);
  background: var(--pending-soft);
  padding: 2px 8px;
  border-radius: 4px;
}
.ab-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.room-tabs {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  margin-bottom: 14px;
}
.room-tab {
  text-align: left;
  padding: 12px 14px;
  cursor: pointer;
  transition: border-color 0.15s, background 0.15s;
}
.room-tab:hover {
  border-color: var(--brand-border);
}
.room-tab.active {
  border-color: var(--brand);
  background: var(--brand-soft);
}
.rt-top {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 6px;
}
.rt-name {
  font-weight: 600;
  font-size: 14px;
  color: var(--text-primary);
}
.rt-floor {
  font-size: 11.5px;
  color: var(--text-muted);
}
.rt-nums {
  display: flex;
  justify-content: space-between;
  margin-top: 8px;
  font-size: 12.5px;
  color: var(--text-secondary);
}
.rt-free strong {
  color: var(--brand);
  font-size: 14px;
}
.rt-bar {
  margin-top: 6px;
  height: 4px;
  background: #dde4df;
  border-radius: 2px;
  overflow: hidden;
}
.rt-fill {
  height: 100%;
  background: var(--brand);
}

.workspace-grid {
  display: grid;
  grid-template-columns: 1.75fr 1fr;
  gap: 16px;
  align-items: start;
}
.ws-main, .ws-side {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.filter-card {
  padding: 14px 16px;
}
.filter-row {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 12px;
}
.date-pills, .preset-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.pill-btn {
  padding: 5px 11px;
  border-radius: 5px;
  border: 1px solid var(--border-strong);
  background: #fff;
  color: var(--text-secondary);
  font-size: 12.5px;
  cursor: pointer;
}
.pill-btn.active {
  background: var(--brand);
  border-color: var(--brand);
  color: #fff;
  font-weight: 500;
}

.timeline-selector {
  border-top: 1px solid var(--border);
  padding-top: 12px;
}
.tl-head {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.tl-title {
  font-size: 13px;
  color: var(--text-secondary);
}
.attr-filters {
  display: flex;
  gap: 12px;
}
.chk-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12.5px;
  color: var(--text-secondary);
  cursor: pointer;
}
.tl-track {
  display: grid;
  grid-template-columns: repeat(31, 1fr);
  gap: 2px;
}
.tl-slot {
  height: 26px;
  border: 1px solid var(--border);
  border-radius: 3px;
  background: #fafbf9;
  cursor: pointer;
  position: relative;
  padding: 0;
}
.tl-slot.selected {
  background: var(--brand-soft);
  border-color: var(--brand-border);
}
.tl-slot.edge {
  background: var(--brand);
  border-color: var(--brand);
  color: #fff;
}
.tl-slot.busy {
  background: #e1e4e2;
  border-color: #c5cbc7;
}
.tl-label {
  font-size: 10px;
  color: inherit;
  opacity: 0.8;
}

.legend-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  font-size: 12px;
  color: var(--text-secondary);
}
.lg {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.dot {
  width: 10px;
  height: 10px;
  border-radius: 3px;
  display: inline-block;
}
.dot-free { background: var(--brand-soft); border: 1px solid var(--brand); }
.dot-mine { background: var(--mine-soft); border: 1px solid var(--mine); }
.dot-use { background: var(--occupied-bg); border: 1px solid #95a49c; }
.dot-leave { background: var(--warn-soft); border: 1px solid var(--warn); }
.dot-pend { background: var(--pending-soft); border: 1px solid var(--pending); }
.dot-maint { background: var(--maint-bg); border: 1px dashed #9da6a1; }

.floor-plan {
  border: 1px solid var(--border);
  border-radius: 8px;
  background: #fafbf9;
  overflow: hidden;
}
.window-strip {
  background: #e7f1ec;
  color: var(--brand);
  font-size: 12px;
  font-weight: 600;
  text-align: center;
  padding: 6px;
  border-bottom: 1px solid #cde0d7;
  letter-spacing: 1px;
}
.plan-body {
  padding: 16px;
  overflow-x: auto;
}
.seat-grid {
  display: grid;
  gap: 10px;
}
.seat-tile {
  border: 1px solid var(--border-strong);
  border-radius: 7px;
  padding: 9px 10px;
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
  border-color: #c8d1cc;
}
.seat-tile.st-temp_leave {
  background: var(--warn-soft);
  border-color: #e4c082;
}
.seat-tile.st-pending_checkin {
  background: var(--pending-soft);
  border-color: #e4b59a;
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
  opacity: 0.35;
}
.st-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.st-no {
  font-weight: 700;
  font-size: 14px;
}
.st-badge {
  font-size: 11px;
  padding: 1px 5px;
  border-radius: 3px;
  background: rgba(255, 255, 255, 0.72);
}
.st-icons {
  display: flex;
  gap: 5px;
  margin-top: 6px;
  min-height: 14px;
  color: var(--brand);
}
.st-zone {
  font-size: 11px;
  color: var(--text-muted);
  margin-top: 3px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.corridor-strip {
  border-top: 1px dashed var(--border-strong);
  padding: 7px;
  text-align: center;
  font-size: 12px;
  color: var(--text-muted);
  background: #f2f4f1;
}

.detail-meta {
  display: flex;
  flex-direction: column;
  gap: 7px;
  font-size: 13px;
  color: var(--text-secondary);
}
.tag-list {
  display: inline-flex;
  gap: 5px;
  flex-wrap: wrap;
}
.day-slots-box {
  margin-top: 14px;
  padding: 10px 12px;
  border-radius: 6px;
  background: var(--bg-subtle);
}
.ds-title {
  font-size: 12.5px;
  font-weight: 600;
  margin-bottom: 6px;
}
.ds-list {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.ds-item {
  display: flex;
  justify-content: space-between;
  font-size: 12.5px;
}
.detail-actions {
  margin-top: 14px;
}

.profile-summary {
  font-size: 12px;
  color: var(--text-secondary);
  background: var(--bg-subtle);
  padding: 8px 10px;
  border-radius: 6px;
  margin-bottom: 10px;
}
.rec-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.rec-item {
  border: 1px solid var(--border);
  border-radius: 7px;
  padding: 10px 12px;
  background: #fafbf9;
}
.rec-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.rec-floor {
  font-size: 12px;
  color: var(--text-muted);
  margin-left: 6px;
}
.match-score {
  font-size: 12px;
  font-weight: 600;
  color: var(--brand);
  background: var(--brand-soft);
  padding: 2px 7px;
  border-radius: 4px;
}
.rec-reason {
  margin: 6px 0 8px;
  font-size: 12.5px;
  color: var(--text-secondary);
}
.rec-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.rec-tags {
  display: flex;
  gap: 4px;
}

.notice-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.notice-item {
  padding-bottom: 10px;
  border-bottom: 1px solid var(--border);
}
.notice-item:last-child {
  border-bottom: none;
  padding-bottom: 0;
}
.ni-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.ni-title {
  font-size: 13.5px;
}
.ni-content {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: var(--text-secondary);
}

@media (max-width: 1080px) {
  .room-tabs {
    grid-template-columns: repeat(2, 1fr);
  }
  .workspace-grid {
    grid-template-columns: 1fr;
  }
}
@media (max-width: 600px) {
  .room-tabs {
    grid-template-columns: 1fr;
  }
}
</style>
