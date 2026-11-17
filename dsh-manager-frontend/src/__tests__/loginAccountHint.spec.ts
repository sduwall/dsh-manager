import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

/**
 * 登录页的账号提示：点「使用统一身份认证登录」前，先告诉用户会进入哪个账号。
 *
 * <p>背景：IdP 默认会静默复用浏览器里的会话 Cookie，用户点按钮前并不知道
 * 自己会被登录成谁（尤其这台机器上留着别人的会话时）。
 *
 * <p>IdP 的会话 Cookie 是 SameSite=Lax，跨站的 XHR 不会携带它，所以
 * "读不到 IdP 会话"与"这台浏览器没登录"必须分开处理：
 * - 带上 Cookie 但没会话 → 确实没登录；
 * - 压根没带上 Cookie → 跨站限制，退回本地记录的最近一次登录账号。
 */
const fetchSessionStatus = vi.fn()

vi.mock('@/utils/oidc', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/utils/oidc')>()
  return {
    ...actual,
    fetchSessionStatus: (...args: unknown[]) => fetchSessionStatus(...args),
  }
})

const { useAuthStore } = await import('@/stores/auth')

describe('登录页账号提示', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    fetchSessionStatus.mockReset()
  })

  it('IdP 有有效会话时，返回权威账号', async () => {
    fetchSessionStatus.mockResolvedValue({
      authenticated: true,
      cookiePresent: true,
      sub: 'u-1',
      username: 'admin',
      displayName: '管理员',
    })

    const account = await useAuthStore().loadSessionAccount()
    expect(account?.username).toBe('admin')
    expect(account?.displayName).toBe('管理员')
    expect(account?.source).toBe('idp')
    expect(account?.crossSiteLimited).toBe(false)
  })

  it('带上 Cookie 但没有有效会话 → 确实未登录，不展示任何账号', async () => {
    fetchSessionStatus.mockResolvedValue({
      authenticated: false,
      cookiePresent: true,
      sub: '',
      username: '',
      displayName: '',
    })

    const account = await useAuthStore().loadSessionAccount()
    expect(account).toBeNull()
    expect(useAuthStore().sessionAccount).toBeNull()
  })

  it('跨站读不到 IdP 会话 → 退回本地记录的最近一次登录账号', async () => {
    localStorage.setItem(
      'dsh.auth.lastAccount',
      JSON.stringify({ username: 'zhangsan', displayName: '张三' }),
    )
    fetchSessionStatus.mockResolvedValue({
      authenticated: false,
      cookiePresent: false,
      sub: '',
      username: '',
      displayName: '',
    })

    const account = await useAuthStore().loadSessionAccount()
    expect(account?.username).toBe('zhangsan')
    expect(account?.source).toBe('local')
    // 必须标记为降级结果，登录页要据此说明「读不到身份提供方的会话状态」
    expect(account?.crossSiteLimited).toBe(true)
  })

  it('探测失败时降级到本地记录，不阻断登录页', async () => {
    localStorage.setItem(
      'dsh.auth.lastAccount',
      JSON.stringify({ username: 'lisi', displayName: '李四' }),
    )
    fetchSessionStatus.mockRejectedValue(new Error('网络异常'))

    const account = await useAuthStore().loadSessionAccount()
    expect(account?.username).toBe('lisi')
    expect(account?.source).toBe('local')
  })

  it('探测失败且无本地记录 → 返回 null，不虚构账号', async () => {
    fetchSessionStatus.mockRejectedValue(new Error('网络异常'))

    const account = await useAuthStore().loadSessionAccount()
    expect(account).toBeNull()
  })

  it('登录成功后记录账号，供后续降级展示', async () => {
    const store = useAuthStore()
    store.applyUserInfo({
      sub: 'u-2',
      name: '王五',
      preferredUsername: 'wangwu',
      email: 'w@e.c',
      roles: ['USER'],
      permissions: [],
    })

    const raw = localStorage.getItem('dsh.auth.lastAccount')
    expect(raw).toContain('wangwu')
  })

  it('切换账号时清掉旧的会话账号提示', async () => {
    const store = useAuthStore()
    store.sessionAccount = {
      username: 'admin',
      displayName: '管理员',
      source: 'idp',
      crossSiteLimited: false,
    }
    // 切换账号会整页跳转，这里只需要断言跳转前的清理动作
    await store.switchAccount().catch(() => undefined)
    expect(store.sessionAccount).toBeNull()
  })
})
