/**
 * 响应拦截器对「原始响应」（二进制下载）的处理。
 *
 * <p>背景：反馈详情页会逐张下载截图（responseType: 'blob'），
 * 插件包下载同样走 blob。这类响应体不是 ApiResult 结构，没有 code 字段。
 * 拦截器若继续按业务码判定，body.code 为 undefined → 既不等于 0 也不等于 40101
 * → 被当成失败并 reject → 反馈详情的截图永远显示「图片加载失败」。
 */
import { describe, expect, it } from 'vitest'
import type { AxiosResponse } from 'axios'
import instance, { extractBackendMessage } from '@/api/request'

/** 取出 axios 实例上注册的响应拦截器「成功分支」处理函数。 */
function responseHandler(): (r: AxiosResponse) => Promise<AxiosResponse> {
  const handler = instance.interceptors.response.handlers[0]
  if (!handler?.fulfilled) {
    throw new Error('响应拦截器未注册')
  }
  return handler.fulfilled as (r: AxiosResponse) => Promise<AxiosResponse>
}

/** 构造一个指定响应体与 responseType 的伪响应。 */
function fakeResponse(data: unknown, responseType?: string): AxiosResponse {
  return {
    data,
    status: 200,
    statusText: 'OK',
    headers: {},
    config: { responseType } as never,
  } as unknown as AxiosResponse
}

describe('响应拦截器 · 二进制响应放行', () => {
  it('blob 响应直接放行，不被当成失败 reject', async () => {
    const blob = new Blob([new Uint8Array([1, 2, 3])], { type: 'image/png' })
    const response = fakeResponse(blob, 'blob')

    const result = await responseHandler()(response)

    expect(result).toBe(response)
    expect(result.data).toBe(blob)
  })

  it('arraybuffer 响应直接放行', async () => {
    const buf = new ArrayBuffer(8)
    const response = fakeResponse(buf, 'arraybuffer')

    await expect(responseHandler()(response)).resolves.toBe(response)
  })

  it('text 响应直接放行', async () => {
    const response = fakeResponse('plain text', 'text')

    await expect(responseHandler()(response)).resolves.toBe(response)
  })

  it('普通 JSON 响应仍按业务码判定：code=0 放行', async () => {
    const response = fakeResponse({ code: 0, data: { id: 1 } }, 'json')

    await expect(responseHandler()(response)).resolves.toBe(response)
  })

  it('普通 JSON 响应仍按业务码判定：失败码 reject', async () => {
    const response = fakeResponse({ code: 50001, message: '服务内部错误' }, 'json')

    await expect(responseHandler()(response)).rejects.toThrow('服务内部错误')
  })
})

describe('响应拦截器 · 二进制失败响应仍显示后端原因', () => {
  it('blob 错误体中的 JSON message 可被还原', async () => {
    const blob = new Blob(
      [JSON.stringify({ code: 404, message: '附件不存在' })],
      { type: 'application/json' },
    )

    await expect(extractBackendMessage(blob)).resolves.toBe('附件不存在')
  })

  it('普通 ApiResult 对象的 message 不受影响', async () => {
    await expect(extractBackendMessage({ code: 50001, message: '服务内部错误' }))
      .resolves.toBe('服务内部错误')
  })

  it('JSON 字符串形态的错误体也能解析', async () => {
    await expect(extractBackendMessage('{"code":42901,"message":"提交过于频繁"}'))
      .resolves.toBe('提交过于频繁')
  })

  it('非 JSON 或空错误体回退给调用方通用提示', async () => {
    await expect(extractBackendMessage(new Blob(['<html>502</html>']))).resolves.toBeUndefined()
    await expect(extractBackendMessage(null)).resolves.toBeUndefined()
    await expect(extractBackendMessage({ code: 50001 })).resolves.toBeUndefined()
  })
})
