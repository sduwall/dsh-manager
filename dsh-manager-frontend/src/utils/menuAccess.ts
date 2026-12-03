/**
 * 路由级菜单可见性判断。
 *
 * 菜单是「入口 + 权限」的唯一事实来源：后端 /menus/mine 已经把角色可见、
 * 权限点满足的菜单筛过一遍，前端只需要判断当前路由是否落在这些菜单路径上。
 * 这样即使手输 URL，也不会把没有菜单权限的页面渲染出来。
 *
 * 拉取失败（网络/后端异常）时返回 null，调用方按「不拦截」处理，避免把所有人锁在门外。
 */
import { getMyMenus, type VisibleMenu } from '@/api/rbac'

/** 详情页没有独立菜单，按前缀归属到入口菜单。顺序敏感：更具体的前缀放前面。 */
const DETAIL_ALIASES: Array<{ prefix: string; path: string }> = [
  { prefix: '/feedback/conversations', path: '/feedback/conversations' },
  { prefix: '/feedback/', path: '/feedback' },
  { prefix: '/session/', path: '/online' },
  { prefix: '/capability/detail', path: '/capability' },
]

const CACHE_TTL_MS = 60_000

let cache: { paths: Set<string>; at: number } | null = null
let inflight: Promise<Set<string> | null> | null = null

function collect(tree: VisibleMenu[], into: Set<string>): void {
  for (const node of tree) {
    if (node.routePath) into.add(node.routePath)
    if (node.children?.length) collect(node.children, into)
  }
}

/** 当前用户可见菜单的路由集合；60 秒缓存，减少每次导航的重复请求。 */
export async function loadAllowedMenuPaths(): Promise<Set<string> | null> {
  if (cache && Date.now() - cache.at < CACHE_TTL_MS) return cache.paths
  if (inflight) return inflight
  inflight = getMyMenus()
    .then((tree) => {
      const paths = new Set<string>()
      collect(tree, paths)
      cache = { paths, at: Date.now() }
      return paths
    })
    .catch(() => null)
    .finally(() => {
      inflight = null
    })
  return inflight
}

/** 路由是否可访问；/403 自身永远放行，避免重定向死循环。 */
export function canAccessPath(path: string, allowed: Set<string>): boolean {
  if (path === '/403') return true
  if (allowed.has(path)) return true
  const alias = DETAIL_ALIASES.find((a) => path.startsWith(a.prefix))
  return alias ? allowed.has(alias.path) : false
}

/** 角色/菜单变更后可主动失效缓存（当前没有实时推送，保留给后续使用）。 */
export function resetMenuAccessCache(): void {
  cache = null
}
