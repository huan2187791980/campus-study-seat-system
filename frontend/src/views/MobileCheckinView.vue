<template>
  <main class="mobile-stage">
    <div class="desktop-guide">
      <div class="dg-text">
        <strong>扫码入座与返座</strong>
        <span>仅限预约开始前 10 分钟至开始后 10 分钟内到场扫描书桌二维码签到（预留前序同学整理物品时间）。若到场发现桌上有遗留私人物品或前人超时霸座，可直接在下方一键上报并自动改派同室邻座。</span>
      </div>
    </div>

    <div v-if="!checkedResult" class="connection-box"><PhoneLink /></div>
    <section class="phone-viewport">
      <div class="phone-header">
        <div class="ph-top">
          <div class="ph-title">
            <QrCode :size="17" :stroke-width="1.9" aria-hidden="true" />
            <span>书桌扫码现场核验</span>
          </div>
        </div>
        <div class="ph-user" v-if="authState.user">
          {{ authState.user.realName }}（{{ authState.user.maskedStudentNo || authState.user.studentNo }}） · 信用 {{ authState.user.creditScore }}
        </div>
      </div>

      <div class="step-strip">
        <div class="step-item done">1. 预约锁座</div>
        <ChevronRight :size="14" class="step-arrow" aria-hidden="true" />
        <div class="step-item active">2. ±10分钟扫桌贴</div>
        <ChevronRight :size="14" class="step-arrow" aria-hidden="true" />
        <div class="step-item" :class="{ done: Boolean(checkedResult) }">3. 落座自习</div>
      </div>

      <div class="phone-body">
        <CheckinReceipt v-if="checkedResult" :record="checkedResult" :returning="returning" done-label="返回空间导览台" @done="router.push('/')" />
        <template v-else>
        <div class="my-pending-box" v-if="pendingSeats.length">
          <div class="mp-label">我的待核验预约（严格校验前后 10 分钟窗口）</div>
          <button
            v-for="r in pendingSeats"
            :key="r.id"
            type="button"
            class="mp-card"
            :class="{ active: selectedReservation?.id === r.id }"
            @click="selectPending(r)"
          >
            <div class="mp-row">
              <strong>{{ r.roomName }} · {{ r.seatNo }} 座</strong>
              <span class="status-tag" :class="windowState(r).tagClass">
                {{ windowState(r).badge }}
              </span>
            </div>
            <div class="mp-time">
              预约：{{ r.reserveDate }} {{ fmtTime(r.startTime) }}–{{ fmtTime(r.endTime) }} · 桌贴 <code>{{ r.qrToken }}</code>
            </div>
            <div class="mp-win" :class="windowState(r).canScan ? 'win-ok' : 'win-wait'">
              {{ windowState(r).detail }}
            </div>
          </button>
        </div>
        <div v-else class="no-pending-tip">
          当前账号暂无“待签到”或“暂离中”的预约单。你可先在空间调度台锁定座位（可选「即刻入座」体验当下扫码）。
        </div>

        <form class="verify-form" @submit.prevent="submitQr">
          <label class="form-label" for="qr-code-input">书桌二维码识别凭证（扫码自动带入）</label>
          <input
            id="qr-code-input"
            name="qrToken"
            autocomplete="off"
            spellcheck="false"
            v-model.trim="qrToken"
            class="input qr-input"
            placeholder="例如 QR-301-A01…"
            required
          />
          <div class="helper-text" style="margin-bottom: 12px;">
            请核对桌贴与本人预约，系统按服务器时间确认签到或返座。
          </div>
          <button type="submit" class="btn btn-primary verify-btn" :disabled="submitting">
            <CheckCircle2 :size="17" aria-hidden="true" />
            <span>{{ submitting ? '正在核验时间窗口与桌贴…' : '确认现场扫码签到 / 暂离返座' }}</span>
          </button>
        </form>

        <!-- 现场桌面遗留物/占座上报与一键换座闭环 -->
        <div class="incident-box" v-if="selectedReservation">
          <div class="inc-head">
            <AlertTriangle :size="15" />
            <span>到场发现该座被私人物品占据或前人未离座？</span>
          </div>
          <button type="button" class="btn btn-warn btn-sm" style="width: 100%;" @click="reportOpen = !reportOpen">
            {{ reportOpen ? '收起异常上报' : '上报桌面占座并一键改派同室邻座' }}
          </button>

          <form v-if="reportOpen" class="inc-form" @submit.prevent="submitIncident">
            <select aria-label="占座异常类型" v-model="incForm.incidentType" class="select">
              <option value="BELONGINGS_LEFT">前序遗留书本/包袋等私人物品占座</option>
              <option value="OVERSTAY_HOGGING">前序人员预约已结束但滞留未离座</option>
              <option value="UNAUTHORIZED_OCCUPY">无预约人员强行占用座位</option>
            </select>
            <textarea
              aria-label="现场情况描述"
              v-model.trim="incForm.description"
              class="textarea"
              rows="2"
              placeholder="简述现场情况，如：桌上堆放教材和水杯无人…"
            ></textarea>
            <label class="chk-label" style="font-size: 13px;">
              <input type="checkbox" v-model="incForm.requestReassign" />
              同时为我一键改派同自习室空闲邻座
            </label>
            <button type="submit" class="btn btn-danger btn-sm" :disabled="reporting">
              {{ reporting ? '正在上报并分配新座…' : '提交馆员清台工单' }}
            </button>
          </form>
        </div>
        </template>
      </div>

      <div class="phone-footer">
        <span>开场前后 10 分钟内扫码有效 · 离座超 30 分钟请签退并带走随身物品</span>
      </div>
    </section>
    <button type="button" class="checkin-back-tile" aria-label="返回空间导览台" @click="router.replace('/')">
      <ArrowLeft :size="24" aria-hidden="true" />
      <strong>返回</strong>
    </button>
  </main>
