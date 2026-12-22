import { reactive, onMounted, onBeforeUnmount } from 'vue'

export const phone = reactive({origin:'',choices:[],preferred:'',until:0,lastPhone:0,failure:'',busy:false,ready:false})
export const seatLink = (origin,code) => origin && code ? `${origin}/checkin?code=${encodeURIComponent(code)}` : ''
export async function refreshPhone(action='', address=phone.preferred) {
  if (phone.busy && !action) return
  const id=++sequence
  if(action) phone.busy=true
  try {
    const r=await fetch('/__campus_phone',{method:action?'POST':'GET',cache:'no-store',signal:AbortSignal.timeout(4500),headers:action?{'X-Campus-Phone':'1','X-Campus-Action':action,'X-Campus-Address':action==='stop'?'':address}:{} })
    if(!r.ok) throw Error()
    const data=await r.json()
    if(id===sequence) Object.assign(phone,data)
  } catch {
    if(id===sequence) Object.assign(phone,{origin:'',until:0,lastPhone:0,preferred:'',failure:'未连接到手机服务，请在电脑本机启动项目后重试'})
  } finally {
    if(id===sequence){phone.ready=true;phone.busy=false}
  }
}
let sequence=0, users=0, timer
export function usePhone() {
  onMounted(()=>{ if(++users===1){ refreshPhone(); timer=setInterval(()=>{if(!document.hidden)refreshPhone()},4000);document.addEventListener('visibilitychange',visible) } })
  onBeforeUnmount(()=>{if(--users===0){clearInterval(timer);document.removeEventListener('visibilitychange',visible)}})
  return phone
}
function visible(){if(!document.hidden)refreshPhone()}
