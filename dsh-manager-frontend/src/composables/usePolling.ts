import { onUnmounted, ref } from 'vue'

/**
 * 轮询组合式函数：定时执行 fn，支持暂停；组件卸载自动停止（切页停止轮询）。
 */
export function usePolling(fn: () => Promise<void> | void, intervalMs: number, immediate = true) {
  let timer: number | undefined
  const paused = ref(false)

  function tick() {
    if (paused.value) return
    void fn()
  }

  function start() {
    if (timer != null) return
    if (immediate) tick()
    timer = window.setInterval(tick, intervalMs)
  }

  function stop() {
    if (timer != null) {
      window.clearInterval(timer)
      timer = undefined
    }
  }

  function togglePause() {
    paused.value = !paused.value
    if (paused.value) {
      // 暂停：清定时器，停止自动刷新
      stop()
    } else {
      // 恢复：立即刷新一次并重启轮询周期
      void fn()
      start()
    }
  }

  onUnmounted(stop)

  return { paused, start, stop, togglePause }
}
