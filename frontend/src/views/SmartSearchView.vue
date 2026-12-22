<template>
  <main class="page-container smart-page">
    <!-- 顶部一句话找座 Hero 区 -->
    <section class="card hero-search-card">
      <div class="hero-top">
        <div>
          <h1 class="hero-title">智能找座</h1>
          <p class="hero-sub">输入日期、时段和座位偏好，也可以安排连续几天的自习。</p>
        </div>
        <router-link to="/" class="btn btn-sm">返回空间导览台</router-link>
      </div>

      <form @submit.prevent="runSearch" class="hero-form">
        <input
          v-model.trim="queryText"
          class="input hero-input"
          autocomplete="off"
          aria-label="输入自然语言找座需求"
          placeholder="例如：明天下午2点到6点，3楼靠窗带插座；或未来3天每天下午静音区错峰排程…"
        />
        <button type="submit" class="btn btn-primary hero-btn" :disabled="searching || !queryText">
          <Search :size="15" aria-hidden="true" /> {{ searching ? '正在智能匹配…' : '立即找座' }}
        </button>
      </form>

      <div class="prompt-chips">
        <span class="chip-label">快捷示例：</span>
        <button v-for="ex in promptExamples" :key="ex.label" type="button" class="chip-item" @click="useExample(ex.query)">
          {{ ex.label }}
        </button>
      </div>

      <p v-if="relaxed" class="helper-text" role="status">原条件下没有空座。以下为放宽楼层、区域或台灯条件后的备选，请核对后再预约。</p>
      <div v-if="parsedIntent" class="intent-ribbon">
        <span class="ir-badge">已识别意图</span>
        <span>{{ parsedIntent.summaryText }}</span>
        <span v-if="parsedIntent.date" class="ir-tag">{{ parsedIntent.date }}</span>
        <span v-if="parsedIntent.startTime" class="ir-tag">{{ parsedIntent.startTime }}–{{ parsedIntent.endTime }}</span>
        <span v-if="parsedIntent.preferWindow" class="ir-tag">靠窗</span>
        <span v-if="parsedIntent.preferPower" class="ir-tag">电源插座</span>
        <span v-if="parsedIntent.preferLamp" class="ir-tag">护眼台灯</span>
      </div>
    </section>

    <!-- 双栏工作区：左 60% 候选座位推荐，右 40% 多日错峰排程台 -->
    <div class="smart-split">
      <section class="card">
        <div class="card-header">
          <h3 class="card-title"><Compass :size="16" /> 座位对比（{{ candidates.length }}）</h3>
          <button class="btn btn-sm" :disabled="searching || bookingBusy" @click="loadDefaultCandidates">刷新推荐</button>
        </div>
        <div class="card-body">
          <div v-if="recovery" class="recovery" role="status">
            <b>{{ recovery.label }}</b><span>{{ recovery.reason }}</span>
            <router-link class="btn btn-sm" :to="{ path:'/', query:recovery.query }">查看换座与改时方案</router-link>
          </div>
          <div v-if="searching" class="loading-inline">正在综合实时余位与偏好进行匹配…</div>
          <SeatComparison v-else-if="candidates.length" :rows="candidates" :date="selection.date" :start="selection.start" :end="selection.end"
            :busy="bookingBusy || applyingPlan" @locate="locateInBlueprint" @book="bookCandidate" />
          <div v-else class="empty-state" role="status">{{ searchError || '这个时段没有符合条件的空座，请调整时间或座位偏好。' }}</div>
        </div>
      </section>

      <section class="card">
        <div class="card-header">
          <h3 class="card-title"><CalendarRange :size="16" /> 多日错峰学习排程</h3>
          <span class="helper-text">按日期选择低负荷时段</span>
        </div>
        <div class="card-body">
          <form @submit.prevent="buildStudyPlan" class="plan-form">
            <div class="pf-row">
              <div class="form-group" style="margin-bottom: 0;">
                <label class="form-label" for="plan-days">排程天数</label>
                <select id="plan-days" v-model.number="planForm.days" class="select">
                  <option :value="2">未来 2 天</option>
                  <option :value="3">未来 3 天</option>

                </select>
              </div>
              <div class="form-group" style="margin-bottom: 0;">
                <label class="form-label" for="plan-room">指定自习室</label>
                <select id="plan-room" v-model="planForm.roomId" class="select">
                  <option value="">智能全馆择优</option>
                  <option v-for="r in rooms" :key="r.id" :value="r.id">{{ r.roomName }}</option>
                </select>
              </div>
            </div>

            <div class="pf-row" style="margin-top: 10px;">
              <div class="form-group" style="margin-bottom: 0;">
                <label class="form-label" for="plan-start">每日开始</label>
                <select id="plan-start" v-model="planForm.startTime" class="select" @change="ensureValidEnd(planForm)">
                  <option v-for="t in allTicks" :disabled="toMinutes(t) > CLOSE - MIN_DURATION" :key="t" :value="t">{{ t }}</option>
                </select>
              </div>
              <div class="form-group" style="margin-bottom: 0;">
                <label class="form-label" for="plan-end">每日结束</label>
                <select id="plan-end" v-model="planForm.endTime" class="select">
                  <option v-for="t in allTicks" :disabled="toMinutes(t) < toMinutes(planForm.startTime) + MIN_DURATION" :key="t" :value="t">{{ t }}</option>
                </select>
              </div>
            </div>

            <div class="pf-chks">
              <label><input type="checkbox" v-model="planForm.preferWindow" /> 靠窗</label>
              <label><input type="checkbox" v-model="planForm.preferPower" /> 电源</label>
              <label><input type="checkbox" v-model="planForm.preferLamp" /> 台灯</label>
            </div>

            <button type="submit" class="btn btn-primary" style="width: 100%;" :disabled="planBusy">
              {{ planBusy ? '正在规划错峰排程…' : '生成多日错峰学习计划' }}
            </button>
          </form>

          <div v-if="studyPlan.length" class="plan-result">
            <div class="pr-head">
              <strong>已规划 {{ studyPlan.length }} 日工位方案</strong>
              <button type="button" class="btn btn-primary btn-sm" :disabled="applyingPlan" @click="lockAllPlan">
                {{ applyingPlan ? '批量锁定中…' : '一键锁全期' }}
              </button>
            </div>
            <div class="pr-list">
              <div v-for="step in studyPlan" :key="step.date + '-' + step.seat.seatId" class="pr-item">
                <div class="pri-left">
                  <div class="pri-date">{{ step.date }} · {{ step.startTime }}–{{ step.endTime }}</div>
                  <div class="pri-seat">
                    {{ step.seat.roomCode }} 室 {{ step.seat.seatNo }} ·
                    <span v-if="step.predictedPeakRate != null">{{ step.sampleDays ? '预计峰值' : '已锁座峰值' }} {{ Math.round(step.predictedPeakRate) }}%</span>
                    <span v-else>暂无负荷数据</span>
                  </div>
                </div>
                <button type="button" class="btn btn-sm" :disabled="bookingBusy" @click="bookPlanSingle(step)">锁本日</button>
              </div>
            </div>
          </div>
          <div v-else class="empty-state" style="padding: 18px 10px;">
            可在上方生成多日计划，或在自然语言搜索里输入“未来3天...”自动规划
          </div>
        </div>
      </section>
    </div>
  </main>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Search, Compass, CalendarRange } from 'lucide-vue-next'
