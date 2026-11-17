import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import StatusTag from '@/components/StatusTag.vue'

// el-tag 根节点是 transition（测试环境会 stub），故断言内部真实 tag 元素的 class
function tagClasses(wrapper: ReturnType<typeof mount>): string[] {
  return Array.from(wrapper.get('span.el-tag').classes())
}

describe('StatusTag', () => {
  it('ONLINE 显示"在线"且为 success 类型', () => {
    const wrapper = mount(StatusTag, { props: { status: 'ONLINE' } })
    expect(wrapper.text()).toContain('在线')
    expect(tagClasses(wrapper)).toContain('el-tag--success')
  })

  it('CLOSED 显示"已关闭"且为 info 类型', () => {
    const wrapper = mount(StatusTag, { props: { status: 'CLOSED' } })
    expect(wrapper.text()).toContain('已关闭')
    expect(tagClasses(wrapper)).toContain('el-tag--info')
  })

  it('TIMEOUT 显示"超时"且为 danger 类型', () => {
    const wrapper = mount(StatusTag, { props: { status: 'TIMEOUT' } })
    expect(wrapper.text()).toContain('超时')
    expect(tagClasses(wrapper)).toContain('el-tag--danger')
  })

  it('SUPERSEDED 显示"已接续"且为 warning 类型（与异常超时区分）', () => {
    const wrapper = mount(StatusTag, { props: { status: 'SUPERSEDED' } })
    expect(wrapper.text()).toContain('已接续')
    expect(tagClasses(wrapper)).toContain('el-tag--warning')
    expect(tagClasses(wrapper)).not.toContain('el-tag--danger')
  })
})
