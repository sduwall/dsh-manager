import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import {
  startLogin as oidcStartLogin,
  handleCallback as oidcHandleCallback,
  refreshTokens,
  fetchUserInfo,
  fetchSessionStatus,
  buildEndSessionUrl,
  PKCE_STORAGE_KEY,
  type TokenResult,
} from '@/utils/oidc'

const STORAGE_KEY = 'dsh.auth'
/**
 * 最近一次登录的账号（独立于登录态快照）。
 *
 * <p>logout 会清掉登录态快照，但「这台浏览器上次是谁登录的」对登录页仍有价值：
 * IdP 的会话 Cookie 是 SameSite=Lax，跨站时前端读不到 IdP 会话，
 * 只能退回这份本地记录来提示用户。
 */
const LAST_ACCOUNT_KEY = 'dsh.auth.lastAccount'
/** token 判定过期时预留的余量，避免临界点发出已失效的请求 */
const EXPIRY_SKEW_MS = 30_000

export interface AuthUser {
  sub: string
  name: string
  preferredUsername: string
  email: string
}

/**
 * 登录页展示用的「当前会是哪个账号」。
 *
 * <p>source='idp' 是 IdP 权威答复（这台浏览器确实登录成谁）；
 * source='local' 是降级结果（跨站读不到 IdP 会话，用本地记录兜底）。
 */
export interface SessionAccount {
  username: string
  displayName: string
  source: 'idp' | 'local'
  /** IdP 侧本次没收到会话 Cookie（跨站限制），账号信息来自本地记录 */
  crossSiteLimited: boolean
}

interface AuthSnapshot {
  accessToken: string
  refreshToken: string
  idToken: string
  /** 过期时间，毫秒 epoch */
  expiresAt: number
  user: AuthUser
  /** 角色编码，仅用于展示；鉴权一律用 permissions */
  roles: string[]
  /** IdP 计算出的有效权限点，前端按此渲染菜单/按钮 */
  permissions: string[]
}

function emptyUser(): AuthUser {
  return { sub: '', name: '', preferredUsername: '', email: '' }
}

function emptySnapshot(): AuthSnapshot {
  return {
    accessToken: '',
    refreshToken: '',
    idToken: '',
    expiresAt: 0,
    user: emptyUser(),
    roles: [],
    permissions: [],
  }
}

function asStringArray(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((it): it is string => typeof it === 'string') : []
}

/** 读取本地记录的最近一次登录账号；隐私模式等异常情况下返回 null。 */
function readLastAccount(): { username: string; displayName: string } | null {
  try {
    const raw = localStorage.getItem(LAST_ACCOUNT_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as { username?: unknown; displayName?: unknown }
    const username = typeof parsed.username === 'string' ? parsed.username : ''
    if (!username) return null
    return {
      username,
      displayName: typeof parsed.displayName === 'string' ? parsed.displayName : '',
    }
  } catch {
    return null
  }
}

/** 记录本次登录的账号，供登录页在读不到 IdP 会话时降级展示。 */
function writeLastAccount(username: string, displayName: string): void {
  if (!username) return
  try {
    localStorage.setItem(LAST_ACCOUNT_KEY, JSON.stringify({ username, displayName }))
  } catch {
    // 隐私模式下 localStorage 不可用，忽略
  }
}

/**
 * 读取本地登录态。旧版本缓存形如 { token, username }，缺少 OIDC 字段，
 * 一律当作未登录（不会误把共享静态 token 当成有效登录态）。
 * 缺 roles/permissions 的缓存按空权限处理，登录后由 userinfo 补齐。
 */
function load(): AuthSnapshot {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return emptySnapshot()
    const parsed = JSON.parse(raw) as Partial<AuthSnapshot>
    if (typeof parsed.accessToken !== 'string' || !parsed.accessToken) return emptySnapshot()
    const u = parsed.user
    return {
      accessToken: parsed.accessToken,
      refreshToken: typeof parsed.refreshToken === 'string' ? parsed.refreshToken : '',
      idToken: typeof parsed.idToken === 'string' ? parsed.idToken : '',
      expiresAt: typeof parsed.expiresAt === 'number' ? parsed.expiresAt : 0,
      user: {
        sub: typeof u?.sub === 'string' ? u.sub : '',
        name: typeof u?.name === 'string' ? u.name : '',
        preferredUsername: typeof u?.preferredUsername === 'string' ? u.preferredUsername : '',
        email: typeof u?.email === 'string' ? u.email : '',
      },
      roles: asStringArray(parsed.roles),
      permissions: asStringArray(parsed.permissions),
    }
  } catch {
    return emptySnapshot()
  }
}