import { recoverableBookingError } from '../utils/bookingAlternatives.js'
import SeatComparison from '../components/SeatComparison.vue'
import { api } from '../api/http'
import { refreshProfile, showToast } from '../stores/auth'
import { liveDate } from '../stores/realtime'
import { allTicks, CLOSE, MIN_DURATION, toMinutes, ensureValidEnd } from '../utils/reservationTime'

const router = useRouter()

const queryText = ref('')
const searching = ref(false)
const parsedIntent = ref(null)
const relaxed = ref(false)
let searchVersion = 0
const candidates = ref([])
const studyPlan = ref([])
const rooms = ref([])
const bookingBusy = ref(false)
const planBusy = ref(false)
const applyingPlan = ref(false)

const promptExamples = [
  { label: '明天下午3楼靠窗带插座', query: '明天下午两点到六点，3楼靠窗带插座' },
  { label: '今晚18:00到21:00四楼写代码', query: '今天晚上18:00到21:00，4楼插座和台灯' },
  { label: '未来3天每天下午静音区错峰排程', query: '未来3天每天下午两点到五点半，安静带电源错峰排程' },
  { label: '明天上午2楼小组讨论区', query: '明天上午09:00到12:00，2楼讨论区带电源' }
]

const planForm = reactive({
  days: 3,
  roomId: '',
  startTime: '14:00',
  endTime: '17:30',
  preferWindow: true,
  preferPower: true,
  preferLamp: false
})

