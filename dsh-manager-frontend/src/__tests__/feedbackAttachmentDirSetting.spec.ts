import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

/**
 * 反馈截图附件存储路径的配置契约：
 * 前端 schema（GENERAL_SCHEMA）↔ 后端常量（FeedbackAttachmentSettings）↔ 种子 SQL
 * 三方必须一致，否则会出现「前端能改、后端读不到」或「后端认了、前端找不到控件」的错位。
 */
const read = (rel: string): string =>
  readFileSync(resolve(process.cwd(), rel), 'utf-8')

const api = read('src/api/generalSetting.ts')
const view = read('src/views/GeneralConfig.vue')
const backendRoot = resolve(process.cwd(), '../dsh-manager-backend')
const settingsJava = readFileSync(
  resolve(backendRoot, 'src/main/java/com/dsh/manager/service/feedback/FeedbackAttachmentSettings.java'),
  'utf-8',
)
const serviceJava = readFileSync(
  resolve(backendRoot, 'src/main/java/com/dsh/manager/service/feedback/FeedbackAttachmentService.java'),
  'utf-8',
)
const generalJava = readFileSync(
  resolve(backendRoot, 'src/main/java/com/dsh/manager/service/config/GeneralSettingService.java'),
  'utf-8',
)
const allTables = readFileSync(resolve(backendRoot, 'external_docs/sql/all_tables.sql'), 'utf-8')

const CODE = 'feedbackAttachmentDir'

describe('反馈附件存储路径配置契约', () => {
  it('前端 schema 注册了该配置项且为文本型', () => {
    expect(api).toContain(`FEEDBACK_ATTACHMENT_DIR_KEY = '${CODE}'`)
    expect(api).toContain('[FEEDBACK_ATTACHMENT_DIR_KEY]: {')
    expect(api).toContain("label: '反馈截图存储路径', valueType: 'text'")
  })

  it('提示文案点明多集群要用共享存储绝对路径', () => {
    const schemaBlock = api.slice(api.indexOf('[FEEDBACK_ATTACHMENT_DIR_KEY]: {'))
    expect(schemaBlock).toContain('共享存储')
    expect(schemaBlock).toContain('绝对路径')
  })

  it('前端放行空值（后端允许回退启动配置）并拦截路径穿越', () => {
    expect(view).toContain('key !== FEEDBACK_ATTACHMENT_DIR_KEY')
    expect(view).toContain('路径穿越')
    expect(view).toContain('连续分隔符')
  })

  it('后端常量类的 code 与前端一致', () => {
    expect(settingsJava).toContain(`SETTING_KEY = "${CODE}"`)
    expect(settingsJava).toContain('BLOCK = "意见反馈"')
    expect(settingsJava).toContain('DEFAULT_VALUE = "./data/feedback-attachments"')
  })

  it('附件服务实时读配置表，而不是只在启动时读一次 yml', () => {
    // 读路径必须走 GeneralSettingService.getRawValue
    expect(serviceJava).toContain('generalSettingService.getRawValue(FeedbackAttachmentSettings.SETTING_KEY)')
    // 每次读写都重新解析路径，改配置后下一次即生效
    expect(serviceJava).toContain('private Path storageRoot()')
    expect(serviceJava).toContain('storageRoot().resolve(relative)')
    // 下载侧先取一次 root，再用 root.resolve 做越界校验；仍保证每次读都重新解析
    expect(serviceJava).toContain('Path root = storageRoot()')
    expect(serviceJava).toContain('root.resolve(attachment.getStoragePath())')
    expect(serviceJava).toContain('file.startsWith(root)')
    // yml 仅作降级兜底
    expect(serviceJava).toContain('fallbackStorageRoot')
  })

  it('通用配置缺行自愈会补种这一行', () => {
    expect(generalJava).toContain('ensureFeedbackAttachmentSetting()')
    expect(generalJava).toContain('FeedbackAttachmentSettings.SETTING_KEY')
    expect(generalJava).toContain('FeedbackAttachmentSettings.BLOCK')
  })

  it('种子 SQL 与 all_tables.sql 都带上了这一行', () => {
    expect(allTables).toContain(`'${CODE}'`)
    expect(allTables).toContain("'意见反馈'")
  })
})
