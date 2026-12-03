<script setup lang="ts">
/**
 * 运行状态（系统管理）·多实例版
 *
 * 数据来源是「每个后端实例自己每 15s 上报的心跳 + 体检快照」，不是页面所在机器的状态，
 * 所以前端和后端分开部署、后端多台时也不会看错：首屏给整体结论，点某一行看那台的明细。
 * 心跳超过 60s 的实例标为离线，仍可查看它最后一帧快照，便于事后定位。
 */
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createMonitorNode,
  deleteMonitorNode,
  getInstanceStatus,
  listInstances,
  listMonitorNodes,
  updateMonitorNode,
  type DependencyRow,
  type InstanceOverview,
  type InstanceStatusRow,
  type MonitorNode,
  type MonitorNodePayload,
  type SystemStatus,
} from '@/api/system'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
/** 节点清单写入需要单独权限：读页面给 system:status:view，改清单给 system:monitor:manage。 */
const canManageNodes = auth.can('system:monitor:manage')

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

/** 依赖类型的人话名字与颜色，避免页面只出现 MYSQL / OIDC 这种代码值。 */
const KIND_LABEL: Record<string, string> = {
  MYSQL: '数据库',
  REDIS: '缓存',
  CENTRIFUGO: '实时通道',
  OIDC: '认证服务',
}
const KIND_TYPE: Record<string, 'primary' | 'warning' | 'success' | 'info'> = {
  MYSQL: 'primary',
  REDIS: 'warning',
  CENTRIFUGO: 'success',
  OIDC: 'info',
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

/* ---------- 概览分组：依赖按类型分组，实例按服务名分组 ---------- */

const DEPENDENCY_ORDER = ['MYSQL', 'REDIS', 'CENTRIFUGO', 'OIDC'] as const

/** 数据库 / 缓存 / 实时通道 / 认证服务，各一块；没有数据的类型不占位。 */
const dependencyGroups = computed(() => {
  const rows = overview.value?.dependencies ?? []
  return DEPENDENCY_ORDER.map((kind) => ({
    kind,
    label: KIND_LABEL[kind],
    type: KIND_TYPE[kind],
    rows: rows.filter((row) => row.kind === kind),
  })).filter((group) => group.rows.length > 0)
})

/** 后端服务按服务名分组：dsh-manager-backend 与其它接入方各占一张表，不揉在一起。 */
const serviceGroups = computed(() => {
  const rows = overview.value?.instances ?? []
  const map = new Map<string, InstanceStatusRow[]>()
  for (const row of rows) {
    const key = row.serviceName || 'dsh-manager-backend'
    const list = map.get(key) ?? []
    list.push(row)
    map.set(key, list)
  }
  return Array.from(map.entries()).map(([serviceName, instances]) => ({
    serviceName,
    instances,
    total: instances.length,
    online: instances.filter((row) => row.online).length,
    down: instances.filter((row) => row.status === 'DOWN').length,
    warn: instances.filter((row) => row.status === 'WARN').length,
  }))
})

/* ---------- 依赖详情：点开某一行，看各实例对它的探测结果 ---------- */

const depVisible = ref(false)
const depRow = ref<DependencyRow | null>(null)

function openDependency(row: DependencyRow) {
  depRow.value = row
  depVisible.value = true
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

/* ---------- 依赖节点清单（库表维护，改完 10s 内所有实例生效，无需重启） ---------- */

const nodeVisible = ref(false)
const nodeLoading = ref(false)
const nodeSaving = ref(false)
const nodes = ref<MonitorNode[]>([])
/** 正在编辑的节点 id；null 表示新增。 */
const editingId = ref<number | null>(null)

const nodeForm = reactive<MonitorNodePayload>({
  nodeType: 'MYSQL',
  host: '',
  port: 3306,
  label: '',
  enabled: 1,
})

function resetNodeForm(type: string = 'MYSQL') {
  editingId.value = null
  nodeForm.nodeType = type
  nodeForm.host = ''
  nodeForm.port = type === 'REDIS' ? 6379 : 3306
  nodeForm.label = ''
  nodeForm.enabled = 1
}

async function openNodeDialog() {
  nodeVisible.value = true
  resetNodeForm()
  await loadNodes()
}

async function loadNodes() {
  nodeLoading.value = true
  try {
    nodes.value = await listMonitorNodes()
  } catch {
    /* 拦截器已提示 */
  } finally {
    nodeLoading.value = false
  }
}

function editNode(row: MonitorNode) {
  editingId.value = row.id
  nodeForm.nodeType = row.nodeType
  nodeForm.host = row.host
  nodeForm.port = row.port
  nodeForm.label = row.label || ''
  nodeForm.enabled = row.enabled
}

async function submitNode() {
  if (!nodeForm.host.trim()) {
    ElMessage.warning('请填写主机名或 IP')
    return
  }
  nodeSaving.value = true
  try {
    const payload: MonitorNodePayload = {
      nodeType: nodeForm.nodeType,
      host: nodeForm.host.trim(),
      port: nodeForm.port,
      label: nodeForm.label?.trim() || '',
      enabled: nodeForm.enabled ? 1 : 0,
    }
    if (editingId.value == null) {
      await createMonitorNode(payload)
      ElMessage.success('已添加，下一次体检就会带上该节点')
    } else {
      await updateMonitorNode(editingId.value, payload)
      ElMessage.success('已更新')
    }
    resetNodeForm(nodeForm.nodeType)
    await loadNodes()
    // 清单变了，立刻重拉聚合视图，不用等 30s 轮询
    await load()
  } catch {
    /* 拦截器已提示 */
  } finally {
    nodeSaving.value = false
  }
}

async function removeNode(row: MonitorNode) {
  try {
    await ElMessageBox.confirm(
      `确认移除节点 ${row.host}:${row.port}？移除后不再探测它，已产生的心跳快照不受影响。`,
      '移除节点',
      { type: 'warning', confirmButtonText: '移除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await deleteMonitorNode(row.id)
    ElMessage.success('已移除')
    if (editingId.value === row.id) resetNodeForm()
    await loadNodes()
    await load()
  } catch {
    /* 拦截器已提示 */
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
      <div class="head-actions">
        <el-button v-if="canManageNodes" size="small" @click="openNodeDialog">节点配置</el-button>
        <el-button size="small" @click="load">立即刷新</el-button>
      </div>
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
      <div class="card-title">
        依赖服务
        <span class="hint small"> · 每类依赖单独一块，点某一行看各实例对它的探测结果</span>
      </div>

      <template v-for="group in dependencyGroups" :key="group.kind">
        <div class="group-title">
          <el-tag size="small" :type="group.type">{{ group.label }}</el-tag>
          <span class="hint small">{{ group.rows.length }} 个节点</span>
        </div>
        <el-table
          :data="group.rows"
          border
          stripe
          size="small"
          class="clickable"
          @row-click="openDependency"
        >
          <el-table-column label="地址" min-width="220">
            <template #default="{ row }">
              <span class="mono">{{ row.address || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="名称" min-width="200">
            <template #default="{ row }">
              <span>{{ row.name }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag size="small" :type="STATUS_TYPE[row.status] || 'info'">
                {{ STATUS_LABEL[row.status] || row.status }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="说明" min-width="240">
            <template #default="{ row }">
              <span :class="{ worst: row.status === 'DOWN' || row.status === 'WARN' }">{{ row.detail || '—' }}</span>
              <span v-if="row.latencyMs != null" class="hint small"> · {{ row.latencyMs }} ms</span>
            </template>
          </el-table-column>
          <el-table-column label="可达实例" width="110">
            <template #default="{ row }">
              <span :class="{ danger: row.downInstances > 0 }">{{ row.okInstances }}/{{ row.instances }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="80" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click.stop="openDependency(row)">详情</el-button>
            </template>
          </el-table-column>
        </el-table>
      </template>

      <div v-if="!dependencyGroups.length" class="hint small" style="margin-top: 8px">
        暂无依赖数据：实例重启后会在下一次心跳（约 8 秒）写入；数据库 / Redis 多节点请点右上角「节点配置」登记。
      </div>
    </el-card>

    <el-card v-for="group in serviceGroups" :key="group.serviceName" shadow="never" class="checks">
      <div class="card-title">
        {{ group.serviceName }}
        <span class="hint small">
          · {{ group.online }}/{{ group.total }} 台在线<template v-if="group.down || group.warn">
            ，{{ group.down }} 台异常、{{ group.warn }} 台告警</template>
        </span>
      </div>
      <el-table :data="group.instances" border stripe size="small">
        <el-table-column label="实例（主机:端口）" min-width="200">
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

    <!-- 依赖详情：一台节点在各实例眼里的样子 -->
    <el-dialog
      v-model="depVisible"
      :title="depRow ? `${KIND_LABEL[depRow.kind] || depRow.kind} · ${depRow.address || depRow.name}` : '依赖详情'"
      width="760px"
      top="10vh"
      append-to-body
    >
      <template v-if="depRow">
        <div class="grid inner">
          <el-card shadow="never" class="card">
            <div class="card-title">汇总</div>
            <div class="metric">
              <span>状态</span>
              <el-tag size="small" :type="STATUS_TYPE[depRow.status] || 'info'">
                {{ STATUS_LABEL[depRow.status] || depRow.status }}
              </el-tag>
            </div>
            <div class="metric"><span>地址</span><strong class="mono">{{ depRow.address || '—' }}</strong></div>
            <div class="metric"><span>可达实例</span><strong>{{ depRow.okInstances }} / {{ depRow.instances }}</strong></div>
            <div class="hint small">{{ depRow.detail || '—' }}</div>
          </el-card>
          <el-card shadow="never" class="card">
            <div class="card-title">判定说明</div>
            <div class="hint small">
              同一个依赖会被每台实例各测一次，状态取最差的一条；「可达实例」指探测为正常的实例数。
              数据库复用主数据源账号执行 SELECT 1，Redis 走 PING，认证服务探测 discovery 地址。
            </div>
          </el-card>
        </div>
        <el-table :data="depRow.probes ?? []" border stripe size="small" max-height="320">
          <el-table-column label="实例" min-width="180">
            <template #default="{ row }">
              <div class="mono">{{ row.instanceId }}</div>
              <div class="hint small">{{ row.serviceName || '—' }}</div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="90">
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
        <div v-if="!depRow.probes?.length" class="hint small">
          没有实例上报该节点：请确认至少有一台实例仍在运行并完成了心跳。
        </div>
      </template>
    </el-dialog>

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
                仅代表该实例连的库入口；其它 MySQL / Redis 节点在右上角「节点配置」里登记后逐节点探测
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

    <!-- 节点配置：清单存库，改完 10s 内所有实例生效，不需要重启；写接口需 system:monitor:manage -->
    <el-dialog
      v-model="nodeVisible"
      title="依赖节点配置"
      width="820px"
      top="8vh"
      append-to-body
    >
      <div class="hint" style="margin-bottom: 12px">
        体检会逐台探测这里登记的 MySQL / Redis。清单在库里维护，保存后本实例立即生效、其它实例 10 秒内同步，无需重启服务。
      </div>

      <el-form :inline="true" :model="nodeForm" size="small" class="node-form">
        <el-form-item label="类型">
          <el-select v-model="nodeForm.nodeType" style="width: 110px" @change="resetNodeForm(nodeForm.nodeType)">
            <el-option label="MySQL" value="MYSQL" />
            <el-option label="Redis" value="REDIS" />
          </el-select>
        </el-form-item>
        <el-form-item label="主机">
          <el-input v-model="nodeForm.host" placeholder="10.0.0.12 或 db-replica" style="width: 180px" />
        </el-form-item>
        <el-form-item label="端口">
          <el-input-number v-model="nodeForm.port" :min="1" :max="65535" :controls="false" style="width: 90px" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="nodeForm.label" placeholder="只读副本 / node-1" style="width: 160px" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="nodeForm.enabled" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="nodeSaving" @click="submitNode">
            {{ editingId == null ? '添加节点' : '保存修改' }}
          </el-button>
          <el-button v-if="editingId != null" @click="resetNodeForm(nodeForm.nodeType)">取消编辑</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="nodeLoading" :data="nodes" border stripe size="small" max-height="380">
        <el-table-column label="类型" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.nodeType === 'MYSQL' ? 'primary' : 'warning'">
              {{ row.nodeType }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="地址" min-width="180">
          <template #default="{ row }">
            <span class="mono">{{ row.address || `${row.host}:${row.port}` }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="label" label="备注" min-width="140">
          <template #default="{ row }">{{ row.label || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.enabled ? 'success' : 'info'">
              {{ row.enabled ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="editNode(row)">编辑</el-button>
            <el-button link type="danger" @click="removeNode(row)">移除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="hint small" style="margin-top: 8px">
        MySQL 复用主数据源账号逐节点执行 SELECT 1；Redis 走 PING，需要认证的节点标「告警」而不是「异常」。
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
.head-actions {
  display: flex;
  gap: 8px;
}
.group-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 12px 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}
.clickable {
  cursor: pointer;
}
.node-form {
  padding: 8px 0 0;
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
