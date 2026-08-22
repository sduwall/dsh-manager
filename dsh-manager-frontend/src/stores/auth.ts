import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { login as apiLogin } from '@/api/auth'

const STORAGE_KEY = 'dsh.auth'

function load(): string {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return ''
    const parsed = JSON.parse(raw) as { token?: string }
    return parsed.token ?? ''
  } catch {
    return ''
  }
}

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(load())

  const isAuthed = computed(() => token.value.length > 0)

  /** 用户名 + 密码登录：调用后端换取共享鉴权 token 并保存 */
  async function login(username: string, password: string) {
    const res = await apiLogin({ username, password })
    token.value = res.token
    persist()
  }

  function logout() {
    token.value = ''
    persist()
  }

  function persist() {
    localStorage.setItem(STORAGE_KEY, JSON.stringify({ token: token.value }))
  }

  return { token, isAuthed, login, logout }
})
