<template>
  <main class="page-container">
    <div class="tabs">
      <button class="tab-btn" :class="{ active: tab === 'analytics' }" @click="tab = 'analytics'">运营数据与智能周报</button>
      <button class="tab-btn" :class="{ active: tab === 'risk' }" @click="tab = 'risk'">
        异常占座风控与申诉审核 ({{ pendingAppealsCount }})
      </button>
      <button class="tab-btn" :class="{ active: tab === 'space' }" @click="tab = 'space'">自习室与座位维护</button>
      <button class="tab-btn" :class="{ active: tab === 'system' }" @click="tab = 'system'">公告、规则与操作日志</button>
    </div>

    <!-- Tab 1: 运营统计与周报 -->
    <template v-if="tab === 'analytics'">
      <section class="kpi-row" v-if="analytics?.overview">
        <div class="card kpi-card">
          <div class="kpi-label">近 30 日总预约人次</div>
          <div class="kpi-val">{{ analytics.overview.totalReservations }}</div>
          <div class="kpi-sub">今日在座 {{ analytics.overview.todayInUse }} · 暂离 {{ analytics.overview.todayTempLeave }} · 待签 {{ analytics.overview.todayPending }}</div>
        </div>
        <div class="card kpi-card">
          <div class="kpi-label">整体守约完成率</div>
          <div class="kpi-val" style="color: var(--brand);">{{ analytics.overview.completionRate }}%</div>
          <div class="kpi-sub">累计正常完成 {{ analytics.overview.completedReservations }} 次</div>
        </div>
        <div class="card kpi-card">
          <div class="kpi-label">智能渠道预约占比</div>
          <div class="kpi-val">{{ analytics.overview.smartSourceRate }}%</div>
          <div class="kpi-sub">包含推荐选座、自然语言预约与候补转正</div>
        </div>
        <div class="card kpi-card">
          <div class="kpi-label">违约率与风控人数</div>
          <div class="kpi-val" style="color: var(--danger);">{{ analytics.overview.violationRate }}%</div>
          <div class="kpi-sub">已识别异常占座风险学生 {{ analytics.overview.anomalyCount }} 名</div>
        </div>
      </section>

      <section class="chart-two-col">
        <div class="card">
          <div class="card-header">
            <h3 class="card-title"><BarChart3 :size="15" /> 近 14 日预约与违约趋势</h3>
          </div>
          <div class="card-body">
            <div ref="trendChartEl" class="admin-chart"></div>
          </div>
        </div>
        <div class="card">
          <div class="card-header">
            <h3 class="card-title"><Building2 :size="15" /> 各自习室累计预约与工时</h3>
          </div>
          <div class="card-body">
            <div ref="roomChartEl" class="admin-chart"></div>
          </div>
        </div>
      </section>

      <section class="chart-two-col" style="margin-top: 16px;">
        <div class="card">
          <div class="card-header">
            <h3 class="card-title">近 30 日热门座位排行 Top 8</h3>
          </div>
          <div class="card-body">
            <div class="table-wrap" v-if="analytics?.hotSeats?.length">
              <table class="data-table">
                <thead>
                  <tr><th>自习室</th><th>座位号</th><th>配置</th><th>预约次数</th></tr>
                </thead>
                <tbody>
                  <tr v-for="s in analytics.hotSeats" :key="s.seatId">
                    <td>{{ s.roomName }}</td>
                    <td><strong>{{ s.seatNo }}</strong></td>
                    <td>
                      <span v-if="s.hasWindow" class="badge badge-green" style="margin-right: 4px;">靠窗</span>
                      <span v-if="s.hasPower" class="badge badge-green" style="margin-right: 4px;">电源</span>
                      <span v-if="s.hasLamp" class="badge badge-gray">台灯</span>
                    </td>
                    <td><strong>{{ s.reserveCount }}</strong></td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </div>

        <div class="card">
          <div class="card-header">
            <h3 class="card-title"><FileText :size="15" /> 运营分析周报生成</h3>
            <button class="btn btn-primary btn-sm" :disabled="generatingReport" @click="genWeeklyReport">
              {{ generatingReport ? '分析生成中...' : '基于真实数据生成周报' }}
            </button>
          </div>
          <div class="card-body">
            <div v-if="weeklyReportText" class="report-box">
              <div class="helper-text" style="margin-bottom: 8px;">生成引擎：{{ weeklyReportMeta }}</div>
              <pre class="report-pre">{{ weeklyReportText }}</pre>
            </div>
            <div v-else class="empty-state">
              点击右上角按钮，系统将汇总近 30 日各室利用率、高峰时段与异常占座指标，生成管理周报与调度建议。
            </div>
          </div>
        </div>
      </section>
    </template>

    <!-- Tab 2: 异常占座风控与申诉审核 -->
    <template v-if="tab === 'risk'">
      <div class="risk-stack">
        <section class="card">
          <div class="card-header">
            <h3 class="card-title"><AlertTriangle :size="15" /> 异常占座与高频违约预警名单</h3>
            <button class="btn btn-sm" @click="loadRiskData">刷新检测</button>
          </div>
          <div class="card-body">
            <div v-if="anomalies.length" class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr>
                    <th>学生</th>
                    <th>学院</th>
                    <th>信用分</th>
                    <th>风险等级</th>
                    <th>异常行为证据</th>
                    <th>处置</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="a in anomalies" :key="a.userId">
                    <td><strong>{{ a.realName }}</strong><div class="helper-text">{{ a.studentNo }}</div></td>
                    <td>{{ a.college }}</td>
                    <td><strong :style="{ color: a.creditScore < 75 ? 'var(--danger)' : 'var(--text-primary)' }">{{ a.creditScore }}</strong></td>
                    <td>
                      <span class="badge" :class="a.riskLevel === 'HIGH' ? 'badge-danger' : 'badge-warn'">
                        {{ a.riskLevel === 'HIGH' ? '高风险' : (a.riskLevel === 'MEDIUM' ? '中风险' : '关注') }} ({{ a.riskScore }})
                      </span>
                    </td>
                    <td>
                      <ul class="ev-list">
                        <li v-for="(ev, i) in a.evidences" :key="i">{{ ev }}</li>
                      </ul>
                    </td>
                    <td>
                      <button class="btn btn-sm" @click="quickAdjustCredit(a, -5)">扣 5 分警示</button>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div v-else class="empty-state">近 30 天未发现异常占座行为。</div>
          </div>
        </section>

        <section class="card">
          <div class="card-header">
            <h3 class="card-title">学生违约申诉审核</h3>
          </div>
          <div class="card-body">
            <div v-if="appeals.length" class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr>
                    <th>申请人</th>
                    <th>违约预约</th>
                    <th>申诉说明</th>
                    <th>状态</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="ap in appeals" :key="ap.id">
                    <td><strong>{{ ap.userName }}</strong><div class="helper-text">{{ ap.studentNo }}</div></td>
                    <td>{{ ap.roomName }} {{ ap.seatNo }}<div class="helper-text">{{ ap.reservationNo }}</div></td>
                    <td style="max-width: 300px;">{{ ap.reason }}</td>
                    <td>
                      <span class="badge" :class="ap.status === 'APPROVED' ? 'badge-green' : (ap.status === 'REJECTED' ? 'badge-danger' : 'badge-warn')">
                        {{ ap.status === 'PENDING' ? '待审核' : (ap.status === 'APPROVED' ? '已通过' : '已驳回') }}
                      </span>
                    </td>
                    <td>
                      <div v-if="ap.status === 'PENDING'" style="display: flex; gap: 6px;">
                        <button class="btn btn-primary btn-sm" @click="reviewAppeal(ap, true)">通过并返分</button>
                        <button class="btn btn-danger btn-sm" @click="reviewAppeal(ap, false)">驳回</button>
                      </div>
                      <span v-else class="helper-text">{{ ap.reviewComment || '已处理' }}</span>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div v-else class="empty-state">暂无违约申诉记录</div>
          </div>
        </section>
      </div>
    </template>

    <!-- Tab 3: 自习室与座位维护 -->
    <template v-if="tab === 'space'">
      <section class="card">
        <div class="card-header">
          <h3 class="card-title"><Wrench :size="15" /> 自习室座位封禁与维护管理</h3>
          <div style="display: flex; gap: 8px; align-items: center;">
            <select v-model="manageRoomId" class="select" style="width: 210px;" @change="loadManageSeats">
              <option v-for="r in rooms" :key="r.id" :value="r.id">{{ r.roomName }}</option>
            </select>
            <button class="btn btn-warn btn-sm" @click="runManualSweep">立即执行超时巡检</button>
          </div>
        </div>
        <div class="card-body">
          <div v-if="manageSeats.length" class="manage-seat-grid">
            <div v-for="s in manageSeats" :key="s.id" class="ms-card" :class="{ maint: s.deviceStatus === 'MAINTENANCE' }">
              <div class="ms-top">
                <strong>{{ s.seatNo }}</strong>
                <span class="badge" :class="s.deviceStatus === 'AVAILABLE' ? 'badge-green' : 'badge-danger'">
                  {{ s.deviceStatus === 'AVAILABLE' ? '正常开放' : '维护封座' }}
                </span>
              </div>
              <div class="helper-text">{{ s.zoneLabel }} · v{{ s.version }}</div>
              <button
                class="btn btn-sm"
                style="margin-top: 8px; width: 100%;"
                :class="s.deviceStatus === 'AVAILABLE' ? 'btn-danger' : 'btn-primary'"
                @click="toggleSeatMaint(s)"
              >
                {{ s.deviceStatus === 'AVAILABLE' ? '设为维修封座' : '恢复正常开放' }}
              </button>
            </div>
          </div>
        </div>
      </section>
    </template>

    <!-- Tab 4: 公告、规则配置与操作日志 -->
    <template v-if="tab === 'system'">
      <div class="chart-two-col">
        <section class="card">
          <div class="card-header">
            <h3 class="card-title">系统运行规则配置 {{ isSuper ? '（总管理员可在线调整）' : '（只读视图）' }}</h3>
          </div>
          <div class="card-body">
            <div class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr><th>规则项</th><th>当前值</th><th>操作</th></tr>
                </thead>
                <tbody>
                  <tr v-for="rc in rules" :key="rc.configKey">
                    <td>
                      <strong>{{ rc.configLabel }}</strong>
                      <div class="helper-text">{{ rc.description }}</div>
                    </td>
                    <td style="width: 90px;">
                      <input v-model="rc.configValue" class="input" :disabled="!isSuper" style="padding: 4px 7px;" />
                    </td>
                    <td>
                      <button v-if="isSuper" class="btn btn-primary btn-sm" @click="saveRule(rc)">保存</button>
                      <span v-else class="helper-text">需超管</span>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </section>

        <section class="card">
          <div class="card-header">
            <h3 class="card-title">发布新公告</h3>
          </div>
          <div class="card-body">
            <form @submit.prevent="submitNotice">
              <div class="form-group">
                <label class="form-label">公告标题</label>
                <input v-model.trim="noticeForm.title" class="input" required />
              </div>
              <div class="form-group">
                <label class="form-label">公告正文</label>
                <textarea v-model.trim="noticeForm.content" class="textarea" rows="3" required></textarea>
              </div>
              <div style="display: flex; justify-content: space-between; align-items: center;">
                <label class="chk-label"><input type="checkbox" v-model="noticeForm.pinned" /> 置顶展示</label>
                <button type="submit" class="btn btn-primary btn-sm">发布公告</button>
              </div>
            </form>

            <h4 style="margin: 18px 0 8px; font-size: 13.5px;">最近关键操作审计日志</h4>
            <div class="log-list">
              <div v-for="lg in logs" :key="lg.id" class="log-row">
                <span class="badge badge-gray">{{ lg.action }}</span>
                <span>{{ lg.operatorName }}：{{ lg.detail }}</span>
                <span class="helper-text">{{ lg.createdAt }}</span>
              </div>
            </div>
          </div>
        </section>
      </div>
    </template>
  </main>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { BarChart3, Building2, FileText, AlertTriangle, Wrench } from 'lucide-vue-next'
