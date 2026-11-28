/**
 * 与后端接口契约对齐的类型定义（依据 requirements/20260820_api.md 第 9 节，位于本模块 requirements 目录）。
 * 手工对齐，避免引入代码生成复杂度。
 */

export interface ApiResult<T> {
  code: number
  message: string
  data: T | null
}

export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  size: number
}

export type SessionStatus = 'ONLINE' | 'CLOSED' | 'TIMEOUT' | 'SUPERSEDED'
export type ReportType = 'LOGIN' | 'HEARTBEAT' | 'CLOSE' | 'TIMEOUT' | 'SUPERSEDED'

export interface OnlineSession {
  clientId: string
  /** 客户端上报携带的 API Key（仅作上报信息展示/审计，不参与鉴权） */
  apiKey?: string
  userId?: string
  userName?: string
  department?: string
  tenantId?: string
  userIp?: string
  clientVersion?: string
  loginTime: string
  closeTime?: string
  onlineDuration: number
  exceptionInfo?: string
  status: SessionStatus
  lastHeartbeatTime?: string
  reportTime?: string
}

export interface KeyCount {
  key: string
  count: number
}

export interface OnlineSummary {
  onlineTotal: number
  byTenant: KeyCount[]
  byDepartment: KeyCount[]
  byVersion: KeyCount[]
}

export interface TimelineItem {
  reportType: ReportType
  reportTime: string
  serverTime: string
  /** 该次上报携带的 API Key（仅作上报信息展示/审计，不参与鉴权） */
  apiKey?: string
  onlineDuration?: number
  userIp?: string
  clientVersion?: string
  exceptionInfo?: string
}

export interface TimelineResult extends PageResult<TimelineItem> {
  truncated: boolean
}

export interface VersionStat {
  clientVersion: string
  /** 活跃设备数：窗口内最后一次登录落在该版本的去重设备数（主指标） */
  deviceCount: number
  /** 在线设备数：上述设备中当前 ONLINE 的去重设备数 */
  onlineCount: number
  /** 会话次数：窗口内该版本上报的会话行数（流量辅助指标） */
  sessionCount: number
  /** 装机占比 = deviceCount / 全部活跃设备数（0~1） */
  ratio: number
  /** 是否为最新版本 */
  latest: boolean
}

export interface VersionStatsResult {
  list: VersionStat[]
  /** 活跃设备总数（去重） */
  totalDevices: number
  /** 在线设备总数（去重） */
  onlineDevices: number
  /** 会话总次数 */
  sessionTotal: number
  /** 最新版本（无已发布版本时为 null） */
  latestVersion: string | null
  /** 最新覆盖率 = 最新版本设备数 / totalDevices（0~1） */
  latestCoverageRatio: number
}

export interface ExceptionSession extends OnlineSession {}

/**
 * 能力生态分析 · 核心指标卡
 *  - count / installCount / invokeCount 与 useRatio 联合作为 4 块指标卡数据源
 *  - weekRatio / installWeekRatio / invokeWeekRatio：与上一周期（等长且紧邻）的环比百分比
 *    正值表示上升，负值表示下降；上期为 0 时为 null，前端显示「较XX 新增」（保留对比周期上下文）。
 *  - useRatioWeekRatio：安装成功率的**百分点差**（非相对增长率），单位也是「个百分点」。
 *  - type 字段决定显示"插件"还是"技能"语义。
 */
export interface CapabilityOverview {
  /** 统计类型：PLUGIN 插件 / SKILL 技能 */
  type: 'PLUGIN' | 'SKILL'
  /** 数量：统计周期内「有效」的插件/技能数（存在用户已安装成功且未卸载），随周期变化 */
  count: number
  /** 安装次数：统计周期内的累计安装操作次数（含失败） */
  installCount: number
  /** 调用次数：统计周期内的累计调用次数（含失败，与安装次数口径对称） */
  invokeCount: number
  /** 安装成功率：安装成功次数 / 安装操作次数 × 100%（百分比 0~100；周期内无安装时为 null） */
  useRatio: number | null
  /** 有效数量 · 环比 %（上期为 0 时为 null，表示「新增」而非持平） */
  weekRatio: number | null
  /** 安装次数 · 环比 %（上期为 0 时为 null） */
  installWeekRatio: number | null
  /** 调用次数 · 环比 %（上期为 0 时为 null） */
  invokeWeekRatio: number | null
  /** 安装成功率 · 百分点差（如 94.2 → 95.6 记为 +1.4；不是相对增长率） */
  useRatioWeekRatio: number | null
}

