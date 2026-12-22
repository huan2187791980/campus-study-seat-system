<template>
  <div v-if="open" class="modal-mask" @click.self="$emit('close')">
    <div class="modal-box" style="max-width: 460px; max-height: 90dvh; overflow-y: auto;">
      <div class="modal-header">
        <span v-if="verified">预约状态已同步</span><span v-else>书桌现场签到码 · {{ seatLabel }}</span>
        <button class="btn btn-sm" @click="$emit('close')">关闭</button>
      </div>
      <div v-if="verified" class="modal-body">
        <CheckinReceipt :record="verified" :returning="status === 'TEMP_LEAVE'" @done="$emit('close')" />
      </div>
      <div v-else class="modal-body" style="text-align: center;">
        <div v-if="windowHint" class="win-banner" :class="windowHint.canNow ? 'ok' : 'wait'">
          {{ windowHint.text }}
        </div>

        <PhoneLink />
        <div v-if="encodedUrl" class="qr-frame">
          <img v-if="qrDataUrl" :src="qrDataUrl" :alt="useLanUrl ? '座位签到二维码' : '仅电脑调试'" class="qr-img" />
          <div v-else class="loading-inline">{{ qrError || '正在生成二维码…' }}</div>
        </div>

        <div class="qr-token-line">桌贴编号：<code>{{ qrToken }}</code></div>
        <strong v-if="encodedUrl">{{ useLanUrl ? '座位签到码' : '仅电脑调试，请勿用手机扫描' }}</strong><div class="qr-url-line" v-if="encodedUrl">{{ encodedUrl }}</div>

        <div v-if="hasLanIp" class="mode-switch">
          <button type="button" class="ms-btn" :class="{ active: useLanUrl }" @click="useLanUrl = true">
            手机扫码
          </button>
          <button type="button" class="ms-btn" :class="{ active: !useLanUrl }" @click="useLanUrl = false">
            仅电脑调试
          </button>
        </div>

        <p class="helper-text" style="margin-top: 10px; text-align: left;">
          <strong>座位签到</strong>　开场前后 10 分钟内，用手机相机扫描座位码，登录后确认。连接测试码不办理签到。
        </p>

        <div style="display: flex; gap: 8px; justify-content: center; margin-top: 14px;">
          <button class="btn btn-primary btn-sm" @click="goMobileCheckin">
            模拟手机扫码打开
          </button>
          <button class="btn btn-sm" @click="copyToken">
            复制凭证码
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import CheckinReceipt from './CheckinReceipt.vue'
import { api } from '../api/http'
import PhoneLink from '../components/PhoneLink.vue'
import { phone, seatLink, refreshPhone } from '../stores/phone'

import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import QRCode from 'qrcode'
import { showToast } from '../stores/auth'
import { realtimeState } from '../stores/realtime'

const props = defineProps({
  open: Boolean,
  reservationId: [Number,String],
  qrToken: String,
  seatLabel: String,
  reserveDate: { type: String, default: '' },
  startTime: { type: String, default: '' },
  status: { type: String, default: '' }
})
const emit = defineEmits(['close'])
const router = useRouter()
const qrDataUrl = ref('')
const useLanUrl = ref(true)

const verified = ref(null)
// 弹窗只核对当前账号的这一笔预约。推送丢失时用低频查询补齐。
watch(() => [props.open,props.reservationId,props.status,props.qrToken], ([open,id,status,code],_,cleanup) => {
  verified.value=null
  if(!open || !id || !code || !['PENDING_CHECKIN','TEMP_LEAVE'].includes(status)) return
  let busy=false, disposed=false, rerun=false
  const check=async()=>{
    if(disposed || verified.value || document.hidden)return
    if(busy){rerun=true;return}
    busy=true
    try {
      const {data}=await api.myReservations('IN_USE')
      const result=data?.find(r=>String(r.id)===String(id) && r.status==='IN_USE' && r.qrToken===code)
      if(!disposed && result){
        verified.value=result
        stop()
        window.dispatchEvent(new CustomEvent('campus-seat-mutated',{detail:{type:'CHECKIN_VERIFIED'}}))
      }
    } catch { /* 连接恢复后重新核对，保留当前二维码 */ }
    finally {busy=false;if(rerun){rerun=false;check()}}
  }
  const onChange=e=>{if(['CHECKED_IN','RETURNED_FROM_LEAVE'].includes(e.detail?.type))check()}
  const timer=setInterval(check,6000)
  function stop(){
    disposed=true
    clearInterval(timer)
    window.removeEventListener('campus-sse-event',onChange)
    document.removeEventListener('visibilitychange',check)
  }
  cleanup(stop)
  window.addEventListener('campus-sse-event',onChange)
  document.addEventListener('visibilitychange',check)
  check()
},{immediate:true})

