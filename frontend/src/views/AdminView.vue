<template>
  <main class="cmd-shell page-container">
    <div class="cmd-topbar no-print">
      <div class="cmd-tabs">
        <button class="cmd-tab" :class="{ active: tab === 'analytics' }" @click="tab = 'analytics'">今日概览</button>
        <button class="cmd-tab" :class="{ active: tab === 'usage' }" @click="tab = 'usage'">资源诊断</button>
        <button class="cmd-tab" :class="{ active: tab === 'live' }" @click="tab = 'live'">
          座位巡检 <span v-if="pendingIncidentsCount > 0" class="cmd-badge">{{ pendingIncidentsCount }}</span>
        </button>
        <button class="cmd-tab" :class="{ active: tab === 'risk' }" @click="tab = 'risk'">
          信用与申诉 <span v-if="pendingAppealsCount" class="cmd-badge">{{ pendingAppealsCount }}</span>
        </button>
        <button class="cmd-tab" :class="{active:tab==='feedback'}" @click="tab='feedback'">
          报修与反馈 <span v-if="pendingFeedbacksCount" class="cmd-badge">{{ pendingFeedbacksCount }}</span>
        </button>
        <button class="cmd-tab" :class="{ active: tab === 'system' }" @click="tab = 'system'">场馆管理</button>
      </div>
      <div class="cmd-tools">
        <router-link to="/screen" class="btn btn-primary btn-sm"><Monitor :size="13" /> 全馆实况</router-link>
        <button class="cmd-btn" :disabled="busy" @click="refreshCurrentTab"><RefreshCw :size="13" /> 刷新</button>
        <button v-if="tab === 'live'" class="cmd-btn warn" @click="runManualSweep">检查超时预约</button>
      </div>
    </div>

    <div v-if="failure" role="alert" class="load-error">{{ failure }} <button class="cmd-btn" @click="refreshCurrentTab">重新加载</button></div>
    <RoomUsage v-if="tab === 'usage'" ref="usagePanel" @inspect="inspectRoom" @locate="locateFacility" />
    <AdminOverview v-if="tab === 'analytics'" :snapshot="snapshot" :failed="!!failure" :analytics="analytics" :report="weeklyReportData" :range="rangeDays"
      :counts="{ ready: countsReady, incidents: pendingIncidentsCount, appeals: pendingAppealsCount, feedback: pendingFeedbacksCount }"
      @open="openTask" @inspect="inspectRoom" @period="changeRange" @csv="exportRoomsCsv" @markdown="exportWeeklyMarkdown" />

    <!-- Tab 2: 实时在座监控（按秒跳动计时/倒计时 + 筛选排序 + 10 分钟交接预警） + 桌面清台工单 -->
    <template v-if="tab === 'live'">
      <section class="cmd-card" style="margin-bottom: 14px;">
        <div class="cmd-card-head">
          <span>当前在座与预约</span>
          <div style="display: flex; gap: 6px; flex-wrap: wrap;">
            <input v-model.trim="liveKeyword" class="cmd-sel" aria-label="搜索学号姓名或座位" autocomplete="off" placeholder="搜索学号 / 姓名 / 座位…" style="width: 175px;" />
            <select v-model="liveRoomFilter" class="cmd-sel" aria-label="筛选房间" @change="loadLiveReservations">
              <option value="">全部房间</option>
              <option v-for="r in rooms" :key="r.id" :value="r.id">{{ r.roomName }}</option>
            </select>
            <select v-model="liveStatusFilter" class="cmd-sel" aria-label="筛选会话状态" @change="loadLiveReservations">
              <option value="">所有状态</option>
              <option value="IN_USE">使用中</option>
              <option value="TEMP_LEAVE">暂离中</option>
              <option value="PENDING_CHECKIN">待扫码</option>
            </select>
          </div>
        </div>
        <div class="table-wrap">
          <table class="cmd-table">
            <thead>
              <tr>
                <th class="th-sort" role="button" tabindex="0" @click="toggleLiveSort('seat')" @keydown.enter.prevent="toggleLiveSort('seat')" @keydown.space.prevent="toggleLiveSort('seat')">房间/座位 {{ sortIcon('seat') }}</th>
                <th>学生</th>
                <th class="th-sort" role="button" tabindex="0" @click="toggleLiveSort('start')" @keydown.enter.prevent="toggleLiveSort('start')" @keydown.space.prevent="toggleLiveSort('start')">时段 {{ sortIcon('start') }}</th>
                <th class="th-sort" role="button" tabindex="0" @click="toggleLiveSort('status')" @keydown.enter.prevent="toggleLiveSort('status')" @keydown.space.prevent="toggleLiveSort('status')">状态 {{ sortIcon('status') }}</th>
                <th class="th-sort" role="button" tabindex="0" @click="toggleLiveSort('rem')" @keydown.enter.prevent="toggleLiveSort('rem')" @keydown.space.prevent="toggleLiveSort('rem')">已学/倒计时 {{ sortIcon('rem') }}</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="r in sortedFilteredLiveList" :key="r.id" :class="{ 'live-alert-row': isLiveRowAlert(r) }">
                <td><strong>{{ r.roomCode }}-{{ r.seatNo }}</strong></td>
                <td>{{ r.userName }} <small>{{ r.studentNo }}</small></td>
                <td>{{ fmtTime(r.startTime) }}–{{ fmtTime(r.endTime) }}</td>
                <td><span class="cmd-pill" :class="r.status.toLowerCase()">{{ liveStatusLabel(r.status) }}</span></td>
                <td class="mono-sec" :class="{ 'alert-sec': isLiveRowAlert(r) }">{{ liveCountdownText(r) }}</td>
                <td>
                  <button class="cmd-btn" @click="forceRelease(r, false)">释放</button>
                  <button class="cmd-btn danger" @click="forceRelease(r, true)">清台扣12分</button>
                </td>
              </tr>
              <tr v-if="!sortedFilteredLiveList.length">
                <td colspan="6" class="cmd-empty">暂无符合条件的预约</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <section id="incidents" tabindex="-1" class="cmd-card">
        <div class="cmd-card-head"><span>清台工单</span></div>
        <div class="table-wrap">
          <table class="cmd-table">
            <thead><tr><th>工单</th><th>座位/上报人</th><th>现场与改派</th><th>上一位使用者</th><th>状态</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-if="!incidents.length"><td colspan="6" class="cmd-empty">暂无清台工单</td></tr>
              <tr v-for="inc in incidents" :key="inc.id">
                <td><code>{{ inc.incidentNo }}</code></td>
                <td>{{ inc.roomCode }}-{{ inc.seatNo }} · {{ inc.reporterName }}</td>
                <td>{{ inc.description }} <span v-if="inc.reassignedSeatNo" class="ok">(已改派 {{ inc.reassignedSeatNo }})</span></td>
                <td>{{ inc.suspectUserName || '无' }}</td>
                <td>{{ { PENDING: '待处理', RESOLVED: '已处理', DISMISSED: '已核销', CONFIRMED: '已确认', REJECTED: '已驳回' }[inc.status] || inc.status }}</td>
                <td>
                  <template v-if="inc.status === 'PENDING'">
                    <button v-if="inc.suspectUserId" class="cmd-btn danger" @click="handleIncident(inc, true, true)">清台扣12分</button>
                    <button class="cmd-btn" @click="handleIncident(inc, true, false)">仅清台</button>
                    <button class="cmd-btn" @click="handleIncident(inc, false, false)">核销</button>
                  </template>
                  <span v-else>{{ inc.handleNote }}</span>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>

    <!-- Tab 3: 异常·申诉·信用 -->
    <template v-if="tab === 'risk'">
      <section id="appeals" tabindex="-1" class="cmd-card" style="margin-bottom: 14px;">
        <div class="cmd-card-head"><span>违约申诉审核</span></div>
        <div class="table-wrap">
          <table class="cmd-table">
            <thead><tr><th>申请人</th><th>预约</th><th>理由</th><th>状态</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-if="!appeals.length"><td colspan="5" class="cmd-empty">暂无申诉记录</td></tr>
              <tr v-for="ap in appeals" :key="ap.id">
                <td>{{ ap.userName }}</td><td>{{ ap.reservationNo }}</td><td>{{ ap.reason }}</td><td>{{ { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回' }[ap.status] || ap.status }}</td>
                <td v-if="ap.status === 'PENDING'">
                  <button class="cmd-btn" @click="reviewAppeal(ap, true)">通过返分</button>
                  <button class="cmd-btn danger" @click="reviewAppeal(ap, false)">驳回</button>
                </td>
                <td v-else>{{ ap.reviewComment }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>
    <section v-if="tab==='feedback'" id="feedback" tabindex="-1" class="cmd-card">
      <div class="cmd-card-head"><span>报修与反馈 · {{ pendingFeedbacksCount }} 件待跟进</span>
        <div class="fb-filters"><button v-for="f in feedbackFilters" :key="f.value" type="button" class="cmd-btn" :aria-pressed="feedbackFilter===f.value" @click="feedbackFilter=f.value">{{ f.label }} {{ f.count }}</button></div>
      </div>
      <article v-for="fb in shownFeedback" :key="fb.id" class="fb-work">
        <div class="fb-place">
          <span class="cmd-pill" :class="fbPillClass(fb.status)">{{ fbStatusLabel(fb.status) }}</span> {{ feedbackCatLabel(fb.category) }}
          <strong>{{ fb.roomName || '全馆' }} {{ fb.seatNo || '' }}</strong>
          <span v-if="fb.seatId">{{ fb.deviceStatus==='MAINTENANCE' ? (fb.repairHeld ? '报修封座' : '手动停用') : fb.committed ? '已有预约或候补保留' : '未封座' }}</span>
        </div>
        <div class="fb-detail"><strong>{{ fb.title }}</strong><p>{{ fb.content }}</p>
          <small>{{ fb.userName }} · {{ fb.createdAt }} · {{ fb.feedbackNo }}</small>
          <p v-if="fb.adminReply" class="fb-last">{{ fb.handledAt }} · {{ fb.adminReply }}</p>
        </div>
        <div class="fb-actions">
          <button v-if="fb.status!=='RESOLVED'" class="cmd-btn" @click="openReplyModal(fb)">{{ fb.status==='PENDING' ? '受理工单' : '更新进度' }}</button>
          <button v-if="fb.seatId" class="cmd-btn" @click="locateFacility(fb.roomId,fb.seatId)">定位座位</button>
        </div>
      </article>
      <div v-if="!shownFeedback.length" class="cmd-empty">此分类暂无工单</div>
    </section>
    <template v-if="tab === 'risk'">
      <section class="cmd-card">
        <div class="cmd-card-head"><span>学生信用分管理</span></div>
        <div class="table-wrap">
          <table class="cmd-table">
            <thead><tr><th>姓名/学号</th><th>信用分</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-for="u in students" :key="u.id">
                <td>{{ u.realName }} ({{ u.studentNo }})</td><td><strong>{{ u.creditScore }}</strong></td>
                <td>
                  <button class="cmd-btn" @click="quickAdjustCredit(u.id, u.realName, 5)">+5</button>
                  <button class="cmd-btn danger" @click="quickAdjustCredit(u.id, u.realName, -5)">-5</button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>

    <!-- Tab 4: 座位设施在线编辑 + 整间自习室二维码贴纸 A4 打印排版 + 规则 -->
    <template v-if="tab === 'system'">
      <section class="cmd-card no-print" style="margin-bottom: 14px;">
        <div class="cmd-card-head">
          <span>座位设施与桌贴</span>
          <div style="display: flex; gap: 8px; align-items: center;">
            <select v-model="manageRoomId" class="cmd-sel" aria-label="管理房间" @change="targetSeat=null; loadManageSeats()">
              <option v-for="r in rooms" :key="r.id" :value="r.id">{{ r.roomName }}</option>
            </select>
            <button class="cmd-btn" :disabled="!stickersReady" @click="printStickerSheet"><Printer :size="13" /> 打印整室桌贴</button>
          </div>
        </div>
        <div style="padding:0 15px"><PhoneLink /><p v-if="phone.origin" class="helper-text">桌贴使用当前局域网地址。更换网络后请重新打印，扫码时需保持手机连接开启。</p></div>
        <div class="facility-grid">
          <div v-for="s in manageSeats" :key="s.id" class="fac-card" :class="{ located: targetSeat === s.id }" tabindex="-1">
            <div class="fac-top">
              <strong>{{ s.seatNo }}</strong>
              <button class="cmd-btn" :class="{ danger: s.deviceStatus === 'AVAILABLE' }" @click="toggleSeatMaint(s)">
                {{ s.deviceStatus === 'AVAILABLE' ? '封座' : '开放' }}
              </button>
            </div>
            <span v-if="s.repairStatus" class="fb-facility">{{ s.repairStatus==='PENDING' ? '报修待核查' : '报修处理中' }}</span>
            <div class="fac-switches">
              <label><input type="checkbox" :checked="s.hasWindow" @change="toggleFacility(s, 'hasWindow', $event.target.checked)" /> 靠窗</label>
              <label><input type="checkbox" :checked="s.hasPower" @change="toggleFacility(s, 'hasPower', $event.target.checked)" /> 电源</label>
              <label><input type="checkbox" :checked="s.hasLamp" @change="toggleFacility(s, 'hasLamp', $event.target.checked)" /> 台灯</label>
            </div>
            <div class="fac-qr">{{ s.qrToken }}</div>
          </div>
        </div>
      </section>

      <section class="cmd-card no-print">
        <div class="cmd-card-head"><span>预约与信用规则</span></div>
        <div class="table-wrap">
          <table class="cmd-table">
            <thead><tr><th>规则</th><th>阈值</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-for="rc in rules" :key="rc.configKey">
                <td>{{ rc.configLabel }}</td>
                <td><input v-model="rc.configValue" class="cmd-sel" :disabled="!isSuper" style="width: 90px;" /></td>
                <td><button v-if="isSuper" class="cmd-btn" @click="saveRule(rc)">保存</button><span v-else>只读</span></td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <!-- 一键打印排版页（屏幕隐藏，打印时展开 A4 网格） -->
      <section v-if="stickersReady" class="print-sheet">
        <h2>{{ currentManageRoomName }} · 书桌二维码贴纸排版</h2>
        <div class="sticker-grid">
          <div v-for="s in manageSeats" :key="'p-' + s.id" class="sticker-cell">
            <img v-if="stickerUrls[s.qrToken]" :src="stickerUrls[s.qrToken]" alt="QR" />
            <div class="sc-no">{{ currentManageRoomCode }} · {{ s.seatNo }}</div>
            <div class="sc-tok">{{ s.qrToken }}</div>
          </div>
        </div>
      </section>
    </template>
    <!-- 管理员回复反馈弹窗 -->
    <div v-if="replyModal.open" class="modal-mask" role="dialog" aria-modal="true" aria-label="回复学生反馈" @click.self="replyModal.open = false">
      <div class="modal-box">
        <div class="modal-header">
          <span>回复反馈 · {{ replyModal.item?.feedbackNo }}</span>
          <button class="btn btn-sm" @click="replyModal.open = false">关闭</button>
        </div>
        <div class="modal-body">
          <div style="margin-bottom: 10px; font-size: 13px; color: var(--text-secondary);">
            <strong>{{ replyModal.item?.title }}</strong>：{{ replyModal.item?.content }}
          </div>
          <div class="form-group">
            <label class="form-label" for="fb-status-sel">处理状态</label>
            <select id="fb-status-sel" v-model="replyModal.status" class="select" @change="replyModal.changeSeat=false">
              <option value="PROCESSING">处理中（已受理跟进）</option>
              <option value="RESOLVED">已办结</option>
            </select>
          </div>
          <div class="form-group">
            <div v-if="replyModal.item?.seatId" class="fb-decision">
              <strong>{{ replyModal.item.roomName }} · {{ replyModal.item.seatNo }}</strong>
              <p>{{ decision.hint }}</p>
              <label v-if="decision.action"><input type="checkbox" v-model="replyModal.changeSeat" /> {{ decision.label }}</label>
            </div>
            <label class="form-label" for="fb-reply-txt">答复内容（将实时推送站内消息给学生）</label>
            <textarea id="fb-reply-txt" maxlength="500" v-model.trim="replyModal.replyText" class="textarea" rows="3" placeholder="请输入处理结果或预计完成时间…"></textarea>
          </div>
        </div>
        <div class="modal-footer">
          <button class="btn" @click="replyModal.open = false">取消</button>
          <button class="btn btn-primary" :disabled="replyModal.busy" @click="submitFeedbackReply">
            {{ replyModal.busy ? '发送中…' : replyModal.changeSeat && decision.action ? decision.label+'并通知' : '仅保存进度并通知' }}
          </button>
        </div>
      </div>
    </div>
  </main>
</template>

<script setup>
import PhoneLink from '../components/PhoneLink.vue'
import { phone, seatLink, refreshPhone } from '../stores/phone'

import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import RoomUsage from '../components/RoomUsage.vue'
import AdminOverview from '../components/AdminOverview.vue'
import QRCode from 'qrcode'
import { RefreshCw, Printer, Monitor } from 'lucide-vue-next'
import { api } from '../api/http'
import { askConfirm, isSuperAdmin, showToast } from '../stores/auth'
import { liveDate, realtimeState } from '../stores/realtime'

const tab = ref('analytics')
const usagePanel = ref(null)
const targetSeat = ref(null)
function locateFacility(roomId,seatId) {
  targetSeat.value=seatId
  manageRoomId.value=roomId
  manageSeats.value=[]
  tab.value='system'
}
const rangeDays = ref(30)
const isSuper = computed(() => isSuperAdmin())

const analytics = ref(null)
const snapshot = computed(() => realtimeState.snapshot || { hourlyCompare: [], roomWaterLevels: [] })
const syncedNowMs = computed(() => realtimeState.nowMs + realtimeState.serverOffsetMs)
const countsReady = ref(false)
const busy = ref(false)
const failure = ref('')
let updateTimer, pollTimer, periodRequest = 0, liveRequest = 0

const appeals = ref([])
const feedbacks = ref([])
const replyModal=reactive({open:false,item:null,status:'PROCESSING',replyText:'',busy:false,changeSeat:false})
const feedbackFilter=ref('')
const feedbackFilters=computed(()=>['','PENDING','PROCESSING','RESOLVED'].map(value=>({value,label:value ? fbStatusLabel(value) : '全部',count:feedbacks.value.filter(f=>!value || f.status===value).length})))
const shownFeedback=computed(()=>feedbacks.value.filter(f=>!feedbackFilter.value || f.status===feedbackFilter.value))
const decision=computed(()=>{
  const f=replyModal.item
  if(!f?.seatId) return {}
  if(replyModal.status==='PROCESSING') {
    if(f.deviceStatus!=='AVAILABLE') return {hint:'此座已停用，本次仅更新处理进度。'}
    if(f.committed) return {hint:'已有有效预约或候补保留，可先受理核查，暂不能封座。'}
    return {action:'HOLD',label:'同时封座检修',hint:'当前未封座。勾选后将暂停此座的新预约。'}
  }
  if(f.deviceStatus==='AVAILABLE') return {hint:'此座未封座，办结后保持原状态。'}
  if(!f.repairHeld) return {hint:'此座由场馆单独停用，办结后仍保持关闭。'}
  if(f.otherRepairs) return {hint:'同座另有 '+f.otherRepairs+' 件报修待处理，暂不开放。'}
  return {action:'REOPEN',label:'同时恢复开放',hint:'确认设备修复后，可勾选恢复预约。未勾选将继续封座。'}
})
const incidents = ref([])
const liveList = ref([])
const liveKeyword = ref('')
const liveRoomFilter = ref('')
const liveStatusFilter = ref('')
const liveSortKey = ref('start')
const liveSortAsc = ref(true)
const students = ref([])
const rooms = ref([])
const manageRoomId = ref(null)
const manageSeats = ref([])
const stickerUrls = ref({})
const rules = ref([])
const weeklyReportData = ref(null)

const pendingAppealsCount = computed(() => appeals.value.filter((a) => a.status === 'PENDING').length)
const pendingFeedbacksCount = computed(() => feedbacks.value.filter((f) => f.status !== 'RESOLVED').length)
const pendingIncidentsCount = computed(() => incidents.value.filter((i) => i.status === 'PENDING').length)
const currentManageRoom = computed(() => rooms.value.find((r) => r.id === manageRoomId.value))
const currentManageRoomName = computed(() => currentManageRoom.value?.roomName || '自习室')
const currentManageRoomCode = computed(() => currentManageRoom.value?.roomCode || '')

function fmtTime(t) { return t ? String(t).slice(0, 5) : '' }
function liveStatusLabel(s) { return { IN_USE: '在座', TEMP_LEAVE: '暂离', PENDING_CHECKIN: '待签' }[s] || s }

function liveRemainingSec(r) {
  if (r.status === 'IN_USE') {
    const endDt = new Date(`${r.reserveDate}T${fmtTime(r.endTime)}:00`).getTime()
    return Math.floor((endDt - syncedNowMs.value) / 1000)
  }
  if (r.status === 'TEMP_LEAVE' && r.leaveDeadline) {
    return Math.floor((new Date(String(r.leaveDeadline).replace(' ', 'T')).getTime() - syncedNowMs.value) / 1000)
  }
  if (r.checkinDeadline) {
    return Math.floor((new Date(String(r.checkinDeadline).replace(' ', 'T')).getTime() - syncedNowMs.value) / 1000)
  }
  return 999999
}

function pendingCheckinOpenMs(r) {
  if (!r || !r.reserveDate || !r.startTime) return NaN
  const adv = Number(window.__CAMPUS_PULSE__?.checkinAdvanceMinutes ?? 10)
  const startMs = new Date(`${r.reserveDate}T${fmtTime(r.startTime)}:00`).getTime()
  return isNaN(startMs) ? NaN : startMs - adv * 60000
}

function fmtMonthDayTime(ms) {
  const d = new Date(ms)
  return `${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
}

function isLiveRowAlert(r) {
  if (r.status === 'PENDING_CHECKIN') {
    const openMs = pendingCheckinOpenMs(r)
    if (!isNaN(openMs) && syncedNowMs.value < openMs) return false
  }
  return liveRemainingSec(r) <= 600
}

function toggleLiveSort(key) {
  if (liveSortKey.value === key) {
    liveSortAsc.value = !liveSortAsc.value
  } else {
    liveSortKey.value = key
    liveSortAsc.value = true
  }
}

function sortIcon(key) {
  if (liveSortKey.value !== key) return '↕'
  return liveSortAsc.value ? '↑' : '↓'
}

const sortedFilteredLiveList = computed(() => {
  const kw = liveKeyword.value.toLowerCase()
  const filtered = liveList.value.filter((r) => {
    if (!kw) return true
    return `${r.roomCode}-${r.seatNo} ${r.userName} ${r.studentNo}`.toLowerCase().includes(kw)
  })
  const dir = liveSortAsc.value ? 1 : -1
  return [...filtered].sort((a, b) => {
    if (liveSortKey.value === 'seat') return `${a.roomCode}-${a.seatNo}`.localeCompare(`${b.roomCode}-${b.seatNo}`) * dir
    if (liveSortKey.value === 'status') return String(a.status).localeCompare(String(b.status)) * dir
    if (liveSortKey.value === 'rem') return (liveRemainingSec(a) - liveRemainingSec(b)) * dir
    return `${a.reserveDate} ${a.startTime}`.localeCompare(`${b.reserveDate} ${b.startTime}`) * dir
  })
})

function liveCountdownText(r) {
  const fmtSpan = (sec) => {
    const s = Math.max(0, Math.floor(sec))
    return `${String(Math.floor(s / 3600)).padStart(2, '0')}:${String(Math.floor((s % 3600) / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`
  }
  const rem = liveRemainingSec(r)
  if (r.status === 'IN_USE') {
    const base = r.checkinTime ? String(r.checkinTime).replace(' ', 'T') : `${r.reserveDate}T${fmtTime(r.startTime)}:00`
    const elapsed = (syncedNowMs.value - new Date(base).getTime()) / 1000
    if (rem <= 0) return `已学 ${fmtSpan(elapsed)} / 交接超时`
    if (rem <= 600) return `已学 ${fmtSpan(elapsed)} / 交接预警 ${fmtSpan(rem)}`
    return `已学 ${fmtSpan(elapsed)} / 余 ${fmtSpan(rem)}`
  }
  if (r.status === 'TEMP_LEAVE') {
    return rem <= 0 ? '暂离超时待释放' : `返座倒计时 ${fmtSpan(rem)}`
  }
  if (r.status === 'PENDING_CHECKIN') {
    const openMs = pendingCheckinOpenMs(r)
    if (!isNaN(openMs) && syncedNowMs.value < openMs) {
      return `未开放 · ${fmtMonthDayTime(openMs)} 启签`
    }
  }
  if (r.checkinDeadline) {
    return rem <= 0 ? '签到已超截止' : `签到倒计时 ${fmtSpan(rem)}`
  }
  return '-'
}

async function loadSnapshot() {
  const { data } = await api.streamSnapshot()
  if (data?.snapshot && data.snapshot.serverEpochMs >= (snapshot.value.serverEpochMs || 0)) {
    realtimeState.snapshot = data.snapshot
    if (Array.isArray(data.recentFeed)) realtimeState.liveFeed = data.recentFeed
  }
}

async function loadStats(includeReport = true) {
  const days = rangeDays.value
  const request = ++periodRequest
  const stats = api.analytics(days).then(res => {
    if (request === periodRequest) analytics.value = res.data
  })
  const report = includeReport ? api.weeklyReport(days).then(res => {
    if (request === periodRequest) weeklyReportData.value = res.data
  }).catch(() => { if (request === periodRequest) { weeklyReportData.value = null; failure.value = '分析报告暂时无法生成，统计数据仍可查看' } }) : null
  await Promise.all([stats, report])
}
async function changeRange(d) {
  if (d === rangeDays.value && analytics.value) return
  rangeDays.value = d
  failure.value = ''
  weeklyReportData.value = null
  analytics.value = null
  try { await loadStats() } catch { failure.value = '统计数据暂时无法加载' }
}
async function loadIncidents() { const res = await api.allIncidents(''); incidents.value = res.data || [] }
async function loadLiveReservations() {
  const request = ++liveRequest
  try {
    const res = await api.liveReservations({ roomId: liveRoomFilter.value || '', status: liveStatusFilter.value || '' })
    if (request === liveRequest) liveList.value = res.data || []
  } catch { if (request === liveRequest) failure.value = '巡检记录暂时无法加载' }
}
async function loadRiskData() {
  const [a2, uRes, fbRes] = await Promise.all([api.allAppeals(), api.listUsers({ role: 'STUDENT' }), api.adminFeedbacks()])
  appeals.value = a2.data || []
  students.value = uRes.data || []
  feedbacks.value = fbRes.data || []
}

function feedbackCatLabel(c) { return { FACILITY: '设施报修', ENVIRONMENT: '静音环境', SUGGESTION: '功能建议' }[c] || c }
function fbStatusLabel(s) { return { PENDING: '待受理', PROCESSING: '处理中', RESOLVED: '已办结' }[s] || s }
function fbPillClass(s) { return s === 'RESOLVED' ? 'in_use' : (s === 'PROCESSING' ? 'temp_leave' : 'pending_checkin') }

function openReplyModal(fb) {
  replyModal.item = fb
  replyModal.status='PROCESSING'
  replyModal.changeSeat=false
  replyModal.replyText=''
  replyModal.open = true
}

async function submitFeedbackReply() {
  if (!replyModal.item || replyModal.busy) return
  const seatAction=replyModal.changeSeat && decision.value.action || 'NONE'
  if(seatAction!=='NONE' && !replyModal.replyText) return showToast('请填写现场核查情况或维修结果','warn')
  replyModal.busy = true
  try {
    await api.replyFeedback(replyModal.item.id, { status:replyModal.status,adminReply:replyModal.replyText,seatAction,expectedStatus:replyModal.item.status })
    showToast('回复已保存并推送给学生')
    replyModal.open = false
    await Promise.all([loadRiskData(),loadSnapshot()])
  } catch (e) {
    showToast(e.message, 'error')
    await loadRiskData().catch(()=>{})
    const current=feedbacks.value.find(f=>f.id===replyModal.item.id)
    if(!current || current.status==='RESOLVED') replyModal.open=false
    else { replyModal.item=current; replyModal.changeSeat=false }
  } finally {
    replyModal.busy = false
  }
}

let seatRequest = 0
async function loadManageSeats() {
  const room = manageRoomId.value
  const key = ++seatRequest
  if (!room) { manageSeats.value=[]; return }
  if (String(manageSeats.value[0]?.roomId)!==String(room)) manageSeats.value=[]
  const res = await api.getSeatMap(room)
  if (key===seatRequest && room===manageRoomId.value) manageSeats.value = res.data.seats || []
}
const stickersReady=computed(()=>Boolean(phone.origin && manageSeats.value.length && manageSeats.value.every(s=>stickerUrls.value[s.qrToken])))
watch([manageSeats,()=>phone.origin],async ([seats,origin],_,cleanup)=>{
  stickerUrls.value={}
  if(!origin || !seats.length)return
  let stale=false
  cleanup(()=>{stale=true})
  const map={}
  try {
    for (const s of seats) {
      if(stale)return
      map[s.qrToken]=await QRCode.toDataURL(seatLink(origin,s.qrToken),{width:280,margin:4,errorCorrectionLevel:'M'})
    }
    if(!stale)stickerUrls.value=map
  }catch{if(!stale)showToast('桌贴生成失败，请重新选择自习室','error')}
})
async function printStickerSheet() {
  const previous=phone.origin
  await refreshPhone()
  await nextTick()
  if(!stickersReady.value || previous!==phone.origin)return showToast('连接有变化，请核对新地址后重试','error')
  window.print()
}

async function toggleFacility(s, key, val) {
  try {
    await api.updateSeatFacilities(s.id, { [key]: val })
    s[key] = val
    showToast(`已更新 ${s.seatNo} 设施`)
  } catch (e) { showToast(e.message, 'error') }
}

async function toggleSeatMaint(s) {
  const next = s.deviceStatus === 'AVAILABLE' ? 'MAINTENANCE' : 'AVAILABLE'
  if(!await askConfirm({title:next==='AVAILABLE'?'恢复开放':'封座检修',message:'请确认调整 '+s.seatNo+' 座的预约状态。',danger:next==='MAINTENANCE'})) return
  try { await api.updateSeatStatus(s.id,next) } catch(e) { showToast(e.message,'error'); await loadManageSeats(); return }
  showToast(`已更新 ${s.seatNo} 状态`)
  await loadManageSeats()
}

async function handleIncident(inc, confirmViolation, deductCredit) {
  if (!await askConfirm({ title: '确认清台操作', message: `处理工单 ${inc.incidentNo}？`, danger: deductCredit })) return
  await api.resolveIncident(inc.id, { confirmViolation, deductCredit })
  showToast('清台工单已处理')
  await Promise.all([loadIncidents(), loadSnapshot(), loadRiskData()])
}

async function forceRelease(r, deductPenalty) {
  if (!await askConfirm({ title: '确认强制释放', message: `释放 ${r.seatNo} 座？`, danger: true })) return
  await api.forceReleaseReservation(r.id, { deductPenalty })
  showToast('已释放座位')
  await Promise.all([loadLiveReservations(), loadSnapshot()])
}

async function reviewAppeal(ap, approve) { await api.reviewAppeal(ap.id, { approve, comment: approve ? '审核通过返分' : '核查维持原判' }); showToast('申诉已审核'); await loadRiskData() }
async function quickAdjustCredit(id, name, delta) { await api.adjustUserCredit(id, { delta, description: '馆员调整' }); showToast(`已调整 ${name}`); await loadRiskData() }
async function saveRule(rc) { await api.updateRule(rc.configKey, rc.configValue); showToast('规则已保存') }
async function runManualSweep() { const res = await api.manualSweep(); showToast(res.msg); await refreshCurrentTab() }

function exportRoomsCsv() {
  const rs = analytics.value?.roomStats || []
  const lines = ['房间,容量,预约单数,预约总时长（小时）', ...rs.map((r) => `${r.roomCode},${r.capacity},${r.totalCount},${r.totalHours}`)]
  const blob = new Blob(['\uFEFF' + lines.join('\n')], { type: 'text/csv;charset=utf-8' })
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = `近${rangeDays.value}天空间调度统计.csv`; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 1000)
}
function exportWeeklyMarkdown() {
  if (!weeklyReportData.value?.markdownExport) return
  const blob = new Blob([weeklyReportData.value.markdownExport], { type: 'text/markdown;charset=utf-8' })
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = `近${rangeDays.value}天分析报告.md`; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 1000)
}

async function loadTasks() {
  await Promise.all([loadIncidents(), loadRiskData()])
  countsReady.value = true
}
async function loadRooms() {
  const res = await api.listRooms({ includeClosed: true })
  rooms.value = res.data || []
  if (!manageRoomId.value && rooms.value.length) manageRoomId.value = rooms.value[0].id
}
async function loadSystem() {
  if (!rooms.value.length) await loadRooms()
  const r = await api.listRules()
  rules.value = r.data || []
  await loadManageSeats()
}
async function refreshCurrentTab() {
  if (busy.value) return
  busy.value = true
  failure.value = ''
  try {
    if (tab.value === 'usage') {
      await usagePanel.value?.load()
      return
    }
    const jobs = [loadSnapshot(), loadTasks(), loadStats()]
    if (!rooms.value.length) jobs.push(loadRooms())
    if (tab.value === 'live') jobs.push(loadLiveReservations())
    if (tab.value === 'system') jobs.push(loadSystem())
    await Promise.all(jobs)
  } catch { failure.value = '部分数据加载失败，请重试' }
  finally { busy.value = false }
}
function inspectRoom(id) {
  liveRoomFilter.value = id
  liveKeyword.value = ''
  liveStatusFilter.value = ''
  liveList.value = []
  tab.value = 'live'
  window.scrollTo(0, 0)
}
async function openTask(id) {
  if (id === 'incidents') inspectRoom('')
  else if(id==='feedback') {feedbackFilter.value='';tab.value='feedback'}
  else tab.value = 'risk'
  await nextTick()
  const el = document.getElementById(id)
  el?.focus({ preventScroll: true })
  el?.scrollIntoView({ block: 'start' })
}
async function syncActivity() {
  if (document.hidden) return
  try {
    const jobs = [loadTasks()]
    if (!realtimeState.sseConnected) jobs.push(loadSnapshot())
    if (tab.value === 'live') jobs.push(loadLiveReservations())
    if (tab.value === 'analytics' && !busy.value) jobs.push(loadStats(!weeklyReportData.value))
    await Promise.all(jobs)
  } catch { failure.value = '最新数据暂时无法同步' }
}
function onActivity() { clearTimeout(updateTimer); updateTimer = setTimeout(syncActivity, 350) }
watch(tab, async val => {
  try {
    if (val === 'live') await Promise.all([loadLiveReservations(), loadIncidents()])
    if (val === 'risk' || val==='feedback') await loadRiskData()
    if (val !== 'system') targetSeat.value=null
    if (val === 'system') {
      await loadSystem()
      if (targetSeat.value != null && tab.value === 'system') {
        await nextTick()
        const card = document.querySelector('.fac-card.located')
        if (card) {
          card.focus({preventScroll:true})
          card.scrollIntoView({block:'center'})
        } else showToast('座位状态已变化，请刷新诊断数据')
      }
    }
    if (val === 'analytics') await refreshCurrentTab()
  } catch { failure.value = '页面加载失败，请重试' }
})
watch(liveDate, refreshCurrentTab)
onMounted(() => {
  refreshCurrentTab()
  window.addEventListener('campus-sse-event', onActivity)
  document.addEventListener('visibilitychange', onActivity)
  pollTimer = setInterval(() => { if (!document.hidden && !busy.value) {
    if (realtimeState.sseConnected) loadSnapshot().catch(() => { failure.value = '实时数据更新失败' })
    if (realtimeState.sseConnected) loadTasks().catch(() => { failure.value = '待办更新失败' })
    else onActivity()
  } }, 60000)
})
onBeforeUnmount(() => {
  clearTimeout(updateTimer); clearInterval(pollTimer)
  window.removeEventListener('campus-sse-event', onActivity)
  document.removeEventListener('visibilitychange', onActivity)
})
</script>

<style scoped>
.fb-filters,.fb-actions { display:flex; gap:6px; flex-wrap:wrap; }
.fb-filters [aria-pressed=true],.fb-actions button:first-child { background:var(--brand-soft); color:var(--brand); border-color:var(--brand); }
.fb-work { display:grid; grid-template-columns:minmax(170px,1fr) minmax(0,3fr) auto; gap:20px; align-items:center; border-bottom:1px solid var(--border); padding:18px; font-size:13px; line-height:1.65; }
.fb-work:last-child { border:0; }
.fb-place,.fb-detail small { color:var(--text-secondary); font-size:12px; }
.fb-place strong,.fb-detail strong { display:block; color:var(--text-primary); font-size:14px; }
.fb-place strong { margin-top:6px; }
.fb-detail,.fb-decision { overflow-wrap:anywhere; }
.fb-detail p,.fb-decision p { margin:4px 0; }
.fb-last { color:var(--brand); }
.fb-decision { margin:0 0 14px; background:var(--bg-hover); padding:12px; border-radius:6px; font-size:13px; line-height:1.6; }
.fb-decision label,.fb-facility { color:var(--warn); font-weight:650; }
@media(max-width:850px){.fb-work {grid-template-columns:minmax(0,1fr);gap:10px;padding:14px}.fb-actions button{flex:1;justify-content:center}.fb-filters .cmd-btn{font-size:12px;padding:6px}}
.cmd-shell { min-width: 0; color: var(--text-primary); }
.cmd-topbar, .cmd-tabs, .cmd-tools, .cmd-card-head { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.cmd-topbar { justify-content: space-between; border-bottom: 1px solid var(--border-strong); padding-bottom: 12px; margin-bottom: 15px; }
.cmd-tab { background: transparent; border: none; border-radius: 5px; padding: 8px 14px; color: var(--text-secondary); cursor: pointer; font-size: 14px; }
.cmd-tab.active, .cmd-tab:hover { background: var(--brand-soft); color: var(--brand); }
.cmd-tab.active { font-weight: 650; }
.cmd-badge { color: var(--danger); font-weight: 700; font-size: 12px; margin-left: 4px; }
.cmd-btn, .cmd-sel { display: inline-flex; gap: 5px; align-items: center; padding: 6px 10px; color: var(--text-primary); background: var(--bg-card); border: 1px solid var(--border-strong); border-radius: 5px; font-size: 13px; }
.cmd-btn { cursor: pointer; white-space: nowrap; }
.cmd-btn:hover { color: var(--brand); border-color: var(--brand); }
.cmd-btn:disabled { opacity: .6; cursor: wait; }
.cmd-btn.danger { background: var(--danger-soft); color: var(--danger); border-color: transparent; }
.cmd-btn.danger:hover { border-color: var(--danger); }
.cmd-btn.warn, .cmd-pill.temp_leave, .load-error { background: var(--warn-soft); color: var(--warn); }
.load-error { padding: 10px; margin-bottom: 12px; }
.th-sort { cursor: pointer; user-select: none; }
.th-sort:hover, .ok { color: var(--brand); }
.live-alert-row { background: var(--warn-soft); }
.alert-sec { color: var(--danger) !important; font-weight: 650; }
.cmd-empty { padding: 24px; color: var(--text-secondary); }
.cmd-card { border-radius: var(--radius-md); border: 1px solid var(--border); background: var(--bg-card); overflow: hidden; scroll-margin-top: 70px; }
.cmd-card:focus { outline: 2px solid var(--brand); outline-offset: 2px; }
.cmd-card-head { padding: 14px 18px; border-bottom: 1px solid var(--border); justify-content: space-between; font-size: 15px; font-weight: 650; }
.cmd-card-head > div { flex-wrap: wrap; }
.table-wrap { overflow-x: auto; }
.cmd-table { width: 100%; border-collapse: collapse; font-size: 13px; }
.cmd-table th, .cmd-table td { padding: 11px 15px; text-align: left; border-bottom: 1px solid var(--border); }
.cmd-table th { background: var(--bg-hover); color: var(--text-secondary); white-space: nowrap; }
.cmd-table .cmd-empty { text-align: center; }
.cmd-table tr:last-child td { border-bottom: 0; }
.cmd-table td:last-child { white-space: nowrap; }
.cmd-table td button + button { margin-left: 5px; }
.cmd-pill { padding: 2px 5px; border-radius: 3px; font-weight: 600; white-space: nowrap; }
.cmd-pill.in_use { background: var(--brand-soft); color: var(--brand); }
.cmd-pill.pending_checkin { background: var(--mine-soft); color: var(--mine); }
.mono-sec { font-variant-numeric: tabular-nums; color: var(--mine); }
.facility-grid { padding: 15px; display: grid; grid-template-columns: repeat(auto-fit, minmax(215px, 1fr)); gap: 12px; }
.fac-card { background: var(--bg-hover); border: 1px solid var(--border); border-radius: 6px; padding: 12px; display: flex; flex-direction: column; gap: 8px; }
.fac-card.located { outline:2px solid var(--brand); background:var(--brand-soft); }
.fac-card.located strong::after { content:' · 已定位'; color:var(--brand); font-size:12px; }
.fac-top { display: flex; justify-content: space-between; align-items: center; }
.fac-switches { display: flex; flex-wrap: wrap; gap: 8px; font-size: 13px; color: var(--text-secondary); }
.fac-qr { font-size: 12px; color: var(--text-muted); overflow-wrap: anywhere; }
@media(max-width: 760px) {
  .cmd-tabs { display: grid; width:100%; grid-template-columns: repeat(3,minmax(0,1fr)); }
  .cmd-tab { padding: 7px 6px; }
  .cmd-tools { width: 100%; }
  .cmd-table { min-width: 680px; }
  .cmd-card-head { padding: 12px; }
  .cmd-card { scroll-margin-top: 115px; }
}
.print-sheet { display: none; }
@media print {
  .no-print, .topbar { display: none !important; }
  .cmd-shell { background: #fff !important; color: #000 !important; padding: 0 !important; }
  .print-sheet { display: block !important; }
  .sticker-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 10px; }
  .sticker-cell { border: 1px dashed #333; padding: 8px; text-align: center; page-break-inside: avoid; }
  .sticker-cell img { width: 100px; height: 100px; }
  .sc-no { font-weight: 700; font-size: 13px; }
  .sc-tok { font-size: 10px; color: #555; }
}
</style>
