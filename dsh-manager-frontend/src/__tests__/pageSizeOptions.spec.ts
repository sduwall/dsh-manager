import { describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import {
  DEFAULT_MAX_PAGE_SIZE,
  DEFAULT_PAGE_SIZE_OPTIONS,
  MAX_PAGE_SIZE_CEILING,
  normalizePageSizeOptions,
  parsePageSizeOptions,
  validatePageSizeOptions,
} from '@/api/generalSetting'
import { useGeneralSettingStore } from '@/stores/generalSetting'

describe('api/generalSetting 每页候选行数', () => {
  it('默认清单就是 10/20/50/100，默认上限 100', () => {
    expect(parsePageSizeOptions('10,20,50,100')).toEqual(DEFAULT_PAGE_SIZE_OPTIONS)
    expect(DEFAULT_PAGE_SIZE_OPTIONS[0]).toBe(10)
    expect(DEFAULT_MAX_PAGE_SIZE).toBe(100)
  })

  it('管理员新增的档位会出现在解析结果里，并按升序去重', () => {
    expect(parsePageSizeOptions('50, 10，30；10')).toEqual([10, 30, 50])
    expect(parsePageSizeOptions('30 15')).toEqual([15, 30])
  })

  it('超过最大每页条数的档位被丢弃，全空退回内置档位', () => {
    expect(parsePageSizeOptions('0,10,101,abc,20')).toEqual([10, 20])
    expect(parsePageSizeOptions('10,200', 300)).toEqual([10, 200])
    expect(parsePageSizeOptions('')).toEqual(DEFAULT_PAGE_SIZE_OPTIONS)
    expect(parsePageSizeOptions(null)).toEqual(DEFAULT_PAGE_SIZE_OPTIONS)
  })

  it('保存校验：空值 / 非整数 / 超上限都拦', () => {
    expect(validatePageSizeOptions('10,20', 100)).toBeNull()
    expect(validatePageSizeOptions('', 100)).toContain('至少要填一项')
    expect(validatePageSizeOptions('10,1.5', 100)).toContain('非法项「1.5」')
    expect(validatePageSizeOptions('10,200', 100)).toContain('非法项「200」')
    expect(validatePageSizeOptions('10,200', 300)).toBeNull()
    expect(validatePageSizeOptions('10,200')).toBeNull()
    expect(validatePageSizeOptions('10,2000', MAX_PAGE_SIZE_CEILING)).toContain('非法项「2000」')
  })

  it('保存前规范化：去重并按数值升序', () => {
    expect(normalizePageSizeOptions('10,20,50,100,40')).toBe('10,20,40,50,100')
    expect(normalizePageSizeOptions('50, 10，30；10')).toBe('10,30,50')
    expect(normalizePageSizeOptions(' 10 ')).toBe('10')
    // 有非法项时原样返回，交给校验报错
    expect(normalizePageSizeOptions('10,abc')).toBe('10,abc')
  })

  it('store 的候选档位受「最大每页条数」约束，默认每页取第一档', () => {
    setActivePinia(createPinia())
    const store = useGeneralSettingStore()
    store.data.maxPageSize = '50'
    expect(store.maxPageSize).toBe(50)
    expect(store.pageSizeOptions).toEqual([10, 20, 50])
    expect(store.pageSize).toBe(10)
  })
})
