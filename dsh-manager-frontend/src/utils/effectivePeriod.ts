/**
 * 模型生效时间区间的展示与校验（对齐后端 EffectivePeriodUtils）。
 *
 * 区间为每天的小时范围，左闭右开：startHour 取 0~23，endHour 取 1~24（24 表示生效至当天 23:59），
 * 须 startHour < endHour，多个区间不可重叠（prev.endHour === cur.startHour 视为相邻不重叠）。
 */
import type { EffectivePeriod, EffectivePeriodView } from '@/types/api'

/** startHour 取值范围 */
const MIN_START_HOUR = 0
const MAX_START_HOUR = 23
/** endHour 取值范围（24 表示生效至当天 23:59） */
const MIN_END_HOUR = 1
const MAX_END_HOUR = 24

/** 弹窗内编辑态：el-input-number 清空时会置为 undefined，提交前校验兜住 */
export interface PeriodDraft {
  startHour?: number
  endHour?: number
}

/** 校验结果：error 为空表示通过，periods 为规整后的区间 */
export interface PeriodValidateResult {
  error?: string
  periods: EffectivePeriod[]
}

/** 生效时间区间展示：空表示全天生效；服务端已返回带分钟的字符串（左闭右开）。 */
export function formatPeriods(periods?: EffectivePeriodView[]): string {
  if (periods == null || periods.length === 0) return '全天生效'
  return periods.map((it) => `${it.startHour}~${it.endHour}`).join('，')
}

/** 出参小时字符串（如 `1:00`）解析为整数小时，供 el-input-number 回填。 */
export function parseHour(hour: string): number | undefined {
  const value = Number.parseInt(hour, 10)
  return Number.isNaN(value) ? undefined : value
}

/** 提交前的区间本地校验：越界、起止大小、重叠（与后端一致，尽早反馈）。校验通过返回规整后的区间。 */
export function validatePeriods(drafts: PeriodDraft[]): PeriodValidateResult {
  const periods: EffectivePeriod[] = []
  for (const it of drafts) {
    if (it.startHour == null || it.endHour == null) {
      return { error: '生效时间区间的起止小时不能为空', periods }
    }
    if (it.startHour < MIN_START_HOUR || it.startHour > MAX_START_HOUR) {
      return { error: '生效时间区间的起始小时必须在 0~23 之间', periods }
    }
    if (it.endHour < MIN_END_HOUR || it.endHour > MAX_END_HOUR) {
      return { error: '生效时间区间的结束小时必须在 1~24 之间', periods }
    }
    if (it.startHour >= it.endHour) {
      return { error: `生效时间区间起始小时必须小于结束小时：${it.startHour}-${it.endHour}`, periods }
    }
    periods.push({ startHour: it.startHour, endHour: it.endHour })
  }
  const sorted = [...periods].sort((a, b) => a.startHour - b.startHour)
  for (let i = 1; i < sorted.length; i += 1) {
    const prev = sorted[i - 1]
    const cur = sorted[i]
    // 左闭右开，prev.endHour === cur.startHour 视为相邻不重叠
    if (cur.startHour < prev.endHour) {
      return {
        error: `生效时间区间存在重叠：${prev.startHour}-${prev.endHour} 与 ${cur.startHour}-${cur.endHour}`,
        periods,
      }
    }
  }
  return { periods }
}