/**
 * 使用热度 TOP10 数据点
 *  - 同一指标支持"调用次数 / 使用用户数"切换，前端通过 metric 参数请求对应排序的明细
 */
export interface TopItem {
  /** 排名（1-based） */
  rank: number
  /** 插件/技能名称 */
  name: string
  /** 所属类型（与 type 对应） */
  type: 'PLUGIN' | 'SKILL'
  /** 调用次数 */
  invokeCount: number
  /** 使用用户数 */
  userCount: number
}

/**
 * 折线 / 柱状趋势通用数据点
 *  - 适用于「安装趋势」（柱 + 折线叠加）和「使用趋势」（双 Y 轴折线）
 *  - 日期以 yyyy-MM-dd 形式给出，前端根据统计周期动态显示标签
 */
export interface TrendItem {
  /** 日期（yyyy-MM-dd） */
  date: string
  /** 安装数量（用于安装趋势柱状图） */
  installCount?: number
  /** 安装数量增长率（百分比，用于安装趋势折线图，正负均可） */
  installGrowth?: number
  /** 调用次数（用于使用趋势主轴） */
  invokeCount?: number
  /** 使用用户数（用于使用趋势次轴） */
  userCount?: number
}

/**
 * 本地安装分布区间桶
 *  - 安装分布（按用户安装数量区间统计）：如 0-5 个、6-10 个 … 26+ 个
 *  - 安装趋势（按日期）也可复用该结构，前端根据 metric 参数走对应分支
 */
export interface DistributionBucket {
  /** 区间标签（如 "0-5 个"、"06-01"，根据 metric 不同而不同） */
  label: string
  /** 用户数 */
  userCount: number
  /** 安装数（仅安装分布使用） */
  installCount?: number
}

/**
 * 明细页行 · 与表格列对齐
 */
export interface CapabilityDetailRow {
  /** 能力编码（同名能力项靠它区分展示；空码项后端已兜底为 name） */
  capCode: string
  /** 插件/技能名称 */
  name: string
  /** 所属类型 */
  type: 'PLUGIN' | 'SKILL'
  /** 调用量 */
  invokeCount: number
  /** 使用用户数 */
  userCount: number
  /** 安装成功率（百分比 0~100；周期内无安装记录时为 0，不返回 null） */
  useRatio: number | null
  /** 调用成功率（百分比 0~100）= 调用成功数 / 调用总数；周期内无调用记录时为 0 */
  invokeSuccessRatio: number | null
}

/**
 * 单个插件/技能明细（含每日趋势），通过 by-name 接口获取
 */
export interface CapabilityDetailInfo extends CapabilityDetailRow {
  /** 每日调用/用户趋势（前端 master-detail 右侧详情图使用） */
  daily: TrendItem[]
  /** 首次发布或最近一次更新时间（ISO，可选） */
  recentActiveTime?: string
  /** 简述，可选 */
  description?: string
}

export interface CapabilityDetailResult extends PageResult<CapabilityDetailRow> {}

/**
 * 模型生效时间区间入参（每天的小时区间，左闭右开）。
 *
 * 如 `{startHour: 1, endHour: 4}` 表示每天 1:00~3:59 生效，4 点起不生效。
 * startHour 取 0~23，endHour 取 1~24（24 表示生效至当天 23:59），须 startHour < endHour。
 */
export interface EffectivePeriod {
  startHour: number
  endHour: number
}

/** 模型生效时间区间出参（字段名同入参，取值为带分钟的字符串，如 `1:00`） */
export interface EffectivePeriodView {
  startHour: string
  endHour: string
}

