<template>
  <div class="app-shell" :class="{ 'admin-page': route.path === '/admin' }">
    <header v-if="showNav" class="topbar">
      <div class="topbar-inner">
        <router-link to="/" class="brand-mark">
          <span class="brand-icon">
            <BookOpen :size="15" :stroke-width="2" />
          </span>
          <span class="hide-sm">自习空间调度与信用治理</span>
        </router-link>

        <nav class="nav-links">
          <router-link to="/" class="nav-item" exact-active-class="router-link-active">
            <LayoutGrid :size="14" :stroke-width="1.8" />
            <span>空间导览台</span>
          </router-link>
          <router-link to="/smart" class="nav-item">
            <Sparkles :size="14" :stroke-width="1.8" />
            <span>智能找座</span>
          </router-link>
          <router-link to="/my" class="nav-item">
            <CalendarCheck :size="14" :stroke-width="1.8" />
            <span>预约与信用</span>
          </router-link>
          <router-link v-if="adminFlag" to="/admin" class="nav-item">
            <BarChart3 :size="14" :stroke-width="1.8" />
            <span>管理工作台</span>
            <span v-if="realtimeState.pendingIncidentsCount > 0" class="nav-dot-badge">
              {{ realtimeState.pendingIncidentsCount }}
            </span>
          </router-link>
          <router-link v-if="adminFlag" to="/screen" class="nav-item">
            <Monitor :size="14" :stroke-width="1.8" />
            <span>全馆实况</span>
          </router-link>
        </nav>

        <div class="user-bar" v-if="authState.user">
          <div class="ambience-wrap" ref="ambienceRef">
            <button
              type="button"
              class="btn btn-sm btn-ghost ambience-btn"
              @click="ambienceMenuOpen = !ambienceMenuOpen"
              :aria-expanded="ambienceMenuOpen"
              aria-haspopup="menu"
              :aria-label="`切换昼夜光影主题，当前为${activePhaseLabel}`"
              title="切换昼夜光影主题"
            >
              <Sun v-if="activePhase === 'morning' || activePhase === 'afternoon'" :size="14" :stroke-width="1.8" aria-hidden="true" />
              <Sunset v-else-if="activePhase === 'dusk'" :size="14" :stroke-width="1.8" aria-hidden="true" />
              <Moon v-else :size="14" :stroke-width="1.8" aria-hidden="true" />
              <span class="hide-sm">{{ activePhaseLabel }}</span>
            </button>
            <div v-if="ambienceMenuOpen" class="ambience-popover" role="menu">
              <button
                v-for="opt in ambienceOptions"
                :key="opt.key"
                type="button"
                class="ambience-opt"
                :class="{ active: ambienceState.mode === opt.key }"
                @click="chooseAmbience(opt.key)"
              >
                <strong>{{ opt.label }}</strong>
                <small>{{ opt.desc }}</small>
              </button>
            </div>
          </div>

          <span
            class="live-pulse-chip hide-sm"
            :class="{ offline: !realtimeState.dbConnected }"
            :title="realtimeState.sseConnected ? `实时连接正常（在线 ${realtimeState.activeSseClients} 个连接）` : '轮询同步中'"
          >
            <i class="pulse-dot" :class="{ sse: realtimeState.sseConnected }"></i>
            <span>{{ realtimeState.sseConnected ? '实时' : '定时' }} {{ liveClock }}</span>
          </span>

          <button
            class="btn btn-sm btn-ghost notif-btn"
            type="button"
            @click="openNotifications"
            :aria-label="`站内实时消息，未读 ${unreadCount} 条`"
            title="站内实时消息"
          >
            <Bell :size="14" :stroke-width="1.8" aria-hidden="true" />
            <span v-if="unreadCount > 0" class="notif-badge" aria-hidden="true">{{ unreadCount }}</span>
          </button>

          <button class="btn btn-sm btn-ghost" type="button" @click="openNotices" aria-label="馆内公告" title="馆内公告">
            <Megaphone :size="14" :stroke-width="1.8" aria-hidden="true" />
            <span class="hide-sm">公告</span>
          </button>

          <router-link
            v-if="authState.user.role === 'STUDENT'"
            to="/my"
            class="credit-text"
            :class="{ low: (authState.user.creditScore ?? 100) < 75 }"
          >
            信用 <strong>{{ authState.user.creditScore }}</strong>
          </router-link>

          <div class="user-meta">
            <span>{{ authState.user.realName }}</span>
            <span class="hide-sm role-chip">{{ roleLabel(authState.user.role) }}</span>
          </div>
          <button class="btn btn-sm btn-ghost" @click="onLogout">
            <LogOut :size="13" :stroke-width="1.8" aria-hidden="true" />
            <span>退出</span>
          </button>
        </div>
      </div>
    </header>

    <router-view />

    <!-- 站内实时消息通知抽屉 -->
    <div v-if="!route.meta.fullscreen && notifOpen" class="modal-mask" role="dialog" aria-modal="true" aria-label="站内实时消息中心" @click.self="notifOpen = false">
      <div class="modal-box" style="max-width: 520px;">
        <div class="modal-header">
          <h2 class="modal-title-reset">站内实时消息中心（未读 {{ unreadCount }}）</h2>
          <div style="display: flex; gap: 6px;">
            <button v-if="unreadCount > 0" class="btn btn-sm" @click="markAllRead">全部已读</button>
            <button class="btn btn-sm" @click="notifOpen = false">关闭</button>
          </div>
        </div>
        <div class="modal-body" style="max-height: 440px; overflow-y: auto;">
          <div v-if="notifications.length" style="display: flex; flex-direction: column; gap: 10px;">
            <div
              v-for="n in notifications"
              :key="n.id"
              class="notif-row"
              :class="{ unread: n.isRead === 0 }"
              @click="markOneRead(n)"
            >
              <div class="nr-top">
                <span class="status-tag" :class="catTagClass(n.category)">{{ catLabel(n.category) }}</span>
                <span class="helper-text">{{ n.createdAt }}</span>
              </div>
              <div class="nr-title">{{ n.title }}</div>
              <div class="nr-body">{{ n.content }}</div>
              <button v-if="n.category==='FEEDBACK'" type="button" class="btn btn-sm open-queue" @click.stop="openFeedbackNotice(n)">查看处理进度</button>
              <button v-if="n.category==='WAITLIST'" type="button" class="btn btn-sm open-queue" @click.stop="openQueue(n)">查看候补进度</button>
            </div>
          </div>
          <div v-else class="empty-state">暂无站内消息</div>
        </div>
      </div>
    </div>

    <!-- 馆内公告弹窗 -->
    <div v-if="!route.meta.fullscreen && noticeOpen" class="modal-mask" role="dialog" aria-modal="true" aria-label="自习室运行与规则公告" @click.self="noticeOpen = false">
      <div class="modal-box" style="max-width: 540px;">
        <div class="modal-header">
          <h2 class="modal-title-reset">自习室运行与规则公告</h2>
          <button class="btn btn-sm" @click="noticeOpen = false">关闭</button>
        </div>
        <div class="modal-body" style="max-height: 440px; overflow-y: auto;">
          <div v-if="notices.length" style="display: flex; flex-direction: column; gap: 14px;">
            <div v-for="n in notices" :key="n.id" style="padding-bottom: 12px; border-bottom: 1px solid var(--border);">
              <div style="font-weight: 600; font-size: 15px; margin-bottom: 4px;">
                <span v-if="n.pinned" style="color: var(--brand); margin-right: 6px;">[置顶]</span>{{ n.title }}
              </div>
              <div style="color: var(--text-secondary); font-size: 13.5px; line-height: 1.65;">{{ n.content }}</div>
              <div class="helper-text">{{ n.createdAt }}</div>
            </div>
          </div>
          <div v-else class="empty-state">暂无馆内公告</div>
        </div>
        <div class="modal-footer notice-footer">
          <div class="nf-left">
            <button type="button" class="btn btn-sm btn-ghost" @click="muteNoticeToday">今日不再弹出</button>
            <button type="button" class="btn btn-sm btn-ghost" @click="muteNoticeForever">后续不再弹出</button>
            <button v-if="noticeMuteLabel" type="button" class="btn btn-sm btn-ghost nf-restore" @click="clearNoticeMute">
              恢复自动弹出（当前：{{ noticeMuteLabel }}）
            </button>
          </div>
          <button type="button" class="btn btn-primary btn-sm" @click="noticeOpen = false">我知道了</button>
        </div>
      </div>
    </div>

    <div class="toast-stack" v-if="!route.meta.fullscreen && authState.toasts.length" aria-live="polite" aria-atomic="true">
      <div v-for="t in authState.toasts" :key="t.id" class="toast-item" :class="t.type">
        {{ t.message }}
      </div>
    </div>

    <div v-if="authState.confirmDialog.open" class="modal-mask" role="alertdialog" aria-modal="true" :aria-label="authState.confirmDialog.title" @click.self="settleConfirm(false)">
      <div class="modal-box">
        <div class="modal-header">
          <span>{{ authState.confirmDialog.title }}</span>
        </div>
        <div class="modal-body" style="color: var(--text-secondary); line-height: 1.7;">
          {{ authState.confirmDialog.message }}
        </div>
        <div class="modal-footer">
          <button class="btn" @click="settleConfirm(false)">取消</button>
          <button
            class="btn"
            :class="authState.confirmDialog.danger ? 'btn-danger' : 'btn-primary'"
            @click="settleConfirm(true)"
          >
            {{ authState.confirmDialog.confirmText }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  BookOpen, LayoutGrid, Sparkles, CalendarCheck,
  BarChart3, Monitor, Bell, Megaphone, LogOut, Sun, Sunset, Moon
} from 'lucide-vue-next'
import { api } from './api/http'
import { authState, isAdmin, isLoggedIn, logout, refreshProfile, settleConfirm, showToast } from './stores/auth'
import { connectSse, disconnectSse, initRealtime, liveClock, realtimeState } from './stores/realtime'
import { activePhase, activePhaseLabel, ambienceOptions, ambienceState, setAmbienceMode } from './stores/ambience'

