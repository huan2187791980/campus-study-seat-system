import { computed, onMounted, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { api } from '../api/http'
import { liveClock, liveDate, realtimeState } from '../stores/realtime'

export function summarize(rooms) {
  const totals = { capacity: 0, availableCount: 0, maintenanceCount: 0, occupiedCount: 0, inUseCount: 0, tempLeaveCount: 0, pendingCount: 0 }
  for (const room of rooms) for (const key of Object.keys(totals)) totals[key] += Number(room[key] || 0)
  const usable = totals.capacity - totals.maintenanceCount
  totals.rate = usable > 0 ? Math.round(totals.occupiedCount * 1000 / usable) / 10 : null
  return totals
}

export function roomName(room) {
  return String(room.roomName || '').replace(/^\d+\s*/, '').replace(/自习室$/, '')
}

const actions = {
  SEAT_STATUS_CHANGED: '座位状态更新', SEAT_FACILITY_UPDATED: '设施更新',
  RESERVATION_CREATED: '预约成功', CHECKED_IN: '扫码入座', TEMP_LEAVE: '暂离保留',
  RETURNED_FROM_LEAVE: '返回座位', EXTENDED: '延长预约', CHECKED_OUT: '签退离座',
  CANCELLED: '取消预约', ADMIN_FORCE_RELEASE: '座位释放', INCIDENT_REPORTED: '收到清台申请',
  INCIDENT_RESOLVED: '清台完成', TEAM_CREATED: '组队预约', TEAM_JOINED: '加入组队', LIFECYCLE_SWEEP: '完成超时巡检'
}

// 公共屏只显示已知的活动类型与馆内位置，不转发原始事件摘要。
export function publicEvents(feed, rooms) {
  return feed.filter(e => Object.hasOwn(actions, e.type)).map(e => {
    const text = String(e.summary || '')
    const token = text.match(/(?:^|[^0-9])([0-9]{3})(?:\s*室\s*|\s*-\s*)([A-Z][0-9]{2})(?![0-9])/)
    const room = rooms.find(r => String(r.roomId) === String(e.roomId)) || rooms.find(r => String(r.roomCode) === token?.[1])
    const code = String(room?.roomCode || '')
    const bare = text.match(/(?:封座检修|恢复开放|更新了)\s+([A-Z][0-9]{2})(?![0-9])/)
    const seat = token?.[1] === code ? token[2] : String(e.seatNo || bare?.[1] || '')
    const where = !/^\d{3}$/.test(code) ? '全馆' : /^[A-Z]\d{2}$/.test(seat) ? `${code}-${seat}` : `${code} 室`
    return { key: e.seq || e.timestamp, when: /^\d\d:\d\d:\d\d$/.test(e.clock) ? e.clock : '', action: actions[e.type], where }
  })
}

export function seatState(seat, clock) {
  if (seat.deviceStatus !== 'AVAILABLE') return 'maint'
  const slot = (seat.daySlots || []).find(s => s.endTime > clock && (s.startTime <= clock || s.status === 'IN_USE' || s.status === 'TEMP_LEAVE'))
  if (!slot) return 'free'
  return { IN_USE: 'used', TEMP_LEAVE: 'away', PENDING_CHECKIN: 'waiting' }[slot.status] || 'unknown'
}

export function deskIndex(room, seat) {
  const row = Number(seat.rowIdx) - 1
  const col = Number(seat.colIdx) - 1
  if (String(room.roomCode) === '201') {
    // 研讨室按桌分组绘制，每桌的四个位置按行排列。
    return 8 * Math.floor(row / 2) + 4 * Math.floor(col / 2) + 2 * (row % 2) + col % 2
  }
  return row * (Number(room.gridCols) || (String(room.roomCode) === '401' ? 4 : 5)) + col
}

export function useHallPlan() {
  const snap = computed(() => realtimeState.snapshot || {})
  const rooms = computed(() => snap.value.roomWaterLevels || [])
  const totals = computed(() => summarize(rooms.value))
  const events = computed(() => publicEvents(realtimeState.liveFeed || [], rooms.value))
  const maps = shallowRef({})
  const signalAge = computed(() => realtimeState.lastSignalMs ? Math.max(0, Math.floor((realtimeState.nowMs - realtimeState.lastSignalMs) / 1000)) : null)
  const streaming = computed(() => realtimeState.sseConnected && signalAge.value != null && signalAge.value < 35)
  const busy = ref(false)
  const fault = ref('')
  const updated = ref('')
  const minute = computed(() => liveClock.value.slice(0, 5))
  const maxHeat = computed(() => Math.max(0, ...Object.values(maps.value).flat().map(s => s.heatCount)))
  const desks = computed(() => {
    const output = {}
    for (const r of rooms.value) {
      const list = []
      for (const seat of maps.value[r.roomId] || []) {
        const state = seatState(seat, minute.value)
        const heat = maxHeat.value ? seat.heatCount / maxHeat.value : 0
        list[deskIndex(r, seat)] = { no: seat.seatNo, state, heat, count: seat.heatCount }
      }
      output[r.roomCode] = list
    }
    return output
  })
  let stopped = false, queued = false, timer, poll
  async function refresh() {
    if (stopped) return
    if (busy.value) { queued = true; return }
    busy.value = true
    try {
      const day = liveDate.value
      const { data } = await api.streamSnapshot()
      if (stopped) return
      if (!data?.snapshot?.roomWaterLevels?.length) throw new Error('暂无自习室数据')
      if ((data.snapshot.serverEpochMs || 0) >= (snap.value.serverEpochMs || 0)) {
        realtimeState.snapshot = data.snapshot
        if (Array.isArray(data.recentFeed)) realtimeState.liveFeed = data.recentFeed
      }
      const entries = await Promise.all(rooms.value.map(async r => {
        const res = await api.getSeatMap(r.roomId, { date: day })
        const seats = res.data.seats.map(({ rowIdx, colIdx, seatNo, deviceStatus, daySlots, heatCount }) => ({ rowIdx, colIdx, seatNo, deviceStatus, daySlots, heatCount: Number(heatCount || 0) }))
        return [r.roomId, seats]
      }))
      if (stopped || day !== liveDate.value) return
      maps.value = Object.fromEntries(entries)
      fault.value = ''
      updated.value = liveClock.value
    } catch {
      fault.value = updated.value ? `座位图更新失败，保留 ${updated.value} 的记录` : '座位图暂时不可用，请重试'
    } finally {
      busy.value = false
      if (queued && !stopped) { queued = false; schedule() }
    }
  }
  function schedule() {
    if (timer || stopped) return
    timer = setTimeout(() => { timer = null; refresh() }, 100)
  }
  function visible() { if (!document.hidden) schedule() }
  watch(() => realtimeState.lastEvent, schedule)
  watch(streaming, schedule)
  watch(() => realtimeState.sseConnected, online => { if (online) schedule() })
  watch(liveDate, () => { maps.value = {}; updated.value = ''; schedule() })
  watch(minute, schedule)
  onMounted(() => {
    refresh()
    poll = setInterval(() => { if (!document.hidden && (!streaming.value || fault.value)) schedule() }, 15000)
    document.addEventListener('visibilitychange', visible)
  })
  onBeforeUnmount(() => {
    stopped = true
    clearInterval(poll); clearTimeout(timer)
    document.removeEventListener('visibilitychange', visible)
  })
  return { snap, rooms, totals, events, desks, maxHeat, busy, updated, fault, refresh, streaming, signalAge }
}