export interface ModelInfo {
  id: number
  displayModelId: string
  realModelId: string
  /** 模型类型，如 文本、多模态 */
  modelType?: string
  /** 空数组/未返回表示全天生效 */
  effectivePeriods?: EffectivePeriodView[]
  remark?: string
  createBy?: string
  updateBy?: string
  createTime?: string
  updateTime?: string
}

/* ==================== 发版轨迹 ==================== */

/** 版本更新内容分节 key：新增功能 / 修复 / 其他变动 */
export type ReleaseSectionKey = 'FEATURE' | 'FIX' | 'OTHER'

/** 版本状态：草稿 / 已发布 / 已下线 */
export type ReleaseStatus = 'DRAFT' | 'PUBLISHED' | 'OFFLINE'

/**
 * 版本更新内容分节
 *  - items 保留 Markdown 行内语法（加粗、行内代码、链接），由前端渲染为格式化内容
 *  - 服务端同时返回 contentHtml（已净化），供无 Markdown 能力的客户端直接使用
 */
export interface ReleaseSection {
  key: ReleaseSectionKey
  label: string
  items: string[]
}

export interface ReleaseNote {
  id: number
  version: string
  title?: string
  /** 发布日期 yyyy-MM-dd */
  releaseDate?: string
  publishTime?: string
  status: ReleaseStatus
  statusLabel?: string
  /** 是否为最新版本（服务端查询时计算，不落库） */
  latest: boolean
  /** 是否为近期新版本（发布时间在 NEW 标记天数内） */
  newFlag: boolean
  /** 更新内容 Markdown 原文 */
  contentMd?: string
  /** 结构化分节 */
  sections: ReleaseSection[]
  /** 服务端渲染 + 净化的 HTML（渲染兜底） */
  contentHtml?: string
  createBy?: string
  updateBy?: string
  createTime?: string
  updateTime?: string
}

export interface ReleaseQueryParams {
  page?: number
  size?: number
  keyword?: string
  status?: ReleaseStatus
  /** 管理端查看草稿/已下线版本时传 true */
  includeDraft?: boolean
  /** 发布时间起 yyyy-MM-dd HH:mm:ss */
  startTime?: string
  /** 发布时间止 yyyy-MM-dd HH:mm:ss */
  endTime?: string
}

export interface ReleaseSavePayload {
  version: string
  title?: string
  /** yyyy-MM-dd */
  releaseDate?: string
  contentMd: string
  /** true 立即发布，false 存草稿 */
  publishNow?: boolean
}

/* ==================== 用户反馈 ==================== */

/** 反馈问题类型（低分场景归类） */
export type FeedbackIssueType = 'CRASH' | 'PERF_SLOW' | 'FUNCTION_ERROR' | 'DATA_ERROR' | 'UI_UX' | 'OTHER'

/** 反馈处理状态：待处理 / 处理中 / 已处理 */
export type FeedbackStatus = 'PENDING' | 'PROCESSING' | 'DONE'

export interface FeedbackPayload {
  /** 评分 1~5（必填） */
  rating: number
  content?: string
  issueTypes?: FeedbackIssueType[]
  feedbackType?: string
  severity?: string
  modulePath?: string
  contact?: string
  clientVersion?: string
  source?: 'WEB' | 'CLIENT'
  /** 环境信息（UA/分辨率/页面地址），由前端采集 */
  envInfo?: string
  /** 幂等键，一次弹窗生命周期内固定 */
  fingerprint?: string
  /** 用户ID（选填，由客户端登录态携带） */
  userId?: string
  /** 用户名（选填） */
  userName?: string
  /** 部门（选填） */
  department?: string
  /** 租户ID（选填） */
  tenantId?: string
}

export interface FeedbackSubmitResult {
  id: number
  /** true 表示命中幂等键，返回的是原记录 */
  duplicated: boolean
  createTime?: string
}

/** 反馈截图附件（文件落磁盘，url 为带鉴权的下载接口） */
export interface FeedbackAttachment {
  id: number
  feedbackId: number
  fileName: string
  contentType?: string
  fileSize?: number
  url: string
  createTime?: string
}

