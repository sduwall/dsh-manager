/**
 * 审计导出返回值的解包回归。
 *
 * <p>背景：审计导出（导出全部 / 导出选中）都走 `responseType: 'blob'`。响应拦截器对
 * 二进制响应原样放行，axios 解析结果就是 `AxiosResponse`，真正的文件在 `response.data`。
 * 早先这里用通用的 `get<Blob>()`，它按 ApiResult 信封取 `res.data.data` —— 对 Blob 取
 * `.data` 恒为 undefined，于是 `URL.createObjectURL(undefined)` 抛错，页面只弹
 * 「导出选中记录失败」，可网络面板里明明是 200 + 正确 CSV。
 */
import { beforeEach, describe, expect, it, vi } from 'vitest'

const csvBlob = new Blob(['\uFEFF时间\n'], { type: 'text/csv' })
const getMock = vi.fn()

vi.mock('@/api/request', () => ({
  default: { get: (...args: unknown[]) => getMock(...args) },
  get: vi.fn(),
}))

const { exportAuditLogs } = await import('@/api/audit')

describe('exportAuditLogs', () => {
  beforeEach(() => {
    getMock.mockReset()
  })

  it('返回 AxiosResponse.data 里的 Blob，而不是 ApiResult.data.data', async () => {
    getMock.mockResolvedValue({ data: csvBlob })
    await expect(exportAuditLogs({ ids: '17' })).resolves.toBe(csvBlob)
  })

  it('请求带 responseType=blob 与 ids 参数', async () => {
    getMock.mockResolvedValue({ data: csvBlob })
    await exportAuditLogs({ ids: '17,18' })
    const [url, config] = getMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/v1/audit/export')
    expect(config.responseType).toBe('blob')
    expect(config.params).toEqual({ ids: '17,18' })
  })

  it('不传 ids 时按筛选导出（params 里没有 ids 字段）', async () => {
    getMock.mockResolvedValue({ data: csvBlob })
    await exportAuditLogs({ module: 'plugin' })
    const [, config] = getMock.mock.calls[0] as [string, { params: Record<string, unknown> }]
    expect(config.params).toEqual({ module: 'plugin' })
    expect(config.params).not.toHaveProperty('ids')
  })
})
