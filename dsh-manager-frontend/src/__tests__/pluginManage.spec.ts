import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

/**
 * 能力管理（插件 / 技能）契约测试。
 *
 * 锁住三件事：
 * 1. 插件管理页拆成「插件管理 / 技能管理」两个 tab，各挂一个 capType 固定的面板；
 * 2. 目录条目透出 entryId（工作台引用标识），上传 / 拉取 / 编辑都能维护；
 * 3. entryId 全链路贯通 DB 迁移 → Entity → VO → DTO → Service → Controller → 前端 API。
 */
const root = process.cwd()
const read = (p: string) => readFileSync(resolve(root, p), 'utf8')

const page = read('src/views/PluginManage.vue')
const pane = read('src/components/CapabilityManagePane.vue')
const api = read('src/api/plugin.ts')
const workspacePage = read('src/views/WorkspaceManage.vue')

const beRoot = '../dsh-manager-backend'
const entity = read(`${beRoot}/src/main/java/com/dsh/manager/domain/entity/CatalogEntity.java`)
const vo = read(`${beRoot}/src/main/java/com/dsh/manager/domain/vo/CatalogVO.java`)
const infoReq = read(`${beRoot}/src/main/java/com/dsh/manager/domain/dto/PluginInfoRequest.java`)
const pullReq = read(`${beRoot}/src/main/java/com/dsh/manager/domain/dto/PluginPullRequest.java`)
const service = read(`${beRoot}/src/main/java/com/dsh/manager/service/plugin/PluginService.java`)
const controller = read(`${beRoot}/src/main/java/com/dsh/manager/controller/plugin/PluginController.java`)
const migration = read(`${beRoot}/src/main/resources/db/V22__catalog_workspace_ref.sql`)
const splitMigration = read(`${beRoot}/src/main/resources/db/V23__split_catalog_by_cap_type.sql`)
const catalogStore = read(`${beRoot}/src/main/java/com/dsh/manager/service/plugin/CatalogStore.java`)
const packageStore = read(`${beRoot}/src/main/java/com/dsh/manager/service/plugin/PackageStore.java`)

