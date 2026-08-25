import { describe, expect, it } from 'vitest'
import { formatPeriods, parseHour, validatePeriods } from '@/utils/effectivePeriod'

describe('utils/effectivePeriod formatPeriods', () => {
  it('空数组或未传表示全天生效', () => {
    expect(formatPeriods()).toBe('全天生效')
    expect(formatPeriods(undefined)).toBe('全天生效')
    expect(formatPeriods([])).toBe('全天生效')
  })

  it('多个区间以中文逗号拼接', () => {
    expect(formatPeriods([{ startHour: '1:00', endHour: '4:00' }])).toBe('1:00~4:00')
    expect(
      formatPeriods([
        { startHour: '1:00', endHour: '4:00' },
        { startHour: '10:00', endHour: '15:00' },
      ]),
    ).toBe('1:00~4:00，10:00~15:00')
  })
})

describe('utils/effectivePeriod parseHour', () => {
  it('带分钟的小时字符串解析为整数小时', () => {
    expect(parseHour('1:00')).toBe(1)
    expect(parseHour('0:00')).toBe(0)
    expect(parseHour('24:00')).toBe(24)
  })

  it('无法解析时返回 undefined', () => {
    expect(parseHour('')).toBeUndefined()
    expect(parseHour('abc')).toBeUndefined()
  })
})

describe('utils/effectivePeriod validatePeriods', () => {
  it('空列表通过校验，表示全天生效', () => {
    expect(validatePeriods([])).toEqual({ periods: [] })
  })

  it('合法区间返回规整后的结果', () => {
    const result = validatePeriods([
      { startHour: 1, endHour: 4 },
      { startHour: 10, endHour: 15 },
    ])
    expect(result.error).toBeUndefined()
    expect(result.periods).toEqual([
      { startHour: 1, endHour: 4 },
      { startHour: 10, endHour: 15 },
    ])
  })

  it('起止小时为空时报错', () => {
    expect(validatePeriods([{ startHour: undefined, endHour: 4 }]).error).toBe(
      '生效时间区间的起止小时不能为空',
    )
    expect(validatePeriods([{ startHour: 1, endHour: undefined }]).error).toBe(
      '生效时间区间的起止小时不能为空',
    )
  })

  it('startHour 越界（合法范围 0~23）时报错', () => {
    expect(validatePeriods([{ startHour: -1, endHour: 4 }]).error).toBe(
      '生效时间区间的起始小时必须在 0~23 之间',
    )
    expect(validatePeriods([{ startHour: 24, endHour: 24 }]).error).toBe(
      '生效时间区间的起始小时必须在 0~23 之间',
    )
    // 边界内合法
    expect(validatePeriods([{ startHour: 0, endHour: 1 }]).error).toBeUndefined()
    expect(validatePeriods([{ startHour: 23, endHour: 24 }]).error).toBeUndefined()
  })

  it('endHour 越界（合法范围 1~24）时报错', () => {
    expect(validatePeriods([{ startHour: 0, endHour: 0 }]).error).toBe(
      '生效时间区间的结束小时必须在 1~24 之间',
    )
    expect(validatePeriods([{ startHour: 1, endHour: 25 }]).error).toBe(
      '生效时间区间的结束小时必须在 1~24 之间',
    )
  })

  it('起始小时不小于结束小时时报错', () => {
    expect(validatePeriods([{ startHour: 5, endHour: 5 }]).error).toBe(
      '生效时间区间起始小时必须小于结束小时：5-5',
    )
    expect(validatePeriods([{ startHour: 8, endHour: 3 }]).error).toBe(
      '生效时间区间起始小时必须小于结束小时：8-3',
    )
  })

  it('区间重叠时报错（含未按顺序录入的场景）', () => {
    expect(
      validatePeriods([
        { startHour: 1, endHour: 5 },
        { startHour: 3, endHour: 8 },
      ]).error,
    ).toBe('生效时间区间存在重叠：1-5 与 3-8')
    // 排序后才能发现重叠
    expect(
      validatePeriods([
        { startHour: 10, endHour: 15 },
        { startHour: 1, endHour: 12 },
      ]).error,
    ).toBe('生效时间区间存在重叠：1-12 与 10-15')
  })

  it('左闭右开：前一区间结束等于后一区间起始视为相邻不重叠', () => {
    const result = validatePeriods([
      { startHour: 1, endHour: 4 },
      { startHour: 4, endHour: 8 },
    ])
    expect(result.error).toBeUndefined()
    expect(result.periods).toHaveLength(2)
  })

  it('区间被完全包含时判定为重叠', () => {
    expect(
      validatePeriods([
        { startHour: 1, endHour: 20 },
        { startHour: 5, endHour: 8 },
      ]).error,
    ).toBe('生效时间区间存在重叠：1-20 与 5-8')
  })

  it('校验不修改传入的原始顺序', () => {
    const drafts = [
      { startHour: 10, endHour: 15 },
      { startHour: 1, endHour: 4 },
    ]
    validatePeriods(drafts)
    expect(drafts[0].startHour).toBe(10)
  })
})
