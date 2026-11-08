<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Calendar, Refresh, Search, UserFilled } from '@element-plus/icons-vue'
import * as echarts from 'echarts'
import {
  getCapabilityDetail,
  getCapabilityDetailByName,
  listCapabilityTenants,
  listCapabilityProfiles,
  ALL_PROFILES,
  toProfileOptions,
  profileLabel,
  type CapabilityDetailQuery,
  type ProfileOption,
} from '@/api/capability'
import type { CapabilityDetailRow, CapabilityDetailInfo } from '@/types/api'

const route = useRoute()
const router = useRouter()

const activeType = ref<'PLUGIN' | 'SKILL'>('PLUGIN')
const typeLabel = computed(() => (activeType.value === 'PLUGIN' ? '插件' : '技能'))

const filters = reactive<{
  startTime: string
  endTime: string
  rangeDays: 7 | 30 | 90 | null
  tenantId: string
  name: string
  /** 默认「全部环境」= 不向后端传 profile，明细口径与改造前完全一致 */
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
const list = ref<CapabilityDetailRow[]>([])
const total = ref(0)
const loading = ref(false)
const page = ref(1)
const size = ref(10)

/** 列表排序字段：与左侧表格列一致（调用次数 / 使用用户 / 安装成功率 / 调用成功率 / 名称），
 *  方向由 sortDir 控制；两者变化都回到第 1 页重新拉取。
 *  默认按安装成功率降序：明细是目录全量，未安装项显示 0.0%，按调用量排序时全为 0 会并列，
 *  有安装记录的项会被排到末页。字段/方向均经后端白名单校验，非法值回退默认。 */
const sortBy = ref<'invokeCount' | 'userCount' | 'useRatio' | 'invokeSuccessRatio' | 'name'>('useRatio')
const sortDir = ref<'asc' | 'desc'>('desc')

/** 当前选中的明细（master-detail 右侧） */
const selectedRow = ref<CapabilityDetailRow | null>(null)
const detailInfo = ref<CapabilityDetailInfo | null>(null)
const detailLoading = ref(false)
const trendChartRef = ref<HTMLDivElement>()
let trendChart: echarts.ECharts | null = null

/** 右侧「每日明细」表格前端分页（daily 数据一次性随详情返回，故本地切片即可，无需再请求后端） */
const dailyPage = ref(1)
const dailyPageSize = ref(10)
/** 明细总天数（分页 total） */
const dailyTotal = computed(() => detailInfo.value?.daily?.length ?? 0)
/** 当前页的每日明细切片 */
const dailyPageRows = computed(() => {
  const all = detailInfo.value?.daily ?? []
  const start = (dailyPage.value - 1) * dailyPageSize.value
  return all.slice(start, start + dailyPageSize.value)
})
/** 序号列跨页连续：显示全局序号而非当前页内序号 */
function dailyIndex(i: number) {
  return (dailyPage.value - 1) * dailyPageSize.value + i + 1
}
function onDailyPageChange(p: number) {
  dailyPage.value = p
}
function onDailySizeChange(s: number) {
  dailyPageSize.value = s
  dailyPage.value = 1
}

function buildQuery(): CapabilityDetailQuery {
  return {
    type: activeType.value,
    page: page.value,
    size: size.value,
    sortBy: sortBy.value,
    sortDir: sortDir.value,
    rangeDays: filters.rangeDays ?? undefined,
    startTime: filters.startTime || undefined,
    endTime: filters.endTime || undefined,
    tenantId: filters.tenantId || undefined,
    name: filters.name || undefined,
    ...(filters.profile === ALL_PROFILES ? {} : { profile: filters.profile }),
  }
}

/** 当前页的最大调用量，用于 master 列表条形宽度计算 */
const maxInvoke = computed(() =>
  list.value.reduce((m, r) => (r.invokeCount > m ? r.invokeCount : m), 0),
)

function barWidth(value: number) {
  if (!value) return 0
  const ratio = value / Math.max(1, maxInvoke.value)
  return Math.min(100, ratio * 100)
}

async function fetchList() {
  loading.value = true
  try {
    const res = await getCapabilityDetail(buildQuery())
    list.value = res.list
    total.value = res.total
    // 默认选中第一行；如果已有选中项还在新页中则保持
    if (res.list.length > 0) {
      const stillSelected = selectedRow.value && res.list.some((r) => rowKey(r) === rowKey(selectedRow.value!))
      if (!stillSelected) {
        selectRow(res.list[0])
      } else {
        // 时间/租户筛选变化后，已选中项仍在列表中，但其明细仍属旧窗口，需同步刷新右侧数据
        void fetchDetail(selectedRow.value!)
      }
    } else {
      selectedRow.value = null
      detailInfo.value = null
    }
  } finally {
    loading.value = false
  }
}

async function fetchDetail(row: CapabilityDetailRow) {
  detailLoading.value = true
  try {
    const info = await getCapabilityDetailByName({
      type: activeType.value,
      name: row.name,
      capCode: row.capCode,
      rangeDays: filters.rangeDays ?? undefined,
      startTime: filters.startTime || undefined,
      endTime: filters.endTime || undefined,
      tenantId: filters.tenantId || undefined,
      ...(filters.profile === ALL_PROFILES ? {} : { profile: filters.profile }),
    })
    detailInfo.value = info
    // 切换能力项或时间窗口后天数变化，分页必须回到第 1 页，否则可能停在越界页显示空白
    dailyPage.value = 1
    await nextTick()
    renderTrendChart(info)
  } catch {
    detailInfo.value = null
  } finally {
    detailLoading.value = false
  }
}

function selectRow(row: CapabilityDetailRow) {
  selectedRow.value = row
  void fetchDetail(row)
}

/** 列表行唯一键：优先 capCode（空码时后端已兜底为 capName），兜底回退 name。 */
function rowKey(row: CapabilityDetailRow): string {
  return row.capCode || row.name
}

function onQuery() {
  page.value = 1
  void fetchList()
}

/** 切换排序字段或方向：回到第 1 页重新拉取（后端按 sortBy/sortDir 白名单重排） */
function onSortChange() {
  page.value = 1
  void fetchList()
}

function onPageChange(p: number) {
  page.value = p
  void fetchList()
}

function applyRange(days: 7 | 30 | 90) {
  filters.rangeDays = days
  filters.startTime = ''
  filters.endTime = ''
  onQuery()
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
  onQuery()
}

function goBack() {
  router.push({
    name: 'capability-analysis',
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

/** 页面级刷新：由顶部菜单「刷新」按钮（workbuddy:refresh-page 事件）触发。
 *  本页不再自带刷新按钮，避免与顶部全局刷新重复。 */
function refreshAll() {
  void fetchList()
}

/** 选中项的每日趋势图 */
function renderTrendChart(info: CapabilityDetailInfo) {
  if (!trendChart && trendChartRef.value) {
    trendChart = echarts.init(trendChartRef.value)
  }
  if (!trendChart || !info.daily) return
  trendChart.setOption(
    {
      tooltip: { trigger: 'axis' },
      // legend.data 必须与下方 series.name 完全一致，否则图例点击失效
      legend: { data: ['每日调用', '每日使用用户'], top: 0 },
      grid: { left: 40, right: 40, top: 36, bottom: 30 },
      xAxis: { type: 'category', data: info.daily.map((d) => d.date.slice(5)), axisLine: { lineStyle: { color: '#e6efff' } } },
      yAxis: [
        { type: 'value', name: '调用', position: 'left', splitLine: { lineStyle: { color: '#e6efff' } } },
        { type: 'value', name: '用户', position: 'right', splitLine: { show: false } },
      ],
      series: [
        {
          name: '每日调用',
          type: 'line',
          smooth: true,
          symbol: 'circle',
          symbolSize: 6,
          lineStyle: { color: '#2f6cff', width: 2 },
          itemStyle: { color: '#2f6cff' },
          data: info.daily.map((d) => d.invokeCount ?? 0),
        },
        {
          name: '每日使用用户',
          type: 'line',
          yAxisIndex: 1,
          smooth: true,
          symbol: 'circle',
          symbolSize: 5,
          lineStyle: { color: '#22c55e', width: 2 },
          itemStyle: { color: '#22c55e' },
          data: info.daily.map((d) => d.userCount ?? 0),
        },
      ],
    },
    // notMerge:true 切换数据时强制全量替换 series/xAxis，
    // 避免切换能力项/PLUGIN<->SKILL 后旧 series 残留导致新图不可见
    true,
  )
  // 兜底：首次渲染或父容器刚变化时，主动 resize 一次保证 canvas 尺寸正确
  trendChart.resize()
}

function fmtNumber(n: number | null | undefined) {
  if (n == null) return '-'
  return Number(n).toLocaleString('zh-CN')
}
function fmtPercent(n: number | null | undefined) {
  if (n == null) return '-'
  // 安装成功率等百分比防御性封顶：后端公式已保证 0~100，此处兜底避免异常数据 >100%（如历史 200% 问题）
  const v = Math.min(100, Math.max(0, Number(n)))
  return `${v.toFixed(1)}%`
}
function fmtTime(iso?: string) {
  if (!iso) return '-'
  try {
    const d = new Date(iso)
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
  } catch {
    return '-'
  }
}

function resizeChart() {
  trendChart?.resize()
}

onMounted(async () => {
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
  await fetchList()
  window.addEventListener('resize', resizeChart)
  // 顶部菜单的「刷新」按钮触发本页重新查询（本页已移除自带刷新按钮）
  window.addEventListener('workbuddy:refresh-page', refreshAll)
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', resizeChart)
  window.removeEventListener('workbuddy:refresh-page', refreshAll)
  trendChart?.dispose()
  trendChart = null
})

/** Tab 切换时切换 type 并清空选中态 + 清理 ECharts 实例，避免切换后旧图残留 */
watch(activeType, () => {
  selectedRow.value = null
  detailInfo.value = null
  page.value = 1
  // 主动释放旧图表实例，renderTrendChart 会在新数据到来时重新 init
  trendChart?.dispose()
  trendChart = null
  void fetchList()
})
</script>

<template>
  <div class="capability-detail-page">
    <header class="header-row">
      <el-button link :icon="ArrowLeft" type="primary" @click="goBack">返回分析总览</el-button>
    </header>

    <section class="filter-bar-card">
      <div class="filter-row">
        <div class="tabs">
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
        <el-button-group class="shortcut-group">
          <el-button :type="filters.rangeDays === 7 ? 'primary' : 'default'" @click="applyRange(7)">近 7 日</el-button>
          <el-button :type="filters.rangeDays === 30 ? 'primary' : 'default'" @click="applyRange(30)">近 30 日</el-button>
          <el-button :type="filters.rangeDays === 90 ? 'primary' : 'default'" @click="applyRange(90)">近 90 日</el-button>
        </el-button-group>
        <el-date-picker v-model="filters.startTime" type="date" placeholder="开始日期" value-format="YYYY-MM-DD" style="width: 140px" @change="onCustomDate" />
        <span class="sep">至</span>
        <el-date-picker v-model="filters.endTime" type="date" placeholder="结束日期" value-format="YYYY-MM-DD" style="width: 140px" @change="onCustomDate" />
        <el-select v-model="filters.tenantId" placeholder="租户范围" style="width: 160px" clearable>
          <el-option v-for="t in tenants" :key="t.id || t.name" :label="t.name" :value="t.id" />
        </el-select>
        <el-select v-model="filters.profile" placeholder="全部环境" style="width: 150px" @change="onQuery">
          <el-option v-for="o in profileOptions" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <el-input v-model="filters.name" :placeholder="`搜索${typeLabel}名称`" clearable style="width: 180px" :prefix-icon="Search" @keyup.enter="onQuery" />
        <span class="sort-label">排序</span>
        <el-select v-model="sortBy" size="default" style="width: 148px" @change="onSortChange">
          <el-option label="按调用次数" value="invokeCount" />
          <el-option label="按使用用户" value="userCount" />
          <el-option label="按安装成功率" value="useRatio" />
          <el-option label="按调用成功率" value="invokeSuccessRatio" />
          <el-option label="按名称" value="name" />
        </el-select>
        <el-select v-model="sortDir" size="default" style="width: 96px" @change="onSortChange">
          <el-option label="降序" value="desc" />
          <el-option label="升序" value="asc" />
        </el-select>
        <el-button type="primary" :loading="loading" :icon="Calendar" @click="onQuery">查询</el-button>
        <el-button :icon="Refresh" @click="resetTime">重置</el-button>
      </div>
    </section>

    <section class="master-detail">
      <aside class="master-panel">
        <div class="master-header">
          <span class="master-title">{{ typeLabel }}列表</span>
          <span class="master-count">共 {{ total }} 个</span>
        </div>
        <div v-loading="loading" class="master-list">
          <div
            v-for="row in list"
            :key="rowKey(row)"
            class="master-item"
            :class="{ active: selectedRow && rowKey(selectedRow) === rowKey(row) }"
            @click="selectRow(row)"
          >
            <div class="master-item-name">
              <span class="rank">{{ list.indexOf(row) + 1 }}</span>
              {{ row.name }}
              <span v-if="row.capCode" class="cap-code">{{ row.capCode }}</span>
              <span style="margin-left: 6px; font-size: 11px; color: #475569; background: #f1f5f9; padding: 1px 6px; border-radius: 4px; white-space: nowrap">{{ currentProfileLabel }}</span>
            </div>
            <div class="master-item-stats">
              <div class="stat-line">
                <span class="bar-bg" :style="{ width: `${barWidth(row.invokeCount)}%`, background: 'linear-gradient(90deg, #c7dcff, #2f6cff)' }" />
                <span class="bar-label">调用量 {{ fmtNumber(row.invokeCount) }}</span>
              </div>
              <div class="stat-row-meta">
                <span class="meta-label">用户数</span>
                <span class="meta-value">{{ fmtNumber(row.userCount) }}</span>
                <span class="meta-label" style="margin-left: 12px">安装成功率</span>
                <span class="meta-value meta-ratio">{{ fmtPercent(row.useRatio) }}</span>
              </div>
              <div class="stat-row-meta">
                <span class="meta-label">调用成功率</span>
                <span class="meta-value meta-ratio">{{ fmtPercent(row.invokeSuccessRatio) }}</span>
              </div>
            </div>
          </div>
          <div v-if="!loading && list.length === 0" class="master-empty">暂无数据</div>
        </div>
        <div class="master-pager">
          <el-pagination
            layout="prev, pager, next"
            :page-size="size"
            :total="total"
            :current-page="page"
            small
            @current-change="onPageChange"
          />
        </div>
      </aside>

      <main class="detail-panel" v-loading="detailLoading">
        <div v-if="selectedRow && detailInfo" class="detail-content">
          <header class="detail-header">
            <div>
              <div class="detail-name-tag">
                <el-tag :type="activeType === 'PLUGIN' ? 'primary' : 'success'" size="small">{{ typeLabel }}</el-tag>
                <h3 class="detail-name">{{ detailInfo.name }}</h3>
                <span v-if="detailInfo.capCode" class="detail-code">{{ detailInfo.capCode }}</span>
              </div>
              <p class="detail-desc">{{ detailInfo.description }}</p>
            </div>
            <div class="detail-meta">
              <span class="meta-row">统计环境：{{ currentProfileLabel }}</span>
              <span class="meta-row">最近活跃：{{ fmtTime(detailInfo.recentActiveTime) }}</span>
            </div>
          </header>

          <section class="detail-metrics">
            <article class="metric-card">
              <div class="metric-icon icon-blue">⚡</div>
              <div>
                <div class="metric-label">调用次数</div>
                <div class="metric-value">{{ fmtNumber(detailInfo.invokeCount) }}</div>
              </div>
            </article>
            <article class="metric-card">
              <div class="metric-icon icon-green">👥</div>
              <div>
                <div class="metric-label">使用用户数</div>
                <div class="metric-value">{{ fmtNumber(detailInfo.userCount) }}</div>
              </div>
            </article>
            <article class="metric-card">
              <div class="metric-icon icon-amber">✓</div>
              <div>
                <div class="metric-label">安装成功率</div>
                <div class="metric-value">{{ fmtPercent(detailInfo.useRatio) }}</div>
              </div>
            </article>
            <article class="metric-card">
              <div class="metric-icon icon-violet">📈</div>
              <div>
                <div class="metric-label">调用成功率</div>
                <div class="metric-value">{{ fmtPercent(detailInfo.invokeSuccessRatio) }}</div>
              </div>
            </article>
            <article class="metric-card">
              <div class="metric-icon icon-slate">🗓</div>
              <div>
                <div class="metric-label">统计天数</div>
                <div class="metric-value">{{ detailInfo.daily?.length ?? 0 }}<span class="metric-suffix">天</span></div>
              </div>
            </article>
          </section>

          <section class="chart-card">
            <header class="chart-header">
              <span class="chart-title">{{ detailInfo.name }} · 每日调用与用户趋势</span>
              <span class="chart-sub">近 {{ detailInfo.daily?.length ?? 0 }} 日</span>
            </header>
            <div ref="trendChartRef" class="chart-body" />
          </section>

          <section class="table-card">
            <header class="chart-header">
              <span class="chart-title">最近 {{ detailInfo.daily?.length ?? 0 }} 日明细</span>
            </header>
            <el-table :data="dailyPageRows" size="small" stripe border>
              <el-table-column label="序号" width="80" align="center">
                <template #default="{ $index }">{{ dailyIndex($index) }}</template>
              </el-table-column>
              <el-table-column prop="date" label="日期" min-width="180" />
              <el-table-column prop="invokeCount" label="每日调用次数" min-width="160">
                <template #default="{ row }">{{ fmtNumber(row.invokeCount) }}</template>
              </el-table-column>
              <el-table-column prop="userCount" label="每日使用用户数" min-width="160">
                <template #default="{ row }">{{ fmtNumber(row.userCount) }}</template>
              </el-table-column>
            </el-table>
            <div class="daily-pager">
              <el-pagination
                layout="total, prev, pager, next, sizes"
                :page-size="dailyPageSize"
                :total="dailyTotal"
                :current-page="dailyPage"
                :page-sizes="[5, 10, 20, 50]"
                small
                @current-change="onDailyPageChange"
                @size-change="onDailySizeChange"
              />
            </div>
          </section>
        </div>

        <div v-else class="detail-empty">
          <el-icon class="empty-icon"><UserFilled /></el-icon>
          <p>请从左侧选择一个{{ typeLabel }}查看详细数据</p>
        </div>
      </main>
    </section>
  </div>
</template>

<style scoped>
.capability-detail-page { padding: 16px 20px 24px; }

/* 顶部 */
.header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

/* 筛选 */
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
.tabs { display: flex; gap: 6px; margin-right: 8px; }
.type-tab {
  border: none; background: #f5f7fa; color: #1f2a44;
  padding: 6px 16px; border-radius: 16px;
  font-size: 13px; cursor: pointer;
  transition: all 0.18s;
}
.type-tab:hover { background: #eaf1ff; }
.type-tab.active {
  background: linear-gradient(135deg, #2f6cff, #5aa1ff);
  color: #fff;
  box-shadow: 0 6px 16px -8px rgba(47, 108, 255, 0.6);
}
.sep { color: #9ca3af; }
/* 排序控件前缀：与 .sep 同色系，不占控件高度，保证两个下拉与其它筛选项对齐 */
.sort-label { color: #9ca3af; font-size: 13px; white-space: nowrap; }

/* 主体 master-detail */
.master-detail {
  display: grid;
  grid-template-columns: 320px 1fr;
  gap: 14px;
  min-height: 600px;
}

/* 左 master */
.master-panel {
  background: #fff;
  border-radius: 12px;
  padding: 12px 14px;
  box-shadow: 0 1px 3px rgba(31, 42, 68, 0.05);
  display: flex;
  flex-direction: column;
  max-height: calc(100vh - 220px);
}
.master-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 4px 6px 10px;
  border-bottom: 1px solid #eef3fb;
}
.master-title { color: #1f2a44; font-weight: 600; font-size: 14px; }
.master-count { color: #6b7280; font-size: 12px; }

.master-list {
  flex: 1;
  overflow-y: auto;
  padding: 4px 0;
}
.master-item {
  padding: 10px 12px;
  border-radius: 10px;
  cursor: pointer;
  margin-bottom: 4px;
  border: 1px solid transparent;
  transition: all 0.18s;
}
.master-item:hover { background: #f4f8ff; }
.master-item.active {
  background: linear-gradient(135deg, #eaf1ff, #dde9ff);
  border-color: #2f6cff;
  box-shadow: 0 4px 12px -6px rgba(47, 108, 255, 0.4);
}
.master-item-name {
  display: flex; align-items: center; gap: 8px;
  color: #1f2a44; font-weight: 600;
  font-size: 13px;
  margin-bottom: 6px;
}
.rank {
  display: inline-block;
  min-width: 20px; height: 20px;
  line-height: 20px; text-align: center;
  border-radius: 4px;
  background: #eef3fb; color: #6b7280;
  font-size: 11px;
}
.master-item.active .rank { background: #2f6cff; color: #fff; }
.cap-code {
  color: #9aa4b8;
  font-weight: 400;
  font-size: 11px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.master-item-stats {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.stat-line {
  position: relative;
  height: 16px;
  background: #f4f8ff;
  border-radius: 4px;
  overflow: hidden;
}
.bar-bg {
  position: absolute;
  left: 0; top: 0; bottom: 0;
  border-radius: 4px;
  opacity: 0.85;
}
.bar-label {
  position: relative;
  display: block;
  font-size: 11px;
  color: #1f2a44;
  padding: 1px 8px;
  font-weight: 500;
}
.stat-row-meta {
  display: flex; align-items: center; gap: 6px;
  font-size: 11px;
}
.meta-label { color: #9ca3af; }
.meta-value { color: #1f2a44; font-weight: 500; }
.meta-ratio { color: #16a34a; }

.master-empty {
  padding: 40px 0; text-align: center; color: #9ca3af; font-size: 13px;
}
.master-pager {
  display: flex; justify-content: center; padding: 10px 0 4px;
  border-top: 1px solid #eef3fb;
}

/* 右 detail */
.detail-panel {
  background: #fff;
  border-radius: 12px;
  padding: 18px 20px;
  box-shadow: 0 1px 3px rgba(31, 42, 68, 0.05);
  min-height: 100%;
}
.detail-content { display: flex; flex-direction: column; gap: 14px; }
.detail-header {
  display: flex; justify-content: space-between; align-items: flex-start;
  gap: 12px;
}
.detail-name-tag { display: inline-flex; align-items: center; gap: 8px; }
.detail-name { color: #1f2a44; font-size: 18px; font-weight: 600; margin: 0; }
.detail-code {
  color: #9aa4b8;
  font-size: 12px;
  font-weight: 400;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  background: #f2f4f8;
  padding: 2px 8px;
  border-radius: 4px;
}
.detail-desc { color: #6b7280; font-size: 13px; margin: 6px 0 0; }
.detail-meta { color: #9ca3af; font-size: 12px; }
.meta-row { display: inline-block; }

.detail-metrics {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(120px, 1fr));
  gap: 12px;
}
.metric-card {
  display: flex; align-items: center; gap: 10px;
  background: linear-gradient(180deg, #fafcff, #f4f8ff);
  border-radius: 10px;
  padding: 14px;
  border: 1px solid #eef3fb;
}
.metric-icon {
  width: 36px; height: 36px;
  border-radius: 10px;
  display: flex; align-items: center; justify-content: center;
  font-size: 18px;
}
.metric-icon.icon-blue { background: #dbeafe; color: #2f6cff; }
.metric-icon.icon-green { background: #dcfce7; color: #16a34a; }
.metric-icon.icon-amber { background: #fef3c7; color: #d97706; }
.metric-icon.icon-violet { background: #ede9fe; color: #7c3aed; }
.metric-icon.icon-slate { background: #e2e8f0; color: #475569; }
.metric-label { color: #6b7280; font-size: 12px; }
.metric-value { color: #1f2a44; font-size: 22px; font-weight: 700; }
.metric-suffix { font-size: 12px; color: #9ca3af; margin-left: 4px; font-weight: 400; }

.chart-card,
.table-card {
  background: #fafcff;
  border-radius: 10px;
  padding: 12px 14px;
  border: 1px solid #eef3fb;
}
.chart-header {
  display: flex; justify-content: space-between; align-items: center;
  margin-bottom: 8px;
}
.chart-title { color: #1f2a44; font-weight: 600; font-size: 14px; }
.chart-sub { color: #9ca3af; font-size: 12px; }
.chart-body { height: 260px; }

/* 右侧「每日明细」表格分页 */
.daily-pager {
  display: flex;
  justify-content: flex-end;
  padding: 10px 0 2px;
}

.detail-empty {
  min-height: 400px;
  display: flex; flex-direction: column; align-items: center; justify-content: center;
  color: #9ca3af;
}
.empty-icon { font-size: 56px; margin-bottom: 12px; color: #d1d5db; }

@media (max-width: 1100px) {
  .master-detail { grid-template-columns: 1fr; }
  .master-panel { max-height: 360px; }
  .detail-metrics { grid-template-columns: repeat(2, 1fr); }
}
</style>
