import { createRouter, createWebHistory } from 'vue-router'
import { isAdmin, isLoggedIn } from '../stores/auth'

const LoginView = () => import('../views/LoginView.vue')
const WorkspaceView = () => import('../views/WorkspaceView.vue')
const SmartSearchView = () => import('../views/SmartSearchView.vue')
const MyCenterView = () => import('../views/MyCenterView.vue')
const MobileCheckinView = () => import('../views/MobileCheckinView.vue')
const AdminView = () => import('../views/AdminView.vue')
const BigScreenView = () => import('../views/BigScreenView.vue')

const routes = [
  { path: '/login', name: 'login', component: LoginView, meta: { public: true } },
  { path: '/', name: 'workspace', component: WorkspaceView },
  { path: '/smart', name: 'smartSearch', component: SmartSearchView },
  { path: '/smart-book', redirect: '/smart' },
  { path: '/my', name: 'myCenter', component: MyCenterView },
  { path: '/checkin', name: 'checkin', component: MobileCheckinView },
  { path: '/admin', name: 'admin', component: AdminView, meta: { adminOnly: true } },
  { path: '/screen', name: 'bigScreen', component: BigScreenView, meta: { adminOnly: true, fullscreen: true } }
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
