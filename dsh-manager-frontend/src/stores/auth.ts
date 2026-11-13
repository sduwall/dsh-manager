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
}

function emptyUser(): AuthUser {
  return { sub: '', name: '', preferredUsername: '', email: '' }
}

function emptySnapshot(): AuthSnapshot {
  return { accessToken: '', refreshToken: '', idToken: '', expiresAt: 0, user: emptyUser() }
}

/**
 * 读取本地登录态。旧版本缓存形如 { token, username }，缺少 OIDC 字段，
 * 一律当作未登录（不会误把共享静态 token 当成有效登录态）。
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

  /** 旧调用方（request.ts 等）使用的 token 别名 */
  const token = computed(() => accessToken.value)
  /** 反馈署名等旧调用方使用的 username 别名，现在取真实 OIDC 用户名 */
  const username = computed(
    () => user.value.name || user.value.preferredUsername || user.value.sub || '',
  )

  const isAuthed = computed(
    () => accessToken.value.length > 0 && expiresAt.value - EXPIRY_SKEW_MS > Date.now(),
  )

  /** 并发去重：同一时刻只允许一个刷新请求在途 */
  let refreshPromise: Promise<string> | null = null

  function persist() {
    const data: AuthSnapshot = {
      accessToken: accessToken.value,
      refreshToken: refreshToken.value,
      idToken: idToken.value,
      expiresAt: expiresAt.value,
      user: user.value,
    }
    localStorage.setItem(STORAGE_KEY, JSON.stringify(data))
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
      const info = await fetchUserInfo(tokens.accessToken)
      user.value = {
        sub: info.sub,
        name: info.name,
        preferredUsername: info.preferredUsername,
        email: info.email,
      }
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
    token,
    username,
    isAuthed,
    startLogin,
    handleCallback,
    ensureAccessToken,
    refreshOnce,
    logout,
    buildLogoutUrl,
  }
})
