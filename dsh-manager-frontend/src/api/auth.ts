/**
 * 管控台登录接口。
 * 用户名/密码校验在后端完成（写死 admin/Admin2026），成功后返回 API Key，
 * 后续请求经 Axios 拦截器自动注入 X-Api-Key。
 */
import { post } from './request'

export type AuthMode = 'API_KEY' | 'TOKEN'

export interface LoginRequest {
  username: string
  password: string
}

export interface LoginResponse {
  mode: AuthMode
  apiKey: string
}

/** 登录：用户名 + 密码 → API Key */
export function login(data: LoginRequest): Promise<LoginResponse> {
  return post<LoginResponse>('/v1/auth/login', data)
}
