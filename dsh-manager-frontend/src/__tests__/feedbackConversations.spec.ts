import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

/**
 * 反馈会话页（双 Tab）契约测试：
 * - 路由：/feedback/conversations 必须在 /feedback/:id 之前声明，否则被动态段吞掉；
 * - 菜单：入口带 feedback:manage 权限，与后端接口鉴权一致；
 * - API：三个新接口的路径与后端 Controller 对齐；
 * - 页面：双 Tab（回复流水 + 用户会话）、聊天时间线三态、回复目标选择齐全；
 * - 后端 VO 字段与前端类型一一对应，避免字段漂移导致 UI 空白。
 */
const read = (p: string) => readFileSync(resolve(process.cwd(), p), 'utf-8')
const root = resolve(process.cwd(), '../dsh-manager-backend')
const menuSchema = read('../dsh-oidc-sso/src/main/resources/db/schema.sql')

describe('反馈会话页契约', () => {
  const router = read('src/router/index.ts')
  const layout = read('src/layouts/MainLayout.vue')
  const api = read('src/api/feedback.ts')
  const types = read('src/types/api.ts')
  const page = read('src/views/FeedbackConversations.vue')
  const controller = readFileSync(
    resolve(root, 'src/main/java/com/dsh/manager/controller/feedback/FeedbackController.java'), 'utf-8')

  it('路由声明顺序：conversations 在动态段 :id 之前', () => {
    const convIdx = router.indexOf("path: 'feedback/conversations'")
    const idIdx = router.indexOf("path: 'feedback/:id'")
    expect(convIdx).toBeGreaterThan(-1)
    expect(idIdx).toBeGreaterThan(convIdx)
  })

  it('路由与菜单均带 feedback:manage 权限', () => {
    const routeBlock = router.slice(router.indexOf("name: 'feedback-conversations'") - 60,
      router.indexOf("name: 'feedback-conversations'") + 200)
    expect(routeBlock).toContain("permission: 'feedback:manage'")
    // 菜单动态化后入口由菜单表下发，前端只负责渲染；这里校验菜单登记与图标不回退
    expect(layout).toContain('getMyMenus')
    expect(layout).toContain('ChatLineRound')
    expect(menuSchema).toContain("'/feedback/conversations'")
    expect(menuSchema).toContain("'feedback:manage'")
  })

  it('三个接口路径前后端一致', () => {
    // 前端统一由 FEEDBACK_BASE 派生，后端统一引用 FeedbackApiPaths 常量
    expect(api).toContain('`${FEEDBACK_BASE}/reply-flow`')
    expect(api).toContain('`${FEEDBACK_BASE}/users`')
    expect(api).toContain('/user-timeline?userId=')
    expect(controller).toContain('@PostMapping(FeedbackApiPaths.REPLY_FLOW_PATH)')
    expect(controller).toContain('@PostMapping(FeedbackApiPaths.USERS_PATH)')
    expect(controller).toContain('@PostMapping(FeedbackApiPaths.USER_TIMELINE_PATH)')
  })

  it('用户接口与时间线接口仅管理员可用', () => {
    const usersBlock = controller.slice(
      controller.indexOf('FeedbackApiPaths.USERS_PATH'), controller.indexOf('FeedbackApiPaths.USER_TIMELINE_PATH'))
    const timelineBlock = controller.slice(controller.indexOf('FeedbackApiPaths.USER_TIMELINE_PATH'))
    expect(usersBlock).toContain('FEEDBACK_MANAGE')
    expect(timelineBlock.slice(0, 400)).toContain('FEEDBACK_MANAGE')
  })

  it('页面含双 Tab、聊天三态与回复目标选择', () => {
    expect(page).toContain('label="回复流水" name="flow"')
    expect(page).toContain('label="用户会话" name="conversation"')
    expect(page).toContain("msgClass(msg)")
    expect(page).toContain('conv-system')
    expect(page).toContain('selectedFeedbackId')
    expect(page).toContain('onReplyInConversation')
  })

  it('前端类型字段覆盖后端 VO 的关键字段', () => {
    // 回复流水行
    for (const field of ['feedbackId', 'senderType', 'statusLabel', 'feedbackContent', 'replyCount']) {
      // replyCount 属于用户聚合，分开断言
      if (field === 'replyCount') continue
      expect(types).toContain(field)
    }
    const rowBlock = types.slice(types.indexOf('export interface FeedbackReplyRow'), types.indexOf('export interface FeedbackUserAgg'))
    for (const field of ['id', 'feedbackId', 'senderType', 'content', 'createTime', 'rating', 'status', 'statusLabel', 'userName', 'source']) {
      expect(rowBlock).toContain(field)
    }
    // 用户聚合
    const userBlock = types.slice(types.indexOf('export interface FeedbackUserAgg'), types.indexOf('export interface FeedbackTimelineMessage'))
    for (const field of ['userId', 'userName', 'feedbackCount', 'replyCount', 'lastTime']) {
      expect(userBlock).toContain(field)
    }
    // 时间线消息
    const tlBlock = types.slice(types.indexOf('export interface FeedbackTimelineMessage'))
    for (const field of ['kind', 'id', 'feedbackId', 'senderType', 'content', 'createTime']) {
      expect(tlBlock).toContain(field)
    }
  })

  it('后端 VO 定义了前端依赖的字段', () => {
    const rowVo = readFileSync(resolve(root,
      'src/main/java/com/dsh/manager/domain/vo/FeedbackReplyRowVO.java'), 'utf-8')
    const userVo = readFileSync(resolve(root,
      'src/main/java/com/dsh/manager/domain/vo/FeedbackUserVO.java'), 'utf-8')
    const tlVo = readFileSync(resolve(root,
      'src/main/java/com/dsh/manager/domain/vo/FeedbackTimelineMessageVO.java'), 'utf-8')
    expect(rowVo).toContain('private String statusLabel')
    expect(rowVo).toContain('private String feedbackContent')
    expect(userVo).toContain('private Integer replyCount')
    expect(userVo).toContain('private LocalDateTime lastTime')
    expect(tlVo).toContain('private String kind')
    expect(tlVo).toContain('private Long feedbackId')
  })
})

