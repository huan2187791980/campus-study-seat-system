import { reactive } from 'vue'
import { api, getToken, setToken } from '../api/http'

const USER_KEY = 'campus_seat_user'

function loadCachedUser() {
  try {
    const raw = localStorage.getItem(USER_KEY)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

export const authState = reactive({
  token: getToken(),
  user: loadCachedUser(),
  toasts: [],
  confirmDialog: {
    open: false,
    title: '',
    message: '',
    confirmText: '确认',
    danger: false,
    resolve: null
  }
})

export function isLoggedIn() {
  return Boolean(authState.token && authState.user)
}

export function isAdmin() {
  return authState.user && (authState.user.role === 'ADMIN' || authState.user.role === 'SUPER_ADMIN')
}

export function isSuperAdmin() {
  return authState.user && authState.user.role === 'SUPER_ADMIN'
}

export function saveAuth(token, user) {
  setToken(token)
  authState.token = token || ''
  authState.user = user
  localStorage.setItem(USER_KEY, JSON.stringify(user))
}

export async function refreshProfile() {
  if (!authState.token && !getToken()) return null
  try {
    const res = await api.me()
    authState.user = res.data
    localStorage.setItem(USER_KEY, JSON.stringify(res.data))
    return res.data
  } catch {
    return null
  }
}

export function logout() {
  setToken('')
  authState.token = ''
  authState.user = null
  localStorage.removeItem(USER_KEY)
}

let toastId = 1
export function showToast(message, type = 'success') {
  const id = toastId++
  authState.toasts.push({ id, message, type })
  setTimeout(() => {
    const idx = authState.toasts.findIndex((t) => t.id === id)
    if (idx >= 0) authState.toasts.splice(idx, 1)
  }, 3600)
}

export function askConfirm({ title = '请确认操作', message, confirmText = '确认', danger = false }) {
  return new Promise((resolve) => {
    authState.confirmDialog.open = true
    authState.confirmDialog.title = title
    authState.confirmDialog.message = message
    authState.confirmDialog.confirmText = confirmText
    authState.confirmDialog.danger = danger
    authState.confirmDialog.resolve = resolve
  })
}

export function settleConfirm(result) {
  const fn = authState.confirmDialog.resolve
  authState.confirmDialog.open = false
  authState.confirmDialog.resolve = null
  if (fn) fn(result)
}
