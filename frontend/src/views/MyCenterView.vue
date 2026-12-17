<template>
  <main class="page-container">
    <div class="tabs">
      <button class="tab-btn" :class="{ active: tab === 'reservations' }" @click="tab = 'reservations'">
        我的预约记录 ({{ reservations.length }})
      </button>
      <button class="tab-btn" :class="{ active: tab === 'waitlist' }" @click="tab = 'waitlist'">
        满座候补队列 ({{ waitlists.length }})
      </button>
      <button class="tab-btn" :class="{ active: tab === 'credit' }" @click="tab = 'credit'">
        信用分与申诉记录
      </button>
    </div>

    <!-- Tab 1: 我的预约 -->
    <section v-if="tab === 'reservations'" class="card">
      <div class="card-header">
        <h2 class="card-title">
          <CalendarCheck :size="16" :stroke-width="1.8" />
          <span>预约历史与状态操作</span>
        </h2>
        <div style="display: flex; gap: 8px; align-items: center;">
          <select v-model="statusFilter" class="select" style="width: 150px;" @change="loadReservations">
            <option value="">全部状态</option>
            <option value="PENDING_CHECKIN">待签到</option>
            <option value="IN_USE">使用中</option>
            <option value="TEMP_LEAVE">暂离中</option>
            <option value="COMPLETED">已完成</option>
            <option value="NO_SHOW_VIOLATION">未签到违约</option>
            <option value="LEAVE_TIMEOUT_VIOLATION">暂离超时违约</option>
            <option value="CANCELLED">已取消</option>
          </select>
          <button class="btn btn-sm" @click="loadReservations">刷新</button>
        </div>
      </div>
      <div class="card-body">
        <div v-if="loadingRes" class="loading-inline">正在加载预约记录...</div>
        <div v-else-if="reservations.length" class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>预约单号</th>
                <th>自习室与座位</th>
                <th>日期与时段</th>
                <th>来源</th>
                <th>状态</th>
                <th>备注说明</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="r in reservations" :key="r.id">
                <td><code>{{ r.reservationNo }}</code></td>
                <td><strong>{{ r.roomName }}</strong> · {{ r.seatNo }}</td>
                <td>{{ r.reserveDate }} {{ fmtTime(r.startTime) }}–{{ fmtTime(r.endTime) }}</td>
                <td><span class="badge badge-gray">{{ sourceLabel(r.source) }}</span></td>
                <td><span class="badge" :class="statusClass(r.status)">{{ statusLabel(r.status) }}</span></td>
                <td style="max-width: 220px; color: var(--text-secondary);">{{ r.remark || '-' }}</td>
                <td>
                  <div class="op-btns">
                    <button v-if="['PENDING_CHECKIN','IN_USE','TEMP_LEAVE'].includes(r.status)" class="btn btn-sm" @click="openQr(r)">签到码</button>
                    <button v-if="r.status === 'PENDING_CHECKIN'" class="btn btn-primary btn-sm" @click="doAction('checkin', r)">签到</button>
                    <button v-if="r.status === 'PENDING_CHECKIN'" class="btn btn-danger btn-sm" @click="doAction('cancel', r)">取消</button>
                    <button v-if="r.status === 'IN_USE'" class="btn btn-warn btn-sm" @click="doAction('leave', r)">暂离</button>
                    <button v-if="r.status === 'IN_USE'" class="btn btn-sm" @click="doAction('extend', r)">续约</button>
                    <button v-if="r.status === 'TEMP_LEAVE'" class="btn btn-primary btn-sm" @click="doAction('return', r)">返座</button>
                    <button v-if="r.status === 'IN_USE' || r.status === 'TEMP_LEAVE'" class="btn btn-danger btn-sm" @click="doAction('checkout', r)">签退</button>
                    <button
                      v-if="r.status === 'NO_SHOW_VIOLATION' || r.status === 'LEAVE_TIMEOUT_VIOLATION'"
                      class="btn btn-sm"
                      @click="openAppealModal(r)"
                    >
                      违约申诉
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div v-else class="empty-state">暂无符合条件的预约记录，可前往选座工作台预约座位。</div>
      </div>
    </section>

    <!-- Tab 2: 满座候补 -->
    <section v-if="tab === 'waitlist'" class="card">
      <div class="card-header">
        <h2 class="card-title">
          <Clock :size="16" :stroke-width="1.8" />
          <span>我的候补队列与自动补位通知</span>
        </h2>
        <button class="btn btn-sm" @click="loadWaitlists">刷新</button>
      </div>
      <div class="card-body">
        <div v-if="waitlists.length" class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>目标自习室</th>
                <th>指定座位</th>
                <th>日期与时段</th>
                <th>偏好要求</th>
                <th>状态</th>
                <th>补位座位 / 确认截止</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="w in waitlists" :key="w.id">
                <td>{{ w.roomName }}</td>
                <td>{{ w.targetSeatNo || '同室任意匹配座' }}</td>
                <td>{{ w.reserveDate }} {{ fmtTime(w.startTime) }}–{{ fmtTime(w.endTime) }}</td>
                <td>
                  <span v-if="w.preferWindow" class="badge badge-gray" style="margin-right: 4px;">靠窗</span>
                  <span v-if="w.preferPower" class="badge badge-gray">电源</span>
                  <span v-if="!w.preferWindow && !w.preferPower">-</span>
                </td>
                <td><span class="badge" :class="waitClass(w.status)">{{ waitLabel(w.status) }}</span></td>
                <td>
                  <span v-if="w.offeredSeatNo">{{ w.offeredSeatNo }}（截止 {{ w.offerDeadline }}）</span>
                  <span v-else>-</span>
                </td>
                <td>
                  <div class="op-btns">
                    <button v-if="w.status === 'OFFERED'" class="btn btn-primary btn-sm" @click="confirmWait(w.id)">确认转正</button>
                    <button v-if="w.status === 'WAITING' || w.status === 'OFFERED'" class="btn btn-danger btn-sm" @click="cancelWait(w.id)">退出候补</button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div v-else class="empty-state">当前没有候补记录。在选座工作台遇到已占用座位时，可点击加入候补。</div>
      </div>
    </section>

    <!-- Tab 3: 信用分与申诉 -->
    <section v-if="tab === 'credit'" class="credit-grid">
      <div class="card">
        <div class="card-header">
          <h2 class="card-title">
            <ShieldCheck :size="16" :stroke-width="1.8" />
            <span>个人信用概览与预约权限</span>
          </h2>
        </div>
        <div class="card-body" v-if="creditSummary">
          <div class="credit-hero">
            <div class="score-num" :class="{ low: creditSummary.restricted }">
              {{ creditSummary.creditScore }}
            </div>
            <div>
              <span class="badge" :class="creditSummary.restricted ? 'badge-danger' : 'badge-green'">
                {{ creditSummary.levelLabel }}
              </span>
              <p class="helper-text" style="margin-top: 6px;">
                当前权限：最多提前 {{ creditSummary.allowedAdvanceDays }} 天预约 · 单次最长 {{ creditSummary.allowedSingleHours }} 小时 · 当日上限 {{ creditSummary.allowedDailyHours }} 小时
              </p>
            </div>
          </div>

          <div class="pref-box">
            <label class="form-label">常用座位偏好标签（用于冷启动推荐）</label>
            <div style="display: flex; gap: 8px;">
              <input v-model="preferTags" class="input" placeholder="如：靠窗,电源,安静区" />
              <button class="btn btn-primary btn-sm" @click="savePreferTags">保存</button>
            </div>
          </div>

          <h4 class="sub-h4">申诉进度</h4>
          <div v-if="creditSummary.appeals && creditSummary.appeals.length" class="appeal-list">
            <div v-for="a in creditSummary.appeals" :key="a.id" class="appeal-item">
              <div class="ai-head">
                <strong>{{ a.roomName }} {{ a.seatNo }} · {{ a.reservationNo }}</strong>
                <span class="badge" :class="appealClass(a.status)">{{ appealLabel(a.status) }}</span>
              </div>
              <p class="ai-reason">申诉理由：{{ a.reason }}</p>
              <div v-if="a.reviewComment" class="ai-reply">
                审核意见：{{ a.reviewComment }}
                <span v-if="a.restorePoints > 0">（已返还 +{{ a.restorePoints }} 分）</span>
              </div>
            </div>
          </div>
          <div v-else class="helper-text">暂无违约申诉记录。</div>
        </div>
      </div>

      <div class="card">
        <div class="card-header">
          <h3 class="card-title">信用分变动明细</h3>
        </div>
        <div class="card-body">
          <div v-if="creditSummary?.logs?.length" class="table-wrap">
            <table class="data-table">
              <thead>
                <tr>
                  <th>时间</th>
                  <th>变动</th>
                  <th>变动后</th>
                  <th>说明</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="l in creditSummary.logs" :key="l.id">
                  <td style="white-space: nowrap;">{{ l.createdAt }}</td>
                  <td :style="{ color: l.changeAmount >= 0 ? 'var(--brand)' : 'var(--danger)', fontWeight: 600 }">
                    {{ l.changeAmount >= 0 ? '+' + l.changeAmount : l.changeAmount }}
                  </td>
                  <td>{{ l.balanceAfter }}</td>
                  <td>{{ l.description }}</td>
                </tr>
              </tbody>
            </table>
          </div>
          <div v-else class="empty-state">暂无信用变动流水</div>
        </div>
      </div>
    </section>

    <!-- 申诉弹窗 -->
    <div v-if="appealModal.open" class="modal-mask" @click.self="appealModal.open = false">
      <div class="modal-box">
        <div class="modal-header">
          <span>提交违约申诉 · {{ appealModal.reservation?.seatNo }}</span>
        </div>
        <div class="modal-body">
          <div class="form-group">
            <label class="form-label">违约单号</label>
            <input class="input" :value="appealModal.reservation?.reservationNo" disabled />
          </div>
          <div class="form-group">
            <label class="form-label">申诉理由（请说明客观情况，至少 6 个字）</label>
            <textarea v-model.trim="appealModal.reason" class="textarea" rows="4" placeholder="例如：实验课临时延误导致晚到几分钟..."></textarea>
          </div>
        </div>
        <div class="modal-footer">
          <button class="btn" @click="appealModal.open = false">取消</button>
          <button class="btn btn-primary" :disabled="appealModal.submitting" @click="submitAppeal">
            {{ appealModal.submitting ? '提交中...' : '提交申诉' }}
          </button>
        </div>
      </div>
    </div>

    <QrModal :open="qrModal.open" :qr-token="qrModal.token" :seat-label="qrModal.label" @close="qrModal.open = false" />
  </main>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { CalendarCheck, Clock, ShieldCheck } from 'lucide-vue-next'
