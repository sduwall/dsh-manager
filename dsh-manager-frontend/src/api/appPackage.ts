/**
 * 客户端安装包分发接口（/api/v1/client/app-package）。
 *
 * 与发布说明（release）分开：这里上传的是可执行安装程序，按 version + os + arch
 * 唯一；只有 PUBLISHED 的包会被 /latest 下发给客户端。
 */
import { post } from './request'
import type { AppPackageDownloadLog, AppPackageItem } from '@/types/api'

/** 管理列表（全状态） */
export function listAppPackages(): Promise<AppPackageItem[]> {
  return post<AppPackageItem[]>('/v1/client/app-package/list')
}

/** 上传安装程序（multipart，同 version+os+arch 覆盖）。 */
export function uploadAppPackage(form: FormData): Promise<AppPackageItem> {
  return post<AppPackageItem>('/v1/client/app-package/upload', form, { timeout: 120000 })
}

/** 发布 / 下线。 */
export function publishAppPackage(id: number): Promise<AppPackageItem> {
  return post<AppPackageItem>(`/v1/client/app-package/publish/${id}`)
}
export function offlineAppPackage(id: number): Promise<AppPackageItem> {
  return post<AppPackageItem>(`/v1/client/app-package/offline/${id}`)
}

/** 删除记录与磁盘文件。 */
export function deleteAppPackage(id: number): Promise<void> {
  return post<void>(`/v1/client/app-package/delete/${id}`)
}

/** 安装包下载记录（最近 limit 条，默认 100）。 */
export function listAppPackageDownloadLogs(limit = 100): Promise<AppPackageDownloadLog[]> {
  return post<AppPackageDownloadLog[]>('/v1/client/app-package/download-logs', { limit })
}
