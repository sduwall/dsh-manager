import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createModel, deleteModel, listModels, updateModel } from '@/api/model'
import { post } from '@/api/request'

vi.mock('@/api/request', () => ({
  post: vi.fn(() => Promise.resolve(undefined)),
}))

const postMock = vi.mocked(post)

describe('api/model', () => {
  beforeEach(() => {
    postMock.mockClear()
  })

  it('listModels 提交分页与筛选条件', async () => {
    const params = { page: 2, size: 10, displayModelId: 'gpt-4o', modelType: 'chat' }
    await listModels(params)
    expect(postMock).toHaveBeenCalledWith('/v1/client/model/list', params)
  })

  it('createModel 提交完整表单，含生效时间区间', async () => {
    const payload = {
      displayModelId: 'gpt-4o',
      realModelId: 'doubao-pro',
      modelType: 'chat',
      effectivePeriods: [{ startHour: 1, endHour: 4 }],
      remark: '备注',
    }
    await createModel(payload)
    expect(postMock).toHaveBeenCalledWith('/v1/client/model/create', payload)
  })

  it('updateModel 的 id 拼在路径上，payload 走请求体', async () => {
    const payload = { displayModelId: 'gpt-4o', realModelId: 'doubao-pro' }
    await updateModel(12, payload)
    expect(postMock).toHaveBeenCalledWith('/v1/client/model/update/12', payload)
  })

  it('deleteModel 仅传 id 路径，无请求体', async () => {
    await deleteModel(9)
    expect(postMock).toHaveBeenCalledWith('/v1/client/model/delete/9')
  })

  it('接口直接返回 post 的结果', async () => {
    const page = { total: 1, list: [] }
    postMock.mockResolvedValueOnce(page)
    await expect(listModels({})).resolves.toBe(page)
  })
})