import { api } from '../api/http'
import { isSuperAdmin, showToast } from '../stores/auth'

const tab = ref('analytics')
const isSuper = computed(() => isSuperAdmin())

const analytics = ref(null)
const anomalies = ref([])
const appeals = ref([])
const rooms = ref([])
const manageRoomId = ref(null)
const manageSeats = ref([])
const rules = ref([])
const logs = ref([])

const generatingReport = ref(false)
const weeklyReportText = ref('')
const weeklyReportMeta = ref('')
const noticeForm = reactive({ title: '', content: '', pinned: false })

const trendChartEl = ref(null)
const roomChartEl = ref(null)
let trendChart = null
let roomChart = null

const pendingAppealsCount = computed(() => appeals.value.filter((a) => a.status === 'PENDING').length)

async function loadAnalytics() {
  const res = await api.analytics(30)
  analytics.value = res.data
  anomalies.value = res.data.anomalies || []
  await nextTick()
  renderCharts()
}

function renderCharts() {
  if (!analytics.value) return
  if (trendChartEl.value) {
    if (!trendChart) trendChart = echarts.init(trendChartEl.value)
    const tr = analytics.value.dailyTrend || []
    trendChart.setOption({
      tooltip: { trigger: 'axis' },
      legend: { bottom: 0, textStyle: { fontSize: 12 } },
      grid: { left: 36, right: 16, top: 18, bottom: 36 },
      xAxis: { type: 'category', data: tr.map((d) => d.dayLabel) },
      yAxis: { type: 'value', splitLine: { lineStyle: { color: '#eef1ee' } } },
      series: [
        { name: '总预约', type: 'line', smooth: true, data: tr.map((d) => Number(d.totalCount)), lineStyle: { color: '#1f5c49' }, itemStyle: { color: '#1f5c49' } },
        { name: '违约次数', type: 'bar', barMaxWidth: 14, data: tr.map((d) => Number(d.violationCount)), itemStyle: { color: '#cf746e' } }
      ]
    })
  }
  if (roomChartEl.value) {
    if (!roomChart) roomChart = echarts.init(roomChartEl.value)
    const rs = analytics.value.roomStats || []
    roomChart.setOption({
      tooltip: { trigger: 'axis' },
      legend: { bottom: 0, textStyle: { fontSize: 12 } },
      grid: { left: 40, right: 16, top: 18, bottom: 36 },
      xAxis: { type: 'category', data: rs.map((r) => r.roomCode + '室') },
      yAxis: { type: 'value', splitLine: { lineStyle: { color: '#eef1ee' } } },
      series: [
        { name: '预约人次', type: 'bar', barMaxWidth: 26, data: rs.map((r) => Number(r.totalCount)), itemStyle: { color: '#1f5c49' } },
        { name: '累计工时(h)', type: 'bar', barMaxWidth: 26, data: rs.map((r) => Number(r.totalHours)), itemStyle: { color: '#7ea89a' } }
      ]
    })
  }
}

