/**
 * 侧栏「版本修正审核」角标的刷新回归。
 *
 * <p>背景：角标原先由 MainLayout 每隔 60s 轮询一次 pending-count，审核页批准/驳回
 * 成功后没有任何回调，于是「审完 → 切菜单 → 红色 1 还在」，要等下一轮轮询才消失。
 * 现在角标改由共享 store 承载，审核成功后立即 refresh，本测试锁定这个行为。
 */
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

const countMock = vi.fn()

vi.mock('@/api/compatFix', () => ({
  getPendingCompatFixCount: (...args: unknown[]) => countMock(...args),
}))

const { useCompatReviewBadgeStore } = await import('@/stores/compatReviewBadge')

describe('compatReviewBadge store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    countMock.mockReset()
  })

  it('refresh 拉取待审数并写入 pending', async () => {
    countMock.mockResolvedValue(3)
    const store = useCompatReviewBadgeStore()
    await store.refresh()
    expect(store.pending).toBe(3)
  })

  it('审核后 refresh 归零，角标立刻消失', async () => {
    const store = useCompatReviewBadgeStore()
    countMock.mockResolvedValueOnce(1)
    await store.refresh()
    expect(store.pending).toBe(1)

    countMock.mockResolvedValueOnce(0)
    await store.refresh()
    expect(store.pending).toBe(0)
  })

  it('请求失败保持上一次的值，不把角标错误清零', async () => {
    const store = useCompatReviewBadgeStore()
    countMock.mockResolvedValueOnce(2)
    await store.refresh()

    countMock.mockRejectedValueOnce(new Error('network'))
    await store.refresh()
    expect(store.pending).toBe(2)
  })

  it('无权限时 reset 清零', async () => {
    const store = useCompatReviewBadgeStore()
    countMock.mockResolvedValueOnce(5)
    await store.refresh()

    store.reset()
    expect(store.pending).toBe(0)
  })
})
