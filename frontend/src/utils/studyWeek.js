const DAY = 86400000
const dateNum = date => Date.parse(date + 'T00:00:00Z')
const plus = (date, n) => new Date(dateNum(date) + n * DAY).toISOString().slice(0,10)
const weekdays = ['周一','周二','周三','周四','周五','周六','周日']
const sum = rows => rows.reduce((n,r) => n + Number(r.minutes),0)
const pad = n => String(n).padStart(2,'0')
const clock = m => `${pad(Math.floor(m/60))}:${pad(m%60)}`
export function duration(m) {
  const h = Math.floor(m/60), rest = m%60
  return (h ? h+' 小时' : '') + (rest || !h ? (h ? ' ' : '') + rest + ' 分钟' : '')
}
function favoriteSeat(rows) {
  const bySeat = new Map()
  for (const r of rows) {
    if (r.seatId == null || !r.roomCode || !r.seatNo) continue
    const seat = bySeat.get(r.seatId) || { seatId:r.seatId, roomId:r.roomId, label:r.roomCode+' 室 · '+r.seatNo, minutes:0, count:0, rows:[] }
    seat.minutes += Number(r.minutes); seat.count++; seat.rows.push(r)
    bySeat.set(r.seatId,seat)
  }
  return [...bySeat.values()].sort((a,b) => b.count-a.count || b.minutes-a.minutes || a.seatId-b.seatId)[0] || null
}
function suggest(favorite,today) {
  if (!favorite?.roomId) return null
  const median = a => a.sort((x,y)=>x-y)[Math.floor((a.length-1)/2)]
  const align = t => Math.round(t/5)*5
  const start = Math.min(1230,Math.max(480,align(median(favorite.rows.map(r=>r.startSecond/60)))))
  const length = Math.max(30,Math.min(120,align(median(favorite.rows.map(r=>r.minutes)))))
  return {roomId:favorite.roomId,seatId:favorite.seatId,date:plus(today,1),start:clock(start),end:clock(Math.min(1260,start+length))}
}
export function studyWeek(data, offset=0) {
  if (!data?.asOf || !Array.isArray(data.studySessions) || !Array.isArray(data.daily)) return null
  const [today,time] = data.asOf.split(' ')
  const [h,m,s] = time.split(':').map(Number), cutoff = h*3600 + m*60 + s
  const dow = (new Date(dateNum(today)).getUTCDay()+6)%7
  const earliest = plus(today,1-data.days)
  const maxOffset = Math.max(0,Math.min(11,Math.floor((data.days-1-dow)/7)))
  const index = Math.max(0,Math.min(maxOffset,offset))
  const start = plus(today,-dow-index*7), end = plus(start,6)
  const daily = new Map(data.daily.map(r=>[r.day,r]))
  const sessions = data.studySessions.filter(r=>r.day>=start && r.day<=end && r.day<=today && r.minutes>0)
  const days = weekdays.map((label,i)=>{
    const date=plus(start,i), prior=plus(date,-7), future=date>today
    const row=daily.get(date)
    let previous = prior < earliest || future ? null : Number(daily.get(prior)?.minutes || 0)
    if (date===today && previous!=null) {
      previous = data.studySessions.filter(r=>r.day===prior).reduce((n,r)=>n+Math.max(0,Math.min(r.minutes,Math.floor((cutoff-r.startSecond)/60))),0)
    }
    return {date,label,prior,future,previous,minutes:future ? null : Number(row?.minutes || 0),sessions:future ? 0 : Number(row?.sessions || 0)}
  })
  const elapsed=days.filter(d=>!d.future), active=elapsed.filter(d=>d.minutes>0)
  const minutes=sum(elapsed), previous=elapsed.some(d=>d.previous==null) ? null : elapsed.reduce((n,d)=>n+d.previous,0)
  let streak=0, longest=0
  for(const d of elapsed){streak=d.minutes ? streak+1 : 0;longest=Math.max(longest,streak)}
  const favorite=favoriteSeat(sessions)
  const bands = [{label:'上午',from:0,to:720},{label:'下午',from:720,to:1080},{label:'晚间',from:1080,to:1440}]
  for(const band of bands) band.minutes = sessions.reduce((n,r)=>{
    const from=Math.floor(r.startSecond/60)
    return n+Math.max(0,Math.min(band.to,from+r.minutes)-Math.max(band.from,from))
  },0)
  const peak=bands.sort((a,b)=>b.minutes-a.minutes)[0]
  const best=active.slice().sort((a,b)=>b.minutes-a.minutes)[0]
  const suggestion=suggest(favorite,today)
  let advice='这一周还没有签到时长。可以先从一次 30 分钟的自习开始。'
  if (minutes && best) {
    if (active.length===1) advice=best.label+'签到 '+duration(minutes)+'。只有一天记录，下次可以换一天试试相同时段。'
    else if (best.minutes*2>=minutes) advice=best.label+'占全周时长的 '+Math.round(100*best.minutes/minutes)+'%，下次可分出半小时到另一天复习。'
    else if (peak.minutes) advice='平均每个自习日学习 '+duration(Math.round(minutes/active.length))+'，下次可以优先安排在'+peak.label+'。'
    else advice='平均每个签到日学习 '+duration(Math.round(minutes/active.length))+'。'
  }
  return {start,end,today,time:time.slice(0,5),index,maxOffset,days,minutes,previous,longest,active:active.length,favorite,peak,best,suggestion,advice}
}
