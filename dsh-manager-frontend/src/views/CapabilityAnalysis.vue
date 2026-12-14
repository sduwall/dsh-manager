<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight, Calendar, Refresh } from '@element-plus/icons-vue'
import * as echarts from 'echarts'
import {
  getCapabilityDistribution,
  getCapabilityInstallTrend,
  getCapabilityInvokeTrend,
  getCapabilityOverview,
  getCapabilityTop,
  listCapabilityTenants,
  listCapabilityProfiles,
  ALL_PROFILES,
  toProfileOptions,
  profileLabel,
  type CapabilityFilterParams,
  type ProfileOption,
  type DistributionMetric,
  type TopMetric,
} from '@/api/capability'
import type { CapabilityOverview } from '@/types/api'
import ClientUsagePanel from '@/components/ClientUsagePanel.vue'
import InstallLogPanel from '@/components/InstallLogPanel.vue'

const route = useRoute()
const router = useRouter()

/** 一级视图：聚合概览 / 客户端快照 / 安装记录（快照与记录都是明细口径，不参与聚合） */
const activeView = ref<'overview' | 'clients' | 'installs'>('overview')

/** 当前激活的能力类型：PLUGIN 插件 / SKILL 技能 */
const activeType = ref<'PLUGIN' | 'SKILL'>('PLUGIN')

const filters = reactive<{
  startTime: string
  endTime: string
  rangeDays: 7 | 30 | 90 | null
  tenantId: string
  name: string
  /** 默认「全部环境」= 不向后端传 profile，统计口径与改造前完全一致 */
  profile: string
}>({
  startTime: '',
  endTime: '',
  rangeDays: 7,
  tenantId: '',
  name: '',
  profile: ALL_PROFILES,
})

const tenants = ref<{ id: string; name: string }[]>([])
const profileOptions = ref<ProfileOption[]>(toProfileOptions([]))
const currentProfileLabel = computed(() => profileLabel(filters.profile))
const overview = ref<CapabilityOverview | null>(null)
const loading = ref(false)

/** 顶部图表显隐状态 */
const topMetric = ref<TopMetric>('invokeCount')
const distributionMetric = ref<DistributionMetric>('INSTALL_DIST')

/** 图表 refs */
const topChartRef = ref<HTMLDivElement>()
const installTrendChartRef = ref<HTMLDivElement>()
const invokeTrendChartRef = ref<HTMLDivElement>()
const distributionChartRef = ref<HTMLDivElement>()

/** TOP10 图表：用于右侧 HTML 数值列显示（与 ECharts 柱行一一对应） */
interface TopOverlayRow {
  rank: number
  name: string
  value: number
}
const topOverlayRows = ref<TopOverlayRow[]>([])

let topChart: echarts.ECharts | null = null
let installTrendChart: echarts.ECharts | null = null
let invokeTrendChart: echarts.ECharts | null = null
let distributionChart: echarts.ECharts | null = null

/** 类型切换时同步 query 参数，方便明细页也读得到 */
watch(activeType, (t) => {
  void fetchAll({ type: t })
})

/** 类型对应的中文：保留和需求文档一致的字眼 */
const typeLabel = computed(() => (activeType.value === 'PLUGIN' ? '插件' : '技能'))

/** 图表按 type 切换主题色 */
const chartTheme = computed(() =>
  activeType.value === 'PLUGIN'
    ? { primary: '#2f6cff', primary2: '#6ea0ff', accent: '#1e3a8a', grid: '#e6efff', line: '#162b6c' }
    : { primary: '#22c55e', primary2: '#86efac', accent: '#0f5b2e', grid: '#dcfce7', line: '#14532d' },
)

/** 把筛选条件组合为后端参数 */
function buildParams(): CapabilityFilterParams {
  return {
    type: activeType.value,
    rangeDays: filters.rangeDays ?? undefined,
    startTime: filters.startTime || undefined,
    endTime: filters.endTime || undefined,
    tenantId: filters.tenantId || undefined,
    name: filters.name || undefined,
    // 全部环境不传参；空串「未指定」必须原样传出，不能当空值丢掉
    ...(filters.profile === ALL_PROFILES ? {} : { profile: filters.profile }),
  }
}

/** 加载所有数据 */
async function fetchAll(opts?: { type?: 'PLUGIN' | 'SKILL' }) {
  loading.value = true
  try {
    const params = { ...buildParams(), ...(opts ?? {}) }
    const [overviewRes, topRes, installTrendRes, invokeTrendRes, distRes] = await Promise.all([
      getCapabilityOverview(params),
      getCapabilityTop(params, topMetric.value),
      // 安装趋势：去掉了"环比/数量"切换，固定只取 installCount 数据
      getCapabilityInstallTrend(params, 'installCount'),
      getCapabilityInvokeTrend(params),
      getCapabilityDistribution(params, distributionMetric.value),
    ])
    overview.value = overviewRes
    // 新数据进来时把使用趋势的自定义图例重置回全显，
    // 防止上一次取消某个系列后下次切换类型还残留旧状态。
    invokeSeriesVisible.invokeCount = true
    invokeSeriesVisible.userCount = true
    // 安装趋势：默认显示「安装数量」柱子
    installSeriesVisible.value = true
    // 安装分布：默认显示「安装人数」柱（与参考图默认一致）
    distributionInstallVisible.value = true
    await nextTick()
    renderTopChart(topRes.items)
    renderInstallTrendChart(installTrendRes.items)
    renderInvokeTrendChart(invokeTrendRes.items)
    renderDistributionChart(distRes.buckets, distRes.metric)
  } finally {
    loading.value = false
  }
}

/** 主页面查询 */
function onQuery() {
  // 选了快捷档则覆盖自定义日期
  void fetchAll()
}

/** 7/30/90 日快捷档切换 */
function applyRange(days: 7 | 30 | 90) {
  filters.rangeDays = days
  filters.startTime = ''
  filters.endTime = ''
  void fetchAll()
}

