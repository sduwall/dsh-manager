/**
 * 配方广场目录（管控端）· 后端接口契约
 * ------------------------------------------------------------------
 * 路径前缀：/api/v1/recipe（管理端，需 recipe:manage 权限且仅管控端 client）
 * 客户端只读上架项走 /api/v1/capability/recipe/list（见桌面端 marketApi.ts）。
 */
import instance, { get, post, put } from './request'

/** 配方条目（与后端 RecipeVO 对齐）。 */
export interface RecipeItem {
  id: number
  recipeCode: string
  titleZh: string
  titleEn: string
  descZh: string
  descEn: string
  suggestedProfile: string
  bundles: string[]
  sortOrder: number
  status: number
  updateTime?: string
}

/** 管理列表（全状态）。 */
export function listRecipes(): Promise<RecipeItem[]> {
  return get<RecipeItem[]>('/v1/recipe/list')
}

/** 新增。 */
export function createRecipe(payload: Omit<RecipeItem, 'id' | 'updateTime'>): Promise<RecipeItem> {
  return post<RecipeItem>('/v1/recipe', payload)
}

/** 编辑。 */
export function updateRecipe(payload: RecipeItem): Promise<RecipeItem> {
  return put<RecipeItem>('/v1/recipe', payload)
}

/** 删除。 */
export function deleteRecipe(id: number): Promise<void> {
  return instance.delete(`/v1/recipe/${id}`).then(() => undefined)
}