const route = useRoute()
const router = useRouter()
const noticeOpen = ref(false)
const notifOpen = ref(false)
const ambienceMenuOpen = ref(false)
const ambienceRef = ref(null)
const notices = ref([])
const notifications = ref([])
const unreadCount = ref(0)
const noticeMuteState = ref(null)
const noticeAutoCheckedUserId = ref(null)

const showNav = computed(() => route.path !== '/login' && !route.meta?.fullscreen && isLoggedIn())
const adminFlag = computed(() => isAdmin())

function chooseAmbience(key) {
  setAmbienceMode(key)
  ambienceMenuOpen.value = false
}

function handleDocClick(ev) {
  if (ambienceMenuOpen.value && ambienceRef.value && !ambienceRef.value.contains(ev.target)) {
    ambienceMenuOpen.value = false
  }
}

function handleEscKey(ev) {
  if (ev.key !== 'Escape') return
  if (authState.confirmDialog.open) { settleConfirm(false); return }
  if (notifOpen.value) { notifOpen.value = false; return }
  if (noticeOpen.value) { noticeOpen.value = false; return }
  if (ambienceMenuOpen.value) { ambienceMenuOpen.value = false }
}

async function fetchNotifications() {
  if (!isLoggedIn()) return
  try {
    const res = await api.myNotifications(30)
    notifications.value = res.data?.items || []
    unreadCount.value = res.data?.unreadCount || 0
  } catch {
    // ignore
  }
}

