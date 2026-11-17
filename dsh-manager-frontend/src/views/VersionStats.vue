<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import * as echarts from 'echarts'
import { InfoFilled, Refresh } from '@element-plus/icons-vue'
import { versionStats, type VersionStatsParams } from '@/api/stats'
import type { VersionStat, VersionStatsResult } from '@/types/api'
import TimerangePicker from '@/components/TimerangePicker.vue'
import { formatRatio } from '@/utils/time'

const loading = ref(false)
const list = ref<VersionStat[]>([])
const summary = ref<VersionStatsResult>({
  list: [],
  totalDevices: 0,
  onlineDevices: 0,
  sessionTotal: 0,
  latestVersion: null,
  latestCoverageRatio: 0,
})

const range = ref<[string, string] | null>(null)
const tenantId = ref('')

let pieChart: echarts.ECharts | null = null
let barChart: echarts.ECharts | null = null
const pieRef = ref<HTMLDivElement>()
const barRef = ref<HTMLDivElement>()

const hasData = computed(() => list.value.length > 0)
const latestTag = computed(() => summary.value.latestVersion || '—')

const fmtNumber = (n: number | undefined) => (n ?? 0).toLocaleString('zh-CN')
const fmtPercent = (r: number | undefined) => `${(((r ?? 0) * 1000) / 10).toFixed(1)}%`

async function fetchData() {
  loading.value = true
  try {
    const params: VersionStatsParams = { tenantId: tenantId.value || undefined }
    if (range.value) {
      params.startTime = range.value[0]
      params.endTime = range.value[1]
    }
    const res = await versionStats(params)
    summary.value = res
    list.value = res.list
    await nextTick()
    renderCharts()
  } finally {
    loading.value = false
  }
}

/** 重置：清空时间/租户筛选并重新查询（状态筛选已移除） */
function onReset() {
  range.value = null
  tenantId.value = ''
  void fetchData()
}

function renderCharts() {
  // 后端已按 semver 倒序返回，直接沿用，保证两图顺序一致。
  const names = list.value.map((v) => v.clientVersion)
  const pieData = list.value.map((v) => ({
    name: v.clientVersion,
    value: v.deviceCount,
    itemStyle: v.latest ? { borderColor: '#2f6cff', borderWidth: 2 } : undefined,
  }))
  const deviceData = list.value.map((v) => v.deviceCount)
  const sessionData = list.value.map((v) => v.sessionCount)

  if (!pieChart && pieRef.value) pieChart = echarts.init(pieRef.value)
  pieChart?.setOption({
    tooltip: { trigger: 'item', formatter: '{b}<br/>活跃设备 {c} 台 ({d}%)' },
    legend: { bottom: 0 },
    series: [
      {
        name: '装机分布',
        type: 'pie',
        radius: ['40%', '65%'],
        data: pieData,
      },
    ],
  })

  if (!barChart && barRef.value) barChart = echarts.init(barRef.value)
  barChart?.setOption({
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: { data: ['活跃设备数', '会话次数'] },
    grid: { left: 12, right: 20, bottom: 8, containLabel: true },
    xAxis: { type: 'category', data: names },
    yAxis: [
      { type: 'value', name: '设备数', position: 'left' },
      { type: 'value', name: '会话数', position: 'right' },
    ],
    series: [
      { name: '活跃设备数', type: 'bar', yAxisIndex: 0, data: deviceData, itemStyle: { color: '#2f6cff' } },
      { name: '会话次数', type: 'bar', yAxisIndex: 1, data: sessionData, itemStyle: { color: '#93c5fd' } },
    ],
  })
}

function onResize() {
  pieChart?.resize()
  barChart?.resize()
}

onMounted(() => {
  void fetchData()
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  pieChart?.dispose()
  barChart?.dispose()
  pieChart = null
  barChart = null
})
</script>

