import { describe, expect, it } from 'vitest'
import { formatTime, formatDuration, formatRatio } from '@/utils/time'

describe('utils/time', () => {
  it('formatTime 格式化 Asia/Shanghai 时间', () => {
    // 2026-08-20 10:00:00 Asia/Shanghai
    const d = new Date('2026-08-20T02:00:00.000Z')
    expect(formatTime(d)).toBe('2026-08-20 10:00:00')
  })

  it('formatTime 空值返回 -', () => {
    expect(formatTime(null)).toBe('-')
    expect(formatTime(undefined)).toBe('-')
    expect(formatTime('')).toBe('-')
  })

  it('formatTime 含毫秒', () => {
    const d = new Date('2026-08-20T02:00:00.123Z')
    expect(formatTime(d, true)).toMatch(/\.123$/)
  })

  it('formatDuration 格式化时长', () => {
    expect(formatDuration(30)).toBe('30 秒')
    expect(formatDuration(90)).toBe('1分30秒')
    expect(formatDuration(3661)).toBe('1小时1分')
    expect(formatDuration(null)).toBe('-')
  })

  it('formatRatio 百分比', () => {
    expect(formatRatio(0.756)).toBe('75.6%')
    expect(formatRatio(1)).toBe('100.0%')
  })
})