/** 手动选择日期：退出快捷档（近 7/30/90 日）高亮，保留所选日期 */
function onCustomDate() {
  filters.rangeDays = null
}

/** 重置：清空时间筛选（快捷档 + 自定义日期）并重新查询 */
function resetTime() {
  filters.rangeDays = null
  filters.startTime = ''
  filters.endTime = ''
  filters.profile = ALL_PROFILES
  void fetchAll()
}

/** 进入明细页：携带当前筛选 */
function gotoDetail() {
  router.push({
    name: 'capability-detail',
    query: {
      type: activeType.value,
      rangeDays: filters.rangeDays ?? '',
      startTime: filters.startTime,
      endTime: filters.endTime,
      tenantId: filters.tenantId,
      name: filters.name,
      profile: filters.profile,
    },
  })
}

/** 顶部 TOP10 图表 */
function renderTopChart(items: { name: string; invokeCount: number; userCount: number }[]) {
  if (!topChart && topChartRef.value) {
    topChart = echarts.init(topChartRef.value)
  }
  if (!topChart) return
  const metric = topMetric.value
  const display = items.map((it) => ({
    name: it.name,
    value: metric === 'invokeCount' ? it.invokeCount : it.userCount,
  }))
  // 不再原地 reverse，保留原始顺序（rank1 在前），并构造图表用的逆序数据
  // ECharts 类别轴的 data 与 series.data 顺序一致，数组 [0] 会显示在最下方
  // 我们希望 rank1 在最上方，所以两条数组都需要倒序后再传入
  const chartRows = [...display].reverse() // 从下到上：[rankN, ..., rank1]
  // 复用名称给 YAxis（不展示序号，由 HTML overlay 排版）
  const nameLabels = chartRows.map((d) => d.name)

  topChart.setOption({
    // grid.left 让出空间给左侧 overlay（rank 胶囊 + 名称），柱子从那之后才开始
    // grid.right 让出空间给右侧 overlay（数值右对齐列）
    grid: { left: 180, right: 96, top: 18, bottom: 28, containLabel: false },
    tooltip: {
      trigger: 'item',
      formatter: (p: { name: string; value: number }) =>
        `${p.name}<br/>${metric === 'invokeCount' ? '调用次数' : '使用用户数'}：${fmtNumber(p.value)}`,
    },
    xAxis: {
      type: 'value',
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: { color: '#9ca3af', formatter: fmtNumber },
      splitLine: { lineStyle: { color: chartTheme.value.grid } },
    },
    yAxis: {
      type: 'category',
      data: nameLabels,
      axisLine: { show: false },
      axisTick: { show: false },
      // YAxis 文本完全交给 HTML overlay 处理，避免类目轴默认 align:center
      axisLabel: { show: false },
    },
    series: [
      {
        type: 'bar',
        data: chartRows.map((d) => d.value),
        barWidth: 14,
        itemStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [
            { offset: 0, color: chartTheme.value.primary2 },
            { offset: 1, color: chartTheme.value.primary },
          ]),
          borderRadius: [0, 6, 6, 0],
        },
        // 关闭内置数值标签，由右侧 HTML overlay 右对齐显示
        label: { show: false },
      },
    ],
  })

  // 给 HTML overlay 提供逐行数据（rank1 在上）
  topOverlayRows.value = display.map((d, i) => ({
    rank: i + 1,
    name: d.name,
    value: d.value,
  }))
}

/** 安装趋势最近一次数据（用于切换 series 显隐时重画不重新拉接口） */
const lastInstallTrendItems = ref<{ date: string; installCount?: number }[]>([])
/** 安装趋势：自定义图例 series 显隐状态（中部"安装数量"按钮控制，点一次空，再点恢复） */
const installSeriesVisible = ref(true)

/** 安装趋势（柱状单系列，去掉增长率折线） */
function renderInstallTrendChart(items: { date: string; installCount?: number }[]) {
  lastInstallTrendItems.value = items
  if (!installTrendChart && installTrendChartRef.value) {
    installTrendChart = echarts.init(installTrendChartRef.value)
  }
  if (!installTrendChart) return
  const dates = items.map((it) => it.date.slice(5))
  // 显隐切换：data: [] 是 ECharts 唯一能真隐藏 series 的方式（series.show:false 在 bar 上也不生效，跟之前修复的 line 同理）
  const dataArr = installSeriesVisible.value ? items.map((it) => it.installCount ?? 0) : []
  installTrendChart.setOption({
    tooltip: { trigger: 'axis' },
    legend: { show: false },
    // grid.left 加宽，用于容纳左侧 Y 轴的"安装数量"名称
    grid: { left: 64, right: 24, top: 24, bottom: 30 },
    xAxis: {
      type: 'category',
      data: dates,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: { color: '#9ca3af' },
    },
    yAxis: [
      {
        type: 'value',
        // Y 轴名称与 series name、图例文案统一为「安装数量」，避免笼统的「数量」引发歧义
        name: '安装数量',
        position: 'left',
        // nameLocation: 'middle' 让名称垂直居中显示在 Y 轴中部（最常见的样式）
        // nameGap 控制名称与轴的距离，避免被裁剪
        nameLocation: 'middle',
        nameGap: 40,
        nameTextStyle: { color: '#6b7280', fontSize: 12, fontWeight: 500 },
        axisLabel: { color: '#9ca3af' },
        axisLine: { show: false },
        axisTick: { show: false },
        splitLine: { lineStyle: { color: chartTheme.value.grid } },
      },
    ],
    series: [
      {
        name: '安装数量',
        type: 'bar',
        data: dataArr,
        barWidth: 22,
        itemStyle: { color: chartTheme.value.primary, borderRadius: [4, 4, 0, 0] },
      },
    ],
  })
}

/** 安装趋势：点击中部"安装数量"按钮，patch series.data 切换柱子显隐 */
function toggleInstallSeries() {
  installSeriesVisible.value = !installSeriesVisible.value
  if (!installTrendChart || lastInstallTrendItems.value.length === 0) return
  const dataArr = installSeriesVisible.value
    ? lastInstallTrendItems.value.map((it) => it.installCount ?? 0)
    : []
  installTrendChart.setOption({
    series: [{ name: '安装数量', data: dataArr }],
  })
}

