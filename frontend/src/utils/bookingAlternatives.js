import { seatDay, spanText } from './seatDay.js'
import { MIN_DURATION, toMinutes } from './reservationTime.js'

const active = new Set(['PENDING_CHECKIN','IN_USE','TEMP_LEAVE'])
const features = ['hasWindow','hasPower','hasLamp']
const minutes = t => toMinutes(String(t).slice(0,5))
const overlap = (a,b) => a.from < b.to && b.from < a.to
export function recoverableBookingError(error) {
  return Number(error?.code) === 409 || /已被抢先预约|已有其他有效预约|重复占位|并发竞争|维护封座|闭馆维护|超出自习室开放时间|预约时长限制|超过现场签到窗口|所选时段已过期|单次预约最长/.test(error?.message || '')
}
function preferenceCost(target,seat) {
  const lost = features.filter(k=>target[k] && !seat[k]).length
  const otherZone = target.zoneLabel && target.zoneLabel !== seat.zoneLabel ? 1 : 0
  const distance = Math.abs(Number(seat.rowIdx)-Number(target.rowIdx))+Math.abs(Number(seat.colIdx)-Number(target.colIdx))
  return [lost,otherZone,Number.isFinite(distance) ? distance : 0,Number(seat.heatCount || 0),Number(seat.id)]
}
function order(a,b) {
  for (let i=0;i<a.cost.length;i++) if (a.cost[i]!==b.cost[i]) return a.cost[i]-b.cost[i]
  return 0
}
function nearest(day,desired) {
  if (day.note) return []
  return day.free.map(g=>{
    const length=Math.min(desired,day.limit,g.to-g.from)
    const from=Math.max(g.from,Math.min(day.selected.from,g.to-length))
    return {from,to:from+length,loss:desired-length,delta:from-day.selected.from}
  }).filter(r=>r.to-r.from>=MIN_DURATION && (r.from!==day.selected.from || r.to!==day.selected.to))
}

export function bookingAlternatives(options, seats, id, filters={}) {
  const seat=seats.find(s=>s.id===id)
  if (!seat || !options.ready || !options.room) return null
  const day=seatDay({...options,seat})
  if (day.valid && seat.displayState==='AVAILABLE') return null
  const {from,to}=day.selected, length=to-from
  if (!Number.isFinite(length) || length<MIN_DURATION) return null
  const mine=(options.bookings||[]).find(b=>b.reserveDate===options.date && active.has(b.status) && overlap(day.selected,{from:minutes(b.startTime),to:minutes(b.endTime)}))
  const mineSlot=seats.some(s=>s.daySlots?.some(b=>b.mine && (!b.status || active.has(b.status)) && overlap(day.selected,{from:minutes(b.startTime),to:minutes(b.endTime)})))
  const personal=!!mine || mineSlot || seat.displayState==='MY_SEAT'
  const repair=seat.displayState==='MAINTENANCE' || (seat.deviceStatus && seat.deviceStatus!=='AVAILABLE')
  const unavailable=day.segments.find(s=>overlap(s,day.selected) && ['past','closed','busy','short'].includes(s.kind))
  let reason='当前座位与所选时段冲突'
  if (personal) reason=mine ? '你已预约 '+[mine.roomCode && mine.roomCode+' 室',mine.seatNo,String(mine.startTime).slice(0,5)+'–'+String(mine.endTime).slice(0,5)].filter(Boolean).join(' · ') : '你在这个时段已有预约'
  else if (seat.displayState==='WAITLIST_HOLD') reason=seat.seatNo+' 座正在等待候补确认'
  else if (repair) reason=seat.seatNo+' 座正在检修'
  else if (day.note) reason=day.note
  else if (length>day.limit) reason='本次最多可约 '+day.limit+' 分钟'
  else if (unavailable?.kind==='past') reason='所选开始时间已过'
  else if (unavailable?.kind==='closed') reason='所选时段超出本室开放时间'
  else if (unavailable?.kind==='busy') reason=seat.seatNo+' 座 '+spanText(unavailable)+' 已被预约'
  if (personal && seat.displayState==='MY_SEAT' && mine && Number(mine.seatId)===Number(id) && minutes(mine.startTime)<=from && minutes(mine.endTime)>=to) {
    return {reason,personal,confirmed:true,choices:[],canWait:false}
  }
  const fits=s=>features.every(k=>!filters[k] || s[k])
  const same=[], shifts=[], mixed=[]
  for (const candidate of seats) {
    const original=candidate.id===id
    if ((!original && !fits(candidate)) || candidate.displayState==='MAINTENANCE' || (candidate.deviceStatus && candidate.deviceStatus!=='AVAILABLE')) continue
    const d=original ? day : seatDay({...options,seat:candidate})
    if (d.note) continue
    const rank=preferenceCost(seat,candidate)
    if (!original && !personal && d.valid && candidate.displayState==='AVAILABLE') {
      same.push({kind:'seat',seat:candidate,from,to,loss:0,delta:0,cost:rank})
      continue
    }
    for (const range of nearest(d,length)) {
      const choice={...range,seat:candidate,kind:original ? 'time' : 'both',cost:[range.loss,Math.abs(range.delta),range.delta<0 ? 1 : 0,...rank]}
      if (original) shifts.push(choice)
      else mixed.push(choice)
    }
  }
  same.sort(order);shifts.sort(order);mixed.sort(order)
  const choices=[...same.slice(0,2),...shifts.slice(0,2)]
  if (!same.length && (!shifts.length || shifts[0].loss>0)) {
    const ranges=new Set(shifts.map(r=>spanText(r)))
    for (const c of mixed) {
      if (choices.length>=3 || (shifts.length && c.loss>=shifts[0].loss)) break
      if (!ranges.has(spanText(c))) { choices.push(c); ranges.add(spanText(c)) }
    }
  }
  return {reason,personal,choices,filtered:features.some(k=>filters[k]),canWait:!personal && !repair && !day.note?.includes('额度') && length<=day.limit && seat.daySlots?.some(b=>!b.mine && (active.has(b.status) || b.status==='WAITLIST_HOLD') && overlap(day.selected,{from:minutes(b.startTime),to:minutes(b.endTime)})) && seatDay({...options,seat:{...seat,daySlots:[]}}).valid}
}
