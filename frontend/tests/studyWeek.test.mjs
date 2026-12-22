import test from 'node:test'
import assert from 'node:assert/strict'
import { studyWeek, duration } from '../src/utils/studyWeek.js'

const session = (day,start,minutes,seatId=2) => ({ day, startSecond:start*60, minutes, seatId, seatNo:'A0'+seatId, roomId:1, roomCode:'101' })
function data(asOf, studySessions=[]) {
  const daily = []
  for (const s of studySessions) {
    let row=daily.find(d=>d.day===s.day)
    if (!row) { row={day:s.day,minutes:0,sessions:0};daily.push(row) }
    row.sessions++;row.minutes+=s.minutes
  }
  return { asOf, days:90, daily, studySessions }
}
test('同期按服务器时钟截断，未来留空，连续天数按有效签到日计算',()=>{
  const r=studyWeek(data('2026-12-16 10:00:00',[
    session('2026-12-09',540,120),session('2026-12-09',900,30),
    session('2026-12-14',540,60),session('2026-12-15',550,55)]))
  assert.equal(r.start,'2026-12-14');assert.equal(r.end,'2026-12-20')
  assert.equal(r.previous,60);assert.equal(r.minutes,115);assert.equal(r.days[2].previous,60)
  assert.equal(r.days[3].minutes,null);assert.equal(r.days[3].previous,null)
  assert.equal(r.active,2);assert.equal(r.longest,2);assert.equal(r.favorite.count,2)
  assert.equal(r.suggestion.date,'2026-12-17');assert.equal(r.suggestion.seatId,2)
})
test('历史周取完整七天，上一周超出 90 天时不伪造零值',()=>{
  const d=data('2026-12-20 07:00:00',[session('2026-12-13',1130,90)])
  assert.equal(studyWeek(d).previous,0);assert.equal(studyWeek(d,1).minutes,90)
  const oldest=studyWeek(d,80);assert.equal(oldest.index,11);assert.equal(oldest.previous,null)
})
test('跨年自然周和无记录用户',()=>{
  const r=studyWeek(data('2027-01-01 12:34:00'))
  assert.equal(r.start,'2026-12-28');assert.equal(r.end,'2027-01-03');assert.equal(r.minutes,0)
  assert.equal(r.favorite,null);assert.equal(r.suggestion,null);assert.equal(r.longest,0)
  assert.equal(studyWeek({daily:[]}),null);assert.equal(duration(125),'2 小时 5 分钟')
})
test('跨午间按时段拆分，签到断档后重新累计',()=>{
  const d=data('2026-12-20 21:00:00',[session('2026-12-14',710,100,3),session('2026-12-16',560,25),session('2026-12-17',580,25)])
  const r=studyWeek(d);assert.equal(r.peak.label,'下午');assert.equal(r.peak.minutes,90)
  assert.equal(r.longest,2);assert.equal(r.favorite.seatId,2);assert.equal(r.best.date,'2026-12-14')
})
test('建议时间遵守开放时间，链接只传日期座位时段',()=>{
  const r=studyWeek(data('2026-12-31 21:00:00',[session('2026-12-31',1250,10)]))
  assert.deepEqual(r.suggestion,{roomId:1,seatId:2,date:'2027-01-01',start:'20:30',end:'21:00'})
  const a=studyWeek(data('2026-12-31 21:00:00',[session('2026-12-30',475,180)]))
  assert.equal(a.suggestion.start,'08:00');assert.equal(a.suggestion.end,'10:00')
})
