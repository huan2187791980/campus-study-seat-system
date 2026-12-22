<template>
  <section class="card queue-panel" id="my-waitlist" aria-label="我的候补">
    <div class="queue-head"><h2 class="card-title"><Clock :size="16" /> 我的候补</h2><span>{{ waiting }} 条排队中 · {{ pending }} 条待确认</span><button class="btn btn-sm" :disabled="loading || !!busy" @click="emit('refresh')">{{ loading ? '更新中…' : '刷新' }}</button></div>
    <p class="about">按加入先后匹配完整时段。顺位按同座重叠时段计算，包括前面待确认的名额。放弃后立即顺延，超时后约 30 秒内自动处理。</p>
    <p v-if="failed" class="warning" role="alert">候补状态更新失败，请刷新后再操作。</p>
    <div v-if="!rows.length && !loading && !failed" class="empty-state">还没有候补记录。在空间导览台选中已被预约的座位，即可申请候补。<router-link to="/">去选座</router-link></div>
    <article v-for="item in items" :key="item.w.id" :data-queue="item.w.id" :class="{offered:item.left>0,focusRow:String(item.w.id)===String(focusId)}">
      <div class="target"><b>{{ item.w.roomName }} · {{ item.w.offeredSeatNo || item.w.targetSeatNo || '同室匹配座位' }}</b><span>{{ item.w.reserveDate }}　{{ hm(item.w.startTime) }}–{{ hm(item.w.endTime) }}</span><small>{{ [item.w.preferWindow && '靠窗',item.w.preferPower && '电源'].filter(Boolean).join(' · ') || '设施不限' }}</small></div>
      <div class="progress" v-if="item.w.status==='OFFERED'">
        <template v-if="item.left>0"><b>已为你保留 · 请确认</b><strong class="remaining" :class="{urgent:item.left<=60}" role="timer">{{ countdown(item.left) }}</strong><small>截止 {{ dateTime(item.w.offerDeadline) }}</small></template>
        <template v-else><b>确认时间已结束</b><small>正在等待系统递补</small></template>
      </div>
      <div class="progress" v-else-if="item.w.status==='WAITING'"><b>排队中 <template v-if="item.w.queuePosition">· 第 {{ item.w.queuePosition }} 位</template></b><span>{{ item.w.queuePosition>1 ? '前面还有 '+(item.w.queuePosition-1)+' 位' : '匹配到空位后会收到站内通知' }}</span></div>
      <div class="progress" v-else><b>{{ labels[item.w.status] || '已结束' }}</b><small>{{ dateTime(item.w.updatedAt) }}</small></div>
      <div class="actions">
        <button v-if="item.left>0" class="btn btn-sm btn-primary confirm-offer" :disabled="!!busy || failed || loading" @click="emit('confirm',item.w)">{{ busy===item.w.id ? '处理中…' : '确认预约' }}</button>
        <button v-if="item.w.status==='WAITING' || item.left>0" class="btn btn-sm leave-queue" :disabled="!!busy || failed || loading" @click="emit('cancel',item.w)">{{ item.left>0 ? '放弃名额' : '退出候补' }}</button>
        <router-link v-if="(item.w.seatId || item.w.offeredSeatId) && item.w.reserveDate>=liveDate && ['WAITING','OFFERED','CONFIRMED'].includes(item.w.status)" :to="{path:'/',query:{roomId:item.w.roomId,seatId:item.w.offeredSeatId || item.w.seatId,date:item.w.reserveDate,start:hm(item.w.startTime),end:hm(item.w.endTime)}}">查看座位</router-link>
      </div>
    </article>
  </section>
</template>
<script setup>
import { computed,watch,ref,onBeforeUnmount } from 'vue'
import { Clock } from 'lucide-vue-next'
import { liveDate } from '../stores/realtime'
import { secondsLeft } from '../utils/queueClock.js'
const nowMs=ref(Date.now())
let timer
onBeforeUnmount(()=>clearInterval(timer))
const props=defineProps({rows:{type:Array,required:true},busy:Number,loading:Boolean,failed:Boolean,focusId:String})
const emit=defineEmits(['confirm','cancel','refresh'])
const hm=s=>String(s||'').slice(0,5)
const dateTime=s=>String(s||'').replace('T',' ').slice(0,19)
const labels={CONFIRMED:'已转为预约',CANCELLED:'已退出',EXPIRED:'已过期'}
const pad=n=>String(n).padStart(2,'0')
const countdown=n=>pad(Math.floor(n/60))+':'+pad(n%60)
watch(()=>props.rows,rows=>{
  clearInterval(timer)
  nowMs.value=Date.now()
  if (rows.some(w=>secondsLeft(w,nowMs.value)>0)) timer=setInterval(()=>{
    nowMs.value=Math.max(nowMs.value,Date.now())
    if(!props.rows.some(w=>secondsLeft(w,nowMs.value)>0)) clearInterval(timer)
  },200)
},{immediate:true})
const items=computed(()=>{
  return props.rows.map(w=>{
    const left=secondsLeft(w,nowMs.value)
    return {w,left,order:left ? 0 : w.status==='WAITING' ? 1 : 2}
  }).sort((a,b)=>a.order-b.order || (a.order===0 ? a.left-b.left : 0))
})
const waiting=computed(()=>props.rows.filter(w=>w.status==='WAITING').length)
const pending=computed(()=>items.value.filter(r=>r.left>0).length)
watch(()=>items.value.filter(r=>r.w.status==='OFFERED' && !r.left).map(r=>r.w.id).join(','),ids=>{if(ids)emit('refresh')})
</script>
<style scoped>
.queue-panel { scroll-margin-top:110px; font-variant-numeric:tabular-nums; color:var(--text-secondary); font-size:13px; }
.queue-head,.actions { display:flex; gap:10px; align-items:center; flex-wrap:wrap; }
.queue-head { padding:14px 18px; border-bottom:1px solid var(--border); }
.queue-head button { margin-left:auto; }
.about,.warning { margin:12px 18px; line-height:1.7; }
article { display:grid; grid-template-columns:1.2fr 1fr minmax(220px,auto); align-items:center; gap:14px; padding:16px 18px; border-top:1px solid var(--border); scroll-margin-top:110px; }
article.offered { background:var(--brand-soft); border-left:4px solid var(--brand); }
.focusRow { outline:2px solid var(--brand); outline-offset:-2px; }
.target,.progress { display:grid; gap:5px; }
b { color:var(--text-primary); font-size:14px; } small { font-size:12px; }
.remaining { font-size:24px; color:var(--brand); line-height:1.1; }
.urgent,.warning { color:var(--danger); }
.actions { justify-content:flex-end; } a { color:var(--brand); font-weight:600; }
@media(max-width:780px){article { grid-template-columns:minmax(0,1fr); gap:10px; padding:14px; }.actions { justify-content:flex-start; }.actions button { min-height:36px; }.queue-head { padding:12px; }.about { margin:12px; }.progress { grid-template-columns:auto auto; align-items:center; justify-content:start; gap:6px 12px; }.progress small { grid-column:1/-1; }}
</style>
