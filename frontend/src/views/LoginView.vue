<template>
  <div class="login-page">
    <div class="login-grid">
      <section class="status-panel card">
        <div class="status-top">
          <div class="brand-line">
            <span class="brand-icon"><BookOpen :size="18" :stroke-width="1.9" /></span>
            <div>
              <h1 class="sys-title">校园自习空间调度与信用治理系统</h1>
              <p class="sys-sub">主图书馆 1–4 层实时余座与准入规则</p>
            </div>
          </div>
        </div>

        <div v-if="loadingRooms" class="loading-inline">正在读取自习室实时余座...</div>
        <div v-else class="room-live-list">
          <div v-for="r in rooms" :key="r.id" class="room-live-row">
            <div>
              <div class="rl-name">{{ r.roomName }}</div>
              <div class="rl-meta">
                {{ r.floor }} 楼 · {{ roomTypeLabel(r.roomType) }} · {{ r.openTime }}–{{ r.closeTime }}
              </div>
            </div>
            <div class="rl-right">
              <div class="rl-free">
                余座 <strong>{{ r.availableCount }}</strong> / {{ r.capacity }}
              </div>
              <div class="rl-bar">
                <div class="rl-fill" :style="{ width: r.occupancyRate + '%' }"></div>
              </div>
            </div>
          </div>
        </div>

        <div class="rule-brief">
          <div class="rb-title">座位调度与信用治理细则</div>
          <ul>
            <li>预约开始后 {{ rules.checkin_timeout_minutes || 15 }} 分钟内须扫码签到，超时自动释放座位并扣减信用分。</li>
            <li>在座期间可登记暂离（上限 {{ rules.temp_leave_max_minutes || 30 }} 分钟），释放座位将自动顺延给满座候补队列。</li>
            <li>信用分低于 {{ rules.low_credit_threshold || 75 }} 分触发分级限权：仅支持提前 1 天预约且单次不超过 2 小时。</li>
          </ul>
        </div>
      </section>

      <section class="auth-panel card">
        <div class="tabs" style="margin-bottom: 20px;">
          <button class="tab-btn" :class="{ active: mode === 'login' }" @click="mode = 'login'">身份登录</button>
          <button class="tab-btn" :class="{ active: mode === 'register' }" @click="mode = 'register'">学生注册</button>
        </div>

        <form v-if="mode === 'login'" @submit.prevent="onLogin">
          <div class="form-group">
            <label class="form-label">学号 / 教工账号</label>
            <input v-model.trim="loginForm.studentNo" class="input" placeholder="例如 241411040113" required />
          </div>
          <div class="form-group">
            <label class="form-label">登录密码</label>
            <input v-model="loginForm.password" type="password" class="input" placeholder="请输入密码" required />
          </div>
          <div v-if="errorMsg" class="err-box">{{ errorMsg }}</div>
          <button type="submit" class="btn btn-primary" style="width: 100%; height: 40px; font-size: 14.5px;" :disabled="submitting">
            {{ submitting ? '正在验证...' : '进入空间调度台' }}
          </button>

          <div class="demo-accounts">
            <div class="demo-title">答辩验收快捷填入测试身份</div>
            <div class="demo-btns">
              <button type="button" class="btn btn-sm" @click="fillDemo('241411040113', '123456')">
                学生 · 代万民（信用 96）
              </button>
              <button type="button" class="btn btn-sm" @click="fillDemo('241411040119', '123456')">
                限权学生 · 周清晏（信用 68）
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
            <label class="form-label">真实姓名</label>
            <input v-model.trim="regForm.realName" class="input" placeholder="请输入姓名" required />
          </div>
          <div class="two-col">
            <div class="form-group">
              <label class="form-label">学院</label>
              <input v-model.trim="regForm.college" class="input" placeholder="如 计算机与人工智能学院" />
            </div>
            <div class="form-group">
              <label class="form-label">专业班级</label>
              <input v-model.trim="regForm.majorClass" class="input" placeholder="如 24智能本04" />
            </div>
          </div>
          <div class="form-group">
            <label class="form-label">登录密码（至少 6 位）</label>
            <input v-model="regForm.password" type="password" class="input" minlength="6" required />
          </div>
          <div v-if="errorMsg" class="err-box">{{ errorMsg }}</div>
          <button type="submit" class="btn btn-primary" style="width: 100%; height: 40px;" :disabled="submitting">
            {{ submitting ? '提交中...' : '注册并登录' }}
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
    errorMsg.value = '请填写完整的账号与密码'
    return
  }
  submitting.value = true
  try {
    const res = await api.login(loginForm)
    saveAuth(res.data.token, res.data.user)
    showToast(`已登录：${res.data.user.realName}`)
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
    showToast('注册完成，已进入系统')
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
    // 忽略初始化错误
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
  padding: 28px 18px;
  background: var(--bg-page);
}
.login-grid {
  width: 100%;
  max-width: 1060px;
  display: grid;
  grid-template-columns: 1.2fr 0.95fr;
  gap: 22px;
  align-items: stretch;
}
.status-panel, .auth-panel {
  padding: 26px 28px;
}
.status-top {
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
  font-size: 21px;
  font-weight: 700;
}
.sys-sub {
  margin: 3px 0 0;
  font-size: 13.5px;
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
  padding: 12px 14px;
  border: 1px solid var(--border);
  border-radius: 7px;
  background: #fafbf9;
}
.rl-name {
  font-weight: 600;
  font-size: 15px;
}
.rl-meta {
  font-size: 13px;
  color: var(--text-muted);
  margin-top: 2px;
}
.rl-right {
  text-align: right;
  min-width: 118px;
}
.rl-free {
  font-size: 13.5px;
  color: var(--brand);
}
.rl-free strong {
  font-size: 15.5px;
}
.rl-bar {
  margin-top: 6px;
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
  padding: 13px 15px;
  border-radius: 7px;
  background: var(--bg-subtle);
  font-size: 13px;
  color: var(--text-secondary);
}
.rb-title {
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 6px;
  font-size: 13.5px;
}
.rule-brief ul {
  margin: 0;
  padding-left: 18px;
}
.rule-brief li {
  margin-bottom: 5px;
}
.err-box {
  background: var(--danger-soft);
  color: var(--danger);
  border: 1px solid #ebbcbc;
  border-radius: 6px;
  padding: 9px 12px;
  font-size: 13.5px;
  margin-bottom: 12px;
}
.demo-accounts {
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px dashed var(--border-strong);
}
.demo-title {
  font-size: 13px;
  color: var(--text-muted);
  margin-bottom: 9px;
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
@media (max-width: 860px) {
  .login-grid {
    grid-template-columns: 1fr;
  }
}
</style>