async function genWeeklyReport() {
  generatingReport.value = true
  try {
    const res = await api.weeklyReport(30)
    weeklyReportText.value = res.data.report
    weeklyReportMeta.value = `${res.data.modelName} (${res.data.engineMode})`
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    generatingReport.value = false
  }
}

async function loadRiskData() {
  const [a1, a2] = await Promise.all([api.anomalies(30), api.allAppeals()])
  anomalies.value = a1.data || []
  appeals.value = a2.data || []
}

async function quickAdjustCredit(a, delta) {
  try {
    await api.adjustUserCredit(a.userId, { delta, description: '异常占座风控巡检扣分警示' })
    showToast(`已调整 ${a.realName} 信用分`)
    await loadRiskData()
  } catch (e) {
    showToast(e.message, 'error')
  }
}

async function reviewAppeal(ap, approve) {
  try {
    await api.reviewAppeal(ap.id, {
      approve,
      comment: approve ? '核实客观情况属实，予以通过并返还信用分' : '经核查违约记录准确，暂不予返还'
    })
    showToast(approve ? '申诉已通过并返还信用分' : '申诉已驳回')
    await loadRiskData()
  } catch (e) {
    showToast(e.message, 'error')
  }
}

async function loadManageSeats() {
  if (!manageRoomId.value) return
  const res = await api.getSeatMap(manageRoomId.value)
  manageSeats.value = res.data.seats || []
}

