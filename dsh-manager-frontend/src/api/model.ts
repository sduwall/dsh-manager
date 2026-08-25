/**
 * 模型管理接口（/api/v1/client/model，删除为服务端 is_enabled 逻辑删除）。
 *
 * 统一使用 POST，操作类型体现在 URL 路径上（list/create/update/delete）。
 */
import { post } from './request'
import type { EffectivePeriod, ModelInfo, PageResult } from '@/types/api'

export interface ModelQueryParams {
  page?: number
  size?: number
  displayModelId?: string
  realModelId?: string
  modelType?: string
}

export interface ModelSavePayload {
  displayModelId: string
  realModelId: string
  modelType?: string
  effectivePeriods?: EffectivePeriod[]
  remark?: string
}

/** 模型列表（分页） */
export function listModels(params: ModelQueryParams): Promise<PageResult<ModelInfo>> {
  return post<PageResult<ModelInfo>>('/v1/client/model/list', params)
}

/** 新增模型 */
export function createModel(payload: ModelSavePayload): Promise<ModelInfo> {
  return post<ModelInfo>('/v1/client/model/create', payload)
}

/** 编辑模型 */
export function updateModel(id: number, payload: ModelSavePayload): Promise<ModelInfo> {
  return post<ModelInfo>(`/v1/client/model/update/${id}`, payload)
}

/** 逻辑删除模型 */
export function deleteModel(id: number): Promise<void> {
  return post<void>(`/v1/client/model/delete/${id}`)
}
