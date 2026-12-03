<script setup lang="ts">
/**
 * 运行状态（系统管理）·多实例版
 *
 * 数据来源是「每个后端实例自己每 15s 上报的心跳 + 体检快照」，不是页面所在机器的状态，
 * 所以前端和后端分开部署、后端多台时也不会看错：首屏给整体结论，点某一行看那台的明细。
 * 心跳超过 60s 的实例标为离线，仍可查看它最后一帧快照，便于事后定位。
 */
import { onMounted, onUnmounted, ref } from 'vue'
import {
  getInstanceStatus,
  listInstances,
  type InstanceOverview,
  type InstanceStatusRow,
  type SystemStatus,
} from '@/api/system'

const loading = ref(false)
const overview = ref<InstanceOverview | null>(null)

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<SystemStatus | null>(null)
const detailRow = ref<InstanceStatusRow | null>(null)

let timer: number | null = null

const STATUS_TYPE: Record<string, 'success' | 'warning' | 'danger' | 'info'> = {
  OK: 'success',
  WARN: 'warning',
  DOWN: 'danger',
  OFFLINE: 'info',
  UNKNOWN: 'info',
}
const STATUS_LABEL: Record<string, string> = {
  OK: '正常',
  WARN: '告警',
  DOWN: '异常',
  OFFLINE: '离线',
  UNKNOWN: '未知',
  SKIP: '未启用',
}

