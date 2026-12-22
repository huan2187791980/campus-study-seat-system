import { OPEN, CLOSE, MIN_DURATION, toMinutes } from './reservationTime.js'

const active = ['PENDING_CHECKIN', 'IN_USE', 'TEMP_LEAVE']
export const clockText = t => String(Math.floor(t / 60)).padStart(2, '0') + ':' + String(t % 60).padStart(2, '0')
export const spanText = s => `${clockText(s.from)}–${clockText(s.to)}`
export const kindText = { free: '空闲', busy: '已预约', mine: '本人预约', conflict: '本人另有预约', past: '已过', short: '不足30分钟', closed: '未开放', repair: '检修中' }

export function seatDay({ seat, room, date, today, clock, bookings = [], rules = {}, credit = 100, start, end, ready = true }) {
  const minutes = t => toMinutes(String(t || '').slice(0,5))
  const opens = Math.max(OPEN, minutes(room?.openTime || '08:00'))
  const closes = Math.min(CLOSE, minutes(room?.closeTime || '21:00'))
  const earliest = date < today ? CLOSE : date === today ? Math.max(OPEN, Math.ceil(minutes(clock) / 5) * 5) : OPEN
  const mine = bookings.filter(r => r.reserveDate === date && (active.includes(r.status) || r.status === 'COMPLETED'))
  const used = mine.reduce((sum, r) => sum + Math.max(0,minutes(r.endTime) - minutes(r.startTime)), 0)
  const low = Number(credit) < Number(rules.low_credit_threshold ?? 75)
  const single = Number(rules.low_credit_max_hours ?? 2) * 60
  const daily = low ? single * 2 : Number(rules.max_daily_hours ?? 8) * 60
  const limit = Math.max(0, Math.min(daily - used, low ? single : daily))
  const advance = low ? 1 : Number(rules.max_advance_days ?? 3)
  const distance = (Date.parse(date) - Date.parse(today)) / 86400000
  const repair = seat.displayState === 'MAINTENANCE' || (seat.deviceStatus && seat.deviceStatus !== 'AVAILABLE')
  const closed = room?.status === 'CLOSED' || Number(room?.status) === 0 || !(opens < closes)
  const busy = []
  function reserve(r,kind) {
    const from = minutes(r.startTime), to = minutes(r.endTime)
    if (from < to && from < CLOSE && to > OPEN) busy.push({ from, to, kind })
  }
  for (const s of seat.daySlots || []) if (!s.status || active.includes(s.status) || s.status==='WAITLIST_HOLD') reserve(s, s.mine ? 'mine' : 'busy')
  for (const r of mine) if (active.includes(r.status)) reserve(r, Number(r.seatId) === Number(seat.id) ? 'mine' : 'conflict')
  const cuts = [...new Set([OPEN,CLOSE,opens,closes,earliest,...busy.flatMap(b => [b.from,b.to])])].filter(t => t >= OPEN && t <= CLOSE).sort((a,b) => a-b)
  const segments = []
  for (let i = 1; i < cuts.length; i++) {
    const from = cuts[i-1], to = cuts[i]
    const taken = busy.filter(b => b.from < to && b.to > from)
    const kind = repair ? 'repair' : closed || from < opens || from >= closes ? 'closed' : from < earliest ? 'past' : taken.find(b => b.kind === 'mine')?.kind || taken.find(b => b.kind === 'busy')?.kind || taken[0]?.kind || 'free'
    const last = segments[segments.length - 1]
    if (last?.kind === kind) last.to = to
    else segments.push({from,to,kind})
  }
  for (const s of segments) if (s.kind === 'free' && s.to - s.from < MIN_DURATION) s.kind = 'short'
  const free = segments.filter(s => s.kind === 'free')
  let note = ''
  if (repair) note = '座位检修中，请选择其他座位'
  else if (closed) note = '自习室暂未开放'
  else if (date < today) note = '此日期已过，请重新选择日期'
  else if (earliest > closes - MIN_DURATION) note = '今天剩余开放时间不足 30 分钟，请换一天'
  else if (!ready) note = '个人预约信息暂未同步，稍后可选时段'
  else if (distance > advance) note = `当前最多可提前 ${advance} 天预约`
  else if (limit < MIN_DURATION) note = '当日剩余预约额度不足 30 分钟'
  else if (!free.length) note = '没有连续 30 分钟的可选空档'
  const from = minutes(start), to = minutes(end)
  const duration = Math.min(Math.max(MIN_DURATION, to - from), limit)
  const selected = { from, to }
  const valid = !note && to - from >= MIN_DURATION && to - from <= limit && free.some(s => from >= s.from && to <= s.to)
  return { segments, free, note, limit, duration, selected, valid }
}

export function suggestedRange(day, gap, minute = day.selected.from) {
  if (day.note || gap?.kind !== 'free' || !day.free.includes(gap)) return null
  const length = Math.min(day.duration, gap.to - gap.from)
  if (!Number.isFinite(length) || length < MIN_DURATION) return null
  const from = Math.max(gap.from, Math.min(gap.to - length, minute))
  return { from, to: from + length }
}