async function toggleSeatMaint(s) {
  const next = s.deviceStatus === 'AVAILABLE' ? 'MAINTENANCE' : 'AVAILABLE'
  try {
    await api.updateSeatStatus(s.id, next)
    showToast(next === 'MAINTENANCE' ? `已临时封座 ${s.seatNo}` : `已恢复开放 ${s.seatNo}`)
    await loadManageSeats()
  } catch (e) {
    showToast(e.message, 'error')
  }
}

async function runManualSweep() {
  try {
    const res = await api.manualSweep()
    showToast(res.msg)
    await loadAnalytics()
  } catch (e) {
    showToast(e.message, 'error')
  }
}

async function loadSystemTab() {
  const [r1, r2] = await Promise.all([api.listRules(), api.listLogs(25)])
  rules.value = r1.data || []
  logs.value = r2.data || []
}

async function saveRule(rc) {
  try {
    await api.updateRule(rc.configKey, rc.configValue)
    showToast(`规则「${rc.configLabel}」已更新为 ${rc.configValue}`)
    await loadSystemTab()
  } catch (e) {
    showToast(e.message, 'error')
  }
}

async function submitNotice() {
  try {
    await api.publishNotice({ title: noticeForm.title, content: noticeForm.content, pinned: noticeForm.pinned ? 1 : 0 })
    showToast('新公告已发布')
    noticeForm.title = ''
    noticeForm.content = ''
    noticeForm.pinned = false
    await loadSystemTab()
  } catch (e) {
    showToast(e.message, 'error')
  }
}

