import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

/**
 * 版本分布统计契约（设备口径重构）：
 * 1. 前端类型定义使用新字段（deviceCount/sessionCount/latest + 汇总 KPI），不再有旧 totalCount；
 * 2. 请求参数与后端 DTO 都不再使用 status 作为筛选维度；
 * 3. 后端占比按设备数（deviceCount）而非会话数计算，且版本按 semver 倒序展示；
 * 4. 最新版本判定复用 VersionCompareUtil，与「版本情况」页口径一致。
 */
const root = process.cwd()
const read = (p: string) => readFileSync(resolve(root, p), 'utf-8')

describe('版本分布统计（设备口径）', () => {
  it('前端类型含新指标字段，且不再暴露旧 totalCount', () => {
    const api = read('src/types/api.ts')
    const versionStat = api.slice(api.indexOf('export interface VersionStat {'), api.indexOf('export interface ExceptionSession'))
    expect(versionStat).toContain('deviceCount: number')
    expect(versionStat).toContain('sessionCount: number')
    expect(versionStat).toContain('latest: boolean')
    expect(versionStat).not.toContain('totalCount')
    // 汇总 KPI
    expect(versionStat).toContain('totalDevices: number')
    expect(versionStat).toContain('latestCoverageRatio: number')
  })

  it('前端请求参数与后端 DTO 不再按 status 过滤', () => {
    const feApi = read('src/api/stats.ts')
    const beDto = read('../dsh-manager-backend/src/main/java/com/dsh/manager/domain/dto/VersionStatsCondition.java')
    // 字段虽为兼容保留，但均标注废弃，页面不再发送该参数
    expect(feApi).toContain('已废弃')
    expect(beDto).toMatch(/@Deprecated[\s\S]*private String status/)
    const page = read('src/views/VersionStats.vue')
    expect(page).not.toContain('status.value')
    expect(page).not.toContain('label="超时"')
  })

  it('占比按设备数计算，且版本按 semver 倒序排列', () => {
    const service = read('../dsh-manager-backend/src/main/java/com/dsh/manager/service/query/StatsQueryService.java')
    expect(service).toContain('vo.getDeviceCount() / grandTotal')
    expect(service).toContain('new VersionStatsResultVO(devices, totalDevices')
    expect(service).toContain('VersionCompareUtil.compare(b.getClientVersion(), a.getClientVersion())')
  })

  it('装机与流量两种口径分开查询，避免量纲混算', () => {
    const mapper = read('../dsh-manager-backend/src/main/resources/mapper/ClientSessionReportMapper.xml')
    expect(mapper).toContain('selectDeviceVersionStats')
    expect(mapper).toContain('selectSessionVersionStats')
    // 装机口径用 derived table 先按设备收敛到最新登录
    expect(mapper).toMatch(/MAX\(login_time\)[\s\S]*GROUP BY client_id/)
    // 版本分布的筛选片段不含 status（其它查询的 c.status 不受影响）
    const filterBlock = mapper.slice(
      mapper.indexOf('<sql id="versionStatsFilter">'),
      mapper.indexOf('</sql>', mapper.indexOf('<sql id="versionStatsFilter">')),
    )
    expect(filterBlock).not.toContain('c.status')
  })

  it('最新版本判定复用 VersionCompareUtil，与版本情况页一致', () => {
    const service = read('../dsh-manager-backend/src/main/java/com/dsh/manager/service/query/StatsQueryService.java')
    expect(service).toContain('releaseNoteService.latest()')
    expect(service).toContain('VersionCompareUtil.compare(vo.getClientVersion(), latestVersion)')
  })
})