async function load() {
  loading.value = true
  try {
    overview.value = await listInstances()
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

async function openDetail(row: InstanceStatusRow) {
  detailRow.value = row
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getInstanceStatus(row.instanceId)
  } catch {
    /* 拦截器已提示 */
  } finally {
    detailLoading.value = false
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

function formatAge(seconds: number): string {
  if (seconds < 60) return `${seconds} 秒前`
  if (seconds < 3600) return `${Math.floor(seconds / 60)} 分钟前`
  if (seconds < 86400) return `${Math.floor(seconds / 3600)} 小时前`
  return `${Math.floor(seconds / 86400)} 天前`
}

function heapPercent(target: SystemStatus | null): number {
  if (!target || !target.heapMaxMb) return 0
  return Math.min(100, Math.round((target.heapUsedMb / target.heapMaxMb) * 100))
}

function diskPercent(target: SystemStatus | null): number {
  if (!target || !target.diskTotalMb) return 0
  const used = target.diskTotalMb - target.diskFreeMb
  return Math.min(100, Math.round((used / target.diskTotalMb) * 100))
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
      <span class="hint">
        各实例每 15 秒上报一次心跳，超过 60 秒未心跳标为离线
        <template v-if="overview">，最近汇总：{{ overview.generatedAt }}</template>
      </span>
      <el-button size="small" @click="load">立即刷新</el-button>
    </div>

    <div class="grid">
      <el-card shadow="never" class="card">
        <div class="card-title">实例总数</div>
        <div class="big">{{ overview?.total ?? 0 }}</div>
        <div class="metric"><span>在线</span><strong>{{ overview?.online ?? 0 }}</strong></div>
        <div class="metric"><span>离线</span><strong>{{ overview?.offline ?? 0 }}</strong></div>
      </el-card>

      <el-card shadow="never" class="card">
        <div class="card-title">整体状态</div>
        <div class="big">
          <el-tag :type="STATUS_TYPE[overview?.worstStatus ?? 'UNKNOWN'] || 'info'" effect="dark">
            {{ STATUS_LABEL[overview?.worstStatus ?? 'UNKNOWN'] || overview?.worstStatus || '未知' }}
          </el-tag>
        </div>
        <div class="metric"><span>判定口径</span><strong>取全部实例最差项</strong></div>
      </el-card>

      <el-card shadow="never" class="card">
        <div class="card-title">版本分布</div>
        <div v-if="!overview || !Object.keys(overview.versions).length" class="empty">暂无数据</div>
        <div v-for="(count, version) in overview?.versions ?? {}" :key="version" class="metric">
          <span>{{ version }}</span><strong>{{ count }} 台</strong>
        </div>
        <div class="hint small">版本不一致通常意味着滚动升级卡住了</div>
      </el-card>
    </div>

    <el-card shadow="never" class="checks">
      <div class="card-title">实例列表</div>
      <el-table :data="overview?.instances ?? []" border stripe size="small">
        <el-table-column label="实例" min-width="200">
          <template #default="{ row }">
            <div class="mono">{{ row.instanceId }}</div>
            <div class="hint small">{{ row.ip || '—' }}<template v-if="row.port">:{{ row.port }}</template></div>
          </template>
        </el-table-column>
        <el-table-column prop="version" label="版本" width="100" />
        <el-table-column label="启动时间" width="170">
          <template #default="{ row }">{{ row.startTime || '—' }}</template>
        </el-table-column>
        <el-table-column label="最近心跳" width="110">
          <template #default="{ row }">
            <span :class="{ danger: !row.online }">{{ formatAge(row.heartbeatAgeSeconds) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="STATUS_TYPE[row.status] || 'info'">
              {{ STATUS_LABEL[row.status] || row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="最差检查项" min-width="220">
          <template #default="{ row }">
            <template v-if="row.worstCheckName">
              <span class="worst">{{ row.worstCheckName }}</span>
              <span class="hint small"> · {{ row.worstCheckDetail }}</span>
            </template>
            <span v-else class="hint">全部正常</span>
          </template>
        </el-table-column>
        <el-table-column label="堆内存" width="130">
          <template #default="{ row }">{{ row.heapUsedMb }} / {{ row.heapMaxMb }} MB</template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">查看明细</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog
      v-model="detailVisible"
      :title="detailRow ? `实例明细 · ${detailRow.instanceId}` : '实例明细'"
      width="860px"
      top="6vh"
      append-to-body
    >
      <div v-loading="detailLoading">
        <div v-if="detailRow && !detailRow.online" class="offline">
          该实例已离线（最近心跳 {{ formatAge(detailRow.heartbeatAgeSeconds) }}），下面是它最后一帧快照。
        </div>
        <template v-if="detail">
          <div class="grid inner">
            <el-card shadow="never" class="card">
              <div class="card-title">JVM</div>
              <div class="metric">
                <span>已运行</span><strong>{{ formatUptime(detail.uptimeSeconds) }}</strong>
              </div>
              <div class="metric">
                <span>堆内存</span><strong>{{ detail.heapUsedMb }} / {{ detail.heapMaxMb }} MB</strong>
              </div>
              <el-progress
                :percentage="heapPercent(detail)"
                :stroke-width="8"
                :status="heapPercent(detail) > 85 ? 'exception' : undefined"
              />
              <div class="metric"><span>线程数</span><strong>{{ detail.threadCount }}</strong></div>
            </el-card>

            <el-card shadow="never" class="card">
              <div class="card-title">数据库</div>
              <div class="metric">
                <span>连通性</span>
                <el-tag size="small" :type="detail.dbOk ? 'success' : 'danger'">
                  {{ detail.dbOk ? '正常' : '异常' }}
                </el-tag>
              </div>
              <div class="metric"><span>探测耗时</span><strong>{{ detail.dbLatencyMs }} ms</strong></div>
              <div v-if="detail.dbPoolMax" class="metric">
                <span>连接池</span>
                <strong>{{ detail.dbPoolActive }} 活跃 / {{ detail.dbPoolIdle }} 空闲 / {{ detail.dbPoolMax }} 上限</strong>
              </div>
              <div class="hint small">
                仅代表该实例连的库入口；按节点看依赖需在后端配置 dsh.monitor.dependencies.db-nodes / redis-nodes
              </div>
            </el-card>

            <el-card shadow="never" class="card">
              <div class="card-title">审计与磁盘</div>
              <div class="metric"><span>异步队列积压</span><strong>{{ detail.auditQueueBacklog }} 条</strong></div>
              <div class="metric"><span>近 24h 失败请求</span><strong>{{ detail.auditFail24h }} 次</strong></div>
              <div class="metric"><span>磁盘剩余</span><strong>{{ detail.diskFreeMb }} / {{ detail.diskTotalMb }} MB</strong></div>
              <el-progress
                :percentage="diskPercent(detail)"
                :stroke-width="8"
                :status="diskPercent(detail) > 90 ? 'exception' : undefined"
              />
            </el-card>
          </div>

          <el-table :data="detail.checks" border stripe size="small">
            <el-table-column prop="name" label="检查项" width="150" />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag size="small" :type="STATUS_TYPE[row.status] || 'info'">
                  {{ STATUS_LABEL[row.status] || row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="detail" label="说明" min-width="300" />
            <el-table-column label="耗时" width="90">
              <template #default="{ row }">{{ row.latencyMs == null ? '—' : `${row.latencyMs} ms` }}</template>
            </el-table-column>
          </el-table>
        </template>
      </div>
    </el-dialog>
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
.small {
  font-size: 11px;
}
.grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  gap: 12px;
  margin-bottom: 12px;
}
.grid.inner {
  margin-bottom: 12px;
}
.card-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 10px;
}
.big {
  font-size: 22px;
  font-weight: 700;
  color: #303133;
  margin-bottom: 8px;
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
.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
  color: #303133;
}
.danger {
  color: #f56c6c;
}
.worst {
  color: #e6a23c;
  font-weight: 600;
}
.offline {
  margin-bottom: 12px;
  padding: 8px 12px;
  border-radius: 4px;
  background: #fdf6ec;
  color: #b88230;
  font-size: 12px;
}
.empty {
  color: #909399;
  font-size: 12px;
  margin-bottom: 8px;
}
</style>