/** 反馈对话流消息：USER 追评 / ADMIN 回复 / SYSTEM 状态轨迹 */
export interface FeedbackReply {
  id: number
  feedbackId: number
  senderType: 'USER' | 'ADMIN' | 'SYSTEM'
  senderName?: string
  content: string
  /** 当前查看者是否为发送方（客户端据此决定气泡左右） */
  mine: boolean
  createTime?: string
}

export interface FeedbackItem {
  id: number
  rating: number
  ratingLabel?: string
  content?: string
  issueTypes?: string[]
  issueTypeLabels?: string
  /** 反馈类型 code / 文案 */
  feedbackType?: string
  feedbackTypeLabel?: string
  /** 严重程度 code / 文案 */
  severity?: string
  severityLabel?: string
  /** 模块 / 页面定位 */
  modulePath?: string
  /** 截图附件（详情返回） */
  attachments?: FeedbackAttachment[]
  contact?: string
  clientVersion?: string
  source?: string
  envInfo?: string
  ip?: string
  userId?: string
  userName?: string
  department?: string
  tenantId?: string
  status?: string
  statusLabel?: string
  /** 回复条数（列表页由服务端批量聚合） */
  replyCount?: number
  /** 对话流（仅详情返回） */
  replies?: FeedbackReply[]
  createTime?: string
  updateTime?: string
}

export interface FeedbackQueryParams {
  page?: number
  size?: number
  rating?: number
  minRating?: number
  maxRating?: number
  status?: string
  statuses?: string[]
  source?: string
  /** 问题类型筛选（单选） */
  issueType?: string
  /** 反馈类型筛选 */
  feedbackType?: string
  /** 严重程度筛选 */
  severity?: string
  /** 模块 / 页面定位筛选（模糊） */
  modulePath?: string
  /** 关键词：意见内容 / 联系方式 / 用户名 / 回复内容 */
  keyword?: string
  /** 提交人 */
  userId?: string
  userName?: string
  department?: string
  tenantId?: string
  /** 客户端 */
  clientVersion?: string
  ip?: string
  /** 提交时间 */
  startTime?: string
  endTime?: string
  /** 更新时间 */
  updateStartTime?: string
  updateEndTime?: string
  /** 回复时间 */
  replyStartTime?: string
  replyEndTime?: string
  /** 有无回复 */
  hasReply?: boolean
  /** 回复人 */
  replyUserId?: string
  /** 回复内容关键词 */
  replyKeyword?: string
  /** 对话消息类型（回复流水用） */
  senderType?: 'USER' | 'ADMIN' | 'SYSTEM'
  /** 排序 */
  orderBy?: 'createTime' | 'updateTime' | 'rating'
  orderDirection?: 'asc' | 'desc'
}

/** 回复流水行：一条对话消息 + 所属反馈摘要 */
export interface FeedbackReplyRow {
  id: number
  feedbackId: number
  senderType: 'USER' | 'ADMIN' | 'SYSTEM'
  senderId?: string
  senderName?: string
  content: string
  createTime?: string
  rating?: number
  status?: string
  statusLabel?: string
  userId?: string
  userName?: string
  feedbackContent?: string
  source?: string
}

/** 用户聚合行（用户会话页左侧） */
export interface FeedbackUserAgg {
  userId: string
  userName?: string
  department?: string
  tenantId?: string
  feedbackCount: number
  replyCount: number
  lastTime?: string
}

/** 用户会话时间线消息（跨反馈合并） */
export interface FeedbackTimelineMessage {
  /** FEEDBACK 原始反馈 / REPLY 对话消息 */
  kind: 'FEEDBACK' | 'REPLY'
  /** FEEDBACK=反馈ID，REPLY=回复ID */
  id: number
  feedbackId: number
  senderType: 'USER' | 'ADMIN' | 'SYSTEM'
  senderName?: string
  content: string
  createTime?: string
  rating?: number
  status?: string
  statusLabel?: string
  source?: string
  feedbackTypeLabel?: string
  severityLabel?: string
  modulePath?: string
  attachments?: FeedbackAttachment[]
}

