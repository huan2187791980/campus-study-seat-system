<template>
  <main class="page-container">
    <div class="nlp-layout">
      <header class="page-head">
        <div>
          <h1 class="page-heading">自然语言找座与周期错峰排程</h1>
          <p class="page-desc">用日常口语描述单次找座需求或连续 2–3 天复习计划，系统结合各室负荷预测自动避开高峰并匹配真实空闲座位。</p>
        </div>
      </header>

      <section class="card">
        <div class="card-body">
          <form class="nlp-form" @submit.prevent="runSearch">
            <textarea
              v-model.trim="query"
              class="textarea"
              rows="3"
              style="font-size: 15px;"
              placeholder="例如：明天下午两点到六点，3 楼靠窗带电源的安静位置；或：未来 3 天每天下午两点到五点半安静带电源"
            ></textarea>
            <div class="nlp-actions">
              <div class="sample-links">
                <span class="sample-prefix">常用表达：</span>
                <button
                  v-for="s in examples"
                  :key="s"
                  type="button"
                  class="sample-btn"
                  @click="useExample(s)"
                >
                  {{ s }}
                </button>
              </div>
              <button type="submit" class="btn btn-primary" style="height: 38px; padding: 0 18px;" :disabled="searching || !query">
                <Search :size="15" />
                <span>{{ searching ? '正在解析并调度空座...' : '识别需求并匹配座位' }}</span>
              </button>
            </div>
          </form>

          <!-- 干净克制的识别结果（彻底隐藏后台引擎代号与冗余胶囊） -->
          <div v-if="result" class="recognized-bar">
            <div class="rb-main">
              <strong>已识别：</strong>
              <span>{{ result.parsedIntent.summaryText }}</span>
            </div>
            <div v-if="result.relaxedFallback" class="rb-note">
              注：严格匹配房间该时段已满，已自动扩展至相邻楼层同配置空闲座位。
            </div>
          </div>
        </div>
      </section>

      <!-- 若为多日学习计划：展示错峰排程方案与一键批量锁定 -->
      <section class="card" v-if="result?.studyPlan?.length">
        <div class="card-header">
          <h2 class="card-title">
            <CalendarRange :size="17" :stroke-width="1.8" />
            <span>周期错峰自习排程方案（共 {{ result.studyPlan.length }} 日）</span>
          </h2>
          <button
            class="btn btn-primary btn-sm"
            :disabled="applyingPlan"
            @click="lockEntirePlan"
          >
            {{ applyingPlan ? '正在批量锁定...' : '一键锁定全部排程' }}
          </button>
        </div>
        <div class="card-body">
          <div class="table-wrap">
            <table class="data-table">
              <thead>
                <tr>
                  <th>日程</th>
                  <th>日期与时段</th>
                  <th>调度自习室与座位</th>
                  <th>该时段预测峰值</th>
                  <th>推荐依据</th>
                  <th>单日操作</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="step in result.studyPlan" :key="step.date">
                  <td><strong>第 {{ step.dayIndex }} 天</strong></td>
                  <td>{{ step.date }} {{ step.startTime }}–{{ step.endTime }}</td>
                  <td>
                    <strong>{{ step.seat.roomName }} · {{ step.seat.seatNo }}</strong>
                    <div class="helper-text">{{ formatEquip(step.seat) }}</div>
                  </td>
                  <td>约 {{ Math.round(step.predictedPeakRate) }}%</td>
                  <td style="color: var(--text-secondary);">{{ step.seat.reasonText }}</td>
                  <td>
                    <button
                      class="btn btn-sm"
                      :disabled="bookingId === step.seat.seatId + step.date"
                      @click="bookSingleDay(step)"
                    >
                      单独预约
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </section>

      <!-- 单日实时可预约候选座位 -->
      <section class="card" v-if="result">
        <div class="card-header">
          <h2 class="card-title">
            <CheckCircle2 :size="17" :stroke-width="1.8" />
            <span>{{ result.parsedIntent.date }} {{ result.parsedIntent.startTime }}–{{ result.parsedIntent.endTime }} 可约推荐位</span>
          </h2>
          <span class="helper-text">共筛选出 {{ result.totalAvailable }} 个空闲候选位</span>
        </div>
        <div class="card-body">
          <div v-if="result.candidates && result.candidates.length" class="cand-grid">
            <div v-for="c in result.candidates" :key="c.seatId" class="cand-card">
              <div class="cc-top">
                <div>
                  <div class="cc-seat">{{ c.roomName }} · {{ c.seatNo }}</div>
                  <div class="cc-sub">{{ c.floor }} 楼 · {{ formatEquip(c) }}</div>
                </div>
                <span class="cc-basis">{{ c.recommendTag }}</span>
              </div>
              <p class="cc-reason">{{ c.reasonText }}</p>
              <div class="cc-foot">
                <span class="helper-text">{{ c.zoneLabel }}</span>
                <button
                  class="btn btn-primary btn-sm"
                  :disabled="bookingId === c.seatId"
                  @click="bookCandidate(c)"
                >
                  {{ bookingId === c.seatId ? '锁定中...' : '确认预约此座' }}
                </button>
              </div>
            </div>
          </div>
          <div v-else class="empty-state">
            该时段所有自习室均已约满，建议在上方修改时段或前往空间调度台加入候补队列。
          </div>
        </div>
      </section>
    </div>
  </main>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { Search, CheckCircle2, CalendarRange } from 'lucide-vue-next'
