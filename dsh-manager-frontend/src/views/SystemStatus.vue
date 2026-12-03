<script setup lang="ts">
/**
 * 运行状态（系统管理）：数据库 / Redis / Centrifugo / JVM / 磁盘 / 审计队列。
 *
 * 只读探测，任何依赖不可用都只会在对应卡片上标红，不会让整页报错。
 * 30s 自动刷新，也可以手动刷新。
 */
import { onMounted, onUnmounted, ref } from 'vue'
import { getSystemStatus, type SystemStatus } from '@/api/system'

const loading = ref(false)
const data = ref<SystemStatus | null>(null)
let timer: number | null = null

const STATUS_TYPE: Record<string, 'success' | 'warning' | 'danger' | 'info'> = {
  OK: 'success',
  WARN: 'warning',
  DOWN: 'danger',
  SKIP: 'info',
}
const STATUS_LABEL: Record<string, string> = {
  OK: '正常',
  WARN: '告警',
  DOWN: '异常',
  SKIP: '未启用',
}

async function load() {
  loading.value = true
  try {
    data.value = await getSystemStatus()
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

function formatUptime(seconds: number): string {
  const d = Math.floor(seconds / 86400)
  const h = Math.floor((seconds % 86400) / 3600)
  const m = Math.floor((seconds % 3600) / 60)
  if (d > 0) return `${d} 天 ${h} 小时`
  if (h > 0) return `${h} 小时 ${m} 分`
  return `${m} 分钟`
}

function heapPercent(): number {
  if (!data.value || !data.value.heapMaxMb) return 0
  return Math.min(100, Math.round((data.value.heapUsedMb / data.value.heapMaxMb) * 100))
}

function diskPercent(): number {
  if (!data.value || !data.value.diskTotalMb) return 0
  return Math.min(100, Math.round(((data.value.diskTotalMb - data.value.diskFreeMb) / data.value.diskTotalMb) * 100))
}

onMounted(() => {
  void load()
  timer = window.setInterval(load, 30_000)
})
onUnmounted(() => {
  if (timer !== null) window.clearInterval(timer)
})
</script>

<template>
  <div class="page" v-loading="loading">
    <div class="head">
      <span class="hint">每 30 秒自动刷新{{ data ? `，最近采集：${data.generatedAt}` : '' }}</span>
      <el-button size="small" @click="load">立即刷新</el-button>
    </div>

    <div v-if="data" class="grid">
      <el-card shadow="never" class="card">
        <div class="card-title">JVM</div>
        <div class="metric"><span>已运行</span><strong>{{ formatUptime(data.uptimeSeconds) }}</strong></div>
        <div class="metric"><span>堆内存</span><strong>{{ data.heapUsedMb }} / {{ data.heapMaxMb }} MB</strong></div>
        <el-progress :percentage="heapPercent()" :stroke-width="8" :status="heapPercent() > 85 ? 'exception' : undefined" />
        <div class="metric"><span>线程数</span><strong>{{ data.threadCount }}</strong></div>
      </el-card>

      <el-card shadow="never" class="card">
        <div class="card-title">数据库</div>
        <div class="metric">
          <span>连通性</span>
          <el-tag size="small" :type="data.dbOk ? 'success' : 'danger'">{{ data.dbOk ? '正常' : '异常' }}</el-tag>
        </div>
        <div class="metric"><span>探测耗时</span><strong>{{ data.dbLatencyMs }} ms</strong></div>
        <div class="metric" v-if="data.dbPoolMax">
          <span>连接池</span>
          <strong>{{ data.dbPoolActive }} 活跃 / {{ data.dbPoolIdle }} 空闲 / {{ data.dbPoolMax }} 上限</strong>
        </div>
      </el-card>

      <el-card shadow="never" class="card">
        <div class="card-title">审计与磁盘</div>
        <div class="metric"><span>异步队列积压</span><strong>{{ data.auditQueueBacklog }} 条</strong></div>
        <div class="metric"><span>近 24h 失败请求</span><strong>{{ data.auditFail24h }} 次</strong></div>
        <div class="metric"><span>磁盘剩余</span><strong>{{ data.diskFreeMb }} / {{ data.diskTotalMb }} MB</strong></div>
        <el-progress :percentage="diskPercent()" :stroke-width="8" :status="diskPercent() > 90 ? 'exception' : undefined" />
      </el-card>
    </div>

    <el-card shadow="never" class="checks">
      <div class="card-title">体检明细</div>
      <el-table :data="data?.checks ?? []" border stripe size="small">
        <el-table-column prop="name" label="检查项" width="150" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="STATUS_TYPE[row.status] || 'info'">
              {{ STATUS_LABEL[row.status] || row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="detail" label="说明" min-width="260" />
        <el-table-column label="耗时" width="90">
          <template #default="{ row }">{{ row.latencyMs == null ? '—' : `${row.latencyMs} ms` }}</template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.page {
  padding: 4px;
}
.head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}
.hint {
  color: #909399;
  font-size: 12px;
}
.grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(280px, 1fr));
  gap: 12px;
  margin-bottom: 12px;
}
.card-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 10px;
}
.metric {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: #606266;
  margin-bottom: 8px;
}
.metric strong {
  color: #303133;
  font-weight: 600;
}
.checks {
  margin-top: 4px;
}
</style>
