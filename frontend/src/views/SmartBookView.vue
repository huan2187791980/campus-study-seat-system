<template>
  <main class="page-container">
    <div class="nlp-layout">
      <section class="card">
        <div class="card-header">
          <h2 class="card-title">
            <MessageSquareText :size="16" :stroke-width="1.8" />
            <span>自然语言找座与一键预约</span>
          </h2>
          <span class="badge" :class="llmConfigured ? 'badge-green' : 'badge-gray'">
            {{ llmConfigured ? '已接入外部大模型 API' : '本地中文语义解析引擎运行中' }}
          </span>
        </div>
        <div class="card-body">
          <p class="nlp-intro">
            直接用口语描述你想去的日期、时间段、楼层、分区或座位配置（靠窗、插座、台灯）。系统会先把你的话解析为结构化检索条件，再调用真实座池与偏好评分算法返回可约座位，不会编造不存在的空位。
          </p>

          <form class="nlp-form" @submit.prevent="runSearch">
            <textarea
              v-model.trim="query"
              class="textarea"
              rows="3"
              placeholder="例如：明天下午两点到六点，想在三楼找个靠窗带插座的安静位置"
            ></textarea>
            <div class="nlp-actions">
              <div class="sample-chips">
                <button
                  v-for="s in examples"
                  :key="s"
                  type="button"
                  class="chip-btn"
                  @click="useExample(s)"
                >
                  {{ s }}
                </button>
              </div>
              <button type="submit" class="btn btn-primary" :disabled="searching || !query">
                <Search :size="15" />
                <span>{{ searching ? '正在解析并查座...' : '解析需求并匹配空座' }}</span>
              </button>
            </div>
          </form>

          <!-- 解析出的结构化槽位 -->
          <div v-if="result" class="parsed-box">
            <div class="pb-head">
              <strong>语义槽位提取结果</strong>
              <span class="helper-text">
                引擎：{{ result.parsedIntent.modelName }}（{{ result.parsedIntent.engineMode }}）
              </span>
            </div>
            <div class="slot-tags">
              <span class="slot-pill">日期：{{ result.parsedIntent.date }}</span>
              <span class="slot-pill">时段：{{ result.parsedIntent.startTime }} – {{ result.parsedIntent.endTime }}</span>
              <span class="slot-pill">楼层：{{ result.parsedIntent.floor ? result.parsedIntent.floor + '楼' : '不限' }}</span>
              <span class="slot-pill">分区：{{ roomTypeLabel(result.parsedIntent.roomType) }}</span>
              <span v-if="result.parsedIntent.preferWindow" class="slot-pill active">靠窗</span>
              <span v-if="result.parsedIntent.preferPower" class="slot-pill active">电源插座</span>
              <span v-if="result.parsedIntent.preferLamp" class="slot-pill active">护眼台灯</span>
            </div>
            <div v-if="result.relaxedFallback" class="relaxed-tip">
              严格筛选条件下暂无空位，系统已自动放宽楼层/分区约束，为你展示最接近偏好的实时空闲备选座位。
            </div>
          </div>
        </div>
      </section>

      <!-- 真实空闲候选座位 -->
      <section class="card" v-if="result">
        <div class="card-header">
          <h3 class="card-title">
            <CheckCircle2 :size="16" :stroke-width="1.8" />
            <span>实时可预约候选座位（共找到 {{ result.totalAvailable }} 个空闲位）</span>
          </h3>
        </div>
        <div class="card-body">
          <div v-if="result.candidates && result.candidates.length" class="cand-grid">
            <div v-for="c in result.candidates" :key="c.seatId" class="cand-card">
              <div class="cc-top">
                <div>
                  <div class="cc-seat">{{ c.roomName }} · {{ c.seatNo }}</div>
                  <div class="cc-sub">{{ c.floor }}F · {{ c.zoneLabel }}</div>
                </div>
                <span class="score-badge">匹配 {{ c.matchScore }} 分</span>
              </div>
              <p class="cc-reason">{{ c.reasonText }}</p>
              <div class="cc-foot">
                <div class="cc-attrs">
                  <span v-if="c.hasWindow" class="badge badge-green">靠窗</span>
                  <span v-if="c.hasPower" class="badge badge-green">电源</span>
                  <span v-if="c.hasLamp" class="badge badge-green">台灯</span>
                </div>
                <button
                  class="btn btn-primary btn-sm"
                  :disabled="bookingId === c.seatId"
                  @click="bookCandidate(c)"
                >
                  {{ bookingId === c.seatId ? '预约中...' : '一键确认预约' }}
                </button>
              </div>
            </div>
          </div>
          <div v-else class="empty-state">
            该日期时段内所有自习室均已满座，建议调整时间或前往选座工作台加入满座候补队列。
          </div>
        </div>
      </section>
    </div>
  </main>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { MessageSquareText, Search, CheckCircle2 } from 'lucide-vue-next'