/** 使用趋势最近一次数据 + 系列显隐状态（数据驱动，避免 setOption merge 兜底不准） */
const lastInvokeTrendItems = ref<
  { date: string; invokeCount?: number; userCount?: number }[]
>([])
/** 使用趋势：自定义图例的系列显隐状态（点击图例切换） */
const invokeSeriesVisible = reactive({ invokeCount: true, userCount: true })

/** 使用趋势（双 Y 轴折线） */
function renderInvokeTrendChart(items: { date: string; invokeCount?: number; userCount?: number }[]) {
  lastInvokeTrendItems.value = items
  renderInvokeTrendChartWithVisibility(items)
}

/** 使用趋势：点击自定义图例切换系列显隐（patch series.data 为空数组，确保 line + areaStyle 真的隐藏）
 *  之前用 `series.show` 在 line + area 组合下 ECharts 没真隐藏（getOption 写入成功但视觉残留），
 *  改用 `data:[]` 强制清空：data 为 [] 时 series 完全不画。 */
function toggleInvokeSeries(key: 'invokeCount' | 'userCount') {
  invokeSeriesVisible[key] = !invokeSeriesVisible[key]
  if (!invokeTrendChart || !lastInvokeTrendItems.value.length) return
  const items = lastInvokeTrendItems.value
  invokeTrendChart.setOption({
    series: [
      {
        name: '调用次数',
        // data 为空数组时 series 不渲染，等价"隐藏"
        data: invokeSeriesVisible.invokeCount ? items.map((it) => it.invokeCount ?? 0) : [],
      },
      {
        // name 必须与 renderInvokeTrendChartWithVisibility 中的 series name 一致，否则 patch 匹配不到
        name: '使用用户数',
        data: invokeSeriesVisible.userCount ? items.map((it) => it.userCount ?? 0) : [],
      },
    ],
  })
}

/** 使用趋势：根据 visibility 渲染完整 series（与 renderInvokeTrendChart 等价结构，但接受显隐控制） */
function renderInvokeTrendChartWithVisibility(
  items: { date: string; invokeCount?: number; userCount?: number }[],
) {
  if (!invokeTrendChart && invokeTrendChartRef.value) {
    invokeTrendChart = echarts.init(invokeTrendChartRef.value)
  }
  if (!invokeTrendChart) return
  invokeTrendChart.setOption(
    {
      tooltip: { trigger: 'axis' },
      legend: { show: false },
      grid: { left: 64, right: 64, top: 18, bottom: 30 },
      xAxis: {
        type: 'category',
        data: items.map((it) => it.date.slice(5)),
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: { color: '#9ca3af' },
      },
      yAxis: [
        {
          type: 'value',
          name: '调用次数',
          position: 'left',
          nameLocation: 'middle',
          nameGap: 40,
          nameTextStyle: { color: '#6b7280', fontSize: 12, fontWeight: 500 },
          axisLabel: { color: '#9ca3af' },
          axisLine: { show: false },
          axisTick: { show: false },
          splitLine: { lineStyle: { color: chartTheme.value.grid } },
        },
        {
          type: 'value',
          // 右轴口径：调用日志去重用户数（invoke_log），即「使用过的人数」，
          // 与「本地安装分布」的「安装用户数」是两个不同口径，命名上必须区分开。
          name: '使用用户数',
          position: 'right',
          nameLocation: 'middle',
          nameGap: 40,
          nameTextStyle: { color: '#6b7280', fontSize: 12, fontWeight: 500 },
          axisLabel: { color: '#9ca3af' },
          axisLine: { show: false },
          axisTick: { show: false },
          splitLine: { show: false },
        },
      ],
      series: [
        {
          name: '调用次数',
          type: 'line',
          show: invokeSeriesVisible.invokeCount,
          smooth: true,
          symbol: 'circle',
          symbolSize: 6,
          areaStyle: {
            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
              { offset: 0, color: chartTheme.value.primary2 + 'aa' },
              { offset: 1, color: chartTheme.value.primary2 + '00' },
            ]),
          },
          lineStyle: { color: chartTheme.value.primary, width: 2 },
          itemStyle: {
            color: 'transparent',
            borderColor: chartTheme.value.primary,
            borderWidth: 2,
          },
          data: items.map((it) => it.invokeCount ?? 0),
        },
        {
          name: '使用用户数',
          type: 'line',
          show: invokeSeriesVisible.userCount,
          yAxisIndex: 1,
          smooth: true,
          symbol: 'circle',
          symbolSize: 5,
          lineStyle: { color: chartTheme.value.accent, width: 2 },
          itemStyle: {
            color: 'transparent',
            borderColor: chartTheme.value.accent,
            borderWidth: 2,
          },
          // 用户数曲线下方也加渐变阴影，跟调用次数视觉对称。
          // accent 是用户数系列对应的深蓝色；用 accent+88(53%透明) 起步比调用次数的 primary2+aa(67%)更浅，
          // 避免双层阴影叠加后整体偏深、压住底层图。
          areaStyle: {
            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
              { offset: 0, color: chartTheme.value.accent + '55' },
              { offset: 1, color: chartTheme.value.accent + '00' },
            ]),
          },
          data: items.map((it) => it.userCount ?? 0),
        },
      ],
    },
    /* notMerge */ true,
  )
}

/** 安装分布最近一次 buckets（用于切换 series show 后不重新拉数据直接重渲） */
const lastDistributionBuckets = ref<
  { label: string; userCount: number; installCount?: number }[]
>([])
/** 安装分布：中部"安装人数"按钮控制 series show（默认显示，再点消失，再点出现） */
const distributionInstallVisible = ref(true)

