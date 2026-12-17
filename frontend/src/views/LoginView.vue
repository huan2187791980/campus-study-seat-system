<template>
  <div class="login-page">
    <div class="login-grid">
      <!-- 左侧：真实馆情看板（直达业务数据，非宣传页） -->
      <section class="status-panel card">
        <div class="status-top">
          <div class="brand-line">
            <span class="brand-icon"><BookOpen :size="18" :stroke-width="1.9" /></span>
            <div>
              <h1 class="sys-title">校园自习座位预约系统</h1>
              <p class="sys-sub">主图书馆 1–4 层实时空位与开放时段查询</p>
            </div>
          </div>
          <span class="badge badge-green">实时同步</span>
        </div>

        <div v-if="loadingRooms" class="loading-inline">正在读取当前自习室空位...</div>
        <div v-else class="room-live-list">
          <div v-for="r in rooms" :key="r.id" class="room-live-row">
            <div>
              <div class="rl-name">{{ r.roomName }}</div>
              <div class="rl-meta">
                {{ r.floor }}F · {{ roomTypeLabel(r.roomType) }} · 开放 {{ r.openTime }}–{{ r.closeTime }}
              </div>
            </div>
            <div class="rl-right">
              <div class="rl-free">
                <strong>{{ r.availableCount }}</strong> / {{ r.capacity }} 空位
              </div>
              <div class="rl-bar">
                <div class="rl-fill" :style="{ width: r.occupancyRate + '%' }"></div>
              </div>
            </div>
          </div>
        </div>

        <div class="rule-brief">
          <div class="rb-title">当前预约与签到规则</div>
          <ul>
            <li>预约开始后 {{ rules.checkin_timeout_minutes || 15 }} 分钟内须完成桌面扫码签到，逾期自动释放。</li>
            <li>使用期间可登记暂离，单次最长 {{ rules.temp_leave_max_minutes || 30 }} 分钟，超时将记违约并释放座位。</li>
            <li>信用分低于 {{ rules.low_credit_threshold || 75 }} 分时触发限权（仅可提前 1 天、单次最长 2 小时）。</li>
          </ul>
        </div>
      </section>

      <!-- 右侧：登录与注册表单 -->
      <section class="auth-panel card">
        <div class="tabs" style="margin-bottom: 18px;">
          <button class="tab-btn" :class="{ active: mode === 'login' }" @click="mode = 'login'">账号登录</button>
          <button class="tab-btn" :class="{ active: mode === 'register' }" @click="mode = 'register'">学生注册</button>
        </div>

        <form v-if="mode === 'login'" @submit.prevent="onLogin">
          <div class="form-group">
            <label class="form-label">学号 / 管理员账号</label>
            <input v-model.trim="loginForm.studentNo" class="input" placeholder="例如 241411040113" required />
          </div>
          <div class="form-group">
            <label class="form-label">密码</label>
            <input v-model="loginForm.password" type="password" class="input" placeholder="请输入密码" required />
          </div>
          <div v-if="errorMsg" class="err-box">{{ errorMsg }}</div>
          <button type="submit" class="btn btn-primary" style="width: 100%; height: 38px;" :disabled="submitting">
            {{ submitting ? '登录中...' : '登录进入选座工作台' }}
          </button>

          <div class="demo-accounts">
            <div class="demo-title">答辩 / 体验快速填入演示账号</div>
            <div class="demo-btns">
              <button type="button" class="btn btn-sm" @click="fillDemo('241411040113', '123456')">
                学生 · 代万民（信用96）
              </button>
              <button type="button" class="btn btn-sm" @click="fillDemo('241411040119', '123456')">
                受限学生 · 周清晏（信用68）
              </button>
              <button type="button" class="btn btn-sm" @click="fillDemo('admin01', 'admin123')">
                楼层馆员 · 张馆员
              </button>
              <button type="button" class="btn btn-sm" @click="fillDemo('superadmin', 'admin123')">
                系统总管 · 李主任
              </button>
            </div>
          </div>
        </form>

        <form v-else @submit.prevent="onRegister">
          <div class="form-group">
            <label class="form-label">学号</label>
            <input v-model.trim="regForm.studentNo" class="input" placeholder="请输入学号" required />
          </div>
          <div class="form-group">
            <label class="form-label">姓名</label>
            <input v-model.trim="regForm.realName" class="input" placeholder="请输入真实姓名" required />
          </div>
          <div class="two-col">
            <div class="form-group">
              <label class="form-label">学院</label>
              <input v-model.trim="regForm.college" class="input" placeholder="如 计算机与人工智能学院" />
            </div>
            <div class="form-group">
              <label class="form-label">班级</label>
              <input v-model.trim="regForm.majorClass" class="input" placeholder="如 24智能本04" />
            </div>
          </div>
          <div class="form-group">
            <label class="form-label">设置密码（至少 6 位）</label>
            <input v-model="regForm.password" type="password" class="input" minlength="6" required />
          </div>
          <div v-if="errorMsg" class="err-box">{{ errorMsg }}</div>
          <button type="submit" class="btn btn-primary" style="width: 100%; height: 38px;" :disabled="submitting">
            {{ submitting ? '提交中...' : '完成注册并登录' }}
          </button>
        </form>
      </section>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { BookOpen } from 'lucide-vue-next'
