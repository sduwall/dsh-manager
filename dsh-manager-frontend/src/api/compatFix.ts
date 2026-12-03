/**
 * 版本修正工单 · 前端契约
 * ------------------------------------------------------------------
 * 客户端 install 被 dsh 以「incompatible with dsh x.y.z」拒绝后，会上报本工单；
 * 管控端生成建议改法，**必须管理员批准才会改数据**（批准 = 立即生效）。
 *
 * 状态机：PENDING → APPROVED → APPLIED；APPROVED → APPLY_FAILED →(重试)→ APPLIED；
 *         PENDING → REJECTED / WITHDRAWN / EXPIRED。
 */
import { get, post } from './request'

export type CompatFixStatus =
  | 'PENDING'
  | 'APPROVED'
  | 'APPLIED'
  | 'APPLY_FAILED'
  | 'REJECTED'
  | 'WITHDRAWN'
  | 'EXPIRED'

export interface CompatFixIssue {
  spec?: string
  requiredRange?: string
  targetRange?: string
  errorMessage?: string
}

export interface CompatFixPatch {
  fromSpec?: string
  toSpec?: string
}

export interface CompatFixProposal {
  assetPatches: CompatFixPatch[]
  targetRange?: string
  note?: string
}

export interface CompatFixItem {
  id: number
  status: CompatFixStatus
  statusLabel: string
  targetType: 'RECIPE' | 'WORKSPACE'
  targetCode: string
  profileCode?: string
  clientId?: string
  clientUser?: string
  runtimeVersion: string
  issues: CompatFixIssue[]
  proposal: CompatFixProposal
  appliedSummary?: string
  reportCount?: number
  /** 受影响设备数：多台客户端撞到同一问题时工单自动合并，这里累加 distinct 设备。 */
  affectedClients?: number
  /** 各设备上报明细；仅详情接口返回。 */
  reporters?: CompatFixReporter[]
  reviewerName?: string
  reviewComment?: string
  reviewTime?: string
  applyTime?: string
  expireTime?: string
  createTime?: string
  updateTime?: string
  events?: Array<{
    fromStatus?: string
    toStatus: string
    actorType: string
    actorName?: string
    comment?: string
    createTime?: string
  }>
}

export interface CompatFixReporter {
  clientId: string
  clientUser?: string
  profileCode?: string
  reportCount?: number
  firstReportTime?: string
  lastReportTime?: string
  lastError?: string
}

export function listCompatFixes(params: {
  status?: string
  targetType?: string
  keyword?: string
  limit?: number
}): Promise<CompatFixItem[]> {
  return get<CompatFixItem[]>('/v1/compat/fix-request/list', { params })
}

/** 待审核工单数：侧栏「版本修正审核」的红色角标。 */
export function getPendingCompatFixCount(): Promise<number> {
  return get<number>('/v1/compat/fix-request/pending-count')
}

export function getCompatFix(id: number): Promise<CompatFixItem> {
  return get<CompatFixItem>(`/v1/compat/fix-request/${id}`)
}

/** 批准（立即生效）或驳回（不改数据）。proposal 可选：审核人可先修订建议。 */
export function reviewCompatFix(
  id: number,
  payload: { action: 'APPROVE' | 'REJECT'; comment?: string; proposal?: CompatFixProposal }
): Promise<CompatFixItem> {
  return post<CompatFixItem>(`/v1/compat/fix-request/${id}/review`, payload)
}

/** 生效失败后重试（不改审批人）。 */
export function retryCompatFix(id: number): Promise<CompatFixItem> {
  return post<CompatFixItem>(`/v1/compat/fix-request/${id}/apply`)
}
