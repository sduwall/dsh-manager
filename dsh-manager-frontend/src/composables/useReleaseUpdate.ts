/**
 * 新版本红点（菜单角标）状态。
 *
 * 设计说明：管控台为共享 Token 鉴权、无单点用户身份，前端又是集群多节点部署，
 * 因此"某用户是否已读最新版本"这种**视图态**只能由浏览器本地承载（localStorage），
 * 服务端不维护该状态（详见 requirements/20260901_settings_feedback_release.md §6）。
 *
 * 模块级 ref = 单例，MainLayout（红点）与 ReleaseTrack（已读标记）共享同一份状态。
 */
import { computed, ref } from 'vue'
import { getLatestRelease } from '@/api/release'

const STORAGE_KEY = 'dsh:settings:last-read-version'

function readStored(): string | null {
  try {
    return localStorage.getItem(STORAGE_KEY)
  } catch {
    return null
  }
}

function writeStored(version: string): void {
  try {
    localStorage.setItem(STORAGE_KEY, version)
  } catch {
    // 隐私模式/存储不可用：仅内存生效，不影响功能
  }
}

const latestVersion = ref<string | null>(null)
const readVersion = ref<string | null>(readStored())

export function useReleaseUpdate() {
  /** 是否存在未读的新版本 */
  const hasUpdate = computed(() => latestVersion.value != null && latestVersion.value !== readVersion.value)

  /** 拉取最新版本（失败静默降级：不显示红点） */
  async function loadLatest(): Promise<void> {
    try {
      const latest = await getLatestRelease()
      latestVersion.value = latest?.version ?? null
    } catch {
      latestVersion.value = null
    }
  }

  /** 标记最新版本为已读（进入设置页时调用） */
  function markRead(version?: string | null): void {
    const target = version ?? latestVersion.value
    if (!target) return
    readVersion.value = target
    writeStored(target)
  }

  return { latestVersion, readVersion, hasUpdate, loadLatest, markRead }
}