describe('能力管理：插件 / 技能拆分与目录引用标识', () => {
  it('插件管理页拆成插件 / 技能两个 tab，各自绑定 capType', () => {
    expect(page).toContain('label="插件管理"')
    expect(page).toContain('label="技能管理"')
    expect(page).toContain('cap-type="PLUGIN"')
    expect(page).toContain('cap-type="SKILL"')
    // 两个 tab 共用同一面板组件，避免逻辑漂移
    expect((page.match(/<CapabilityManagePane/g) || []).length).toBe(2)
  })

  it('能力面板按 capType 过滤，上传 / 拉取 / 编辑均可维护 entryId', () => {
    expect(pane).toContain("listPlugins('server', keyword.value || undefined, props.capType)")
    expect(pane).toContain("fd.append('entryId'")
    expect(pane).toContain('entryId: pullForm.entryId')
    expect(pane).toContain('entryId: editForm.entryId')
    expect(pane).toContain('工作台引用 id')
  })

  it('编辑必须显式携带 capType，否则 id 会在插件/技能两表间串写', () => {
    // V23 拆表后 id 在两表各自独立自增：技能 id=5 与插件 id=5 并存。
    // 上传/拉取/删除/下载/版本均已带 capType，编辑曾遗漏，导致编辑技能把字段写进插件表。
    expect(pane).toContain('capType: props.capType,')
    expect(pane).toContain('id: editForm.id,')
    // 后端按 capType 选表定位并做类型一致性校验
    expect(service).toContain('catalogStore.selectById(type, req.getId())')
    expect(service).toContain('与请求类型')
  })

  it('一键拉取仅对插件开放：技能面板隐藏拉取入口，后端拒绝非 PLUGIN', () => {
    expect(pane).toContain('canPullFromRegistry = props.capType === \'PLUGIN\'')
    expect(pane).toContain('v-if="canPullFromRegistry" type="success" @click="openPull"')
    // 拉取对话框不再提供能力类型下拉（固定插件）
    expect(pane).not.toContain('<el-option label="技能 SKILL" value="SKILL"')
    // 服务端兜底校验，防止绕过 UI 直接调 pull
    expect(controller).toContain('一键拉取仅支持插件')
    expect(controller).toContain('!"PLUGIN".equalsIgnoreCase(capType)')
  })

  it('前端 API 透出 entryId 与 capType 过滤参数', () => {
    expect(api).toContain('entryId?: string')
    expect(api).toContain('capType?: string')
    expect(api).toContain("'/v1/plugin/list'")
  })

  it('entryId 全链路贯通后端各层', () => {
    expect(migration).toContain('ADD COLUMN entry_id')
    expect(entity).toContain('private String entryId')
    expect(vo).toContain('private String entryId')
    expect(infoReq).toContain('private String entryId')
    expect(pullReq).toContain('private String entryId')
    expect(service).toContain('listCatalog(String method, String keyword, String capType)')
    // V23 拆表后列表按 capType 选表，不再按列过滤
    expect(service).toContain('catalogStore.selectList(type, qw)')
    expect(service).toContain('e.setEntryId')
    expect(controller).toContain('@RequestParam(required = false) String capType')
    expect(controller).toContain('req.getEntryId()')
  })

  it('V23 拆表：插件/技能各自成表，允许同名同版本', () => {
    // 迁移建两张新表并做幂等搬迁
    expect(splitMigration).toContain('CREATE TABLE IF NOT EXISTS tbl_skill_catalog')
    expect(splitMigration).toContain('CREATE TABLE IF NOT EXISTS tbl_skill_package')
    expect(splitMigration).toContain("WHERE cap_type <> 'PLUGIN'")
    expect(splitMigration).toContain('INSERT IGNORE INTO tbl_skill_catalog')
    // Store 按 capType 路由，无 ThreadLocal 隐式状态
    expect(catalogStore).toContain('isSkill(String capType)')
    expect(catalogStore).toContain('tbl_skill_catalog')
    expect(packageStore).toContain('tbl_skill_package')
    // Service 所有按 capCode 操作都带 capType
    expect(service).toContain('findPackage(String capType, String capCode, String version)')
    expect(service).toContain('resolveForDownload(String capType, String capCode, String version)')
    expect(service).toContain('deleteCatalog(String capType, Long id)')
    expect(controller).toContain('defaultValue = "PLUGIN"')
    // 落盘目录仍按 capType 分层
    expect(service).toContain('packageDir(String capType, String capCode, String version)')
  })

  it('工作台从目录勾选插件 / 技能，按 entryId 而非 capCode', () => {
    expect(workspacePage).toContain('listPlugins(undefined, undefined, \'PLUGIN\')')
    expect(workspacePage).toContain('listPlugins(undefined, undefined, \'SKILL\')')
    expect(workspacePage).toContain('i.entryId')
    expect(workspacePage).toContain('allow-create')
    expect(workspacePage).toContain('displayCapability')
    // 编辑回显：已配置 id 原样带入
    expect(workspacePage).toContain('pluginIds: [...(row.pluginIds ?? [])]')
  })
})

// ===== V24 访问条件（MAC/IP/用户/租户/工作台）=====
const accessMigration = read(`${beRoot}/src/main/resources/db/V24__catalog_access_rule.sql`)
const accessRuleDto = read(`${beRoot}/src/main/java/com/dsh/manager/domain/dto/AccessRule.java`)
const accessCtxDto = read(`${beRoot}/src/main/java/com/dsh/manager/domain/dto/ClientAccessContext.java`)
const catalogController = read(`${beRoot}/src/main/java/com/dsh/manager/controller/capability/CatalogController.java`)
const catalogService = read(`${beRoot}/src/main/java/com/dsh/manager/service/catalog/CatalogService.java`)
const callerContext = read(`${beRoot}/src/main/java/com/dsh/manager/service/auth/CallerAccessContextService.java`)
const userGroupMapper = read(`${beRoot}/src/main/java/com/dsh/manager/repository/UserGroupMapper.java`)

