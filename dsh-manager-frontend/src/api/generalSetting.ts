/**
 * 管控端「通用配置」接口契约（规模化版本）。
 * 路径：/api/v1/admin/general-config（AuthFilter 默认全验证，需有效 OIDC access_token）。
 *
 * 存储：tbl_dict 配置值（11 列不变）+ tbl_dict_version 全局版本号 + tbl_dict_his 行级变更历史。
 * 同步：DB 唯一权威源，Redis 只做广播唤醒与带版本只读快照，另有版本探测 / 全量校对兜底。
 *
 * 读路径按需化：先用 /version 探版本（响应极小），版本没变就不拉全量；
 * 配置页先拉 /blocks/meta 块清单，展开某块才取该块配置项；保存只 PATCH 脏字段。
 *
 * 控件显示名 / 类型 / 范围 / 下拉选项由本文件的 GENERAL_SCHEMA 按 code 内置，表里不存。
 * 新增配置项只需往 tbl_dict 插一行；未内置 schema 的项自动降级为文本框。
 */
import { get, post, put, patch } from './request'

export interface GeneralSetting {
  /** 平台名称：侧栏 logo / 顶栏标题 / 浏览器标题前缀 */
  platformName: string
  /** 默认首页：访问 "/" 时的落地路径 */
  defaultHome: string
  /** 每页候选行数（逗号分隔，如 10,20,50,100），第一个为默认每页条数 */
  pageSize: string
  /** 最大每页条数：后端 PageQuery 的硬上限，各页下拉也不超过它 */
  maxPageSize: string
  /** 页面默认轮询间隔（秒） */
  refreshInterval: string
  /** 内容区背景色相 0~360 */
  themeHue: string
  /** 是否显示发版轨迹新版本红点 */
  showReleaseDot: string
}

/** 后端不可达 / tbl_dict 缺行时的内置兜底值（与 GeneralSettingService.FALLBACK 一致）。 */
export const DEFAULT_GENERAL_SETTING: GeneralSetting = {
  platformName: '客户端管控台',
  defaultHome: '/online',
  pageSize: '10,20,50,100',
  maxPageSize: '100',
  refreshInterval: '30',
  themeHue: '210',
  showReleaseDot: 'true',
}

/** 全局 store 只需要这几个核心配置，避免每次拉全量字典。 */
export const CORE_SETTING_KEYS = [
  'platformName', 'defaultHome', 'pageSize', 'maxPageSize', 'refreshInterval', 'themeHue', 'showReleaseDot',
]

/** 一行字典记录（后端 DictBlockVO.Item）。 */
export interface DictItem {
  id: number
  /** dict_type_code */
  key: string
  /** dict_value */
  value: string
}

/** dict_type_name 相等的行归为一个块。 */
export interface DictBlock {
  type: string
  title: string
  sort: number
  items: DictItem[]
}

/** /blocks/meta 返回的轻量块清单：配置量大时先拉它做折叠懒加载。 */
export interface BlockMeta {
  type: string
  title: string
  sort: number
  count: number
}

/** tbl_dict_his 的一行，含变更前后的值。 */
export interface DictChange {
  id: number
  version: number
  code: string
  block: string
  oldValue: string
  newValue: string
  operation: 'UPDATE' | 'INSERT' | 'DELETE' | 'ROLLBACK'
  operator: string
  createTime: string
}

export type DictValueType = 'text' | 'textarea' | 'number' | 'switch' | 'select' | 'hue'

/** 控件元数据：按 dict_type_code 内置，不落库。 */
export interface DictSchema {
  label: string
  valueType: DictValueType
  min?: number
  max?: number
  options?: Array<{ label: string; value: string }>
  hint?: string
  /** 额外校验：返回文案即拦截保存，返回 null 通过（如「每页候选行数」这类多值配置）。 */
  check?: (value: string) => string | null
}

/** dict_value 是 varchar(100)，与后端 GeneralSettingService.MAX_VALUE_LENGTH 保持一致。 */
export const MAX_DICT_VALUE_LENGTH = 100

