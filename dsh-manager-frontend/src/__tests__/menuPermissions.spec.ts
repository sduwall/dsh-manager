import { beforeEach, describe, expect, it, vi } from 'vitest'

/**
 * 菜单/路由权限守卫：7 个管理页必须有对应权限点才能进入；工作台按单工作台授权另行过滤。
 *
 * <p>两道防线：
 * 1. MainLayout 按 auth.can() 过滤菜单项（无权限连入口都不展示）；
 * 2. router.beforeEach 校验 meta.permission，防止手输 URL 绕过菜单过滤。
 *
 * <p>这里重点锁住路由配置与守卫行为，避免后续新增/改造页面时漏配 permission，
 * 导致「菜单藏了但 URL 还能进」或直接「谁都进不去」。
 */
const { granted } = vi.hoisted(() => ({ granted: new Set<string>() }))

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => ({
    isAuthed: true,
    can: (code: string) => granted.has(code),
  }),
}))

vi.mock('@/stores/generalSetting', () => ({
  useGeneralSettingStore: () => ({
    defaultHome: '/online',
    loaded: true,
    platformName: '管控台',
    load: async () => {},
  }),
}))

// 菜单可见性以 /menus/mine 为准：这里只放行 online 与 plugins，
// 用来验证「有权限点但没有菜单绑定」仍然进不去。
vi.mock('@/api/rbac', () => ({
  getMyMenus: async () => [
    { routePath: '/online', children: [{ routePath: '/plugins', children: [] }] },
  ],
}))

// 守卫测试只关心导航结果，组件内容无关；mock 掉避免 echarts 等依赖在 jsdom 里报错。
const EmptyPage = { template: '<div />' }
vi.mock('@/layouts/MainLayout.vue', () => ({ default: EmptyPage }))
vi.mock('@/views/OnlineMonitor.vue', () => ({ default: EmptyPage }))
vi.mock('@/views/ModelManage.vue', () => ({ default: EmptyPage }))
vi.mock('@/views/PluginManage.vue', () => ({ default: EmptyPage }))
vi.mock('@/views/RecipeManage.vue', () => ({ default: EmptyPage }))
vi.mock('@/views/WorkspaceManage.vue', () => ({ default: EmptyPage }))
vi.mock('@/views/GeneralConfig.vue', () => ({ default: EmptyPage }))
vi.mock('@/views/RateLimitConfig.vue', () => ({ default: EmptyPage }))
vi.mock('@/views/TrackConfig.vue', () => ({ default: EmptyPage }))
vi.mock('@/views/CentrifugoMonitor.vue', () => ({ default: EmptyPage }))
vi.mock('@/views/Forbidden.vue', () => ({ default: EmptyPage }))

const { default: router } = await import('@/router')

/** 6 个受限路径 → 应有权限点；只读页面不在此列，对所有登录用户开放。 */
const RESTRICTED: Record<string, string> = {
  '/models': 'model:manage',
  '/plugins': 'plugin:manage',
  '/general-config': 'general-config:manage',
  '/rate-limit-config': 'rate-limit:manage',
  '/track-config': 'track-config:manage',
  '/centrifugo': 'centrifugo:monitor',
}

describe('管理菜单权限与路由守卫', () => {
  beforeEach(() => {
    granted.clear()
  })

  it('6 个管理页都配置了正确的 permission meta', () => {
    for (const [path, permission] of Object.entries(RESTRICTED)) {
      expect(router.resolve(path).meta.permission, path).toBe(permission)
    }
  })

  it('只读页面对所有登录用户开放（无 permission meta）', () => {
    // /workspaces、/recipes 允许「只有使用授权」的用户进入查看，列表由后端按授权过滤。
    for (const path of ['/online', '/releases', '/users', '/capability', '/feedback', '/workspaces', '/recipes']) {
      expect(router.resolve(path).meta.permission, path).toBeUndefined()
    }
  })

  it('无权限访问管理页 → 跳到无权访问提示页', async () => {
    await router.replace('/models')
    expect(router.currentRoute.value.path).toBe('/403')
  })

  it('有权限点但没有菜单绑定 → 同样不渲染页面', async () => {
    granted.add('model:manage')
    await router.replace('/models')
    expect(router.currentRoute.value.path).toBe('/403')
  })

  it('有对应权限时可正常进入管理页', async () => {
    granted.add('plugin:manage')
    await router.replace('/plugins')
    expect(router.currentRoute.value.path).toBe('/plugins')
  })
})
