import test from 'node:test'
import assert from 'node:assert/strict'
import { seatDay, suggestedRange, spanText } from '../src/utils/seatDay.js'
const today = '2026-12-20', date = '2026-12-21'
const check = (slots=[],extra={}) => seatDay({seat:{id:1,daySlots:slots},room:{status:1},today,date,clock:'10:02',start:'14:00',end:'16:00',...extra})
const slot = (startTime,endTime,extra={}) => ({ startTime,endTime,status:'PENDING_CHECKIN', ...extra })

test('预约重叠和紧邻合并，过短空档不可选，撤销不占位',()=>{
  const d=check([slot('12:00','13:00'),slot('09:00','11:00'),slot('10:00','12:00'),slot('13:20','14:00'),slot('15:00','17:00',{status:'CANCELLED'})])
  assert.deepEqual(d.free.map(spanText),['08:00–09:00','14:00–21:00'])
  assert.equal(d.segments.find(s=>s.kind==='short').from,780)
  assert.equal(spanText(suggestedRange(d,d.free[0])),'08:00–09:00')
  assert.equal(spanText(suggestedRange(d,d.free[1],1250)),'19:00–21:00')
})
test('当前日期向后对齐，闭馆前恰好30分钟可约',()=>{
  assert.equal(check([],{date:today}).free[0].from,605)
  assert.equal(check([],{date:today,clock:'20:30'}).free[0].from,1230)
  assert.ok(check([],{date:today,clock:'20:31'}).note)
  assert.ok(check([],{date:today,clock:'23:59'}).note)
})
test('本人其他自习室的预约也会避让，区分本人座位',()=>{
  const d=check([slot('08:30','09:30',{mine:true})],{bookings:[slot('14:00','16:00',{reserveDate:date,seatId:6})]})
  assert.deepEqual(d.free.map(spanText),['08:00–08:30','09:30–14:00','16:00–21:00'])
  assert.deepEqual(d.segments.map(s=>s.kind),['free','mine','free','conflict','free'])
  assert.equal(d.valid,false)
})
test('检修、闭室和个人信息未同步时不可填入时间',()=>{
  for(const d of [check([],{seat:{displayState:'MAINTENANCE'}}),check([],{room:{status:0}}),check([],{ready:false})]){
    assert.ok(d.note);assert.equal(suggestedRange(d,d.free[0]),null)
  }
})
test('低信用和每日剩余额度限制预约，已完成的时长计入额度',()=>{
  const d=check([],{credit:65,end:'18:00'})
  assert.equal(spanText(suggestedRange(d,d.free[0])),'14:00–16:00')
  assert.ok(check([],{credit:65,date:'2026-12-22'}).note)
  assert.ok(check([],{bookings:[slot('08:00','15:45',{reserveDate:date,status:'COMPLETED'})]}).note)
})
test('遍历全天，所有建议都落在开放、空闲、符合时长的范围内',()=>{
  for(let i=0;i<1440;i++){
    const d=check([slot('11:00','11:45'),slot('15:15','17:20')],{date:today,clock:Math.floor(i/60)+':'+i%60})
    for(const g of d.free){const r=suggestedRange(d,g,i);assert.ok(r.from>=Math.max(i,g.from)&&r.to<=g.to&&r.to-r.from>=30&&r.to<=1260)}
  }
})
