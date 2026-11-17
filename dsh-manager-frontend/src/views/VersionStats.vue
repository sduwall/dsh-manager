<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import * as echarts from 'echarts'
import { Refresh } from '@element-plus/icons-vue'
import { versionStats, type VersionStatsParams } from '@/api/stats'
import type { VersionStat } from '@/types/api'
import TimerangePicker from '@/components/TimerangePicker.vue'
import { formatRatio } from '@/utils/time'

const loading = ref(false)
const list = ref<VersionStat[]>([])

const range = ref<[string, string] | null>(null)
const tenantId = ref('')
const status = ref<string>('')

let pieChart: echarts.ECharts | null = null
let barChart: echarts.ECharts | null = null
const pieRef = ref<HTMLDivElement>()
const barRef = ref<HTMLDivElement>()

async function fetchData() {
  loading.value = true
  try {
    const params: VersionStatsParams = { tenantId: tenantId.value || undefined }
    if (range.value) {
      params.startTime = range.value[0]
      params.endTime = range.value[1]
    }
    if (status.value) params.status = status.value as VersionStatsParams['status']
    const res = await versionStats(params)
    list.value = res.list
    await nextTick()
    renderCharts()
  } finally {
    loading.value = false
  }
}

/** 重置：清空所有筛选条件（时间 + 租户 + 状态）并重新查询 */
function onReset() {
  range.value = null
  tenantId.value = ''
  status.value = ''
  void fetchData()
}

function renderCharts() {
  const names = list.value.map((v) => v.clientVersion)
  const ratioData = list.value.map((v) => ({ name: v.clientVersion, value: v.totalCount }))
  const onlineData = list.value.map((v) => v.onlineCount)
  const totalData = list.value.map((v) => v.totalCount)

  if (!pieChart && pieRef.value) {
    pieChart = echarts.init(pieRef.value)
  }
  pieChart?.setOption({
    tooltip: { trigger: 'item', formatter: '{b}: {c} ({d}%)' },
    legend: { bottom: 0 },
    series: [
      {
        name: '版本占比',
        type: 'pie',
        radius: ['40%', '65%'],
        data: ratioData,
      },
    ],
  })

  if (!barChart && barRef.value) {
    barChart = echarts.init(barRef.value)
  }
  barChart?.setOption({
    tooltip: { trigger: 'axis' },
    legend: { data: ['在线数', '会话总数'] },
    xAxis: { type: 'category', data: names },
    yAxis: { type: 'value' },
    series: [
      { name: '在线数', type: 'bar', data: onlineData },
      { name: '会话总数', type: 'bar', data: totalData },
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
        <el-select v-model="status" placeholder="状态" clearable style="width: 130px" @change="fetchData">
          <el-option label="在线" value="ONLINE" />
          <el-option label="已关闭" value="CLOSED" />
          <el-option label="已接续" value="SUPERSEDED" />
          <el-option label="超时" value="TIMEOUT" />
        </el-select>
        <el-button type="primary" :loading="loading" @click="fetchData">查询</el-button>
        <el-button :icon="Refresh" @click="onReset">重置</el-button>
      </div>
    </el-card>

    <el-row :gutter="16">
      <el-col :span="10">
        <el-card class="page-card">
          <template #header>版本占比</template>
          <div ref="pieRef" class="chart"></div>
        </el-card>
      </el-col>
      <el-col :span="14">
        <el-card class="page-card">
          <template #header>在线数 / 会话总数</template>
          <div ref="barRef" class="chart"></div>
        </el-card>
      </el-col>
    </el-row>

    <el-card class="page-card">
      <template #header>版本明细</template>
      <el-table v-loading="loading" :data="list" border stripe>
        <el-table-column prop="clientVersion" label="版本" min-width="140" />
        <el-table-column prop="onlineCount" label="在线数" min-width="120" />
        <el-table-column prop="totalCount" label="会话总数" min-width="120" />
        <el-table-column label="占比" min-width="120">
          <template #default="{ row }">{{ formatRatio(row.ratio) }}</template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.chart {
  height: 320px;
  width: 100%;
}
</style>