/**
 * 匿名放行清单的配置项 code（tbl_dict.dict_type_code）。
 * 只有后端 AuthFilter 消费，所以不放进 CORE_SETTING_KEYS / GeneralSetting 接口；
 * 配置页仍按块从 /blocks 拉到它。留空表示零豁免，故校验时不能按「必填」处理。
 */
export const AUTH_PERMIT_PATHS_KEY = 'authPermitAllPaths'

/** 放行清单所在块的块名（tbl_dict.dict_type_name），用于默认展开与缺失提示。 */
export const SECURITY_BLOCK_TITLE = '鉴权与安全'

/**
 * 反馈截图附件存储根目录的配置项 code（tbl_dict.dict_type_code）。
 * 后端 FeedbackAttachmentService 每次读写都实时读这一项，改完即时生效、无需重启；
 * 多集群通过 Redis 广播 + 版本探测收敛到同一个值。
 */
export const FEEDBACK_ATTACHMENT_DIR_KEY = 'feedbackAttachmentDir'

/** 附件存储路径所在块的块名（tbl_dict.dict_type_name）。 */
export const FEEDBACK_BLOCK_TITLE = '意见反馈'

const HOME_OPTIONS: Array<{ label: string; value: string }> = [
  { label: '实时在线监控', value: '/online' },
  { label: '版本分布统计', value: '/stats/version' },
  { label: '异常追踪', value: '/exceptions' },
  { label: '插件与技能分析', value: '/capability' },
  { label: '模型管理', value: '/models' },
  { label: '插件市场管理', value: '/plugins' },
  { label: '用户反馈', value: '/feedback' },
  { label: '发版轨迹', value: '/releases' },
  { label: '通用配置', value: '/general-config' },
  { label: '限流配置', value: '/rate-limit-config' },
  { label: '埋点配置', value: '/track-config' },
]

/** 「每页候选行数」的内置兜底：10 / 20 / 50 / 100，第一个即默认每页条数。 */
export const DEFAULT_PAGE_SIZE_OPTIONS = [10, 20, 50, 100]

/**
 * 「最大每页条数」的默认值，与后端 PageSizePolicy.DEFAULT_MAX 一致。
 * 这个值本身可以在通用配置里改（「最大每页条数」那一项），后端 PageQuery 直接按它校验。
 */
export const DEFAULT_MAX_PAGE_SIZE = 100

/**
 * 「最大每页条数」允许设到多大：再大就接近全表扫描了，留这个天花板防止误配把库拖死。
 * 想放开得同时改后端 PageSizePolicy.CEILING。
 */
export const MAX_PAGE_SIZE_CEILING = 1000

/** 候选行数的分隔符：半角/全角逗号、分号、顿号、空白都算，管理员手输不用切输入法。 */
const PAGE_SIZE_SPLIT = /[,，;；、\s]+/

/**
 * 解析「每页候选行数」配置：逗号 / 分号 / 空格 / 换行分隔的正整数。
 * 去重升序，超出「最大每页条数」与非数字项直接丢弃；全空时退回内置档位。
 * 页面下拉直接吃这个结果，所以管理员新增档位后各页立即多出一个选项。
 */
export function parsePageSizeOptions(
  raw: string | null | undefined,
  max: number = DEFAULT_MAX_PAGE_SIZE,
): number[] {
  const out = new Set<number>()
  for (const seg of String(raw ?? '').split(PAGE_SIZE_SPLIT)) {
    if (!seg) continue
    const n = Number(seg)
    if (!Number.isInteger(n) || n < 1 || n > max) continue
    out.add(n)
  }
  const list = [...out].sort((a, b) => a - b)
  return list.length ? list : [...DEFAULT_PAGE_SIZE_OPTIONS]
}

/**
 * 规范化「每页候选行数」：按数值去重升序后重新拼接。
 * 保存前就调一遍，入库和输入框里都是 10,20,40,50,100 这种顺眼的顺序，
 * 免得管理员随手往后追加 40、30 之后越看越乱。含非整数项时原样返回，交给校验报错。
 */
