import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

/**
 * 「切换账号」的前端契约（源码级断言）。
 *
 * <p>背景：IdP 默认会静默复用浏览器里的会话 Cookie，所以普通登录永远回到旧账号。
 * 换账号必须走 OIDC 的 prompt=login（OIDC Core 3.1.2.1），让 IdP 强制重新认证。
 *
 * <p>这里直接断言源码，避免 mock 掉真实实现后测了个寂寞：
 * - 授权 URL 必须真的带上 prompt；
 * - 切换账号必须先清掉本地登录态，否则旧令牌会与新身份混用；
 * - 登录页与顶栏都要有可达的切换账号入口。
 */
const root = resolve(__dirname, '..')
const read = (rel: string): string => readFileSync(resolve(root, rel), 'utf-8')

describe('切换账号（prompt=login）', () => {
  it('oidc.startLogin 支持 prompt 并写入授权 URL', () => {
    const src = read('utils/oidc.ts')
    expect(src).toContain('export async function startLogin(prompt?: string)')
    expect(src).toContain("url.searchParams.set('prompt', prompt)")
    // prompt 必须落在 authorization_endpoint 上，而不是随便找个参数
    expect(src).toMatch(/searchParams\.set\('prompt', prompt\)[\s\S]{0,80}window\.location\.assign/)
  })

  it('store.switchAccount 先登出本地态再以 prompt=login 发起授权', () => {
    const src = read('stores/auth.ts')
    expect(src).toContain('async function switchAccount()')
    expect(src).toMatch(/function switchAccount\(\)[\s\S]{0,200}logout\(\)[\s\S]{0,200}oidcStartLogin\('login'\)/)
  })

  it('登录页提供切换账号入口', () => {
    const src = read('views/Login.vue')
    expect(src).toContain('切换账号')
    expect(src).toContain('authStore.switchAccount()')
  })

  it('顶栏提供切换账号入口，且与退出登录区分开', () => {
    const src = read('layouts/MainLayout.vue')
    expect(src).toContain('切换账号')
    expect(src).toContain('authStore.switchAccount()')
    // 切换账号不能复用「退出登录」的 end_session 路径：
    // 登出回跳依赖 postLogoutRedirectUris 白名单，域名不匹配时会卡在 IdP 的「已退出」页。
    expect(src).toMatch(/function switchAccount\(\)[\s\S]{0,400}authStore\.switchAccount\(\)/)
  })
})
