import { computed, ref, onBeforeUnmount, watch } from 'vue'
import { liveDate } from '../stores/realtime'
import { replayCurve } from './replayCurve'
import { api } from '../api/http'

export function timeLabel(value) {
  return `${String(Math.floor(value / 60)).padStart(2, '0')}:${String(value % 60).padStart(2, '0')}`
}

export function useHallReplay(liveRooms, liveDesks) {
  const replay = ref(false), playing = ref(false), loading = ref(false), note = ref('')
  const spans = ref([]), position = ref(480), until = ref(1260)
  const dates = ref([]), day = ref(''), hourly = ref([])
  const dayIndex = computed(() => dates.value.indexOf(day.value))
  const curve = computed(() => replayCurve(spans.value, until.value))
  const events = computed(() => spans.value.flatMap(s => {
    const where = `${s.room}-${s.seat}`
    const items = [{ at: s.enter, action: '签到', where }]
    if (s.leave != null) items.push({ at: s.leave, action: '离座', where })
    return items
  }).sort((a, b) => b.at - a.at || a.where.localeCompare(b.where)))
  const ticks = computed(() => [...new Set(events.value.map(e => e.at))].sort((a, b) => a - b))
  const recent = computed(() => events.value.filter(e => e.at <= position.value).slice(0, 6).map((e, i) => ({ ...e, key: `${e.at}-${e.where}-${i}`, when: timeLabel(e.at) })))
  const occupied = computed(() => new Set(spans.value.filter(s => s.enter <= position.value && (s.leave == null || position.value < s.leave)).map(s => `${s.room}-${s.seat}`)))
  const desks = computed(() => {
    if (!replay.value) return liveDesks.value
    return Object.fromEntries(Object.entries(liveDesks.value).map(([code, list]) => [code, list.map(d => ({ ...d, state: occupied.value.has(`${code}-${d.no}`) ? 'used' : 'free' }))]))
  })
  const rooms = computed(() => !replay.value ? liveRooms.value : liveRooms.value.map(r => {
    const n = (desks.value[r.roomCode] || []).filter(d => d.state === 'used').length
    return { ...r, occupiedCount: n, availableCount: r.capacity - n, inUseCount: n, maintenanceCount: 0, tempLeaveCount: 0, pendingCount: 0, occupancyRate: r.capacity ? Math.round(n * 1000 / r.capacity) / 10 : 0 }
  }))
  let timer, request = 0
  function stop() { clearInterval(timer); playing.value = false }
  function seek(minute) {
    if (!replay.value || !Number.isFinite(minute)) return
    stop()
    position.value = Math.max(480, Math.min(until.value, Math.round(minute)))
  }
  function exit() { stop(); request++; replay.value = false; loading.value = false; note.value = '' }
  function step() {
    const next = ticks.value.find(t => t > position.value)
    if (next == null) { position.value = until.value; stop(); return }
    position.value = next
    if (position.value >= until.value) stop()
  }
  function toggle() {
    if (playing.value) { stop(); return }
    if (position.value >= until.value) position.value = ticks.value[0] ?? 480
    playing.value = true
    timer = setInterval(step, 1700)
  }
  async function open(date = '') {
    if (loading.value) return
    const id = ++request, switching = replay.value
    stop()
    note.value = ''
    loading.value = true
    try {
      const { data } = await api.hallHistory(date)
      if (request !== id) return
      if (!data.spans?.length) {
        note.value = date ? '这一天没有可回放的签到记录' : '暂时没有可回放的签到记录'
        return
      }
      if ((date && data.date !== date) || !data.dates?.includes(data.date) || data.hourly?.length !== 13) throw new Error('回放数据不完整')
      dates.value = data.dates
      day.value = data.date
      hourly.value = data.hourly
      spans.value = data.spans
      until.value = data.until
      position.value = switching ? Math.min(position.value, data.until) : ticks.value[0] ?? 480
      replay.value = true
      if (!switching && position.value < data.until && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) toggle()
    } catch {
      if (id === request) note.value = '回放加载失败，请重试'
    } finally { if (request === id) loading.value = false }
  }
  watch(liveDate, (_, previous) => {
    if (replay.value && day.value === previous) open(day.value)
  })
  onBeforeUnmount(exit)
  return { dates, day, dayIndex, hourly, curve, replay, playing, loading, note, spans, position, until, recent, rooms, desks, stop, seek, step, toggle, exit, open }
}
