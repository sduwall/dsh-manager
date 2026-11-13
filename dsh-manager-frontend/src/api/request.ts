/**
 * Axios 统一封装：baseURL /api、OIDC Bearer 注入、401 刷新重试、错误码拦截。
 */
import axios, {
  type AxiosRequestConfig,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { errorMessage } from '@/utils/errorCode'
import type { ApiResult } from '@/types/api'

const instance = axios.create({
  baseURL: '/api',
  timeout: 15000,
})

type RetryConfig = InternalAxiosRequestConfig & { _retry?: boolean }

function isAuthPage(): boolean {
  const p = window.location.pathname
  return p === '/login' || p.startsWith('/oidc/callback')
}

function redirectToLogin(): void {
  if (window.location.pathname !== '/login') {
    window.location.href = '/login'
  }
}

/** 只有「非登录/回调页 + 尚未重试过」的请求才允许刷新令牌后重发 */
function canRetry(config?: RetryConfig): config is RetryConfig {
  return !!config && !config._retry && !isAuthPage()
}

// 请求拦截：异步拿有效 access_token 后注入 Bearer；登录/回调页无 token 时静默跳过
instance.interceptors.request.use(async (config) => {
  const auth = useAuthStore()
  if (isAuthPage() && !auth.isAuthed) {
    return config
  }
  let token: string
  try {
    token = await auth.ensureAccessToken()
  } catch (err) {
    redirectToLogin()
    throw err instanceof Error ? err : new Error('登录状态已失效，请重新登录')
  }
  if (token) {
    config.headers['Authorization'] = `Bearer ${token}`
  }
  return config
})

// 响应拦截：code===0 返回；40101 / HTTP 401 刷新后重发一次；失败则登出跳登录
instance.interceptors.response.use(
  async (response: AxiosResponse<ApiResult<unknown>>) => {
    const body = response.data
    if (body == null) {
      return response
    }
    if (body.code === 0) {
      return response
    }
    if (body.code === 40101) {
      const auth = useAuthStore()
      const config = response.config as RetryConfig
      if (canRetry(config)) {
        try {
          const token = await auth.refreshOnce()
          config._retry = true
          config.headers['Authorization'] = `Bearer ${token}`
          return instance(config as AxiosRequestConfig)
        } catch {
          // 刷新失败：继续走 logout + 跳登录
        }
      }
      auth.logout()
      redirectToLogin()
      // 优先显示后端返回的业务消息
      return Promise.reject(new Error(body.message || errorMessage(body.code)))
    }
    ElMessage.error(body.message || errorMessage(body.code))
    return Promise.reject(new Error(body.message || errorMessage(body.code)))
  },
  async (error) => {
    const backendMsg = error.response?.data?.message
    if (error.response?.status === 401) {
      const auth = useAuthStore()
      const config = error.config as RetryConfig | undefined
      if (canRetry(config)) {
        try {
          const token = await auth.refreshOnce()
          config._retry = true
          config.headers['Authorization'] = `Bearer ${token}`
          return instance(config as AxiosRequestConfig)
        } catch {
          // 刷新失败：继续走 logout + 跳登录
        }
      }
      auth.logout()
      redirectToLogin()
    }
    const hasResponse = Boolean(error.response)
    const msg =
      backendMsg ??
      (!hasResponse && error instanceof Error && error.message ? error.message : null) ??
      (error.code === 'ECONNABORTED' ? '请求超时，请稍后重试' : '网络错误，请检查后端服务')
    ElMessage.error(msg)
    return Promise.reject(error)
  },
)

/** 请求方法：code===0 时直接返回 data。 */
export async function get<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
  const res = await instance.get<ApiResult<T>>(url, config)
  return res.data.data as T
}

export async function post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
  const res = await instance.post<ApiResult<T>>(url, data, config)
  return res.data.data as T
}

/** PUT 请求：后端 /info、/setting、通用配置等更新接口均为 PUT，勿用 post 代替（会 405）。 */
export async function put<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
  const res = await instance.put<ApiResult<T>>(url, data, config)
  return res.data.data as T
}

/** PATCH 请求：通用配置只提交脏字段，响应也只回传这些字段的新值。 */
export async function patch<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
  const res = await instance.patch<ApiResult<T>>(url, data, config)
  return res.data.data as T
}

export default instance
