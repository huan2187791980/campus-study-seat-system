export const OPEN = 8 * 60
export const CLOSE = 21 * 60
export const MIN_DURATION = 30
const STEP = 15

export function toMinutes(time) {
  const [h, m] = String(time).split(':').map(Number)
  return h * 60 + m
}

function clock(minutes) {
  return String(Math.floor(minutes / 60)).padStart(2, '0') + ':' + String(minutes % 60).padStart(2, '0')
}

export const allTicks = Array.from({ length: (CLOSE - OPEN) / STEP + 1 }, (_, i) => clock(OPEN + STEP * i))

export function ensureValidEnd(form) {
  const start = toMinutes(form.startTime)
  if (toMinutes(form.endTime) < start + MIN_DURATION) {
    form.endTime = clock(Math.min(CLOSE, start + 120))
  }
}

export function immediateRange(now) {
  const minutes = now.getHours() * 60 + now.getMinutes()
  if (minutes > CLOSE - MIN_DURATION) return { offset: 1, start: '08:30', end: '11:30' }
  const start = Math.max(OPEN, Math.ceil(minutes / 5) * 5)
  return { offset: 0, start: clock(start), end: clock(Math.min(CLOSE, start + 120)) }
}

export function boundedRange(start, end) {
  const first = Math.max(OPEN, Math.min(CLOSE - MIN_DURATION, toMinutes(start)))
  const last = Math.max(first + MIN_DURATION, Math.min(CLOSE, toMinutes(end)))
  if (!Number.isFinite(first) || !Number.isFinite(last)) return { start: '08:30', end: '11:30' }
  return { start: clock(first), end: clock(last) }
}

export function closingPhase(now) {
  const remaining = CLOSE - (now.getHours() * 60 + now.getMinutes())
  if (remaining <= 0 || remaining > 30) return 0
  return remaining <= 10 ? 10 : 30
}
