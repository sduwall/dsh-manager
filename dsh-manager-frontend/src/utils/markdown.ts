/**
 * 版本更新内容 Markdown 渲染（受控子集，与后端 MarkdownRenderUtil 保持同一套约定）。
 *
 * 支持语法：分节标题（## 新增功能）、无序列表（- / * / +）、有序列表（1.）、
 * 加粗（**text**）、行内代码（`code`）、链接（[text](url)）；其余按纯文本处理，
 * 保证"内容不丢"。
 *
 * 安全策略：**先转义，再按白名单构造标签**（而非先渲染再过滤），
 * 因此 <script>、on* 事件、javascript: 协议不可能进入输出，可安全用于 v-html。
 *
 * 说明：后端同时下发结构化分节（sections）与净化 HTML（contentHtml），
 * 前端默认自行渲染（满足"前端渲染为格式化内容"），渲染异常时回退 contentHtml。
 */
import type { ReleaseSectionKey } from '@/types/api'

export interface ParsedSection {
  key: ReleaseSectionKey
  label: string
  items: string[]
}

/** 分节定义：顺序即展示顺序；未识别的标题归入「其他变动」 */
const SECTION_DEFS: { key: ReleaseSectionKey; label: string; aliases: string[] }[] = [
  {
    key: 'FEATURE',
    label: '新增功能',
    aliases: ['新增功能', '新功能', '特性', '功能', 'features', 'feature', 'new'],
  },
  {
    key: 'FIX',
    label: '修复',
    aliases: ['修复', '问题修复', 'bug修复', 'bug 修复', '缺陷修复', 'fixes', 'fix', 'bugfixes'],
  },
  {
    key: 'OTHER',
    label: '其他变动',
    aliases: ['其他变动', '其他', '其他变更', '变更', '调整', 'others', 'other', 'changes'],
  },
]

const HEADING_RE = /^(#{1,6})\s*(.*)$/
const UL_RE = /^[-*+]\s+(.*)$/
const OL_RE = /^\d+[.)]\s+(.*)$/

/** 标题归一化：去掉 # 与加粗符号、空白，转小写 */
function normalizeHeading(title: string): string {
  return title
    .replace(/^#+\s*/, '')
    .replace(/[*\s]/g, '')
    .toLowerCase()
}

/** 按标题文本匹配分节 key，未命中返回 OTHER */
export function matchSectionKey(title: string): ReleaseSectionKey {
  const normalized = normalizeHeading(title)
  for (const def of SECTION_DEFS) {
    if (def.aliases.some((alias) => alias.replace(/[*\s]/g, '').toLowerCase() === normalized)) {
      return def.key
    }
  }
  return 'OTHER'
}

/**
 * 将 Markdown 原文解析为结构化分节（新增功能 / 修复 / 其他变动）。
 *
 * @param md Markdown 原文
 * @returns 分节列表（按 FEATURE → FIX → OTHER 顺序，空分节不返回）
 */
export function parseReleaseSections(md?: string | null): ParsedSection[] {
  if (!md || !md.trim()) return []

  const buckets = new Map<ReleaseSectionKey, string[]>()
  let current: ReleaseSectionKey = 'OTHER'

  for (const rawLine of md.split(/\r?\n/)) {
    const line = rawLine.trim()
    if (!line) continue

    const heading = HEADING_RE.exec(line)
    if (heading && heading[2].trim()) {
      current = matchSectionKey(heading[2])
      continue
    }

    let item = line
    const ul = UL_RE.exec(line)
    if (ul) {
      item = ul[1].trim()
    } else {
      const ol = OL_RE.exec(line)
      if (ol) item = ol[1].trim()
    }
    if (!item) continue

    const bucket = buckets.get(current)
    if (bucket) bucket.push(item)
    else buckets.set(current, [item])
  }

  const result: ParsedSection[] = []
  for (const def of SECTION_DEFS) {
    const items = buckets.get(def.key)
    if (items && items.length > 0) {
      result.push({ key: def.key, label: def.label, items })
    }
  }
  return result
}

/** HTML 转义（& < > " '） */
export function escapeHtml(text: string): string {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

/** URL 协议白名单：http/https/mailto 与相对路径 */
export function isSafeUrl(url: string): boolean {
  const value = url.trim()
  if (!value) return false
  if (value.startsWith('/') || value.startsWith('#')) return true
  const colon = value.indexOf(':')
  if (colon < 0) return true
  const scheme = value.slice(0, colon).toLowerCase()
  return scheme === 'http' || scheme === 'https' || scheme === 'mailto'
}

/**
 * 从 openIdx（'(' 所在位置）开始查找配对的 ')'，支持嵌套括号。
 *
 * 说明：链接 URL 中可能包含括号（如 `javascript:alert(1)`），
 * 若简单取第一个 ')' 会提前截断，导致危险协议判定失效且残留尾巴字符。
 *
 * @returns 配对 ')' 的下标；未配对返回 -1
 */
function findClosingParen(raw: string, openIdx: number): number {
  let depth = 0
  for (let i = openIdx; i < raw.length; i++) {
    const c = raw[i]
    if (c === '(') {
      depth++
    } else if (c === ')') {
      depth--
      if (depth === 0) return i
    }
  }
  return -1
}

/**
 * 行内语法渲染：加粗 / 行内代码 / 链接，其余字符转义输出。
 */
export function renderInline(raw: string): string {
  if (!raw) return ''
  let out = ''
  let i = 0
  while (i < raw.length) {
    const ch = raw[i]

    // 行内代码：`code`
    if (ch === '`') {
      const end = raw.indexOf('`', i + 1)
      if (end > i + 1) {
        out += `<code>${escapeHtml(raw.slice(i + 1, end))}</code>`
        i = end + 1
        continue
      }
    }

    // 加粗：**text**
    if (ch === '*' && raw[i + 1] === '*') {
      const end = raw.indexOf('**', i + 2)
      if (end > i + 1) {
        out += `<strong>${renderInline(raw.slice(i + 2, end))}</strong>`
        i = end + 2
        continue
      }
    }

    // 链接：[text](url)
    if (ch === '[') {
      const close = raw.indexOf(']', i + 1)
      if (close > i + 1 && raw[close + 1] === '(') {
        const end = findClosingParen(raw, close + 1)
        if (end > close + 2) {
          const text = raw.slice(i + 1, close)
          const url = raw.slice(close + 2, end).trim()
          out += isSafeUrl(url)
            ? `<a href="${escapeHtml(url)}" target="_blank" rel="noopener noreferrer">${renderInline(text)}</a>`
            : renderInline(text)
          i = end + 1
          continue
        }
      }
    }

    out += escapeHtml(ch)
    i++
  }
  return out
}

/**
 * 将 Markdown 原文渲染为安全 HTML（分节标题 + 列表）。
 *
 * @param md Markdown 原文
 * @returns 安全 HTML；无内容返回空串
 */
export function renderMarkdown(md?: string | null): string {
  const sections = parseReleaseSections(md)
  if (sections.length === 0) return ''

  return sections
    .map((section) => {
      const items = section.items.map((item) => `<li>${renderInline(item)}</li>`).join('')
      return `<h3 class="release-section-title">${escapeHtml(section.label)}</h3><ul class="release-section-list">${items}</ul>`
    })
    .join('')
}
