// ---------------------------------------------------------------------------
// 能力生态分析（插件 / 技能）· 前端 dev 环境 mock 数据生成
// ---------------------------------------------------------------------------
// 用途：在 vite dev server 中拦截 /api/v1/capability/** 路径，
//       返回符合契约的 JSON，方便前端独立开发；后端按同契约实现后，
//       仅需关闭本中间件（详见 vite.config.ts 中的开关），请求将走真实代理。
//
// 数据策略：使用确定性伪随机（基于参数 hash）+ 静态种子，
//          同一筛选条件在多次调用中拿到稳定结果，避免每次刷新都跳变。
// ---------------------------------------------------------------------------

/** 把 query 字符串转成稳定的 hash（用于种子） */
function hashParams(q) {
  const str = JSON.stringify(q, Object.keys(q).sort())
  let h = 0
  for (let i = 0; i < str.length; i++) {
    h = (h * 31 + str.charCodeAt(i)) | 0
  }
  return Math.abs(h)
}

/** mulberry32 - 32 位种子伪随机 */
function mulberry32(seed) {
  let s = seed >>> 0
  return function rand() {
    s = (s + 0x6d2b79f5) >>> 0
    let t = s
    t = Math.imul(t ^ (t >>> 15), t | 1)
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61)
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}

/** 解析 query：URLSearchParams 转普通对象（去空值） */
function parseQuery(reqUrl) {
  const u = new URL(reqUrl, 'http://localhost')
  const obj = {}
  u.searchParams.forEach((v, k) => {
    obj[k] = v
  })
  return obj
}

/** 共享种子字典：每个 type 一份大池子 */
const POOL = {
  PLUGIN: [
    { name: '安全扫描', invokeBase: 1200, userBase: 198, successRate: 95 },
    { name: '数据透视', invokeBase: 980, userBase: 882, successRate: 94.2 },
    { name: '代码生成', invokeBase: 850, userBase: 128, successRate: 91.1 },
    { name: '文档助手', invokeBase: 720, userBase: 115, successRate: 86.5 },
    { name: '图表绘制', invokeBase: 640, userBase: 256, successRate: 91.4 },
    { name: '翻译', invokeBase: 510, userBase: 343, successRate: 89 },
    { name: 'OCR识别', invokeBase: 430, userBase: 534, successRate: 78.5 },
    { name: '病史', invokeBase: 360, userBase: 45, successRate: 82.3 },
    { name: '邮件', invokeBase: 290, userBase: 0, successRate: 90.1 },
    { name: '日历', invokeBase: 210, userBase: 28, successRate: 85.7 },
    { name: '数据备份', invokeBase: 180, userBase: 22, successRate: 88.4 },
    { name: '日志分析', invokeBase: 150, userBase: 18, successRate: 79.3 },
  ],
  SKILL: [
    { name: '数据分析', invokeBase: 1500, userBase: 180, successRate: 94.5 },
    { name: '文案写作', invokeBase: 1320, userBase: 165, successRate: 92.7 },
    { name: '代码审查', invokeBase: 1100, userBase: 412, successRate: 96.1 },
    { name: '报表生成', invokeBase: 980, userBase: 88, successRate: 88.9 },
    { name: 'PPT制作', invokeBase: 820, userBase: 98, successRate: 90.2 },
    { name: '会议纪要', invokeBase: 720, userBase: 142, successRate: 84.3 },
    { name: '翻译', invokeBase: 620, userBase: 345, successRate: 89 },
    { name: '搜索', invokeBase: 520, userBase: 76, successRate: 91.5 },
    { name: '知识库', invokeBase: 430, userBase: 0, successRate: 87.8 },
    { name: '问答', invokeBase: 340, userBase: 34, successRate: 83.2 },
    { name: '文档摘要', invokeBase: 300, userBase: 298, successRate: 72.3 },
    { name: '代码补全', invokeBase: 260, userBase: 56, successRate: 94.5 },
  ],
}

/** 取整 + 万分位抖动（基于种子） */
function jitter(rand, base, scope) {
  return Math.round(base + (rand() - 0.5) * scope * base)
}

/** 生成明细行：根据 seed 抖动，且支持 name 模糊过滤 */
function makeDetailRows(type, q) {
  const seed = hashParams(q)
  const rand = mulberry32(seed)
  return POOL[type]
    .filter((row) => !q.name || row.name.includes(q.name))
    .map((row) => ({
      name: row.name,
      type,
      invokeCount: Math.max(1, jitter(rand, row.invokeBase, 0.15)),
      userCount: row.userBase === 0 ? null : Math.max(1, jitter(rand, row.userBase, 0.2)),
      useRatio: Math.min(100, Math.max(40, +(jitter(rand, row.successRate, 0.05) / 10).toFixed(1))),
    }))
}

