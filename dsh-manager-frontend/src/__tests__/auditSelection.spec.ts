import { describe, expect, it } from 'vitest'
import { auditIdsParam } from '@/api/audit'

/**
 * 审计「导出选中」的 id 参数：空选择必须回 undefined（后端据此按筛选导全部），
 * 有选择时是逗号串（Spring 的 List<Long> 只认逗号，不认 ids[]=1&ids[]=2）。
 */
describe('auditIdsParam', () => {
  it('空选择返回 undefined，避免退化成「导出全部」以外的语义', () => {
    expect(auditIdsParam([])).toBeUndefined()
  })

  it('单个 id 正常拼串', () => {
    expect(auditIdsParam([7])).toBe('7')
  })

  it('多个 id 用逗号连接并去重', () => {
    expect(auditIdsParam([7, 3, 7, 11])).toBe('7,3,11')
  })

  it('丢弃非法 id（0 / 负数 / 小数）', () => {
    expect(auditIdsParam([0, -1, 2.5, 4])).toBe('4')
    expect(auditIdsParam([0, -3])).toBeUndefined()
  })
})