import { api } from '../api/http'
import { askConfirm, authState, refreshProfile, showToast } from '../stores/auth'
import QrModal from '../components/QrModal.vue'

const tab = ref('reservations')
const statusFilter = ref('')
const loadingRes = ref(false)
const reservations = ref([])
const waitlists = ref([])
const creditSummary = ref(null)
const preferTags = ref(authState.user?.preferTags || '')

const qrModal = reactive({ open: false, token: '', label: '' })
const appealModal = reactive({ open: false, reservation: null, reason: '', submitting: false })

function fmtTime(t) { return t ? String(t).slice(0, 5) : '' }

function sourceLabel(s) {
  const m = { MANUAL: '手动选座', RECOMMEND: '智能推荐', NLP: '自然语言', WAITLIST: '候补转正' }
  return m[s] || s
}

function statusLabel(s) {
  const m = {
    PENDING_CHECKIN: '待签到', IN_USE: '使用中', TEMP_LEAVE: '暂离中',
    COMPLETED: '已完成', CANCELLED: '已取消',
    NO_SHOW_VIOLATION: '未签到违约', LEAVE_TIMEOUT_VIOLATION: '暂离超时违约'
  }
  return m[s] || s
}

function statusClass(s) {
  if (s === 'IN_USE' || s === 'COMPLETED') return 'badge-green'
  if (s === 'PENDING_CHECKIN') return 'badge-pending'
  if (s === 'TEMP_LEAVE') return 'badge-warn'
  if (s.includes('VIOLATION')) return 'badge-danger'
  return 'badge-gray'
}