<template>
  <div>
    <el-card class="page-card">
      <div class="filter-bar">
        <TimerangePicker v-model="range" @change="fetchData" />
        <el-input v-model="tenantId" placeholder="租户ID" clearable style="width: 150px" @keyup.enter="fetchData" />
        <el-button type="primary" :loading="loading" @click="fetchData">查询</el-button>
        <el-button :icon="Refresh" @click="onReset">重置</el-button>
      </div>
      <div class="filter-note">
        <el-icon><InfoFilled /></el-icon>
        装机占比按<b>去重设备</b>统计：每台设备取所选时间段内最后一次登录的版本；会话次数仅作活跃度参考。
      </div>
    </el-card>

    <div class="kpi-grid">
      <article class="metric-card" style="--accent: #2f6cff">
        <div class="metric-head">活跃设备数
          <el-tooltip content="时间段内有登录行为的去重设备数" placement="top"><el-icon><InfoFilled /></el-icon></el-tooltip>
        </div>
        <div class="metric-value">{{ fmtNumber(summary.totalDevices) }}</div>
        <div class="metric-sub">在线 {{ fmtNumber(summary.onlineDevices) }} 台</div>
      </article>
      <article class="metric-card" style="--accent: #16a34a">
        <div class="metric-head">最新覆盖率
          <el-tooltip content="最新版本设备数 / 活跃设备数" placement="top"><el-icon><InfoFilled /></el-icon></el-tooltip>
        </div>
        <div class="metric-value">{{ fmtPercent(summary.latestCoverageRatio) }}</div>
        <div class="metric-sub">最新版本 {{ latestTag }}</div>
      </article>
      <article class="metric-card" style="--accent: #f59e0b">
        <div class="metric-head">在线设备数
          <el-tooltip content="活跃设备中当前状态为在线的去重设备数" placement="top"><el-icon><InfoFilled /></el-icon></el-tooltip>
        </div>
        <div class="metric-value">{{ fmtNumber(summary.onlineDevices) }}</div>
        <div class="metric-sub">
          <template v-if="summary.totalDevices">占活跃设备 {{ fmtPercent(summary.onlineDevices / summary.totalDevices) }}</template>
          <template v-else>—</template>
        </div>
      </article>
      <article class="metric-card" style="--accent: #8b5cf6">
        <div class="metric-head">会话总次数
          <el-tooltip content="时间段内上报的会话行数，不去重（流量指标）" placement="top"><el-icon><InfoFilled /></el-icon></el-tooltip>
        </div>
        <div class="metric-value">{{ fmtNumber(summary.sessionTotal) }}</div>
        <div class="metric-sub">流量参考，不计入占比</div>
      </article>
    </div>

    <el-row :gutter="16">
      <el-col :span="10">
        <el-card class="page-card">
          <template #header>
            装机分布
            <el-tooltip content="按去重设备数统计的版本占比；蓝框为最新版本" placement="top">
              <el-icon class="header-tip"><InfoFilled /></el-icon>
            </el-tooltip>
          </template>
          <div ref="pieRef" class="chart"></div>
          <el-empty v-if="!hasData && !loading" description="暂无数据" :image-size="60" />
        </el-card>
      </el-col>
      <el-col :span="14">
        <el-card class="page-card">
          <template #header>
            版本 × 设备 / 会话
            <el-tooltip content="设备数与会话数量纲不同，使用双坐标轴分别对比" placement="top">
              <el-icon class="header-tip"><InfoFilled /></el-icon>
            </el-tooltip>
          </template>
          <div ref="barRef" class="chart"></div>
          <el-empty v-if="!hasData && !loading" description="暂无数据" :image-size="60" />
        </el-card>
      </el-col>
    </el-row>

    <el-card class="page-card">
      <template #header>版本明细</template>
      <el-table v-loading="loading" :data="list" border stripe>
        <el-table-column prop="clientVersion" label="版本" min-width="150">
          <template #default="{ row }">
            <span>{{ row.clientVersion }}</span>
            <el-tag v-if="row.latest" type="primary" size="small" effect="dark" class="version-tag">最新</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="deviceCount" label="活跃设备数" min-width="130" />
        <el-table-column prop="onlineCount" label="在线设备数" min-width="130" />
        <el-table-column prop="sessionCount" label="会话次数" min-width="120" />
        <el-table-column label="装机占比" min-width="130">
          <template #default="{ row }">{{ formatRatio(row.ratio) }}</template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.filter-note {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 12px;
  color: #6b7280;
  font-size: 12px;
  line-height: 1.5;
}
.filter-note b { color: #374151; }
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 16px;
}
.metric-card {
  --accent: #2f6cff;
  position: relative;
  background: #fff;
  border-radius: 12px;
  padding: 16px 20px;
  box-shadow: 0 1px 3px rgba(31, 42, 68, 0.05);
  overflow: hidden;
}
.metric-card::before {
  content: '';
  position: absolute;
  inset: 0 auto 0 0;
  width: 4px;
  background: var(--accent);
}
.metric-head {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #6b7280;
  font-size: 13px;
}
.metric-value { color: #1f2a44; font-size: 28px; font-weight: 700; margin: 6px 0 4px; letter-spacing: 0.4px; }
.metric-sub { color: #9ca3af; font-size: 12px; }
.header-tip { color: #9ca3af; margin-left: 6px; vertical-align: middle; }
.version-tag { margin-left: 8px; }
.chart { height: 320px; width: 100%; }
@media (max-width: 1200px) {
  .kpi-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
