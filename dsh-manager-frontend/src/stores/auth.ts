import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import {
  startLogin as oidcStartLogin,
  handleCallback as oidcHandleCallback,
  refreshTokens,
  fetchUserInfo,
  buildEndSessionUrl,
  PKCE_STORAGE_KEY,
  type TokenResult,
} from '@/utils/oidc'

const STORAGE_KEY = 'dsh.auth'
/** token 判定过期时预留的余量，避免临界点发出已失效的请求 */
const EXPIRY_SKEW_MS = 30_000

export interface AuthUser {
  sub: string
  name: string
  preferredUsername: string
  email: string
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
  function startLogin(): Promise<void> {
    return oidcStartLogin()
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
    startLogin,
    handleCallback,
    ensureAccessToken,
    refreshOnce,
    syncUserInfo,
    logout,
    buildLogoutUrl,
  }
})