export function normalizePageSizeOptions(raw: string): string {
  const nums = new Set<number>()
  for (const seg of String(raw ?? '').split(PAGE_SIZE_SPLIT)) {
    if (!seg) continue
    const n = Number(seg)
    if (!Number.isInteger(n)) return String(raw ?? '').trim()
    nums.add(n)
  }
  return [...nums].sort((a, b) => a - b).join(',')
}

/** 保存前校验「每页候选行数」：至少一项、每项为不超过上限的整数。 */
export function validatePageSizeOptions(raw: string, max: number = MAX_PAGE_SIZE_CEILING): string | null {
  const segs = String(raw ?? '').split(PAGE_SIZE_SPLIT).filter(Boolean)
  if (!segs.length) return '每页候选行数至少要填一项，如 10,20,50,100'
  for (const seg of segs) {
    const n = Number(seg)
    if (!Number.isInteger(n) || n < 1 || n > max) {
      return `每页候选行数含非法项「${seg}」：只能是 1~${max} 的整数，且不能超过「最大每页条数」`
    }
  }
  return null
}

/** 预置配置项的显示与校验规则；表里新增的行若未在此登记，页面降级为文本框。 */
export const GENERAL_SCHEMA: Record<string, DictSchema> = {
  platformName: {
    label: '平台名称', valueType: 'text',
    hint: '显示在侧栏、顶栏标题与浏览器标签页',
  },
  defaultHome: {
    label: '默认首页', valueType: 'select', options: HOME_OPTIONS,
    hint: '访问根路径 / 时跳转的页面',
  },
  pageSize: {
    label: '每页候选行数', valueType: 'text', check: validatePageSizeOptions,
    hint: '逗号分隔，如 10,20,50,100（默认）；各列表页「每页条数」下拉就按这里展示，'
      + '新增一个值各页就多一个可选档位；第一个是默认每页条数，单项不能超过「最大每页条数」',
  },
  maxPageSize: {
    label: '最大每页条数', valueType: 'number', min: 10, max: MAX_PAGE_SIZE_CEILING,
    hint: '后端分页校验的硬上限，也是各页「每页条数」下拉的最大档位；改它会立刻影响所有接口，'
      + '保存时需要二次确认。调大前先评估列表查询与导出的压力',
  },
  refreshInterval: {
    label: '默认轮询间隔（秒）', valueType: 'number', min: 5, max: 3600,
    hint: '在线监控等页面手动开启轮询时的周期',
  },
  themeHue: {
    label: '内容区背景色相', valueType: 'hue', min: 0, max: 360,
    hint: '右下角色条仍可单独设置本浏览器偏好，优先级高于此处',
  },
  showReleaseDot: {
    label: '发版红点提示', valueType: 'switch',
    hint: '有新版本时在发版轨迹菜单显示红点',
  },
  [AUTH_PERMIT_PATHS_KEY]: {
    label: '鉴权放行路径', valueType: 'textarea',
    hint: '逗号 / 分号 / 换行分隔的 Ant 路径（支持 **）；留空 = 所有接口都需登录；'
      + '保存后各节点即时生效、无需重启。禁止 /** 全局通配；'
      + '移除注册接口会导致无法自助注册，请勿放行用户/角色/权限管理接口。',
  },
  oidcAccessTokenTtl: {
    label: '访问令牌有效期（秒）', valueType: 'number', min: 60, max: 86400,
    hint: 'access_token 有效期，默认 3600（1 小时）。仅影响新签发的令牌，已签发令牌在到期前仍有效；'
      + '调短可让权限变更更快生效。IdP 约 10 秒内轮询生效，启用 Redis 订阅时近实时。',
  },
  oidcIdTokenTtl: {
    label: '身份令牌有效期（秒）', valueType: 'number', min: 60, max: 86400,
    hint: 'id_token 有效期，默认 3600（1 小时）。仅影响新签发的令牌。',
  },
  oidcRefreshTokenTtl: {
    label: '刷新令牌有效期（秒）', valueType: 'number', min: 3600, max: 31536000,
    hint: 'refresh_token 有效期，默认 2592000（30 天）；刷新时轮换，旧刷新令牌立即失效。'
      + '仅影响新签发的刷新令牌，已落库的旧令牌到期时间不变。',
  },
  oidcCodeTtl: {
    label: '授权码有效期（秒）', valueType: 'number', min: 30, max: 3600,
    hint: 'Authorization Code 有效期，默认 300（5 分钟），一次性使用。',
  },
  oidcSessionTtl: {
    label: 'SSO 会话有效期（秒）', valueType: 'number', min: 300, max: 604800,
    hint: '浏览器 SSO 登录会话 Cookie 有效期，默认 43200（12 小时）；到期后需重新登录。',
  },
  [FEEDBACK_ATTACHMENT_DIR_KEY]: {
    label: '反馈截图存储路径', valueType: 'text',
    hint: '意见反馈截图的存放根目录；改完即时生效、无需重启，各节点自动收敛。'
      + '相对路径基于后端进程工作目录（单实例适用）；'
      + '多集群部署请填共享存储的绝对路径（如 /mnt/shared/feedback-attachments），否则各节点附件互不可见。'
      + '切换目录只影响之后的上传，旧附件需先迁移文件再切换。',
  },
}

