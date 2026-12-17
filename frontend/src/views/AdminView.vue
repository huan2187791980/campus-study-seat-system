<template>
  <main class="page-container">
    <div class="tabs">
      <button class="tab-btn" :class="{ active: tab === 'analytics' }" @click="tab = 'analytics'">空间调度数据与治理周报</button>
      <button class="tab-btn" :class="{ active: tab === 'risk' }" @click="tab = 'risk'">
        异常占座监测与申诉审核 ({{ pendingAppealsCount }})
      </button>
      <button class="tab-btn" :class="{ active: tab === 'space' }" @click="tab = 'space'">自习室与桌位状态维护</button>
      <button class="tab-btn" :class="{ active: tab === 'system' }" @click="tab = 'system'">运行规则、大模型接入与审计</button>
    </div>

    <!-- Tab 1: 运营统计与结构化治理周报 -->
    <template v-if="tab === 'analytics'">
      <section class="kpi-row" v-if="analytics?.overview">
        <div class="card kpi-card">
          <div class="kpi-label">近 30 日调度总人次</div>
          <div class="kpi-val">{{ analytics.overview.totalReservations }}</div>
          <div class="kpi-sub">累计供给 {{ analytics.overview.totalStudyHours }} 学时 · 今日在座 {{ analytics.overview.todayInUse }}</div>
        </div>
        <div class="card kpi-card">
          <div class="kpi-label">履约完成率</div>
          <div class="kpi-val" style="color: var(--brand);">{{ analytics.overview.completionRate }}%</div>
          <div class="kpi-sub">按时签到并签退 {{ analytics.overview.completedReservations }} 人次</div>
        </div>
        <div class="card kpi-card">
          <div class="kpi-label">主动调度渠道占比</div>
          <div class="kpi-val">{{ analytics.overview.smartSourceRate }}%</div>
          <div class="kpi-sub">经推荐、自然语言排程与候补递补成交</div>
        </div>
        <div class="card kpi-card">
          <div class="kpi-label">综合违约率与预警</div>
          <div class="kpi-val" style="color: var(--danger);">{{ analytics.overview.violationRate }}%</div>
          <div class="kpi-sub">当前识别异常占座倾向 {{ analytics.overview.anomalyCount }} 人</div>
        </div>
      </section>

      <section class="chart-two-col">
        <div class="card">
          <div class="card-header">
            <h3 class="card-title"><BarChart3 :size="16" /> 近 14 日预约量与违约趋势</h3>
          </div>
          <div class="card-body">
            <div ref="trendChartEl" class="admin-chart"></div>
          </div>
        </div>
        <div class="card">
          <div class="card-header">
            <h3 class="card-title"><Building2 :size="16" /> 各楼层自习室吞吐与累计学时</h3>
          </div>
          <div class="card-body">
            <div ref="roomChartEl" class="admin-chart"></div>
          </div>
        </div>
      </section>

      <section class="report-grid" style="margin-top: 18px;">
        <div class="card">
          <div class="card-header">
            <h3 class="card-title">近 30 日高频使用座位 Top 8</h3>
            <button class="btn btn-sm" @click="exportRoomsCsv">
              <Download :size="14" /> 导出各室统计 CSV
            </button>
          </div>
          <div class="card-body">
            <div class="table-wrap" v-if="analytics?.hotSeats?.length">
              <table class="data-table">
                <thead>
                  <tr><th>自习室</th><th>座位号</th><th>桌面设施</th><th>调度次数</th></tr>
                </thead>
                <tbody>
                  <tr v-for="s in analytics.hotSeats" :key="s.seatId">
                    <td>{{ s.roomName }}</td>
                    <td><strong>{{ s.seatNo }}</strong></td>
                    <td style="color: var(--text-secondary);">{{ formatSeatEquip(s) }}</td>
                    <td><strong>{{ s.reserveCount }}</strong></td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </div>

        <div class="card">
          <div class="card-header">
            <h3 class="card-title"><FileText :size="16" /> 空间调度与信用治理周报</h3>
            <div style="display: flex; gap: 8px;">
              <button v-if="weeklyReportData" class="btn btn-sm" @click="exportWeeklyMarkdown">
                <Download :size="14" /> 导出周报 (.md)
              </button>
              <button class="btn btn-primary btn-sm" :disabled="generatingReport" @click="genWeeklyReport">
                {{ generatingReport ? '正在汇总生成...' : '刷新生成周报' }}
              </button>
            </div>
          </div>
          <div class="card-body">
            <div v-if="weeklyReportData" class="report-container">
              <div class="helper-text" style="margin-bottom: 10px;">
                统计生成时间：{{ weeklyReportData.generatedAt }}
              </div>
              <div class="table-wrap" style="margin-bottom: 14px;">
                <table class="data-table">
                  <thead>
                    <tr><th>核心治理指标</th><th>当前数值</th><th>运营诊断参考</th></tr>
                  </thead>
                  <tbody>
                    <tr v-for="m in weeklyReportData.structuredMetrics" :key="m.label">
                      <td><strong>{{ m.label }}</strong></td>
                      <td style="color: var(--brand); font-weight: 600;">{{ m.value }}</td>
                      <td style="color: var(--text-secondary); font-size: 13px;">{{ m.note }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
              <div class="report-box">
                <pre class="report-pre">{{ weeklyReportData.report }}</pre>
              </div>
            </div>
            <div v-else class="loading-inline">正在自动汇总近 30 日治理周报...</div>
          </div>
        </div>
      </section>
    </template>

    <!-- Tab 2: 异常占座监测与申诉审核 -->
    <template v-if="tab === 'risk'">
      <div class="risk-stack">
        <section class="card">
          <div class="card-header">
            <h3 class="card-title"><AlertTriangle :size="16" /> 异常占座与高频违约监测名单</h3>
            <button class="btn btn-sm" @click="loadRiskData">重新扫描</button>
          </div>
          <div class="card-body">
            <div v-if="anomalies.length" class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr>
                    <th>学生姓名 / 学号</th>
                    <th>所属学院</th>
                    <th>当前信用分</th>
                    <th>风险评级</th>
                    <th>识别依据</th>
                    <th>治理干预</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="a in anomalies" :key="a.userId">
                    <td><strong>{{ a.realName }}</strong><div class="helper-text">{{ a.studentNo }}</div></td>
                    <td>{{ a.college }}</td>
                    <td><strong :style="{ color: a.creditScore < 75 ? 'var(--danger)' : 'var(--text-primary)' }">{{ a.creditScore }}</strong></td>
                    <td>
                      <span class="status-tag" :class="a.riskLevel === 'HIGH' ? 'st-danger' : 'st-warn'">
                        {{ a.riskLevel === 'HIGH' ? '高风险' : (a.riskLevel === 'MEDIUM' ? '中风险' : '关注') }}（{{ a.riskScore }}）
                      </span>
                    </td>
                    <td>
                      <ul class="ev-list">
                        <li v-for="(ev, i) in a.evidences" :key="i">{{ ev }}</li>
                      </ul>
                    </td>
                    <td>
                      <button class="btn btn-sm" @click="quickAdjustCredit(a, -5)">扣减 5 分警示</button>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div v-else class="empty-state">近 30 日未检测到异常占座账号。</div>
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
                    <th>关联预约</th>
                    <th>申诉说明</th>
                    <th>状态</th>
                    <th>审核处理</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="ap in appeals" :key="ap.id">
                    <td><strong>{{ ap.userName }}</strong><div class="helper-text">{{ ap.studentNo }}</div></td>
                    <td>{{ ap.roomName }} {{ ap.seatNo }}<div class="helper-text">{{ ap.reservationNo }}</div></td>
                    <td style="max-width: 320px;">{{ ap.reason }}</td>
                    <td>
                      <span class="status-tag" :class="ap.status === 'APPROVED' ? 'st-green' : (ap.status === 'REJECTED' ? 'st-danger' : 'st-warn')">
                        {{ ap.status === 'PENDING' ? '待审核' : (ap.status === 'APPROVED' ? '已通过' : '已驳回') }}
                      </span>
                    </td>
                    <td>
                      <div v-if="ap.status === 'PENDING'" style="display: flex; gap: 6px;">
                        <button class="btn btn-primary btn-sm" @click="reviewAppeal(ap, true)">通过并返分</button>
                        <button class="btn btn-danger btn-sm" @click="reviewAppeal(ap, false)">驳回</button>
                      </div>
                      <span v-else class="helper-text">{{ ap.reviewComment || '已归档' }}</span>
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
          <h3 class="card-title"><Wrench :size="16" /> 自习室桌位检修封禁与超时巡检</h3>
          <div style="display: flex; gap: 8px; align-items: center;">
            <select v-model="manageRoomId" class="select" style="width: 220px;" @change="loadManageSeats">
              <option v-for="r in rooms" :key="r.id" :value="r.id">{{ r.roomName }}</option>
            </select>
            <button class="btn btn-warn btn-sm" @click="runManualSweep">立即触发超时释放巡检</button>
          </div>
        </div>
        <div class="card-body">
          <div v-if="manageSeats.length" class="manage-seat-grid">
            <div v-for="s in manageSeats" :key="s.id" class="ms-card" :class="{ maint: s.deviceStatus === 'MAINTENANCE' }">
              <div class="ms-top">
                <strong>{{ s.seatNo }}</strong>
                <span class="status-tag" :class="s.deviceStatus === 'AVAILABLE' ? 'st-green' : 'st-danger'">
                  {{ s.deviceStatus === 'AVAILABLE' ? '正常开放' : '检修封座' }}
                </span>
              </div>
              <div class="helper-text">{{ s.zoneLabel }} · 乐观锁 v{{ s.version }}</div>
              <button
                class="btn btn-sm"
                style="margin-top: 10px; width: 100%;"
                :class="s.deviceStatus === 'AVAILABLE' ? 'btn-danger' : 'btn-primary'"
                @click="toggleSeatMaint(s)"
              >
                {{ s.deviceStatus === 'AVAILABLE' ? '设为检修封座' : '恢复正常开放' }}
              </button>
            </div>
          </div>
        </div>
      </section>
    </template>

    <!-- Tab 4: 规则配置、大模型接入与审计日志 -->
    <template v-if="tab === 'system'">
      <div class="chart-two-col">
        <section class="card">
          <div class="card-header">
            <h3 class="card-title">调度与信用规则阈值 {{ isSuper ? '（总管可在线热修改）' : '（只读）' }}</h3>
          </div>
          <div class="card-body">
            <div class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr><th>规则名称</th><th>阈值</th><th>操作</th></tr>
                </thead>
                <tbody>
                  <tr v-for="rc in rules" :key="rc.configKey">
                    <td>
                      <strong>{{ rc.configLabel }}</strong>
                      <div class="helper-text">{{ rc.description }}</div>
                    </td>
                    <td style="width: 96px;">
                      <input v-model="rc.configValue" class="input" :disabled="!isSuper" style="padding: 5px 8px;" />
                    </td>
                    <td>
                      <button v-if="isSuper" class="btn btn-primary btn-sm" @click="saveRule(rc)">保存</button>
                      <span v-else class="helper-text">仅总管</span>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </section>

        <div style="display: flex; flex-direction: column; gap: 18px;">
          <!-- 总管理员专属：运行时大模型 API 接入面板（DeepSeek / OpenAI 兼容） -->
          <section class="card" v-if="isSuper">
            <div class="card-header">
              <h3 class="card-title">大模型接口配置（DeepSeek / OpenAI 兼容）</h3>
              <span class="status-tag" :class="llmForm.configured ? 'st-green' : 'st-gray'">
                {{ llmForm.configured ? '云端密钥已配置' : '未配置密钥（自动静默降级）' }}
              </span>
            </div>
            <div class="card-body">
              <form @submit.prevent="saveLlm">
                <div class="two-col-mini">
                  <div class="form-group">
                    <label class="form-label">Base URL</label>
                    <input v-model.trim="llmForm.baseUrl" class="input" placeholder="https://api.deepseek.com/v1" />
                  </div>
                  <div class="form-group">
                    <label class="form-label">模型名称</label>
                    <input v-model.trim="llmForm.model" class="input" placeholder="deepseek-chat" />
                  </div>
                </div>
                <div class="form-group">
                  <label class="form-label">API Key（仅驻留服务端内存，留空则恢复离线槽位解析）</label>
                  <input v-model.trim="llmForm.apiKey" type="password" class="input" :placeholder="llmForm.maskedKey || 'sk-...'" />
                </div>
                <div style="display: flex; justify-content: flex-end;">
                  <button type="submit" class="btn btn-primary btn-sm">应用接入参数</button>
                </div>
              </form>
            </div>
          </section>

          <section class="card">
            <div class="card-header">
              <h3 class="card-title">发布馆内通知与关键操作审计</h3>
            </div>
            <div class="card-body">
              <form @submit.prevent="submitNotice">
                <div class="form-group">
                  <label class="form-label">公告标题</label>
                  <input v-model.trim="noticeForm.title" class="input" required />
                </div>
                <div class="form-group">
                  <label class="form-label">公告内容</label>
                  <textarea v-model.trim="noticeForm.content" class="textarea" rows="2" required></textarea>
                </div>
                <div style="display: flex; justify-content: space-between; align-items: center;">
                  <label class="chk-label"><input type="checkbox" v-model="noticeForm.pinned" /> 置顶公告</label>
                  <button type="submit" class="btn btn-primary btn-sm">发布公告</button>
                </div>
              </form>

              <h4 style="margin: 18px 0 10px; font-size: 14px;">近期关键操作审计流水</h4>
              <div class="log-list">
                <div v-for="lg in logs" :key="lg.id" class="log-row">
                  <strong style="color: var(--text-secondary);">{{ lg.action }}</strong>
                  <span>{{ lg.operatorName }}：{{ lg.detail }}</span>
                  <span class="helper-text">{{ lg.createdAt }}</span>
                </div>
              </div>
            </div>
          </section>
        </div>
      </div>
    </template>
  </main>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { BarChart3, Building2, FileText, AlertTriangle, Wrench, Download } from 'lucide-vue-next'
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
const weeklyReportData = ref(null)
const noticeForm = reactive({ title: '', content: '', pinned: false })
const llmForm = reactive({ baseUrl: 'https://api.deepseek.com/v1', model: 'deepseek-chat', apiKey: '', maskedKey: '', configured: false })

const trendChartEl = ref(null)
const roomChartEl = ref(null)
let trendChart = null
let roomChart = null

const pendingAppealsCount = computed(() => appeals.value.filter((a) => a.status === 'PENDING').length)

function formatSeatEquip(s) {
  const arr = []
  if (s.hasWindow) arr.push('靠窗')
  if (s.hasPower) arr.push('电源')
  if (s.hasLamp) arr.push('台灯')
  return arr.length ? arr.join(' · ') : '标准桌面'
}

function downloadBlob(content, filename, mimeType) {
  const blob = new Blob([content], { type: mimeType })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  URL.revokeObjectURL(url)
}

function exportWeeklyMarkdown() {
  if (!weeklyReportData.value?.markdownExport) return
  downloadBlob(weeklyReportData.value.markdownExport, '自习空间调度与信用治理周报.md', 'text/markdown;charset=utf-8')
  showToast('周报 Markdown 文件已导出')
}

function exportRoomsCsv() {
  const rs = analytics.value?.roomStats || []
  const lines = ['自习室编号,自习室名称,容量,近30日预约人次,履约完成次数,违约次数,累计学时']
  rs.forEach((r) => {
    lines.push(`${r.roomCode},${r.roomName},${r.capacity},${r.totalCount},${r.completedCount},${r.violationCount},${r.totalHours}`)
  })
  downloadBlob('\uFEFF' + lines.join('\n'), '自习室近30日调度统计.csv', 'text/csv;charset=utf-8')
  showToast('统计报表 CSV 已导出')
}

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
      legend: { bottom: 2, textStyle: { fontSize: 12.5 } },
      grid: { left: 38, right: 16, top: 18, bottom: 54 },
      xAxis: { type: 'category', data: tr.map((d) => d.dayLabel) },
      yAxis: { type: 'value', splitLine: { lineStyle: { color: '#eef1ee' } } },
      series: [
        { name: '总调度单', type: 'line', smooth: true, data: tr.map((d) => Number(d.totalCount)), lineStyle: { color: '#1d5946', width: 2.3 }, itemStyle: { color: '#1d5946' } },
        { name: '违约次数', type: 'bar', barMaxWidth: 14, data: tr.map((d) => Number(d.violationCount)), itemStyle: { color: '#cf746e' } }
      ]
    })
  }
  if (roomChartEl.value) {
    if (!roomChart) roomChart = echarts.init(roomChartEl.value)
    const rs = analytics.value.roomStats || []
    roomChart.setOption({
      tooltip: { trigger: 'axis' },
      legend: { bottom: 2, textStyle: { fontSize: 12.5 } },
      grid: { left: 42, right: 16, top: 18, bottom: 54 },
      xAxis: { type: 'category', data: rs.map((r) => r.roomCode + ' 室') },
      yAxis: { type: 'value', splitLine: { lineStyle: { color: '#eef1ee' } } },
      series: [
        { name: '调度人次', type: 'bar', barMaxWidth: 26, data: rs.map((r) => Number(r.totalCount)), itemStyle: { color: '#1d5946' } },
        { name: '累计学时(h)', type: 'bar', barMaxWidth: 26, data: rs.map((r) => Number(r.totalHours)), itemStyle: { color: '#7ea89a' } }
      ]
    })
  }
}

