<template>
  <div class="app-shell">
    <header v-if="showNav" class="topbar">
      <div class="topbar-inner">
        <router-link to="/" class="brand-mark">
          <span class="brand-icon">
            <BookOpen :size="17" :stroke-width="1.9" />
          </span>
          <span>自习空间调度与信用治理系统</span>
        </router-link>

        <nav class="nav-links">
          <router-link to="/" class="nav-item" exact-active-class="router-link-active">
            <LayoutGrid :size="15" :stroke-width="1.8" />
            <span>空间调度台</span>
          </router-link>
          <router-link to="/smart-book" class="nav-item">
            <CalendarRange :size="15" :stroke-width="1.8" />
            <span>智能排程与找座</span>
          </router-link>
          <router-link to="/my" class="nav-item">
            <CalendarCheck :size="15" :stroke-width="1.8" />
            <span>预约与信用</span>
          </router-link>
          <router-link to="/checkin" class="nav-item">
            <QrCode :size="15" :stroke-width="1.8" />
            <span>扫码入座</span>
          </router-link>
          <router-link v-if="adminFlag" to="/admin" class="nav-item">
            <BarChart3 :size="15" :stroke-width="1.8" />
            <span>治理与统计</span>
          </router-link>
        </nav>

        <div class="user-bar" v-if="authState.user">
          <button class="btn btn-sm" type="button" @click="openNotices" title="查看馆内公告">
            <Bell :size="14" :stroke-width="1.8" />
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
            <span class="hide-sm" style="color: var(--text-muted);">· {{ roleLabel(authState.user.role) }}</span>
          </div>
          <button class="btn btn-sm" @click="onLogout">
            <LogOut :size="13" :stroke-width="1.8" />
            <span>退出</span>
          </button>
        </div>
      </div>
    </header>

    <router-view />

    <!-- 馆内公告抽屉弹窗（从主工作台侧栏收纳至此，保持选座主界面清爽） -->
    <div v-if="noticeOpen" class="modal-mask" @click.self="noticeOpen = false">
      <div class="modal-box" style="max-width: 540px;">
        <div class="modal-header">
          <span>自习室运行与规则公告</span>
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
      </div>
    </div>

    <div class="toast-stack" v-if="authState.toasts.length">
      <div v-for="t in authState.toasts" :key="t.id" class="toast-item" :class="t.type">
        {{ t.message }}
      </div>
    </div>

    <div v-if="authState.confirmDialog.open" class="modal-mask" @click.self="settleConfirm(false)">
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
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  BookOpen, LayoutGrid, CalendarRange, CalendarCheck,
  QrCode, BarChart3, Bell, LogOut
} from 'lucide-vue-next'
import { api } from './api/http'
import { authState, isAdmin, isLoggedIn, logout, refreshProfile, settleConfirm } from './stores/auth'

const route = useRoute()
const router = useRouter()
const noticeOpen = ref(false)
const notices = ref([])

const showNav = computed(() => route.path !== '/login' && isLoggedIn())
const adminFlag = computed(() => isAdmin())

function roleLabel(role) {
  if (role === 'SUPER_ADMIN') return '总管理员'
  if (role === 'ADMIN') return '楼层馆员'
  return '学生'
}

async function openNotices() {
  noticeOpen.value = true
  try {
    const res = await api.listNotices(8)
    notices.value = res.data || []
  } catch {
    notices.value = []
  }
}

function onLogout() {
  logout()
  router.push('/login')
}

onMounted(() => {
  if (isLoggedIn()) {
    refreshProfile()
  }
})
</script>
