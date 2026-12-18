import { describe, expect, it } from 'vitest'
import { gzipSync, gunzipSync } from 'node:zlib'
import { parseEntryIdFromTar } from '@/utils/catalogEntryId'

/** 构造最小合法 tar（512B 头 + 内容 + 填充 + 两个结束块），不依赖外部依赖。 */
function makeTar(files: { name: string; content: string }[]): Uint8Array {
  const encoder = new TextEncoder()
  const blocks: Uint8Array[] = []
  for (const file of files) {
    const data = encoder.encode(file.content)
    const header = new Uint8Array(512)
    header.set(encoder.encode(file.name).subarray(0, 100), 0)
    header.set(encoder.encode(`${data.length.toString(8).padStart(11, '0')}\0`), 124)
    header[156] = 48 // typeflag '0' = regular file
    blocks.push(header, data)
    const padding = (512 - (data.length % 512)) % 512
    if (padding) blocks.push(new Uint8Array(padding))
  }
  blocks.push(new Uint8Array(1024))
  const total = blocks.reduce((n, b) => n + b.length, 0)
  const out = new Uint8Array(total)
  let offset = 0
  for (const block of blocks) {
    out.set(block, offset)
    offset += block.length
  }
  return out
}

describe('从包推断工作台引用 id', () => {
  it('插件优先读 src/index.js 的 export const name（cordis entry id）', () => {
    const tar = makeTar([
      { name: 'package/package.json', content: JSON.stringify({ name: '@dsh/wall-notifier' }) },
      { name: 'package/src/index.js', content: "export const name = 'dsh-wall-notifier'\n" },
    ])
    expect(parseEntryIdFromTar(tar, 'PLUGIN')).toBe('dsh-wall-notifier')
  })

  it('插件没有 index.js 时用 package.json 的 name 并去掉 scope', () => {
    const tar = makeTar([
      { name: 'package/package.json', content: JSON.stringify({ name: '@dsh/voice-review' }) },
    ])
    expect(parseEntryIdFromTar(tar, 'PLUGIN')).toBe('voice-review')
  })

  it('技能取含 SKILL.md 的一级目录名', () => {
    const tar = makeTar([
      { name: 'voice-review/SKILL.md', content: '# Voice Review\n' },
      { name: 'voice-review/assets/rule.md', content: 'rule' },
    ])
    expect(parseEntryIdFromTar(tar, 'SKILL')).toBe('voice-review')
  })

  it('npm pack 的 package/ 前缀不算技能目录名', () => {
    const tar = makeTar([
      { name: 'package/package.json', content: JSON.stringify({ name: 'dsh-demo-skill' }) },
      { name: 'package/demo-skill-usage/SKILL.md', content: '# Demo\n' },
    ])
    expect(parseEntryIdFromTar(tar, 'SKILL')).toBe('demo-skill-usage')
  })

  it('SKILL.md 在包根时回退读 frontmatter 的 name', () => {
    const tar = makeTar([
      { name: 'SKILL.md', content: '---\nname: root-skill\n---\n# Skill\n' },
    ])
    expect(parseEntryIdFromTar(tar, 'SKILL')).toBe('root-skill')
  })

  it('真实 gzip/tar 包能被解析出引用 id', () => {
    const tar = makeTar([
      { name: 'package/package.json', content: JSON.stringify({ name: 'dsh-demo-skill' }) },
      { name: 'package/demo-skill-usage/SKILL.md', content: '# Demo\n' },
    ])
    // 模拟 npm pack 的 .tgz：tar 字节 gzip 压缩后，再解压还原交给解析
    const compressed = gzipSync(tar)
    const restored = new Uint8Array(gunzipSync(compressed))
    expect(parseEntryIdFromTar(restored, 'SKILL')).toBe('demo-skill-usage')
    expect(parseEntryIdFromTar(restored, 'PLUGIN')).toBe('dsh-demo-skill')
  })

  it('识别不到时返回 null，交给用户手填', () => {
    const tar = makeTar([{ name: 'random.txt', content: 'no metadata here' }])
    expect(parseEntryIdFromTar(tar, 'PLUGIN')).toBeNull()
    expect(parseEntryIdFromTar(tar, 'SKILL')).toBeNull()
  })
})
