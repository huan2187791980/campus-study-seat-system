import {test} from 'node:test'
import assert from 'node:assert/strict'
import {anchorQueue,secondsLeft} from '../src/utils/queueClock.js'
import {seatDay} from '../src/utils/seatDay.js'
const w={id:1,status:'OFFERED',deadlineEpochMs:150000,serverNowMs:30000}
test('本地时间快慢不影响服务器给定的两分钟',()=>{
  for(const t of [5000,400000,1900000000000]){
    const [row]=anchorQueue([w],[],t,-68000)
    assert.equal(secondsLeft(row,t),120);assert.equal(secondsLeft(row,t+119999),1);assert.equal(secondsLeft(row,t+120000),0)
  }
})
test('重复收到同一条延迟的响应不能增加时间或恢复已过期名额',()=>{
  const first=anchorQueue([w],[],1000),[next]=anchorQueue([w],first,6000)
  assert.equal(secondsLeft(next,6000),115);assert.equal(secondsLeft(anchorQueue([w],[next],122000)[0],122000),0)
  assert.equal(secondsLeft({...next,status:'CANCELLED'},6000),0)
  assert.equal(secondsLeft(anchorQueue([{id:2,status:'OFFERED'}],[],1000)[0],1000),0)
})
test('保留时段阻止预约但允许紧邻时间',()=>{
  const config={today:'2026-12-20',date:'2026-12-21',clock:'08:10',room:{status:1},seat:{id:3,daySlots:[{status:'WAITLIST_HOLD',startTime:'14:00',endTime:'16:00'}]}}
  assert(!seatDay({...config,start:'15:00',end:'17:00'}).valid);assert(seatDay({...config,start:'16:00',end:'17:00'}).valid)
})
