const sum = a => a.reduce((n,x) => n+x,0)
export const percent = rate => rate == null ? '—' : rate > 0 && rate < .001 ? '<0.1%' : (rate*100).toFixed(1)+'%'
export const timeRange = h => [h,h+1].map(t=>String(t).padStart(2,'0')+':00').join('–')
export const hoursText = sec => sec === 0 ? '0 分钟' : sec < 60 ? '不足 1 分钟' : [Math.floor(sec/3600) ? Math.floor(sec/3600)+' 小时' : '',Math.floor(sec/60)%60 ? Math.floor(sec/60)%60+' 分钟' : ''].filter(Boolean).join(' ')
export function diagnose(data) {
  const days = data.days
  const minimum = Math.ceil(days/2)
  const rooms = data.rooms.filter(r=>r.seats.length && sum(r.open)>0).map(r=>{
    const capacity = sum(r.open)*days
    const used = sum(r.used)
    const reliable = r.activeDays >= minimum
    const seats = r.seats.map(s=>({...s,rate:s.seconds/capacity})).sort((a,b)=>a.seconds-b.seconds || a.no.localeCompare(b.no))
    const slots = r.open.map((open,h)=>({h,open,used:r.used[h],rate:open ? r.used[h]/(open*days*seats.length) : null}))
    const peak = slots.filter(s=>s.used>0).sort((a,b)=>b.rate-a.rate || a.h-b.h)[0] || null
    return {...r,seats,slots,reliable,peak,used,capacity:capacity*seats.length,rate:used/(capacity*seats.length),idle:reliable ? seats.filter(s=>!s.seconds) : [],low:reliable ? seats.filter(s=>s.seconds>0 && s.rate<.05) : []}
  })
  const hours = Array.from({length:24},(_,i)=>i).filter(h=>rooms.some(r=>r.open[h]))
  const capacity = sum(rooms.map(r=>r.capacity)), used = sum(rooms.map(r=>r.used))
  const busiest = rooms.filter(r=>r.peak && r.reliable).sort((a,b)=>b.peak.rate-a.peak.rate)[0]
  return {rooms,hours,days,minimum,rate:capacity ? used/capacity : null,used,busiest,idle:sum(rooms.map(r=>r.idle.length)),low:sum(rooms.map(r=>r.low.length)),sparse:rooms.filter(r=>!r.reliable).length}
}
export function dispatchAdvice(rooms,room,h) {
  if (!room.reliable) return '有签到的日期不足一半，先核对开放记录和签到设备，暂不判断座位是否闲置。'
  const slot = room.slots[h]
  if (!slot || slot.rate == null) return '该时段未开放。'
  if (room.peak?.h===h && slot.rate < .8) {
    const quiet=room.slots.filter(s=>s.open && s.h!==h).sort((a,b)=>a.rate-b.rate || a.h-b.h)[0]
    return '这是本室使用最多的时段，尚未达到拥堵线。' + (quiet && quiet.rate<slot.rate ? '巡检可优先选 '+timeRange(quiet.h)+'，平均利用率 '+percent(quiet.rate)+'。' : '')
  }
  if (slot.rate < .8) return slot.rate < .3 ? '这个时段使用较少，可优先安排设备巡检。' : '这个时段的平均利用率低于 80%，建议维持现有安排。'
  const alternative = rooms.filter(r=>r.id!==room.id && r.reliable && r.open[h]===3600 && slot.rate-r.slots[h].rate>=.15 && r.slots[h].rate<.8).sort((a,b)=>a.slots[h].rate-b.slots[h].rate)[0]
  return alternative ? '建议引导读者先查看 '+alternative.code+' 室，同一时段平均利用率为 '+percent(alternative.slots[h].rate)+'。分流前请核实实时空位。' : '同一时段没有明显更空闲的可比房间，建议提前提示错峰，并加强现场巡检。'
}
