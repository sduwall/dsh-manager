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
      'iconBase64',
      'manageRoles',
      'useRoles',
      'manageUsers',
      'useUsers',
      'canManage',
      'canUse',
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

  it('工作台页面对使用授权用户开放，菜单/路由不再设 workspace:manage 门槛', () => {
    expect(router).toContain("path: 'workspaces'")
    expect(router).not.toMatch(/path: 'workspaces'[\s\S]{0,200}permission: 'workspace:manage'/)
    expect(layout).toContain("path: '/workspaces'")
    expect(page).toContain('只读（有使用权限）')
  })

  it('工作台授权：管理隐含使用，后端按 sub/roles 过滤且默认拒绝', () => {
    const beAcl = read(
      `${backendRoot}/src/main/java/com/dsh/manager/service/workspace/WorkspaceAcl.java`
    )
    expect(beAcl).toContain('boolean canManage(OidcPrincipal principal, Collection<WorkspaceGrant> grants)')
    expect(beAcl).toContain('boolean canUse(OidcPrincipal principal, Collection<WorkspaceGrant> grants)')
    // 授权存关系表，不再塞进工作台表 JSON 列
    expect(beService).toContain('loadGrantsForIdentity')
    expect(beService).toContain('workspaceGrantMapper')
    expect(beService).not.toContain('setManageRolesJson')
    expect(page).toContain('管理角色')
    expect(page).toContain('使用用户')
  })

  it('工作台授权存关系表：一条授权一行，带唯一索引与主体查询索引', () => {
    const migration = read(
      `${backendRoot}/src/main/resources/db/V29__workspace_icon_and_acl.sql`
    )
    expect(migration).toContain('CREATE TABLE IF NOT EXISTS `tbl_workspace_grant`')
    expect(migration).toContain('UNIQUE KEY `uk_grant`')
    expect(migration).toContain('KEY `idx_lookup`')
    expect(migration).toContain('DROP COLUMN manage_users_json')
    expect(migration).not.toContain('ADD COLUMN manage_users_json')
  })

  it('图标上传走独立接口，后端归一化为 64x64 PNG', () => {
    expect(api).toContain('/v1/workspace/icon')
    expect(page).toContain('上传图片')
    expect(read(`${backendRoot}/src/main/java/com/dsh/manager/service/workspace/WorkspaceIconService.java`))
      .toContain('ICON_SIZE = 64')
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