</template>

<script setup>
import CheckinReceipt from '../components/CheckinReceipt.vue'
import PhoneLink from '../components/PhoneLink.vue'
import { realtimeState } from '../stores/realtime'
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { QrCode, CheckCircle2, AlertTriangle, ChevronRight, ArrowLeft } from 'lucide-vue-next'
import { api } from '../api/http'
import { authState, showToast } from '../stores/auth'

const route = useRoute()
const router = useRouter()

const qrToken = ref(route.query.code ? String(route.query.code) : '')
const submitting = ref(false)
const checkedResult = ref(null)
const returning = ref(false)
const pendingSeats = ref([])
const selectedReservation = ref(null)
const nowTick = ref(Date.now())
const reportOpen = ref(false)
const reporting = ref(false)
const incForm = reactive({
  incidentType: 'BELONGINGS_LEFT',
  description: '按时到场发现桌面滞留前序同学私人物品，影响正常入座，申请馆员清台处理。',
  requestReassign: true
})

let tickTimer = null

function fmtTime(t) {
  return t ? String(t).slice(0, 5) : ''
}

function selectPending(r) {
  selectedReservation.value = r
  qrToken.value = r.qrToken
}

function windowState(r) {
  if (r.status === 'TEMP_LEAVE') {
    return { canScan: true, badge: '暂离待返座', tagClass: 'st-warn', detail: '到座扫桌贴即可恢复使用中' }
  }
  const adv = Number(window.__CAMPUS_PULSE__?.checkinAdvanceMinutes ?? 10)
  const tout = Number(window.__CAMPUS_PULSE__?.checkinTimeoutMinutes ?? 10)
  const startDt = new Date(`${r.reserveDate}T${fmtTime(r.startTime)}:00`)
  const earliest = new Date(startDt.getTime() - adv * 60000)
  const deadline = r.checkinDeadline ? new Date(String(r.checkinDeadline).replace(' ', 'T')) : new Date(startDt.getTime() + tout * 60000)
  const now = new Date(nowTick.value + realtimeState.serverOffsetMs)
  const fmt = (d) => `${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
  if (now < earliest) {
    const mins = Math.ceil((earliest.getTime() - now.getTime()) / 60000)
    const span = mins >= 60 ? `${Math.floor(mins / 60)} 小时 ${mins % 60} 分` : `${mins} 分钟`
    return {
      canScan: false,
      badge: '未到签到窗',
      tagClass: 'st-gray',
      detail: `距开放扫码还剩 ${span}（${fmt(earliest)} 起可签）`
    }
  }
  if (now > deadline) {
    return { canScan: false, badge: '窗口已过', tagClass: 'st-danger', detail: `已超最晚签到时刻 ${fmt(deadline)}` }
  }
  const remMin = Math.max(1, Math.ceil((deadline.getTime() - now.getTime()) / 60000))
  return {
    canScan: true,
    badge: '当前可扫码',
    tagClass: 'st-green',
    detail: `已进入 ±10 分钟窗口，剩余 ${remMin} 分钟（截止 ${fmt(deadline)}）`
  }
}

async function loadPending() {
  try {
    const res = await api.myReservations()
    const list = (res.data || []).filter((r) => r.status === 'PENDING_CHECKIN' || r.status === 'TEMP_LEAVE')
    // 按时间从近到远排序，优先展示最紧迫的一笔
    list.sort((a, b) => `${a.reserveDate} ${a.startTime}`.localeCompare(`${b.reserveDate} ${b.startTime}`))
    pendingSeats.value = list
    if (qrToken.value) {
      selectedReservation.value = list.find((r) => String(r.qrToken || '').toLowerCase() === qrToken.value.toLowerCase()) || null
    } else if (list.length) {
      selectedReservation.value = list[0]
      qrToken.value = list[0].qrToken
    } else {
      selectedReservation.value = null
    }
  } catch {
    pendingSeats.value = []
  }
}

async function submitQr() {
  if (submitting.value || !qrToken.value) return
  submitting.value = true
  checkedResult.value = null
  try {
    const res = await api.checkInByQr(qrToken.value)
    if(res.data?.status!=='IN_USE')throw Error('请刷新后核对预约状态')
    returning.value=pendingSeats.value.some(r=>String(r.id)===String(res.data.id) && r.status==='TEMP_LEAVE')
    checkedResult.value=res.data
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    submitting.value = false
  }
}

async function submitIncident() {
  if (!selectedReservation.value) return
  reporting.value = true
  try {
    const res = await api.reportIncident({
      seatId: selectedReservation.value.seatId,
      reservationId: selectedReservation.value.id,
      incidentType: incForm.incidentType,
      description: incForm.description,
      requestReassign: incForm.requestReassign
    })
    showToast(res.msg)
    reportOpen.value = false
    if (res.data?.updatedReservation?.qrToken) {
      qrToken.value = res.data.updatedReservation.qrToken
    }
    await loadPending()
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    reporting.value = false
  }
}

onMounted(() => {
  loadPending()
  tickTimer = setInterval(() => { nowTick.value = Date.now() }, 10000)
})

onBeforeUnmount(() => {
  if (tickTimer) clearInterval(tickTimer)
})
</script>

<style scoped>
.connection-box { width:100%;max-width:720px;margin:-10px 0 8px; }
@media(max-width:480px){.connection-box{margin:0;padding:0 12px}}
.mobile-stage {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 22px 16px 36px;
}
.desktop-guide {
  width: 100%;
  max-width: 720px;
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 12px 16px;
  margin-bottom: 18px;
  display: flex;
  flex-direction: row;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  font-size: 13.5px;
  color: var(--text-secondary);
}
.dg-text {
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.desktop-guide strong {
  color: var(--text-primary);
  font-size: 14.5px;
}
.phone-viewport {
  width: 390px;
  max-width: 100%;
  background: var(--bg-card);
  border: 1px solid var(--border-strong);
  border-radius: 18px;
  box-shadow: var(--shadow-md);
  overflow: hidden;
  display: flex;
  flex-direction: column;
}
.phone-header {
  background: var(--brand);
  color: #fff;
  padding: 18px 18px 15px;
}
html[data-ambience="night"] .phone-header {
  color: #051618;
}
.ph-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 15.5px;
  font-weight: 700;
}
.ph-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.checkin-back-tile {
  position: fixed;
  right: 26px;
  bottom: 26px;
  z-index: 40;
  width: 74px;
  height: 74px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 0;
  border-radius: 10px;
  border: 1px solid var(--brand-border);
  background: var(--brand);
  color: #fff;
  box-shadow: var(--shadow-md);
  font-size: 14px;
  cursor: pointer;
}
.checkin-back-tile strong { font-weight: 700; }
.checkin-back-tile:hover { filter: brightness(1.08); }
.checkin-back-tile:focus-visible { outline: 3px solid var(--brand); outline-offset: 4px; }
html[data-ambience="night"] .checkin-back-tile { color: #051618; background: #82e0cd; }
.ph-user {
  margin-top: 6px;
  font-size: 13px;
  opacity: 0.92;
}
.step-strip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 16px;
  background: var(--brand-soft);
  border-bottom: 1px solid var(--brand-border);
  font-size: 12.5px;
  color: var(--text-secondary);
}
.step-item.active, .step-item.done {
  color: var(--brand);
  font-weight: 600;
}
.step-arrow { color: var(--text-muted); }
.phone-body {
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 15px;
}
.mp-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 8px;
}
.my-pending-box {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.mp-card {
  width: 100%;
  text-align: left;
  padding: 11px 13px;
  border: 1px solid var(--border-strong);
  border-radius: 8px;
  background: var(--bg-subtle);
  color: var(--text-primary);
  cursor: pointer;
  transition: border-color 0.14s ease, background 0.14s ease;
}
.mp-card:hover { border-color: var(--brand-border); }
.mp-card.active {
  border-color: var(--brand);
  background: var(--brand-soft);
}
.mp-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 14px;
}
.mp-time {
  margin-top: 5px;
  font-size: 12.5px;
  color: var(--text-secondary);
}
.mp-win {
  margin-top: 5px;
  font-size: 12.5px;
  font-weight: 600;
}
.mp-win.win-ok { color: var(--brand); }
.mp-win.win-wait { color: var(--warn); }
.no-pending-tip {
  padding: 12px 13px;
  border-radius: 8px;
  background: var(--bg-subtle);
  font-size: 13.5px;
  color: var(--text-secondary);
}
.qr-input {
  height: 44px;
  font-size: 15.5px;
  font-weight: 600;
  letter-spacing: 0.5px;
}
.verify-btn {
  width: 100%;
  height: 44px;
  font-size: 14.5px;
}

.incident-box {
  padding-top: 12px;
  border-top: 1px dashed var(--border-strong);
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.inc-head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--warn);
  font-weight: 600;
}
.inc-form {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  background: var(--bg-subtle);
  border: 1px solid var(--border);
  border-radius: 7px;
}
.phone-footer {
  padding: 11px 16px;
  background: var(--bg-subtle);
  border-top: 1px solid var(--border);
  text-align: center;
  font-size: 12px;
  color: var(--text-muted);
}
@media (max-width: 480px) {
  .mobile-stage { padding: 0; }
  .desktop-guide { display: none; }
  .phone-viewport {
    width: 100%;
    min-height: calc(100vh - 60px);
    border: none;
    border-radius: 0;
    box-shadow: none;
  }
  .phone-body { flex: 1; }
}
@media (max-width: 620px) {
  .mobile-stage { padding-bottom: 116px; }
}
</style>
