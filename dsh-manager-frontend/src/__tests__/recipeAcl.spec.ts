import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

/**
 * 配方授权契约测试（管控端 + 后端）。
 *
 * <p>锁住四件事：
 * 1. 前后端字段契约一致（授权四组主体 + canManage / canUse）；
 * 2. 列表不再按全局 recipe:manage 卡入口，改由后端按配方授权过滤；
 * 3. 管理 / 使用分开授权，管理隐含使用；只有使用权的人在页面内为只读；
 * 4. 「profile 继承」：对建议 profile 下任一工作台有权限即默认拥有对应配方权限。
 */
const root = process.cwd()
const read = (p: string) => readFileSync(resolve(root, p), 'utf8')

const api = read('src/api/recipe.ts')
const page = read('src/views/RecipeManage.vue')
const router = read('src/router/index.ts')
const layout = read('src/layouts/MainLayout.vue')
const rbacApi = read('src/api/rbac.ts')
const roleTab = read('src/components/user/RoleTab.vue')

const backendRoot = '../dsh-manager-backend'
const beAcl = read(
  `${backendRoot}/src/main/java/com/dsh/manager/service/recipe/RecipeAcl.java`
)
const beResolver = read(
  `${backendRoot}/src/main/java/com/dsh/manager/service/recipe/ProfileAccessResolver.java`
)
const beService = read(
  `${backendRoot}/src/main/java/com/dsh/manager/service/recipe/RecipeService.java`
)
const beVo = read(`${backendRoot}/src/main/java/com/dsh/manager/domain/vo/RecipeVO.java`)
const beDto = read(`${backendRoot}/src/main/java/com/dsh/manager/domain/dto/RecipeRequest.java`)
const beController = read(
  `${backendRoot}/src/main/java/com/dsh/manager/controller/recipe/RecipeController.java`
)
const beCatalog = read(
  `${backendRoot}/src/main/java/com/dsh/manager/controller/capability/RecipeCatalogController.java`
)
const bePermission = read(
  `${backendRoot}/src/main/java/com/dsh/manager/service/auth/Permission.java`
)
const schema = read(`${backendRoot}/external_docs/sql/all_tables.sql`)
const beRoleService = read(
  `${backendRoot}/src/main/java/com/dsh/manager/service/user/RoleService.java`
)
const beRoleController = read(
  `${backendRoot}/src/main/java/com/dsh/manager/controller/user/RoleController.java`
)
const beRoleGrantVo = read(
  `${backendRoot}/src/main/java/com/dsh/manager/domain/vo/RoleRecipeGrantVO.java`
)
const beWorkspaceAcl = read(
  `${backendRoot}/src/main/java/com/dsh/manager/service/workspace/WorkspaceAcl.java`
)
const beRoleMapper = read(
  `${backendRoot}/src/main/java/com/dsh/manager/repository/RoleMapper.java`
)

