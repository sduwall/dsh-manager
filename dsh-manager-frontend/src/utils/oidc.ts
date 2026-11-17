/**
 * 标准 OIDC（Authorization Code + PKCE S256）接入工具。
 *
 * 消费方只依赖 issuer + client_id + discovery 文档：
 *   - issuer / client_id 来自 Vite 环境变量（换 Keycloak / dex 只改这两个）
 *   - authorize / token / userinfo / end_session 端点全部从 discovery 动态读取
 * 不引第三方库，仅用 Web Crypto API + fetch。
 * public client：token 端点只带 client_id + code_verifier，无 client_secret、无 Basic 认证。
 */

export const PKCE_STORAGE_KEY = 'dsh.oidc.pkce'

export interface OidcConfig {
  issuer: string
  clientId: string
  redirectUri: string
}

/** discovery 文档（字段以 OIDC Discovery 1.0 为准，只声明消费方需要的部分）。 */
export interface OidcDiscovery {
  issuer: string
  authorization_endpoint: string
  token_endpoint: string
  userinfo_endpoint?: string
  end_session_endpoint?: string
  jwks_uri?: string
  /** 本 IdP 扩展：会话状态端点（登录页显示「当前浏览器已登录成谁」） */
  session_status_endpoint?: string
  [key: string]: unknown
}

export interface TokenResult {
  accessToken: string
  refreshToken: string
  idToken: string
  expiresIn: number
  scope: string
}

export interface OidcUserInfo {
  sub: string
  name: string
  preferredUsername: string
  email: string
  /** IdP 计算出的角色与有效权限点，前端据此做 UI 显隐 */
  roles: string[]
  permissions: string[]
}

interface PkceState {
  verifier: string
  state: string
  nonce: string
  redirectUri: string
}

/** issuer / client_id 只从环境变量读取，带本地开发默认值。 */
export function oidcConfig(): OidcConfig {
  const issuer = (import.meta.env.VITE_OIDC_ISSUER as string | undefined) || 'http://127.0.0.1:9000'
  const clientId = (import.meta.env.VITE_OIDC_CLIENT_ID as string | undefined) || 'dsh-manager-console'
  return {
    issuer: issuer.replace(/\/+$/, ''),
    clientId,
    redirectUri: `${window.location.origin}/oidc/callback`,
  }
}

/** discovery 文档模块内缓存（Promise 级，失败自动清除以便下次重试）。 */
let discoveryPromise: Promise<OidcDiscovery> | null = null

export function discover(): Promise<OidcDiscovery> {
  if (!discoveryPromise) {
    const url = `${oidcConfig().issuer}/.well-known/openid-configuration`
    discoveryPromise = fetch(url)
      .then((resp) => {
        if (!resp.ok) throw new Error(`OIDC discovery 失败：HTTP ${resp.status}`)
        return resp.json() as Promise<OidcDiscovery>
      })
      .catch((err: unknown) => {
        discoveryPromise = null
        throw err
      })
  }
  return discoveryPromise
}

function base64UrlEncode(bytes: Uint8Array): string {
  let binary = ''
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i])
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

function randomString(byteLength: number): string {
  const bytes = new Uint8Array(byteLength)
  crypto.getRandomValues(bytes)
  return base64UrlEncode(bytes)
}

async function sha256Base64Url(input: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(input))
  return base64UrlEncode(new Uint8Array(digest))
}

/**
 * 跳转 IdP 授权页：生成并暂存 PKCE verifier / state / nonce。
 *
 * @param prompt 可选。`login` / `select_account` 会让 IdP 忽略已存在的会话，
 *               强制重新输入凭证——这是「切换账号」的标准入口（OIDC Core 3.1.2.1）。
 */
export async function startLogin(prompt?: string): Promise<void> {
  const cfg = oidcConfig()
  const meta = await discover()
  const verifier = randomString(32)
  const state = randomString(16)
  const nonce = randomString(16)
  const challenge = await sha256Base64Url(verifier)
  const pkce: PkceState = { verifier, state, nonce, redirectUri: cfg.redirectUri }
  sessionStorage.setItem(PKCE_STORAGE_KEY, JSON.stringify(pkce))

  const url = new URL(meta.authorization_endpoint)
  url.searchParams.set('response_type', 'code')
  url.searchParams.set('client_id', cfg.clientId)
  url.searchParams.set('redirect_uri', cfg.redirectUri)
  url.searchParams.set('scope', 'openid profile email')
  url.searchParams.set('state', state)
  url.searchParams.set('nonce', nonce)
  url.searchParams.set('code_challenge', challenge)
  url.searchParams.set('code_challenge_method', 'S256')
  if (prompt) {
    url.searchParams.set('prompt', prompt)
  }
  window.location.assign(url.toString())
}

async function postToken(endpoint: string, body: URLSearchParams): Promise<TokenResult> {
  const resp = await fetch(endpoint, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: body.toString(),
  })
  const text = await resp.text()
  let json: Record<string, unknown> = {}
  if (text) {
    try {
      json = JSON.parse(text) as Record<string, unknown>
    } catch {
      json = {}
    }
  }
  const asString = (v: unknown): string => (typeof v === 'string' ? v : '')
  const errMsg = asString(json.error_description) || asString(json.error) || ''
  if (!resp.ok || errMsg) {
    throw new Error(errMsg || `token 端点返回 HTTP ${resp.status}`)
  }
  const accessToken = asString(json.access_token)
  if (!accessToken) throw new Error('token 端点未返回 access_token')
  const expiresInRaw = Number(json.expires_in)
  return {
    accessToken,
    refreshToken: asString(json.refresh_token),
    idToken: asString(json.id_token),
    expiresIn: Number.isFinite(expiresInRaw) && expiresInRaw > 0 ? expiresInRaw : 3600,
    scope: asString(json.scope),
  }
}

