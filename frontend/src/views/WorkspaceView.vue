<template>
  <main class="ws-shell">
    <aside v-if="closingNotice && dismissedNotice !== closingNotice.key" :key="closingNotice.key"
      class="closing-banner" :class="{ urgent: closingNotice.urgent }" role="status" aria-live="polite">
      <AlertTriangle :size="18" aria-hidden="true" />
      <div>
        <strong>{{ closingNotice.urgent ? '闭馆最后 10 分钟提醒' : '闭馆半小时提醒（21:00 闭馆）' }}</strong>
        <span>{{ closingNotice.urgent ? '请在 21:00 前签退离场，带好随身物品。' : '请提前保存学习资料，安排好离场时间。' }}</span>
      </div>
      <button type="button" @click="dismissedNotice = closingNotice.key">暂收</button>
    </aside>
    <!-- 1. 仅在有进行中预约时显示的精简专注条 -->
    <section v-if="activeReservation" class="focus-strip" :class="{ handover: isHandoverReminder }">
      <div class="fs-left">
        <span class="status-tag" :class="statusTagClass(activeReservation.status)">
          {{ statusLabel(activeReservation.status) }}
        </span>
        <strong>{{ activeReservation.roomName }} · {{ activeReservation.seatNo }} 座</strong>
        <span class="fs-time">{{ formatReserveDayPrefix(activeReservation.reserveDate) }}{{ fmtTime(activeReservation.startTime) }}–{{ fmtTime(activeReservation.endTime) }}</span>
        <span v-if="focusTimerText" class="fs-timer" :class="{ waiting: isPendingBeforeWindow }">
          <Clock :size="13" aria-hidden="true" /> {{ focusTimerText }}
        </span>
        <span v-if="isHandoverReminder" class="handover-alert">
          结束前 10 分钟交接提醒：请提前整理物品，避免留物占座
        </span>
      </div>

      <div class="fs-right">
        <div v-if="activeReservation.status === 'IN_USE'" class="pomo-pill">
          <span>专注钟 {{ pomoDisplay }}</span>
          <button type="button" class="btn btn-sm" @click="togglePomodoro">{{ pomoRunning ? '暂停' : '开始' }}</button>
          <button type="button" class="btn btn-sm" @click="resetPomodoro">重置</button>
        </div>

        <div class="fs-actions">
          <button type="button" class="btn btn-sm locate-reservation" @click="locateReservation(activeReservation)">定位我的座位</button>
          <button v-if="activeReservation.status === 'PENDING_CHECKIN'" class="btn btn-primary btn-sm" @click="openQr(activeReservation)">
            <QrCode :size="13" aria-hidden="true" /> 扫码签到
          </button>
          <button v-if="activeReservation.status === 'TEMP_LEAVE'" class="btn btn-primary btn-sm" @click="openQr(activeReservation)">
            <QrCode :size="13" aria-hidden="true" /> 扫码返座
          </button>
          <button v-if="activeReservation.status === 'IN_USE'" class="btn btn-warn btn-sm" :disabled="actionBusy" @click="doTempLeave(activeReservation)">暂离</button>
          <button v-if="activeReservation.status === 'IN_USE'" class="btn btn-sm" :disabled="actionBusy" @click="doExtend(activeReservation)">续约1h</button>
          <button v-if="activeReservation.status === 'PENDING_CHECKIN' || activeReservation.status === 'IN_USE'" class="btn btn-sm" @click="openIncidentForReservation(activeReservation)">
            <AlertTriangle :size="12" aria-hidden="true" /> 占座上报
          </button>
          <button v-if="activeReservation.status === 'IN_USE' || activeReservation.status === 'TEMP_LEAVE'" class="btn btn-danger btn-sm" :disabled="actionBusy" @click="doCheckOut(activeReservation)">签退</button>
          <button v-if="activeReservation.status === 'PENDING_CHECKIN'" class="btn btn-danger btn-sm" :disabled="actionBusy" @click="doCancel(activeReservation)">取消</button>
        </div>
      </div>
    </section>

    <!-- 2. 日期、快捷时段与小时刻度条 -->
    <section class="card control-strip">
      <div class="cs-left">
        <div class="seg-group" role="group" aria-label="选择预约日期">
          <button
            v-for="d in dateOptions"
            :key="d.value"
            type="button"
            class="seg-btn"
            :class="{ active: queryDate === d.value }"
            @click="queryDate = d.value"
          >
            {{ d.shortLabel }}
          </button>
        </div>

        <div class="quick-slots">
          <button type="button" class="btn btn-sm" @click="applyImmediateSlot">即刻</button>
          <button v-for="p in presets" :key="p.label" type="button" class="btn btn-sm"
            :title="p.start + '–' + p.end" :aria-pressed="startTime === p.start && endTime === p.end"
            :class="{ 'slot-active': startTime === p.start && endTime === p.end }" @click="applyPreset(p)">
            {{ p.label }}
          </button>
        </div>
      </div>

      <form class="cs-right" @submit.prevent="runInlineNlp">
        <div class="quick-find-box">
          <Search :size="14" class="qf-icon" aria-hidden="true" />
          <input
            v-model.trim="nlpQuery"
            class="qf-input"
            autocomplete="off"
            aria-label="一句话找座"
            placeholder="输入需求如“3楼靠窗带插座”回车直达…"
          />
          <button v-if="nlpQuery" type="button" class="qf-clear" aria-label="清除输入" @click="clearNlp">×</button>
        </div>
        <button type="submit" class="btn btn-primary btn-sm" :disabled="nlpBusy || !nlpQuery">
          {{ nlpBusy ? '匹配中…' : '定位' }}
        </button>
        <router-link to="/smart" class="btn btn-sm smart-link">
          <Sparkles :size="13" aria-hidden="true" /> 智能排程
        </router-link>
      </form>
      <TimeSlotBar class="cs-timeline" v-model:start-time="startTime" v-model:end-time="endTime" />
    </section>

    <div v-if="nlpResult?.parsedIntent" class="nlp-intent-note">
      <span>已匹配：{{ nlpResult.parsedIntent.summaryText }}</span>
      <button type="button" class="link-reset" @click="clearNlp">清除高亮</button>
    </div>

    <!-- 3A. 第一级：整馆建筑俯瞰总平面图（进门第一眼，干净直观） -->
    <template v-if="viewLevel === 'overview'">
      <LibraryOverviewPlan
        :rooms="rooms"
        :ambience-phase="activePhase"
        :query-date="queryDate"
        :start-time="startTime"
        :end-time="endTime"
        @enter-room="enterRoom"
        @open-checkin="router.push('/checkin')"
      />
    </template>

    <!-- 3B. 第二级：单自习室高精 SVG 建筑俯瞰选座图 -->
    <template v-else>
      <div class="room-subbar">
        <div class="rs-left">
          <button type="button" class="btn btn-sm" @click="backToOverview">
            <ArrowLeft :size="14" aria-hidden="true" /> 返回全馆俯瞰图
          </button>
          <select
            v-model.number="selectedRoomId"
            class="select room-switcher"
            aria-label="切换自习室"
            @change="selectedSeat = null"
          >
            <option v-for="r in rooms" :key="r.id" :value="r.id">
              {{ r.roomName }}（余 {{ r.availableCount }}/{{ r.capacity }}）
            </option>
          </select>
        </div>

        <div class="rs-right">
          <div class="facility-checks">
            <label class="chk"><input type="checkbox" v-model="filterWindow" /> 靠窗</label>
            <label class="chk"><input type="checkbox" v-model="filterPower" /> 电源</label>
            <label class="chk"><input type="checkbox" v-model="filterLamp" /> 台灯</label>
          </div>
          <div class="view-toggle" role="group" aria-label="平面图模式">
            <button type="button" class="vt-btn" :class="{ active: mapMode === 'realtime' }" @click="mapMode = 'realtime'">实时状态</button>
            <button type="button" class="vt-btn" :class="{ active: mapMode === 'heat' }" @click="mapMode = 'heat'">30日热度</button>
          </div>
          <button
            v-if="seatMap?.room?.roomType === 'DISCUSSION'"
            type="button"
            class="btn btn-sm btn-primary"
            @click="teamModal.open = true"
          >
            <Users :size="13" aria-hidden="true" /> 连座组队
          </button>
        </div>
      </div>

      <div v-if="peakAdvice && peakAdvice.hasSuggestion" class="peak-bar">
        <span><ArrowRightLeft :size="14" aria-hidden="true" /> {{ peakAdvice.message }}</span>
        <button type="button" class="btn btn-sm btn-warn" @click="applyPeakShift">{{ peakAdvice.actionLabel }}</button>
      </div>

      <div class="ws-split">
        <section class="card plan-stage">
          <div v-if="loadingMap && !samePlan" class="loading-inline">正在同步房间俯瞰平面图…</div>
          <RoomBlueprintCanvas
            v-else-if="seatMap"
            :room="seatMap.room"
            :seats="filteredSeats"
            :selected-seat-id="selectedSeat?.id"
            :map-mode="mapMode"
            :nlp-highlight-map="nlpHighlightMap"
            :ambience-phase="activePhase"
            day-preview
            @preview="showSeatPreview"
            @dismiss="dismissPreview"
            @select="chooseSeat"
          />
        </section>

        <Teleport to="body">
          <div v-if="previewSeat && previewDay" class="day-float" :style="previewBox" role="tooltip">
            <SeatDayTimeline compact :seat="previewSeat" :day="previewDay" :date="queryDate" />
          </div>
        </Teleport>
        <aside class="card side-drawer" ref="drawer">
          <div class="side-tabs">
            <button type="button" class="st-tab" :class="{ active: sideTab === 'detail' }" @click="sideTab = 'detail'">选座操作</button>
            <button type="button" class="st-tab" :class="{ active: sideTab === 'load' }" @click="sideTab = 'load'">分时负荷</button>
          </div>

          <div class="side-body">
            <template v-if="sideTab === 'detail'">
              <div v-if="selectedSeat" class="detail-panel">
                <div class="dp-head">
                  <strong>{{ selectedSeat.seatNo }} 号工位</strong>
                  <span class="status-tag" :class="seatStatusClass(selectedSeat.displayState)">{{ !mapCurrent ? '更新中' : selectedSeat.displayState === 'AVAILABLE' && !selectedDay?.valid ? '本时段空闲' : seatStateLabel(selectedSeat.displayState) }}</span>
                </div>
                <div class="dp-meta">{{ selectedSeat.zoneLabel }} · {{ formatEquipFull(selectedSeat) }}</div>
                <div class="seat-repair-row" v-if="mapCurrent">
                  <span v-if="selectedSeat.repairStatus">{{ selectedSeat.repairStatus==='PROCESSING' ? '报修处理中' : '已报修，待核查' }} · {{ selectedSeat.deviceStatus==='MAINTENANCE' ? '已封座' : '未封座' }}</span>
                  <span v-else>台灯、插座或桌椅有故障？</span>
                  <router-link :to="{path:'/my',query:{tab:'feedback',roomId:selectedSeat.roomId || selectedRoomId,seatNo:selectedSeat.seatNo}}">{{ selectedSeat.repairStatus ? '反馈其他故障' : '报修此座' }}</router-link>
                </div>
                <div class="dp-meta">时段：{{ queryDate }} {{ startTime }}–{{ endTime }} · 热度 {{ selectedSeat.heatCount ?? 0 }} 次</div>

                <p v-if="checkingChoice" class="helper-text" role="status">正在核对座位和个人预约…</p>
                <BookingAlternatives v-else-if="alternatives" :result="alternatives" :disabled="bookingBusy || loadingMap" @pick="applyAlternative" />
                <SeatDayTimeline v-if="selectedDay" :day="selectedDay" :seat="selectedSeat" :date="queryDate"
                  :disabled="bookingBusy || checkingChoice || loadingMap || !mapCurrent" @choose="chooseGap" />
                <p v-else class="helper-text">正在同步全天时段…</p>

                <button
                  v-if="selectedSeat.displayState === 'AVAILABLE'"
                  class="btn btn-primary"
                  style="width: 100%; margin-top: 12px;"
                  :disabled="bookingBusy || checkingChoice || loadingMap || !mapCurrent || !selectedDay?.valid"
                  @click="bookSeat(selectedSeat.id, nlpHighlightMap.has(selectedSeat.id) ? 'NLP' : 'MANUAL')"
                >
                  {{ bookingBusy ? '锁定中…' : `确认预约 ${selectedSeat.seatNo} 座` }}
                </button>
                <button
                  v-else-if="alternatives?.canWait && !seatWait"
                  class="btn btn-warn"
                  style="width: 100%; margin-top: 12px;"
                  :disabled="bookingBusy || checkingChoice || !mapCurrent || loadingMap"
                  @click="joinWaitlistForSeat(selectedSeat)"
                >
                  {{ bookingBusy ? '正在加入…' : '候补这个座位' }}
                </button>
                <router-link v-if="seatWait" class="seat-wait-link" :to="{path:'/my',query:{tab:'waitlist',waitId:seatWait.id}}">
                  {{ seatWait.status==='OFFERED' ? '名额已保留，去确认' : '已候补 · '+(seatWait.queuePosition ? '第 '+seatWait.queuePosition+' 位' : '等待匹配')+' · 查看进度' }}
                </router-link>
                <button v-if="selectedSeat.displayState !== 'MAINTENANCE'" type="button" class="report-link" @click="openIncidentForSeat(selectedSeat)">
                  上报桌面滞留物品 / 前人霸座
                </button>
              </div>
              <div v-else class="empty-state" style="padding: 18px 8px;">点击左侧俯瞰图中的任意工位查看详情并预约</div>

              <div class="side-divider"></div>
              <div class="rec-head">
                <span>同馆精选空座</span>
                <button class="btn btn-sm" @click="loadRecommendations">刷新推荐</button>
              </div>
              <p v-if="recommendationError" class="helper-text" role="status">推荐暂未加载，请点击刷新推荐。</p>
              <div class="rec-compact-list" v-else-if="recommendations.length">
                <div v-for="item in recommendations.slice(0, 2)" :key="item.seatId" class="rec-compact">
                  <div class="rc-top">
                    <strong>{{ item.roomCode }} · {{ item.seatNo }}</strong>
                    <span class="rc-tag">{{ item.recommendTag }}</span>
                  </div>
                  <p>{{ item.reasonText }}</p>
                  <div class="rc-foot">
                    <span>{{ formatEquipItem(item) }}</span>
                    <div style="display: flex; gap: 5px;">
                      <button class="btn btn-sm" @click="locateSeat(item.roomId, item.seatId)">定位</button>
                      <button class="btn btn-primary btn-sm" :disabled="bookingBusy || checkingChoice" @click="bookSeat(item.seatId, 'RECOMMEND', item.roomId)">预约</button>
                    </div>
                  </div>
                </div>
              </div>
            </template>

            <template v-if="sideTab === 'load'">
              <CrowdForecastPanel :room-id="selectedRoomId" :date="queryDate" :compact="true" />
            </template>
          </div>
        </aside>
      </div>
    </template>

    <!-- 201 协作研讨室连座组队弹窗 -->
    <div v-if="teamModal.open" class="modal-mask" role="dialog" aria-modal="true" aria-label="201 协作研讨室小组连座组队" @click.self="teamModal.open = false">
      <div class="modal-box">
        <div class="modal-header">
          <span>201 协作研讨室 · 小组连座组队 (2–4 人)</span>
          <button class="btn btn-sm" @click="teamModal.open = false">关闭</button>
        </div>
        <div class="modal-body">
          <div class="tabs" style="margin-bottom: 12px;">
            <button type="button" class="tab-btn" :class="{ active: teamMode === 'create' }" @click="teamMode = 'create'">发起连座组队</button>
            <button type="button" class="tab-btn" :class="{ active: teamMode === 'join' }" @click="teamMode = 'join'">队码认领加入</button>
            <button type="button" class="tab-btn" :class="{ active: teamMode === 'mine' }" @click="openMyTeams">我的组队</button>
          </div>

          <form v-if="teamMode === 'create'" @submit.prevent="submitCreateTeam">
            <div class="form-group">
              <label class="form-label" for="team-limit">连座人数（自动锁定同一排物理相邻座位）</label>
              <select id="team-limit" v-model.number="teamForm.memberLimit" class="select">
                <option :value="2">2 人连座</option>
                <option :value="3">3 人连座</option>
                <option :value="4">4 人连座</option>
              </select>
            </div>
            <div class="form-group">
              <label class="form-label">预约日期与时段</label>
              <div style="display: flex; gap: 8px;">
                <input type="date" v-model="teamForm.reserveDate" class="input" aria-label="组队日期" />
                <select v-model="teamForm.startTime" class="select" aria-label="组队开始时间" @change="ensureValidEnd(teamForm)"><option v-for="t in allTicks" :disabled="toMinutes(t) > CLOSE - MIN_DURATION" :key="t" :value="t">{{ t }}</option></select>
                <select v-model="teamForm.endTime" class="select" aria-label="组队结束时间"><option v-for="t in allTicks" :disabled="toMinutes(t) < toMinutes(teamForm.startTime) + MIN_DURATION" :key="t" :value="t">{{ t }}</option></select>
              </div>
            </div>
            <button type="submit" class="btn btn-primary" style="width: 100%;" :disabled="teamBusy">
              {{ teamBusy ? '正在锁定连座…' : '锁定连座并生成 6 位组队码' }}
            </button>
          </form>

          <form v-else-if="teamMode === 'join'" @submit.prevent="submitJoinTeam">
            <div class="form-group">
              <label class="form-label" for="team-join-code">输入队长分享的 6 位组队码</label>
              <input id="team-join-code" v-model.trim="joinCode" class="input" maxlength="8" autocomplete="off" spellcheck="false" placeholder="如 A7K3M9…" required style="text-transform: uppercase; font-weight: 700; letter-spacing: 2px;" />
            </div>
            <button type="submit" class="btn btn-primary" style="width: 100%;" :disabled="teamBusy">
              {{ teamBusy ? '正在认领…' : '验证队码并认领相邻座位' }}
            </button>
          </form>

          <div v-else class="team-mine-list">
            <div v-for="row in myTeams" :key="row.team.id" class="tm-card">
              <div style="display: flex; justify-content: space-between;">
                <strong>队码 <code>{{ row.team.teamCode }}</code></strong>
                <span class="status-tag st-green">{{ row.team.claimedCount }}/{{ row.team.memberLimit }} 人</span>
              </div>
              <div class="helper-text">{{ row.team.reserveDate }} {{ fmtTime(row.team.startTime) }}–{{ fmtTime(row.team.endTime) }} · 连座 {{ row.team.seatNos }}</div>
            </div>
            <div v-if="!myTeams.length" class="empty-state">暂无组队记录</div>
          </div>

          <div v-if="lastCreatedTeam" class="team-code-box">
            已锁定连座 <strong>{{ lastCreatedTeam.seatNos }}</strong> · 6 位组队码：<code>{{ lastCreatedTeam.teamCode }}</code>
          </div>
        </div>
      </div>
    </div>

    <!-- 占座/遗留物上报弹窗 -->
    <div v-if="incModal.open" class="modal-mask" role="dialog" aria-modal="true" aria-label="现场占座与桌面遗留物上报" @click.self="incModal.open = false">
      <div class="modal-box">
        <div class="modal-header"><span>现场占座与桌面遗留物上报 · {{ incModal.seatLabel }}</span></div>
        <div class="modal-body">
          <div class="form-group">
            <label class="form-label" for="inc-type">异常类型</label>
            <select id="inc-type" v-model="incModal.incidentType" class="select">
              <option value="BELONGINGS_LEFT">前序遗留书本/包袋/水杯等私人物品占座</option>
              <option value="OVERSTAY_HOGGING">前序人员预约已结束但滞留未离座</option>
              <option value="UNAUTHORIZED_OCCUPY">无预约人员强行霸占座位</option>
            </select>
          </div>
          <div class="form-group">
            <label class="form-label" for="inc-desc">情况说明</label>
            <textarea id="inc-desc" v-model.trim="incModal.description" class="textarea" rows="3"></textarea>
          </div>
          <label v-if="incModal.reservationId" class="chk">
            <input type="checkbox" v-model="incModal.requestReassign" /> 同时为我一键自动改派同室邻近空座
          </label>
        </div>
        <div class="modal-footer">
          <button class="btn" @click="incModal.open = false">取消</button>
          <button class="btn btn-warn" :disabled="incModal.submitting" @click="submitIncident">{{ incModal.submitting ? '派发中…' : '上报馆员清台' }}</button>
        </div>
      </div>
    </div>

    <QrModal
      :open="qrModal.open"
      :qr-token="qrModal.token"
      :reservation-id="qrModal.reservationId"
      :seat-label="qrModal.label"
      :reserve-date="qrModal.reserveDate"
      :start-time="qrModal.startTime"
      :status="qrModal.status"
      @close="qrModal.open = false"
    />

    <!-- 右下角醒目悬浮扫码入座主入口 -->
    <router-link
      :to="checkinFabInfo.to"
      class="checkin-fab"
      :class="{ urgent: checkinFabInfo.urgent }"
      aria-label="前往现场扫码入座"
    >
      <span class="fab-icon-wrap" aria-hidden="true">
        <QrCode :size="21" :stroke-width="2.1" />
        <i v-if="checkinFabInfo.urgent" class="fab-pulse-dot"></i>
      </span>
      <span class="fab-text">
        <strong>{{ checkinFabInfo.label }}</strong>
        <small>{{ checkinFabInfo.sub }}</small>
      </span>
    </router-link>
  </main>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Clock, QrCode, ArrowRightLeft, AlertTriangle, Users, Sparkles, Search, ArrowLeft } from 'lucide-vue-next'
