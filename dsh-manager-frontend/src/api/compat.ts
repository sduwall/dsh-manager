/**
 * 兼容性预检 · 后端接口契约
 * ------------------------------------------------------------------
 * 路径前缀：/api/v1/compat
 *
 * 用途：配置工作台 / 配方时，把它声明的「适用 dsh 版本区间」与所引用插件/技能各自要求的
 * 区间交给后端求交集，当场看到冲突，而不是等客户端 install 时被 dsh 拒绝。
 * 纯计算接口，不落库。
 */
import { post } from './request'

export interface CompatItem {
  /** 展示名（插件 entry id / 包规格 / 技能目录名）。 */
  name: string
  /** PLUGIN / SKILL，仅用于回显。 */
  capType?: string
  /** 该条目要求的 dsh 版本区间；`*`/空 = 不限制。 */
  dshVersionRange?: string
}

export interface CompatCheckPayload {
  /** 正在编辑的工作台/配方的适用区间。 */
  dshVersionRange?: string
  /** 客户端当前运行时版本，可选。 */
  dshVersion?: string
  items: CompatItem[]
}

export interface CompatConflict {
  name: string
  capType?: string
  itemRange: string
  targetRange: string
  overlap?: string | null
  reason: string
}

export interface CompatCheckResult {
  compatible: boolean
  effectiveRange: string
  runtimeAccepted?: boolean | null
  conflicts: CompatConflict[]
  notices: string[]
}

export function checkCompat(payload: CompatCheckPayload) {
  return post<CompatCheckResult>('/api/v1/compat/check', payload)
}
