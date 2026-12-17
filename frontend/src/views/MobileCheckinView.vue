<template>
  <main class="page-container">
    <div class="checkin-shell card">
      <div class="card-header">
        <h2 class="card-title">
          <QrCode :size="17" :stroke-width="1.8" />
          <span>座位桌面二维码签到 / 暂离返座</span>
        </h2>
        <span class="badge badge-green">移动端适配</span>
      </div>
      <div class="card-body">
        <p class="helper-text" style="margin-top: 0; margin-bottom: 14px;">
          扫描自习室桌面二维码后将自动填入座位凭证码，也可直接输入桌面编号（如 <code>QR-301-A01</code>）完成签到或暂离返座。
        </p>

        <form @submit.prevent="submitQr">
          <div class="form-group">
            <label class="form-label">座位二维码凭证</label>
            <input
              v-model.trim="qrToken"
              class="input"
              placeholder="例如 QR-301-A01"
              style="font-size: 15px; padding: 10px 12px;"
              required
            />
          </div>
          <button type="submit" class="btn btn-primary" style="width: 100%; height: 42px;" :disabled="submitting">
            <CheckCircle2 :size="16" />
            <span>{{ submitting ? '正在核验座位凭证...' : '确认扫码签到 / 返座' }}</span>
          </button>
        </form>

        <div v-if="checkedResult" class="success-box">
          <strong>核验通过 · {{ checkedResult.roomName }} {{ checkedResult.seatNo }}</strong>
          <div>当前状态：{{ checkedResult.status === 'IN_USE' ? '使用中' : checkedResult.status }}</div>
          <div>预约时段：{{ checkedResult.reserveDate }} {{ String(checkedResult.startTime).slice(0,5) }}–{{ String(checkedResult.endTime).slice(0,5) }}</div>
        </div>

        <div class="pending-list" v-if="pendingSeats.length">
          <div class="pl-title">我当前待签到 / 暂离中的座位（点击快捷填入凭证）</div>
          <button
            v-for="r in pendingSeats"
            :key="r.id"
            type="button"
            class="pl-item"
            @click="qrToken = r.qrToken"
          >
            <div>
              <strong>{{ r.roomName }} · {{ r.seatNo }}</strong>
              <div class="helper-text">{{ r.reserveDate }} {{ String(r.startTime).slice(0,5) }}–{{ String(r.endTime).slice(0,5) }}</div>
            </div>
            <span class="badge badge-pending">{{ r.qrToken }}</span>
          </button>
        </div>
      </div>
    </div>
  </main>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { QrCode, CheckCircle2 } from 'lucide-vue-next'
import { api } from '../api/http'
import { showToast } from '../stores/auth'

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
    showToast('签到/返座成功')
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
.checkin-shell {
  max-width: 520px;
  margin: 12px auto;
}
.success-box {
  margin-top: 14px;
  padding: 12px 14px;
  border-radius: 8px;
  background: var(--brand-soft);
  border: 1px solid var(--brand-border);
  color: var(--brand);
  font-size: 13.5px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.pending-list {
  margin-top: 20px;
  padding-top: 14px;
  border-top: 1px solid var(--border);
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.pl-title {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-secondary);
}
.pl-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 12px;
  border-radius: 7px;
  border: 1px solid var(--border);
  background: #fafbf9;
  text-align: left;
  cursor: pointer;
}
.pl-item:hover {
  border-color: var(--brand);
}
</style>
