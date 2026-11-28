/**
 * 意见反馈接口。
 *
 * 提交接口幂等（fingerprint）＋限流（42901）；评分 1~5 必填，其余选填。
 *
 * 路径约定：本文件的 {@link FEEDBACK_BASE} 是**相对 baseURL** 的路径（不含 {@code /api}），
 * 因为 axios 实例的 baseURL 已是 {@code /api}（见 api/request.ts）。
 * 服务端侧的完整路径常量在 {@code FeedbackApiPaths.BASE}，桌面客户端 Rust 用完整路径；
 * 三方由跨端契约测试（frontend/src/__tests__/feedbackApiPaths.spec.ts）校验一致。
 */
import axiosInstance from './request'
import { post } from './request'
import type {
  FeedbackItem,
  FeedbackReply,
  FeedbackReplyRow,
  FeedbackTimelineMessage,
  FeedbackUserAgg,
  FeedbackPayload,
  FeedbackQueryParams,
  FeedbackStatus,
  FeedbackSubmitResult,
  FeedbackSummary,
  PageResult,
} from '@/types/api'

/**
 * 反馈模块根路径（相对 axios baseURL，即不含 /api）。
 * 所有反馈端点都从这里派生，避免路径字面量散落各处。
 */
export const FEEDBACK_BASE = '/v1/client/feedback'

/** 提交反馈 */
export function submitFeedback(payload: FeedbackPayload): Promise<FeedbackSubmitResult> {
  return post<FeedbackSubmitResult>(`${FEEDBACK_BASE}/submit`, payload)
}

/** 反馈列表（管理端分页查询） */
export function listFeedbacks(params: FeedbackQueryParams): Promise<PageResult<FeedbackItem>> {
  return post<PageResult<FeedbackItem>>(`${FEEDBACK_BASE}/list`, params)
}

/** 反馈详情 */
export function getFeedback(id: number): Promise<FeedbackItem> {
  return post<FeedbackItem>(`${FEEDBACK_BASE}/detail/${id}`)
}

/** 反馈统计概览（统计范围与列表筛选条件一致） */
export function getFeedbackSummary(params: FeedbackQueryParams): Promise<FeedbackSummary> {
  return post<FeedbackSummary>(`${FEEDBACK_BASE}/summary`, params)
}

/** 处理状态流转 */
export function updateFeedbackStatus(id: number, status: FeedbackStatus): Promise<FeedbackItem> {
  return post<FeedbackItem>(`${FEEDBACK_BASE}/status/${id}`, { status })
}

/** 管理员回复（真实反馈内容） */
export function replyFeedback(id: number, content: string): Promise<FeedbackReply> {
  return post<FeedbackReply>(`${FEEDBACK_BASE}/reply/${id}`, { content })
}

/** 用户追评 */
export function followupFeedback(id: number, content: string): Promise<FeedbackReply> {
  return post<FeedbackReply>(`${FEEDBACK_BASE}/followup/${id}`, { content })
}

/** 回复流水（反馈会话页 tab1） */
export function listReplyFlow(params: FeedbackQueryParams): Promise<PageResult<FeedbackReplyRow>> {
  return post<PageResult<FeedbackReplyRow>>(`${FEEDBACK_BASE}/reply-flow`, params)
}

/** 用户聚合列表（反馈会话页 tab2 左侧） */
export function listFeedbackUsers(params: FeedbackQueryParams): Promise<PageResult<FeedbackUserAgg>> {
  return post<PageResult<FeedbackUserAgg>>(`${FEEDBACK_BASE}/users`, params)
}

/** 单用户会话时间线（反馈会话页 tab2 右侧） */
export function getUserTimeline(userId: string): Promise<FeedbackTimelineMessage[]> {
  return post<FeedbackTimelineMessage[]>(
    `${FEEDBACK_BASE}/user-timeline?userId=${encodeURIComponent(userId)}`)
}

/**
 * 下载反馈截图（Bearer 鉴权走拦截器），返回可用于 <img src> 的 object URL。
 *
 * 注意：这里用附件 id 自行拼路径，而不是用服务端返回的 attachment.url ——
 * 后者带 /api 前缀（给直连的客户端用），在本文件里拼会变成 /api/api/...。
 */
export async function fetchFeedbackAttachmentUrl(attachmentId: number): Promise<string> {
  const resp = await axiosInstance.get(`${FEEDBACK_BASE}/attachment/${attachmentId}`, {
    responseType: 'blob',
  })
  return URL.createObjectURL(resp.data as Blob)
}
