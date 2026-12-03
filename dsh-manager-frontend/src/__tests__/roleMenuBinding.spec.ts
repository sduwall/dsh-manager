import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

/**
 * 「角色 ↔ 菜单」关联的契约测试（管控端 + IdP）。
 *
 * <p>锁住三件事：
 * 1. 前后端字段与接口路径一致（menus / setRoleMenus / listMenus）；
 * 2. 菜单树种子与前端侧栏结构一一对应（路由路径能对上）；
 * 3. 树状继承方向不被写反：IdP 展开子树的 SQL 必须用 menu_path 前缀匹配，
 *    且资源服务仍按权限点判定（菜单只影响可见性，不绕过接口鉴权）。
 */
const root = process.cwd()
const read = (p: string) => readFileSync(resolve(root, p), 'utf8')

const api = read('src/api/rbac.ts')
const roleTab = read('src/components/user/RoleTab.vue')
const menuTree = read('src/components/user/RoleMenusTree.vue')
const layout = read('src/layouts/MainLayout.vue')

const backendRoot = '../dsh-manager-backend'
const beController = read(`${backendRoot}/src/main/java/com/dsh/manager/controller/user/MenuController.java`)
const beRoleController = read(`${backendRoot}/src/main/java/com/dsh/manager/controller/user/RoleController.java`)
const beService = read(`${backendRoot}/src/main/java/com/dsh/manager/service/user/MenuService.java`)
const beRoleService = read(`${backendRoot}/src/main/java/com/dsh/manager/service/user/RoleService.java`)
const beVo = read(`${backendRoot}/src/main/java/com/dsh/manager/domain/vo/RoleVO.java`)

const oidcRoot = '../dsh-oidc-sso'
const schema = read(`${oidcRoot}/src/main/resources/db/schema.sql`)
const repo = read(`${oidcRoot}/src/main/java/com/dsh/oidc/store/OidcRepository.java`)
const menuRoleRepo = read(`${oidcRoot}/src/main/java/com/dsh/oidc/store/MenuRoleRepository.java`)
const bootstrap = read(`${oidcRoot}/src/main/java/com/dsh/oidc/config/BootstrapRunner.java`)

describe('角色与菜单关联契约', () => {
  it('角色列表返回关联菜单，字段名前后端一致', () => {
    expect(api).toContain('menus: string[]')
    expect(beVo).toContain('private List<String> menus')
    expect(beRoleService).toContain('role.setMenus(menuMapper.listMenuCodesByRole(role.getRoleCode()))')
  })

  it('菜单绑定走覆盖式保存，前后端路径一致', () => {
    expect(api).toContain("post<RoleInfo>(`/v1/roles/menus/${encodeURIComponent(roleCode)}`")
    expect(api).toContain('menuCodes')
    expect(beRoleController).toContain('@PostMapping("/menus/{roleCode}")')
    expect(beService).toContain('setRoleMenus')
    expect(roleTab).toContain('setRoleMenus')
  })

  it('菜单树接口只暴露菜单与角色的对应关系，不暴露权限绕过能力', () => {
    expect(api).toContain("get<MenuInfo[]>('/v1/menus/list')")
    expect(beController).toContain('@RequestMapping("/api/v1/menus")')
    // 菜单接口只读；写入走角色菜单绑定且需 role:manage
    expect(beController).not.toContain('@PostMapping')
    expect(beService).toContain('accessGuard.requireConsole(Permission.ROLE_MANAGE)')
    expect(beService).toContain('accessGuard.requireConsole(Permission.ROLE_LIST)')
  })

  it('树状继承用物化路径前缀展开，方向是父 -> 子', () => {
    // IdP 侧：LIKE CONCAT(menu_path, '/%') 即「父路径前缀」的子孙
    expect(repo).toContain("menu_path LIKE CONCAT((")
    expect(repo).toContain("'/%')")
    // 后端展开同样按 menu_path 前缀
    expect(beService).toContain('menu.getMenuPath() + "/"')
    expect(beService).toContain('startsWith(prefix)')
  })

  it('只关联子菜单时不会带出同级菜单', () => {
    // 展开只做「向下」：直接关联 + 其子树；不做反向补齐父级
    const expand = beService.slice(
      beService.indexOf('public Set<String> expandVisibleMenus'),
      beService.indexOf('public Set<String> expandVisiblePermissions'),
    )
    expect(expand).toContain('startsWith(prefix)')
    expect(expand).not.toContain('getParentCode()')
  })

  it('每个菜单自动创建对应角色，且管理员默认关联全部菜单', () => {
    expect(menuRoleRepo).toContain('MENU_ROLE_PREFIX')
    expect(menuRoleRepo).toContain('roleCodeOf')
    expect(bootstrap).toContain('ensureMenuRoles()')
    expect(bootstrap).toContain('ensureAdminAllMenus()')
    expect(bootstrap).toContain('insertRoleMenuIfAbsent("ADMIN"')
    // 角色删除时级联清理菜单关联，避免残留授权
    expect(beRoleService).toContain('menuMapper.deleteRoleMenus(roleCode)')
  })

  it('菜单角色同时继承菜单声明的权限点，按人勾菜单即可进页面', () => {
    // 前端把菜单换算成 MENU_* 角色，且编码规则与 IdP 一致
    expect(api).toContain('export function menuRoleCode')
    expect(api).toContain("`MENU_${menuCode.toUpperCase().replace(/-/g, '_')}`")
    // IdP 启动时给菜单角色补权限，避免「菜单可见但接口 403」
    expect(bootstrap).toContain('insertRolePermissionIfAbsent(roleCode, permissionCode)')
  })

  it('未关联菜单的角色，菜单关联保持为空', () => {    // USER 角色不写入任何菜单关联
    expect(schema).toContain("('USER'")
    const userMenuBinding = /INSERT IGNORE INTO `tbl_oidc_role_menu`[^;]*'USER'/s
    expect(userMenuBinding.test(schema)).toBe(false)
  })

  it('菜单树的路由路径与前端侧栏一一对应', () => {
    // 前端侧栏的受限页面必须在菜单树里登记同一权限点
    const restricted: Record<string, string> = {
      '/models': 'model:manage',
      '/plugins': 'plugin:manage',
      '/general-config': 'general-config:manage',
      '/rate-limit-config': 'rate-limit:manage',
      '/track-config': 'track-config:manage',
      '/centrifugo': 'centrifugo:monitor',
    }
    for (const [route, permission] of Object.entries(restricted)) {
      // 菜单已动态化：前端不再硬编码路由，侧栏由后端 /v1/menus/mine 下发
      expect(layout, '前端未接入动态菜单接口').toContain('getMyMenus')
      expect(schema, `菜单树缺少路由 ${route}`).toContain(route)
      expect(schema, `菜单树缺少权限点 ${permission}`).toContain(permission)
    }
    // 菜单树必须登记全部受限页面，避免「新增页面忘了登记菜单」
    for (const route of Object.keys(restricted)) {
      expect(schema, `菜单树未登记 ${route}`).toContain(`'${route}'`)
    }
  })

  it('前端菜单树组件使用父子联动，表达树状继承', () => {
    expect(menuTree).toContain('show-checkbox')
    // 未在 el-tree 上开启 check-strictly 即为父子联动：勾父带出子、勾子回填父
    expect(menuTree).not.toMatch(/<el-tree[\s\S]{0,400}check-strictly/)
    expect(menuTree).toContain('getCheckedKeys(false)')
  })
})
