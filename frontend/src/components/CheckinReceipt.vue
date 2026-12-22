<template>
  <section ref="card" class="checkin-receipt" role="status" aria-live="polite" tabindex="-1">
    <div class="receipt-head">
      <svg viewBox="0 0 72 72" width="68" height="68" aria-hidden="true">
        <circle cx="36" cy="36" r="35" fill="#e3f6e7" />
        <path d="M20 36l11 11 22-24" stroke="#185640" stroke-width="6" stroke-linecap="round" stroke-linejoin="round" fill="none" />
      </svg>
      <h2>{{ returning ? '返座成功' : '签到成功' }}</h2>
      <span>座位已更新为使用中</span>
    </div>
    <div class="receipt-body">
      <span>{{ record.roomName }}</span>
      <strong>{{ record.seatNo }} 座</strong>
      <span>{{ record.reserveDate }}　{{ record.startTime?.slice(0,5) }}–{{ record.endTime?.slice(0,5) }}</span>
      <div class="receipt-end">本次预约结束<b>{{ record.endTime?.slice(0,5) }}</b></div>
      <button type="button" class="btn btn-primary" @click="$emit('done')">{{ doneLabel }}</button>
    </div>
  </section>
</template>
<script setup>
import { onMounted, ref } from 'vue'
defineProps({record:{type:Object,required:true},returning:Boolean,doneLabel:{type:String,default:'完成'}})
defineEmits(['done'])
const card=ref(null)
onMounted(()=>{
  card.value.focus({preventScroll:true})
  card.value.scrollIntoView({block:'nearest',behavior:'instant'})
})
</script>
<style scoped>
.checkin-receipt{background:var(--bg-card);color:var(--text-primary);border:1px solid var(--border);border-radius:14px;overflow:hidden;outline:none;text-align:center;scroll-margin:20px}
.receipt-head{padding:22px 12px;background:#185640;color:#fff;display:grid;justify-items:center;gap:6px;font-size:14px}
.receipt-head h2{font-size:28px;font-weight:750;line-height:1.3;margin:0;color:inherit}
.receipt-body{padding:18px;font-size:14px;display:grid;gap:5px;overflow-wrap:anywhere}
.receipt-body strong{font-size:38px;line-height:1.2;letter-spacing:.02em}
.receipt-end{display:flex;align-items:center;justify-content:space-between;margin:9px 0;padding-top:12px;border-top:1px dashed var(--border-strong)}
.receipt-end b{font-size:23px;font-variant-numeric:tabular-nums}
@media(prefers-reduced-motion:no-preference){.receipt-head path{stroke-dasharray:60;animation:tick .45s ease-out both}@keyframes tick{from{stroke-dashoffset:60}to{stroke-dashoffset:0}}}
</style>