function onSseNotification(ev) {
  const n = ev.detail || {}
  unreadCount.value = n.unreadCount ?? (unreadCount.value + 1)
  notifications.value = [n, ...notifications.value.filter((x) => x.id !== n.id)].slice(0, 40)
  showToast(`${n.title}：${n.content}`, n.category === 'INCIDENT' ? 'warn' : 'success')
  refreshProfile()
}

function catLabel(c) {
  return { WAITLIST: '候补补位', INCIDENT: '清台追责', APPEAL: '申诉审核', REMINDER: '时段提醒', TEAM: '连座组队', FEEDBACK: '反馈回复' }[c] || '系统消息'
}

function catTagClass(c) {
  if (c === 'WAITLIST' || c === 'TEAM' || c === 'FEEDBACK') return 'st-green'
  if (c === 'INCIDENT') return 'st-danger'
  if (c === 'APPEAL') return 'st-blue'
  return 'st-warn'
}

async function openNotifications() {
  notifOpen.value = true
  await fetchNotifications()
}

function openFeedbackNotice(n) {
  markOneRead(n)
  notifOpen.value=false
  router.push({path:'/my',query:{tab:'feedback',feedbackNo:n.relatedId || undefined}})
}
function openQueue(n) {
  markOneRead(n)
  notifOpen.value=false
  router.push({path:'/my',query:{tab:'waitlist',waitId:n.relatedId || undefined}})
}
async function markOneRead(n) {
  if (n.isRead === 1) return
  try {
    const res = await api.markNotificationRead(n.id)
    n.isRead = 1
    unreadCount.value = res.data ?? Math.max(0, unreadCount.value - 1)
  } catch {
    // ignore
  }
}

async function markAllRead() {
  try {
    await api.markAllNotificationsRead()
    notifications.value.forEach((n) => { n.isRead = 1 })
    unreadCount.value = 0
  } catch {
    // ignore
  }
}

