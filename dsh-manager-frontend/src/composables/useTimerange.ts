import { ref } from 'vue'

/**
 * 时间范围组合式函数：提供起止时间与快捷范围（近 1 小时/24 小时/7 天）。
 */
export interface TimerangeValue {
  start: Date | null
  end: Date | null
}

export function useTimerange() {
  const range = ref<TimerangeValue>({ start: null, end: null })

  function hoursAgo(h: number): Date {
    return new Date(Date.now() - h * 3600 * 1000)
  }

  function setLastHours(h: number) {
    range.value = { start: hoursAgo(h), end: new Date() }
  }

  function reset() {
    range.value = { start: null, end: null }
  }

  return { range, setLastHours, reset }
}
