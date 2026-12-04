import { describe, expect, it } from 'vitest'
import {
  DEFAULT_PAGE_SIZE_OPTIONS,
  parsePageSizeOptions,
  validatePageSizeOptions,
} from '@/api/generalSetting'

describe('api/generalSetting 每页候选行数', () => {
  it('默认清单就是 10/20/50/100', () => {
    expect(parsePageSizeOptions('10,20,50,100')).toEqual(DEFAULT_PAGE_SIZE_OPTIONS)
    expect(DEFAULT_PAGE_SIZE_OPTIONS[0]).toBe(10)
  })

  it('管理员新增的档位会出现在解析结果里，并按升序去重', () => {
    expect(parsePageSizeOptions('50, 10，30；10')).toEqual([10, 30, 50])
    expect(parsePageSizeOptions('30 15')).toEqual([15, 30])
  })

  it('越界与非数字项丢弃，全空退回内置档位', () => {
    expect(parsePageSizeOptions('0,10,101,abc,20')).toEqual([10, 20])
    expect(parsePageSizeOptions('')).toEqual(DEFAULT_PAGE_SIZE_OPTIONS)
    expect(parsePageSizeOptions(null)).toEqual(DEFAULT_PAGE_SIZE_OPTIONS)
  })

  it('保存校验拦住空值、非整数与超上限', () => {
    expect(validatePageSizeOptions('10,20')).toBeNull()
    expect(validatePageSizeOptions('')).toContain('至少要填一项')
    expect(validatePageSizeOptions('10,1.5')).toContain('非法项「1.5」')
    expect(validatePageSizeOptions('10,200')).toContain('非法项「200」')
  })
})