function roleLabel(role) {
  if (role === 'SUPER_ADMIN') return '总管理员'
  if (role === 'ADMIN') return '楼层馆员'
  return '学生'
}

function todayYmd() {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function noticeMuteKey() {
  return `campus_notice_mute_${authState.user?.id || 'guest'}`
}

function readNoticeMute() {
  try {
    const raw = localStorage.getItem(noticeMuteKey())
    noticeMuteState.value = raw ? JSON.parse(raw) : null
  } catch {
    noticeMuteState.value = null
  }
  return noticeMuteState.value
}

const noticeMuteLabel = computed(() => {
  const p = noticeMuteState.value
  if (!p) return ''
  if (p.mode === 'forever') return '永久免弹'
  if (p.mode === 'today' && p.date === todayYmd()) return '今日免弹'
  return ''
})

function shouldAutoShowNotice() {
  const p = readNoticeMute()
  if (!p) return true
  if (p.mode === 'forever') return false
  if (p.mode === 'today' && p.date === todayYmd()) return false
  return true
}

function muteNoticeToday() {
  const data = { mode: 'today', date: todayYmd() }
  localStorage.setItem(noticeMuteKey(), JSON.stringify(data))
  noticeMuteState.value = data
  noticeOpen.value = false
  showToast('今日将不再自动弹出公告，可随时点击右上角「公告」查看')
}

function muteNoticeForever() {
  const data = { mode: 'forever' }
  localStorage.setItem(noticeMuteKey(), JSON.stringify(data))
  noticeMuteState.value = data
  noticeOpen.value = false
  showToast('后续将不再自动弹出公告，可在右上角「公告」内恢复')
}

function clearNoticeMute() {
  localStorage.removeItem(noticeMuteKey())
  noticeMuteState.value = null
  showToast('已恢复登录后自动弹出公告')
}

async function maybeAutoOpenNotices() {
  if (!isLoggedIn() || route.path === '/login' || route.meta?.fullscreen) return
  const uid = authState.user?.id
  if (!uid || noticeAutoCheckedUserId.value === uid) return
  noticeAutoCheckedUserId.value = uid
  if (!shouldAutoShowNotice()) return
  try {
    const res = await api.listNotices(8)
    notices.value = res.data || []
    if (notices.value.length && shouldAutoShowNotice()) {
      noticeOpen.value = true
    }
  } catch {
    // ignore
  }
}

async function openNotices() {
  readNoticeMute()
  noticeOpen.value = true
  try {
    const res = await api.listNotices(8)
    notices.value = res.data || []
  } catch {
    notices.value = []
  }
}

function onLogout() {
  noticeAutoCheckedUserId.value = null
  noticeOpen.value = false
  disconnectSse()
  logout()
  router.push('/login')
}

watch(
  () => authState.token,
  (tok) => {
    if (tok && authState.user) {
      refreshProfile()
      fetchNotifications()
      connectSse()
      maybeAutoOpenNotices()
    } else {
      noticeAutoCheckedUserId.value = null
      disconnectSse()
    }
  }
)

onMounted(() => {
  initRealtime()
  if (isLoggedIn()) {
    refreshProfile()
    fetchNotifications()
    connectSse()
    maybeAutoOpenNotices()
  }
  window.addEventListener('campus-sse-notification', onSseNotification)
  document.addEventListener('click', handleDocClick)
  document.addEventListener('keydown', handleEscKey)
})

onBeforeUnmount(() => {
  window.removeEventListener('campus-sse-notification', onSseNotification)
  document.removeEventListener('click', handleDocClick)
  document.removeEventListener('keydown', handleEscKey)
})
</script>

<style scoped>
.ambience-wrap { position: relative; }
.ambience-btn { gap: 5px; }
.role-chip {
  font-size: 11.5px;
  color: var(--text-muted);
  background: var(--bg-subtle);
  padding: 1px 6px;
  border-radius: 4px;
}
.modal-title-reset { margin: 0; font-size: 15px; font-weight: 600; }
.ambience-popover {
  position: absolute;
  right: 0;
  top: calc(100% + 6px);
  width: 190px;
  background: var(--bg-card);
  border: 1px solid var(--border-strong);
  border-radius: 8px;
  box-shadow: var(--shadow-md);
  padding: 5px;
  z-index: 60;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.ambience-opt {
  text-align: left;
  border: none;
  background: transparent;
  padding: 6px 9px;
  border-radius: 5px;
  cursor: pointer;
  color: var(--text-primary);
  display: flex;
  flex-direction: column;
}
.ambience-opt:hover { background: var(--bg-subtle); }
.ambience-opt.active { background: var(--brand-soft); color: var(--brand); }
.ambience-opt strong { font-size: 12.5px; }
.ambience-opt small { font-size: 11px; color: var(--text-muted); }

.live-pulse-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
  padding: 3px 8px;
  border-radius: 5px;
  background: var(--brand-soft);
  border: 1px solid var(--brand-border);
  white-space: nowrap;
}
.live-pulse-chip.offline { color: var(--danger); background: var(--danger-soft); border-color: rgba(181, 54, 54, 0.35); }
.pulse-dot { width: 7px; height: 7px; border-radius: 50%; background: var(--warn); }
.pulse-dot.sse { background: var(--brand); box-shadow: 0 0 0 3px var(--brand-soft); animation: ssePulse 2s infinite; }
.live-pulse-chip.offline .pulse-dot { background: var(--danger); animation: none; }

@keyframes ssePulse {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.45; }
}

