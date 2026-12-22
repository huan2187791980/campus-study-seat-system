// 对同一条候补只接受更早的本地截止值，避免旧消息使剩余时间增加。
export function anchorQueue(rows, previous, now=Date.now(), fallbackOffset=0) {
  const before=new Map(previous.map(w=>[w.id,w]))
  return rows.map(w=>{
    if (w.status!=='OFFERED') return w
    const deadline=Number(w.deadlineEpochMs) || Date.parse(String(w.offerDeadline||'').replace(' ','T'))
    const server=Number(w.serverNowMs) || now+fallbackOffset
    const local=Number.isFinite(deadline) ? now+(deadline-server) : 0
    const old=before.get(w.id)
    const keep=old?.status==='OFFERED' && old.deadline===deadline && Number.isFinite(old.localDeadline)
    return {...w,deadline,localDeadline:keep?Math.min(old.localDeadline,local):local}
  })
}
export function secondsLeft(w,now) {
  if (w.status!=='OFFERED' || !Number.isFinite(w.localDeadline)) return 0
  return Math.max(0,Math.ceil((w.localDeadline-now)/1000))
}
