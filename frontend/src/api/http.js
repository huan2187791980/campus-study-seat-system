const TOKEN_KEY = 'campus_seat_token'

export function getToken() {
  return localStorage.getItem(TOKEN_KEY) || ''
}

export function setToken(token) {
  if (token) localStorage.setItem(TOKEN_KEY, token)
  else localStorage.removeItem(TOKEN_KEY)
}

export function getStreamEventsUrl() {
  const token = getToken()
  return token ? `/api/stream/events?token=${encodeURIComponent(token)}` : '/api/stream/events'
}

async function request(path, options = {}) {
  const headers = { 'Content-Type': 'application/json', ...(options.headers || {}) }
  const token = getToken()
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  const resp = await fetch(`/api${path}`, {
    ...options,
    headers
  })
  let payload
  try {
    payload = await resp.json()
  } catch (e) {
    throw new Error(`服务响应格式异常 (HTTP ${resp.status})`)
  }
  if (payload.code === 401) {
    setToken('')
    if (window.location.pathname !== '/login') {
      window.location.href = `/login?redirect=${encodeURIComponent(window.location.pathname + window.location.search)}`
    }
    throw new Error(payload.msg || '请先登录')
  }
  if (payload.code !== 200) {
    const error = new Error(payload.msg || '请求处理失败')
    error.code = payload.code
    throw error
  }
  return payload
}

function buildQuery(params = {}) {
  const qs = new URLSearchParams()
  Object.entries(params).forEach(([k, v]) => {
    if (v !== undefined && v !== null && v !== '') {
      qs.set(k, String(v))
    }
  })
  const s = qs.toString()
  return s ? `?${s}` : ''
}