.notif-btn { position: relative; }
.notif-badge {
  position: absolute;
  top: -5px;
  right: -5px;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 8px;
  background: var(--danger);
  color: #fff;
  font-size: 10.5px;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
.nav-dot-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 8px;
  background: var(--danger);
  color: #fff;
  font-size: 11px;
  font-weight: 700;
}
.notif-row {
  padding: 10px 12px;
  border: 1px solid var(--border);
  border-radius: 6px;
  background: var(--bg-subtle);
  cursor: pointer;
}
.notif-row.unread { border-left: 3px solid var(--brand); background: var(--brand-soft); }
.nr-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 4px; }
.nr-title { font-weight: 600; font-size: 13.5px; color: var(--text-primary); }
.nr-body { font-size: 12.5px; color: var(--text-secondary); margin-top: 2px; line-height: 1.5; }
.notice-footer { justify-content: space-between; flex-wrap: wrap; gap: 8px; }
.nf-left { display: flex; align-items: center; flex-wrap: wrap; gap: 4px; }
.nf-restore { color: var(--brand); }
@media (max-width: 1210px) {
  .admin-page .brand-mark .hide-sm, .admin-page .user-meta .role-chip { display: none; }
}
@media (max-width: 980px) {
  .admin-page .topbar { height: auto; }
  .admin-page .topbar-inner { min-height: 52px; flex-wrap: wrap; gap: 6px; padding-block: 6px; }
  .admin-page .nav-links { order: 3; width: 100%; overflow-x: auto; }
  .admin-page .user-bar { gap: 3px; }
}
@media (max-width: 460px) {
  .admin-page .user-meta { display: none; }
  .admin-page .nav-item { font-size: 12px; padding-inline: 6px; }
  .admin-page .nav-item svg { display: none; }
}
@media (max-width:1210px) {
  .app-shell:not(.admin-page) .brand-mark .hide-sm,
  .app-shell:not(.admin-page) .user-bar .hide-sm { display:none; }
}
@media (max-width:940px) {
  .app-shell:not(.admin-page) .topbar { height:auto; }
  .app-shell:not(.admin-page) .topbar-inner { display:flex; align-items:center; flex-wrap:wrap; gap:5px; padding:6px 10px; }
  .app-shell:not(.admin-page) .user-bar { min-width:0; gap:4px; margin-left:auto; }
  .app-shell:not(.admin-page) .user-meta { max-width:86px; overflow:hidden; }
  .app-shell:not(.admin-page) .user-meta > span:first-child { text-overflow:ellipsis; overflow:hidden; }
  .app-shell:not(.admin-page) .nav-links { order:3; width:100%; min-width:0; overflow-x:auto; }
  .app-shell:not(.admin-page) .nav-item { justify-content:center; flex:1 0 auto; font-size:12.5px; padding:7px 6px; }
  .app-shell:not(.admin-page) .ambience-popover { right:auto; left:0; }
  .app-shell:not(.admin-page) .user-bar .btn { padding-inline:8px; min-height:32px; }
}
@media (max-width:460px) {
  .app-shell:not(.admin-page) .user-meta { max-width:53px; }
  .app-shell:not(.admin-page) .nav-item { padding-inline:3px; }
}
@media (max-width:360px) {
  .app-shell:not(.admin-page) .user-meta { display:none; }
  .app-shell:not(.admin-page) .nav-item { font-size:12px; gap:3px; }
}
</style>