/** 回调：严格校验 state，用 code + code_verifier 换 token，成功后清 PKCE 会话。 */
export async function handleCallback(search: string): Promise<TokenResult> {
  const params = new URLSearchParams(search)
  const raw = sessionStorage.getItem(PKCE_STORAGE_KEY)
  if (!raw) throw new Error('缺少登录会话（PKCE 状态丢失），请重新登录')
  let pkce: PkceState
  try {
    pkce = JSON.parse(raw) as PkceState
  } catch {
    throw new Error('登录会话已损坏，请重新登录')
  }
  if (!pkce?.state || params.get('state') !== pkce.state) {
    throw new Error('state 校验失败，请重新登录')
  }
  const error = params.get('error')
  if (error) throw new Error(params.get('error_description') || error)
  const code = params.get('code')
  if (!code) throw new Error('授权响应缺少 code')

  const meta = await discover()
  const body = new URLSearchParams({
    grant_type: 'authorization_code',
    code,
    redirect_uri: pkce.redirectUri,
    client_id: oidcConfig().clientId,
    code_verifier: pkce.verifier,
  })
  const tokens = await postToken(meta.token_endpoint, body)
  sessionStorage.removeItem(PKCE_STORAGE_KEY)
  return tokens
}

/** 用 refresh_token 换新 token；轮换后返回的新 refresh_token 由调用方保存。 */
export async function refreshTokens(refreshToken: string): Promise<TokenResult> {
  const meta = await discover()
  const body = new URLSearchParams({
    grant_type: 'refresh_token',
    refresh_token: refreshToken,
    client_id: oidcConfig().clientId,
  })
  return postToken(meta.token_endpoint, body)
}

/** userinfo：兼容常见字段命名差异（preferred_username / username / nickname 等）。 */
export async function fetchUserInfo(accessToken: string): Promise<OidcUserInfo> {
  const meta = await discover()
  if (!meta.userinfo_endpoint) throw new Error('OIDC discovery 未提供 userinfo_endpoint')
  const resp = await fetch(meta.userinfo_endpoint, {
    headers: { Authorization: `Bearer ${accessToken}` },
  })
  if (!resp.ok) throw new Error(`userinfo 请求失败：HTTP ${resp.status}`)
  const json = (await resp.json()) as Record<string, unknown>
  const asString = (v: unknown): string => (typeof v === 'string' ? v : '')
  const asStringArray = (v: unknown): string[] =>
    Array.isArray(v) ? v.filter((it): it is string => typeof it === 'string') : []
  const preferred =
    asString(json.preferred_username) || asString(json.username) || asString(json.name)
  return {
    sub: asString(json.sub),
    name: asString(json.name) || asString(json.nickname) || preferred || asString(json.email),
    preferredUsername: preferred,
    email: asString(json.email),
    roles: asStringArray(json.roles),
    permissions: asStringArray(json.permissions),
  }
}

/** RP-Initiated Logout；IdP 不支持 end_session 时返回 null。 */
export async function buildEndSessionUrl(idToken: string): Promise<string | null> {
  const meta = await discover()
  if (!meta.end_session_endpoint) return null
  const url = new URL(meta.end_session_endpoint)
  if (idToken) url.searchParams.set('id_token_hint', idToken)
  url.searchParams.set('post_logout_redirect_uri', `${window.location.origin}/login`)
  return url.toString()
}

/**
 * 当前浏览器的 SSO 会话状态：这台浏览器已经登录成哪个账号。
 *
 * <p>存在的理由：/authorize 默认会静默复用浏览器里的会话 Cookie，用户点登录按钮
 * 之前并不知道自己会被登录成谁。本端点只返回用户名/显示名，不返回任何令牌。
 */
export interface SessionStatus {
  /** IdP 侧确实存在有效会话 */
  authenticated: boolean
  /**
   * 本次请求有没有带上 SSO 会话 Cookie。
   *
   * <p>会话 Cookie 是 SameSite=Lax：跨站的 XHR 不会携带它，此时 IdP 收到请求但
   * 看不到 Cookie，authenticated=false 且 cookiePresent=false——这不代表"没有登录"，
   * 只代表"这次问不到"，前端要区别对待，不能断言用户未登录。
   */
  cookiePresent: boolean
  sub: string
  username: string
  displayName: string
}

/** 查询当前浏览器的 SSO 会话状态；失败时抛错，由调用方降级。 */
export async function fetchSessionStatus(): Promise<SessionStatus> {
  const meta = await discover()
  const endpoint = meta.session_status_endpoint || `${oidcConfig().issuer}/session/status`
  const resp = await fetch(endpoint, {
    method: 'GET',
    // 必须带凭据，否则读不到 IdP 的会话 Cookie
    credentials: 'include',
    headers: { Accept: 'application/json' },
  })
  if (!resp.ok) {
    throw new Error(`会话状态查询失败：HTTP ${resp.status}`)
  }
  const json = (await resp.json()) as Record<string, unknown>
  const asString = (v: unknown): string => (typeof v === 'string' ? v : '')
  return {
    authenticated: json.authenticated === true,
    cookiePresent: json.cookiePresent === true,
    sub: asString(json.sub),
    username: asString(json.username),
    displayName: asString(json.displayName),
  }
}
