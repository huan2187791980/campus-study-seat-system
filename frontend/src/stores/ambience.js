import { computed, reactive, watch } from 'vue'
import { liveHour } from './realtime'

const AMBIENCE_KEY = 'campus_seat_ambience'
const VALID_MODES = ['auto', 'morning', 'afternoon', 'dusk', 'night']

function loadSavedMode() {
  const saved = localStorage.getItem(AMBIENCE_KEY)
  return VALID_MODES.includes(saved) ? saved : 'auto'
}

export const ambienceOptions = [
  { key: 'auto', label: '自动昼夜', desc: '随馆内时刻光影联动' },
  { key: 'morning', label: '晨光', desc: '06:00–11:00 柔和晨曦' },
  { key: 'afternoon', label: '午后', desc: '11:00–17:00 明亮日照' },
  { key: 'dusk', label: '黄昏', desc: '17:00–19:00 暖金余晖' },
  { key: 'night', label: '深夜', desc: '19:00–06:00 静谧台灯' }
]

export const ambienceState = reactive({
  mode: loadSavedMode()
})

export const activePhase = computed(() => {
  if (ambienceState.mode !== 'auto') return ambienceState.mode
  const h = liveHour.value
  if (h >= 6 && h < 11) return 'morning'
  if (h >= 11 && h < 17) return 'afternoon'
  if (h >= 17 && h < 19) return 'dusk'
  return 'night'
})

export const activePhaseLabel = computed(() => {
  const map = { morning: '晨光', afternoon: '午后', dusk: '黄昏', night: '深夜' }
  const phaseText = map[activePhase.value] || '午后'
  return ambienceState.mode === 'auto' ? `自动 · ${phaseText}` : phaseText
})

export function setAmbienceMode(mode) {
  ambienceState.mode = VALID_MODES.includes(mode) ? mode : 'auto'
  localStorage.setItem(AMBIENCE_KEY, ambienceState.mode)
}

watch(
  activePhase,
  (phase) => {
    document.documentElement.setAttribute('data-ambience', phase)
  },
  { immediate: true }
)
