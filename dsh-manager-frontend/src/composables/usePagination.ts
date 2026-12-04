import { computed, ref } from 'vue'
import { useGeneralSettingStore } from '@/stores/generalSetting'

/**
 * 每页条数候选：直接取「通用配置 · 每页候选行数」。
 * 管理员在那里加了新档位（如 30），各列表页的「每页条数」下拉立刻多一项。
 */
export function usePageSizeOptions() {
  const store = useGeneralSettingStore()
  return computed(() => store.pageSizeOptions)
}

/**
 * 分页组合式函数：管理 page/size/total 并触发加载。
 * 默认每页条数取「每页候选行数」的第一项；页面创建后用户仍可通过 handleSizeChange 覆盖。
 */
export function usePagination(fetch: (page: number, size: number) => Promise<void> | void) {
  const page = ref(1)
  const store = useGeneralSettingStore()
  const size = ref(store.pageSize)
  /** 每页候选行数，直接绑到 el-pagination 的 :page-sizes */
  const pageSizes = store.pageSizeOptions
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

  return { page, size, total, pageSizes, load, handleSizeChange, handleCurrentChange }
}
