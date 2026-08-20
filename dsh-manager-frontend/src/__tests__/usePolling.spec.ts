import { describe, expect, it, vi } from 'vitest'
import { usePolling } from '@/composables/usePolling'

describe('composables/usePolling', () => {
  it('start 立即执行一次并按间隔轮询', async () => {
    vi.useFakeTimers()
    const fn = vi.fn(async () => undefined)
    const polling = usePolling(fn, 1000, true)
    polling.start()
    expect(fn).toHaveBeenCalledTimes(1)
    await vi.advanceTimersByTimeAsync(3000)
    expect(fn).toHaveBeenCalledTimes(4)
    vi.useRealTimers()
  })

  it('paused 时 tick 跳过执行', async () => {
    vi.useFakeTimers()
    const fn = vi.fn(async () => undefined)
    const polling = usePolling(fn, 1000, false)
    polling.start()
    expect(fn).not.toHaveBeenCalled()
    polling.paused.value = true
    await vi.advanceTimersByTimeAsync(2000)
    expect(fn).not.toHaveBeenCalled()
    vi.useRealTimers()
  })

  it('stop 停止轮询', async () => {
    vi.useFakeTimers()
    const fn = vi.fn(async () => undefined)
    const polling = usePolling(fn, 1000, false)
    polling.start()
    polling.stop()
    await vi.advanceTimersByTimeAsync(2000)
    expect(fn).not.toHaveBeenCalled()
    vi.useRealTimers()
  })
})
