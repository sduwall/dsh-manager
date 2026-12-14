import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

/**
 * 实时通道运维面板契约：
 * 1. 前端 api 路径与后端 Controller 映射一一对应；
 * 2. 读/写操作权限分离，写操作独立权限且二次确认；
 * 3. Controller 按 Centrifugo 的 snake_case 字段映射到 VO；
 * 4. 路由与菜单权限点一致，API Key 不出现在前端。
 */
const root = process.cwd()
const read = (p: string) => readFileSync(resolve(root, p), 'utf-8')

describe('实时通道运维面板', () => {
  it('前端 api 路径与后端 Controller 映射一致', () => {
    const fe = read('src/api/centrifugo.ts')
    const be = read('../dsh-manager-backend/src/main/java/com/dsh/manager/controller/monitor/CentrifugoController.java')
    for (const path of ['/info', '/channels', '/presence', '/publish', '/disconnect']) {
      expect(fe).toContain(`/v1/centrifugo${path}`)
      expect(be).toContain(`"${path}"`) || expect(be).toContain(`/${path}`)
    }
  })

  it('读写权限分离：读用 monitor，写用 manage', () => {
    const be = read('../dsh-manager-backend/src/main/java/com/dsh/manager/controller/monitor/CentrifugoController.java')
    const perm = read('../dsh-manager-backend/src/main/java/com/dsh/manager/service/auth/Permission.java')
    expect(perm).toContain('CENTRIFUGO_MONITOR = "centrifugo:monitor"')
    expect(perm).toContain('CENTRIFUGO_MANAGE = "centrifugo:manage"')
    // requireConsole(monitor) 出现 3 次（info/channels/presence），manage 出现 2 次（publish/disconnect）
    expect((be.match(/requireConsole\(Permission\.CENTRIFUGO_MONITOR\)/g) ?? []).length).toBe(3)
    expect((be.match(/requireConsole\(Permission\.CENTRIFUGO_MANAGE\)/g) ?? []).length).toBe(2)
  })

  it('Controller 按 snake_case 解析 Centrifugo 响应，并剥掉 result 外层', () => {
    const be = read('../dsh-manager-backend/src/main/java/com/dsh/manager/controller/monitor/CentrifugoController.java')
    for (const field of ['num_clients', 'num_users', 'num_channels', 'uptime', 'channels', 'presence']) {
      expect(be).toContain(`"${field}"`)
    }
    // Centrifugo v6 新式 /api 把结果包在 result 下，映射前必须剥层
    expect(be).toContain('root.get("result")')
    expect(be).toContain('unwrap(root)')
  })

  it('目录频道开启 presence，否则在线连接 tab 报 108', () => {
    // 后端 ConfigWriter 与 compose 种子脚本都必须给 namespace 开 presence
    const writer = read('../dsh-manager-backend/src/main/java/com/dsh/manager/service/push/CentrifugoConfigWriter.java')
    expect(writer).toContain('ns.put("presence", true)')
    const compose = read('../docker-compose.yml')
    expect(compose).toContain('"presence":true')
  })

  it('写操作二次确认，断连同时传 user 与 client', () => {
    const page = read('src/views/CentrifugoMonitor.vue')
    expect(page).toContain('ElMessageBox.confirm')
    expect(page).toContain('ElMessageBox.prompt')
    const service = read('../dsh-manager-backend/src/main/java/com/dsh/manager/service/push/CentrifugoService.java')
    expect(service).toMatch(/disconnect\(String user, String client\)/)
    expect(service).toContain('body.put("user", user)')
    expect(service).toContain('body.put("client", client)')
  })

  it('API Key 只在后端，前端零凭据', () => {
    const fe = read('src/api/centrifugo.ts')
    expect(fe.toLowerCase()).not.toContain('api-key')
    expect(fe.toLowerCase()).not.toContain('apikey')
    const be = read('../dsh-manager-backend/src/main/java/com/dsh/manager/service/push/CentrifugoService.java')
    expect(be).toContain('headers.set("X-API-Key"')
  })

  it('存量库升级后管理员幂等补齐运维权限', () => {
    const sso = read('../dsh-oidc-sso/src/main/java/com/dsh/oidc/config/BootstrapRunner.java')
    expect(sso).toContain('grantAdminCentrifugoPermissions')
    expect(sso).toContain('insertRolePermissionIfAbsent(ROLE_ADMIN, code)')
    const schema = read('../dsh-oidc-sso/src/main/resources/db/schema.sql')
    expect(schema).toContain("'centrifugo:monitor'")
    expect(schema).toContain("'centrifugo:manage'")
  })

  it('在线连接上下文上报与详情：客户端 → token info claim → conn_info → 全部字段', () => {
    // 桌面端在同级工作区目录下（dsh-manager-infos/wall-deepseek-harness-desk），
    // 从 dsh-manager-frontend 上溯两级即到工作区根；用相对层级解析，避免写死绝对路径。
    const clientApi = read('../../wall-deepseek-harness-desk/src/lib/marketApi.ts')
    const issue = read('../dsh-manager-backend/src/main/java/com/dsh/manager/service/push/CentrifugoService.java')
    const push = read('../dsh-manager-backend/src/main/java/com/dsh/manager/controller/capability/CapabilityPushController.java')
    const be = read('../dsh-manager-backend/src/main/java/com/dsh/manager/controller/monitor/CentrifugoController.java')
    const vo = read('../dsh-manager-backend/src/main/java/com/dsh/manager/domain/vo/CentrifugoPresenceVO.java')
    const feApi = read('src/api/centrifugo.ts')
    const page = read('src/views/CentrifugoMonitor.vue')

    // 客户端采集运行上下文（IP/MAC/profile/workspace）并随推送凭证上报
    expect(clientApi).toContain('get_client_context')
    for (const field of ['clientIp', 'clientMac', 'clientProfile', 'clientWorkspace']) {
      expect(clientApi).toContain(`["${field}"`)
    }
    // 后端从 query 读取并写入 JWT 的 info claim
    for (const field of ['clientIp', 'clientMac', 'clientProfile', 'clientWorkspace']) {
      expect(push).toContain(`String ${field}`)
    }
    // BFF 从 conn_info 解析，VO 与前端类型都有对应字段
    for (const field of ['client_ip', 'client_mac', 'client_profile', 'client_workspace']) {
      expect(issue).toContain(`"${field}"`)
      expect(be).toContain(`"${field}"`)
    }
    for (const field of ['clientIp', 'clientMac', 'clientProfile', 'clientWorkspace']) {
      expect(vo).toContain(field)
      expect(feApi).toContain(field)
    }
    // 主表只留核心列（含 profile/工作台），版本/MAC/sub/连接ID 在详情弹窗
    expect(page).toContain('label="Profile"')
    expect(page).toContain('label="工作台"')
    expect(page).toContain('openDetail(row)')
    expect(page).toContain('<el-dialog')
    for (const label of ['label="版本"', 'label="MAC"', 'label="用户 (sub)"', 'label="连接 ID"']) {
      expect(page).toContain(label)
    }
  })
})
