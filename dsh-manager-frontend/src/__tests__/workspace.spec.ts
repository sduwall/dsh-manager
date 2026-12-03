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
const rolePanel = read('src/components/workspace/WorkspaceRolesPanel.vue')
const router = read('src/router/index.ts')
const menuSchema = read('../dsh-oidc-sso/src/main/resources/db/schema.sql')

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
      'manageWorkspaceRoles',
      'useWorkspaceRoles',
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
    expect(menuSchema).toContain("'/workspaces'")
    // 菜单行本身不挂权限点（否则只有使用权的人看不到入口）；
    // workspace:manage 只登记为「页面内功能权限」，见 tbl_oidc_menu_permission 的 auto_grant = 0。
    const menuRow = menuSchema.slice(
      menuSchema.indexOf('INSERT IGNORE INTO `tbl_oidc_menu`'),
      menuSchema.indexOf(';', menuSchema.indexOf('INSERT IGNORE INTO `tbl_oidc_menu`')),
    )
    expect(menuRow).not.toContain('workspace:manage')
    expect(page).toContain('只读（有使用权限）')
  })

  it('工作台授权：管理隐含使用，后端按 sub/roles 过滤且默认拒绝', () => {
    // 客户端（capability 前缀）与管控端都按「使用」放行，管理不是必要条件
    const published = beService.slice(beService.indexOf('public List<WorkspaceVO> listPublished(OidcPrincipal'))
    expect(published.slice(0, 900)).toContain('WorkspaceAcl.canUse')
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

  it('授权清单太长时只显示数量，点开浮层看完整明细', () => {
    // 不再把角色 / 用户全量平铺进单元格：100 个用户会把整行撑成几十行
    expect(page).not.toContain("(row.manageUsers || []).map(userLabel).join('、')")
    expect(page).not.toContain("(row.useUsers || []).map(userLabel).join('、')")
    expect(page).toContain('listCount(row.manageUsers)')
    expect(page).toContain('查看全部')
    expect(page).toContain('grant-detail')
  })

  it('授权列可以直接授权，不用整条编辑', () => {
    // 行上带「授权」按钮 + 四组授权弹窗，和管理/编辑弹窗共用同一套字段
    expect(page).toContain('openGrants(row)')
    expect(page).toContain('工作台授权')
    expect(page).toContain('submitGrants')
    expect(page).toContain('grantFields')
    // 角色候选按目标工作台加载，不能退回全局角色
    expect(page).toContain('getWorkspaceOptions(row.id)')
    // 历史全局角色不在弹窗展示，但保存时原样回传，避免顺手清空老授权
    expect(page).toContain('manageRoles: [...(row.manageRoles ?? [])]')
    expect(page).toContain('useRoles: [...(row.useRoles ?? [])]')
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

  it('工作台本地角色只归属当前工作台，编辑弹窗不再列出全局角色', () => {
    const migration = read(
      `${backendRoot}/src/main/resources/db/V30__workspace_local_roles.sql`
    )
    expect(migration).toContain('CREATE TABLE IF NOT EXISTS `tbl_workspace_role`')
    expect(migration).toContain('CREATE TABLE IF NOT EXISTS `tbl_workspace_role_member`')
    expect(migration).toContain("DEFAULT 'WORKSPACE'")
    expect(migration).toContain('WORKSPACE_ROLE=工作台角色编码')
    expect(api).toContain('/v1/workspace/${workspaceId}/roles')
    expect(beController).toContain('@GetMapping("/{workspaceId}/roles")')
    expect(page).toContain('WorkspaceRolesPanel')
    expect(rolePanel).toContain('工作台角色与成员')
    expect(page).not.toContain('v-model="form.manageRoles"')
    expect(page).not.toContain('v-model="form.useRoles"')
    expect(page).toContain('v-model="form.manageWorkspaceRoles"')
    expect(page).toContain('v-model="form.useWorkspaceRoles"')
  })

  it('图标上传走独立接口，后端归一化为 64x64 PNG', () => {
    expect(api).toContain('/v1/workspace/icon')
    expect(page).toContain('上传图片')
    expect(read(`${backendRoot}/src/main/java/com/dsh/manager/service/workspace/WorkspaceIconService.java`))
      .toContain('ICON_SIZE = 64')
  })

  it('插件白名单改为引用行落库，空名单仍然表示不裁剪', () => {
    // 后端：插件/技能改存 tbl_profile_asset，一条一行，不再序列化 JSON 文本
    expect(beService).toContain('profileAssetService.replace')
    expect(beService).not.toContain('setPluginIdsJson')
    const migration = read(
      `${backendRoot}/src/main/resources/db/V31__profile_asset.sql`
    )
    expect(migration).toContain('CREATE TABLE IF NOT EXISTS `tbl_profile_asset`')
    expect(migration).toContain('UNIQUE KEY `uk_owner_asset`')
    expect(migration).toContain('KEY `idx_entry_id`')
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
