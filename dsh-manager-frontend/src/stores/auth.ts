import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import type { AuthMode } from '@/api/auth'

const STORAGE_KEY = 'dsh.auth'

interface PersistedAuth {
  mode: AuthMode
  apiKey: string
  token: string
}

function load(): PersistedAuth {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return { mode: 'API_KEY', apiKey: '', token: '' }
    return JSON.parse(raw) as PersistedAuth
  } catch {
    return { mode: 'API_KEY', apiKey: '', token: '' }
  }
}

export const useAuthStore = defineStore('auth', () => {
  const state = ref<PersistedAuth>(load())

  const mode = computed(() => state.value.mode)
  const apiKey = computed(() => state.value.apiKey)
  const token = computed(() => state.value.token)
  const isAuthed = computed(
    () => (mode.value === 'API_KEY' && apiKey.value.length > 0) || (mode.value === 'TOKEN' && token.value.length > 0),
  )

  function login(m: AuthMode, credential: string) {
    state.value = { mode: m, apiKey: m === 'API_KEY' ? credential : '', token: m === 'TOKEN' ? credential : '' }
    persist()
  }

  function logout() {
    state.value = { mode: 'API_KEY', apiKey: '', token: '' }
    persist()
  }

  function persist() {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state.value))
  }

  return { mode, apiKey, token, isAuthed, login, logout }
})