export const api = {
  login: (body) => request('/auth/login', { method: 'POST', body: JSON.stringify(body) }),
  register: (body) => request('/auth/register', { method: 'POST', body: JSON.stringify(body) }),
  resetPassword: (body) => request('/auth/reset-password', { method: 'POST', body: JSON.stringify(body) }),
  me: () => request('/auth/me'),
  updatePreferences: (preferTags) => request('/auth/preferences', { method: 'PUT', body: JSON.stringify({ preferTags }) }),
  publicRules: () => request('/auth/rules'),

  listRooms: (params) => request(`/rooms${buildQuery(params)}`),
  getSeatMap: (roomId, params) => request(`/rooms/${roomId}/seats${buildQuery(params)}`),
  getSeatDetail: (seatId, params) => request(`/rooms/seats/${seatId}${buildQuery(params)}`),
  saveRoom: (room) => request('/rooms', { method: 'POST', body: JSON.stringify(room) }),
  updateSeatStatus: (seatId, status) => request(`/rooms/seats/${seatId}/status`, { method: 'PUT', body: JSON.stringify({ status }) }),
  updateSeatFacilities: (seatId, body) => request(`/rooms/seats/${seatId}/facilities`, { method: 'PUT', body: JSON.stringify(body) }),

  createReservation: (body) => request('/reservations', { method: 'POST', body: JSON.stringify(body) }),
  myReservations: (status) => request(`/reservations/my${buildQuery({ status })}`),
  myHeatmap: (days = 90) => request(`/reservations/my/heatmap${buildQuery({ days })}`),
  checkIn: (id, qrToken) => request(`/reservations/${id}/checkin`, { method: 'POST', body: JSON.stringify({ qrToken }) }),
  checkInByQr: (qrToken) => request('/reservations/checkin-by-qr', { method: 'POST', body: JSON.stringify({ qrToken }) }),
  tempLeave: (id) => request(`/reservations/${id}/temp-leave`, { method: 'POST' }),
  returnFromLeave: (id) => request(`/reservations/${id}/return`, { method: 'POST' }),
  extendReservation: (id, minutes = 60) => request(`/reservations/${id}/extend`, { method: 'POST', body: JSON.stringify({ minutes }) }),
  checkOut: (id) => request(`/reservations/${id}/checkout`, { method: 'POST' }),
  cancelReservation: (id) => request(`/reservations/${id}/cancel`, { method: 'POST' }),
  manualSweep: () => request('/reservations/sweep-now', { method: 'POST' }),

  // 201 协作研讨室连座组队
  createTeam: (body) => request('/teams', { method: 'POST', body: JSON.stringify(body) }),
  joinTeam: (teamCode) => request('/teams/join', { method: 'POST', body: JSON.stringify({ teamCode }) }),
  myTeams: () => request('/teams/my'),

  // 站内实时消息通知
  myNotifications: (limit = 30) => request(`/notifications/my${buildQuery({ limit })}`),
  markNotificationRead: (id) => request(`/notifications/${id}/read`, { method: 'PUT' }),
  markAllNotificationsRead: () => request('/notifications/read-all', { method: 'PUT' }),

  // 实时 SSE 快照
  hallHistory: date => request('/stream/hall-history' + buildQuery({ date })),
  streamSnapshot: (roomId) => request(`/stream/snapshot${buildQuery({ roomId })}`),

  creditSummary: () => request('/credit/summary'),
  submitAppeal: (body) => request('/credit/appeals', { method: 'POST', body: JSON.stringify(body) }),
  allAppeals: (status) => request(`/credit/appeals${buildQuery({ status })}`),
  reviewAppeal: (id, body) => request(`/credit/appeals/${id}/review`, { method: 'POST', body: JSON.stringify(body) }),

  myWaitlist: () => request('/waitlist/my'),
  joinWaitlist: (body) => request('/waitlist', { method: 'POST', body: JSON.stringify(body) }),
  confirmWaitlist: (id) => request(`/waitlist/${id}/confirm`, { method: 'POST' }),
  cancelWaitlist: (id) => request(`/waitlist/${id}`, { method: 'DELETE' }),

  recommendSeats: (params) => request(`/smart/recommend${buildQuery(params)}`),
  forecastCrowd: (params) => request(`/smart/forecast${buildQuery(params)}`),
  peakShift: (params) => request(`/smart/peak-shift${buildQuery(params)}`),
  nlpBook: (query) => request('/smart/nlp-book', { method: 'POST', body: JSON.stringify({ query }) }),
  generateStudyPlan: (body) => request('/smart/study-plan', { method: 'POST', body: JSON.stringify(body) }),
  applyStudyPlan: (items) => request('/smart/study-plan/apply', { method: 'POST', body: JSON.stringify({ items }) }),
  anomalies: (days = 30) => request(`/smart/anomalies${buildQuery({ days })}`),
  analytics: (days = 30) => request(`/smart/analytics${buildQuery({ days })}`),
  weeklyReport: (days = 30) => request('/smart/weekly-report', { method: 'POST', body: JSON.stringify({ days }) }),
  getLlmConfig: () => request('/smart/llm-config'),
  updateLlmConfig: (body) => request('/smart/llm-config', { method: 'PUT', body: JSON.stringify(body) }),

  systemPulse: () => request('/system/pulse'),

  reportIncident: (body) => request('/incidents/report', { method: 'POST', body: JSON.stringify(body) }),
  myIncidents: () => request('/incidents/my'),
  allIncidents: (status) => request(`/incidents${buildQuery({ status })}`),
  resolveIncident: (id, body) => request(`/incidents/${id}/resolve`, { method: 'POST', body: JSON.stringify(body) }),

  roomUsage: days => request('/admin/room-usage' + buildQuery({days})),
  liveReservations: (params) => request(`/admin/live-reservations${buildQuery(params)}`),
  forceReleaseReservation: (id, body) => request(`/admin/live-reservations/${id}/force-release`, { method: 'POST', body: JSON.stringify(body || {}) }),

  listNotices: (limit = 10) => request(`/notices${buildQuery({ limit })}`),
  publishNotice: (body) => request('/notices', { method: 'POST', body: JSON.stringify(body) }),
  deleteNotice: (id) => request(`/notices/${id}`, { method: 'DELETE' }),

  // 设施报修与意见反馈
  submitFeedback: (body) => request('/feedback', { method: 'POST', body: JSON.stringify(body) }),
  myFeedbacks: () => request('/feedback/my'),
  adminFeedbacks: (status) => request(`/feedback/admin${buildQuery({ status })}`),
  replyFeedback: (id, body) => request(`/feedback/${id}/reply`, { method: 'POST', body: JSON.stringify(body) }),
  listRules: () => request('/admin/rules'),
  updateRule: (key, configValue) => request(`/admin/rules/${key}`, { method: 'PUT', body: JSON.stringify({ configValue }) }),
  listUsers: (params) => request(`/admin/users${buildQuery(params)}`),
  toggleUserStatus: (id, status) => request(`/admin/users/${id}/status`, { method: 'PUT', body: JSON.stringify({ status }) }),
  adjustUserCredit: (id, body) => request(`/admin/users/${id}/credit`, { method: 'POST', body: JSON.stringify(body) }),
  listLogs: (limit = 40) => request(`/admin/logs${buildQuery({ limit })}`)
}
