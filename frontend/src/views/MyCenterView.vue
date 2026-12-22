<template>
  <main class="page-container">
    <div class="report-toolbar">
      <div class="report-modes" role="group" aria-label="自习统计视图">
        <button type="button" :aria-pressed="reportMode === 'week'" @click="reportMode = 'week'">自习周报</button>
        <button type="button" :aria-pressed="reportMode === 'profile'" @click="reportMode = 'profile'">90 天画像</button>
      </div>
      <div class="report-refresh"><span v-if="heatmapData?.asOf">更新至 {{ heatmapData.asOf.slice(5, 16) }}</span><button type="button" :disabled="reportLoading" @click="loadHeatmap">{{ reportLoading ? '更新中…' : '刷新统计' }}</button></div>
    </div>
    <p v-if="reportFailed" class="report-error" role="alert">统计更新失败。{{ heatmapData ? '当前仍显示上一次的结果。' : '' }}请点击“刷新统计”重试。</p>
    <StudyWeek v-if="heatmapData && reportMode === 'week'" :data="heatmapData" @records="showDay" />
    <!-- 个人学习画像与近 90 天热力日历 -->
    <section class="card portrait-card" v-if="heatmapData" v-show="reportMode === 'profile'">
      <div class="portrait-top">
        <div>
          <h2 class="card-title">学习热力日历与个人画像（近 {{ heatmapData.days }} 天）</h2>
          <div class="portrait-stats">
            <span>签到时长 <strong>{{ heatmapData.totalHours }}</strong> 小时</span>
            <span>签到天数 <strong>{{ heatmapData.activeDays }}</strong> 天</span>
            <span>履约场次 <strong>{{ heatmapData.completedSessions }}</strong></span>
            <span>守约率 <strong>{{ heatmapData.punctualityRate == null ? '暂无记录' : heatmapData.punctualityRate + '%' }}</strong></span>
            <span>常去分区 <strong>{{ heatmapData.favoriteRoom }}</strong></span>
            <span>时段画像 <strong>{{ heatmapData.favoriteSlot }}</strong></span>
          </div>
        </div>
        <div class="hm-legend">
          <span>少</span><i class="hm-sq l0"></i><i class="hm-sq l1"></i><i class="hm-sq l2"></i><i class="hm-sq l3"></i><span>多</span>
        </div>
      </div>
      <p class="helper-text portrait-note">时长按签到至签退计算，包含暂离，最晚计至预约结束。守约率仅统计已完成和违约的预约，不含取消或进行中的预约。</p>
      <div class="heatmap-cells">
        <div
          v-for="cell in calendarCells"
          :key="cell.day"
          class="hm-sq"
          :class="cell.level"
          :title="`${cell.day}：签到 ${cell.hours} 小时（${cell.sessions} 场）`"
        ></div>
      </div>
    </section>

    <!-- 个人预约与自习数据可视化图表 -->
    <section class="charts-row" v-if="showCharts">
      <div class="card chart-card">
        <div class="card-header">
          <h3 class="card-title"><PieChart :size="15" aria-hidden="true" /> 预约履约状态构成（共 {{ reservations.length }} 条）</h3>
        </div>
        <div ref="statusChartEl" class="mc-chart-box"></div>
      </div>
      <div class="card chart-card">
        <div class="card-header">
          <h3 class="card-title"><BarChart2 :size="15" aria-hidden="true" /> 各空间自习频次分布</h3>
        </div>
        <div ref="roomChartEl" class="mc-chart-box"></div>
      </div>
    </section>

    <div class="queue-banner" role="status" v-if="activeOffers && tab!=='waitlist'">
      <b>有 {{ activeOffers }} 个候补名额待确认</b><button type="button" class="btn btn-sm btn-primary" @click="openQueue">查看倒计时</button>
    </div>
    <div class="tabs" style="margin-top: 14px;">
      <button class="tab-btn" :class="{ active: tab === 'reservations' }" @click="tab = 'reservations'">预约记录 ({{ reservations.length }})</button>
      <button class="tab-btn" :class="{ active: tab === 'teams' }" @click="tab = 'teams'">我的连座组队 ({{ teams.length }})</button>
      <button class="tab-btn" :class="{ active: tab === 'waitlist' }" @click="openQueue">满座候补 ({{ activeQueueCount }})</button>
      <button class="tab-btn" :class="{ active: tab === 'incidents' }" @click="tab = 'incidents'">占座上报 ({{ incidents.length }})</button>
      <button class="tab-btn" :class="{ active: tab === 'credit' }" @click="tab = 'credit'">信用分与申诉</button>
      <button class="tab-btn" :class="{ active: tab === 'feedback' }" @click="tab = 'feedback'">报修与反馈 ({{ feedbacks.length }})</button>
    </div>

    <!-- Tab 1: 预约记录 -->
    <section v-if="tab === 'reservations'" class="card">
      <div class="card-header">
        <h2 class="card-title">
          <CalendarCheck :size="16" :stroke-width="1.8" />
          <span>座位预约与生命周期操作（严格前后 10 分钟扫桌贴码签到）</span>
        </h2>
        <div class="res-toolbar">
          <div class="res-search-box">
            <Search :size="14" class="res-search-icon" aria-hidden="true" />
            <input
              v-model.trim="resKeyword"
              class="res-search-input"
              autocomplete="off"
              aria-label="搜索预约记录"
              placeholder="搜索单号 / 自习室 / 座位 / 备注…"
            />
            <button v-if="resKeyword" type="button" class="res-search-clear" aria-label="清除搜索" @click="resKeyword = ''">×</button>
          </div>
          <select aria-label="按预约状态筛选" v-model="statusFilter" class="select" style="width: 145px;" @change="loadReservations">
            <option value="">全部状态</option>
            <option value="PENDING_CHECKIN">待现场扫码</option>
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
        <div v-if="loadingRes" class="loading-inline">正在加载预约记录…</div>
        <template v-else-if="filteredReservations.length">
        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>单号</th>
                <th>自习室与座位</th>
                <th>日期与时段</th>
                <th>调度渠道</th>
                <th>状态</th>
                <th>记录说明</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="r in pagedReservations" :key="r.id">
                <td><code>{{ r.reservationNo }}</code></td>
                <td>
                  <strong>{{ r.roomName }}</strong> · {{ r.seatNo }}
                  <div v-if="r.teamCode" class="helper-text">组队码 {{ r.teamCode }}</div>
                </td>
                <td>{{ r.reserveDate }} {{ fmtTime(r.startTime) }}–{{ fmtTime(r.endTime) }}</td>
                <td style="color: var(--text-secondary);">{{ sourceLabel(r.source) }}</td>
                <td><span class="status-tag" :class="statusClass(r.status)">{{ statusLabel(r.status) }}</span></td>
                <td style="max-width: 240px; color: var(--text-secondary);">{{ r.remark || '-' }}</td>
                <td>
                  <div class="op-btns">
                    <router-link v-if="['PENDING_CHECKIN','IN_USE','TEMP_LEAVE'].includes(r.status)" class="btn btn-sm locate-reservation"
                      :to="{ path: '/', query: { roomId: r.roomId, seatId: r.seatId, date: r.reserveDate, start: fmtTime(r.startTime), end: fmtTime(r.endTime) } }">定位座位</router-link>
                    <button v-if="r.status === 'PENDING_CHECKIN'" class="btn btn-primary btn-sm" @click="openQr(r)">扫码签到</button>
                    <button v-if="r.status === 'PENDING_CHECKIN'" class="btn btn-danger btn-sm" @click="doAction('cancel', r)">取消</button>
                    <button v-if="r.status === 'IN_USE'" class="btn btn-warn btn-sm" @click="doAction('leave', r)">暂离</button>
                    <button v-if="r.status === 'IN_USE'" class="btn btn-sm" @click="doAction('extend', r)">续约</button>
                    <button v-if="r.status === 'TEMP_LEAVE'" class="btn btn-primary btn-sm" @click="openQr(r)">扫码返座</button>
                    <button v-if="r.status === 'IN_USE' || r.status === 'TEMP_LEAVE'" class="btn btn-danger btn-sm" @click="doAction('checkout', r)">签退</button>
                    <button
                      v-if="r.status === 'PENDING_CHECKIN' || r.status === 'IN_USE'"
                      class="btn btn-sm"
                      @click="openIncidentModal(r)"
                    >
                      占座上报
                    </button>
                    <button
                      v-if="r.status === 'NO_SHOW_VIOLATION' || r.status === 'LEAVE_TIMEOUT_VIOLATION'"
                      class="btn btn-sm"
                      @click="openAppealModal(r)"
                    >
                      提交申诉
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="pagination-bar">
          <span class="pg-info">共 {{ filteredReservations.length }} 条记录 · 第 {{ resPage }} / {{ resTotalPages }} 页</span>
          <div v-if="resTotalPages > 1" class="pg-controls" role="navigation" aria-label="预约记录分页">
            <button type="button" class="pg-btn" :disabled="resPage <= 1" @click="resPage--">上一页</button>
            <template v-for="item in visiblePageItems" :key="item.type === 'page' ? `p-${item.value}` : item.key">
              <button
                v-if="item.type === 'page'"
                type="button"
                class="pg-btn pg-num"
                :class="{ active: item.value === resPage }"
                :aria-current="item.value === resPage ? 'page' : undefined"
                @click="resPage = item.value"
              >
                {{ item.value }}
              </button>
              <span v-else class="pg-ellipsis">…</span>
            </template>
            <button type="button" class="pg-btn" :disabled="resPage >= resTotalPages" @click="resPage++">下一页</button>
          </div>
        </div>
        </template>
        <div v-else class="empty-state">
          <template v-if="resKeyword">
            未找到包含“{{ resKeyword }}”的预约记录。
            <button type="button" class="btn btn-sm" style="margin-left: 8px;" @click="resKeyword = ''">清空搜索</button>
          </template>
          <template v-else>暂无符合筛选条件的预约记录。</template>
        </div>
      </div>
    </section>

    <!-- Tab 2: 我的连座组队 -->
    <section v-if="tab === 'teams'" class="card">
      <div class="card-header">
        <h2 class="card-title">
          <Users :size="16" :stroke-width="1.8" />
          <span>201 协作研讨室连座组队</span>
        </h2>
        <form class="join-team-form" @submit.prevent="joinByCode">
          <input aria-label="输入 6 位组队码" autocomplete="off" spellcheck="false" v-model.trim="joinCode" class="input" style="width: 170px; height: 30px; text-transform: uppercase;" maxlength="6" placeholder="输入 6 位队码加入…" />
          <button type="submit" class="btn btn-primary btn-sm" :disabled="joiningTeam || !joinCode">
            {{ joiningTeam ? '认领中…' : '认领连座' }}
          </button>
          <button type="button" class="btn btn-sm" @click="loadTeams">刷新</button>
        </form>
      </div>
      <div class="card-body">
        <div v-if="teams.length" class="team-grid">
          <div v-for="entry in teams" :key="entry.team.id" class="team-card">
            <div class="tc-top">
              <div>
                <strong>{{ entry.team.roomName }} · 队码 <code>{{ entry.team.teamCode }}</code></strong>
                <div class="helper-text">
                  {{ entry.team.reserveDate }} {{ fmtTime(entry.team.startTime) }}–{{ fmtTime(entry.team.endTime) }} · 连座 {{ entry.team.seatNos }}
                </div>
              </div>
              <span class="status-tag" :class="entry.team.status === 'FULL' ? 'st-green' : 'st-warn'">
                {{ entry.team.claimedCount }}/{{ entry.team.memberLimit }} 人已认领
              </span>
            </div>
            <div class="tc-members">
              <div v-for="m in entry.members" :key="m.id" class="tc-member-row">
                <span><strong>{{ m.seatNo }} 座</strong> · {{ m.userName || '队友' }} ({{ m.studentNo || '-' }})</span>
                <span class="status-tag" :class="statusClass(m.status)">{{ statusLabel(m.status) }}</span>
              </div>
            </div>
          </div>
        </div>
        <div v-else class="empty-state">
          暂无小组连座记录；可在「空间导览台」切至 201 协作研讨自习室发起 2–4 人连座组队，或在此输入队友分享的 6 位队码认领座位。
        </div>
      </div>
    </section>

    <WaitlistPanel v-if="tab==='waitlist'" :rows="waitlists" :busy="waitBusy" :loading="waitLoading" :failed="waitFailed" :focus-id="String(route.query.waitId || '')"
      @confirm="confirmWait" @cancel="cancelWait" @refresh="loadWaitlists" />

    <!-- Tab 4: 桌面遗留物/占座上报进度 -->
    <section v-if="tab === 'incidents'" class="card">
      <div class="card-header">
        <h2 class="card-title">
          <AlertTriangle :size="16" :stroke-width="1.8" />
          <span>桌面遗留私人物品与滞留占座上报记录</span>
        </h2>
        <button class="btn btn-sm" @click="loadIncidents">刷新</button>
      </div>
      <div class="card-body">
        <div v-if="incidents.length" class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>工单号</th>
                <th>涉事座位</th>
                <th>问题类型</th>
                <th>改派邻座</th>
                <th>清台进度</th>
                <th>馆员处理反馈</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="inc in incidents" :key="inc.id">
                <td><code>{{ inc.incidentNo }}</code></td>
                <td><strong>{{ inc.roomName }} · {{ inc.seatNo }}</strong></td>
                <td>{{ incidentTypeLabel(inc.incidentType) }}</td>
                <td>{{ inc.reassignedSeatNo ? `已改派 ${inc.reassignedSeatNo}` : '未改派' }}</td>
                <td>
                  <span class="status-tag" :class="inc.status === 'RESOLVED' ? 'st-green' : (inc.status === 'PENDING' ? 'st-warn' : 'st-gray')">
                    {{ inc.status === 'PENDING' ? '待馆员清台' : (inc.status === 'RESOLVED' ? '已清台核实' : '已核销') }}
                  </span>
                </td>
                <td style="color: var(--text-secondary);">
                  {{ inc.handleNote || '已派发楼层管理员前往现场处理' }}
                  <span v-if="inc.penaltyPoints > 0" style="color: var(--danger);">（已追扣前序占用人 {{ inc.penaltyPoints }} 分）</span>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div v-else class="empty-state">暂无桌面占座上报记录；若到场发现桌上有遗留私人物品或前人未离座，可在预约栏或扫码页一键上报。</div>
      </div>
    </section>

    <!-- Tab 5: 信用分与申诉 -->
    <section v-if="tab === 'credit'" class="credit-grid">
      <div class="card">
        <div class="card-header">
          <h2 class="card-title">
            <ShieldCheck :size="16" :stroke-width="1.8" />
            <span>信用分级状态与预约额度</span>
          </h2>
        </div>
        <div class="card-body" v-if="creditSummary">
          <div class="credit-hero">
            <div class="score-num" :class="{ low: creditSummary.restricted }">
              {{ creditSummary.creditScore }}
            </div>
            <div>
              <div style="font-weight: 600; font-size: 15px;">
                {{ creditSummary.levelLabel }}
                <span v-if="creditSummary.restricted" style="color: var(--danger); font-size: 13px;">（已触发低信用限权）</span>
              </div>
              <p class="helper-text" style="margin-top: 5px; font-size: 13px;">
                可提前 {{ creditSummary.allowedAdvanceDays }} 天预约 · 单次上限 {{ creditSummary.allowedSingleHours }} 小时 · 单日累计上限 {{ creditSummary.allowedDailyHours }} 小时
              </p>
            </div>
          </div>

          <section class="credit-guide" aria-label="信用规则">
            <strong v-if="creditSummary.restricted">还差 {{ creditSummary.threshold - creditSummary.creditScore }} 分解除预约限制</strong>
            <strong v-else>当前可正常预约</strong>
            <span>低于 {{ creditSummary.threshold }} 分时限制预约额度。<template v-if="creditSummary.completionReward > 0">正常完成一次自习可获 {{ creditSummary.completionReward }} 分。</template></span>
            <span v-if="creditSummary.restricted">若违约记录有误，可在下方发起申诉并查看进度。</span>
          </section>
          <div class="pref-box">
            <label class="form-label">座位偏好（用逗号分隔）</label>
            <div style="display: flex; gap: 8px;">
              <input v-model="preferTags" class="input" placeholder="如：靠窗,台灯" />
              <button class="btn btn-primary btn-sm" @click="savePreferTags">保存</button>
            </div>
          </div>

          <div class="sub-head-row">
            <h4 class="sub-h4" style="margin: 0;">违约申诉处理记录</h4>
            <button type="button" class="btn btn-sm btn-warn" @click="openQuickAppeal">发起违约申诉</button>
          </div>
          <div v-if="creditSummary.appeals && creditSummary.appeals.length" class="appeal-list">
            <div v-for="a in creditSummary.appeals" :key="a.id" class="appeal-item">
              <div class="ai-head">
                <strong>{{ a.roomName }} {{ a.seatNo }} · {{ a.reservationNo }}</strong>
                <span class="status-tag" :class="appealClass(a.status)">{{ appealLabel(a.status) }}</span>
              </div>
              <p class="ai-reason">申诉说明：{{ a.reason }}</p>
              <div v-if="a.reviewComment" class="ai-reply">
                审核回复：{{ a.reviewComment }}
                <span v-if="a.restorePoints > 0">（已返还 +{{ a.restorePoints }} 分）</span>
              </div>
            </div>
          </div>
          <div v-else class="helper-text">暂无违约申诉记录。</div>
        </div>
      </div>

      <div class="card">
        <div class="card-header">
          <h3 class="card-title"><TrendingUp :size="15" aria-hidden="true" /> 信用分走势与变动流水</h3>
        </div>
        <div class="card-body">
          <div ref="creditChartEl" class="mc-credit-chart"></div>
          <div v-if="creditSummary?.logs?.length" class="table-wrap" style="margin-top: 12px;">
            <table class="data-table">
              <thead>
                <tr>
                  <th>时间</th>
                  <th>分值变动</th>
                  <th>结余</th>
                  <th>变动原因</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="l in creditSummary.logs" :key="l.id">
                  <td style="white-space: nowrap;">{{ l.createdAt }}</td>
                  <td :style="{ color: l.changeAmount >= 0 ? 'var(--brand)' : 'var(--danger)', fontWeight: 700 }">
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

    <!-- Tab 6: 设施报修与意见反馈 -->
    <section v-if="tab === 'feedback'" class="credit-grid repair-panel" id="my-feedback" tabindex="-1">
      <div class="card">
        <div class="card-header">
          <h2 class="card-title"><MessageSquarePlus :size="16" aria-hidden="true" /> 提交报修与意见反馈</h2>
        </div>
        <div class="card-body">
          <form @submit.prevent="submitFeedback">
            <div class="two-col">
              <div class="form-group">
                <label class="form-label" for="fb-cat">反馈类别</label>
                <select id="fb-cat" v-model="fbForm.category" class="select">
                  <option value="FACILITY">设施报修（台灯/插座/座椅）</option>
                  <option value="ENVIRONMENT">静音环境（空调/采光/卫生）</option>
                  <option value="SUGGESTION">系统与管理建议</option>
                </select>
              </div>
              <div class="form-group">
                <label class="form-label" for="fb-room">涉及空间</label>
                <select id="fb-room" v-model="fbForm.roomId" class="select" @change="loadRepairSeats()">
                  <option value="">全馆通用</option>
                  <option v-for="r in roomOptions" :key="r.id" :value="r.id">{{ r.roomName }}</option>
                </select>
              </div>
            </div>
            <div class="two-col">
              <div class="form-group">
                <label class="form-label" for="fb-title">反馈标题</label>
                <input id="fb-title" v-model.trim="fbForm.title" class="input" maxlength="120" minlength="3" placeholder="如 301 台灯频闪…" required />
              </div>
              <div class="form-group">
                <label class="form-label" for="fb-seat">座位号（选填）</label>
                <select id="fb-seat" v-model="fbForm.seatNo" class="select" :disabled="!fbForm.roomId || seatLoading || seatFailed">
                  <option value="">{{ seatLoading ? '正在读取座位…' : fbForm.roomId ? '公共区域或整间教室' : '请先选择空间' }}</option>
                  <option v-for="s in repairSeats" :key="s.id" :value="s.seatNo">{{ s.seatNo }}{{ s.deviceStatus==='MAINTENANCE' ? ' · 检修中' : s.repairStatus ? ' · 已报修' : '' }}</option>
                </select>
                <button v-if="seatFailed" type="button" class="btn btn-sm" @click="loadRepairSeats(pendingSeat)">座位读取失败，点击重试</button>
              </div>
            </div>
            <div class="form-group">
              <div class="repair-quick" v-if="fbForm.category==='FACILITY'">
                <button type="button" v-for="label in ['台灯故障','插座故障','桌椅损坏','其他设施故障']" :key="label" :aria-pressed="fbForm.title===label" @click="fbForm.title=label">{{ label }}</button>
              </div>
              <p class="repair-hint" v-if="fbForm.category==='FACILITY' && chosenSeat">{{ chosenSeat.seatNo }} 座 · {{ chosenSeat.repairStatus ? '已有报修在跟进。如属另一故障，请说明具体位置。' : '请说明故障现象，馆员核查后会通知你。' }}</p>
              <label class="form-label" for="fb-content">详细说明</label>
              <textarea id="fb-content" minlength="6" maxlength="800" v-model.trim="fbForm.content" class="textarea" rows="4" placeholder="请描述具体现象或改进建议，管理员处理后将推送站内通知…" required></textarea>
            </div>
            <button type="submit" class="btn btn-primary" style="width: 100%;" :disabled="fbSubmitting || seatLoading || seatFailed">
              {{ fbSubmitting ? '提交中…' : fbForm.category==='FACILITY' ? '提交报修' : '提交反馈' }}
            </button>
          </form>
        </div>
      </div>

      <div class="card">
        <div class="card-header">
          <h3 class="card-title">我的反馈进度（{{ feedbacks.length }}）</h3>
          <button class="btn btn-sm" @click="loadFeedbacks()">刷新</button>
        </div>
        <div class="card-body">
          <p v-if="feedbackFailed" class="report-error" role="alert">进度暂未同步，请点击刷新。</p>
          <div v-if="feedbacks.length" class="appeal-list">
            <div v-for="fb in feedbacks" :key="fb.id" class="appeal-item repair-record" :class="{focused:focusTicket===fb.feedbackNo}" :id="'ticket-'+fb.feedbackNo" tabindex="-1">
              <div class="ai-head">
                <strong>{{ fb.title }}</strong>
                <span class="status-tag" :class="fbStatusClass(fb.status)">{{ fbStatusLabel(fb.status) }}</span>
              </div>
              <div class="helper-text" style="margin-top: 2px;">
                {{ fbCatLabel(fb.category) }} · {{ fb.roomCode ? `${fb.roomCode}${fb.seatNo ? '-' + fb.seatNo : ''}` : '全馆' }} · {{ fb.createdAt }}
              </div>
              <div class="repair-progress" :aria-label="fbStatusLabel(fb.status)">
                <span class="done">已提交</span><span :class="{done:fb.status!=='PENDING'}">馆员核查</span><span :class="{done:fb.status==='RESOLVED'}">办结</span>
              </div>
              <p class="ai-reason">{{ fb.content }}</p>
              <div class="helper-text">{{ fb.feedbackNo }}<span v-if="fb.seatId"> · 当前{{ fb.deviceStatus==='MAINTENANCE' ? '封座检修' : '未封座' }}</span></div>
              <div v-if="fb.adminReply" class="ai-reply">
                馆员回复 · {{ fb.handledAt }}<br />{{ fb.adminReply }}
              </div>
            </div>
          </div>
          <div v-else-if="!feedbackFailed" class="empty-state">暂无反馈记录，欢迎提出设施报修或改进建议。</div>
        </div>
      </div>
    </section>

    <!-- 申诉弹窗 -->
    <div v-if="appealModal.open" class="modal-mask" role="dialog" aria-modal="true" aria-label="提交违约申诉" @click.self="appealModal.open = false">
      <div class="modal-box">
        <div class="modal-header">
          <span>提交违约申诉{{ appealModal.reservation ? ` · ${appealModal.reservation.seatNo} 座` : '' }}</span>
        </div>
        <div class="modal-body">
          <div class="form-group" v-if="appealModal.selectable">
            <label class="form-label" for="ap-sel">选择要申诉的违约记录</label>
            <select id="ap-sel" v-model="appealModal.selectedId" class="select">
              <option v-for="vr in violationReservations" :key="vr.id" :value="vr.id">
                {{ vr.reservationNo }} · {{ vr.roomName }} {{ vr.seatNo }}（{{ vr.reserveDate }} {{ statusLabel(vr.status) }}）
              </option>
            </select>
          </div>
          <div class="form-group" v-else>
            <label class="form-label">关联违约单号</label>
            <input class="input" :value="appealModal.reservation?.reservationNo" disabled />
          </div>
          <div class="form-group">
            <label class="form-label" for="ap-reason">申诉原因说明（至少 6 个字）</label>
            <textarea id="ap-reason" v-model.trim="appealModal.reason" class="textarea" rows="4" placeholder="请如实填写课程调整、闸机故障等客观情况…"></textarea>
          </div>
        </div>
        <div class="modal-footer">
          <button class="btn" @click="appealModal.open = false">取消</button>
          <button class="btn btn-primary" :disabled="appealModal.submitting" @click="submitAppeal">
            {{ appealModal.submitting ? '提交中…' : '提交审核' }}
          </button>
        </div>
      </div>
    </div>

    <!-- 桌面占座/私人物品滞留上报弹窗 -->
    <div v-if="incModal.open" class="modal-mask" @click.self="incModal.open = false">
      <div class="modal-box">
        <div class="modal-header">
          <span>上报桌面占座/遗留私人物品 · {{ incModal.reservation?.roomName }} {{ incModal.reservation?.seatNo }}</span>
        </div>
        <div class="modal-body">
          <div class="form-group">
            <label class="form-label">现场异常类型</label>
            <select v-model="incModal.incidentType" class="select">
              <option value="BELONGINGS_LEFT">前序遗留书本/水杯/包袋等私人物品占座</option>
              <option value="OVERSTAY_HOGGING">前序人员结束时段后超时滞留拒不离座</option>
              <option value="UNAUTHORIZED_OCCUPY">无预约人员强行霸占座位</option>
            </select>
          </div>
          <div class="form-group">
            <label class="form-label">情况说明</label>
            <textarea v-model.trim="incModal.description" class="textarea" rows="3" placeholder="简述桌面私人物品情况，馆员将到场清台并自动溯源前序占用人..."></textarea>
          </div>
          <label class="chk-label">
            <input type="checkbox" v-model="incModal.requestReassign" />
            同时为我自动改派同自习室邻近空闲座位（不耽误自习）
          </label>
        </div>
        <div class="modal-footer">
          <button class="btn" @click="incModal.open = false">取消</button>
          <button class="btn btn-warn" :disabled="incModal.submitting" @click="submitIncident">
            {{ incModal.submitting ? '提交中...' : '上报馆员清台' }}
          </button>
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
  </main>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import * as echarts from '../utils/seatCharts'