/** 安装分布：INSTALL_DIST（区间柱状图）/ INSTALL_TREND（时间折线图）
 *  两种模式 Y 轴统一为「安装用户数」（已去重）：
 *  - INSTALL_DIST: X=安装数量区间，Y=落在该区间的去重用户数
 *  - INSTALL_TREND: X=日期，Y=当日安装成功去重用户数（后端取 installUserCount，
 *    不是调用用户数；installCount 仅在 tooltip 作为辅助信息）
 *  早期版本 INSTALL_DIST 画的是 installCount（各能力项安装次数加总），既不是人数也不是台数。
 */
function renderDistributionChart(
  buckets: { label: string; userCount: number; installCount?: number }[],
  metric?: string,
) {
  lastDistributionBuckets.value = buckets
  if (!distributionChart && distributionChartRef.value) {
    distributionChart = echarts.init(distributionChartRef.value)
  }
  if (!distributionChart) return

  const isTrend = metric === 'INSTALL_TREND'
  // 两种模式一律画 userCount（安装成功去重用户数），语义与 Y 轴名称一致
  const seriesName = '安装用户数'
  const yAxisName = '安装用户数'
  const data = buckets.map((b) => b.userCount)

  distributionChart.setOption(
    isTrend
      ? {
          // 安装趋势：单 series 折线 + 浅色 area 填充（参考图样式）
          tooltip: { trigger: 'axis' },
          legend: { show: false },
          grid: { left: 60, right: 30, top: 36, bottom: 30 },
          xAxis: {
            type: 'category',
            data: buckets.map((b) => b.label),
            axisLine: { lineStyle: { color: chartTheme.value.grid } },
            axisTick: { show: false },
            axisLabel: { color: '#9ca3af' },
          },
          yAxis: {
            type: 'value',
            name: yAxisName,
            nameLocation: 'middle',
            nameGap: 40,
            nameTextStyle: { color: '#6b7280', fontSize: 12, fontWeight: 500 },
            axisLabel: { color: '#9ca3af' },
            axisLine: { show: false },
            axisTick: { show: false },
            splitLine: { lineStyle: { color: chartTheme.value.grid } },
          },
          series: [
            {
              name: seriesName,
              type: 'line',
              smooth: true,
              symbol: 'circle',
              symbolSize: 6,
              lineStyle: { color: chartTheme.value.primary, width: 2 },
              itemStyle: {
                color: 'transparent',
                borderColor: chartTheme.value.primary,
                borderWidth: 2,
              },
              areaStyle: {
                color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
                  { offset: 0, color: chartTheme.value.primary2 + '88' },
                  { offset: 1, color: chartTheme.value.primary2 + '00' },
                ]),
              },
              data,
            },
          ],
        }
      : {
          // 安装分布：单 series 柱状图（参考图样式，浅蓝渐变 + 圆角 + 顶部数值标签）
          tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
          legend: { show: false },
          grid: { left: 60, right: 30, top: 36, bottom: 30 },
          xAxis: {
            type: 'category',
            data: buckets.map((b) => b.label),
            axisLine: { lineStyle: { color: chartTheme.value.grid } },
            axisTick: { show: false },
            axisLabel: { color: '#9ca3af' },
          },
          yAxis: {
            type: 'value',
            name: yAxisName,
            nameLocation: 'middle',
            nameGap: 40,
            nameTextStyle: { color: '#6b7280', fontSize: 12, fontWeight: 500 },
            axisLabel: { color: '#9ca3af' },
            axisLine: { show: false },
            axisTick: { show: false },
            splitLine: { lineStyle: { color: chartTheme.value.grid } },
          },
          series: [
            {
              name: seriesName,
              type: 'bar',
              barWidth: 22,
              data,
              itemStyle: {
                color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
                  { offset: 0, color: chartTheme.value.primary },
                  { offset: 1, color: chartTheme.value.primary2 },
                ]),
                borderRadius: [6, 6, 0, 0],
              },
              label: { show: true, position: 'top', color: chartTheme.value.line },
            },
          ],
        },
    /* notMerge */ true,
  )
}

/** 安装分布：点击中部"安装人数"按钮，patch series.data 为空数组（show:false 在 bar 上同样不可靠）
 *  data=[] 是 ECharts 唯一真的能彻底隐藏柱子的方式。 */
function toggleDistributionInstall() {
  distributionInstallVisible.value = !distributionInstallVisible.value
  if (!distributionChart || !lastDistributionBuckets.value.length) return
  const buckets = lastDistributionBuckets.value
  distributionChart.setOption({
    series: [
      {
        // name 必须与 renderDistributionChart 中的 seriesName 完全一致，否则 patch 匹配不到该 series
        name: '安装用户数',
        data: distributionInstallVisible.value ? buckets.map((b) => b.userCount) : [],
      },
    ],
  })
}

/** TOP10 指标切换 */
async function onTopMetricChange(m: TopMetric) {
  topMetric.value = m
  const data = await getCapabilityTop(buildParams(), m)
  renderTopChart(data.items)
}

/** 安装分布指标切换 */
async function onDistributionMetricChange(m: DistributionMetric) {
  distributionMetric.value = m
  // 切换 metric 时把 series.show 重置回显示，避免 INSTALL_TREND 隐藏后切到 INSTALL_DIST 仍是空白
  distributionInstallVisible.value = true
  const data = await getCapabilityDistribution(buildParams(), m)
  renderDistributionChart(data.buckets, data.metric)
}

/** 指标卡格式化 */
/** 序号胶囊样式：1/2/3 用金银铜色，其余灰底 */
function badgeClass(rank: number): string {
  if (rank === 1) return 'rank-1'
  if (rank === 2) return 'rank-2'
  if (rank === 3) return 'rank-3'
  return 'rank-gray'
}

function fmtNumber(n?: number) {
  return n == null ? '-' : n.toLocaleString('zh-CN')
}
function fmtPercent(n?: number | null) {
  if (n == null) return '-'
  // 安装成功率等百分比防御性封顶：后端公式已保证 0~100，此处兜底避免异常数据 >100%（如历史 200% 问题）
  const v = Math.min(100, Math.max(0, n))
  return `${v.toFixed(1)}%`
}
/**
 * 环比文案。上期为 0 时后端返回 null（无法计算增长率），显示「新增」而不是 0.0%
 * —— 早期版本返回 0.0，会把「上周 0 次、本周 50 次」显示成持平。
 */