export const useAuthStore = defineStore('auth', () => {
  const snapshot = load()
  const accessToken = ref<string>(snapshot.accessToken)
  const refreshToken = ref<string>(snapshot.refreshToken)
  const idToken = ref<string>(snapshot.idToken)
  const expiresAt = ref<number>(snapshot.expiresAt)
  const user = ref<AuthUser>(snapshot.user)
  const roles = ref<string[]>(snapshot.roles)
  const permissions = ref<string[]>(snapshot.permissions)
  /** 登录页展示用的当前账号（由 loadSessionAccount 填充） */
  const sessionAccount = ref<SessionAccount | null>(null)

  /** 旧调用方（request.ts 等）使用的 token 别名 */
  const token = computed(() => accessToken.value)
  /** 反馈署名等旧调用方使用的 username 别名，现在取真实 OIDC 用户名 */
  const username = computed(
    () => user.value.name || user.value.preferredUsername || user.value.sub || '',
  )

  const isAuthed = computed(
    () => accessToken.value.length > 0 && expiresAt.value - EXPIRY_SKEW_MS > Date.now(),
  )

  /**
   * 前端权限判定（只用于 UI 显隐，服务端仍会独立校验）。
   * 不提供 isAdmin：角色可被配置，业务上只看权限点。
   */
  function can(permission: string): boolean {
    return permissions.value.includes(permission)
  }

  /** 并发去重：同一时刻只允许一个刷新请求在途 */
  let refreshPromise: Promise<string> | null = null

  function persist() {
    const data: AuthSnapshot = {
      accessToken: accessToken.value,
      refreshToken: refreshToken.value,
      idToken: idToken.value,
      expiresAt: expiresAt.value,
      user: user.value,
      roles: roles.value,
      permissions: permissions.value,
    }
    localStorage.setItem(STORAGE_KEY, JSON.stringify(data))
  }

  function applyUserInfo(info: Awaited<ReturnType<typeof fetchUserInfo>>) {
    user.value = {
      sub: info.sub,
      name: info.name,
      preferredUsername: info.preferredUsername,
      email: info.email,
    }
    roles.value = info.roles
    permissions.value = info.permissions
    // 记下本次账号：跨站读不到 IdP 会话时，登录页靠它提示用户
    writeLastAccount(info.preferredUsername || info.name, info.name)
  }

  function applyTokens(t: TokenResult, fallbackRefreshToken = '') {
    accessToken.value = t.accessToken
    // 轮换后返回的新 refresh_token 必须保存；未返回时保留旧值
    refreshToken.value = t.refreshToken || fallbackRefreshToken
    // refresh 响应可不携带 id_token，保留旧值以免丢失 id_token_hint
    idToken.value = t.idToken || idToken.value
    expiresAt.value = Date.now() + Math.max(0, t.expiresIn) * 1000
  }

  function logout() {
    accessToken.value = ''
    refreshToken.value = ''
    idToken.value = ''
    expiresAt.value = 0
    user.value = emptyUser()
    roles.value = []
    permissions.value = []
    persist()
    try {
      sessionStorage.removeItem(PKCE_STORAGE_KEY)
    } catch {
      // 隐私模式下 sessionStorage 不可用，忽略
    }
  }

  /** 跳转统一身份认证（startLogin 内部会整页跳转） */
  function startLogin(prompt?: string): Promise<void> {
    return oidcStartLogin(prompt)
  }

  /**
   * 切换账号：清掉本地登录态，并要求 IdP 强制重新认证。
   *
   * <p>关键在于 prompt=login —— IdP 默认会静默复用浏览器里的会话 Cookie，
   * 不加这个参数就会直接以旧账号返回，用户根本没有输入新账号的机会。
   */
  async function switchAccount(): Promise<void> {
    logout()
    // 账号即将改变，旧的会话账号提示不再有效
    sessionAccount.value = null
    await oidcStartLogin('login')
  }

  /**
   * 探测当前浏览器的 SSO 会话账号，供登录页提示「点下去会登录成谁」。
   *
   * <p>三种结果：
   * <ul>
   *   <li>IdP 有有效会话 → source='idp'，账号权威可信</li>
   *   <li>IdP 明确答复没有会话（请求带上了 Cookie）→ 返回 null，登录页提示需要去 IdP 登录</li>
   *   <li>跨站导致这次请求没带上 Cookie → 读不到 IdP 会话，退回本地记录的最近一次登录账号</li>
   * </ul>
   */
  async function loadSessionAccount(): Promise<SessionAccount | null> {
    const fallback = (): SessionAccount | null => {
      const last = readLastAccount()
      const account = last
        ? { ...last, source: 'local' as const, crossSiteLimited: true }
        : null
      sessionAccount.value = account
      return account
    }
    try {
      const status = await fetchSessionStatus()
      if (status.authenticated && status.username) {
        const account: SessionAccount = {
          username: status.username,
          displayName: status.displayName,
          source: 'idp',
          crossSiteLimited: false,
        }
        sessionAccount.value = account
        return account
      }
      if (status.cookiePresent) {
        // 带上了会话 Cookie 但没有有效会话：这台浏览器确实没登录
        sessionAccount.value = null
        return null
      }
      return fallback()
    } catch {
      return fallback()
    }
  }

  /** 处理回调：code 换 token + 拉取 userinfo + 落盘 */
  async function handleCallback(search: string): Promise<void> {
    const tokens = await oidcHandleCallback(search)
    applyTokens(tokens)
    try {
      applyUserInfo(await fetchUserInfo(tokens.accessToken))
      persist()
    } catch (err) {
      logout()
      throw err
    }
  }

  async function doRefresh(): Promise<string> {
    const rt = refreshToken.value
    if (!rt) {
      logout()
      throw new Error('登录已过期，请重新登录')
    }
    try {
      const tokens = await refreshTokens(rt)
      applyTokens(tokens, rt)
      // 刷新时 IdP 会重签 token 并重新计算权限，这里同步更新前端快照，
      // 保证管理员调整角色/权限后无需用户重新登录即可生效。
      try {
        applyUserInfo(await fetchUserInfo(accessToken.value))
      } catch {
        // userinfo 偶发失败不阻断刷新，保留上一次权限快照
      }
      persist()
      return accessToken.value
    } catch (err) {
      logout()
      throw err instanceof Error ? err : new Error('刷新令牌失败，请重新登录')
    }
  }

  /**
   * 取一个未过期的 access_token：
   * - 有效直接返回；过期且有 refresh_token 则刷新后返回；刷新失败 logout 并抛错
   * - 完全没有登录态时返回空串且不抛错（登录页 / 回调页无需注入 token）
   */
  async function ensureAccessToken(): Promise<string> {
    if (isAuthed.value) return accessToken.value
    if (!refreshToken.value) {
      if (accessToken.value) logout()
      return ''
    }
    return refreshOnce()
  }

  /** 401 重试路径：强制刷新一次，多个并发 401 共用一个 Promise */
  function refreshOnce(): Promise<string> {
    if (!refreshPromise) {
      refreshPromise = doRefresh().finally(() => {
        refreshPromise = null
      })
    }
    return refreshPromise
  }

  /** 资料变更后重新拉 userinfo，立即同步顶栏用户名与权限快照（不轮换令牌）。 */
  async function syncUserInfo(): Promise<void> {
    const current = await ensureAccessToken()
    if (!current) return
    applyUserInfo(await fetchUserInfo(current))
    persist()
  }

  /** IdP 的 end_session 跳转地址，不支持时返回 null */
  function buildLogoutUrl(): Promise<string | null> {
    return buildEndSessionUrl(idToken.value)
  }

  return {
    accessToken,
    refreshToken,
    idToken,
    expiresAt,
    user,
    roles,
    permissions,
    token,
    username,
    isAuthed,
    can,
    sessionAccount,
    loadSessionAccount,
    applyUserInfo,
    startLogin,
    switchAccount,
    handleCallback,
    ensureAccessToken,
    refreshOnce,
    syncUserInfo,
    logout,
    buildLogoutUrl,
  }
})