/** 反馈统计概览（统计范围与列表筛选一致） */
export interface FeedbackSummary {
  total: number
  /** 平均评分（保留 1 位小数） */
  avgRating: number
  pendingCount: number
  processingCount: number
  doneCount: number
  /** 低分数量（评分 ≤ 2） */
  lowRatingCount: number
}

/** 限流维度：IP / TOKEN / CLIENT / GLOBAL / API（API 按接口独立限额） */
export type RateLimitScope = 'IP' | 'TOKEN' | 'CLIENT' | 'GLOBAL' | 'API'

/** 限流规则（全局 API 限流） */
export interface ApiRateLimitRule {
  id: number
  name: string
  /** Ant 风格路径匹配，如 /api/v1/client/feedback/submit 或 /api/v1/client/** */
  pathPattern: string
  scope: RateLimitScope
  /** 窗口内允许的最大请求数 */
  limitCount: number
  /** 限流窗口（秒） */
  windowSeconds: number
  /** 1=启用 0=停用 */
  enabled: number
  createBy?: string
  updateBy?: string
  createTime?: string
  updateTime?: string
}

/** 限流规则保存（新增/编辑） */
export interface ApiRateLimitRuleSavePayload {
  name: string
  pathPattern: string
  scope: RateLimitScope
  limitCount: number
  windowSeconds: number
  enabled?: boolean
}

/* ==================== 设置模块：限流兜底设置 ==================== */

/** 兜底计数器类型：DB（数据库集中计数）/ LOCAL（进程内内存，按机器数分摊） */
export type RateLimitFallback = 'DB' | 'LOCAL'

/** 限流兜底设置（全局单行，Redis 不可用时的兜底策略） */
export interface ApiRateLimitSetting {
  id: number
  /** 兜底计数器类型：DB / LOCAL */
  fallback: RateLimitFallback
  /** 本地兜底(LOCAL)时的集群机器个数 */
  nodeCount: number
  createTime?: string
  updateTime?: string
}

/** 限流兜底设置保存（实时修改并落库） */
export interface ApiRateLimitSettingSavePayload {
  fallback: RateLimitFallback
  nodeCount: number
}

/* ==================== 埋点模块：埋点配置 ==================== */

/** 埋点配置（tbl_track_config，SDK 低频拉取后本地缓存） */
export interface TrackConfigItem {
  id: number
  /** 应用标识，SDK 按 appId 拉取 */
  appId: string
  /** 事件名，与上报 event 字段一致 */
  event: string
  /** 事件中文说明 */
  eventDesc?: string
  /** 1=采集 0=关闭 */
  enabled: number
  /** 采样率 [0,1]，1=全采 */
  sampleRate: number
  /** 允许采集的维度白名单（JSON 数组文本），null=不限制 */
  allowDimensions?: string | null
  remark?: string
  createTime?: string
  updateTime?: string
}

/** 埋点配置保存（新增/编辑） */
export interface TrackConfigSavePayload {
  appId: string
  event: string
  eventDesc?: string
  enabled?: boolean
  sampleRate: number
  /** 空数组表示不限制维度 */
  allowDimensions?: string[]
  remark?: string
}

/** 客户端安装包（按 version + os + arch 唯一） */
export interface AppPackageItem {
  id: number
  version: string
  /** windows / macos / linux，与 std::env::consts::OS 一致 */
  os: string
  /** x86_64 / aarch64 / universal，空串表示通用包 */
  arch: string
  fileName: string
  fileSize: number
  sha256: string
  status: 'DRAFT' | 'PUBLISHED' | 'OFFLINE'
  notes?: string | null
  mandatory?: boolean
  /** 相对下载路径，客户端自行拼接 base_url */
  downloadPath: string
  createBy?: string | null
  createTime?: string
}

/** 安装包下载记录（客户端每次下载安装包时上报，供管控端审计） */
export interface AppPackageDownloadLog {
  id: number
  packageId: number
  version: string
  os: string
  arch: string
  fileName: string
  userSub: string
  userName: string
  clientId: string
  clientIp: string
  userAgent: string
  downloadTime: string
}
