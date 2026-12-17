import { createRouter, createWebHistory } from 'vue-router'
import { isAdmin, isLoggedIn } from '../stores/auth'

import LoginView from '../views/LoginView.vue'
import WorkspaceView from '../views/WorkspaceView.vue'
import SmartBookView from '../views/SmartBookView.vue'
import MyCenterView from '../views/MyCenterView.vue'
import MobileCheckinView from '../views/MobileCheckinView.vue'
import AdminView from '../views/AdminView.vue'

const routes = [
  { path: '/login', name: 'login', component: LoginView, meta: { public: true } },
  { path: '/', name: 'workspace', component: WorkspaceView },
  { path: '/smart-book', name: 'smartBook', component: SmartBookView },
  { path: '/my', name: 'myCenter', component: MyCenterView },
  { path: '/checkin', name: 'checkin', component: MobileCheckinView },
  { path: '/admin', name: 'admin', component: AdminView, meta: { adminOnly: true } }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to) => {
  if (!to.meta.public && !isLoggedIn()) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.path === '/login' && isLoggedIn()) {
    return { path: '/' }
  }
  if (to.meta.adminOnly && !isAdmin()) {
    return { path: '/' }
  }
  return true
})

export default router
