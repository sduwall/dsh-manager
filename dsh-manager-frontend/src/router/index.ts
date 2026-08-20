import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const routes: RouteRecordRaw[] = [
  { path: '/login', name: 'login', component: () => import('@/views/Login.vue'), meta: { title: '登录' } },
  {
    path: '/online',
    name: 'online',
    component: () => import('@/views/OnlineMonitor.vue'),
    meta: { title: '实时在线监控' },
  },
  {
    path: '/session/:clientId/:loginTime',
    name: 'session-detail',
    component: () => import('@/views/SessionDetail.vue'),
    meta: { title: '会话明细' },
  },
  {
    path: '/stats/version',
    name: 'version-stats',
    component: () => import('@/views/VersionStats.vue'),
    meta: { title: '版本分布统计' },
  },
  {
    path: '/exceptions',
    name: 'exceptions',
    component: () => import('@/views/ExceptionTrack.vue'),
    meta: { title: '异常追踪' },
  },
  { path: '/', redirect: '/online' },
  { path: '/:pathMatch(.*)*', redirect: '/online' },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

// 路由守卫：校验登录态，未登录跳登录页
router.beforeEach((to) => {
  const auth = useAuthStore()
  if (to.name !== 'login' && !auth.isAuthed) {
    return { name: 'login' }
  }
  return true
})

router.afterEach((to) => {
  document.title = `${to.meta.title ?? '客户端管控台'} - 客户端管控台`
})

export default router
