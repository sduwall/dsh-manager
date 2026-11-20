import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

/**
 * 工作台目录契约测试（管控端）。
 *
 * <p>锁住三件事：
 * 1. 前后端字段契约一致（workspaceCode / profileCode / pluginIds / skills）；
 * 2. 工作台与配方职责分离、权限点独立（workspace:manage ≠ recipe:manage）；
 * 3. 「插件白名单为空 = 不裁剪」这一隔离语义在前后端写法一致。
 */
const root = process.cwd()
const read = (p: string) => readFileSync(resolve(root, p), 'utf8')

const api = read('src/api/workspace.ts')
const page = read('src/views/WorkspaceManage.vue')
const router = read('src/router/index.ts')
const layout = read('src/layouts/MainLayout.vue')

const backendRoot = '../dsh-manager-backend'
const beService = read(
  `${backendRoot}/src/main/java/com/dsh/manager/service/workspace/WorkspaceService.java`
)
const beVo = read(
  `${backendRoot}/src/main/java/com/dsh/manager/domain/vo/WorkspaceVO.java`
)
const bePermission = read(
  `${backendRoot}/src/main/java/com/dsh/manager/service/auth/Permission.java`
)
const beCatalog = read(
  `${backendRoot}/src/main/java/com/dsh/manager/controller/capability/WorkspaceCatalogController.java`
)
const beController = read(
  `${backendRoot}/src/main/java/com/dsh/manager/controller/workspace/WorkspaceController.java`
)

describe('工作台目录契约', () => {
  it('前端类型与后端 VO 字段一致', () => {
    for (const field of [
      'workspaceCode',
      'profileCode',
      'pluginIds',
      'skills',
      'sortOrder',
      'status',
    ]) {
      expect(api, `前端缺少字段 ${field}`).toContain(field)
      expect(beVo, `后端 VO 缺少字段 ${field}`).toContain(field)
    }
  })

  it('管理端走 /v1/workspace，客户端只读走 capability 前缀（桌面端白名单内）', () => {
    expect(api).toContain('/v1/workspace/list')
    expect(beController).toContain('/api/v1/workspace')
    // 客户端只读端点必须落在 /api/v1/capability 下，桌面端 cloud_capability_get 才能拉
    expect(beCatalog).toContain('/api/v1/capability/workspace')
    expect(beCatalog).toContain('/list')
  })

  it('workspace:manage 是独立权限点，不与 recipe:manage 混用', () => {
    expect(bePermission).toContain('WORKSPACE_MANAGE = "workspace:manage"')
    expect(beService).toContain('requireConsole(Permission.WORKSPACE_MANAGE)')
    expect(beService).not.toContain('requireConsole(Permission.RECIPE_MANAGE)')
  })

  it('菜单与路由都按 workspace:manage 过滤', () => {
    expect(router).toContain("path: 'workspaces'")
    expect(router).toContain("permission: 'workspace:manage'")
    expect(layout).toContain("path: '/workspaces'")
    expect(layout).toContain("permission: 'workspace:manage'")
  })

  it('插件白名单为空表示不裁剪，前后端都落成空数组而非 null', () => {
    // 后端：null / 空列表都序列化为 "[]"
    expect(beService).toContain('return "[]"')
    // 前端：空列表时展示为「全量启用（不裁剪）」，而不是空白
    expect(page).toContain('全量启用（不裁剪）')
  })

  it('工作台页明确说明共享依赖与隔离关系', () => {
    expect(page).toContain('共享')
    expect(page).toContain('归属 Profile')
    expect(page).toContain('启用插件')
    expect(page).toContain('技能集')
  })
})
