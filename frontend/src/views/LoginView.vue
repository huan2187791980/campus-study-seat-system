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

        <div v-if="loadingRooms" class="loading-inline">正在读取自习室实时余座…</div>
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
            <li>仅限预约开始前 {{ rules.checkin_advance_minutes || 10 }} 分钟至开始后 {{ rules.checkin_timeout_minutes || 10 }} 分钟内扫桌贴码签到，超时自动释放座位并扣减信用分。</li>
            <li>在座期间可登记暂离（上限 {{ rules.temp_leave_max_minutes || 30 }} 分钟），释放座位将自动顺延给满座候补队列。</li>
            <li>信用分低于 {{ rules.low_credit_threshold || 75 }} 分触发分级限权：仅支持提前 1 天预约且单次不超过 2 小时；提前 30 分钟以上签退额外奖励 +1 信用分。</li>
          </ul>
        </div>
      </section>

      <section class="auth-panel card">
        <div class="tabs" style="margin-bottom: 20px;">
          <button class="tab-btn" :class="{ active: mode === 'login' }" @click="switchMode('login')">身份登录</button>
          <button class="tab-btn" :class="{ active: mode === 'register' }" @click="switchMode('register')">学生注册</button>
          <button class="tab-btn" :class="{ active: mode === 'reset' }" @click="switchMode('reset')">找回密码</button>
        </div>

        <form v-if="mode === 'login'" @submit.prevent="onLogin">
          <div class="form-group">
            <label class="form-label" for="login-no">学号 / 教工账号</label>
            <input id="login-no" name="username" autocomplete="username" spellcheck="false" v-model.trim="loginForm.studentNo" class="input" placeholder="例如 241411040113…" required />
          </div>
          <div class="form-group">
            <div class="label-row">
              <label class="form-label" for="login-pwd" style="margin-bottom: 0;">登录密码</label>
              <button type="button" class="inline-link-btn" @click="openReset">忘记密码？</button>
            </div>
            <input id="login-pwd" name="password" autocomplete="current-password" v-model="loginForm.password" type="password" class="input" placeholder="请输入密码…" required />
          </div>
          <div v-if="errorMsg" class="err-box" role="alert">{{ errorMsg }}</div>
          <button type="submit" class="btn btn-primary" style="width: 100%; height: 40px; font-size: 14.5px;" :disabled="submitting">
            {{ submitting ? '正在验证…' : '进入空间调度台' }}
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

        <form v-else-if="mode === 'register'" @submit.prevent="onRegister">
          <div class="form-group">
            <label class="form-label" for="reg-no">学号</label>
            <input id="reg-no" name="studentNo" autocomplete="username" spellcheck="false" v-model.trim="regForm.studentNo" class="input" placeholder="请输入学号…" required />
          </div>
          <div class="form-group">
            <label class="form-label" for="reg-name">真实姓名</label>
            <input id="reg-name" name="name" autocomplete="name" v-model.trim="regForm.realName" class="input" placeholder="请输入姓名…" required />
          </div>
          <div class="two-col">
            <div class="form-group">
              <label class="form-label" for="reg-college">学院</label>
              <input id="reg-college" name="college" v-model.trim="regForm.college" class="input" placeholder="如 计算机与人工智能学院…" />
            </div>
            <div class="form-group">
              <label class="form-label" for="reg-class">专业班级</label>
              <input id="reg-class" name="majorClass" v-model.trim="regForm.majorClass" class="input" placeholder="如 24智能本04…" />
            </div>
          </div>
          <div class="form-group">
            <label class="form-label" for="reg-phone">预留手机号（用于找回密码核验）</label>
            <input id="reg-phone" name="phone" type="tel" autocomplete="tel" v-model.trim="regForm.phone" class="input" placeholder="选填，如 13800138000…" />
          </div>
          <div class="form-group">
            <label class="form-label" for="reg-pwd">登录密码（至少 6 位）</label>
            <input id="reg-pwd" name="new-password" autocomplete="new-password" v-model="regForm.password" type="password" class="input" minlength="6" required />
          </div>
          <div v-if="errorMsg" class="err-box" role="alert">{{ errorMsg }}</div>
          <button type="submit" class="btn btn-primary" style="width: 100%; height: 40px;" :disabled="submitting">
            {{ submitting ? '提交中…' : '注册并登录' }}
          </button>
        </form>

        <form v-else @submit.prevent="onResetPassword">
          <div class="helper-text" style="margin-bottom: 12px; font-size: 12.5px;">
            请填写学生账号绑定信息完成身份核验后重置密码（演示账号手机号尾号为学号末 4 位对应的预留号，如陈叙白 8003、代万民 8001）。
          </div>
          <div class="two-col">
            <div class="form-group">
              <label class="form-label" for="rst-no">学号</label>
              <input id="rst-no" name="studentNo" autocomplete="off" spellcheck="false" v-model.trim="resetForm.studentNo" class="input" placeholder="如 241411040108…" required />
            </div>
            <div class="form-group">
              <label class="form-label" for="rst-name">真实姓名</label>
              <input id="rst-name" name="realName" autocomplete="off" v-model.trim="resetForm.realName" class="input" placeholder="如 陈叙白…" required />
            </div>
          </div>
          <div class="form-group">
            <label class="form-label" for="rst-phone">预留手机号（完整号码或后 4 位）</label>
            <input id="rst-phone" name="phone" autocomplete="off" spellcheck="false" v-model.trim="resetForm.phone" class="input" placeholder="完整手机号或末 4 位，如 8003…" required />
          </div>
          <div class="two-col">
            <div class="form-group">
              <label class="form-label" for="rst-pwd">新密码（至少 6 位）</label>
              <input id="rst-pwd" name="newPassword" type="password" autocomplete="new-password" v-model="resetForm.newPassword" class="input" minlength="6" placeholder="至少 6 位…" required />
            </div>
            <div class="form-group">
              <label class="form-label" for="rst-pwd2">确认新密码</label>
              <input id="rst-pwd2" name="confirmPassword" type="password" autocomplete="new-password" v-model="resetForm.confirmPassword" class="input" minlength="6" placeholder="再次输入新密码…" required />
            </div>
          </div>
          <div v-if="errorMsg" class="err-box" role="alert">{{ errorMsg }}</div>
          <button type="submit" class="btn btn-primary" style="width: 100%; height: 40px;" :disabled="submitting">
            {{ submitting ? '正在核验重置…' : '核验信息并重置密码' }}
          </button>
          <button type="button" class="btn btn-ghost" style="width: 100%; margin-top: 8px;" @click="switchMode('login')">
            返回身份登录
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
const regForm = reactive({ studentNo: '', realName: '', college: '', majorClass: '', phone: '', password: '' })
const resetForm = reactive({ studentNo: '', realName: '', phone: '', newPassword: '', confirmPassword: '' })