async function genWeeklyReport() {
  generatingReport.value = true
  try {
    const res = await api.weeklyReport(30)
    weeklyReportData.value = res.data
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
    await api.adjustUserCredit(a.userId, { delta, description: '异常占座巡检扣分警示' })
    showToast(`已更新 ${a.realName} 信用分`)
    await loadRiskData()
  } catch (e) {
    showToast(e.message, 'error')
  }
}

async function reviewAppeal(ap, approve) {
  try {
    await api.reviewAppeal(ap.id, {
      approve,
      comment: approve ? '核实客观情况属实，予以通过并返还信用分' : '经核查违约记录属实，维持原判'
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
    showToast(next === 'MAINTENANCE' ? `已设为检修封座：${s.seatNo}` : `已恢复开放：${s.seatNo}`)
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
  const tasks = [api.listRules(), api.listLogs(25)]
  if (isSuper.value) tasks.push(api.getLlmConfig())
  const [r1, r2, r3] = await Promise.all(tasks)
  rules.value = r1.data || []
  logs.value = r2.data || []
  if (r3 && r3.data) {
    llmForm.baseUrl = r3.data.baseUrl || llmForm.baseUrl
    llmForm.model = r3.data.model || llmForm.model
    llmForm.maskedKey = r3.data.maskedKey || ''
    llmForm.configured = Boolean(r3.data.configured)
  }
}

async function saveLlm() {
  try {
    const res = await api.updateLlmConfig({
      baseUrl: llmForm.baseUrl,
      model: llmForm.model,
      apiKey: llmForm.apiKey,
      enabled: true
    })
    llmForm.apiKey = ''
    llmForm.maskedKey = res.data.maskedKey || ''
    llmForm.configured = Boolean(res.data.configured)
    showToast('大模型接口参数已即时生效')
  } catch (e) {
    showToast(e.message, 'error')
  }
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
    showToast('公告已发布')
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
  const [rRes] = await Promise.all([api.listRooms({ includeClosed: true }), loadAnalytics(), loadRiskData(), genWeeklyReport()])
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
  gap: 16px;
  margin-bottom: 18px;
}
.kpi-card {
  padding: 16px 18px;
}
.kpi-label {
  font-size: 13.5px;
  color: var(--text-muted);
}
.kpi-val {
  font-size: 28px;
  font-weight: 700;
  margin: 6px 0 4px;
}
.kpi-sub {
  font-size: 13px;
  color: var(--text-secondary);
}
.chart-two-col {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 18px;
}
.report-grid {
  display: grid;
  grid-template-columns: 0.9fr 1.25fr;
  gap: 18px;
}
.admin-chart {
  width: 100%;
  height: 255px;
}
.report-box {
  background: #fafbf9;
  border: 1px solid var(--border);
  border-radius: 7px;
  padding: 14px 16px;
}
.report-pre {
  margin: 0;
  white-space: pre-wrap;
  font-family: inherit;
  font-size: 14px;
  line-height: 1.72;
  color: var(--text-primary);
}
.risk-stack {
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.ev-list {
  margin: 0;
  padding-left: 16px;
  font-size: 13.5px;
  color: var(--text-secondary);
}
.manage-seat-grid {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 12px;
}
.ms-card {
  border: 1px solid var(--border);
  border-radius: 7px;
  padding: 12px;
  background: #fafbf9;
}
.ms-card.maint {
  background: var(--danger-soft);
  border-color: #e4b6b6;
}
.ms-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 5px;
}
.two-col-mini {
  display: grid;
  grid-template-columns: 1.3fr 1fr;
  gap: 10px;
}
.log-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 260px;
  overflow-y: auto;
}
.log-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--border);
}
@media (max-width: 1080px) {
  .kpi-row { grid-template-columns: repeat(2, 1fr); }
  .chart-two-col, .report-grid { grid-template-columns: 1fr; }
  .manage-seat-grid { grid-template-columns: repeat(2, 1fr); }
}
</style>
