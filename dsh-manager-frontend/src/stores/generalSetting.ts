/**
 * 通用配置全局状态：版本预检 + 按需读取，避免每次切菜单都拉全量配置。
 *
 * MainLayout / router / usePagination / OnlineMonitor 只消费下面几个 computed，
 * 因此底层数据改为 Record 型后，规模化新增的配置项不会影响这些既有调用方。
 */
import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  CORE_SETTING_KEYS,
  DEFAULT_GENERAL_SETTING,
  getGeneralSetting,
  getGeneralVersion,
  parsePageSizeOptions,
  patchGeneralSetting,
} from '@/api/generalSetting'

function toInt(raw: string | undefined, fallback: number, min: number, max: number): number {
  const n = Number.parseInt(String(raw ?? ''), 10)
  return Number.isFinite(n) && n >= min && n <= max ? n : fallback
}

/** 本机背景色覆盖：右下角色条拖出来的个人偏好，优先于服务端 themeHue。 */
const BG_HUE_KEY = 'dsh-bg-hue'

function readLocalHue(): number | null {
  try {
    const raw = localStorage.getItem(BG_HUE_KEY)
    if (raw == null) return null
    const n = Number(raw)
    return Number.isFinite(n) && n >= 0 && n <= 360 ? Math.round(n) : null
  } catch {
    return null
  }
}

export const useGeneralSettingStore = defineStore('generalSetting', () => {
  const data = ref<Record<string, string>>({ ...DEFAULT_GENERAL_SETTING })
  /** 当前已加载的全局版本号，用于 O(1) 判断配置是否变化。 */
  const version = ref(0)
  const loaded = ref(false)
  /** 并发去重：多个组件同时 load() 只发一次请求。 */
  let pending: Promise<void> | null = null

  /**
   * 每次 load 先探版本（后端只读版本表单行），版本未变直接复用内存值；
   * 版本变化才按需拉取 6 个核心配置项，不拉全量字典。
   */
  async function load(force = false): Promise<void> {
    if (pending) return pending
    pending = (async () => {
      try {
        const remoteVersion = await getGeneralVersion()
        if (loaded.value && !force && remoteVersion === version.value) {
          return
        }
        const remote = await getGeneralSetting(CORE_SETTING_KEYS)
        data.value = { ...DEFAULT_GENERAL_SETTING, ...remote }
        version.value = remoteVersion
      } catch {
        // 拦截器已提示；保留内置默认值，管控台仍可正常使用
      } finally {
        loaded.value = true
        pending = null
      }
    })()
    return pending
  }

  /** 只提交脏字段，服务端也只回传这些字段的新值，合并进本地快照即可。 */
  async function save(payload: Record<string, string>): Promise<void> {
    const updated = await patchGeneralSetting(payload)
    data.value = { ...data.value, ...updated }
    loaded.value = true
    try {
      version.value = await getGeneralVersion()
    } catch {
      // 版本探测失败不影响本次保存结果，下次 load 会对齐
    }
  }

  const platformName = computed(() => data.value.platformName || DEFAULT_GENERAL_SETTING.platformName)
  const defaultHome = computed(() => data.value.defaultHome || DEFAULT_GENERAL_SETTING.defaultHome)
  // 「最大每页条数」：后端分页硬上限（PageQuery 读它），也是各页下拉的最大档位
  const maxPageSize = computed(() => toInt(data.value.maxPageSize, 100, 10, 1000))
  // 「每页候选行数」：管理员在通用配置里写成 10,20,50,100 这类清单，超过最大每页条数的自动丢弃
  const pageSizeOptions = computed(() => parsePageSizeOptions(data.value.pageSize, maxPageSize.value))
  // 默认每页取候选第一项（内置档位是 10）：100 条一屏可读性差
  const pageSize = computed(() => pageSizeOptions.value[0] ?? 10)
  const refreshInterval = computed(() => toInt(data.value.refreshInterval, 30, 5, 3600))
  const themeHue = computed(() => toInt(data.value.themeHue, 210, 0, 360))
  const showReleaseDot = computed(() => String(data.value.showReleaseDot).toLowerCase() !== 'false')

  // ---- 背景色：服务端配置 + 本机覆盖 ----
  const localHue = ref<number | null>(readLocalHue())
  /** 实际生效色相：本机色条拖过则用本机值，否则用服务端配置。 */
  const effectiveHue = computed(() => localHue.value ?? themeHue.value)
  const hasLocalHue = computed(() => localHue.value != null)

  /** 拖动过程传 persist=false 只更新内存；pointerup 时再持久化一次，避免频繁写 localStorage。 */
  function setLocalHue(n: number, persist = true): void {
    const v = Math.min(Math.max(Math.round(n), 0), 360)
    localHue.value = v
    if (!persist) return
    try {
      localStorage.setItem(BG_HUE_KEY, String(v))
    } catch {
      // 隐私模式：仅内存生效
    }
  }

  function clearLocalHue(): void {
    localHue.value = null
    try {
      localStorage.removeItem(BG_HUE_KEY)
    } catch {
      // 忽略
    }
  }

  return {
    data,
    version,
    loaded,
    load,
    save,
    platformName,
    defaultHome,
    pageSize,
    pageSizeOptions,
    maxPageSize,
    refreshInterval,
    themeHue,
    showReleaseDot,
    effectiveHue,
    hasLocalHue,
    setLocalHue,
    clearLocalHue,
  }
})