function deltaText(n?: number | null, unit = '') {
  if (n == null) return '新增'
  return `${n > 0 ? '+' : ''}${n.toFixed(1)}${unit}`
}
/** 百分点差文案：安装成功率这类本身就是百分比的指标，用「+1.4 个百分点」而非相对增长率 */
function deltaPointText(n?: number | null) {
  if (n == null) return '新增'
  if (n === 0) return '持平'
  return `${n > 0 ? '+' : ''}${n.toFixed(1)} 个百分点`
}
function deltaTone(n?: number | null) {
  if (n == null) return 'up'
  return n >= 0 ? 'up' : 'down'
}

/**
 * 对比期文案：跟随所选统计周期动态变化。
 * 早期版本恒写「上周」，选 30/90 天或自定义区间时会误导。
 * 自定义区间展示实际对比窗口（上一等长紧邻窗口），明确与所选时间同步。
 */
function shiftDays(iso: string, delta: number): string {
  const d = new Date(iso + 'T00:00:00Z')
  d.setUTCDate(d.getUTCDate() + delta)
  return d.toISOString().slice(0, 10)
}
const periodLabel = computed(() => {
  if (filters.rangeDays === 7) return '上周'
  if (filters.rangeDays === 30) return '上月'
  if (filters.rangeDays === 90) return '上季度'
  if (filters.startTime && filters.endTime) {
    const start = new Date(filters.startTime + 'T00:00:00Z')
    const end = new Date(filters.endTime + 'T00:00:00Z')
    const len = Math.max(1, Math.round((end.getTime() - start.getTime()) / 86400000) + 1)
    const prevEnd = shiftDays(filters.startTime, -1)
    const prevStart = shiftDays(prevEnd, -(len - 1))
    return `${prevStart.slice(5)}~${prevEnd.slice(5)}`
  }
  return '上一周期'
})

/** 自适应窗口 */
function resizeCharts() {
  topChart?.resize()
  installTrendChart?.resize()
  invokeTrendChart?.resize()
  distributionChart?.resize()
}

/** 切回概览时，v-show 隐藏期间图表容器宽度为 0，必须重算尺寸后再显示。 */
watch(activeView, (v) => {
  if (v === 'overview') void nextTick(() => resizeCharts())
})

onMounted(async () => {
  // 从 query 恢复筛选（从明细页返回时）
  const q = route.query
  if (q.type === 'PLUGIN' || q.type === 'SKILL') activeType.value = q.type
  if (q.rangeDays) {
    const r = Number(q.rangeDays)
    if (r === 7 || r === 30 || r === 90) filters.rangeDays = r
  }
  filters.startTime = (q.startTime as string) || ''
  filters.endTime = (q.endTime as string) || ''
  filters.tenantId = (q.tenantId as string) || ''
  filters.name = (q.name as string) || ''
  if (typeof q.profile === 'string') filters.profile = q.profile

  // 加载租户列表与「安装环境」下拉
  try {
    const t = await listCapabilityTenants()
    tenants.value = t.list
  } catch {
    tenants.value = [{ id: '', name: '全部租户' }]
  }
  try {
    profileOptions.value = toProfileOptions(await listCapabilityProfiles())
  } catch {
    profileOptions.value = toProfileOptions([])
  }
  await fetchAll()
  window.addEventListener('resize', resizeCharts)
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', resizeCharts)
  topChart?.dispose()
  installTrendChart?.dispose()
  invokeTrendChart?.dispose()
  distributionChart?.dispose()
  topChart = null
  installTrendChart = null
  invokeTrendChart = null
  distributionChart = null
})
</script>