describe('反馈增强字段契约（类型 / 严重程度 / 模块定位 / 截图）', () => {
  const api = read('src/api/feedback.ts')
  const types = read('src/types/api.ts')
  const list = read('src/views/FeedbackList.vue')
  const detail = read('src/views/FeedbackDetail.vue')
  const dialog = read('src/components/feedback/FeedbackDialog.vue')
  const conv = read('src/views/FeedbackConversations.vue')
  const controller = readFileSync(
    resolve(root, 'src/main/java/com/dsh/manager/controller/feedback/FeedbackController.java'), 'utf-8')
  const submitDto = readFileSync(
    resolve(root, 'src/main/java/com/dsh/manager/domain/dto/FeedbackSubmitRequest.java'), 'utf-8')
  const feedbackVo = readFileSync(
    resolve(root, 'src/main/java/com/dsh/manager/domain/vo/FeedbackVO.java'), 'utf-8')
  const queryCond = readFileSync(
    resolve(root, 'src/main/java/com/dsh/manager/domain/dto/FeedbackQueryCondition.java'), 'utf-8')

  it('后端 DTO/VO/查询条件包含三新字段', () => {
    for (const field of ['feedbackType', 'severity', 'modulePath']) {
      expect(submitDto).toContain(`private String ${field}`)
      expect(queryCond).toContain(`private String ${field}`)
    }
    expect(feedbackVo).toContain('private String feedbackTypeLabel')
    expect(feedbackVo).toContain('private String severityLabel')
    expect(feedbackVo).toContain('List<FeedbackAttachmentVO> attachments')
  })

  it('列表操作列的两个操作按钮对齐（统一 flex 容器控距与对齐）', () => {
    // el-dropdown 自身是 inline-flex 的 div，会打断 Element Plus 的
    // `.el-button + .el-button { margin-left: 12px }` 相邻选择器，
    // 且它与 el-button 的 vertical-align 基准不同（inline-flex vs middle），
    // 直接并列会导致「流转状态」与「详情」贴在一起、基线错位。
    expect(list).toContain('class="feedback-row-actions"')
    expect(list).toContain('.feedback-row-actions {')
    // 两个操作必须同在这个容器内
    const actions = list.slice(list.indexOf('feedback-row-actions'),
      list.indexOf('feedback-row-actions') + 1200)
    expect(actions).toContain('流转状态')
    expect(actions).toContain('详情')
    // flex 容器：gap 控距 + align-items 统一垂直对齐
    const style = list.slice(list.indexOf('.feedback-row-actions {'))
    expect(style.slice(0, 200)).toContain('display: flex')
    expect(style.slice(0, 200)).toContain('align-items: center')
    expect(style.slice(0, 200)).toContain('gap: 12px')
  })

  it('附件上传/下载接口前后端对齐', () => {
    expect(controller).toContain('@PostMapping(FeedbackApiPaths.ATTACHMENT_UPLOAD_PATH)')
    expect(controller).toContain('@GetMapping(FeedbackApiPaths.ATTACHMENT_DOWNLOAD_PATH)')
    expect(api).toContain("fetchFeedbackAttachmentUrl")
    expect(api).toContain('`${FEEDBACK_BASE}/attachment/${attachmentId}`')
  })

  it('前端类型定义与后端一一对应', () => {
    expect(types).toContain('interface FeedbackAttachment')
    expect(types).toContain('feedbackTypeLabel?: string')
    expect(types).toContain('severityLabel?: string')
    expect(types).toContain('modulePath?: string')
    expect(types).toContain('attachments?: FeedbackAttachment[]')
  })

  it('管控端列表/详情/弹窗展示三字段并支持筛选', () => {
    expect(list).toContain('feedbackType')
    expect(list).toContain('severity')
    expect(list).toContain('modulePath')
    expect(list).toContain('FEEDBACK_TYPE_OPTIONS')
    expect(list).toContain('SEVERITY_OPTIONS')
    expect(detail).toContain('feedbackTypeLabel')
    expect(detail).toContain('severityLabel')
    expect(detail).toContain('modulePath')
    expect(detail).toContain('attachment-grid')
    expect(detail).toContain('fetchFeedbackAttachmentUrl')
    expect(dialog).toContain('FEEDBACK_TYPES')
    expect(dialog).toContain('SEVERITIES')
    expect(dialog).toContain('modulePath')
  })

  it('详情页刷新与卸载时回收附件 Object URL', () => {
    expect(detail).toContain('releaseAttachmentUrls')
    expect(detail).toContain('onBeforeUnmount(releaseAttachmentUrls)')
    expect(detail).toContain('URL.revokeObjectURL')
    expect(detail).toContain('attachmentObjectUrls.push(url)')
  })

  it('会话页时间线带出反馈类型/严重程度/模块', () => {
    expect(conv).toContain('msg.feedbackTypeLabel')
    expect(conv).toContain('msg.severityLabel')
    expect(conv).toContain('msg.modulePath')
  })
})