/** 生成「指标卡」overview */
function makeOverview(type, q) {
  const seed = hashParams(q)
  const rand = mulberry32(seed)
  const total = (type === 'PLUGIN' ? 32 : 22) + Math.floor(rand() * 5)
  const installCount = (type === 'PLUGIN' ? 4280 : 2180) + Math.floor(rand() * 800)
  const invokeCount = (type === 'PLUGIN' ? 1284502 : 984320) + Math.floor(rand() * 50000)
  const useRatio = type === 'PLUGIN' ? 92.4 : 88.7
  return {
    type,
    count: total,
    installCount,
    invokeCount,
    useRatio,
    weekRatio: +(rand() * 10 - 2).toFixed(1),
    installWeekRatio: +(rand() * 12 + 4).toFixed(1),
    invokeWeekRatio: +(rand() * 20 + 5).toFixed(1),
    useRatioWeekRatio: +(rand() * 10 - 7).toFixed(1),
  }
}

/** TOP10 */
function makeTop(type, q) {
  const rows = makeDetailRows(type, q)
  const sorted = [...rows].sort((a, b) => {
    if (q.metric === 'userCount') return b.userCount - a.userCount
    return b.invokeCount - a.invokeCount
  })
  return sorted.slice(0, 10).map((r, i) => ({
    rank: i + 1,
    name: r.name,
    type,
    invokeCount: r.invokeCount,
    userCount: r.userCount ?? 0,
  }))
}

/** 安装趋势（柱 + 折线） */
function makeInstallTrend(type, q) {
  const seed = hashParams({ type, ...q })
  const rand = mulberry32(seed)
  const days = q.rangeDays === '90' ? 90 : q.rangeDays === '30' ? 30 : 7
  const items = []
  let prev = 10
  for (let i = days - 1; i >= 0; i--) {
    const d = new Date()
    d.setDate(d.getDate() - i)
    const value = Math.max(5, Math.round(prev + (rand() - 0.4) * 6))
    const growth = prev === 0 ? 0 : +(((value - prev) / prev) * 100).toFixed(1)
    items.push({
      date: `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`,
      installCount: value,
      installGrowth: growth,
    })
    prev = value
  }
  return items
}

/** 使用趋势（双 Y 轴折线） */
function makeInvokeTrend(type, q) {
  const seed = hashParams({ type, type_2: 'invoke', ...q })
  const rand = mulberry32(seed)
  const days = q.rangeDays === '90' ? 90 : q.rangeDays === '30' ? 30 : 7
  const items = []
  let invPrev = 800
  let userPrev = 50
  for (let i = days - 1; i >= 0; i--) {
    const d = new Date()
    d.setDate(d.getDate() - i)
    const invoke = Math.max(100, Math.round(invPrev + (rand() - 0.5) * 300))
    const user = Math.max(5, Math.round(userPrev + (rand() - 0.5) * 20))
    items.push({
      date: `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`,
      invokeCount: invoke,
      userCount: user,
    })
    invPrev = invoke
    userPrev = user
  }
  return items
}

/** 本地安装分布（按安装数量区间） */
function makeDistributionDist() {
  // installCount 按区间中位数估算（每个用户在该区间内装的近似总数），便于切换 series 后肉眼看见联动
  return [
    { label: '0-5 个', userCount: 120, installCount: 240 },
    { label: '6-10 个', userCount: 85, installCount: 680 },
    { label: '11-15 个', userCount: 52, installCount: 676 },
    { label: '16-20 个', userCount: 28, installCount: 504 },
    { label: '21-25 个', userCount: 12, installCount: 276 },
    { label: '26以上', userCount: 6, installCount: 192 },
  ]
}

/** 安装趋势（按日期）—— 分布图"安装趋势"模式专用：每日新增"安装用户数"+ 总"安装次数" */
function makeDistributionTrend(type, q) {
  const seed = hashParams({ type, mode: 'distribution_trend', ...q })
  const rand = mulberry32(seed)
  const days = q.rangeDays === '90' ? 90 : q.rangeDays === '30' ? 30 : 30
  const items = []
  let userPrev = (type === 'PLUGIN' ? 22 : 18) + Math.floor(rand() * 4)
  for (let i = days - 1; i >= 0; i--) {
    const d = new Date()
    d.setDate(d.getDate() - i)
    // 每日"安装用户数"在 base 附近轻微抖动，模拟装机增量
    const userCount = Math.max(2, Math.round(userPrev + (rand() - 0.45) * 5))
    // 每日"安装次数"按 userCount × 平均每用户装机数（≈ 区间均值）估算
    const avgPerUser = i % 7 < 3 ? 1.4 : 2.6
    const installCount = Math.round(userCount * avgPerUser)
    items.push({
      label: `${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`,
      userCount,
      installCount,
    })
    userPrev = userCount
  }
  return items
}