const qrError = ref('')
const hasLanIp = computed(() => Boolean(phone.origin))
const encodedUrl = computed(() => seatLink(useLanUrl.value ? phone.origin : window.location.origin, props.qrToken))
watch(() => props.open, open => { if (open) {useLanUrl.value=true;refreshPhone()} })

const windowHint = computed(() => {
  if (props.status === 'TEMP_LEAVE') {
    return { canNow: true, text: '当前为暂离状态，到座扫码即可立即恢复使用中。' }
  }
  if (!props.reserveDate || !props.startTime || props.status !== 'PENDING_CHECKIN') return null
  const adv = Number(window.__CAMPUS_PULSE__?.checkinAdvanceMinutes ?? 10)
  const tout = Number(window.__CAMPUS_PULSE__?.checkinTimeoutMinutes ?? 10)
  const st = String(props.startTime).slice(0, 5)
  const startDt = new Date(`${props.reserveDate}T${st}:00`)
  if (isNaN(startDt.getTime())) return null
  const earliest = new Date(startDt.getTime() - adv * 60000)
  const latest = new Date(startDt.getTime() + tout * 60000)
  const now = new Date(realtimeState.nowMs + realtimeState.serverOffsetMs)
  const fmt = (d) => `${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
  if (now < earliest) {
    return { canNow: false, text: `尚未进入签到窗口：将于 ${fmt(earliest)} 起开放扫码（开场前 ${adv} 分钟内）` }
  }
  if (now > latest) {
    return { canNow: false, text: `已过最晚签到时刻（${fmt(latest)}），请刷新确认释放状态` }
  }
  return { canNow: true, text: `已进入现场扫码窗口（截止 ${fmt(latest)}），可立即扫码入座` }
})

watch(
  () => [props.open, encodedUrl.value],
  async ([isOpen, url], _, cleanup) => {
    qrDataUrl.value=''; qrError.value=''
    if (!isOpen || !url) return
    let stale=false
    cleanup(()=>{stale=true})
    try {
      const image=await QRCode.toDataURL(url,{width:294,margin:4,errorCorrectionLevel:'M'})
      if(!stale) qrDataUrl.value=image
    } catch { if(!stale) qrError.value='二维码生成失败，请重新打开' }
  },
  { immediate: true }
)

function goMobileCheckin() {
  emit('close')
  router.push({ path: '/checkin', query: { code: props.qrToken } })
}

async function copyToken() {
  try {
    await navigator.clipboard.writeText(props.qrToken || '')
    showToast('座位凭证码已复制')
  } catch {
    showToast('凭证码：' + props.qrToken)
  }
}
</script>

<style scoped>
.win-banner {
  margin-bottom: 12px;
  padding: 8px 11px;
  border-radius: 6px;
  font-size: 13px;
  font-weight: 500;
  text-align: left;
}
.win-banner.ok {
  background: var(--brand-soft);
  color: var(--brand);
  border: 1px solid var(--brand-border);
}
.win-banner.wait {
  background: var(--warn-soft);
  color: var(--warn);
  border: 1px solid #ead8ba;
}
.qr-frame {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 12px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: #fff;
}
.qr-img {
  width: 196px;
  height: 196px;
  display: block;
}
.qr-token-line {
  margin-top: 10px;
  font-size: 13.5px;
  color: var(--text-secondary);
}
.qr-token-line code {
  background: var(--bg-subtle);
  padding: 2px 7px;
  border-radius: 4px;
  color: var(--brand);
  font-weight: 600;
}
.qr-url-line {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-muted);
  word-break: break-all;
}
.mode-switch {
  display: inline-flex;
  border: 1px solid var(--border);
  border-radius: 5px;
  overflow: hidden;
  margin-top: 10px;
}
.ms-btn {
  border: none;
  background: #fff;
  padding: 4px 10px;
  font-size: 12px;
  color: var(--text-secondary);
  cursor: pointer;
}
.ms-btn.active {
  background: var(--brand-soft);
  color: var(--brand);
  font-weight: 600;
}
</style>
