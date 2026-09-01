/**
 * 意见反馈接口（/api/v1/client/feedback）。
 *
 * 提交接口幂等（fingerprint）＋限流（42901）；评分 1~5 必填，其余选填。
 */
import { post } from './request'
import type {
  FeedbackItem,
  FeedbackPayload,
  FeedbackQueryParams,
  FeedbackSubmitResult,
  PageResult,
} from '@/types/api'

/** 提交反馈 */
export function submitFeedback(payload: FeedbackPayload): Promise<FeedbackSubmitResult> {
  return post<FeedbackSubmitResult>('/v1/client/feedback/submit', payload)
}

/** 反馈列表（管理端分页查询） */
export function listFeedbacks(params: FeedbackQueryParams): Promise<PageResult<FeedbackItem>> {
  return post<PageResult<FeedbackItem>>('/v1/client/feedback/list', params)
}