const searchError = ref('')
const recovery = ref(null)
function offerRecovery(c,range,error,intent) {
  if (!recoverableBookingError(error) || !c?.roomId || !c?.seatId) return
  const query={roomId:c.roomId,seatId:c.seatId,date:range.date,start:range.start,end:range.end}
  for (const k of ['preferWindow','preferPower','preferLamp']) if (intent?.[k]) query[k]='1'
  recovery.value={query,label:c.roomCode+' 室 · '+c.seatNo+' · '+range.date+' '+range.start+'–'+range.end,reason:error.message}
}
const selection = computed(() => ({
  date: parsedIntent.value?.date || lastQueryDate.value || getDefaultTomorrow(),
  start: parsedIntent.value?.startTime || '14:00',
  end: parsedIntent.value?.endTime || '17:30'
}))

function useExample(q) {
  queryText.value = q
  runSearch()
}

async function runSearch() {
  if (!queryText.value) return
  recovery.value=null
  const version = ++searchVersion
  searching.value = true
  try {
    searchError.value = ''
    const res = await api.nlpBook(queryText.value)
    if (version !== searchVersion) return
    const d = res.data || {}
    relaxed.value = Boolean(d.relaxedFallback)
    parsedIntent.value = d.parsedIntent || null
    candidates.value = d.candidates || []
    studyPlan.value = Array.isArray(d.studyPlan) ? d.studyPlan : []
    if (!candidates.value.length) {
      showToast('该时段暂无完全符合条件的空座，已为你保留条件，可微调时段或区域', 'warn')
    }
  } catch (e) {
    if (version === searchVersion) {
      candidates.value = []
      studyPlan.value = []
      parsedIntent.value = null
      relaxed.value = false
      searchError.value = '找座暂时失败，请重新提交需求。'
      showToast(e.message, 'error')
    }
  } finally {
    if (version === searchVersion) searching.value = false
  }
}

const lastQueryDate = ref('')

