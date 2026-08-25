import { describe, expect, it } from 'vitest'
import { ERROR_MESSAGES, errorMessage } from '@/utils/errorCode'

describe('utils/errorCode', () => {
  it('已知错误码映射为中文', () => {
    expect(ERROR_MESSAGES[40101]).toBe('鉴权失败，请重新登录')
    expect(ERROR_MESSAGES[40401]).toBe('会话不存在')
    expect(ERROR_MESSAGES[40402]).toBe('模型不存在')
  })

  it('errorMessage 未知错误码返回 fallback 或默认', () => {
    expect(errorMessage(99999, '自定义')).toBe('自定义')
    expect(errorMessage(99999)).toBe('未知错误')
  })
})