export function schemaFor(key: string): DictSchema {
  return GENERAL_SCHEMA[key] ?? { label: key, valueType: 'text' }
}

/** 当前全局版本号：极轻的单行查询，前端据此判断是否需要重新拉配置。 */
export function getGeneralVersion(): Promise<number> {
  return get<number>('/v1/admin/general-config/version')
}

/** 扁平值：不传 keys 取全量（兼容旧调用方），传 keys 只取指定项。 */
export function getGeneralSetting(keys?: string[]): Promise<Record<string, string>> {
  return get<Record<string, string>>('/v1/admin/general-config', {
    params: keys?.length ? { keys: keys.join(',') } : undefined,
  })
}

/** 全量保存（兼容旧调用方）：服务端内部仍只写真正变化的行。 */
export function saveGeneralSetting(payload: Record<string, string>): Promise<Record<string, string>> {
  return put<Record<string, string>>('/v1/admin/general-config', payload)
}

/** 增量保存：只提交脏字段，响应也只回传这些字段的新值。 */
export function patchGeneralSetting(payload: Record<string, string>): Promise<Record<string, string>> {
  return patch<Record<string, string>>('/v1/admin/general-config', payload)
}

export function getGeneralBlockMeta(): Promise<BlockMeta[]> {
  return get<BlockMeta[]>('/v1/admin/general-config/blocks/meta')
}

/**
 * 取全部块、指定块或按关键字搜索（服务端内存过滤，无 DB 查询）。
 * codes 是前端按「中文显示名」命中后换算出的配置 code 列表：
 * 显示名由 GENERAL_SCHEMA 内置、不落库，故由前端传入让服务端一并参与匹配。
 */
export function getGeneralBlocks(type?: string, keyword?: string, codes?: string[]): Promise<DictBlock[]> {
  return get<DictBlock[]>('/v1/admin/general-config/blocks', {
    params: {
      ...(type ? { type } : {}),
      ...(keyword ? { keyword } : {}),
      ...(codes?.length ? { codes: codes.join(',') } : {}),
    },
  })
}

export function getGeneralChanges(params?: { code?: string; limit?: number }): Promise<DictChange[]> {
  return get<DictChange[]>('/v1/admin/general-config/changes', { params })
}

/** 撤销某一次保存：回滚本身也追加一条 ROLLBACK 历史。 */
export function rollbackGeneralSetting(version: number): Promise<Record<string, string>> {
  return post<Record<string, string>>('/v1/admin/general-config/rollback', undefined, {
    params: { version },
  })
}