function switchMode(next) {
  mode.value = next
  errorMsg.value = ''
}

function openReset() {
  resetForm.studentNo = loginForm.studentNo
  switchMode('reset')
}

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

async function onResetPassword() {
  errorMsg.value = ''
  if (resetForm.newPassword !== resetForm.confirmPassword) {
    errorMsg.value = '两次输入的新密码不一致'
    return
  }
  submitting.value = true
  try {
    const res = await api.resetPassword({
      studentNo: resetForm.studentNo,
      realName: resetForm.realName,
      phone: resetForm.phone,
      newPassword: resetForm.newPassword
    })
    showToast(res.msg || '密码已重置，请使用新密码登录')
    loginForm.studentNo = resetForm.studentNo
    loginForm.password = ''
    resetForm.newPassword = ''
    resetForm.confirmPassword = ''
    switchMode('login')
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
  background: var(--bg-page-gradient, var(--bg-page));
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
  padding: 32px 34px;
}
.status-top {
  padding-bottom: 18px;
  border-bottom: 1px solid var(--border);
  margin-bottom: 18px;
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
  background: var(--bg-subtle);
}
.rl-name {
  font-weight: 600;
  font-size: 15px;
  color: var(--text-primary);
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
  background: var(--bg-muted);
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
  border: 1px solid rgba(181, 54, 54, 0.4);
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
.label-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 5px;
}
.inline-link-btn {
  border: none;
  background: transparent;
  color: var(--brand);
  font-size: 12.5px;
  cursor: pointer;
  padding: 0;
}
.inline-link-btn:hover { text-decoration: underline; }
@media (max-width: 860px) {
  .login-grid {
    grid-template-columns: 1fr;
  }
}
</style>