import { api } from '../api/http'
import { saveAuth, showToast } from '../stores/auth'

const route = useRoute()
const router = useRouter()

const mode = ref('login')
const submitting = ref(false)
const errorMsg = ref('')
const loadingRooms = ref(true)
const rooms = ref([])
const rules = ref({})

const loginForm = reactive({ studentNo: '241411040113', password: '' })
const regForm = reactive({ studentNo: '', realName: '', college: '', majorClass: '', password: '' })

function roomTypeLabel(t) {
  const m = { QUIET: '静音考研区', GENERAL: '综合阅览区', DISCUSSION: '协作研讨区', POWER: '电子电源区' }
  return m[t] || t
}

function fillDemo(sno, pwd) {
  loginForm.studentNo = sno
  loginForm.password = pwd
  errorMsg.value = ''
}

async function onLogin() {
  errorMsg.value = ''
  if (!loginForm.studentNo || !loginForm.password) {
    errorMsg.value = '请完整填写账号与密码'
    return
  }
  submitting.value = true
  try {
    const res = await api.login(loginForm)
    saveAuth(res.data.token, res.data.user)
    showToast(`欢迎回来，${res.data.user.realName}`)
    const redirect = route.query.redirect ? String(route.query.redirect) : '/'
    router.replace(redirect)
  } catch (e) {
    errorMsg.value = e.message
  } finally {
    submitting.value = false
  }
}

async function onRegister() {
  errorMsg.value = ''
  submitting.value = true
  try {
    const res = await api.register(regForm)
    saveAuth(res.data.token, res.data.user)
    showToast('注册成功，已自动登录')
    router.replace('/')
  } catch (e) {
    errorMsg.value = e.message
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  try {
    const [r1, r2] = await Promise.all([api.listRooms(), api.publicRules()])
    rooms.value = r1.data || []
    rules.value = r2.data || {}
  } catch {
    // 忽略未登录初始化异常
  } finally {
    loadingRooms.value = false
  }
})
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px 16px;
  background: var(--bg-page);
}
.login-grid {
  width: 100%;
  max-width: 1020px;
  display: grid;
  grid-template-columns: 1.2fr 0.95fr;
  gap: 20px;
  align-items: stretch;
}
.status-panel, .auth-panel {
  padding: 24px;
}
.status-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--border);
  margin-bottom: 16px;
}
.brand-line {
  display: flex;
  gap: 12px;
  align-items: center;
}
.sys-title {
  margin: 0;
  font-size: 19px;
  font-weight: 700;
}
.sys-sub {
  margin: 2px 0 0;
  font-size: 13px;
  color: var(--text-muted);
}
.room-live-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.room-live-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 11px 13px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: #fafbf9;
}
.rl-name {
  font-weight: 600;
  font-size: 14px;
}
.rl-meta {
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 2px;
}
.rl-right {
  text-align: right;
  min-width: 110px;
}
.rl-free {
  font-size: 13px;
  color: var(--brand);
}
.rl-bar {
  margin-top: 5px;
  height: 5px;
  background: #e1e7e2;
  border-radius: 3px;
  overflow: hidden;
}
.rl-fill {
  height: 100%;
  background: var(--brand);
}
.rule-brief {
  margin-top: 18px;
  padding: 12px 14px;
  border-radius: 8px;
  background: var(--bg-subtle);
  font-size: 12.5px;
  color: var(--text-secondary);
}
.rb-title {
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 6px;
}
.rule-brief ul {
  margin: 0;
  padding-left: 18px;
}
.rule-brief li {
  margin-bottom: 4px;
}
.err-box {
  background: var(--danger-soft);
  color: var(--danger);
  border: 1px solid #ebbcbc;
  border-radius: 6px;
  padding: 8px 10px;
  font-size: 13px;
  margin-bottom: 12px;
}
.demo-accounts {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px dashed var(--border-strong);
}
.demo-title {
  font-size: 12px;
  color: var(--text-muted);
  margin-bottom: 8px;
}
.demo-btns {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}
.two-col {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}
@media (max-width: 820px) {
  .login-grid {
    grid-template-columns: 1fr;
  }
}
</style>
