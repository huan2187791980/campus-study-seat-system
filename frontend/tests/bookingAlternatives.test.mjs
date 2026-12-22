import { test } from 'node:test'
import assert from 'node:assert/strict'
import {bookingAlternatives as solve, recoverableBookingError} from '../src/utils/bookingAlternatives.js'
import {seatDay,clockText} from '../src/utils/seatDay.js'
const date='2026-12-21',opt={date,today:'2026-12-20',clock:'10:02',start:'14:00',end:'16:00',ready:true,room:{status:1,openTime:'08:00',closeTime:'21:00'},bookings:[],rules:{}}
const slot=(startTime='14:00',endTime='16:00',extra={})=>({startTime,endTime,status:'PENDING_CHECKIN',...extra})
const seat=(id,data={})=>({id,seatNo:'A0'+id,rowIdx:1,colIdx:id,deviceStatus:'AVAILABLE',displayState:'AVAILABLE',hasPower:true,daySlots:[],...data})
const target=seat(1,{daySlots:[slot()],displayState:'PENDING_CHECKIN',hasWindow:true})
const seats=[target,seat(2),seat(3,{hasWindow:true}),seat(4,{hasWindow:true}),seat(5,{deviceStatus:'MAINTENANCE'})]
test('优先保留设施和距离，换座时间不变，原座前后紧邻合法',()=>{
 const r=solve(opt,seats,1);assert.deepEqual(r.choices.map(c=>[c.seat.id,c.from,c.to]),[[3,840,960],[4,840,960],[1,960,1080],[1,720,840]]);assert.equal(r.canWait,true)
 assert(solve(opt,seats,1,{hasLamp:true}).choices.every(c=>c.kind==='time'))
 assert.equal(solve(opt,seats,2),null)
})
test('本人其他房间冲突不能换座规避，同一时段不能候补',()=>{
 const r=solve({...opt,bookings:[slot('13:00','15:00',{reserveDate:date,seatId:90,roomCode:'301',seatNo:'C05'})]},seats,2)
 assert.match(r.reason,/301 室.*C05/);assert(!r.canWait);assert.equal(r.choices[0].from,900);assert(r.choices.every(c=>c.kind==='time' && (c.to<=780 || c.from>=900)))
})
test('当日额度和低信用单次限制必须显式缩短，额度用尽无建议',()=>{
 const r=solve({...opt,credit:60,end:'18:00'},seats,2);assert(r.choices.length);assert.equal(r.choices[0].loss,120)
 const d=solve({...opt,bookings:[slot('08:00','16:00',{reserveDate:date,seatId:7,status:'COMPLETED'})]},seats,2);assert.equal(d.choices.length,0);assert(!d.canWait)
 assert.equal(solve({...opt,ready:false},seats,1),null)
})
test('原座全天被占，可组合换座改时，取消和检修不作为有效占用或候选',()=>{
 const full={...target,daySlots:[slot('08:00','21:00')]}
 const r=solve(opt,[full,seat(2,{daySlots:[slot('13:00','15:00')],displayState:'IN_USE'}),seats[4]],1)
 assert.equal(r.choices[0].kind,'both');assert.equal(r.choices[0].from,900);assert(!r.choices.some(c=>c.seat.id===5))
 assert.equal(solve(opt,[seat(1,{daySlots:[slot('14:00','16:00',{status:'CANCELLED'})]})],1),null)
 assert(solve(opt,seats,5).choices.every(c=>c.kind==='seat'))
})
test('未开放、超过提前天数、过晚时段均不生成不可预约方案',()=>{
 for(const extra of [{room:{status:0}},{date:'2026-12-30'},{today:date,clock:'20:32'}]){const r=solve({...opt,...extra},seats,1);assert(!r.choices.length);assert(!r.canWait)}
})
test('逐一回验所有方案，跨边界与非整点时间仍保留实际分钟',()=>{
 for(let i=480;i<1230;i+=17){const p={...opt,start:clockText(i),end:clockText(Math.min(1260,i+125))};for(const c of solve(p,seats,1)?.choices||[]){assert(seatDay({...p,seat:c.seat,start:clockText(c.from),end:clockText(c.to)}).valid);assert.equal(c.to-c.from+c.loss,Math.min(1260,i+125)-i)}}
})
test('并发冲突与本人预约错误允许重新选择，网络错误不误报抢座',()=>{
 assert(recoverableBookingError({code:409}));assert(recoverableBookingError(new Error('您在该时间段内已有其他有效预约，不能重复占位')));assert(!recoverableBookingError(new Error('网络超时')))
})

test('同一座位已预约的完整时段只提示查看，不重复引导预约',()=>{
  const r=solve({...opt,bookings:[slot('13:00','16:00',{reserveDate:date,seatId:1})]},[{...target,displayState:'MY_SEAT'},seat(2)],1)
  assert(r.confirmed);assert(!r.canWait);assert.equal(r.choices.length,0)
})

test('08:42 时开场前与两场间各有一段不足半小时的空档，次日仅一段',()=>{
  const s=seat(1,{daySlots:[slot('09:00','11:00'),slot('11:20','14:00',{mine:true}),slot('14:00','16:00')]})
  for (const today of [date,opt.today]) {
    const d=seatDay({...opt,seat:s,today,clock:'08:42'})
    const short=d.segments.filter(g=>g.kind==='short').map(g=>[g.from,g.to])
    assert.deepEqual(short,today===date?[[525,540],[660,680]]:[[660,680]])
    assert.deepEqual(d.free.filter(g=>g.from>=960).map(g=>[g.from,g.to]),[[960,1260]])
  }
})
