<template>
  <div class="app-shell">
    <header v-if="showNav" class="topbar">
      <div class="topbar-inner">
        <router-link to="/" class="brand-mark">
          <span class="brand-icon">
            <BookOpen :size="17" :stroke-width="1.9" />
          </span>
          <span>校园自习座位预约系统</span>
        </router-link>

        <nav class="nav-links">
          <router-link to="/" class="nav-item" exact-active-class="router-link-active">
            <LayoutGrid :size="15" :stroke-width="1.8" />
            <span>选座工作台</span>
          </router-link>
          <router-link to="/smart-book" class="nav-item">
            <MessageSquareText :size="15" :stroke-width="1.8" />
            <span>自然语言找座</span>
          </router-link>
          <router-link to="/my" class="nav-item">
            <CalendarCheck :size="15" :stroke-width="1.8" />
            <span>我的预约与信用</span>
          </router-link>
          <router-link to="/checkin" class="nav-item">
            <QrCode :size="15" :stroke-width="1.8" />
            <span>扫码签到</span>
          </router-link>
          <router-link v-if="adminFlag" to="/admin" class="nav-item">
            <BarChart3 :size="15" :stroke-width="1.8" />
            <span>管理与数据</span>
          </router-link>
        </nav>

        <div class="user-bar" v-if="authState.user">
          <router-link
            v-if="authState.user.role === 'STUDENT'"
            to="/my"
            class="credit-pill"
            :class="{ low: (authState.user.creditScore ?? 100) < 75 }"
            title="点击查看信用分与规则说明"
          >
            <ShieldCheck :size="13" :stroke-width="2" />
            <span>信用 {{ authState.user.creditScore }}</span>
          </router-link>
          <div class="user-meta">
            <span>{{ authState.user.realName }}</span>
            <span class="role-tag hide-sm">{{ roleLabel(authState.user.role) }}</span>
          </div>
          <button class="btn btn-sm" @click="onLogout">
            <LogOut :size="13" :stroke-width="1.8" />
            <span>退出</span>
          </button>
        </div>
      </div>
    </header>

    <router-view />

    <!-- 全局轻量提示 -->
    <div class="toast-stack" v-if="authState.toasts.length">
      <div
        v-for="t in authState.toasts"
        :key="t.id"
        class="toast-item"
        :class="t.type"
      >
        {{ t.message }}
      </div>
    </div>

    <!-- 全局二次确认弹窗 -->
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
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  BookOpen, LayoutGrid, MessageSquareText, CalendarCheck,
  QrCode, BarChart3, ShieldCheck, LogOut
} from 'lucide-vue-next'
import { authState, isAdmin, isLoggedIn, logout, refreshProfile, settleConfirm } from './stores/auth'

const route = useRoute()
const router = useRouter()

const showNav = computed(() => route.path !== '/login' && isLoggedIn())
const adminFlag = computed(() => isAdmin())

function roleLabel(role) {
  if (role === 'SUPER_ADMIN') return '总管理员'
  if (role === 'ADMIN') return '馆员'
  return '学生'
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
