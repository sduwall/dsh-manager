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

  it('未调用 start 时不执行（默认不启动轮询）', async () => {
    vi.useFakeTimers()
    const fn = vi.fn(async () => undefined)
    const polling = usePolling(fn, 1000, false)
    expect(polling.active.value).toBe(false)
    await vi.advanceTimersByTimeAsync(3000)
    expect(fn).not.toHaveBeenCalled()
    vi.useRealTimers()
  })

  it('stop 停止轮询', async () => {
    vi.useFakeTimers()
    const fn = vi.fn(async () => undefined)
    const polling = usePolling(fn, 1000, false)
    polling.start()
    polling.stop()
    expect(polling.active.value).toBe(false)
    await vi.advanceTimersByTimeAsync(2000)
    expect(fn).not.toHaveBeenCalled()
    vi.useRealTimers()
  })

  it('toggle 在开启与停止之间切换', async () => {
    vi.useFakeTimers()
    const fn = vi.fn(async () => undefined)
    const polling = usePolling(fn, 1000, false)
    polling.toggle()
    expect(polling.active.value).toBe(true)
    await vi.advanceTimersByTimeAsync(2000)
    expect(fn).toHaveBeenCalledTimes(2)
    polling.toggle()
    expect(polling.active.value).toBe(false)
    await vi.advanceTimersByTimeAsync(2000)
    expect(fn).toHaveBeenCalledTimes(2)
    vi.useRealTimers()
  })
})