import { CalendarCheck, Clock, ShieldCheck, AlertTriangle, Users, PieChart, BarChart2, TrendingUp, MessageSquarePlus, Search } from 'lucide-vue-next'
import { api } from '../api/http'
import { askConfirm, authState, refreshProfile, showToast } from '../stores/auth'
import { activePhase } from '../stores/ambience'
import QrModal from '../components/QrModal.vue'
import { useRoute, useRouter } from 'vue-router'
import { anchorQueue, secondsLeft } from '../utils/queueClock.js'
import WaitlistPanel from '../components/WaitlistPanel.vue'
import StudyWeek from '../components/StudyWeek.vue'
import { liveDate, liveClock, realtimeState } from '../stores/realtime'

const route=useRoute(), router=useRouter()
const tab = ref(['feedback','waitlist'].includes(route.query.tab) ? route.query.tab : 'reservations')
const statusFilter = ref('')
const resKeyword = ref('')
const resPage = ref(1)
const resPageSize = 10
const loadingRes = ref(false)
const reservations = ref([])
const reportMode = ref('week')
const reportLoading = ref(false)
const reportFailed = ref(false)
const showCharts = computed(() => reportMode.value === 'profile' && reservations.value.length > 0)
let reportRequest = 0

async function showDay(date) {
  tab.value = 'reservations'
  if (statusFilter.value) {
    statusFilter.value = ''
    await loadReservations()
  }
  resKeyword.value = date
  resPage.value = 1
  await nextTick()
  document.querySelector('.res-toolbar')?.scrollIntoView({ block: 'center', behavior: 'smooth' })
}

