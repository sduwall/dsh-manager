/**
 * 「版本修正审核」待办角标的共享状态。
 *
 * 角标原先只靠 MainLayout 里 60s 轮询刷新，导致「审核完 → 切菜单 → 数字还在」，
 * 要等下一轮轮询才消失。把待审数放进 store 后，审核页每次动作成功都能立刻
 * `refresh()`，菜单角标同帧更新；轮询仍保留，用于别人提交的新工单。
 */
import { ref } from 'vue'
import { defineStore } from 'pinia'
import { getPendingCompatFixCount } from '@/api/compatFix'

export const useCompatReviewBadgeStore = defineStore('compatReviewBadge', () => {
  /** 待审核工单数；0 表示不显示角标。 */
  const pending = ref(0)

  /** 立即重新拉取一次；失败静默（角标只是增强信息，不阻断任何操作）。 */
  async function refresh(): Promise<void> {
    try {
      pending.value = await getPendingCompatFixCount()
    } catch {
      /* 保持上一次的值 */
    }
  }

  function reset(): void {
    pending.value = 0
  }

  return { pending, refresh, reset }
})
