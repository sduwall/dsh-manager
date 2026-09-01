import { describe, expect, it } from 'vitest'
import { isSafeUrl, matchSectionKey, parseReleaseSections, renderInline, renderMarkdown } from '@/utils/markdown'

const MD = [
  '## 新增功能',
  '- 支持意见反馈提交',
  '- 支持 **版本情况** 展示',
  '',
  '## 修复',
  '- 修复分页条件丢失问题',
  '',
  '## 其他变动',
  '- 轮询间隔调整为 30 秒',
].join('\n')

describe('parseReleaseSections', () => {
  it('三段式按 新增功能 → 修复 → 其他变动 顺序输出', () => {
    const sections = parseReleaseSections(MD)
    expect(sections).toHaveLength(3)
    expect(sections[0]).toMatchObject({ key: 'FEATURE', label: '新增功能' })
    expect(sections[0].items).toEqual(['支持意见反馈提交', '支持 **版本情况** 展示'])
    expect(sections[1]).toMatchObject({ key: 'FIX', label: '修复' })
    expect(sections[2]).toMatchObject({ key: 'OTHER', label: '其他变动' })
  })

  it('英文别名与未识别标题归入其他变动', () => {
    const sections = parseReleaseSections(['## Features', '- a', '## Bugfixes', '- b', '## 随便标题', '- c'].join('\n'))
    expect(sections.map((s) => s.key)).toEqual(['FEATURE', 'FIX', 'OTHER'])
    expect(sections[2].items).toEqual(['c'])
  })

  it('无分节标题的纯列表整体归入其他变动', () => {
    const sections = parseReleaseSections('- a\n* b\n1. c')
    expect(sections).toHaveLength(1)
    expect(sections[0].key).toBe('OTHER')
    expect(sections[0].items).toEqual(['a', 'b', 'c'])
  })

  it('空内容返回空数组', () => {
    expect(parseReleaseSections(undefined)).toEqual([])
    expect(parseReleaseSections('   ')).toEqual([])
  })
})

describe('matchSectionKey', () => {
  it('命中中文与英文别名', () => {
    expect(matchSectionKey('新增功能')).toBe('FEATURE')
    expect(matchSectionKey('Bug 修复')).toBe('FIX')
    expect(matchSectionKey('其他')).toBe('OTHER')
    expect(matchSectionKey('未知分节')).toBe('OTHER')
  })
})

describe('renderInline', () => {
  it('渲染加粗与行内代码', () => {
    expect(renderInline('支持 **版本情况**')).toBe('支持 <strong>版本情况</strong>')
    expect(renderInline('配置 `dsh.release`')).toBe('配置 <code>dsh.release</code>')
  })

  it('链接带安全属性，危险协议退化为文本', () => {
    expect(renderInline('[文档](https://a.com)')).toContain('rel="noopener noreferrer"')
    expect(renderInline('[点我](javascript:alert(1))')).toBe('点我')
    expect(renderInline('[点我](javascript:alert(1))')).not.toContain('href')
  })

  it('转义 HTML 特殊字符', () => {
    expect(renderInline('<script>alert(1)</script>')).toContain('&lt;script&gt;')
    expect(renderInline('<script>alert(1)</script>')).not.toContain('<script>')
  })
})

describe('renderMarkdown', () => {
  it('渲染分节标题与列表', () => {
    const html = renderMarkdown(MD)
    expect(html).toContain('<h3 class="release-section-title">新增功能</h3>')
    expect(html).toContain('<li>修复分页条件丢失问题</li>')
    expect(html).toContain('<strong>版本情况</strong>')
  })

  it('空内容返回空串', () => {
    expect(renderMarkdown(null)).toBe('')
  })
})

describe('isSafeUrl', () => {
  it('仅放行 http/https/mailto 与相对路径', () => {
    expect(isSafeUrl('https://a.com')).toBe(true)
    expect(isSafeUrl('mailto:a@b.com')).toBe(true)
    expect(isSafeUrl('/settings')).toBe(true)
    expect(isSafeUrl('javascript:alert(1)')).toBe(false)
    expect(isSafeUrl('data:text/html;base64,x')).toBe(false)
  })
})