<template>
  <div class="capability-page">
    <div class="view-tab-bar">
      <button
        class="view-tab"
        :class="{ active: activeView === 'overview' }"
        @click="activeView = 'overview'"
      >能力概览</button>
      <button
        class="view-tab"
        :class="{ active: activeView === 'clients' }"
        @click="activeView = 'clients'"
      >客户端快照</button>
      <button
        class="view-tab"
        :class="{ active: activeView === 'installs' }"
        @click="activeView = 'installs'"
      >安装记录</button>
    </div>

    <!-- 概览用 v-show 保留 ECharts 实例；切走时容器宽度为 0，切回由 watch 触发 resize。 -->
    <div v-show="activeView === 'overview'">
    <header class="tab-actions-row">
      <div class="tab-bar">
        <button
          class="type-tab"
          :class="{ active: activeType === 'PLUGIN' }"
          @click="activeType = 'PLUGIN'"
        >插件</button>
        <button
          class="type-tab"
          :class="{ active: activeType === 'SKILL' }"
          @click="activeType = 'SKILL'"
        >技能</button>
      </div>
      <el-button class="detail-btn" type="primary" @click="gotoDetail">
        查看{{ typeLabel }}使用明细
        <el-icon class="el-icon--right"><ArrowRight /></el-icon>
      </el-button>
    </header>

    <section class="filter-bar-card">
      <div class="filter-row">
        <span class="filter-label">分析周期</span>
        <el-date-picker
          v-model="filters.startTime"
          type="date"
          placeholder="开始日期"
          value-format="YYYY-MM-DD"
          style="width: 140px"
          @change="onCustomDate"
        />
        <span class="sep">至</span>
        <el-date-picker
          v-model="filters.endTime"
          type="date"
          placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width: 140px"
          @change="onCustomDate"
        />
        <el-button-group class="shortcut-group">
          <el-button
            :type="filters.rangeDays === 7 ? 'primary' : 'default'"
            @click="applyRange(7)"
          >近 7 日</el-button>
          <el-button
            :type="filters.rangeDays === 30 ? 'primary' : 'default'"
            @click="applyRange(30)"
          >近 30 日</el-button>
          <el-button
            :type="filters.rangeDays === 90 ? 'primary' : 'default'"
            @click="applyRange(90)"
          >近 90 日</el-button>
        </el-button-group>
        <el-select v-model="filters.tenantId" placeholder="全部租户" style="width: 160px" clearable>
          <el-option v-for="t in tenants" :key="t.id || t.name" :label="t.name" :value="t.id" />
        </el-select>
        <el-select v-model="filters.profile" placeholder="全部环境" style="width: 150px" @change="onQuery">
          <el-option v-for="o in profileOptions" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <el-input v-model="filters.name" :placeholder="`输入${typeLabel}名称`" clearable style="width: 180px" @keyup.enter="onQuery" />
        <el-button type="primary" :loading="loading" :icon="Calendar" @click="onQuery">查询</el-button>
        <el-button :icon="Refresh" @click="resetTime">重置</el-button>
      </div>
      <div class="filter-scope" style="margin-top: 8px; font-size: 12px; color: #6b7280">
        当前统计环境：<strong style="color: #111827">{{ currentProfileLabel }}</strong>
        <span style="margin-left: 8px">选择环境后，安装次数、成功率、调用、TOP10、趋势、分布与明细统一按该环境过滤；「全部环境」为原有口径。</span>
      </div>
    </section>

    <section class="overview-grid">
      <article class="metric-card" :style="{ '--accent': chartTheme.primary }">
        <div
          class="metric-head"
          :title="`统计周期内「有效」${typeLabel}数：存在用户已安装成功且未卸载`"
        >{{ typeLabel }}数量</div>
        <div class="metric-value">{{ fmtNumber(overview?.count) }}</div>
        <div class="metric-delta" :class="deltaTone(overview?.weekRatio)">
          <template v-if="overview?.weekRatio != null">
            <span class="arrow">{{ (overview?.weekRatio ?? 0) >= 0 ? '↗' : '↘' }}</span>
            {{ deltaText(overview?.weekRatio, '%') }}
            <span class="metric-period">较{{ periodLabel }}</span>
          </template>
          <template v-else>
            <span class="metric-period">较{{ periodLabel }}</span>
            新增
          </template>
        </div>
        <span class="card-icon">⚡</span>
      </article>

      <article class="metric-card" :style="{ '--accent': chartTheme.primary }">
        <div class="metric-head">安装次数</div>
        <div class="metric-value">{{ fmtNumber(overview?.installCount) }}</div>
        <div class="metric-delta" :class="deltaTone(overview?.installWeekRatio)">
          <template v-if="overview?.installWeekRatio != null">
            <span class="arrow">{{ (overview?.installWeekRatio ?? 0) >= 0 ? '↗' : '↘' }}</span>
            {{ deltaText(overview?.installWeekRatio, '%') }}
            <span class="metric-period">较{{ periodLabel }}</span>
          </template>
          <template v-else>
            <span class="metric-period">较{{ periodLabel }}</span>
            新增
          </template>
        </div>
        <span class="card-icon">⬇</span>
      </article>

      <article class="metric-card" :style="{ '--accent': chartTheme.primary }">
        <div class="metric-head">调用次数</div>
        <div class="metric-value">{{ fmtNumber(overview?.invokeCount) }}</div>
        <div class="metric-delta" :class="deltaTone(overview?.invokeWeekRatio)">
          <template v-if="overview?.invokeWeekRatio != null">
            <span class="arrow">{{ (overview?.invokeWeekRatio ?? 0) >= 0 ? '↗' : '↘' }}</span>
            {{ deltaText(overview?.invokeWeekRatio, '%') }}
            <span class="metric-period">较{{ periodLabel }}</span>
          </template>
          <template v-else>
            <span class="metric-period">较{{ periodLabel }}</span>
            新增
          </template>
        </div>
        <span class="card-icon">⚡</span>
      </article>

      <article class="metric-card" :style="{ '--accent': chartTheme.primary }">
        <div class="metric-head" title="整体安装成功率：安装成功次数 ÷ 安装操作次数">整体安装成功率</div>
        <div class="metric-value">{{ fmtPercent(overview?.useRatio) }}</div>
        <div class="metric-delta" :class="deltaTone(overview?.useRatioWeekRatio)">
          <template v-if="overview?.useRatioWeekRatio != null">
            <span class="arrow">{{ (overview?.useRatioWeekRatio ?? 0) >= 0 ? '↗' : '↘' }}</span>
            {{ deltaPointText(overview?.useRatioWeekRatio) }}
            <span class="metric-period">较{{ periodLabel }}</span>
          </template>
          <template v-else>
            <span class="metric-period">较{{ periodLabel }}</span>
            新增
          </template>
        </div>
        <span class="card-icon">✓</span>
      </article>
    </section>

    <section class="charts-grid">
      <article class="chart-card">
        <header class="chart-header">
          <span class="chart-title">{{ typeLabel }}使用热度 TOP10 · {{ currentProfileLabel }}</span>
          <el-radio-group v-model="topMetric" size="small" @change="onTopMetricChange">
            <el-radio-button label="invokeCount" value="invokeCount">调用次数</el-radio-button>
            <el-radio-button label="userCount" value="userCount">使用用户数</el-radio-button>
          </el-radio-group>
        </header>
        <div class="top-chart-wrap">
          <div ref="topChartRef" class="chart-body top-chart" />
          <div class="top-rank-overlay" aria-hidden="true">
            <div
              v-for="row in topOverlayRows"
              :key="`rank-${row.rank}-${row.name}`"
              class="top-rank-row"
            >
              <span class="rank-badge" :class="badgeClass(row.rank)">{{ row.rank }}</span>
              <span class="rank-name">{{ row.name }}</span>
            </div>
          </div>
          <div class="top-value-overlay" aria-hidden="true">
            <div
              v-for="row in topOverlayRows"
              :key="`val-${row.rank}-${row.name}`"
              class="top-value-row"
            >
              {{ fmtNumber(row.value) }}
            </div>
          </div>
          <div v-if="topOverlayRows.length === 0" class="top-empty">暂无数据</div>
        </div>
      </article>

      <article class="chart-card">
        <header class="chart-header">
          <span class="chart-title">{{ typeLabel }}安装趋势</span>
        </header>
        <!-- 自定义图例：中部"安装数量"按钮，点击切换柱子显隐 -->
        <div class="install-legend" role="group" aria-label="安装趋势图例">
          <button
            type="button"
            class="legend-item"
            :class="{ off: !installSeriesVisible }"
            :aria-pressed="installSeriesVisible"
            @click="toggleInstallSeries"
          >
            <svg viewBox="0 0 16 12" width="16" height="12" aria-hidden="true">
              <rect x="1" y="2" width="14" height="8" rx="2" :fill="chartTheme.primary" />
            </svg>
            <span>安装数量</span>
          </button>
        </div>
        <div ref="installTrendChartRef" class="chart-body" />
      </article>

      <article class="chart-card">
        <header class="chart-header">
          <span class="chart-title">{{ typeLabel }}使用趋势</span>
        </header>
        <!-- 自定义图例：用 SVG 绘制"短线 + 空心圆 + 短线"，线不穿过圆 -->
        <div class="invoke-legend" role="group" aria-label="使用趋势图例">
          <button
            type="button"
            class="legend-item"
            :class="{ off: !invokeSeriesVisible.invokeCount }"
            :aria-pressed="invokeSeriesVisible.invokeCount"
            @click="toggleInvokeSeries('invokeCount')"
          >
            <svg viewBox="0 0 24 12" width="24" height="12" aria-hidden="true">
              <line x1="0" y1="6" x2="8" y2="6" :stroke="chartTheme.primary" stroke-width="1.5" stroke-linecap="round" />
              <circle cx="12" cy="6" r="3.5" fill="#ffffff" :stroke="chartTheme.primary" stroke-width="1.5" />
              <line x1="16" y1="6" x2="24" y2="6" :stroke="chartTheme.primary" stroke-width="1.5" stroke-linecap="round" />
            </svg>
            <span>调用次数</span>
          </button>
          <button
            type="button"
            class="legend-item"
            :class="{ off: !invokeSeriesVisible.userCount }"
            :aria-pressed="invokeSeriesVisible.userCount"
            @click="toggleInvokeSeries('userCount')"
          >
            <svg viewBox="0 0 24 12" width="24" height="12" aria-hidden="true">
              <line x1="0" y1="6" x2="8" y2="6" :stroke="chartTheme.accent" stroke-width="1.5" stroke-linecap="round" />
              <circle cx="12" cy="6" r="3.5" fill="#ffffff" :stroke="chartTheme.accent" stroke-width="1.5" />
              <line x1="16" y1="6" x2="24" y2="6" :stroke="chartTheme.accent" stroke-width="1.5" stroke-linecap="round" />
            </svg>
            <span>使用用户数</span>
          </button>
        </div>
        <div ref="invokeTrendChartRef" class="chart-body" />
      </article>

      <article class="chart-card">
        <header class="chart-header">
          <span class="chart-title">本地{{ typeLabel }}安装分布</span>
          <el-radio-group v-model="distributionMetric" size="small" @change="onDistributionMetricChange">
            <el-radio-button label="INSTALL_DIST" value="INSTALL_DIST">安装分布</el-radio-button>
            <el-radio-button label="INSTALL_TREND" value="INSTALL_TREND">安装趋势</el-radio-button>
          </el-radio-group>
        </header>
        <div class="distribution-legend" role="group" aria-label="安装分布图例">
          <button
            class="legend-item"
            :class="{ off: !distributionInstallVisible }"
            :aria-pressed="distributionInstallVisible"
            @click="toggleDistributionInstall"
          >
            <svg viewBox="0 0 24 12" width="24" height="12" aria-hidden="true">
              <line
                x1="0"
                y1="6"
                x2="8"
                y2="6"
                :stroke="chartTheme.primary"
                stroke-width="1.5"
                stroke-linecap="round"
              />
              <circle
                v-if="distributionMetric === 'INSTALL_TREND'"
                cx="12"
                cy="6"
                r="3.5"
                fill="#ffffff"
                :stroke="chartTheme.primary"
                stroke-width="1.5"
              />
              <rect
                v-else
                x="8"
                y="2"
                width="8"
                height="8"
                rx="2"
                :fill="chartTheme.primary2"
              />
              <line
                x1="16"
                y1="6"
                x2="24"
                y2="6"
                :stroke="chartTheme.primary"
                stroke-width="1.5"
                stroke-linecap="round"
              />
            </svg>
            <span>安装用户数</span>
          </button>
        </div>
        <div ref="distributionChartRef" class="chart-body" />
      </article>
    </section>
    </div>

    <ClientUsagePanel v-show="activeView === 'clients'" />
    <!-- 安装记录：逐条流水（插件 + 技能合并），带安装耗时与实际命中仓库 -->
    <InstallLogPanel v-show="activeView === 'installs'" />
  </div>
