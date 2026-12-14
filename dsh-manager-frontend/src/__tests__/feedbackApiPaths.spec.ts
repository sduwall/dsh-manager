import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

/**
 * 反馈接口路径的跨端一致性契约。
 *
 * 背景：反馈接口被三端同时消费，此前路径以字面量散落在
 *   - 后端 FeedbackController 的注解 + FeedbackService/FeedbackAttachmentService 的 URL 拼接
 *   - 管控端前端 api/feedback.ts
 *   - 桌面客户端 Rust cloud.rs
 * 任何一端改前缀都会静默失配，且编译期发现不了。本测试把三方常量拉到一起比对，
 * 让「改了一端忘了另一端」在 CI 就红。
 *
 * 路径形态差异是刻意的：
 *   - 后端 / Rust：完整路径（含 /api），因为 Rust 直连服务端；
 *   - 管控端前端：相对 axios baseURL 的路径（不含 /api），因为 baseURL 已是 /api。
 * 因此前端常量应等于后端常量去掉 /api 前缀。
 */
const read = (rel: string): string => readFileSync(resolve(process.cwd(), rel), 'utf-8')

const api = read('src/api/feedback.ts')
const backendRoot = resolve(process.cwd(), '../dsh-manager-backend')
const pathsJava = readFileSync(
  resolve(backendRoot, 'src/main/java/com/dsh/manager/service/feedback/FeedbackApiPaths.java'),
  'utf-8',
)
const controllerJava = readFileSync(
  resolve(backendRoot, 'src/main/java/com/dsh/manager/controller/feedback/FeedbackController.java'),
  'utf-8',
)
const serviceJava = readFileSync(
  resolve(backendRoot, 'src/main/java/com/dsh/manager/service/feedback/FeedbackService.java'),
  'utf-8',
)
const attachJava = readFileSync(
  resolve(backendRoot, 'src/main/java/com/dsh/manager/service/feedback/FeedbackAttachmentService.java'),
  'utf-8',
)
const rustCloud = readFileSync(
  resolve(process.cwd(), '../../wall-deepseek-harness-desk/src-tauri/src/cloud.rs'),
  'utf-8',
)

/** 从 Java 常量类里取出 BASE 的字面量值。 */
const backendBase = pathsJava.match(/String BASE = "([^"]+)"/)?.[1]

/** 从 Rust 里取出 FEEDBACK_API 的字面量值。 */
const rustBase = rustCloud.match(/const FEEDBACK_API: &str = "([^"]+)"/)?.[1]

/** 从 TS 里取出 FEEDBACK_BASE 的字面量值。 */
const frontendBase = api.match(/FEEDBACK_BASE = '([^']+)'/)?.[1]

describe('反馈接口路径跨端一致性', () => {
  it('三端根路径常量都能解析出来', () => {
    expect(backendBase).toBeDefined()
    expect(rustBase).toBeDefined()
    expect(frontendBase).toBeDefined()
  })

  it('后端与 Rust 的根路径完全一致', () => {
    expect(rustBase).toBe(backendBase)
  })

  it('前端根路径等于后端根路径去掉 /api 前缀（axios baseURL 已含 /api）', () => {
    expect(frontendBase).toBe((backendBase as string).replace(/^\/api/, ''))
  })

  it('后端 Controller 不再出现路径字面量，全部引用常量类', () => {
    expect(controllerJava).toContain('@RequestMapping(FeedbackApiPaths.BASE)')
    expect(controllerJava).not.toMatch(/@(Post|Get)Mapping\("\//)
    // 端点注解引用常量而非字面量
    expect(controllerJava).toContain('@PostMapping(FeedbackApiPaths.SUBMIT_PATH)')
    expect(controllerJava).toContain('@GetMapping(FeedbackApiPaths.ATTACHMENT_DOWNLOAD_PATH)')
  })

  it('服务端拼附件 URL 时用常量方法，不写死路径', () => {
    expect(serviceJava).toContain('FeedbackApiPaths.attachmentUrl(entity.getId())')
    expect(attachJava).toContain('FeedbackApiPaths.attachmentUrl(entity.getId())')
    expect(serviceJava).not.toContain('"/api/v1/client/feedback')
    expect(attachJava).not.toContain('"/api/v1/client/feedback')
  })

  it('前端 api 层不再出现路径字面量，全部由 FEEDBACK_BASE 派生', () => {
    expect(api).not.toMatch(/['"`]\/v1\/client\/feedback\//)
    expect(api).toContain('`${FEEDBACK_BASE}/submit`')
    expect(api).toContain('`${FEEDBACK_BASE}/attachment/${attachmentId}`')
  })

  it('Rust 侧不再出现路径字面量，全部由 FEEDBACK_API 派生', () => {
    // 只允许常量定义处出现一次
    const occurrences = rustCloud.match(/"\/api\/v1\/client\/feedback/g) ?? []
    expect(occurrences).toHaveLength(1)
    expect(rustCloud).toContain('{FEEDBACK_API}/submit')
    expect(rustCloud).toContain('{FEEDBACK_API}/attachment/upload/{feedback_id}')
    expect(rustCloud).toContain('{FEEDBACK_API}/attachment/{}')
  })

  it('后端常量类覆盖了全部反馈端点', () => {
    // 方法级相对片段（拼在类级 BASE 之后，不能再带 /api）
    for (const key of [
      'SUBMIT_PATH', 'LIST_PATH', 'DETAIL_PATH', 'SUMMARY_PATH', 'STATUS_PATH',
      'REPLY_PATH', 'FOLLOWUP_PATH', 'REPLY_FLOW_PATH', 'USERS_PATH',
      'USER_TIMELINE_PATH', 'ATTACHMENT_UPLOAD_PATH', 'ATTACHMENT_DOWNLOAD_PATH',
    ]) {
      expect(pathsJava).toContain(`String ${key} = "/`)
    }
    // 完整绝对路径
    for (const key of [
      'SUBMIT', 'LIST', 'DETAIL', 'SUMMARY', 'STATUS', 'REPLY', 'FOLLOWUP',
      'REPLY_FLOW', 'USERS', 'USER_TIMELINE', 'ATTACHMENT_UPLOAD', 'ATTACHMENT_DOWNLOAD',
    ]) {
      expect(pathsJava).toContain(`String ${key} = CLIENT_BASE + `)
    }
    expect(pathsJava).toContain('String ATTACHMENT_URL_PREFIX = CLIENT_BASE + "/attachment/"')
    expect(pathsJava).toContain('public static String attachmentUrl(Long attachmentId)')
  })

  it('方法级映射用相对片段，不会与类级 BASE 重复拼接', () => {
    // 类级是 BASE，方法级必须是相对片段；若方法级也用完整路径会被拼两次
    expect(controllerJava).toContain('@RequestMapping(FeedbackApiPaths.BASE)')
    for (const key of [
      'SUBMIT_PATH', 'LIST_PATH', 'DETAIL_PATH', 'REPLY_FLOW_PATH', 'USERS_PATH',
      'USER_TIMELINE_PATH', 'ATTACHMENT_UPLOAD_PATH', 'ATTACHMENT_DOWNLOAD_PATH',
    ]) {
      expect(controllerJava).toContain(`FeedbackApiPaths.${key})`)
    }
    // 方法级注解不得引用完整路径常量（会重复 /api/v1/client/feedback）
    expect(controllerJava).not.toMatch(/Mapping\(FeedbackApiPaths\.(SUBMIT|LIST|DETAIL|REPLY_FLOW|USERS|USER_TIMELINE|ATTACHMENT_UPLOAD|ATTACHMENT_DOWNLOAD)\)/)
  })
})
