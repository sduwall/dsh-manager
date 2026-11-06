import { ref } from 'vue'
import { useGeneralSettingStore } from '@/stores/generalSetting'

/**
 * 分页组合式函数：管理 page/size/total 并触发加载。
 * 默认每页条数取「通用配置」下发值；页面创建后用户仍可通过 handleSizeChange 覆盖。
 */
export function usePagination(fetch: (page: number, size: number) => Promise<void> | void) {
  const page = ref(1)
  const size = ref(useGeneralSettingStore().pageSize)
  const total = ref(0)

  async function load() {
    await fetch(page.value, size.value)
  }

  function handleSizeChange(val: number) {
    size.value = val
    page.value = 1
    void load()
  }

  function handleCurrentChange(val: number) {
    page.value = val
    void load()
  }

  return { page, size, total, load, handleSizeChange, handleCurrentChange }
}