describe('V24 访问条件：配置 + 查询过滤 + 下载二次校验', () => {
  it('迁移为两张目录表条件式补 access_rule（幂等）', () => {
    expect(accessMigration).toContain('tbl_plugin_catalog')
    expect(accessMigration).toContain('tbl_skill_catalog')
    expect(accessMigration).toContain('ADD COLUMN access_rule')
    expect(accessMigration).toContain('information_schema.COLUMNS')
  })

  it('后端字段贯通 Entity / VO / DTO', () => {
    expect(entity).toContain('private String accessRule')
    expect(vo).toContain('private String accessRule')
    expect(infoReq).toContain('private String accessRule')
    expect(controller).toContain('String accessRule')
    expect(service).toContain('e.setAccessRule')
  })

  it('规则模型支持 7 维度与 AND/OR，空规则不限制', () => {
    for (const t of ['MAC', 'IP', 'USER', 'TENANT', 'WORKSPACE', 'GROUP', 'ROLE']) {
      expect(accessRuleDto).toContain(`"${t}"`)
    }
    expect(accessRuleDto).toContain('"OR".equalsIgnoreCase')
    expect(accessRuleDto).toContain('active.isEmpty()')
    // 组 / 角色是多值维度，按交集判定
    expect(accessCtxDto).toContain('case "WORKSPACE"')
    expect(accessCtxDto).toContain('case "GROUP" -> list(groups)')
    expect(accessCtxDto).toContain('case "ROLE" -> list(roles)')
    expect(accessCtxDto).toContain('private List<String> groups')
    expect(accessCtxDto).toContain('private List<String> roles')
    expect(accessCtxDto).toContain('case "USER" -> distinct(user, username, sub)')
  })

  it('用户组 / 角色按登录身份解析，客户端不可自报', () => {
    // 组码取管控端分组表（tbl_user_group + member），角色取 token roles
    expect(userGroupMapper).toContain('tbl_user_group')
    expect(userGroupMapper).toContain('selectGroupCodesBySub')
    expect(callerContext).toContain('AuthContext.current()')
    expect(callerContext).toContain('principal.roles()')
    expect(callerContext).toContain('ClientAccessContextResolver.of')
    // 目录查询与包下载都走同一入口，避免两处口径不一致
    expect(catalogController).toContain('callerAccessContext.of')
    expect(controller).toContain('callerAccessContext.of')
  })

  it('市场目录 list/detail 接收客户端上下文并按规则过滤；管理列表不过滤', () => {
    expect(catalogController).toContain('String clientMac')
    expect(catalogController).toContain('String clientWorkspace')
    expect(catalogService).toContain('AccessRule.parse(e.getAccessRule()).matches(ctx)')
    // 管理列表接口（/plugin/list）只按 method/keyword/capType 过滤，不接收访问上下文
    expect(controller).toContain('pluginService.listCatalog(method, keyword, capType)')
  })

  it('下载接口按上下文二次校验，管控端豁免', () => {
    expect(controller).toContain('accessGuard.isConsoleClient()')
    expect(controller).toContain('isAccessAllowed(capType, capCode, ctx)')
    expect(controller).toContain('status(403)')
  })

  it('前端上传/编辑/列表均维护 accessRule，且上传也用可视化多条件框', () => {
    expect(pane).toContain("fd.append('accessRule'")
    expect(pane).toContain('accessRule: editRuleJson.value')
    expect(pane).toContain('editRuleJson.value = row.accessRule ?? \'\'')
    // 上传与编辑共用同一个可视化编辑器，插件/技能不再有「JSON 手填 vs 多条件框」差异
    expect(pane).toContain('<AccessRuleEditor v-model="uploadForm.accessRule" />')
    expect(pane).toContain('<AccessRuleEditor v-model="editRuleJson" />')
    expect(pane).not.toContain('可选，AccessRule JSON')
    expect(pane).toContain('已限制')
    expect(api).toContain('accessRule?: string')
    expect(api).toContain('export function parseAccessRule')
    expect(api).toContain("type AccessConditionType = 'MAC' | 'IP' | 'USER' | 'TENANT' | 'WORKSPACE' | 'GROUP' | 'ROLE'")

    const editor = read('src/components/AccessRuleEditor.vue')
    for (const type of ['MAC', 'IP', 'USER', 'TENANT', 'WORKSPACE', 'GROUP', 'ROLE']) {
      expect(editor).toContain(`'${type}'`)
    }
    // 用户组 / 角色候选值来自管控端配置，不是让管理员手敲组码
    expect(editor).toContain('listUserGroups')
    expect(editor).toContain('listRoles')
    expect(editor).toContain('默认不限制')
    expect(editor).toContain("emit('update:modelValue'")
    expect(editor).toContain('allow-create')
  })

  it('工作台引用 id 可从上传包自动识别（插件 cordis name / 技能目录名）', () => {
    expect(pane).toContain('从包识别')
    expect(pane).toContain('detectEntryIdFromTgz(rawFile.value, props.capType)')
    expect(pane).toContain('含 SKILL.md 的目录名')
    expect(pane).toContain('export const name')
    const util = read('src/utils/catalogEntryId.ts')
    expect(util).toContain('parseEntryIdFromTar')
    expect(util).toContain("export\\s+const\\s+name")
    expect(util).toContain('SKILL.md')
  })
})