import { api } from '../api/http'
import { refreshProfile, showToast } from '../stores/auth'

const router = useRouter()
const query = ref('明天下午两点到六点，3 楼靠窗带电源的安静位置')
const searching = ref(false)
const bookingId = ref(null)
const applyingPlan = ref(false)
const result = ref(null)

const examples = [
  '明天下午两点到六点，3 楼靠窗带电源的安静位置',
  '未来 3 天每天下午两点到五点半，安静带电源错峰排程',
  '明天晚上 18:30 到 21:30，4 楼写代码要有插座和台灯',
  '后天上午九点到十二点，2 楼小组研讨区'
]

function formatEquip(c) {
  const arr = []
  if (c.hasWindow) arr.push('靠窗')
  if (c.hasPower) arr.push('电源')
  if (c.hasLamp) arr.push('台灯')
  return arr.length ? arr.join(' · ') : '标准桌面'
}

function useExample(text) {
  query.value = text
  runSearch()
}

async function runSearch() {
  if (!query.value) return
  searching.value = true
  try {
    const res = await api.nlpBook(query.value)
    result.value = res.data
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    searching.value = false
  }
}

async function bookCandidate(c) {
  bookingId.value = c.seatId
  try {
    const intent = result.value.parsedIntent
    await api.createReservation({
      seatId: c.seatId,
      reserveDate: intent.date,
      startTime: intent.startTime,
      endTime: intent.endTime,
      source: 'NLP',
      remark: `自然语言选座：${query.value.slice(0, 48)}`
    })
    showToast(`已锁定 ${c.roomName} ${c.seatNo} 座`)
    await refreshProfile()
    router.push('/my')
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    bookingId.value = null
  }
}

async function bookSingleDay(step) {
  const key = step.seat.seatId + step.date
  bookingId.value = key
  try {
    await api.createReservation({
      seatId: step.seat.seatId,
      reserveDate: step.date,
      startTime: step.startTime,
      endTime: step.endTime,
      source: 'NLP',
      remark: '周期错峰排程预约'
    })
    showToast(`已锁定 ${step.date} ${step.seat.roomName} ${step.seat.seatNo}`)
    await refreshProfile()
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    bookingId.value = null
  }
}

async function lockEntirePlan() {
  if (!result.value?.studyPlan?.length) return
  applyingPlan.value = true
  try {
    const payload = result.value.studyPlan.map((s) => ({
      seatId: s.seat.seatId,
      reserveDate: s.date,
      startTime: s.startTime,
      endTime: s.endTime
    }))
    const res = await api.applyStudyPlan(payload)
    showToast(res.msg)
    await refreshProfile()
    if (res.data.createdCount > 0) {
      router.push('/my')
    }
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    applyingPlan.value = false
  }
}
</script>

<style scoped>
.nlp-layout {
  display: flex;
  flex-direction: column;
  gap: 18px;
  max-width: 1120px;
  margin: 0 auto;
}
.page-head {
  margin-bottom: 2px;
}
.nlp-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 14px;
  margin-top: 12px;
}
.sample-links {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  flex: 1;
}
.sample-prefix {
  font-size: 13px;
  color: var(--text-muted);
}
.sample-btn {
  border: 1px solid var(--border);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  border-radius: 4px;
  padding: 5px 10px;
  font-size: 13px;
  cursor: pointer;
}
.sample-btn:hover {
  border-color: var(--brand);
  color: var(--brand);
}
.recognized-bar {
  margin-top: 16px;
  padding: 12px 16px;
  border-radius: 6px;
  background: var(--brand-soft);
  border-left: 3px solid var(--brand);
  font-size: 14.5px;
  color: var(--text-primary);
}
.rb-note {
  margin-top: 5px;
  font-size: 13px;
  color: var(--warn);
}
.cand-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 14px;
}
.cand-card {
  border: 1px solid var(--border);
  border-radius: 7px;
  padding: 15px 16px;
  background: #fafbf9;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}
.cc-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 10px;
}
.cc-seat {
  font-weight: 700;
  font-size: 16px;
}
.cc-sub {
  font-size: 13px;
  color: var(--text-muted);
  margin-top: 3px;
}
.cc-basis {
  font-size: 13px;
  font-weight: 600;
  color: var(--brand);
  white-space: nowrap;
}
.cc-reason {
  margin: 10px 0 13px;
  font-size: 13.5px;
  color: var(--text-secondary);
  line-height: 1.55;
}
.cc-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
@media (max-width: 800px) {
  .cand-grid {
    grid-template-columns: 1fr;
  }
}
</style>
