/**
 * 从上传的 .tgz 包里推断「工作台引用 id」。
 *
 * - 插件：优先 src/index.js 的 `export const name = '...'`（cordis entry id），
 *   其次 package.json 的 name（@scope/name 去掉 scope）。
 * - 技能：含 SKILL.md 的一级目录名；SKILL.md 在包根时退化读 frontmatter 的 name。
 *
 * 只做「建议值」，用户可改；不写回任何服务端状态。
 */
export type EntryIdCapType = 'PLUGIN' | 'SKILL'

const BLOCK = 512

function ascii(bytes: Uint8Array, start: number, end: number): string {
  let out = ''
  for (let i = start; i < end && i < bytes.length; i++) {
    if (bytes[i] === 0) break
    out += String.fromCharCode(bytes[i])
  }
  return out.trim()
}

function tarFileName(header: Uint8Array): string {
  const name = ascii(header, 0, 100)
  const prefix = ascii(header, 345, 500)
  return prefix ? `${prefix}/${name}` : name
}

function tarFileSize(header: Uint8Array): number {
  const raw = ascii(header, 124, 136)
  const size = parseInt(raw, 8)
  return Number.isFinite(size) && size >= 0 ? size : 0
}

function tarIsFile(header: Uint8Array): boolean {
  const flag = header[156] === 0 ? '0' : String.fromCharCode(header[156])
  return flag === '0' || flag === '7'
}

interface TarFile {
  name: string
  text: string
}

function readTarFiles(tar: Uint8Array): TarFile[] {
  const files: TarFile[] = []
  const decoder = new TextDecoder()
  let offset = 0
  while (offset + BLOCK <= tar.length) {
    const header = tar.subarray(offset, offset + BLOCK)
    // 两个全零块表示归档结束
    if (header.every((b) => b === 0)) break
    const name = tarFileName(header)
    const size = tarFileSize(header)
    if (!name) break
    if (tarIsFile(header) && size > 0 && size <= 4 * 1024 * 1024) {
      const start = offset + BLOCK
      const end = Math.min(start + size, tar.length)
      files.push({ name, text: decoder.decode(tar.subarray(start, end)) })
    }
    offset += BLOCK + Math.ceil(size / BLOCK) * BLOCK
  }
  return files
}

/** 解析tar字节，返回建议的 entryId；识别不到返回 null。 */
export function parseEntryIdFromTar(tar: Uint8Array, capType: EntryIdCapType): string | null {
  const files = readTarFiles(tar)

  if (capType === 'SKILL') {
    const skill = files.find((f) => /(^|\/)SKILL\.md$/i.test(f.name))
    if (!skill) return null
    const parts = skill.name.split('/').filter(Boolean)
    // npm pack 的 tgz 统一带一层 package/，真正的技能目录在它下面
    if (parts[0] === 'package') {
      if (parts.length > 2) return parts[1]
    } else if (parts.length > 1) {
      return parts[0]
    }
    const frontmatter = skill.text.match(/^---\r?\n([\s\S]*?)\r?\n---/)
    const name = frontmatter?.[1].match(/^name\s*:\s*["']?([^\s"']+)/m)?.[1]
    return name?.trim() || null
  }

  const index = files.find((f) => /(^|\/)src\/index\.(js|ts|mjs)$/.test(f.name))
  const declared = index?.text.match(/export\s+const\s+name\s*=\s*["']([^"']+)["']/)?.[1]
  if (declared?.trim()) return declared.trim()

  const pkg = files.find((f) => /(^|\/)package\.json$/i.test(f.name))
  if (pkg) {
    try {
      const parsed = JSON.parse(pkg.text) as { name?: unknown }
      const name = typeof parsed.name === 'string' ? parsed.name.trim() : ''
      if (!name) return null
      // scoped 包（@scope/name）取 scope 之后的包名
      return name.startsWith('@') ? (name.split('/').slice(1).join('/') || null) : name
    } catch {
      return null
    }
  }
  return null
}

/** 读上传的 .tgz 并推断 entryId；浏览器不支持 gzip 流时抛错让 UI 提示手动填写。 */
export async function detectEntryIdFromTgz(file: File, capType: EntryIdCapType): Promise<string | null> {
  const DecompressionStreamCtor = (globalThis as unknown as {
    DecompressionStream?: new (format: 'gzip') => TransformStream<Uint8Array, Uint8Array>
  }).DecompressionStream
  if (!DecompressionStreamCtor) throw new Error('当前浏览器不支持自动识别，请手动填写')
  const stream = file.stream().pipeThrough(new DecompressionStreamCtor('gzip'))
  const buffer = await new Response(stream).arrayBuffer()
  return parseEntryIdFromTar(new Uint8Array(buffer), capType)
}
