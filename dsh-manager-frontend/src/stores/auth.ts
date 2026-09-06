import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { login as apiLogin } from '@/api/auth'

const STORAGE_KEY = 'dsh.auth'

interface AuthSnapshot {
  token: string
  /** 登录用户名。管控台为共享 Token 鉴权，服务端不维护用户态，仅本地留存用于反馈署名 */
  username: string
}

function load(): AuthSnapshot {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return { token: '', username: '' }
    const parsed = JSON.parse(raw) as { token?: string; username?: string }
    return { token: parsed.token ?? '', username: parsed.username ?? '' }
  } catch {
    return { token: '', username: '' }
  }
}

export const useAuthStore = defineStore('auth', () => {
  const snapshot = load()
  const token = ref<string>(snapshot.token)
  /**
   * 当前登录用户名。
   *
   * 管控台采用共享 Token 鉴权，服务端不下发用户身份，故此处仅保存登录时输入的用户名，
   * 用于意见反馈署名（区分是谁提交的），不作为任何权限判断依据。
   * 旧版本登录残留的缓存没有该字段，读出为空字符串，功能自动降级。
   */
  const username = ref<string>(snapshot.username)

  const isAuthed = computed(() => token.value.length > 0)

  /** 用户名 + 密码登录：调用后端换取共享鉴权 token 并保存 */
  async function login(name: string, password: string) {
    const res = await apiLogin({ username: name, password })
    token.value = res.token
    username.value = name
    persist()
  }

  function logout() {
    token.value = ''
    username.value = ''
    persist()
  }

  function persist() {
    localStorage.setItem(STORAGE_KEY, JSON.stringify({ token: token.value, username: username.value }))
  }

  return { token, username, isAuthed, login, logout }
})