const filteredReservations = computed(() => {
  const kw = resKeyword.value.trim().toLowerCase()
  if (!kw) return reservations.value
  return reservations.value.filter((r) => {
    const hay = [r.reservationNo, r.roomName, r.roomCode, r.seatNo, r.reserveDate, r.remark, r.teamCode]
      .filter(Boolean)
      .join(' ')
      .toLowerCase()
    return hay.includes(kw)
  })
})

const resTotalPages = computed(() => Math.max(1, Math.ceil(filteredReservations.value.length / resPageSize)))

const pagedReservations = computed(() => {
  const start = (resPage.value - 1) * resPageSize
  return filteredReservations.value.slice(start, start + resPageSize)
})

const visiblePageItems = computed(() => {
  const total = resTotalPages.value
  const current = resPage.value
  const items = []
  if (total <= 7) {
    for (let i = 1; i <= total; i++) items.push({ type: 'page', value: i })
    return items
  }
  if (current <= 4) {
    for (let i = 1; i <= 5; i++) items.push({ type: 'page', value: i })
    items.push({ type: 'ellipsis', key: 'ellipsis-r' })
    items.push({ type: 'page', value: total })
    return items
  }
  if (current >= total - 3) {
    items.push({ type: 'page', value: 1 })
    items.push({ type: 'ellipsis', key: 'ellipsis-l' })
    for (let i = total - 4; i <= total; i++) items.push({ type: 'page', value: i })
    return items
  }
  items.push({ type: 'page', value: 1 })
  items.push({ type: 'ellipsis', key: 'ellipsis-l' })
  for (let i = current - 1; i <= current + 1; i++) items.push({ type: 'page', value: i })
  items.push({ type: 'ellipsis', key: 'ellipsis-r' })
  items.push({ type: 'page', value: total })
  return items
})
const teams = ref([])
const joinCode = ref('')
const joiningTeam = ref(false)
const waitlists = ref([])
const waitBusy=ref(null), waitFailed=ref(false), waitLoading=ref(false)
const activeOffers=computed(()=>waitlists.value.filter(w=>secondsLeft(w,realtimeState.nowMs)>0).length)
const activeQueueCount=computed(()=>activeOffers.value+waitlists.value.filter(w=>w.status==='WAITING').length)
let waitRequest=0, queueTimer
async function focusQueue() {
  await nextTick()
  const list=document.getElementById('my-waitlist')
  const match=[...(list?.querySelectorAll('[data-queue]')||[])].find(el=>el.dataset.queue===String(route.query.waitId))
  ;(match || list)?.scrollIntoView({block:'start'})
}
async function openQueue() {
  tab.value='waitlist'
  await loadWaitlists()
  await focusQueue()
}
function refreshQueueIfVisible() {
  if (!document.hidden && !waitLoading.value && !waitBusy.value && (tab.value==='waitlist' || activeQueueCount.value || !realtimeState.sseConnected)) loadWaitlists()
}
function queueNotification(e) { if(e.detail?.category==='WAITLIST') loadWaitlists() }
watch(()=>route.fullPath,()=>{
  if(route.query.tab==='waitlist') openQueue()
  if(route.query.tab==='feedback') openFeedback()
})
const incidents = ref([])
const feedbacks = ref([])
const repairSeats=ref([]),seatLoading=ref(false),seatFailed=ref(false),pendingSeat=ref('')
const focusTicket=ref(''),feedbackFailed=ref(false)
const chosenSeat=computed(()=>repairSeats.value.find(s=>s.seatNo===fbForm.seatNo))
let seatRequest=0,feedbackRequest=0
async function loadRepairSeats(preselect='') {
  const request=++seatRequest, room=fbForm.roomId
  pendingSeat.value=preselect
  fbForm.seatNo=''; repairSeats.value=[]; seatFailed.value=false; seatLoading.value=!!room
  if(!room) return
  try {
    const res=await api.getSeatMap(room)
    if(request!==seatRequest) return
    repairSeats.value=res.data.seats || []
    if(repairSeats.value.some(s=>s.seatNo===preselect)) fbForm.seatNo=preselect
    else if(preselect) showToast('原座位已变化，请重新选择','warn')
  } catch { if(request===seatRequest) seatFailed.value=true }
  finally { if(request===seatRequest) seatLoading.value=false }
}
async function focusFeedback(no) {
  focusTicket.value=no || ''
  await nextTick()
  if(tab.value!=='feedback') return
  const el=(no && document.getElementById('ticket-'+no)) || document.getElementById('my-feedback')
  el?.focus({preventScroll:true}); el?.scrollIntoView({block:'start'})
}
async function openFeedback(loaded=false) {
  tab.value='feedback'
  const q=route.query
  if(q.roomId && q.seatNo) {
    const room=roomOptions.value.find(r=>r.id===Number(q.roomId))
    if(room) {
      fbForm.category='FACILITY'; fbForm.roomId=room.id
      await loadRepairSeats(String(q.seatNo))
    } else showToast('未找到原自习室，请重新选择','warn')
  }
  if(!loaded) await loadFeedbacks()
  if(route.query.tab==='feedback') await focusFeedback(String(q.feedbackNo || ''))
}
const roomOptions = ref([])
const fbSubmitting = ref(false)
const fbForm = reactive({ category: 'FACILITY', roomId: '', seatNo: '', title: '', content: '' })
const creditSummary = ref(null)
const heatmapData = ref(null)
const preferTags = ref(authState.user?.preferTags || '')