function getDefaultTomorrow() {
  const d = new Date(liveDate.value + 'T12:00:00')
  d.setDate(d.getDate() + 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

async function loadDefaultCandidates() {
  recovery.value=null
  const version = ++searchVersion
  searching.value = true
  try {
    searchError.value = ''
    const tomorrow = getDefaultTomorrow()
    const targetDate = parsedIntent.value?.date || tomorrow || liveDate.value
    lastQueryDate.value = targetDate
    const sTime = parsedIntent.value?.startTime || '14:00'
    const eTime = parsedIntent.value?.endTime || '17:30'
    const intent = parsedIntent.value || {}
    const res = await api.recommendSeats({ date: targetDate, startTime: sTime, endTime: eTime,
      roomType: intent.roomType, floor: intent.floor, preferLamp: intent.preferLamp,
      preferWindow: intent.preferWindow, preferPower: intent.preferPower, limit: 6 })
    if (version !== searchVersion) return
    relaxed.value = false
    candidates.value = res.data?.recommendations || []
  } catch (e) {
    if (version === searchVersion) {
      candidates.value = []
      searchError.value = '推荐暂时无法加载，请点击刷新推荐。'
      showToast(e.message, 'error')
    }
  } finally {
    if (version === searchVersion) searching.value = false
  }
}

function locateInBlueprint(c) {
  const { date:targetDate, start:sTime, end:eTime } = selection.value
  router.push({
    path: '/',
    query: {
      roomId: String(c.roomId),
      seatId: String(c.seatId),
      date: targetDate,
      start: sTime,
      end: eTime
    }
  })
}

async function bookCandidate(c) {
  if (bookingBusy.value || !candidates.value.some(s => s.seatId === c.seatId)) return
  const version = searchVersion
  const range = {...selection.value}, intent = parsedIntent.value
  recovery.value=null
  bookingBusy.value = true
  try {
    const { date:targetDate, start:sTime, end:eTime } = selection.value
    await api.createReservation({
      seatId: c.seatId,
      reserveDate: targetDate,
      startTime: sTime,
      endTime: eTime,
      source: parsedIntent.value ? 'NLP' : 'RECOMMEND'
    })
    showToast(`已锁定 ${c.roomCode} 室 ${c.seatNo} 座（${targetDate} ${sTime}–${eTime}）`)
    if (version === searchVersion) candidates.value = candidates.value.filter(item => item.seatId !== c.seatId)
    await refreshProfile().catch(()=>showToast('预约已成功，个人信息暂未刷新','warn'))
  } catch (e) {
    if (version === searchVersion) {
      offerRecovery(c,range,e,intent)
      if (recovery.value) candidates.value=candidates.value.filter(item=>item.seatId!==c.seatId)
    }
    showToast(e.message, 'error')
  } finally {
    bookingBusy.value = false
  }
}

async function buildStudyPlan() {
  planBusy.value = true
  studyPlan.value = []
  try {
    const res = await api.generateStudyPlan({
      days: planForm.days,
      roomId: planForm.roomId || null,
      startTime: planForm.startTime,
      endTime: planForm.endTime,
      preferWindow: planForm.preferWindow,
      preferPower: planForm.preferPower,
      preferLamp: planForm.preferLamp
    })
    studyPlan.value = res.data?.items || res.data || []
    if (!studyPlan.value.length) {
      showToast('所选条件下暂无足够连续空座可规划', 'warn')
    } else {
      const missing = planForm.days - studyPlan.value.length
      if (missing > 0) showToast('已安排 ' + studyPlan.value.length + ' 天，其余日期没有符合条件的空座', 'warn')
      else showToast('已生成 ' + studyPlan.value.length + ' 天错峰学习方案')
    }
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    planBusy.value = false
  }
}

async function bookPlanSingle(step) {
  if (bookingBusy.value || applyingPlan.value) return
  recovery.value=null
  const version=searchVersion
  bookingBusy.value = true
  try {
    await api.createReservation({
      seatId: step.seat.seatId,
      reserveDate: step.date,
      startTime: step.startTime,
      endTime: step.endTime,
      source: 'NLP',
      remark: '多日错峰学习排程'
    })
    studyPlan.value = studyPlan.value.filter(item => item.date !== step.date)
    showToast('已锁定 ' + step.date + ' ' + step.seat.seatNo)
    await refreshProfile().catch(()=>showToast('预约已成功，个人信息暂未刷新','warn'))
  } catch (e) {
    if (version===searchVersion) offerRecovery(step.seat,{date:step.date,start:step.startTime,end:step.endTime},e,null)
    showToast(e.message, 'error')
  } finally {
    bookingBusy.value = false
  }
}

async function lockAllPlan() {
  if (!studyPlan.value.length) return
  applyingPlan.value = true
  try {
    const res = await api.applyStudyPlan(
      studyPlan.value.map((s) => ({
        seatId: s.seat.seatId,
        reserveDate: s.date,
        startTime: s.startTime,
        endTime: s.endTime
      }))
    )
    const skipped = res.data?.skipped || []
    const count = res.data?.createdCount ?? 0
    showToast('成功预约 ' + count + ' 天' + (skipped.length ? '，未成功：' + skipped.join('；') : ''), skipped.length ? 'warn' : 'success')
    const created = new Set((res.data?.created || []).map(r => r.reserveDate))
    studyPlan.value = studyPlan.value.filter(step => !created.has(step.date))
    await refreshProfile()
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    applyingPlan.value = false
  }
}

onMounted(async () => {
  try {
    const rRes = await api.listRooms()
    rooms.value = rRes.data || []
  } catch {
    rooms.value = []
  }
  if (!searchVersion) await loadDefaultCandidates()
})
</script>

<style scoped>
.recovery { display:flex; flex-wrap:wrap; gap:8px; align-items:center; padding:12px; margin-bottom:12px; border-left:3px solid var(--warn); background:var(--warn-soft); font-size:13px; line-height:1.6; }
.recovery b { width:100%; }
.recovery a { color:var(--brand); }
.smart-page { display: flex; flex-direction: column; gap: 14px; }
.hero-search-card { padding: 18px 20px; }
.hero-top { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; margin-bottom: 12px; flex-wrap: wrap; }
.hero-title { margin: 0 0 4px; font-size: 18px; display: flex; align-items: center; gap: 7px; color: var(--brand); }
.hero-sub { margin: 0; font-size: 13px; color: var(--text-secondary); }
.hero-form { display: flex; gap: 10px; }
.hero-input { flex: 1; height: 42px; font-size: 14.5px; padding: 8px 14px; }
.hero-btn { height: 42px; padding: 0 20px; font-size: 14px; }

.prompt-chips { margin-top: 10px; display: flex; align-items: center; gap: 7px; flex-wrap: wrap; }
.chip-label { font-size: 12px; color: var(--text-muted); }
.chip-item { border: 1px solid var(--border-strong); background: var(--bg-subtle); color: var(--text-secondary); border-radius: 5px; padding: 4px 10px; font-size: 12px; cursor: pointer; transition: border-color 0.14s ease, color 0.14s ease, background 0.14s ease; }
.chip-item:hover { border-color: var(--brand); color: var(--brand); background: var(--brand-soft); }

.intent-ribbon { margin-top: 12px; padding: 8px 12px; border-radius: 6px; background: var(--brand-soft); border: 1px solid var(--brand-border); display: flex; align-items: center; gap: 8px; flex-wrap: wrap; font-size: 13px; color: var(--brand); font-weight: 600; }
.ir-badge { background: var(--brand); color: #fff; padding: 1px 7px; border-radius: 4px; font-size: 11.5px; }
html[data-ambience="night"] .ir-badge { color: #06181a; }
.ir-tag { padding: 1px 7px; border-radius: 4px; background: var(--bg-card); border: 1px solid var(--brand-border); font-size: 12px; }

.smart-split { display:grid; grid-template-columns:minmax(0,1.85fr) minmax(322px,1fr); gap:14px; align-items:start; }
.smart-split > section,.hero-input,.form-group,.pf-row > *, .pri-left { min-width:0; }
.smart-split .card-header { flex-wrap:wrap; }
.pf-row select { width:100%; min-width:0; max-width:100%; }
.pf-row { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
.pf-chks { display: flex; gap: 14px; margin: 12px 0; font-size: 13px; color: var(--text-secondary); }
.pf-chks label { display: inline-flex; align-items: center; gap: 4px; cursor: pointer; }

.plan-result { margin-top: 14px; border-top: 1px solid var(--border); padding-top: 12px; }
.pr-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.pr-list { display: flex; flex-direction: column; gap: 8px; }
.pr-item { display: flex; justify-content: space-between; align-items: center; padding: 8px 10px; border: 1px solid var(--border); border-radius: 6px; background: var(--bg-subtle); }
.pri-date { font-weight: 700; font-size: 13px; }
.pri-seat { font-size: 12px; color: var(--text-secondary); }

@media (max-width: 1060px) {
  .smart-split { grid-template-columns:minmax(0,1fr); }
}
@media(max-width:600px) {
  .smart-page { padding:10px; gap:10px; }
  .smart-split { gap:10px; }
  .hero-search-card,.smart-split .card-body,.smart-split .card-header { padding:10px; }
  .hero-top > div { display:contents; } .hero-top { align-items:center; gap:7px; }
  .hero-title { margin:0; font-size:16px; } .hero-sub { display:none; }
  .hero-form { gap:6px; } .hero-input { padding:6px 8px; font-size:14px; } .hero-btn { padding:0 9px; }
  .prompt-chips { gap:5px; } .chip-label { display:none; } .chip-item { font-size:11.5px; padding-inline:5px; }
  .pf-row { grid-template-columns:repeat(2,minmax(0,1fr)); } .pf-chks,.pr-head,.pr-item { flex-wrap:wrap; gap:8px; }
}
</style>