describe('配方授权契约', () => {
  it('前端类型与后端 VO 字段一致', () => {
    for (const field of ['manageRoles', 'useRoles', 'manageUsers', 'useUsers']) {
      expect(api, `前端缺少字段 ${field}`).toContain(field)
      expect(beVo, `后端 VO 缺少字段 ${field}`).toContain(field)
      expect(beDto, `后端请求体缺少字段 ${field}`).toContain(field)
    }
    // canManage / canUse 是后端算好的只读结果，只出现在返回体，不能被客户端回传覆盖
    for (const field of ['canManage', 'canUse']) {
      expect(api).toContain(field)
      expect(beVo).toContain(field)
      expect(beDto).not.toContain(field)
    }
  })

  it('授权编辑器走专门接口拿全局角色与用户', () => {
    expect(api).toContain('/v1/recipe/options')
    expect(beController).toContain('/options')
    expect(page).toContain('listRecipeOptions')
  })

  it('管理 / 使用两种授权在同一张表里一主体一行', () => {
    expect(schema).toContain('tbl_recipe_grant')
    expect(schema).toMatch(/uk_recipe_grant[^\n]*principal_type[^\n]*principal_id/)
    // 表里只存 MANAGE / USE，管理隐含使用由代码判定
    expect(beAcl).toContain('PERM_MANAGE')
    expect(beAcl).toContain('PERM_USE')
  })

  it('管理授权隐含使用，且只有使用权的人不能改配方', () => {
    // canUse 内部先判 canManage，即管理天然包含使用
    expect(beAcl).toMatch(/canUse\([\s\S]{0,700}canManage\(principal/)
    expect(page).toContain(':disabled="!row.canManage"')
    expect(page).toContain('只读')
  })

  it('profile 继承：工作台授权折算成 profile / workspace 两个键', () => {
    expect(beResolver).toContain('getProfileCode')
    expect(beResolver).toContain('getWorkspaceCode')
    expect(beResolver).toContain('PERM_MANAGE')
    expect(beResolver).toContain('addKeys')
  })

  it('继承单向：配方权限不回流成工作台权限', () => {
    // 折算器只读工作台授权表，不读配方授权表
    expect(beResolver).toContain('WorkspaceGrant')
    expect(beResolver).not.toContain('RecipeGrant')
    // 工作台 ACL 完全不认配方：既没有配方授权行，也没有 recipe:* 权限
    expect(beWorkspaceAcl).not.toContain('RecipeGrant')
    expect(beWorkspaceAcl).not.toContain('recipe:')
  })

  it('客户端目录只下发有使用权限的上架配方', () => {
    expect(beCatalog).toContain('listPublished')
    expect(beService).toMatch(/listPublished\(OidcPrincipal principal\)/)
    expect(beService).toContain('RecipeAcl.canUse')
  })

  it('点授权徽标能看明细：管理和使用各有一档清单', () => {
    // 徽标不再是死数字：点「管理」看管理角色/管理用户，点「使用」看使用角色/使用用户
    expect(page).toContain('grant-badge-click')
    expect(page).toContain('管理角色（')
    expect(page).toContain('管理用户（')
    expect(page).toContain('使用角色（')
    expect(page).toContain('使用用户（')
    expect(page).toContain('roleLabel(code)')
    expect(page).toContain('userLabel(sub)')
    // 明细里说明「计数只算显式授权行」，profile 继承来的权限不计入
    expect(page).toContain('计数只算显式授权行')
  })

  it('菜单入口不再按全局 recipe:manage 卡住', () => {
    expect(router).not.toContain("permission: 'recipe:manage'")
    expect(layout).not.toContain("permission: 'recipe:manage'")
    expect(bePermission).toContain('recipe:use')
  })

  it('配方删除连带清掉授权行与引用行', () => {
    expect(beService).toMatch(/deleteByOwner\(ProfileAsset.OWNER_RECIPE/)
    expect(beService).toMatch(/recipeGrantMapper\.delete/)
  })

  it('角色候选项收窄到与配方相关的角色', () => {
    // 下拉里不该出现发版、系统配置、菜单占位等无关角色，否则容易配错对象
    expect(beService).toContain('recipeRelatedRoleCodes')
    expect(beService).toContain('listRoleCodesWithPermissions')
    expect(beRoleMapper).toContain('listRoleCodesWithPermissions')
    // 已授过配方的角色也保留，历史配置才能取消
    expect(beService).toMatch(/recipeRelatedRoleCodes\(\)[\s\S]{0,1200}getPrincipalId/)
  })

  it('角色侧也能维护配方授权：每个配方一条，主体含角色', () => {
    // 角色页与配方页读同一份 tbl_recipe_grant，只是各看自己那一半
    for (const field of ['recipeId', 'recipeCode', 'titleZh', 'permission']) {
      expect(rbacApi, `角色侧契约缺少 ${field}`).toContain(field)
      expect(beRoleGrantVo, `后端角色视角 VO 缺少 ${field}`).toContain(field)
    }
    expect(rbacApi).toContain('/v1/roles/recipe-grants/')
    expect(beRoleController).toContain('/recipe-grants/{roleCode}')
    expect(roleTab).toContain('openRecipeGrants')
    expect(roleTab).toContain('setRoleRecipeGrants')
  })

  it('角色侧保存只覆盖该角色的行，管理隐含使用', () => {
    expect(rbacApi).toContain('manageRecipeIds')
    expect(rbacApi).toContain('useRecipeIds')
    expect(beRoleService).toContain('RecipeGrant.TYPE_ROLE')
    // 同一配方两边都提交时按管理算，避免同角色同配方落两行
    expect(beRoleService).toMatch(/useIds\.removeAll\(manageIds\)/)
    // 角色删除时一并清掉它的配方授权行
    expect(beRoleService).toMatch(/deleteRole[\s\S]{0,900}recipeGrantMapper\.delete/)
  })
})