const statusChartEl = ref(null)
const roomChartEl = ref(null)
const creditChartEl = ref(null)
let statusChart = null
let roomChart = null
let creditChart = null

const qrModal = reactive({ open: false, reservationId: null, token: '', label: '', reserveDate: '', startTime: '', status: '' })
const appealModal = reactive({ open: false, reservation: null, selectedId: null, selectable: false, reason: '', submitting: false })
const violationReservations = computed(() =>
  reservations.value.filter((r) => r.status === 'NO_SHOW_VIOLATION' || r.status === 'LEAVE_TIMEOUT_VIOLATION')
)
const incModal = reactive({
  open: false,
  reservation: null,
  incidentType: 'BELONGINGS_LEFT',
  description: '到场发现桌面仍摆放前序同学遗留私人物品，影响入座，申请馆员清台。',
  requestReassign: true,
  submitting: false
})

const calendarCells = computed(() => {
  const span = heatmapData.value?.days || 90
  const map = new Map()
  ;(heatmapData.value?.daily || []).forEach((d) => {
    map.set(d.day, d)
  })
  const cells = []
  const now = new Date((heatmapData.value?.asOf?.slice(0, 10) || liveDate.value) + 'T12:00:00')
  for (let i = span - 1; i >= 0; i--) {
    const dt = new Date(now.getTime() - i * 86400000)
    const y = dt.getFullYear()
    const m = String(dt.getMonth() + 1).padStart(2, '0')
    const day = String(dt.getDate()).padStart(2, '0')
    const key = `${y}-${m}-${day}`
    const row = map.get(key)
    const hrs = row ? Number(row.hours || 0) : 0
    const sessions = row ? Number(row.sessions || 0) : 0
    let level = 'l0'
    if (hrs >= 6) level = 'l3'
    else if (hrs >= 3) level = 'l2'
    else if (hrs > 0) level = 'l1'
    cells.push({ day: key, hours: hrs, sessions, level })
  }
  return cells
})

