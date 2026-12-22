import http from 'node:http'
import os from 'node:os'
import { readFile } from 'node:fs/promises'
import { isIPv4 } from 'node:net'
import { resolve } from 'node:path'

export function adapters(all = os.networkInterfaces()) {
  return Object.entries(all).flatMap(([name, rows]) => (rows || []).map(x => ({ ...x, name })))
    .filter(x => !x.internal && isIPv4(x.address) && isIPv4(x.netmask) && /^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(x.address))
    .filter(x => !/vmware|virtualbox|vethernet|loopback|docker|wsl|tailscale|zerotier|vpn|tunnel/i.test(x.name))
    .sort((a,b) => Number(/wi-?fi|wlan|无线/i.test(b.name)) - Number(/wi-?fi|wlan|无线/i.test(a.name)))
}
export function sameSubnet(ip, nic) {
  if (!isIPv4(ip || '') || !nic || !isIPv4(nic.netmask) || !isIPv4(nic.address)) return false
  const bits = s => s.split('.').reduce((n,x) => n * 256 + Number(x), 0)
  const mask = bits(nic.netmask)
  return mask !== 0 && (bits(ip) & mask) === (bits(nic.address) & mask)
}
const routes = new Set(['POST /api/auth/login','GET /api/reservations/my','POST /api/reservations/checkin-by-qr'])
function reply(res, data, status=200, type='application/json; charset=utf-8') {
  res.writeHead(status, {'Content-Type':type,'Cache-Control':'no-store','Referrer-Policy':'no-referrer','X-Content-Type-Options':'nosniff','X-Frame-Options':'DENY'})
  res.end(typeof data === 'string' ? data : JSON.stringify(data))
}
export function phoneBridge({ port=5174, apiPort=8088 } = {}) {
  let server, nic, until=0, lastPhone=0, failure='', timer, busy=false, disposed=false, preferred=''
  const info=()=>({origin:server?.listening ? `http://${nic.address}:${port}` : '', until, lastPhone, failure, choices:adapters().map(n=>n.address), preferred})
  function close() {
    const old=server
    server=null; nic=null; lastPhone=0
    if (old) { old.close(); old.closeAllConnections() }
  }
  async function serve(req,res) {
    const origin=info().origin
    const remote=req.socket.remoteAddress
    if (!origin || Date.now()>=until || !sameSubnet(remote,nic) || req.headers.host !== origin.slice(7) || (req.headers.origin && req.headers.origin !== origin)) return reply(res,{},403)
    const path=req.url.split('?')[0]
    if (req.method==='GET' && ['/phone-test','/checkin','/'].includes(path)) {
      return reply(res,await readFile(resolve(root,'phone/index.html'),'utf8'),200,'text/html; charset=utf-8')
    }
    if (req.method==='GET' && path==='/favicon.ico') return reply(res,'',204)
    const ping=req.method==='GET' && path==='/phone-ping'
    if (!ping && !routes.has(req.method+' '+path)) return reply(res,{},404)
    const headers={Accept:'application/json'}
    if (!ping && path!=='/api/auth/login' && req.headers.authorization) headers.Authorization=req.headers.authorization
    let body
    if (req.method==='POST') {
      if (req.headers.origin!==origin || !/^application\/json\b/i.test(req.headers['content-type']||'')) return reply(res,{},403)
      const chunks=[]; let length=0
      for await (const chunk of req) { length+=chunk.length; if(length>4096) return reply(res,{},413); chunks.push(chunk) }
      body=Buffer.concat(chunks); headers['Content-Type']='application/json'
    }
    const upstream=await fetch(`http://127.0.0.1:${apiPort}${ping?'/api/system/pulse':path}`,{method:req.method,headers,body,redirect:'error',signal:AbortSignal.timeout(8500)})
    const result=await upstream.json()
    if (ping) {
      const ok=result.code===200 && result.data?.dbConnected===true
      if (ok && remote!==nic?.address && req.headers['x-phone-test']==='1') lastPhone=Date.now()
      return reply(res,{ok,time:result.data?.serverTime})
    }
    return reply(res,result,upstream.status)
  }
  async function sync() {
    if (busy || disposed) return
    busy=true
    try {
      if (Date.now()>=until) { close(); until=0; failure=''; return }
      const choices=adapters(), next=choices.find(n=>n.address===preferred)||choices[0]
      if (server?.listening && next && nic?.address===next.address && nic.netmask===next.netmask) return
      close()
      if (!next) { failure='未找到局域网地址，请连接手机热点或 Wi-Fi'; return }
      nic=next
      const app=http.createServer((req,res)=>serve(req,res).catch(()=>{if(!res.headersSent)reply(res,{ok:false,msg:'签到服务暂时不可用，请稍后重试'},502)}))
      server=app
      await new Promise(done=>{app.on('error',error=>{if(server===app){failure=error.code==='EADDRINUSE'?'手机端口已占用，请关闭重复启动的服务':'等待局域网连接';close()}done()});app.listen(port,next.address,()=>{failure='';done()})})
    } finally { busy=false }
  }
  let root
  function install(vite) {
    root=vite.config.root
    vite.middlewares.use(async(req,res,next)=>{
      if(req.url!=='/__campus_phone')return next()
      if(!['127.0.0.1','::1','::ffff:127.0.0.1'].includes(req.socket.remoteAddress)||! /^(localhost|127\.0\.0\.1|\[::1\])(:\d+)?$/.test(req.headers.host||'')) return reply(res,{},403)
      if(req.method==='POST') {
        if(req.headers.origin!=='http://'+req.headers.host || req.headers['x-campus-phone']!=='1') return reply(res,{},403)
        const pick=req.headers['x-campus-address']||''
        if(pick && !adapters().some(n=>n.address===pick)) return reply(res,{},400)
        preferred=pick; until=req.headers['x-campus-action']==='stop'?0:Date.now()+90*60000
        await sync()
      } else if(req.method!=='GET')return reply(res,{},405)
      reply(res,info())
    })
    timer=setInterval(sync,3500);timer.unref()
    vite.httpServer?.once('close',()=>{disposed=true;clearInterval(timer);close()})
  }
  return {name:'campus-phone',configureServer:install,configurePreviewServer:install}
}
