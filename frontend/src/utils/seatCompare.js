export const neighborLabel = { NONE:'无座', FREE:'空闲', BUSY:'有约', MAINTENANCE:'检修' }
export const roomLabel = { GENERAL:'综合阅览', QUIET:'独立静音', DISCUSSION:'协作研讨', POWER:'电源专区' }
export function durationText(minutes) {
  if (minutes == null || !Number.isFinite(minutes) || minutes < 0) return '待核实'
  const h = Math.floor(minutes/60), m = minutes % 60
  return (h ? `${h} 小时` : '') + (m || !h ? `${m} 分钟` : '')
}
export function equipment(c) {
  return [c.hasWindow && '靠窗', c.hasPower && '电源', c.hasLamp && '台灯'].filter(Boolean).join(' · ') || '标准座位'
}
const count = (c, state) => [c.leftNeighbor, c.rightNeighbor].filter(s => s === state).length
const roomOrder = c => c.roomType === 'QUIET' ? 0 : c.roomType === 'DISCUSSION' ? 2 : 1
const roomSlack = c => c.usableInRoom > 0 ? c.freeInRoom/c.usableInRoom : 0
export function orderSeats(rows, mode) {
  const result = rows.slice()
  if (mode === 'quiet') result.sort((a,b) => roomOrder(a)-roomOrder(b) || count(a,'BUSY')-count(b,'BUSY') || count(a,'MAINTENANCE')-count(b,'MAINTENANCE') || roomSlack(b)-roomSlack(a))
  if (mode === 'long') result.sort((a,b) => (b.freeMinutes ?? -1)-(a.freeMinutes ?? -1))
  return result
}
