<template>
  <main class="mobile-stage">
    <!-- 仅在宽屏电脑端展示的使用场景提示，避免页面显得空旷突兀；真机 390px 视口下自动隐藏 -->
    <div class="desktop-guide">
      <strong>移动端现场扫码入座视图（390px 标准手机视口）</strong>
      <span>实际使用时，学生用手机系统相机扫描书桌右上角张贴的二维码，将直接唤起此移动页面完成入座签到或暂离返座。</span>
    </div>

    <!-- 390px 手机交互容器 -->
    <section class="phone-viewport">
      <div class="phone-header">
        <div class="ph-top">
          <QrCode :size="18" :stroke-width="1.9" />
          <span>主图书馆 · 桌面扫码核验</span>
        </div>
        <div class="ph-user" v-if="authState.user">
          {{ authState.user.realName }}（{{ authState.user.maskedStudentNo || authState.user.studentNo }}） · 信用 {{ authState.user.creditScore }}
        </div>
      </div>

      <!-- 签到流程三步引导 -->
      <div class="step-strip">
        <div class="step-item done">1. 预约锁座</div>
        <div class="step-arrow">→</div>
        <div class="step-item active">2. 扫桌贴码</div>
        <div class="step-arrow">→</div>
        <div class="step-item" :class="{ done: Boolean(checkedResult) }">3. 落座自习</div>
      </div>

      <div class="phone-body">
        <!-- 当前待签到或暂离预约卡片 -->
        <div class="my-pending-box" v-if="pendingSeats.length">
          <div class="mp-label">当前待核验预约（点击自动带入桌贴码）</div>
          <button
            v-for="r in pendingSeats"
            :key="r.id"
            type="button"
            class="mp-card"
            :class="{ active: qrToken === r.qrToken }"
            @click="qrToken = r.qrToken"
          >
            <div class="mp-row">
              <strong>{{ r.roomName }} · {{ r.seatNo }} 座</strong>
              <span class="status-tag" :class="r.status === 'TEMP_LEAVE' ? 'st-warn' : 'st-pending'">
                {{ r.status === 'TEMP_LEAVE' ? '暂离待返座' : '待签到' }}
              </span>
            </div>
            <div class="mp-time">
              时段：{{ r.reserveDate }} {{ String(r.startTime).slice(0,5) }}–{{ String(r.endTime).slice(0,5) }} · 桌贴 <code>{{ r.qrToken }}</code>
            </div>
          </button>
        </div>
        <div v-else class="no-pending-tip">
          当前账号暂无“待签到”或“暂离中”的预约单。你可先在空间调度台锁定座位，或手动输入桌贴凭证核验。
        </div>

        <form class="verify-form" @submit.prevent="submitQr">
          <label class="form-label">书桌二维码识别凭证</label>
          <input
            v-model.trim="qrToken"
            class="input qr-input"
            placeholder="扫码自动带入，如 QR-301-A01"
            required
          />
          <div class="helper-text" style="margin-bottom: 14px;">
            用手机相机扫描座位右上角标签可免输直达（URL 参数 <code>?code=QR-301-A01</code>）。
          </div>
          <button type="submit" class="btn btn-primary verify-btn" :disabled="submitting">
            <CheckCircle2 :size="17" />
            <span>{{ submitting ? '正在核验桌贴...' : '确认到座签到 / 暂离返座' }}</span>
          </button>
        </form>

        <div v-if="checkedResult" class="verified-card">
          <div class="vc-title">入座核验通过 · {{ checkedResult.roomName }} {{ checkedResult.seatNo }}</div>
          <div class="vc-line">状态已更新为：使用中</div>
          <div class="vc-line">有效时段：{{ checkedResult.reserveDate }} {{ String(checkedResult.startTime).slice(0,5) }}–{{ String(checkedResult.endTime).slice(0,5) }}</div>
        </div>
      </div>

      <div class="phone-footer">
        <span>离座就餐请先登记暂离（保留 30 分钟）</span>
      </div>
    </section>
  </main>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { QrCode, CheckCircle2 } from 'lucide-vue-next'
import { api } from '../api/http'
import { authState, showToast } from '../stores/auth'