</template>

<style scoped>
.capability-page {
  padding: 16px 20px 24px;
  background: linear-gradient(180deg, #f4f8ff 0%, #eef3fb 100%);
  min-height: 100%;
}

/* Tab + 查看明细 同行 */
/* 一级视图 tab：与下方「插件/技能」二级 tab 保持同样的按钮尺寸与配色 */
.view-tab-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  border-bottom: 1px solid #e6efff;
  padding-bottom: 10px;
  margin-bottom: 14px;
}
.view-tab {
  border: 1px solid #e6efff;
  background: #fff;
  color: #1f2a44;
  padding: 8px 22px;
  border-radius: 18px;
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.18s;
}
.view-tab:hover { background: #eaf1ff; }
.view-tab.active {
  background: linear-gradient(135deg, #2f6cff, #5aa1ff);
  color: #fff;
  box-shadow: 0 6px 16px -8px rgba(47, 108, 255, 0.6);
}
.tab-actions-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
  gap: 16px;
}
.tab-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  border-bottom: 1px solid #e6efff;
  padding-bottom: 8px;
  flex: 1;
  min-width: 0;
}
.type-tab {
  border: none;
  background: #fff;
  color: #1f2a44;
  padding: 8px 22px;
  border-radius: 18px;
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.18s;
}
.type-tab:hover { background: #eaf1ff; }
.type-tab.active {
  background: linear-gradient(135deg, #2f6cff, #5aa1ff);
  color: #fff;
  box-shadow: 0 6px 16px -8px rgba(47, 108, 255, 0.6);
}
.detail-btn { flex-shrink: 0; }

/* 筛选区 */
.filter-bar-card {
  background: #fff;
  border-radius: 12px;
  padding: 14px 18px;
  margin-bottom: 14px;
  box-shadow: 0 1px 3px rgba(31, 42, 68, 0.04);
}
.filter-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.filter-label { color: #4b5563; font-size: 13px; }
.sep { color: #9ca3af; }
/* 快捷档与其他筛选控件统一默认尺寸（32px），不再压缩 padding，保证整行高度一致 */
.shortcut-group .el-button { padding: 8px 15px; }

/* 指标卡 */
.overview-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  margin-bottom: 14px;
}
.metric-card {
  --accent: #2f6cff;
  position: relative;
  background: #fff;
  border-radius: 12px;
  padding: 18px 20px;
  box-shadow: 0 1px 3px rgba(31, 42, 68, 0.05);
  overflow: hidden;
}
.metric-card::before {
  content: '';
  position: absolute;
  inset: 0 auto 0 0;
  width: 4px;
  background: linear-gradient(180deg, var(--accent), #93c5fd);
}
.metric-head { color: #6b7280; font-size: 13px; }
.metric-value { color: #1f2a44; font-size: 30px; font-weight: 700; margin: 6px 0 4px; letter-spacing: 0.4px; }
.metric-delta { display: inline-flex; align-items: center; gap: 4px; font-size: 12px; }
.metric-delta.up { color: #16a34a; }
.metric-delta.down { color: #ef4444; }
.metric-period { color: #9ca3af; margin-left: 4px; }
.metric-delta .arrow { font-size: 12px; }
.card-icon {
  position: absolute;
  top: 16px;
  right: 18px;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: #eaf1ff;
  color: var(--accent);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
}

/* 图表 */
.charts-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.chart-card {
  background: #fff;
  border-radius: 12px;
  padding: 14px 18px 8px;
  box-shadow: 0 1px 3px rgba(31, 42, 68, 0.05);
}
.chart-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 4px;
}
.chart-title { color: #1f2a44; font-weight: 600; font-size: 14px; }
.chart-sub { color: #9ca3af; font-size: 12px; }
.chart-body { height: 280px; }

/* 使用趋势：自定义 HTML 图例（SVG 绘制短线 + 空心圆 + 短线，线不穿过圆） */
.invoke-legend {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 28px;
  padding: 4px 0 6px;
}
.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  background: transparent;
  border: 0;
  padding: 4px 8px;
  border-radius: 4px;
  cursor: pointer;
  color: #374151;
  font-size: 12px;
  transition: opacity 0.18s ease;
}
.legend-item:hover { background: rgba(47, 108, 255, 0.06); }
.legend-item.off { opacity: 0.35; }
.legend-item svg { flex-shrink: 0; display: block; }

/* 安装分布：使用同一个 legend-item 视觉，但分布图图例位置略不同 */
.distribution-legend {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 28px;
  padding: 0 0 6px;
}

/* 安装趋势：复用 legend-item 视觉，"安装数量"按钮控制柱状图 series 显隐 */
.install-legend {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 28px;
  padding: 0 0 6px;
}

/* TOP10 图表：左侧名次胶囊列 + 名称，右侧右对齐数值列 */
.top-chart-wrap {
  position: relative;
  width: 100%;
  height: 280px;
}
.top-chart {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
}

/* 共享 overlay 列基础：与 ECharts grid.top / grid.bottom 完全对齐（px 值） */
.top-rank-overlay,
.top-value-overlay {
  position: absolute;
  top: 18px; /* 与 grid.top 同值 */
  bottom: 28px; /* 与 grid.bottom 同值 */
  display: flex;
  flex-direction: column;
  justify-content: space-around;
  pointer-events: none;
}
.top-rank-overlay {
  left: 12px; /* 与 grid.left 同基线，让出 12~176 的纵向展示区 */
  width: 164px; /* 容纳名次胶囊 + 名称，留 4px 间距到柱子起点 (grid.left=180) */
  gap: 0;
}
.top-value-overlay {
  right: 14px;
  width: 78px;
}
.top-empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #9ca3af;
  font-size: 13px;
}
.top-rank-row,
.top-value-row {
  flex: 1;
  display: flex;
  align-items: center;
}
.top-rank-row {
  gap: 8px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.top-value-row {
  justify-content: flex-end;
  font-weight: 700;
  font-size: 13px;
  font-feature-settings: 'tnum' 1; /* 等宽数字 */
  color: #1f2a44;
  letter-spacing: 0.2px;
}
.rank-name {
  font-size: 13px;
  color: #1f2937;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.rank-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 24px;
  height: 20px;
  padding: 0 6px;
  border-radius: 4px;
  font-size: 12px;
  font-weight: 700;
  /* 序号始终紧贴徽章左缘 */
  text-align: left;
  font-feature-settings: 'tnum' 1;
  box-sizing: border-box;
}
.rank-badge.rank-1 { background: #ff6b35; color: #fff; }
.rank-badge.rank-2 { background: #fa8c16; color: #fff; }
.rank-badge.rank-3 { background: #ffc53d; color: #fff; }
.rank-badge.rank-gray { background: #eef0f5; color: #4a5568; font-weight: 600; }

@media (max-width: 1100px) {
  .overview-grid { grid-template-columns: repeat(2, 1fr); }
  .charts-grid { grid-template-columns: 1fr; }
  .tab-actions-row { flex-wrap: wrap; }
}
</style>
