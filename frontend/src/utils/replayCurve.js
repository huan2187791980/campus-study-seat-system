// 同一分钟的签到、离座一起结算，区间采用 [签到, 离座)。
export function replayCurve(spans, until) {
  const changes = new Map([[480, []], [until, []]])
  function add(minute, seat, delta) {
    if (minute == null || minute < 480 || minute > until) return
    if (!changes.has(minute)) changes.set(minute, [])
    changes.get(minute).push([seat, delta])
  }
  for (const s of spans) {
    const key = `${s.room}-${s.seat}`
    add(s.enter, key, 1)
    add(s.leave, key, -1)
  }
  const active = new Map(), points = []
  let peak = { at: 480, count: 0 }
  for (const at of [...changes.keys()].sort((a, b) => a - b)) {
    for (const [key, delta] of changes.get(at)) {
      const n = (active.get(key) || 0) + delta
      if (n) active.set(key, n)
      else active.delete(key)
    }
    if (active.size > peak.count) peak = { at, count: active.size }
    if (!points.length || points[points.length - 1][1] !== active.size || at === until) points.push([at, active.size])
  }
  return { points, peak }
}
