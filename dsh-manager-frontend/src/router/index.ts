import { ref } from 'vue'
import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useGeneralSettingStore } from '@/stores/generalSetting'

/**
 * 路由结构：
 * - /login 独立于主布局（登录页无侧边栏/顶栏）
 * - 其余页面挂在 MainLayout（侧边栏 + 顶栏 + 内容区）下
 *
 * 页面组件仍按需加载，但通过 lazy() 登记加载器，登录完成后在浏览器空闲时
 * 统一预取（preloadViews），消除首次点菜单时等待 chunk 造成的「切换迟钝」。
 */
const viewLoaders: Array<() => Promise<unknown>> = []

function lazy<T>(loader: () => Promise<T>): () => Promise<T> {
  viewLoaders.push(loader as () => Promise<unknown>)
  return loader
}

/**
 * 逐个预取页面 chunk：每个浏览器空闲周期只取一个，避免一次性并发十几个请求
 * 挤占首屏带宽。顺序按路由定义（常用页在前），模块缓存命中后切换菜单几乎瞬时。
 */
export function preloadViews(): void {
  const idle = (cb: () => void): void => {
    const w = window as Window & { requestIdleCallback?: (fn: () => void) => number }
    if (typeof w.requestIdleCallback === 'function') w.requestIdleCallback(cb)
    else window.setTimeout(cb, 0)
  }
  let cursor = 0
  const next = (): void => {
    if (cursor >= viewLoaders.length) return
    const loader = viewLoaders[cursor++]
    void loader().catch(() => {
      // 预取失败不影响正常导航，router 会在真正进入页面时重试
    }).finally(() => idle(next))
  }
  idle(next)
}

/** 顶部导航进度条状态：点击菜单即刻可见反馈，路由解析完成后消失。 */
export const navigationPending = ref(false)

/** 默认首页：由「通用配置」下发，读不到时兜底 /online。 */
function defaultHome(): string {
  return useGeneralSettingStore().defaultHome || '/online'
}

