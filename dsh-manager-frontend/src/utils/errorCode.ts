/**
 * 错误码 → 中文提示映射（对齐后端 ErrorCode）。
 */

export const ERROR_MESSAGES: Record<number, string> = {
  0: 'success',
  40001: '参数校验失败',
  40101: '鉴权失败，请重新登录',
  40401: '会话不存在',
  40402: '模型不存在',
  40403: '版本不存在',
  40404: '反馈不存在',
  40901: '版本号已存在',
  42901: '提交过于频繁',
  50001: '服务内部错误',
}

export function errorMessage(code: number, fallback?: string): string {
  return ERROR_MESSAGES[code] ?? fallback ?? '未知错误'
}