/** 明细分页 */
function makeDetail(type, q) {
  const rows = makeDetailRows(type, q)
  const sortBy = q.sortBy || 'invokeCount'
  const dir = (q.sortDir || 'desc') === 'asc' ? 1 : -1
  rows.sort((a, b) => {
    const av = sortBy === 'useRatio' ? a.useRatio : a.invokeCount
    const bv = sortBy === 'useRatio' ? b.useRatio : b.invokeCount
    return (av - bv) * dir
  })
  const page = Number(q.page || 1)
  const size = Number(q.size || 20)
  const total = rows.length
  const list = rows.slice((page - 1) * size, (page - 1) * size + size)
  return { list, total, page, size }
}

/** 单条明细 + 每日趋势（master-detail 右侧详情面板） */
function makeDetailByName(type, q) {
  const all = makeDetailRows(type, q)
  const row = all.find((r) => r.name === q.name) || all[0]
  if (!row) return null
  const seed = hashParams({ type, name: q.name, ...q })
  const rand = mulberry32(seed)
  const days = q.rangeDays === '90' ? 90 : q.rangeDays === '30' ? 30 : 7
  const daily = []
  // 围绕该 row 的 invoke/user 上下波动 ~ 30%
  let inv = row.invokeCount / Math.max(1, days)
  let user = (row.userCount || 0) / Math.max(1, days)
  for (let i = days - 1; i >= 0; i--) {
    const d = new Date()
    d.setDate(d.getDate() - i)
    const invJitter = Math.max(1, Math.round(inv * (0.7 + rand() * 0.6)))
    const userJitter = Math.max(0, Math.round(user * (0.7 + rand() * 0.6)))
    daily.push({
      date: `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`,
      invokeCount: invJitter,
      userCount: userJitter,
    })
  }
  // 最近活跃时间：模拟为最近 1 小时内
  const recent = new Date()
  recent.setHours(recent.getHours() - Math.floor(rand() * 60))
  return {
    ...row,
    daily,
    recentActiveTime: recent.toISOString(),
    description: `${row.name}：本${type === 'PLUGIN' ? '插件' : '技能'}用于日常运营，调用量较高，建议持续关注成功率指标。`,
  }
}

/** 全部路由函数映射 */
export const capabilityMock = {
  '/v1/capability/overview': (q) => ({
    code: 0,
    message: 'OK',
    data: makeOverview(q.type || 'PLUGIN', q),
  }),
  '/v1/capability/top': (q) => ({
    code: 0,
    message: 'OK',
    data: { metric: q.metric || 'invokeCount', items: makeTop(q.type || 'PLUGIN', q) },
  }),
  '/v1/capability/trend/install': (q) => ({
    code: 0,
    message: 'OK',
    data: { metric: q.metric || 'installGrowth', items: makeInstallTrend(q.type || 'PLUGIN', q) },
  }),
  '/v1/capability/trend/invoke': (q) => ({
    code: 0,
    message: 'OK',
    data: { items: makeInvokeTrend(q.type || 'PLUGIN', q) },
  }),
  '/v1/capability/distribution': (q) => {
    const metric = q.metric || 'INSTALL_DIST'
    return {
      code: 0,
      message: 'OK',
      data: {
        metric,
        buckets:
          metric === 'INSTALL_DIST'
            ? makeDistributionDist()
            : makeDistributionTrend(q.type || 'PLUGIN', q),
      },
    }
  },
  '/v1/capability/detail': (q) => {
    const r = makeDetail(q.type || 'PLUGIN', q)
    return { code: 0, message: 'OK', data: r }
  },
  '/v1/capability/detail/by-name': (q) => {
    const r = makeDetailByName(q.type || 'PLUGIN', q)
    if (!r) return { code: 1001, message: '未找到', data: null }
    return { code: 0, message: 'OK', data: r }
  },
  '/v1/capability/tenants': () => ({
    code: 0,
    message: 'OK',
    data: {
      list: [
        { id: '', name: '全部租户' },
        { id: 't_001', name: '示例租户A' },
        { id: 't_002', name: '示例租户B' },
      ],
    },
  }),
}

export const CAPABILITY_MOCK_PATHS = Object.keys(capabilityMock)