const routes: RouteRecordRaw[] = [
  { path: '/login', name: 'login', component: () => import('@/views/Login.vue'), meta: { title: '登录' } },
  {
    path: '/oidc/callback',
    name: 'oidc-callback',
    component: () => import('@/views/OidcCallback.vue'),
    meta: { title: '登录回调' },
  },
  {
    path: '/',
    component: () => import('@/layouts/MainLayout.vue'),
    children: [
      {
        path: 'online',
        name: 'online',
        component: lazy(() => import('@/views/OnlineMonitor.vue')),
        meta: { title: '实时在线监控' },
      },
      {
        path: 'session/:clientId/:loginTime',
        name: 'session-detail',
        component: lazy(() => import('@/views/SessionDetail.vue')),
        meta: { title: '会话明细' },
      },
      {
        path: 'stats/version',
        name: 'version-stats',
        component: lazy(() => import('@/views/VersionStats.vue')),
        meta: { title: '版本分布统计' },
      },
      {
        path: 'exceptions',
        name: 'exceptions',
        component: lazy(() => import('@/views/ExceptionTrack.vue')),
        meta: { title: '异常追踪' },
      },
      {
        path: 'centrifugo',
        name: 'centrifugo-monitor',
        component: lazy(() => import('@/views/CentrifugoMonitor.vue')),
        meta: { title: '实时通道运维', permission: 'centrifugo:monitor' },
      },
      {
        path: 'capability',
        name: 'capability-analysis',
        component: lazy(() => import('@/views/CapabilityAnalysis.vue')),
        meta: { title: '插件与技能分析' },
      },
      {
        path: 'capability/detail',
        name: 'capability-detail',
        component: lazy(() => import('@/views/CapabilityDetail.vue')),
        meta: { title: '插件/技能使用明细' },
      },
      {
        path: 'models',
        name: 'models',
        component: lazy(() => import('@/views/ModelManage.vue')),
        meta: { title: '模型管理', permission: 'model:manage' },
      },
      {
        path: 'plugins',
        name: 'plugin-manage',
        component: lazy(() => import('@/views/PluginManage.vue')),
        meta: { title: '插件市场管理', permission: 'plugin:manage' },
      },
      {
        path: 'recipes',
        name: 'recipe-manage',
        component: lazy(() => import('@/views/RecipeManage.vue')),
        meta: { title: '配方管理', permission: 'recipe:manage' },
      },
      {
        // 工作台按单个工作台授权过滤：使用授权用户也要能进入页面查看，故不设菜单级权限。
        path: 'workspaces',
        name: 'workspace-manage',
        component: lazy(() => import('@/views/WorkspaceManage.vue')),
        meta: { title: '工作台管理' },
      },
      {
        path: 'feedback',
        name: 'feedback',
        component: lazy(() => import('@/views/FeedbackList.vue')),
        meta: { title: '用户反馈' },
      },
      {
        path: 'feedback/conversations',
        name: 'feedback-conversations',
        component: lazy(() => import('@/views/FeedbackConversations.vue')),
        meta: { title: '反馈会话', permission: 'feedback:manage' },
      },
      {
        path: 'feedback/:id',
        name: 'feedback-detail',
        component: lazy(() => import('@/views/FeedbackDetail.vue')),
        meta: { title: '反馈详情' },
      },
      {
        path: 'releases',
        name: 'releases',
        component: lazy(() => import('@/views/ReleaseTrack.vue')),
        meta: { title: '发版轨迹' },
      },
      // 旧「设置」入口已拆分为用户反馈 / 发版轨迹两个菜单，保留重定向避免旧书签 404
      { path: 'settings', redirect: '/releases' },
      {
        path: 'general-config',
        name: 'general-config',
        component: lazy(() => import('@/views/GeneralConfig.vue')),
        meta: { title: '通用配置', permission: 'general-config:manage' },
      },
      {
        path: 'rate-limit-config',
        name: 'rate-limit-config',
        component: lazy(() => import('@/views/RateLimitConfig.vue')),
        meta: { title: '限流配置', permission: 'rate-limit:manage' },
      },
      {
        path: 'track-config',
        name: 'track-config',
        component: lazy(() => import('@/views/TrackConfig.vue')),
        meta: { title: '埋点配置', permission: 'track-config:manage' },
      },
      {
        // 页面内部按 permissions 决定显示哪些 tab：管理员看到全部，普通用户只有个人资料
        path: 'users',
        name: 'user-manage',
        component: lazy(() => import('@/views/UserManage.vue')),
        meta: { title: '用户与权限' },
      },
    ],
  },
  { path: '/:pathMatch(.*)*', redirect: defaultHome },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

// 路由守卫：校验登录态 + 按通用配置跳转默认首页
router.beforeEach(async (to) => {
  navigationPending.value = true
  const auth = useAuthStore()
  // 登录页与 OIDC 回调页放行（回调时用户尚未登录，必须能进入）
  const isPublic = to.name === 'login' || to.name === 'oidc-callback'
  if (!isPublic && !auth.isAuthed) {
    return { name: 'login' }
  }
  if (to.path === '/') {
    const general = useGeneralSettingStore()
    if (!general.loaded) await general.load()
    return general.defaultHome || '/online'
  }
  // 菜单级权限：没有对应权限点时禁止直接输 URL 访问，重定向到默认首页。
  // 默认首页本身不受此约束（/online 等只读页对所有登录用户开放），不会死循环。
  const required = to.meta.permission
  if (typeof required === 'string' && required && !auth.can(required)) {
    const general = useGeneralSettingStore()
    const home = general.defaultHome || '/online'
    return to.path === home ? false : home
  }
  return true
})

router.afterEach((to) => {
  navigationPending.value = false
  document.title = `${to.meta.title ?? '客户端管控台'} - ${useGeneralSettingStore().platformName}`
})

router.onError(() => {
  navigationPending.value = false
})

export default router
