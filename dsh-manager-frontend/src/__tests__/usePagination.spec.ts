import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { usePagination } from '@/composables/usePagination'

describe('composables/usePagination', () => {
  // usePagination 内部读取 generalSetting store 的默认 page size，需先激活 Pinia
  beforeEach(() => setActivePinia(createPinia()))

  it('初始 page=1 size=20', () => {
    const { page, size } = usePagination(() => undefined)
    expect(page.value).toBe(1)
    expect(size.value).toBe(20)
  })

  it('load 调用 fetch 并传入当前分页', async () => {
    const fetch = vi.fn(async () => undefined)
    const pagination = usePagination(fetch)
    pagination.page.value = 3
    pagination.size.value = 50
    await pagination.load()
    expect(fetch).toHaveBeenCalledWith(3, 50)
  })

  it('handleSizeChange 重置 page=1 并重新加载', async () => {
    const fetch = vi.fn(async () => undefined)
    const pagination = usePagination(fetch)
    pagination.page.value = 3
    pagination.handleSizeChange(100)
    expect(pagination.size.value).toBe(100)
    expect(pagination.page.value).toBe(1)
    expect(fetch).toHaveBeenCalledWith(1, 100)
  })
})
