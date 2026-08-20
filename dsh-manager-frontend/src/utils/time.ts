/**
 * 时间格式化工具：统一 Asia/Shanghai 时区，输出 yyyy-MM-dd HH:mm:ss（可含毫秒）。
 */

export function formatTime(
  value: string | number | Date | null | undefined,
  withMillis = false,
): string {
  if (value == null || value === '') return '-'
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return String(value)

  const parts = new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false,
  }).formatToParts(d)

  const get = (type: string): string => {
    const part = parts.find((p) => p.type === type)
    const v = part?.value ?? ''
    // Intl 小时可能出现 "24"（跨零点），归一化为 "00"
    return type === 'hour' && v === '24' ? '00' : v
  }

  let result = `${get('year')}-${get('month')}-${get('day')} ${get('hour')}:${get('minute')}:${get('second')}`
  if (withMillis) {
    result += `.${String(d.getMilliseconds()).padStart(3, '0')}`
  }
  return result
}

/** 在线时长（秒）格式化为 时:分:秒 / 天。 */
export function formatDuration(seconds?: number | null): string {
  if (seconds == null || seconds < 0) return '-'
  if (seconds < 60) return `${seconds} 秒`
  const d = Math.floor(seconds / 86400)
  const h = Math.floor((seconds % 86400) / 3600)
  const m = Math.floor((seconds % 3600) / 60)
  if (d > 0) return `${d}天${h}小时${m}分`
  if (h > 0) return `${h}小时${m}分`
  return `${m}分${seconds % 60}秒`
}

/** 百分比（0~1）格式化为百分数。 */
export function formatRatio(ratio: number, digits = 1): string {
  return `${(ratio * 100).toFixed(digits)}%`
}
