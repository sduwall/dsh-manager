import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

/**
 * 路由结构：
 * - /login 独立于主布局（登录页无侧边栏/顶栏）
 * - 其余页面挂在 MainLayout（侧边栏 + 顶栏 + 内容区）下
 */
const routes: RouteRecordRaw[] = [
  { path: '/login', name: 'login', component: () => import('@/views/Login.vue'), meta: { title: '登录' } },
  {
    path: '/',
    component: () => import('@/layouts/MainLayout.vue'),
    redirect: '/online',
    children: [
      {
        path: 'online',
        name: 'online',
        component: () => import('@/views/OnlineMonitor.vue'),
        meta: { title: '实时在线监控' },
      },
      {
        path: 'session/:clientId/:loginTime',
        name: 'session-detail',
        component: () => import('@/views/SessionDetail.vue'),
        meta: { title: '会话明细' },
      },
      {
        path: 'stats/version',
        name: 'version-stats',
        component: () => import('@/views/VersionStats.vue'),
        meta: { title: '版本分布统计' },
      },
      {
        path: 'exceptions',
        name: 'exceptions',
        component: () => import('@/views/ExceptionTrack.vue'),
        meta: { title: '异常追踪' },
      },
      {
        path: 'capability',
        name: 'capability-analysis',
        component: () => import('@/views/CapabilityAnalysis.vue'),
        meta: { title: '插件与技能分析' },
      },
      {
        path: 'capability/detail',
        name: 'capability-detail',
        component: () => import('@/views/CapabilityDetail.vue'),
        meta: { title: '插件/技能使用明细' },
      },
      {
        path: 'models',
        name: 'models',
        component: () => import('@/views/ModelManage.vue'),
        meta: { title: '模型管理' },
      },
      {
        path: 'plugins',
        name: 'plugin-manage',
        component: () => import('@/views/PluginManage.vue'),
        meta: { title: '插件市场管理' },
      },
      {
        path: 'feedback',
        name: 'feedback',
        component: () => import('@/views/FeedbackList.vue'),
        meta: { title: '用户反馈' },
      },
      {
        path: 'feedback/:id',
        name: 'feedback-detail',
        component: () => import('@/views/FeedbackDetail.vue'),
        meta: { title: '反馈详情' },
      },
      {
        path: 'releases',
        name: 'releases',
        component: () => import('@/views/ReleaseTrack.vue'),
        meta: { title: '发版轨迹' },
      },
      // 旧「设置」入口已拆分为用户反馈 / 发版轨迹两个菜单，保留重定向避免旧书签 404
      { path: 'settings', redirect: '/releases' },
      {
        path: 'rate-limit-config',
        name: 'rate-limit-config',
        component: () => import('@/views/RateLimitConfig.vue'),
        meta: { title: '限流配置' },
      },
      {
        path: 'track-config',
        name: 'track-config',
        component: () => import('@/views/TrackConfig.vue'),
        meta: { title: '埋点配置' },
      },
    ],
  },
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