watch(tab, async (val) => {
  if (val === 'analytics') {
    await nextTick()
    if (trendChart) trendChart.resize()
    if (roomChart) roomChart.resize()
    renderCharts()
  } else if (val === 'risk') {
    await loadRiskData()
  } else if (val === 'space') {
    await loadManageSeats()
  } else if (val === 'system') {
    await loadSystemTab()
  }
})

onMounted(async () => {
  const [rRes] = await Promise.all([api.listRooms({ includeClosed: true }), loadAnalytics(), loadRiskData()])
  rooms.value = rRes.data || []
  if (rooms.value.length) {
    manageRoomId.value = rooms.value[0].id
  }
})

onBeforeUnmount(() => {
  if (trendChart) trendChart.dispose()
  if (roomChart) roomChart.dispose()
})
</script>

<style scoped>
.kpi-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 14px;
  margin-bottom: 16px;
}
.kpi-card {
  padding: 15px 16px;
}
.kpi-label {
  font-size: 12.5px;
  color: var(--text-muted);
}
.kpi-val {
  font-size: 26px;
  font-weight: 700;
  margin: 6px 0 4px;
}
.kpi-sub {
  font-size: 12px;
  color: var(--text-secondary);
}
.chart-two-col {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}
.admin-chart {
  width: 100%;
  height: 245px;
}
.report-box {
  background: #fafbf9;
  border: 1px solid var(--border);
  border-radius: 7px;
  padding: 12px 14px;
}
.report-pre {
  margin: 0;
  white-space: pre-wrap;
  font-family: inherit;
  font-size: 13.5px;
  line-height: 1.7;
  color: var(--text-primary);
}
.risk-stack {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.ev-list {
  margin: 0;
  padding-left: 16px;
  font-size: 12.5px;
  color: var(--text-secondary);
}
.manage-seat-grid {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 10px;
}
.ms-card {
  border: 1px solid var(--border);
  border-radius: 7px;
  padding: 10px;
  background: #fafbf9;
}
.ms-card.maint {
  background: var(--danger-soft);
  border-color: #e6b8b8;
}
.ms-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 4px;
}
.log-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 280px;
  overflow-y: auto;
}
.log-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
  padding-bottom: 7px;
  border-bottom: 1px solid var(--border);
}
@media (max-width: 1024px) {
  .kpi-row { grid-template-columns: repeat(2, 1fr); }
  .chart-two-col { grid-template-columns: 1fr; }
  .manage-seat-grid { grid-template-columns: repeat(2, 1fr); }
}
</style>
