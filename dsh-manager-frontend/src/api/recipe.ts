/**
 * 配方广场目录（管控端）· 后端接口契约
 * ------------------------------------------------------------------
 * 路径前缀：/api/v1/recipe（仅管控端 client）。
 * 列表按配方授权过滤后返回：每条带 canManage / canUse，只有使用权的人进来是只读。
 * 权限口径：全局 recipe:manage / recipe:use / ADMIN 角色、该配方的 MANAGE/USE 授权行、
 * 以及「该配方建议 profile 下任一工作台的管理/使用权」的继承。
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
  /** 插件安装规格（管控端按类型分开维护）。 */
  plugins?: string[]
  /** 技能安装规格（管控端按类型分开维护）。 */
  skills?: string[]
  /**
   * 适用 dsh 版本区间（如 `>=0.2.0-rc.2 <0.2.1`）；`*`/空 = 不限制。
   * 保存前与所列插件/技能各自要求的区间做交集，冲突当场提示。
   */
  dshVersionRange?: string
  sortOrder: number
  status: number
  updateTime?: string
  /** 可管理该配方的全局角色编码。 */
  manageRoles?: string[]
  /** 可使用该配方的全局角色编码。 */
  useRoles?: string[]
  /** 可管理该配方的用户 sub。 */
  manageUsers?: string[]
  /** 可使用该配方的用户 sub。 */
  useUsers?: string[]
  /** 当前登录身份对该配方的有效权限（后端算好，前端不自行推断）。 */
  canManage?: boolean
  canUse?: boolean
}

/**
 * 授权编辑器候选：与配方相关的角色 + 全局用户。
 *
 * 角色候选由后端收窄：只给持 recipe:manage / recipe:use 的角色，以及已被授过配方的角色，
 * 避免在下拉里误选发版、系统配置、菜单占位等无关角色。
 */
export interface RecipeOptions {
  roles: Array<{ roleCode: string; roleName: string }>
  users: Array<{ sub: string; username: string; displayName: string }>
}

/** 管理列表：当前身份可管理或可使用的配方（全状态）。 */
export function listRecipes(): Promise<RecipeItem[]> {
  return get<RecipeItem[]>('/v1/recipe/list')
}

/** 授权编辑器候选。 */
export function listRecipeOptions(): Promise<RecipeOptions> {
  return get<RecipeOptions>('/v1/recipe/options')
}

/** 新增（含授权主体）。 */
export function createRecipe(
  payload: Omit<RecipeItem, 'id' | 'updateTime' | 'canManage' | 'canUse'>,
): Promise<RecipeItem> {
  return post<RecipeItem>('/v1/recipe', payload)
}

/** 编辑（含授权主体：后端按「先删后插」整组重建）。 */
export function updateRecipe(payload: RecipeItem): Promise<RecipeItem> {
  return put<RecipeItem>('/v1/recipe', payload)
}

/** 删除。 */
export function deleteRecipe(id: number): Promise<void> {
  return instance.delete(`/v1/recipe/${id}`).then(() => undefined)
}