const route = useRoute()
const qrToken = ref(route.query.code ? String(route.query.code) : '')
const submitting = ref(false)
const checkedResult = ref(null)
const pendingSeats = ref([])

async function loadPending() {
  try {
    const res = await api.myReservations()
    pendingSeats.value = (res.data || []).filter((r) => r.status === 'PENDING_CHECKIN' || r.status === 'TEMP_LEAVE')
    if (!qrToken.value && pendingSeats.value.length) {
      qrToken.value = pendingSeats.value[0].qrToken
    }
  } catch {
    pendingSeats.value = []
  }
}

async function submitQr() {
  if (!qrToken.value) return
  submitting.value = true
  checkedResult.value = null
  try {
    const res = await api.checkInByQr(qrToken.value)
    checkedResult.value = res.data
    showToast('桌面核验通过，祝自习顺利')
    await loadPending()
  } catch (e) {
    showToast(e.message, 'error')
  } finally {
    submitting.value = false
  }
}

onMounted(loadPending)
</script>

<style scoped>
.mobile-stage {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 22px 16px 36px;
}
.desktop-guide {
  width: 100%;
  max-width: 680px;
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 12px 16px;
  margin-bottom: 18px;
  display: flex;
  flex-direction: column;
  gap: 3px;
  font-size: 13.5px;
  color: var(--text-secondary);
}
.desktop-guide strong {
  color: var(--text-primary);
  font-size: 14.5px;
}
.phone-viewport {
  width: 390px;
  max-width: 100%;
  background: #ffffff;
  border: 1px solid var(--border-strong);
  border-radius: 18px;
  box-shadow: var(--shadow-md);
  overflow: hidden;
  display: flex;
  flex-direction: column;
}
.phone-header {
  background: var(--brand);
  color: #fff;
  padding: 18px 18px 15px;
}
.ph-top {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 17px;
  font-weight: 700;
}
.ph-user {
  margin-top: 6px;
  font-size: 13px;
  opacity: 0.9;
}
.step-strip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 11px 18px;
  background: var(--brand-soft);
  border-bottom: 1px solid var(--brand-border);
  font-size: 13px;
  color: var(--text-secondary);
}
.step-item.active, .step-item.done {
  color: var(--brand);
  font-weight: 600;
}
.step-arrow {
  color: var(--text-muted);
}
.phone-body {
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.mp-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 8px;
}
.my-pending-box {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.mp-card {
  width: 100%;
  text-align: left;
  padding: 12px 13px;
  border: 1px solid var(--border-strong);
  border-radius: 8px;
  background: #fafbf9;
  cursor: pointer;
}
.mp-card.active {
  border-color: var(--brand);
  background: var(--brand-soft);
}
.mp-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 14.5px;
}
.mp-time {
  margin-top: 6px;
  font-size: 12.5px;
  color: var(--text-secondary);
}
.no-pending-tip {
  padding: 12px 13px;
  border-radius: 8px;
  background: var(--bg-subtle);
  font-size: 13.5px;
  color: var(--text-secondary);
}
.qr-input {
  height: 44px;
  font-size: 15.5px;
  font-weight: 600;
  letter-spacing: 0.5px;
}
.verify-btn {
  width: 100%;
  height: 44px;
  font-size: 15px;
}
.verified-card {
  padding: 13px 14px;
  border-radius: 8px;
  background: var(--brand-soft);
  border: 1px solid var(--brand-border);
  color: var(--brand);
}
.vc-title {
  font-weight: 700;
  font-size: 14.5px;
  margin-bottom: 4px;
}
.vc-line {
  font-size: 13px;
}
.phone-footer {
  padding: 12px 18px;
  background: #fafbf9;
  border-top: 1px solid var(--border);
  text-align: center;
  font-size: 12.5px;
  color: var(--text-muted);
}

@media (max-width: 480px) {
  .mobile-stage {
    padding: 0;
  }
  .desktop-guide {
    display: none;
  }
  .phone-viewport {
    width: 100%;
    min-height: calc(100vh - 60px);
    border: none;
    border-radius: 0;
    box-shadow: none;
  }
  .phone-body {
    flex: 1;
  }
}
</style>
