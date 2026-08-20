import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import StatusTag from '@/components/StatusTag.vue'

describe('StatusTag', () => {
  it('ONLINE 显示"在线"且为 success 类型', () => {
    const wrapper = mount(StatusTag, { props: { status: 'ONLINE' } })
    expect(wrapper.text()).toContain('在线')
    expect(wrapper.classes()).toContain('el-tag--success')
  })

  it('CLOSED 显示"已关闭"且为 info 类型', () => {
    const wrapper = mount(StatusTag, { props: { status: 'CLOSED' } })
    expect(wrapper.text()).toContain('已关闭')
    expect(wrapper.classes()).toContain('el-tag--info')
  })

  it('TIMEOUT 显示"超时"且为 danger 类型', () => {
    const wrapper = mount(StatusTag, { props: { status: 'TIMEOUT' } })
    expect(wrapper.text()).toContain('超时')
    expect(wrapper.classes()).toContain('el-tag--danger')
  })
})
