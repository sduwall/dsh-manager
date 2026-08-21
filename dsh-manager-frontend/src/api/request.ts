/**
 * Axios 统一封装：baseURL /api、鉴权头注入、错误码拦截、40101 跳登录。
 */
import axios, { type AxiosRequestConfig, type AxiosResponse } from 'axios'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { errorMessage } from '@/utils/errorCode'
import type { ApiResult } from '@/types/api'

const instance = axios.create({
  baseURL: '/api',
  timeout: 15000,
})

// 请求拦截：按鉴权模式注入 X-Api-Key 或 Authorization: Bearer
instance.interceptors.request.use((config) => {
  const auth = useAuthStore()
  if (auth.isAuthed) {
    if (auth.mode === 'API_KEY') {
      config.headers['X-Api-Key'] = auth.apiKey
    } else {
      config.headers['Authorization'] = `Bearer ${auth.token}`
    }
  }
  return config
})

// 响应拦截：code===0 返回 data；40101 跳登录；其他错误码中文提示
instance.interceptors.response.use(
  (response: AxiosResponse<ApiResult<unknown>>) => {
    const body = response.data
    if (body == null) {
      return response
    }
    if (body.code === 0) {
      return response
    }
    if (body.code === 40101) {
      const auth = useAuthStore()
      auth.logout()
      if (window.location.pathname !== '/login') {
        window.location.href = '/login'
      }
      // 优先显示后端返回的业务消息（如登录失败"用户名或密码错误"）
      return Promise.reject(new Error(body.message || errorMessage(body.code)))
    }
    ElMessage.error(body.message || errorMessage(body.code))
    return Promise.reject(new Error(body.message || errorMessage(body.code)))
  },
  (error) => {
    const msg =
      error.response?.data?.message ??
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

export default instance