function waitLabel(s) {
  const m = { WAITING: '排队中', OFFERED: '已匹配待确认', CONFIRMED: '已转正', EXPIRED: '已超时', CANCELLED: '已取消' }
  return m[s] || s
}

function waitClass(s) {
  if (s === 'OFFERED') return 'badge-pending'
  if (s === 'CONFIRMED') return 'badge-green'
  return 'badge-gray'
}

function appealLabel(s) {
  return { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回' }[s] || s
}

function appealClass(s) {
  if (s === 'APPROVED') return 'badge-green'
  if (s === 'REJECTED') return 'badge-danger'
  return 'badge-warn'
}

function openQr(r) {
  qrModal.token = r.qrToken
  qrModal.label = `${r.roomName} ${r.seatNo}`
  qrModal.open = true
}

function openAppealModal(r) {
  appealModal.reservation = r
  appealModal.reason = ''
  appealModal.open = true
}

async function loadReservations() {
  loadingRes.value = true
  try {
    const res = await api.myReservations(statusFilter.value)
    reservations.value = res.data || []
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    loadingRes.value = false
  }
}

async function loadWaitlists() {
  try {
    const res = await api.myWaitlist()
    waitlists.value = res.data || []
  } catch {
    waitlists.value = []
  }
}

async function loadCredit() {
  try {
    const res = await api.creditSummary()
    creditSummary.value = res.data
  } catch {
    creditSummary.value = null
  }
}

async function doAction(type, r) {
  try {
    if (type === 'cancel') {
      const ok = await askConfirm({ title: '确认取消预约', message: `确认取消 ${r.roomName} ${r.seatNo} 预约吗？`, danger: true })
      if (!ok) return
      await api.cancelReservation(r.id)
      showToast('已取消预约')
    } else if (type === 'checkout') {
      const ok = await askConfirm({ title: '确认签退', message: `确认签退并释放 ${r.roomName} ${r.seatNo} 座位吗？`, danger: true })
      if (!ok) return
      await api.checkOut(r.id)
      showToast('签退成功')
    } else if (type === 'checkin') {
      await api.checkIn(r.id, r.qrToken)
      showToast('签到成功')
    } else if (type === 'leave') {
      await api.tempLeave(r.id)
      showToast('已登记暂离')
    } else if (type === 'return') {
      await api.returnFromLeave(r.id)
      showToast('已返座恢复使用')
    } else if (type === 'extend') {
      await api.extendReservation(r.id, 60)
      showToast('已续约 1 小时')
    }
    await Promise.all([loadReservations(), loadCredit(), refreshProfile()])
  } catch (e) {
    showToast(e.message, 'error')
  }
}

async function submitAppeal() {
  if (appealModal.reason.length < 6) {
    showToast('请填写至少 6 个字的申诉说明', 'warn')
    return
  }
  appealModal.submitting = true
  try {
    await api.submitAppeal({ reservationId: appealModal.reservation.id, reason: appealModal.reason })
    showToast('申诉已提交，请等待管理员审核')
    appealModal.open = false
    await loadCredit()
    tab.value = 'credit'
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    appealModal.submitting = false
  }
}

async function confirmWait(id) {
  try {
    await api.confirmWaitlist(id)
    showToast('候补已转正为正式预约')
    await Promise.all([loadWaitlists(), loadReservations()])
    tab.value = 'reservations'
  } catch (e) {
    showToast(e.message, 'error')
  }
}

async function cancelWait(id) {
  try {
    await api.cancelWaitlist(id)
    showToast('已退出候补队列')
    await loadWaitlists()
  } catch (e) {
    showToast(e.message, 'error')
  }
}

async function savePreferTags() {
  try {
    await api.updatePreferences(preferTags.value)
    await refreshProfile()
    showToast('偏好标签已保存')
  } catch (e) {
    showToast(e.message, 'error')
  }
}

onMounted(async () => {
  await Promise.all([loadReservations(), loadWaitlists(), loadCredit()])
})
</script>

<style scoped>
.op-btns {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}
.credit-grid {
  display: grid;
  grid-template-columns: 1fr 1.25fr;
  gap: 16px;
}
.credit-hero {
  display: flex;
  align-items: center;
  gap: 16px;
  padding-bottom: 14px;
  border-bottom: 1px solid var(--border);
}
.score-num {
  font-size: 40px;
  font-weight: 700;
  color: var(--brand);
  line-height: 1;
}
.score-num.low {
  color: var(--danger);
}
.pref-box {
  margin-top: 14px;
  padding-bottom: 14px;
  border-bottom: 1px solid var(--border);
}
.sub-h4 {
  margin: 14px 0 8px;
  font-size: 13.5px;
}
.appeal-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.appeal-item {
  padding: 10px 12px;
  border: 1px solid var(--border);
  border-radius: 7px;
  background: #fafbf9;
}
.ai-head {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  font-size: 13px;
}
.ai-reason, .ai-reply {
  margin: 6px 0 0;
  font-size: 12.5px;
  color: var(--text-secondary);
}
.ai-reply {
  color: var(--brand);
}
@media (max-width: 900px) {
  .credit-grid {
    grid-template-columns: 1fr;
  }
}
</style>
