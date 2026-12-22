import { computed, reactive } from 'vue'
import { api, getStreamEventsUrl } from '../api/http'
import { isLoggedIn } from './auth'

export const realtimeState = reactive({
  sseConnected: false,
  lastSignalMs: 0,
  dbConnected: false,
  activeSseClients: 0,
  lanIp: '127.0.0.1',
  serverOffsetMs: 0,
  nowMs: Date.now(),
  snapshot: { hourlyCompare: [], roomWaterLevels: [] },
  liveFeed: [],
  lastEvent: null,
  inUseCount: 0,
  tempLeaveCount: 0,
  pendingCheckinCount: 0,
  pendingIncidentsCount: 0,
  lastMutationAt: ''
})

let tickTimer = null
let pulseTimer = null
let reconnectTimer = null
let eventSource = null
let initialized = false

function pad2(n) {
  return String(n).padStart(2, '0')
}

export const liveServerDateObj = computed(() => new Date(realtimeState.nowMs + realtimeState.serverOffsetMs))

export const liveClock = computed(() => {
  const d = liveServerDateObj.value
  return `${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`
})

export const liveDate = computed(() => {
  const d = liveServerDateObj.value
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`
})

export const liveDateTime = computed(() => `${liveDate.value} ${liveClock.value}`)

export const liveHour = computed(() => liveServerDateObj.value.getHours())

export function syncServerEpoch(epochMs, clockStr) {
  const now = Date.now()
  if (typeof epochMs === 'number' && Number.isFinite(epochMs) && epochMs > 1000000000000) {
    realtimeState.serverOffsetMs = epochMs - now
    return
  }
  if (clockStr && /^\d{2}:\d{2}:\d{2}$/.test(clockStr)) {
    const [hh, mm, ss] = clockStr.split(':').map(Number)
    const d = new Date(now)
    d.setHours(hh, mm, ss, 0)
    let diff = d.getTime() - now
    if (diff > 43200000) diff -= 86400000
    if (diff < -43200000) diff += 86400000
    realtimeState.serverOffsetMs = diff
  }
}

function applySnapshot(snap) {
  if (!snap) return
  realtimeState.dbConnected = true
  realtimeState.snapshot = snap
  if (typeof snap.activeSseClients === 'number') {
    realtimeState.activeSseClients = snap.activeSseClients
  }
  realtimeState.inUseCount = snap.inUseCount ?? realtimeState.inUseCount
  realtimeState.tempLeaveCount = snap.tempLeaveCount ?? realtimeState.tempLeaveCount
  realtimeState.pendingCheckinCount = snap.pendingCheckinCount ?? realtimeState.pendingCheckinCount
  realtimeState.pendingIncidentsCount = snap.pendingIncidentsCount ?? realtimeState.pendingIncidentsCount
  syncServerEpoch(snap.serverEpochMs, snap.serverClock)
  window.__CAMPUS_SNAPSHOT__ = snap
  window.dispatchEvent(new CustomEvent('campus-sse-snapshot', { detail: snap }))
}

export async function fetchPulse() {
  try {
    const res = await api.systemPulse()
    const d = res.data || {}
    const prevMut = realtimeState.lastMutationAt
    realtimeState.dbConnected = Boolean(d.dbConnected)
    realtimeState.lanIp = d.lanIp || '127.0.0.1'
    realtimeState.inUseCount = d.inUseCount || 0
    realtimeState.tempLeaveCount = d.tempLeaveCount || 0
    realtimeState.pendingCheckinCount = d.pendingCheckinCount || 0
    realtimeState.pendingIncidentsCount = d.pendingIncidentsCount || 0
    realtimeState.lastMutationAt = d.lastMutationAt || ''
    syncServerEpoch(d.serverEpochMs, d.serverClock)
    window.__CAMPUS_PULSE__ = { ...d }
    if (prevMut && realtimeState.lastMutationAt && prevMut !== realtimeState.lastMutationAt) {
      window.dispatchEvent(new CustomEvent('campus-seat-mutated', { detail: d }))
    }
  } catch {
    realtimeState.dbConnected = false
  }
}

export async function fetchSnapshot(roomId) {
  try {
    const res = await api.streamSnapshot(roomId)
    if (res.data?.snapshot) applySnapshot(res.data.snapshot)
    if (Array.isArray(res.data?.recentFeed)) {
      realtimeState.liveFeed = res.data.recentFeed
      window.__CAMPUS_LIVE_FEED__ = res.data.recentFeed
      window.dispatchEvent(new CustomEvent('campus-sse-feed', { detail: res.data.recentFeed }))
    }
  } catch {
    // ignore
  }
}

export function disconnectSse() {
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
  if (eventSource) {
    eventSource.close()
    eventSource = null
  }
  realtimeState.sseConnected = false
  realtimeState.lastSignalMs = 0
}

export function connectSse() {
  disconnectSse()
  if (!isLoggedIn()) return
  try {
    const es = new EventSource(getStreamEventsUrl())
    eventSource = es

    es.onopen = () => {
      realtimeState.sseConnected = true
    }

    for (const type of ['init', 'heartbeat', 'seat-event']) {
      es.addEventListener(type, () => { realtimeState.lastSignalMs = Date.now() })
    }
    es.addEventListener('init', (ev) => {
      realtimeState.sseConnected = true
      const data = JSON.parse(ev.data || '{}')
      syncServerEpoch(data.serverEpochMs, data.clock)
      if (data.snapshot) applySnapshot(data.snapshot)
      if (Array.isArray(data.recentFeed)) {
        realtimeState.liveFeed = data.recentFeed
        window.__CAMPUS_LIVE_FEED__ = data.recentFeed
        window.dispatchEvent(new CustomEvent('campus-sse-feed', { detail: data.recentFeed }))
      }
    })

    es.addEventListener('seat-event', (ev) => {
      realtimeState.sseConnected = true
      const data = JSON.parse(ev.data || '{}')
      syncServerEpoch(data.serverEpochMs, data.clock)
      if (data.snapshot) applySnapshot(data.snapshot)
      if (data.feedItem) {
        realtimeState.liveFeed = [data.feedItem, ...realtimeState.liveFeed.filter((x) => x.seq !== data.feedItem.seq)].slice(0, 45)
        window.__CAMPUS_LIVE_FEED__ = realtimeState.liveFeed
      }
      realtimeState.lastEvent = {
        seq: data.seq || Date.now(),
        type: data.type,
        summary: data.summary,
        clock: data.clock,
        roomId: data.roomId
      }
      window.dispatchEvent(new CustomEvent('campus-sse-event', { detail: data }))
      window.dispatchEvent(new CustomEvent('campus-seat-mutated', { detail: data }))
    })

    es.addEventListener('notification', (ev) => {
      const n = JSON.parse(ev.data || '{}')
      window.dispatchEvent(new CustomEvent('campus-sse-notification', { detail: n }))
    })

    es.addEventListener('heartbeat', (ev) => {
      realtimeState.sseConnected = true
      const hb = JSON.parse(ev.data || '{}')
      syncServerEpoch(hb.serverEpochMs, hb.clock)
      if (typeof hb.connections === 'number') {
        realtimeState.activeSseClients = hb.connections
      }
    })

    es.onerror = () => {
      realtimeState.sseConnected = false
      es.close()
      if (eventSource === es) eventSource = null
      if (!reconnectTimer && isLoggedIn()) {
        reconnectTimer = setTimeout(() => {
          reconnectTimer = null
          connectSse()
        }, 2500)
      }
    }
  } catch {
    realtimeState.sseConnected = false
  }
}

export function initRealtime() {
  if (!tickTimer) {
    tickTimer = setInterval(() => {
      realtimeState.nowMs = Date.now()
    }, 1000)
  }
  if (!initialized) {
    initialized = true
    fetchPulse()
    pulseTimer = setInterval(fetchPulse, 15000)
  }
  if (isLoggedIn() && !eventSource) {
    connectSse()
  }
}