import { api } from '../api/http'
import { askConfirm, authState, refreshProfile, showToast } from '../stores/auth'
import { liveClock, liveDate, realtimeState } from '../stores/realtime'
import { activePhase } from '../stores/ambience'
import LibraryOverviewPlan from '../components/LibraryOverviewPlan.vue'
import BookingAlternatives from '../components/BookingAlternatives.vue'
import { bookingAlternatives, recoverableBookingError } from '../utils/bookingAlternatives.js'
import SeatDayTimeline from '../components/SeatDayTimeline.vue'
import { seatDay, clockText, spanText } from '../utils/seatDay.js'
import RoomBlueprintCanvas from '../components/RoomBlueprintCanvas.vue'
import { defineAsyncComponent } from 'vue'
const CrowdForecastPanel = defineAsyncComponent(() => import('../components/CrowdForecastPanel.vue'))
import QrModal from '../components/QrModal.vue'
import TimeSlotBar from '../components/TimeSlotBar.vue'
import { allTicks, CLOSE, MIN_DURATION, toMinutes, ensureValidEnd, immediateRange, boundedRange, closingPhase } from '../utils/reservationTime'

const route = useRoute()
const router = useRouter()

function formatDateOffset(offset) {
  const d = new Date(realtimeState.nowMs + realtimeState.serverOffsetMs)
  d.setDate(d.getDate() + offset)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

const dateOptions = computed(() => [
  { shortLabel: '今天', value: formatDateOffset(0) },
  { shortLabel: '明天', value: formatDateOffset(1) },
  { shortLabel: '后天', value: formatDateOffset(2) }
])

const syncedNowMs = computed(() => realtimeState.nowMs + realtimeState.serverOffsetMs)
const dismissedNotice = ref('')
const closingNotice = computed(() => {
  const phase = closingPhase(new Date(syncedNowMs.value))
  return phase ? { key: formatDateOffset(0) + ':' + phase, urgent: phase === 10 } : null
})
const presets = [
  { label: '上午', start: '08:30', end: '11:30' },
  { label: '下午', start: '14:00', end: '17:30' },
  { label: '晚间', start: '18:00', end: '21:00' }
]

function computeImmediateRange() {
  const slot = immediateRange(new Date(syncedNowMs.value))
  return { ...slot, date: formatDateOffset(slot.offset) }
}

const initSlot = computeImmediateRange()
const initialRange = boundedRange(route.query.start || initSlot.start, route.query.end || initSlot.end)
const queryDate = ref(route.query.date ? String(route.query.date) : initSlot.date)
const startTime = ref(initialRange.start)
const endTime = ref(initialRange.end)

const viewLevel = ref(route.query.roomId ? 'room' : 'overview')
const filterWindow = ref(route.query.preferWindow === '1')
const filterPower = ref(route.query.preferPower === '1')
const filterLamp = ref(route.query.preferLamp === '1')
const mapMode = ref('realtime')
const sideTab = ref('detail')

const rooms = ref([])
const selectedRoomId = ref(route.query.roomId ? Number(route.query.roomId) : null)
const seatMap = ref(null)
const loadingMap = ref(false)
const selectedSeat = ref(null)

const recommendations = ref([])
const recommendationError = ref(false)
let mapVersion = 0
let peakVersion = 0
let recommendationVersion = 0
let roomsVersion = 0
let requestedSeatId = Number(route.query.seatId) || null
const peakAdvice = ref(null)

const nlpQuery = ref('')
const nlpBusy = ref(false)
const nlpResult = ref(null)
const nlpHighlightMap = computed(() => {
  const m = new Map()
  ;(nlpResult.value?.candidates || []).slice(0, 3).forEach((c, i) => m.set(c.seatId, i + 1))
  return m
})

const myReservations = ref([])
const myQueue = ref([])
let queueVersion=0
const seatWait=computed(()=>myQueue.value.find(w=>['WAITING','OFFERED'].includes(w.status) && w.reserveDate===queryDate.value && (w.offeredSeatId || w.seatId)===selectedSeat.value?.id && fmtTime(w.startTime)<endTime.value && fmtTime(w.endTime)>startTime.value))
async function loadQueue() {
  const version=++queueVersion
  try {
    const res=await api.myWaitlist()
    if(version===queueVersion) myQueue.value=res.data || []
  } catch { /* 保留上次有效结果 */ }
}
const bookingBusy = ref(false)
const bookingRules = ref(null), reservationsReady = ref(false)
const drawer = ref(null), previewId = ref(null), previewBox = ref({})
const samePlan = computed(() => seatMap.value?.room?.id === selectedRoomId.value && seatMap.value?.date === queryDate.value)
const mapCurrent = computed(() => samePlan.value && fmtTime(seatMap.value.startTime) === startTime.value && fmtTime(seatMap.value.endTime) === endTime.value)
const minutesNow = computed(() => liveClock.value.slice(0,5))
// 地图和个人记录是两次独立读取。若地图先收到本人新增预约，及时合并且不重复扣减额度。
const confirmedBookings = computed(() => {
  const rows = myReservations.value.slice()
  if (!samePlan.value) return rows
  for (const seat of seatMap.value.seats || []) {
    for (const slot of seat.daySlots || []) {
      if (!slot.mine || !['PENDING_CHECKIN','IN_USE','TEMP_LEAVE'].includes(slot.status)) continue
      if (rows.some(r=>slot.reservationId!=null && r.id===slot.reservationId || (r.reserveDate===queryDate.value && r.seatId===seat.id && fmtTime(r.startTime)===fmtTime(slot.startTime) && fmtTime(r.endTime)===fmtTime(slot.endTime) && ['PENDING_CHECKIN','IN_USE','TEMP_LEAVE'].includes(r.status)))) continue
      rows.push({...slot,id:slot.reservationId,seatId:seat.id,seatNo:seat.seatNo,roomCode:seatMap.value.room.roomCode,reserveDate:queryDate.value})
    }
  }
  return rows
})
const dayOptions = computed(() => ({ date:queryDate.value, today:liveDate.value, clock:minutesNow.value,
  room:seatMap.value?.room, start:startTime.value, end:endTime.value, bookings:confirmedBookings.value,
  credit:authState.user?.creditScore ?? 100, rules:bookingRules.value || {}, ready:reservationsReady.value && !!bookingRules.value }))
const selectedDay = computed(() => selectedSeat.value && samePlan.value ? seatDay({ ...dayOptions.value, seat:selectedSeat.value }) : null)
const checkingChoice = ref(false)
const alternatives = computed(() => {
  if (!selectedSeat.value || !mapCurrent.value || !dayOptions.value.ready) return null
  return bookingAlternatives(dayOptions.value,seatMap.value.seats,selectedSeat.value.id,{
    hasWindow:filterWindow.value,hasPower:filterPower.value,hasLamp:filterLamp.value
  })
})
async function applyAlternative(choice) {
  if (bookingBusy.value || checkingChoice.value || loadingMap.value || !mapCurrent.value || !alternatives.value?.choices.includes(choice)) return
  checkingChoice.value = true
  const start=clockText(choice.from), end=clockText(choice.to), date=queryDate.value
  const changed=startTime.value!==start || endTime.value!==end
  try {
    dismissPreview()
    requestedSeatId=null
    selectedSeat.value=choice.seat
    sideTab.value='detail'
    mapMode.value='realtime'
    startTime.value=start
    endTime.value=end
    // 时间变化由现有监听器加载地图，同一时间换座也必须重查。
    if (changed) {
      await nextTick()
      await pendingRangeLoad
    } else await Promise.all([loadSeatMap(),loadMyActive()])
    if (selectedSeat.value?.id!==choice.seat.id || queryDate.value!==date || startTime.value!==start || endTime.value!==end) return
    if (!mapCurrent.value || !reservationsReady.value || loadingMap.value) return
    if (selectedDay.value?.valid && selectedSeat.value.displayState==='AVAILABLE') {
      showToast(choice.seat.seatNo+' 座 · '+spanText(choice)+'，请确认预约')
    } else showToast('可用情况有变化，请查看更新后的方案','warn')
  } finally { checkingChoice.value=false }
}
const previewSeat = computed(() => previewId.value == null || !samePlan.value ? null : seatMap.value.seats.find(s => s.id === previewId.value))
const previewDay = computed(() => previewSeat.value ? seatDay({ ...dayOptions.value, seat:previewSeat.value }) : null)
function dismissPreview() { previewId.value = null }
function showSeatPreview(seat, rect) {
  const width = Math.min(316, window.innerWidth - 24)
  const left = Math.max(12,Math.min(window.innerWidth - width - 12, rect.left + (rect.width - width) / 2))
  const above = rect.top > window.innerHeight - rect.bottom
  previewBox.value = { left:left+'px', width:width+'px', ...(above ? { bottom:(window.innerHeight-rect.top+9)+'px' } : { top:(rect.bottom+9)+'px' }) }
  previewId.value = seat.id
}
async function chooseSeat(seat) {
  dismissPreview()
  if (!samePlan.value) return
  requestedSeatId = null
  selectedSeat.value = seat
  sideTab.value = 'detail'
  if (window.matchMedia('(max-width:1100px)').matches) {
    await nextTick()
    drawer.value?.scrollIntoView({ block:'start', behavior:window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' })
  }
}
function chooseGap(range) {
  const d = selectedDay.value
  if (!mapCurrent.value || !d || d.note || bookingBusy.value || !d.free.some(g => range.from >= g.from && range.to <= g.to)) return
  if (range.to - range.from < MIN_DURATION || range.to - range.from > d.limit) return
  startTime.value = clockText(range.from)
  endTime.value = clockText(range.to)
  showToast(selectedSeat.value.seatNo + ' 座 · 已选 ' + spanText(range) + '，请确认预约')
}
watch([queryDate, selectedRoomId, viewLevel, mapMode], dismissPreview)
const actionBusy = ref(false)
const qrModal = reactive({ open: false, reservationId: null, token: '', label: '', reserveDate: '', startTime: '', status: '' })
const incModal = reactive({ open: false, seatId: null, reservationId: null, seatLabel: '', incidentType: 'BELONGINGS_LEFT', description: '', requestReassign: true, submitting: false })

const pomoSeconds = ref(25 * 60)
const pomoRunning = ref(false)
let pomoInterval = null

const pomoDisplay = computed(() => {
  const m = Math.floor(pomoSeconds.value / 60)
  const s = pomoSeconds.value % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
})

function togglePomodoro() {
  if (pomoRunning.value) {
    pomoRunning.value = false
    if (pomoInterval) { clearInterval(pomoInterval); pomoInterval = null }
  } else {
    pomoRunning.value = true
    pomoInterval = setInterval(() => {
      if (pomoSeconds.value > 0) pomoSeconds.value -= 1
      else {
        pomoRunning.value = false
        clearInterval(pomoInterval)
        pomoInterval = null
        showToast('一轮 25 分钟专注结束，可起身活动或签退休息')
      }
    }, 1000)
  }
}

function resetPomodoro() {
  pomoRunning.value = false
  if (pomoInterval) { clearInterval(pomoInterval); pomoInterval = null }
  pomoSeconds.value = 25 * 60
}

const teamModal = reactive({ open: false })
const teamMode = ref('create')
const teamBusy = ref(false)
const joinCode = ref('')
const myTeams = ref([])
const lastCreatedTeam = ref(null)
const teamForm = reactive({ memberLimit: 2, reserveDate: formatDateOffset(0), startTime: '14:00', endTime: '17:00' })

let pollTimer = null

const activeReservation = computed(() => {
  const actives = myReservations.value.filter((r) => ['PENDING_CHECKIN', 'IN_USE', 'TEMP_LEAVE'].includes(r.status))
  if (!actives.length) return null
  actives.sort((a, b) => {
    const prio = (s) => (s === 'IN_USE' ? 0 : s === 'TEMP_LEAVE' ? 1 : 2)
    if (prio(a.status) !== prio(b.status)) return prio(a.status) - prio(b.status)
    return `${a.reserveDate} ${a.startTime}`.localeCompare(`${b.reserveDate} ${b.startTime}`)
  })
  return actives[0]
})

const isHandoverReminder = computed(() => {
  const r = activeReservation.value
  if (!r || r.status !== 'IN_USE') return false
  const endDt = new Date(`${r.reserveDate}T${fmtTime(r.endTime)}:00`)
  const remMs = endDt.getTime() - syncedNowMs.value
  return remMs > 0 && remMs <= 10 * 60000
})

function formatReserveDayPrefix(reserveDate) {
  if (!reserveDate) return ''
  const d = String(reserveDate)
  if (d === formatDateOffset(0)) return ''
  if (d === formatDateOffset(1)) return `明天 (${d.slice(5)}) `
  if (d === formatDateOffset(2)) return `后天 (${d.slice(5)}) `
  return `${d.slice(5)} `
}

function fmtMonthDayTime(ms) {
  const d = new Date(ms)
  return `${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
}

function fmtHumanWait(totalSec) {
  const s = Math.max(0, Math.floor(totalSec))
  if (s >= 86400) {
    const days = Math.floor(s / 86400)
    const hours = Math.floor((s % 86400) / 3600)
    return `${days}天${hours}小时`
  }
  if (s >= 3600) {
    const hours = Math.floor(s / 3600)
    const mins = Math.floor((s % 3600) / 60)
    return `${hours}小时${mins}分`
  }
  const mins = Math.floor(s / 60)
  const secs = s % 60
  return `${mins}分${String(secs).padStart(2, '0')}秒`
}

function pendingOpenMs(r) {
  if (!r || !r.reserveDate || !r.startTime) return NaN
  const adv = Number(window.__CAMPUS_PULSE__?.checkinAdvanceMinutes ?? 10)
  const startMs = new Date(`${r.reserveDate}T${fmtTime(r.startTime)}:00`).getTime()
  return isNaN(startMs) ? NaN : startMs - adv * 60000
}

const isPendingBeforeWindow = computed(() => {
  const r = activeReservation.value
  if (!r || r.status !== 'PENDING_CHECKIN') return false
  const openMs = pendingOpenMs(r)
  return !isNaN(openMs) && syncedNowMs.value < openMs
})

const checkinFabInfo = computed(() => {
  const r = activeReservation.value
  if (r?.status === 'PENDING_CHECKIN' && !isPendingBeforeWindow.value) {
    return {
      label: '立即扫码签到',
      sub: `${r.seatNo} 座签到窗口已开`,
      urgent: true,
      to: { path: '/checkin', query: { code: r.qrToken } }
    }
  }
  if (r?.status === 'TEMP_LEAVE') {
    return {
      label: '扫码返座',
      sub: `${r.seatNo} 座暂离恢复`,
      urgent: true,
      to: { path: '/checkin', query: { code: r.qrToken } }
    }
  }
  return {
    label: '扫码入座',
    sub: '现场桌贴核验',
    urgent: false,
    to: '/checkin'
  }
})

const focusTimerText = computed(() => {
  const r = activeReservation.value
  if (!r) return ''
  if (r.status === 'IN_USE') {
    const baseStr = r.checkinTime ? String(r.checkinTime).replace(' ', 'T') : `${r.reserveDate}T${fmtTime(r.startTime)}:00`
    const elapsedSec = Math.max(0, Math.floor((syncedNowMs.value - new Date(baseStr).getTime()) / 1000))
    const h = Math.floor(elapsedSec / 3600)
    const m = Math.floor((elapsedSec % 3600) / 60)
    const s = elapsedSec % 60
    return `已专注 ${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
  }
  if (r.status === 'PENDING_CHECKIN') {
    const openMs = pendingOpenMs(r)
    if (!isNaN(openMs) && syncedNowMs.value < openMs) {
      const waitSec = Math.max(1, Math.ceil((openMs - syncedNowMs.value) / 1000))
      return `未到签到窗 · ${fmtMonthDayTime(openMs)} 开放（距开放 ${fmtHumanWait(waitSec)}）`
    }
    if (r.checkinDeadline) {
      const diffSec = Math.floor((new Date(String(r.checkinDeadline).replace(' ', 'T')).getTime() - syncedNowMs.value) / 1000)
      if (diffSec <= 0) return '签到窗口已截止'
      return `签到开放中 · 距截止 ${Math.floor(diffSec / 60)}分${String(diffSec % 60).padStart(2, '0')}秒`
    }
  }
  if (r.status === 'TEMP_LEAVE' && r.leaveDeadline) {
    const diffSec = Math.floor((new Date(String(r.leaveDeadline).replace(' ', 'T')).getTime() - syncedNowMs.value) / 1000)
    if (diffSec <= 0) return '暂离已超时'
    return `暂离剩余 ${Math.floor(diffSec / 60)}分${String(diffSec % 60).padStart(2, '0')}秒`
  }
  return ''
})

const filteredSeats = computed(() => {
  if (!seatMap.value?.seats) return []
  return seatMap.value.seats.map((s) => ({
    ...s,
    _matchesFilter: (!filterWindow.value || s.hasWindow) && (!filterPower.value || s.hasPower) && (!filterLamp.value || s.hasLamp)
  }))
})

function applyPreset(p) { startTime.value = p.start; endTime.value = p.end }
function applyImmediateSlot() {
  const slot = computeImmediateRange()
  queryDate.value = slot.date; startTime.value = slot.start; endTime.value = slot.end
}

function enterRoom(room) {
  selectedRoomId.value = room.id
  selectedSeat.value = null
  viewLevel.value = 'room'
  Promise.all([loadSeatMap(), loadPeakAdvice(), loadRecommendations(), loadQueue()])
}

function backToOverview() {
  viewLevel.value = 'overview'
  selectedSeat.value = null
}

function fmtTime(t) { return t ? String(t).slice(0, 5) : '' }
function formatEquipFull(s) { const a = []; if (s.hasWindow) a.push('靠窗'); if (s.hasPower) a.push('电源'); if (s.hasLamp) a.push('台灯'); return a.join('·') || '标准' }
function formatEquipItem(i) { const a = [`${i.floor}F`]; if (i.hasWindow) a.push('窗'); if (i.hasPower) a.push('电'); if (i.hasLamp) a.push('灯'); return a.join('·') }
function statusLabel(s) { return { PENDING_CHECKIN: '待签到', IN_USE: '使用中', TEMP_LEAVE: '暂离中', COMPLETED: '已完成', CANCELLED: '已取消', NO_SHOW_VIOLATION: '未签到违约', LEAVE_TIMEOUT_VIOLATION: '暂离超时违约' }[s] || s }
function statusTagClass(s) { return s === 'IN_USE' ? 'st-green' : (s === 'PENDING_CHECKIN' ? 'st-pending' : (s === 'TEMP_LEAVE' ? 'st-warn' : 'st-gray')) }
function seatStateLabel(s) { return { AVAILABLE: '空闲可约', WAITLIST_HOLD: '候补保留', MY_SEAT: '本人已约', IN_USE: '使用中', TEMP_LEAVE: '暂离中', PENDING_CHECKIN: '待签到', MAINTENANCE: '检修' }[s] || s }
function seatStatusClass(s) { return s === 'AVAILABLE' ? 'st-green' : (s === 'MY_SEAT' ? 'st-blue' : (s === 'TEMP_LEAVE' ? 'st-warn' : (s === 'PENDING_CHECKIN' ? 'st-pending' : 'st-gray'))) }

function locateReservation(r) {
  requestedSeatId = Number(r.seatId)
  sideTab.value = 'detail'
  mapMode.value = 'realtime'
  filterWindow.value = filterPower.value = filterLamp.value = false
  clearNlp()
  const changed = queryDate.value !== r.reserveDate || startTime.value !== fmtTime(r.startTime) || endTime.value !== fmtTime(r.endTime)
  const roomChanged = selectedRoomId.value !== Number(r.roomId)
  queryDate.value = r.reserveDate
  startTime.value = fmtTime(r.startTime)
  endTime.value = fmtTime(r.endTime)
  selectedRoomId.value = Number(r.roomId)
  viewLevel.value = 'room'
  if (!changed && !roomChanged) loadSeatMap()
  if (!changed) loadRecommendations()
}

async function locateSeat(roomId, seatId) {
  selectedRoomId.value = Number(roomId)
  viewLevel.value = 'room'
  await loadSeatMap()
  const hit = (seatMap.value?.seats || []).find((s) => s.id === Number(seatId))
  if (hit) selectedSeat.value = hit
}

function applyPeakShift() {
  if (!peakAdvice.value) return
  if (peakAdvice.value.targetRoomId) selectedRoomId.value = peakAdvice.value.targetRoomId
  if (peakAdvice.value.targetStartTime && peakAdvice.value.targetEndTime) { applyPreset(boundedRange(peakAdvice.value.targetStartTime, peakAdvice.value.targetEndTime)) }
  selectedSeat.value = null
}

function clearNlp() { nlpResult.value = null; nlpQuery.value = '' }

async function runInlineNlp() {
  if (!nlpQuery.value) return
  nlpBusy.value = true
  try {
    const res = await api.nlpBook(nlpQuery.value)
    nlpResult.value = res.data
    const intent = res.data.parsedIntent
    if (intent) {
      queryDate.value = intent.date
      applyPreset(boundedRange(intent.startTime, intent.endTime))
      filterWindow.value = Boolean(intent.preferWindow)
      filterPower.value = Boolean(intent.preferPower)
      filterLamp.value = Boolean(intent.preferLamp)
    }
    const top = res.data.candidates?.[0]
    if (top) {
      selectedRoomId.value = top.roomId
      viewLevel.value = 'room'
      await loadAllData()
      selectedSeat.value = (seatMap.value?.seats || []).find((s) => s.id === top.seatId) || null
      showToast(`已进入 ${top.roomCode} 室并标出推荐工位 ${top.seatNo}`)
    } else {
      showToast('当前条件暂未找到完全匹配空位，可调整时段或到智能排程查看', 'warn')
    }
  } catch (e) { showToast(e.message, 'error') } finally { nlpBusy.value = false }
}

async function submitCreateTeam() {
  teamBusy.value = true
  try {
    const res = await api.createTeam({ roomId: selectedRoomId.value, reserveDate: teamForm.reserveDate, startTime: teamForm.startTime, endTime: teamForm.endTime, memberLimit: teamForm.memberLimit })
    lastCreatedTeam.value = res.data?.team || null
    showToast(res.msg)
    await Promise.all([loadAllData(), openMyTeams()])
  } catch (e) { showToast(e.message, 'error') } finally { teamBusy.value = false }
}

async function submitJoinTeam() {
  teamBusy.value = true
  try {
    const res = await api.joinTeam(joinCode.value)
    showToast(`${res.msg}（座位 ${res.data?.reservation?.seatNo || ''}）`)
    joinCode.value = ''
    await Promise.all([loadAllData(), openMyTeams()])
  } catch (e) { showToast(e.message, 'error') } finally { teamBusy.value = false }
}

async function openMyTeams() {
  teamMode.value = 'mine'
  try { const res = await api.myTeams(); myTeams.value = res.data || [] } catch { myTeams.value = [] }
}

async function loadRooms() {
  const version = ++roomsVersion
  const res = await api.listRooms({ date: queryDate.value, startTime: startTime.value, endTime: endTime.value })
  if (version !== roomsVersion) return
  rooms.value = res.data || []
  if (!selectedRoomId.value && rooms.value.length) {
    selectedRoomId.value = (rooms.value.find((r) => r.roomType === 'QUIET') || rooms.value[0]).id
  }
}

async function loadSeatMap() {
  if (!selectedRoomId.value) return
  const version = ++mapVersion
  loadingMap.value = true
  try {
    const res = await api.getSeatMap(selectedRoomId.value, { date: queryDate.value, startTime: startTime.value, endTime: endTime.value })
    if (version !== mapVersion) return
    seatMap.value = res.data
    const qSeatId = requestedSeatId
    requestedSeatId = null
    if (qSeatId && (seatMap.value.seats || []).some((s) => s.id === qSeatId)) {
      selectedSeat.value = seatMap.value.seats.find((s) => s.id === qSeatId)
      requestAnimationFrame(() => document.querySelector('.seat-node.selected')?.scrollIntoView({ block: 'nearest', inline: 'nearest' }))
    } else if (selectedSeat.value) {
      selectedSeat.value = (seatMap.value.seats || []).find((s) => s.id === selectedSeat.value.id) || null
    } else if (seatMap.value.seats?.length) {
      selectedSeat.value = seatMap.value.seats.find((s) => s.displayState === 'AVAILABLE') || seatMap.value.seats[0]
    }
  } catch (e) {
    if (version === mapVersion) {
      seatMap.value = null
      selectedSeat.value = null
      showToast(e.message, 'error')
    }
  } finally { if (version === mapVersion) loadingMap.value = false }
}

async function loadPeakAdvice() {
  const version = ++peakVersion
  if (!selectedRoomId.value) return
  try {
    const res = await api.peakShift({ roomId: selectedRoomId.value, date: queryDate.value, startTime: startTime.value, endTime: endTime.value })
    if (version === peakVersion) peakAdvice.value = res.data || null
  } catch { if (version === peakVersion) peakAdvice.value = null }
}

async function loadRecommendations() {
  const version = ++recommendationVersion
  try {
    const res = await api.recommendSeats({ date: queryDate.value, startTime: startTime.value, endTime: endTime.value, preferWindow: filterWindow.value || '', preferPower: filterPower.value || '', preferLamp: filterLamp.value || '', limit: 3 })
    if (version !== recommendationVersion) return
    recommendationError.value = false
    recommendations.value = res.data.recommendations || []
  } catch {
    if (version !== recommendationVersion) return
    recommendationError.value = true
    recommendations.value = []
  }
}

let mineVersion = 0
async function loadMyActive() {
  const version = ++mineVersion
  try {
    const res = await api.myReservations()
    if (version !== mineVersion) return
    myReservations.value = res.data || []
    reservationsReady.value = true
  } catch { if (version === mineVersion) reservationsReady.value = false }
}
async function loadBookingRules() {
  if (bookingRules.value) return
  try { bookingRules.value = (await api.publicRules()).data } catch { /* 下次刷新重试 */ }
}

async function loadAllData() {
  const jobs = [loadRooms(), loadMyActive(), loadBookingRules()]
  if (viewLevel.value === 'room') {
    jobs.push(loadSeatMap(), loadPeakAdvice(), loadRecommendations(), loadQueue())
  }
  await Promise.all(jobs)
}

async function bookSeat(seatId, source, roomId=selectedRoomId.value) {
  if (bookingBusy.value || checkingChoice.value) return
  if (source!=='RECOMMEND' && (loadingMap.value || !mapCurrent.value || selectedSeat.value?.id!==seatId || !selectedDay.value?.valid || selectedSeat.value?.displayState!=='AVAILABLE')) return
  const body={seatId,reserveDate:queryDate.value,startTime:startTime.value,endTime:endTime.value,source}
  const originalRoom=selectedRoomId.value, originalSeat=selectedSeat.value?.id
  bookingBusy.value=true
  try {
    await api.createReservation(body)
    showToast('座位已锁定，请在开场前后 10 分钟内扫桌贴码签到')
    await Promise.allSettled([loadAllData(),refreshProfile()])
  } catch (e) {
    showToast(e.message,'error')
    if (!recoverableBookingError(e) || queryDate.value!==body.reserveDate || startTime.value!==body.startTime || endTime.value!==body.endTime || selectedRoomId.value!==originalRoom || originalSeat!==selectedSeat.value?.id || viewLevel.value!=='room') return
    sideTab.value='detail'
    requestedSeatId=Number(seatId)
    selectedRoomId.value=Number(roomId)
    bookingRules.value=null
    reservationsReady.value=false
    await Promise.allSettled([refreshProfile(),loadAllData()])
    await nextTick()
    if (selectedSeat.value?.id===Number(seatId)) drawer.value?.querySelector('.detail-panel')?.scrollIntoView({block:'start'})
  } finally { bookingBusy.value=false }
}

async function joinWaitlistForSeat(seat) {
  if (bookingBusy.value || checkingChoice.value || loadingMap.value || !mapCurrent.value || seatWait.value || !alternatives.value?.canWait) return
  bookingBusy.value = true
  try {
    const res=await api.joinWaitlist({roomId:seat.roomId,seatId:seat.id,reserveDate:queryDate.value,startTime:startTime.value,endTime:endTime.value,preferWindow:filterWindow.value,preferPower:filterPower.value})
    const w=res.data
    if (w?.id) {
      queueVersion++
      myQueue.value=[w,...myQueue.value.filter(item=>item.id!==w.id)]
    }
    showToast('已加入 '+seat.seatNo+' 座候补'+(w?.queuePosition ? '，当前第 '+w.queuePosition+' 位' : ''))
  } catch (e) { showToast(e.message,'error'); await Promise.allSettled([loadQueue(),loadSeatMap()]) }
  finally { bookingBusy.value=false }
}

function openQr(r) { qrModal.reservationId = r.id; qrModal.token = r.qrToken; qrModal.label = `${r.roomName} ${r.seatNo}`; qrModal.reserveDate = r.reserveDate; qrModal.startTime = r.startTime; qrModal.status = r.status; qrModal.open = true }
function openIncidentForReservation(r) { incModal.seatId = r.seatId; incModal.reservationId = r.id; incModal.seatLabel = `${r.roomName} ${r.seatNo}`; incModal.incidentType = 'BELONGINGS_LEFT'; incModal.description = `按时到达 ${r.seatNo} 座发现桌面遗留物品，申请馆员清台。`; incModal.requestReassign = true; incModal.open = true }
function openIncidentForSeat(s) {
  const myOnSeat = myReservations.value.find((r) => r.seatId === s.id && (r.status === 'PENDING_CHECKIN' || r.status === 'IN_USE'))
  incModal.seatId = s.id; incModal.reservationId = myOnSeat ? myOnSeat.id : null; incModal.seatLabel = `${seatMap.value?.room?.roomName || ''} ${s.seatNo}`; incModal.incidentType = 'BELONGINGS_LEFT'; incModal.description = `发现 ${s.seatNo} 座桌面遗留私人物品或超时占座，申请馆员清台。`; incModal.requestReassign = Boolean(myOnSeat); incModal.open = true
}
async function submitIncident() {
  incModal.submitting = true
  try { const res = await api.reportIncident({ seatId: incModal.seatId, reservationId: incModal.reservationId, incidentType: incModal.incidentType, description: incModal.description, requestReassign: incModal.requestReassign }); showToast(res.msg); incModal.open = false; await loadAllData() } catch (e) { showToast(e.message, 'error') } finally { incModal.submitting = false }
}
async function doTempLeave(r) { actionBusy.value = true; try { await api.tempLeave(r.id); showToast('已登记暂离'); await loadAllData() } catch (e) { showToast(e.message, 'error') } finally { actionBusy.value = false } }
async function doExtend(r) { actionBusy.value = true; try { await api.extendReservation(r.id, 60); showToast('已续约 1 小时'); await loadAllData() } catch (e) { showToast(e.message, 'error') } finally { actionBusy.value = false } }
async function doCheckOut(r) { if (!await askConfirm({ title: '确认签退', message: `确认签退并释放 ${r.seatNo} 座吗？`, danger: true })) return; actionBusy.value = true; try { await api.checkOut(r.id); showToast('已签退释放座位'); await Promise.all([loadAllData(), refreshProfile()]) } catch (e) { showToast(e.message, 'error') } finally { actionBusy.value = false } }
async function doCancel(r) { if (!await askConfirm({ title: '确认取消', message: `确认取消 ${r.seatNo} 预约吗？`, danger: true })) return; actionBusy.value = true; try { await api.cancelReservation(r.id); showToast('已取消'); await loadAllData() } catch (e) { showToast(e.message, 'error') } finally { actionBusy.value = false } }

function handleGlobalMutation() { loadAllData().catch(e => showToast(e.message, 'error')) }

let pendingRangeLoad = Promise.resolve()
watch([queryDate, startTime, endTime], () => {
  mapVersion++
  peakVersion++
  recommendationVersion++
  peakAdvice.value = null
  dismissPreview()
  recommendations.value = []
  pendingRangeLoad = loadAllData().catch(e => showToast(e.message, 'error'))
})
watch(selectedRoomId, () => {
  if (viewLevel.value === 'room') Promise.all([loadSeatMap(), loadPeakAdvice()])
})
watch([filterWindow, filterPower, filterLamp], () => {
  if (viewLevel.value === 'room') loadRecommendations()
})

onMounted(() => {
  handleGlobalMutation()
  pollTimer = setInterval(handleGlobalMutation, 25000)
  window.addEventListener('scroll', dismissPreview, true)
  window.addEventListener('resize', dismissPreview)
  window.addEventListener('campus-seat-mutated', handleGlobalMutation)
})
onBeforeUnmount(() => {
  clearInterval(pollTimer)
  if (pomoInterval) clearInterval(pomoInterval)
  window.removeEventListener('scroll', dismissPreview, true)
  window.removeEventListener('resize', dismissPreview)
  window.removeEventListener('campus-seat-mutated', handleGlobalMutation)
})
</script>

<style scoped>
.seat-wait-link { display:block; padding:10px; margin-top:10px; border-radius:6px; background:var(--brand-soft); color:var(--brand); text-align:center; font-size:13px; font-weight:650; }
.ws-shell {
  max-width: 1480px;
  width: 100%;
  margin: 0 auto;
  padding: 14px 20px 84px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.focus-strip {
  padding: 9px 14px;
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-left: 4px solid var(--brand);
  border-radius: 7px;
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}
.focus-strip.handover { background: var(--warn-soft); border-left-color: var(--warn); }
.fs-left { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.fs-timer { display: inline-flex; align-items: center; gap: 4px; color: var(--brand); font-weight: 700; font-variant-numeric: tabular-nums; }
.fs-timer.waiting { color: var(--warn); font-weight: 600; }
.handover-alert { color: var(--warn); font-weight: 700; }
.fs-right { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.pomo-pill {
  display: inline-flex; align-items: center; gap: 6px; padding: 3px 8px;
  border-radius: 5px; background: var(--bg-subtle); border: 1px solid var(--border);
  font-size: 12px; font-weight: 600; font-variant-numeric: tabular-nums;
}
.fs-actions { display: flex; gap: 5px; flex-wrap: wrap; }

.closing-banner {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  border: 1px solid #e9bc66;
  border-radius: 8px;
  background: #fff6dd;
  color: #794006;
  font-size: 13px;
}
.closing-banner.urgent { background: #fff0ef; color: #9b2020; border-color: #eb9992; }
.closing-banner > svg { flex: none; }
.closing-banner > div { display: flex; flex-wrap: wrap; gap: 3px 12px; }
.closing-banner button { margin-left: auto; flex: none; padding: 4px 9px; color: inherit; background: transparent; border: 1px solid currentColor; border-radius: 5px; cursor: pointer; }
html[data-ambience="night"] .closing-banner { background: #382a16; color: #ffda90; border-color: #886331; }
html[data-ambience="night"] .closing-banner.urgent { background: #401e24; color: #ffb8b1; border-color: #a0494b; }

.control-strip {
  overflow: visible;
  padding: 9px 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.cs-left, .cs-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.cs-right { flex: 1; justify-content: flex-end; min-width: 280px; }

.seg-group { display: inline-flex; border: 1px solid var(--border-strong); border-radius: 5px; overflow: hidden; background: var(--bg-subtle); }
.seg-btn { border: none; background: transparent; padding: 5px 11px; font-size: 12.5px; cursor: pointer; color: var(--text-secondary); font-weight: 500; transition: background 0.14s ease, color 0.14s ease; }
.seg-btn:hover:not(.active) { background: var(--bg-muted); color: var(--text-primary); }
.seg-btn.active { background: var(--brand); color: #fff; font-weight: 600; }
html[data-ambience="night"] .seg-btn.active { color: #051618; }

.cs-timeline { flex: 0 0 100%; min-width: 0; overflow: visible; }
.quick-slots { display: flex; flex-wrap: wrap; gap: 4px; }
.slot-active { background: var(--brand-soft); border-color: var(--brand-border); color: var(--brand); font-weight: 600; }

.quick-find-box {
  position: relative;
  display: flex;
  align-items: center;
  flex: 1;
  max-width: 340px;
  min-width: 200px;
  background: var(--bg-subtle);
  border: 1px solid var(--border-strong);
  border-radius: 5px;
  padding: 0 8px;
  height: 30px;
}
.quick-find-box:focus-within { border-color: var(--brand); background: var(--bg-card); }
.qf-icon { color: var(--text-muted); flex-shrink: 0; margin-right: 6px; }
.qf-input { border: none; background: transparent; outline: none; width: 100%; font-size: 12.5px; color: var(--text-primary); }
.qf-clear { border: none; background: transparent; color: var(--text-muted); cursor: pointer; font-size: 15px; line-height: 1; padding: 0 2px; }
.smart-link { color: var(--text-secondary); }

/* 右下角悬浮扫码入座大按钮 */
.checkin-fab {
  position: fixed;
  right: 26px;
  bottom: 26px;
  z-index: 40;
  display: inline-flex;
  align-items: center;
  gap: 11px;
  padding: 11px 20px 11px 15px;
  border-radius: 999px;
  background: var(--brand);
  color: #ffffff;
  text-decoration: none;
  border: 1px solid rgba(255, 255, 255, 0.18);
  box-shadow: 0 10px 26px rgba(15, 58, 44, 0.28), 0 2px 6px rgba(0, 0, 0, 0.12);
  transition: transform 0.18s ease, box-shadow 0.18s ease, filter 0.18s ease;
}
.checkin-fab:hover {
  transform: translateY(-2px);
  filter: brightness(1.06);
  box-shadow: 0 14px 32px rgba(15, 58, 44, 0.34);
}
.checkin-fab:focus-visible {
  outline: 3px solid var(--brand-border);
  outline-offset: 3px;
}
.checkin-fab.urgent {
  box-shadow: 0 0 0 4px rgba(27, 89, 69, 0.2), 0 12px 28px rgba(15, 58, 44, 0.36);
}
.fab-icon-wrap {
  position: relative;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.16);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.fab-pulse-dot {
  position: absolute;
  top: 2px;
  right: 2px;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #4ade80;
  box-shadow: 0 0 0 0 rgba(74, 222, 128, 0.7);
  animation: fabPulse 1.8s ease-out infinite;
}
@keyframes fabPulse {
  0% { box-shadow: 0 0 0 0 rgba(74, 222, 128, 0.75); }
  70% { box-shadow: 0 0 0 8px rgba(74, 222, 128, 0); }
  100% { box-shadow: 0 0 0 0 rgba(74, 222, 128, 0); }
}
@media (prefers-reduced-motion: reduce) {
  .fab-pulse-dot { animation: none; }
}
.fab-text {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
}
.fab-text strong {
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 0.4px;
}
.fab-text small {
  font-size: 11.5px;
  opacity: 0.88;
  margin-top: 2px;
}
html[data-ambience="night"] .checkin-fab {
  color: #051618;
  box-shadow: 0 10px 28px rgba(45, 212, 191, 0.28);
}
html[data-ambience="night"] .fab-icon-wrap {
  background: rgba(5, 22, 24, 0.14);
}
@media (max-width: 720px) {
  .checkin-fab {
    right: 16px;
    bottom: 16px;
    padding: 10px 16px 10px 12px;
  }
}

.nlp-intent-note {
  display: flex; justify-content: space-between; align-items: center;
  padding: 6px 12px; border-radius: 5px; background: var(--brand-soft);
  border: 1px solid var(--brand-border); color: var(--brand); font-size: 12.5px; font-weight: 600;
}
.link-reset { border: none; background: transparent; color: var(--brand); text-decoration: underline; cursor: pointer; font-size: 12px; }

/* 二级房间子导航栏 */
.room-subbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.rs-left, .rs-right { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.room-switcher { width: auto; min-width: 225px; height: 31px; padding: 2px 10px; font-weight: 600; font-size: 13px; }
.facility-checks { display: flex; align-items: center; gap: 10px; }
.chk { display: inline-flex; align-items: center; gap: 4px; font-size: 12.5px; color: var(--text-secondary); cursor: pointer; }
.view-toggle { display: inline-flex; border: 1px solid var(--border-strong); border-radius: 5px; overflow: hidden; }
.vt-btn { border: none; background: var(--bg-card); padding: 4px 10px; font-size: 12px; cursor: pointer; color: var(--text-secondary); transition: background 0.14s ease, color 0.14s ease; }
.vt-btn:hover:not(.active) { background: var(--bg-subtle); color: var(--text-primary); }
.vt-btn.active { background: var(--brand-soft); color: var(--brand); font-weight: 600; }

.peak-bar { padding: 7px 12px; background: var(--warn-soft); border: 1px solid rgba(166, 98, 11, 0.35); border-radius: 6px; display: flex; justify-content: space-between; align-items: center; font-size: 12.5px; color: var(--warn); }

.ws-split {
  display: grid;
  grid-template-columns: minmax(0, 7.4fr) minmax(290px, 2.6fr);
  gap: 14px;
  align-items: start;
}
.plan-stage { padding: 10px; }

.side-drawer { display: flex; flex-direction: column; }
.side-tabs { display: grid; grid-template-columns: repeat(2, 1fr); border-bottom: 1px solid var(--border); }
.st-tab { padding: 10px 6px; border: none; background: transparent; font-size: 13px; font-weight: 600; color: var(--text-secondary); cursor: pointer; border-bottom: 2px solid transparent; transition: color 0.14s ease, background 0.14s ease; }
.st-tab:hover:not(.active) { color: var(--text-primary); background: var(--bg-hover); }
.st-tab.active { color: var(--brand); border-bottom-color: var(--brand); background: var(--bg-subtle); }
.side-body { padding: 14px; }
.detail-panel { scroll-margin-top:105px; }
.dp-head { display: flex; justify-content: space-between; align-items: center; font-size: 15.5px; }
.seat-repair-row { display:flex; flex-wrap:wrap; align-items:center; justify-content:space-between; gap:6px; margin-top:8px; color:var(--text-secondary); font-size:12px; }
.seat-repair-row a { color:var(--brand); font-weight:650; padding:4px 7px; background:var(--brand-soft); border-radius:5px; text-decoration:none; }
.dp-meta { font-size: 12.5px; color: var(--text-secondary); margin-top: 5px; }
.day-float { position:fixed; z-index:120; pointer-events:none; max-height:calc(100dvh - 20px); }
.plan-stage,.side-drawer { min-width:0; }
.side-drawer { scroll-margin-top:102px; }
.report-link { width: 100%; border: none; background: transparent; color: var(--warn); font-size: 12px; text-decoration: underline; cursor: pointer; margin-top: 8px; }
.side-divider { height: 1px; background: var(--border); margin: 14px 0; }
.rec-head { display: flex; justify-content: space-between; align-items: center; font-size: 13px; font-weight: 600; margin-bottom: 8px; }
.rec-compact-list { display: flex; flex-direction: column; gap: 8px; }
.rec-compact { padding: 9px 10px; border: 1px solid var(--border); border-radius: 6px; background: var(--bg-subtle); }
.rc-top { display: flex; justify-content: space-between; font-size: 13px; }
.rc-tag { color: var(--brand); font-weight: 600; font-size: 11.5px; }
.rec-compact p { margin: 4px 0 6px; font-size: 12px; color: var(--text-secondary); line-height: 1.45; }
.rc-foot { display: flex; justify-content: space-between; align-items: center; font-size: 11.5px; color: var(--text-muted); }

.team-mine-list { display: flex; flex-direction: column; gap: 8px; }
.tm-card { padding: 9px 11px; border: 1px solid var(--border); border-radius: 6px; background: var(--bg-subtle); }
.team-code-box { margin-top: 12px; padding: 10px 12px; background: var(--brand-soft); border: 1px solid var(--brand-border); border-radius: 6px; color: var(--brand); font-size: 13px; }

@media (max-width: 1100px) {
  .ws-split { grid-template-columns: minmax(0,1fr); }
  .cs-right { justify-content: flex-start; min-width: 0; width: 100%; }
  .quick-find-box { max-width: none; }
}
@media(max-width:520px) {
  .ws-shell { padding-inline:10px; }
  .room-subbar, .rs-left, .rs-right { gap:7px; min-width:0; }
  .rs-left, .rs-right { width:100%; }
  .room-switcher { flex:1 1 190px; min-width:0; max-width:100%; }
  .control-strip,.side-body { padding-inline:10px; }
  .peak-bar { flex-wrap:wrap; }
  .plan-stage { padding:5px; }
  .quick-find-box { min-width:0; flex-basis:100%; }
  .cs-left, .cs-right { flex-basis:100%; min-width:0; }
}
</style>