function fmtTime(t) { return t ? String(t).slice(0, 5) : '' }

function sourceLabel(s) {
  return { MANUAL: '平面图选座', RECOMMEND: '偏好推荐', NLP: '自然语言/排程', WAITLIST: '候补递补', TEAM: '连座组队' }[s] || s
}

function statusLabel(s) {
  return {
    PENDING_CHECKIN: '待现场扫码', IN_USE: '使用中', TEMP_LEAVE: '暂离中',
    COMPLETED: '已完成', CANCELLED: '已取消',
    NO_SHOW_VIOLATION: '未签到违约', LEAVE_TIMEOUT_VIOLATION: '暂离超时违约'
  }[s] || s
}

function statusClass(s) {
  if (s === 'IN_USE' || s === 'COMPLETED') return 'st-green'
  if (s === 'PENDING_CHECKIN') return 'st-pending'
  if (s === 'TEMP_LEAVE') return 'st-warn'
  if (s && s.includes('VIOLATION')) return 'st-danger'
  return 'st-gray'
}

function appealLabel(s) {
  return { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回' }[s] || s
}

function appealClass(s) {
  if (s === 'APPROVED') return 'st-green'
  if (s === 'REJECTED') return 'st-danger'
  return 'st-warn'
}

function incidentTypeLabel(t) {
  return { BELONGINGS_LEFT: '私人物品滞留占座', OVERSTAY_HOGGING: '前序超时霸座', UNAUTHORIZED_OCCUPY: '无预约强占' }[t] || t
}

function openQr(r) {
  qrModal.reservationId = r.id
  qrModal.token = r.qrToken
  qrModal.label = `${r.roomName} ${r.seatNo}`
  qrModal.reserveDate = r.reserveDate
  qrModal.startTime = r.startTime
  qrModal.status = r.status
  qrModal.open = true
}

function openAppealModal(r) {
  appealModal.reservation = r
  appealModal.selectedId = r.id
  appealModal.selectable = false
  appealModal.reason = ''
  appealModal.open = true
}

function openQuickAppeal() {
  if (!violationReservations.value.length) {
    showToast('当前没有可申诉的违约记录', 'warn')
    return
  }
  appealModal.reservation = null
  appealModal.selectedId = violationReservations.value[0].id
  appealModal.selectable = true
  appealModal.reason = ''
  appealModal.open = true
}

function fbCatLabel(c) { return { FACILITY: '设施报修', ENVIRONMENT: '静音环境', SUGGESTION: '功能建议' }[c] || c }
function fbStatusLabel(s) { return { PENDING: '待受理', PROCESSING: '处理中', RESOLVED: '已办结' }[s] || s }
function fbStatusClass(s) { return s === 'RESOLVED' ? 'st-green' : (s === 'PROCESSING' ? 'st-warn' : 'st-pending') }

function openIncidentModal(r) {
  incModal.reservation = r
  incModal.incidentType = 'BELONGINGS_LEFT'
  incModal.description = `按时到达 ${r.roomName} ${r.seatNo} 座发现桌面遗留私人物品或前人未离座，申请馆员清台协调。`
  incModal.requestReassign = true
  incModal.open = true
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

async function loadTeams() {
  try {
    const res = await api.myTeams()
    teams.value = res.data || []
  } catch {
    teams.value = []
  }
}

async function joinByCode() {
  if (!joinCode.value) return
  joiningTeam.value = true
  try {
    const res = await api.joinTeam(joinCode.value)
    showToast(res.msg)
    joinCode.value = ''
    await Promise.all([loadTeams(), loadReservations()])
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    joiningTeam.value = false
  }
}

async function loadWaitlists() {
  const id=++waitRequest
  waitLoading.value=true
  try {
    const res=await api.myWaitlist()
    if(id!==waitRequest) return
    if (!Array.isArray(res.data)) throw Error('候补数据暂不可用')
    waitlists.value=anchorQueue(res.data,waitlists.value,Date.now(),realtimeState.serverOffsetMs)
    waitFailed.value=false
  } catch { if(id===waitRequest) waitFailed.value=true }
  finally { if(id===waitRequest) waitLoading.value=false }
}

async function loadIncidents() {
  try {
    const res = await api.myIncidents()
    incidents.value = res.data || []
  } catch {
    incidents.value = []
  }
}

async function loadFeedbacks() {
  const request=++feedbackRequest
  try {
    const res=await api.myFeedbacks()
    if(request===feedbackRequest) { feedbacks.value=res.data || []; feedbackFailed.value=false }
  } catch { if(request===feedbackRequest) feedbackFailed.value=true }
}

async function submitFeedback() {
  fbSubmitting.value = true
  try {
    if(seatLoading.value || seatFailed.value) return
    const result=await api.submitFeedback({
      category: fbForm.category,
      roomId: fbForm.roomId ? Number(fbForm.roomId) : null,
      seatNo: fbForm.seatNo,
      title: fbForm.title,
      content: fbForm.content
    })
    showToast('反馈已提交，管理员处理后将实时通知你')
    fbForm.title = ''
    fbForm.seatNo = ''
    fbForm.content = ''
    await loadFeedbacks()
    await focusFeedback(result.data?.feedbackNo)
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    fbSubmitting.value = false
  }
}

async function loadCredit() {
  try {
    const res = await api.creditSummary()
    creditSummary.value = res.data
    await nextTick()
    renderCreditChart()
  } catch {
    creditSummary.value = null
  }
}

async function loadHeatmap() {
  const request = ++reportRequest
  reportLoading.value = true
  try {
    const res = await api.myHeatmap(90)
    if (request !== reportRequest) return
    if (!res.data) throw new Error('统计数据为空')
    heatmapData.value = res.data
    reportFailed.value = false
  } catch {
    if (request === reportRequest) reportFailed.value = true
  } finally {
    if (request === reportRequest) reportLoading.value = false
  }
}

async function doAction(type, r) {
  try {
    if (type === 'cancel') {
      const ok = await askConfirm({ title: '确认取消预约', message: `确认取消 ${r.roomName} ${r.seatNo} 预约吗？`, danger: true })
      if (!ok) return
      await api.cancelReservation(r.id)
      showToast('预约已取消')
    } else if (type === 'checkout') {
      const ok = await askConfirm({ title: '确认签退', message: `确认签退并释放 ${r.roomName} ${r.seatNo} 座位吗？`, danger: true })
      if (!ok) return
      await api.checkOut(r.id)
      showToast('签退成功')
    } else if (type === 'leave') {
      await api.tempLeave(r.id)
      showToast('已登记暂离')
    } else if (type === 'extend') {
      await api.extendReservation(r.id, 60)
      showToast('已续约 1 小时')
    }
    await loadAll()
  } catch (e) {
    showToast(e.message, 'error')
  }
}

async function submitIncident() {
  if (!incModal.reservation) return
  incModal.submitting = true
  try {
    const res = await api.reportIncident({
      seatId: incModal.reservation.seatId,
      reservationId: incModal.reservation.id,
      incidentType: incModal.incidentType,
      description: incModal.description,
      requestReassign: incModal.requestReassign
    })
    showToast(res.msg)
    incModal.open = false
    await Promise.all([loadReservations(), loadIncidents()])
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    incModal.submitting = false
  }
}

async function submitAppeal() {
  const rid = appealModal.selectable ? appealModal.selectedId : appealModal.reservation?.id
  if (!rid) {
    showToast('请选择要申诉的违约记录', 'warn')
    return
  }
  if (appealModal.reason.length < 6) {
    showToast('请填写至少 6 个字的申诉说明', 'warn')
    return
  }
  appealModal.submitting = true
  try {
    await api.submitAppeal({ reservationId: rid, reason: appealModal.reason })
    showToast('申诉已提交，等待管理员审核')
    appealModal.open = false
    await loadCredit()
    tab.value = 'credit'
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    appealModal.submitting = false
  }
}

async function confirmWait(w) {
  if (waitBusy.value || w.status!=='OFFERED') return
  if (!secondsLeft(w,Date.now())) return loadWaitlists()
  waitBusy.value=w.id
  try {
    const res=await api.confirmWaitlist(w.id)
    showToast('候补已转为预约，请按时到场签到')
    statusFilter.value=''
    resKeyword.value=res.data?.reservationNo || w.reserveDate
    resPage.value=1
    await loadReservations()
    tab.value='reservations'
    await nextTick()
    document.querySelector('.res-toolbar')?.scrollIntoView({block:'center'})
  } catch (e) { showToast(e.message,'error') }
  finally { await loadWaitlists(); waitBusy.value=null }
}
async function cancelWait(w) {
  if (waitBusy.value) return
  const offer=w.status==='OFFERED'
  const ok=await askConfirm({ title:offer?'放弃候补名额':'退出候补', message:w.roomName+' '+(w.offeredSeatNo || w.targetSeatNo || '')+' · '+w.reserveDate+' '+fmtTime(w.startTime)+'–'+fmtTime(w.endTime)+(offer?'，放弃后将立即顺延给下一位。':'，退出后原顺位不保留。'), danger:true })
  if (!ok || waitBusy.value) return
  if (!waitlists.value.some(item=>item.id===w.id && item.status===w.status)) return loadWaitlists()
  waitBusy.value=w.id
  try { await api.cancelWaitlist(w.id); showToast(offer?'已放弃名额':'已退出候补') }
  catch (e) { showToast(e.message,'error') }
  finally { await loadWaitlists(); waitBusy.value=null }
}

async function savePreferTags() {
  try {
    await api.updatePreferences(preferTags.value)
    await refreshProfile()
    showToast('偏好设置已保存')
  } catch (e) {
    showToast(e.message, 'error')
  }
}

function chartPalette() {
  const dark = activePhase.value === 'night'
  return {
    text: dark ? '#afc0d4' : '#43534c',
    muted: dark ? '#7b90a8' : '#687770',
    grid: dark ? '#24364b' : '#e3e8e3',
    brand: dark ? '#2dd4bf' : '#1b5945',
    blue: dark ? '#60a5fa' : '#1b4f87',
    amber: dark ? '#fbbf24' : '#c07612',
    danger: dark ? '#f87171' : '#b53636',
    gray: dark ? '#475569' : '#94a3b8'
  }
}

function renderBookingCharts() {
  const list = reservations.value || []
  if (!list.length) return
  const p = chartPalette()

  if (statusChartEl.value) {
    if (!statusChart) statusChart = echarts.init(statusChartEl.value)
    let done = 0, active = 0, cancel = 0, viol = 0
    list.forEach((r) => {
      if (r.status === 'COMPLETED') done++
      else if (['IN_USE', 'TEMP_LEAVE', 'PENDING_CHECKIN'].includes(r.status)) active++
      else if (r.status === 'CANCELLED') cancel++
      else viol++
    })
    statusChart.setOption({
      backgroundColor: 'transparent',
      tooltip: { trigger: 'item', formatter: '{b}：{c} 次（{d}%）' },
      legend: { orient: 'vertical', right: 8, top: 'center', textStyle: { color: p.text, fontSize: 12 } },
      series: [{
        type: 'pie',
        radius: ['46%', '72%'],
        center: ['36%', '52%'],
        label: { show: false },
        data: [
          { value: done, name: '按时履约', itemStyle: { color: p.brand } },
          { value: active, name: '进行中/待签', itemStyle: { color: p.blue } },
          { value: cancel, name: '主动取消', itemStyle: { color: p.gray } },
          { value: viol, name: '违约记录', itemStyle: { color: p.danger } }
        ].filter((d) => d.value > 0)
      }]
    })
    statusChart.resize()
  }

  if (roomChartEl.value) {
    if (!roomChart) roomChart = echarts.init(roomChartEl.value)
    const counts = new Map()
    list.forEach((r) => {
      const k = r.roomCode ? `${r.roomCode} 室` : (r.roomName || '其他')
      counts.set(k, (counts.get(k) || 0) + 1)
    })
    const keys = Array.from(counts.keys()).sort()
    roomChart.setOption({
      backgroundColor: 'transparent',
      tooltip: { trigger: 'axis' },
      grid: { left: 38, right: 16, top: 20, bottom: 26 },
      xAxis: { type: 'category', data: keys, axisLabel: { color: p.text, fontSize: 12 } },
      yAxis: { type: 'value', minInterval: 1, splitLine: { lineStyle: { color: p.grid } }, axisLabel: { color: p.muted, fontSize: 11 } },
      series: [{
        name: '预约次数',
        type: 'bar',
        barMaxWidth: 34,
        data: keys.map((k) => counts.get(k)),
        itemStyle: { color: p.brand, borderRadius: [4, 4, 0, 0] }
      }]
    })
    roomChart.resize()
  }
}

function renderCreditChart() {
  if (!creditChartEl.value || !creditSummary.value) return
  const p = chartPalette()
  if (creditChart && creditChart.getDom() !== creditChartEl.value) {
    creditChart.dispose()
    creditChart = null
  }
  if (!creditChart) creditChart = echarts.init(creditChartEl.value)
  const threshold = Number(creditSummary.value.threshold)
  const logs = [...(creditSummary.value.logs || [])].reverse()
  const labels = logs.length ? logs.map((l) => String(l.createdAt || '').slice(5, 10)) : ['当前']
  const values = logs.length ? logs.map((l) => Number(l.balanceAfter ?? creditSummary.value.creditScore)) : [Number(creditSummary.value.creditScore ?? 100)]
  if (values[values.length - 1] !== Number(creditSummary.value.creditScore)) {
    labels.push('当前')
    values.push(Number(creditSummary.value.creditScore ?? 100))
  }
  creditChart.setOption({
    backgroundColor: 'transparent',
    tooltip: { trigger: 'axis', formatter: '{b}<br/>信用分：{c}' },
    grid: { left: 40, right: 20, top: 26, bottom: 24 },
    xAxis: { type: 'category', data: labels, axisLabel: { color: p.muted, fontSize: 11 } },
    yAxis: { type: 'value', min: Math.max(0, Math.min(50, threshold - 5, ...values) - 5), max: Math.max(105, threshold, ...values), splitLine: { lineStyle: { color: p.grid } }, axisLabel: { color: p.muted, fontSize: 11 } },
    series: [{
      name: '信用分',
      type: 'line',
      smooth: true,
      symbolSize: 6,
      data: values,
      lineStyle: { color: p.brand, width: 2.5 },
      itemStyle: { color: p.brand },
      areaStyle: { color: activePhase.value === 'night' ? 'rgba(45,212,191,0.14)' : 'rgba(27,89,69,0.10)' },
      markLine: {
        silent: true,
        symbol: 'none',
        lineStyle: { color: p.danger, type: 'dashed', width: 1.5 },
        label: { position: 'insideEndTop', formatter: threshold + ' 分限权线', color: p.danger, fontSize: 11 },
        data: [{ yAxis: threshold }]
      }
    }]
  })
  creditChart.resize()
}

function handleResize() {
  statusChart?.resize()
  roomChart?.resize()
  creditChart?.resize()
}

async function loadAll() {
  await Promise.all([loadHeatmap(), loadReservations(), loadTeams(), loadWaitlists(), loadIncidents(), loadFeedbacks(), loadCredit(), refreshProfile()])
  await nextTick()
  renderBookingCharts()
  if (tab.value === 'credit') renderCreditChart()
}

function handleMutated() {
  loadAll()
}

watch(showCharts, async visible => {
  if (visible) {
    await nextTick()
    if (showCharts.value) renderBookingCharts()
  } else {
    statusChart?.dispose()
    roomChart?.dispose()
    statusChart = roomChart = null
  }
})
watch(liveDate, loadHeatmap)
watch(() => liveClock.value.slice(0, 5), () => {
  if (!reportLoading.value && reservations.value.some(r => r.reserveDate === liveDate.value && ['IN_USE', 'TEMP_LEAVE'].includes(r.status))) loadHeatmap()
})

watch([resKeyword, statusFilter], () => {
  resPage.value = 1
})

watch(resTotalPages, (max) => {
  if (resPage.value > max) resPage.value = max
})

watch(tab, async (val) => {
  if(val!=='feedback' && route.query.tab==='feedback') {
    const query={...route.query}; delete query.tab; delete query.feedbackNo; delete query.roomId; delete query.seatNo
    router.replace({path:route.path,query})
  }
  if (val!=='waitlist' && route.query.tab==='waitlist') {
    const query={...route.query}; delete query.tab; delete query.waitId
    router.replace({path:route.path,query})
  }
  await nextTick()
  if (val === 'credit') renderCreditChart()
})

watch(activePhase, () => {
  renderBookingCharts()
  if (tab.value === 'credit') renderCreditChart()
})

onMounted(async () => {
  window.addEventListener('campus-sse-notification',queueNotification)
  document.addEventListener('visibilitychange',refreshQueueIfVisible)
  queueTimer=setInterval(refreshQueueIfVisible,15000)
  try {
    const rRes = await api.listRooms({includeClosed:true})
    roomOptions.value = rRes.data || []
  } catch { roomOptions.value = [] }
  await loadAll()
  if(tab.value==='waitlist') await focusQueue()
  if(tab.value==='feedback') await openFeedback(true)
  window.addEventListener('campus-seat-mutated', handleMutated)
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  clearInterval(queueTimer)
  window.removeEventListener('campus-sse-notification',queueNotification)
  document.removeEventListener('visibilitychange',refreshQueueIfVisible)
  window.removeEventListener('campus-seat-mutated', handleMutated)
  window.removeEventListener('resize', handleResize)
  statusChart?.dispose()
  roomChart?.dispose()
  creditChart?.dispose()
})
</script>

<style scoped>
.repair-panel,.repair-record { scroll-margin-top:110px; min-width:0; overflow-wrap:anywhere; }
.repair-panel:focus { outline:none; }
.repair-record.focused { outline:2px solid var(--brand); outline-offset:-2px; }
.repair-quick { display:flex; flex-wrap:wrap; gap:6px; margin-bottom:12px; }
.repair-quick button { border:1px solid var(--border); color:var(--text-secondary); border-radius:5px; background:var(--bg-card); padding:5px 8px; font-size:12px; cursor:pointer; }
.repair-quick button[aria-pressed=true],.repair-quick button:hover { color:var(--brand); border-color:var(--brand); background:var(--brand-soft); }
.repair-hint { font-size:12px; margin-bottom:10px; color:var(--text-secondary); line-height:1.6; }
.repair-progress { display:grid; grid-template-columns:repeat(3,1fr); gap:4px; margin:12px 0 8px; }
.repair-progress span { padding-top:5px; font-size:12px; color:var(--text-muted); border-top:3px solid var(--border); }
.repair-progress .done { color:var(--brand); border-color:var(--brand); }
@media(max-width:760px){.repair-panel,.repair-panel .two-col {grid-template-columns:minmax(0,1fr)} .repair-panel .card {min-width:0} }
.queue-banner { display:flex; align-items:center; justify-content:space-between; gap:10px; flex-wrap:wrap; margin-top:12px; padding:12px; background:var(--brand-soft); color:var(--brand); border-radius:6px; font-size:13px; }
.report-toolbar,.report-refresh,.report-modes { display:flex; gap:8px; flex-wrap:wrap; align-items:center; }
.report-toolbar { justify-content:space-between; margin-bottom:10px; }
.report-modes { background:var(--bg-muted); padding:3px; border-radius:7px; gap:2px; }
.report-toolbar button { border:0; background:none; color:var(--text-secondary); padding:7px 12px; cursor:pointer; font-size:13px; border-radius:5px; }
.report-modes button[aria-pressed=true] { background:var(--bg-card); color:var(--brand); font-weight:700; box-shadow:0 1px 3px #0001; }
.report-refresh { font-size:12px; color:var(--text-secondary); }
.report-refresh button { color:var(--brand); font-weight:600; padding-inline:4px; }
.report-error { font-size:13px; color:var(--danger); }
@media(max-width:760px){
  .page-container .tabs { display:flex; overflow-x:auto; flex-wrap:nowrap; max-width:100%; }
  .page-container .tab-btn { flex:none; white-space:nowrap; }
  .page-container .card-header,.page-container .pagination-bar { flex-wrap:wrap; gap:8px; }
  .page-container .res-toolbar,.page-container .res-search-box { min-width:0; max-width:100%; }
  .page-container .res-search-box { flex:1 1 190px; }
  .page-container .res-search-input { min-width:0; }
  .page-container .table-wrap { overflow-x:auto; }
  .page-container .chart-card { min-width:0; }
}
.portrait-card { padding: 14px 18px; }
.portrait-top { display: flex; justify-content: space-between; align-items: flex-start; flex-wrap: wrap; gap: 12px; margin-bottom: 12px; }
.portrait-note { margin: 10px 0; line-height: 1.6; }
.credit-guide { display: grid; gap: 4px; padding: 10px 12px; margin: 12px 0; border-left: 3px solid var(--brand); background: var(--bg-subtle); font-size: 13px; line-height: 1.6; color: var(--text-secondary); }
.credit-guide strong { color: var(--text-primary); }
.portrait-stats { display: flex; flex-wrap: wrap; gap: 16px; margin-top: 6px; font-size: 13px; color: var(--text-secondary); }
.portrait-stats strong { color: var(--brand); font-variant-numeric: tabular-nums; }
.hm-legend { display: flex; align-items: center; gap: 4px; font-size: 11.5px; color: var(--text-muted); }
.heatmap-cells { display: grid; grid-template-columns: repeat(30, minmax(0, 1fr)); gap: 4px; }
.hm-sq { width: 100%; aspect-ratio: 1; max-width: 15px; border-radius: 2px; background: var(--bg-muted); }
.hm-sq.l0 { background: var(--bg-muted); }
.hm-sq.l1 { background: #b8dec9; }
.hm-sq.l2 { background: #5aa882; }
.hm-sq.l3 { background: #1b5945; }
html[data-ambience="night"] .hm-sq.l1 { background: rgba(45, 212, 191, 0.25); }
html[data-ambience="night"] .hm-sq.l2 { background: rgba(45, 212, 191, 0.52); }
html[data-ambience="night"] .hm-sq.l3 { background: #2dd4bf; }

.op-btns { display: flex; flex-wrap: wrap; gap: 6px; }
.res-toolbar { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.res-search-box {
  display: flex;
  align-items: center;
  gap: 6px;
  background: var(--bg-subtle);
  border: 1px solid var(--border-strong);
  border-radius: 5px;
  padding: 0 8px;
  height: 32px;
  min-width: 220px;
}
.res-search-box:focus-within { border-color: var(--brand); background: var(--bg-card); }
.res-search-icon { color: var(--text-muted); flex-shrink: 0; }
.res-search-input {
  border: none;
  background: transparent;
  outline: none;
  width: 100%;
  font-size: 12.5px;
  color: var(--text-primary);
}
.res-search-clear {
  border: none;
  background: transparent;
  color: var(--text-muted);
  cursor: pointer;
  font-size: 15px;
  line-height: 1;
  padding: 0 2px;
}
.pagination-bar {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--border);
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}
.pg-info { font-size: 12.5px; color: var(--text-secondary); font-variant-numeric: tabular-nums; }
.pg-controls { display: flex; align-items: center; gap: 4px; flex-wrap: wrap; }
.pg-btn {
  min-width: 30px;
  height: 29px;
  padding: 0 9px;
  border: 1px solid var(--border-strong);
  border-radius: 5px;
  background: var(--bg-card);
  color: var(--text-secondary);
  font-size: 12.5px;
  cursor: pointer;
  font-variant-numeric: tabular-nums;
  transition: background 0.14s ease, border-color 0.14s ease, color 0.14s ease;
}
.pg-btn:hover:not(:disabled):not(.active) { background: var(--bg-subtle); color: var(--text-primary); }
.pg-btn:disabled { opacity: 0.45; cursor: not-allowed; }
.pg-num.active {
  background: var(--brand);
  border-color: var(--brand);
  color: #fff;
  font-weight: 700;
}
html[data-ambience="night"] .pg-num.active { color: #051618; }
.pg-ellipsis { padding: 0 4px; color: var(--text-muted); font-size: 13px; }
.join-team-form { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.team-grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 14px; }
.team-card { border: 1px solid var(--border); border-radius: 7px; padding: 13px 15px; background: var(--bg-subtle); }
.tc-top { display: flex; justify-content: space-between; align-items: flex-start; gap: 10px; padding-bottom: 10px; border-bottom: 1px solid var(--border); }
.tc-members { margin-top: 10px; display: flex; flex-direction: column; gap: 7px; }
.tc-member-row { display: flex; justify-content: space-between; align-items: center; font-size: 13px; }

.charts-row { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; margin-top: 14px; }
.chart-card { overflow: hidden; }
.mc-chart-box { width: 100%; height: 195px; padding: 6px 10px; }
.mc-credit-chart { width: 100%; height: 185px; }
.sub-head-row { display: flex; justify-content: space-between; align-items: center; margin: 14px 0 9px; gap: 8px; }
.two-col { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }

.credit-grid { display: grid; grid-template-columns: 1fr 1.3fr; gap: 16px; }
.credit-hero { display: flex; align-items: center; gap: 16px; padding-bottom: 14px; border-bottom: 1px solid var(--border); }
.score-num { font-size: 42px; font-weight: 700; color: var(--brand); line-height: 1; font-variant-numeric: tabular-nums; }
.score-num.low { color: var(--danger); }
.pref-box { margin-top: 14px; padding-bottom: 14px; border-bottom: 1px solid var(--border); }
.sub-h4 { margin: 14px 0 9px; font-size: 14px; }
.appeal-list { display: flex; flex-direction: column; gap: 10px; }
.appeal-item { padding: 11px 13px; border: 1px solid var(--border); border-radius: 6px; background: var(--bg-subtle); }
.ai-head { display: flex; justify-content: space-between; gap: 8px; font-size: 13.5px; }
.ai-reason, .ai-reply { margin: 5px 0 0; font-size: 13px; color: var(--text-secondary); }
.ai-reply { color: var(--brand); }
.chk-label { display: inline-flex; align-items: center; gap: 6px; font-size: 13px; color: var(--text-secondary); cursor: pointer; }

@media (max-width: 900px) {
  .credit-grid, .team-grid, .charts-row, .two-col { grid-template-columns: 1fr; }
  .heatmap-cells { grid-template-columns: repeat(18, minmax(0, 1fr)); }
}
</style>
