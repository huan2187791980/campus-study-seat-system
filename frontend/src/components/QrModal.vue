<template>
  <div v-if="open" class="modal-mask" @click.self="$emit('close')">
    <div class="modal-box" style="max-width: 390px;">
      <div class="modal-header">
        <span>座位桌面签到码 · {{ seatLabel }}</span>
        <button class="btn btn-sm" @click="$emit('close')">关闭</button>
      </div>
      <div class="modal-body" style="text-align: center;">
        <div class="qr-frame">
          <img v-if="qrDataUrl" :src="qrDataUrl" alt="座位签到二维码" class="qr-img" />
          <div v-else class="loading-inline">正在生成二维码...</div>
        </div>
        <div class="qr-token-line">凭证编号：<code>{{ qrToken }}</code></div>
        <p class="helper-text" style="margin-top: 8px;">
          手机扫码或直接打开移动端签到页即可完成签到或暂离返座。
        </p>
        <div style="display: flex; gap: 8px; justify-content: center; margin-top: 14px;">
          <button class="btn btn-primary btn-sm" @click="goMobileCheckin">
            前往扫码签到页
          </button>
          <button class="btn btn-sm" @click="copyToken">
            复制凭证码
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import QRCode from 'qrcode'
import { showToast } from '../stores/auth'

const props = defineProps({
  open: Boolean,
  qrToken: String,
  seatLabel: String
})
const emit = defineEmits(['close'])
const router = useRouter()
const qrDataUrl = ref('')

watch(
  () => [props.open, props.qrToken],
  async ([isOpen, token]) => {
    if (!isOpen || !token) return
    try {
      const targetUrl = `${window.location.origin}/checkin?code=${encodeURIComponent(token)}`
      qrDataUrl.value = await QRCode.toDataURL(targetUrl, {
        width: 220,
        margin: 2,
        color: { dark: '#1c2622', light: '#ffffff' }
      })
    } catch {
      qrDataUrl.value = ''
    }
  },
  { immediate: true }
)

function goMobileCheckin() {
  emit('close')
  router.push({ path: '/checkin', query: { code: props.qrToken } })
}

async function copyToken() {
  try {
    await navigator.clipboard.writeText(props.qrToken || '')
    showToast('座位凭证码已复制')
  } catch {
    showToast('凭证码：' + props.qrToken)
  }
}
</script>

<style scoped>
.qr-frame {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 12px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: #fff;
}
.qr-img {
  width: 200px;
  height: 200px;
  display: block;
}
.qr-token-line {
  margin-top: 12px;
  font-size: 13px;
  color: var(--text-secondary);
}
.qr-token-line code {
  background: var(--bg-subtle);
  padding: 2px 7px;
  border-radius: 4px;
  color: var(--brand);
  font-weight: 600;
}
</style>
