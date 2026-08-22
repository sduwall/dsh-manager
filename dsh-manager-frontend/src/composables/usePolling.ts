import { onUnmounted, ref } from 'vue'

/**
 * 轮询组合式函数：定时执行 fn，可手动开启/关闭；组件卸载自动停止（切页停止轮询）。
 * 默认不自动开启，需显式调用 start()。
 */
export function usePolling(fn: () => Promise<void> | void, intervalMs: number, immediate = true) {
  let timer: number | undefined
  /** 轮询是否正在运行 */
  const active = ref(false)

  function start() {
    if (timer != null) return
    active.value = true
    if (immediate) void fn()
    timer = window.setInterval(() => void fn(), intervalMs)
  }

  function stop() {
    active.value = false
    if (timer != null) {
      window.clearInterval(timer)
      timer = undefined
    }
  }

  function toggle() {
    if (active.value) stop()
    else start()
  }

  onUnmounted(stop)

  return { active, start, stop, toggle }
}
