/**
 * 管控台登录接口。
 * 用户名/密码校验在后端完成（写死 admin/Admin2026），成功后返回共享鉴权 token，
 * 后续请求经 Axios 拦截器自动注入 Authorization: Bearer <token>。
 */
import { post } from './request'

export type AuthMode = 'API_KEY' | 'TOKEN'

export interface LoginRequest {
  username: string
  password: string
}

export interface LoginResponse {
  mode: AuthMode
  token: string
}

/** 登录：用户名 + 密码 → 共享鉴权 token */
export function login(data: LoginRequest): Promise<LoginResponse> {
  return post<LoginResponse>('/v1/auth/login', data)
}