import { api } from '../api/http'
import { refreshProfile, showToast } from '../stores/auth'

const router = useRouter()
const query = ref('明天下午两点到六点，想找个三楼靠窗有插座的安静位置')
const searching = ref(false)
const bookingId = ref(null)
const result = ref(null)
const llmConfigured = ref(false)

const examples = [
  '明天下午两点到六点，想找个三楼靠窗有插座的安静位置',
  '后天上午九点到十二点，二楼小组讨论区带电源',
  '明天晚上18:30到21:30，四楼写代码要电源和台灯',
  '后天下午自习3小时，一楼靠窗采光好'
]

function roomTypeLabel(t) {
  const m = { QUIET: '静音考研区', GENERAL: '综合阅览区', DISCUSSION: '协作研讨区', POWER: '电子电源区' }
  return t ? (m[t] || t) : '不限'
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
    llmConfigured.value = Boolean(res.data.llmConfigured)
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
      remark: `自然语言预约：${query.value.slice(0, 60)}`
    })
    showToast(`已成功预约 ${c.roomName} ${c.seatNo} 座`)
    await refreshProfile()
    router.push('/my')
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    bookingId.value = null
  }
}
</script>

<style scoped>
.nlp-layout {
  display: flex;
  flex-direction: column;
  gap: 16px;
  max-width: 1060px;
  margin: 0 auto;
}
.nlp-intro {
  margin: 0 0 12px;
  font-size: 13.5px;
  color: var(--text-secondary);
}
.nlp-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-top: 10px;
}
.sample-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  flex: 1;
}
.chip-btn {
  border: 1px solid var(--border-strong);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  border-radius: 5px;
  padding: 4px 9px;
  font-size: 12px;
  cursor: pointer;
}
.chip-btn:hover {
  border-color: var(--brand);
  color: var(--brand);
}
.parsed-box {
  margin-top: 16px;
  padding: 13px 14px;
  border-radius: 8px;
  background: #f6faf8;
  border: 1px solid var(--brand-border);
}
.pb-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 10px;
}
.slot-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.slot-pill {
  padding: 4px 10px;
  border-radius: 5px;
  font-size: 12.5px;
  background: #fff;
  border: 1px solid var(--border-strong);
  color: var(--text-primary);
}
.slot-pill.active {
  background: var(--brand-soft);
  border-color: var(--brand-border);
  color: var(--brand);
  font-weight: 600;
}
.relaxed-tip {
  margin-top: 10px;
  font-size: 12.5px;
  color: var(--warn);
}
.cand-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
}
.cand-card {
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 13px 14px;
  background: #fafbf9;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}
.cc-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 8px;
}
.cc-seat {
  font-weight: 700;
  font-size: 14.5px;
}
.cc-sub {
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 2px;
}
.score-badge {
  padding: 2px 8px;
  border-radius: 4px;
  background: var(--brand-soft);
  color: var(--brand);
  font-weight: 600;
  font-size: 12px;
  white-space: nowrap;
}
.cc-reason {
  margin: 9px 0 12px;
  font-size: 13px;
  color: var(--text-secondary);
}
.cc-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.cc-attrs {
  display: flex;
  gap: 5px;
}
@media (max-width: 780px) {
  .cand-grid {
    grid-template-columns: 1fr;
  }
}
</style>
