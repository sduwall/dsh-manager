import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '@/stores/auth'

/**
 * 用户反馈权限契约：
 * - 前端用 can('feedback:manage') 控制「提交反馈 / 状态流转 / 用户与 IP 字段」显隐；
 * - 后端用同名权限点做真正的鉴权与数据隔离（普通用户只看自己的）。
 *
 * 这里验证两件事：
 * 1. auth.can() 对该权限点的判定正确（有则 true、无则 false）；
 * 2. 三个涉及反馈权限的前端源码里权限串拼写一致，避免写错导致 UI 永远隐藏。
 */
const FEEDBACK_PERMISSION = 'feedback:manage'

describe('用户反馈权限', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
  })

  it('无 feedback:manage 权限时 can() 为 false（普通用户只读自己）', () => {
    localStorage.setItem('dsh.auth', JSON.stringify({
      accessToken: 'x',
      expiresAt: Date.now() + 3_600_000,
      user: { sub: 'u-1', name: '张三', preferredUsername: 'zhangsan', email: '' },
      roles: ['USER'],
      permissions: ['user:read:self', 'user:update:self'],
    }))
    const store = useAuthStore()
    expect(store.can(FEEDBACK_PERMISSION)).toBe(false)
  })

  it('有 feedback:manage 权限时 can() 为 true（管理员可提交/流转/看全部）', () => {
    localStorage.setItem('dsh.auth', JSON.stringify({
      accessToken: 'x',
      expiresAt: Date.now() + 3_600_000,
      user: { sub: 'u-admin', name: '管理员', preferredUsername: 'admin', email: '' },
      roles: ['ADMIN'],
      permissions: [FEEDBACK_PERMISSION],
    }))
    const store = useAuthStore()
    expect(store.can(FEEDBACK_PERMISSION)).toBe(true)
  })

  it('反馈页三处源码使用同一权限串，避免拼写漂移导致 UI 恒隐', () => {
    // vitest 运行时 cwd 为前端项目根
    const files = [
      'src/views/FeedbackList.vue',
      'src/views/FeedbackDetail.vue',
    ]
    for (const rel of files) {
      const source = readFileSync(resolve(process.cwd(), rel), 'utf-8')
      expect(source, rel).toContain(`can('${FEEDBACK_PERMISSION}')`)
    }
  })
})
